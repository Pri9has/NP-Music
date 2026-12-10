package com.resono.player.help

import android.content.Context
import android.os.Build
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.resono.player.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/** The two Google Forms that collect ratings and feedback, and their fields. */
object Forms {
    const val RATING = "1FAIpQLSeGY438G3ra9dHN-Df7irqrocB5F33QpTr51oHSC9drNVI2XA"
    const val RATING_STARS = "entry.1045942351"

    const val FEEDBACK = "1FAIpQLSd5tjyssce3hVa79JPbThaQSK-0pSKHzYScVb3uA-5Ou5cLIQ"
    const val FEEDBACK_MESSAGE = "entry.892768974"
    const val FEEDBACK_VERSION = "entry.1867788203"
    const val FEEDBACK_PHONE = "entry.777312977"
    const val FEEDBACK_EMAIL = "entry.856415633"

    const val MAX_MESSAGE = 1000

    fun submitUrl(form: String) = "https://docs.google.com/forms/d/e/$form/formResponse"

    /** URL-encoded form body, as a browser would send it. */
    fun body(fields: Map<String, String>): String =
        fields.entries.joinToString("&") { (k, v) -> URLEncoder.encode(k, "UTF-8") + "=" + URLEncoder.encode(v, "UTF-8") }

    /** "1.7.0 (build 31)" */
    val appVersion: String get() = "${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})"

    /** "Nothing A065, Android 15" */
    val phone: String
        get() {
            val maker = Build.MANUFACTURER.replaceFirstChar { it.uppercaseChar() }
            val model = if (Build.MODEL.startsWith(Build.MANUFACTURER, ignoreCase = true)) Build.MODEL.drop(Build.MANUFACTURER.length).trim() else Build.MODEL
            return "$maker $model, Android ${Build.VERSION.RELEASE}"
        }

    fun sendRating(context: Context, stars: Int) =
        FormWorker.enqueue(context, RATING, mapOf(RATING_STARS to stars.coerceIn(1, 5).toString()))

    fun sendFeedback(context: Context, message: String, email: String) {
        val fields = linkedMapOf(
            FEEDBACK_MESSAGE to message.trim().take(MAX_MESSAGE),
            FEEDBACK_VERSION to appVersion,
            FEEDBACK_PHONE to phone,
        )
        if (email.isNotBlank()) fields[FEEDBACK_EMAIL] = email.trim().take(200)
        FormWorker.enqueue(context, FEEDBACK, fields)
    }
}

/**
 * Sends one form response. It waits for a connection and retries after network or server
 * errors, so a rating or message written offline goes out later, even after a restart.
 */
class FormWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val form = inputData.getString(KEY_FORM) ?: return Result.failure()
        val body = inputData.getString(KEY_BODY) ?: return Result.failure()
        return try {
            when (withContext(Dispatchers.IO) { post(Forms.submitUrl(form), body) }) {
                in 200..299 -> Result.success()
                // A redirect means the form now asks people to sign in; a 4xx means it changed. Retrying won't help.
                in 300..499 -> Result.failure()
                else -> if (runAttemptCount < MAX_ATTEMPTS) Result.retry() else Result.failure()
            }
        } catch (e: IOException) {
            if (runAttemptCount < MAX_ATTEMPTS) Result.retry() else Result.failure()
        }
    }

    private fun post(url: String, body: String): Int {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 15_000
            connection.readTimeout = 20_000
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
            connection.setRequestProperty("User-Agent", "NMusic/${BuildConfig.VERSION_NAME} (Android)")
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            return connection.responseCode
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        private const val KEY_FORM = "form"
        private const val KEY_BODY = "body"
        private const val MAX_ATTEMPTS = 8

        fun enqueue(context: Context, form: String, fields: Map<String, String>) {
            val request = OneTimeWorkRequestBuilder<FormWorker>()
                .setInputData(workDataOf(KEY_FORM to form, KEY_BODY to Forms.body(fields)))
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .addTag("form")
                .build()
            WorkManager.getInstance(context).enqueue(request)
        }
    }
}

