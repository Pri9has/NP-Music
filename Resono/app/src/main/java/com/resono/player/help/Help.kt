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
    fun body(fields: Map<String, String>): String = formBody(fields)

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

/** The help pages opened from Settings › Help and About. */
enum class HelpPage { FEEDBACK, FAQ, PRIVACY, TERMS }

/**
 * Decides when the rating dialog appears and keeps the help pages' open state, so they can be
 * shown over any screen (and opened from one another: low rating → feedback).
 */
class HelpManager(private val context: Context, private val scope: CoroutineScope) {
    private val prefs = context.getSharedPreferences("rating", Context.MODE_PRIVATE)

    /** The rating dialog (Settings › Help › Rate N Music). */
    private val _rating = MutableStateFlow(false)
    val rating: StateFlow<Boolean> = _rating.asStateFlow()

    /** The rating card on Home. */
    private val _homeCard = MutableStateFlow(false)
    val homeCard: StateFlow<Boolean> = _homeCard.asStateFlow()

    private val _page = MutableStateFlow<HelpPage?>(null)
    val page: StateFlow<HelpPage?> = _page.asStateFlow()

    private val version: String = BuildConfig.VERSION_NAME

    /** Stars given in this version, or 0. One rating per version. */
    private val _ratedStars = MutableStateFlow(0)
    val ratedStars: StateFlow<Int> = _ratedStars.asStateFlow()

    /** Feedback was sent in this version. One message per version. */
    private val _feedbackSent = MutableStateFlow(false)
    val feedbackSent: StateFlow<Boolean> = _feedbackSent.asStateFlow()

    init {
        noteVersion(System.currentTimeMillis())
        _ratedStars.value = RatingPolicy.starsFor(version, prefs.getString(KEY_RATED_VERSION, null), prefs.getInt(KEY_STARS, 0))
        _feedbackSent.value = RatingPolicy.feedbackSentIn(version, prefs.getString(KEY_FEEDBACK_VERSION, null))
        refresh()
    }

    /** Remembers when this version was first opened, and whether it came as an update. */
    private fun noteVersion(now: Long) {
        if (prefs.getString(KEY_VERSION, null) == version) return
        // 1.7.0 kept no version: a stored first-open time means the app was used before.
        val usedBefore = prefs.getString(KEY_VERSION, null) != null || prefs.getLong(KEY_FIRST_OPEN, 0L) > 0L
        val edit = prefs.edit()
            .putString(KEY_VERSION, version)
            .putLong(KEY_VERSION_SINCE, now)
            .putInt(KEY_SONGS_SINCE_VERSION, 0)
            .putBoolean(KEY_UPDATED, usedBefore)
            .remove(KEY_SNOOZED)
        if (prefs.getLong(KEY_FIRST_OPEN, 0L) == 0L) edit.putLong(KEY_FIRST_OPEN, now)
        // A rating given in 1.7.0 counts for that version.
        if (prefs.getBoolean(KEY_RATED, false) && prefs.getString(KEY_RATED_VERSION, null) == null) {
            edit.putString(KEY_RATED_VERSION, "1.7.0")
        }
        edit.apply()
    }

    /** Shows or hides the Home card for the current time and counts. */
    fun refresh() {
        _homeCard.value = RatingPolicy.shouldShowCard(
            version = version,
            versionSince = prefs.getLong(KEY_VERSION_SINCE, 0L),
            songsSinceVersion = prefs.getInt(KEY_SONGS_SINCE_VERSION, 0),
            updated = prefs.getBoolean(KEY_UPDATED, false),
            ratedVersion = prefs.getString(KEY_RATED_VERSION, null),
            snoozedAt = prefs.getLong(KEY_SNOOZED, 0L),
            now = System.currentTimeMillis(),
        )
    }

    /** The app came to the front. */
    fun onAppOpened() = refresh()

    /** A new song started. */
    fun songStarted() {
        val n = prefs.getInt(KEY_SONGS_SINCE_VERSION, 0)
        if (n < 10_000) prefs.edit().putInt(KEY_SONGS_SINCE_VERSION, n + 1).apply()
    }

    /** Settings › Help › Rate N Music. */
    fun openRating() {
        _rating.value = true
    }

    fun closeRating() {
        _rating.value = false
    }

    /** "Not now" on the Home card: it comes back in a few days. */
    fun snoozeCard() {
        prefs.edit().putLong(KEY_SNOOZED, System.currentTimeMillis()).apply()
        _homeCard.value = false
    }

    /** The Home card's thank-you was closed. */
    fun closeCard() {
        _homeCard.value = false
    }

    /** Sends the stars once per version; the card stays away until the next version. */
    fun submitRating(stars: Int) {
        if (_ratedStars.value > 0 || stars !in 1..5) return
        prefs.edit().putBoolean(KEY_RATED, true).putInt(KEY_STARS, stars).putString(KEY_RATED_VERSION, version).apply()
        _ratedStars.value = stars
        Forms.sendRating(context, stars)
    }

    fun open(page: HelpPage) {
        _page.value = page
    }

    fun close() {
        _page.value = null
    }

    /** Sends the message once per version. */
    fun sendFeedback(message: String, email: String) {
        if (_feedbackSent.value || message.isBlank()) return
        prefs.edit().putString(KEY_FEEDBACK_VERSION, version).apply()
        _feedbackSent.value = true
        Forms.sendFeedback(context, message, email)
    }

    private companion object {
        const val KEY_FIRST_OPEN = "first_open"
        const val KEY_RATED = "rated"
        const val KEY_STARS = "stars"
        const val KEY_VERSION = "version"
        const val KEY_VERSION_SINCE = "version_since"
        const val KEY_SONGS_SINCE_VERSION = "songs_since_version"
        const val KEY_UPDATED = "updated"
        const val KEY_RATED_VERSION = "rated_version"
        const val KEY_SNOOZED = "snoozed_at"
        const val KEY_FEEDBACK_VERSION = "feedback_version"
    }
}