/** When to ask for a rating. Pure, so it is unit-tested. */
internal object RatingPolicy {
    const val MIN_DAYS = 7
    const val MIN_SONGS = 20
    const val SNOOZE_DAYS = 30
    private const val DAY_MS = 24L * 60 * 60 * 1000

    /** After a week and 20 songs; again 30 days after "Not now"; never after a rating. */
    fun shouldAsk(firstOpen: Long, songsPlayed: Int, lastAsked: Long, rated: Boolean, now: Long): Boolean {
        if (rated || firstOpen <= 0 || now < firstOpen) return false
        if (now - firstOpen < MIN_DAYS * DAY_MS || songsPlayed < MIN_SONGS) return false
        return lastAsked <= 0 || now - lastAsked >= SNOOZE_DAYS * DAY_MS || now < lastAsked
    }
}

/** The help pages opened from Settings › Help and About. */
enum class HelpPage { FEEDBACK, FAQ, PRIVACY, TERMS }

/**
 * Decides when the rating dialog appears and keeps the help pages' open state, so they can be
 * shown over any screen (and opened from one another: low rating → feedback).
 */
class HelpManager(private val context: Context, private val scope: CoroutineScope) {
    private val prefs = context.getSharedPreferences("rating", Context.MODE_PRIVATE)

    private val _rating = MutableStateFlow(false)
    val rating: StateFlow<Boolean> = _rating.asStateFlow()

    private val _page = MutableStateFlow<HelpPage?>(null)
    val page: StateFlow<HelpPage?> = _page.asStateFlow()

    private var asking = false

    /**
     * The app came to the front. Asks for a rating a few seconds later when it's time, unless
     * [busy] (say, the update message is showing) by then.
     */
    fun onAppOpened(busy: () -> Boolean) {
        val now = System.currentTimeMillis()
        if (prefs.getLong(KEY_FIRST_OPEN, 0L) == 0L) prefs.edit().putLong(KEY_FIRST_OPEN, now).apply()
        if (asking || _rating.value || !due(now)) return
        asking = true
        scope.launch {
            delay(6_000)
            asking = false
            if (!busy() && _page.value == null && due(System.currentTimeMillis())) {
                prefs.edit().putLong(KEY_LAST_ASKED, System.currentTimeMillis()).apply()
                _rating.value = true
            }
        }
    }

    private fun due(now: Long) = RatingPolicy.shouldAsk(
        firstOpen = prefs.getLong(KEY_FIRST_OPEN, 0L),
        songsPlayed = prefs.getInt(KEY_SONGS, 0),
        lastAsked = prefs.getLong(KEY_LAST_ASKED, 0L),
        rated = prefs.getBoolean(KEY_RATED, false),
        now = now,
    )

    /** A new song started (counted towards "20 songs played"). */
    fun songStarted() {
        val n = prefs.getInt(KEY_SONGS, 0)
        if (n < 10_000) prefs.edit().putInt(KEY_SONGS, n + 1).apply()
    }

    /** Settings › Help › Rate N Music. */
    fun openRating() {
        _rating.value = true
    }

    fun closeRating(asked: Boolean = true) {
        if (asked) prefs.edit().putLong(KEY_LAST_ASKED, System.currentTimeMillis()).apply()
        _rating.value = false
    }

    fun submitRating(stars: Int) {
        prefs.edit().putBoolean(KEY_RATED, true).putInt(KEY_STARS, stars).apply()
        Forms.sendRating(context, stars)
    }

    fun open(page: HelpPage) {
        _page.value = page
    }

    fun close() {
        _page.value = null
    }

    fun sendFeedback(message: String, email: String) = Forms.sendFeedback(context, message, email)

    private companion object {
        const val KEY_FIRST_OPEN = "first_open"
        const val KEY_SONGS = "songs_played"
        const val KEY_LAST_ASKED = "last_asked"
        const val KEY_RATED = "rated"
        const val KEY_STARS = "stars"
    }
}
