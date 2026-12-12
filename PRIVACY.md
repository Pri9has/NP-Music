# Privacy Policy

**N Music** · Effective date: 11 December 2026 (updated for version 1.8.0)

N Music is a music player for the songs already on your phone. It has no account,
no ads, no analytics and no crash reporting. The developer does not run a server
for the app. The only things the developer ever receives are a star rating or a
feedback message, and only when you choose to send one (see below).

## What stays on your device

Everything the app keeps is stored in its private storage on your phone:

- the library index built from your music files (title, artist, album, duration and so on)
- playlists, favourites, play history and play counts
- lyrics you add, find or edit, and their timing adjustments
- custom album and playlist covers, and how you cropped them
- equalizer presets and all settings, including your language
- the photo you pick for the photo theme (a resized copy; the original stays in your gallery)
- tags you edit and songs or folders you hide (your music files are never changed)

Your music files and their embedded artwork are never changed. Uninstalling the app,
or clearing its storage in Android settings, deletes all of this.

## Backups

**Create backup** (in Settings) writes one file to the place you pick, such as your
phone's storage or a cloud folder you choose in Android's file picker. It holds your
settings, playlists, favourites, listening history, lyrics and custom covers, plus the
titles, artists and file paths of the songs they refer to. The app never uploads it
anywhere. Anyone who has the file can read what's in it, so keep it somewhere private.
Restoring reads only the file you pick.

The app never makes backups on its own, on a schedule or into a folder it chooses: a backup
file exists only when you tap **Create backup** and pick where it goes.

## Widgets

Home-screen widgets show the song that is playing and its cover. They are drawn on your
phone and send nothing anywhere.

## Network requests

The app makes the network requests below, and nothing else.

### Lyrics

When the app looks up lyrics, it sends the song's **title, artist, album and
duration** to [LRCLIB](https://lrclib.net), a free, community-run lyrics database.
Nothing that identifies you or your device is added by the app. LRCLIB, like any
website, can see the IP address the request comes from.

With **Find lyrics automatically** on (in the lyrics settings), this happens when you
open the lyrics of a song that has none yet. Turn it off and lookups happen only when
you tap **Search**.

### Cover search

**Find cover online** sends the words in its search box (normally the album and artist name)
to the [iTunes Search API](https://performance-partners.apple.com/search-api) and to
[Deezer](https://www.deezer.com), and loads the cover pictures they return. Nothing that
identifies you is added by the app; like any website, these services can see the IP address
the request comes from. This happens only when you open **Find cover online**.

### Music folders

If you add music folders (Settings → Library), the app reads the audio files in the folders
you picked, using the access Android's folder picker grants. It reads nothing outside them,
and nothing it reads leaves your phone. Removing a folder gives the access back.

### Update check

To tell you about new versions and what changed in them, the app asks GitHub for the list
of N Music releases on [github.com/Pri9has/NP-Music](https://github.com/Pri9has/NP-Music/releases).
The request only reads the public release list and its release notes: it contains nothing
about you, your device or your music. GitHub, like any website, can see the IP address the
request comes from. The list is kept in the app's cache so an unchanged list isn't downloaded again.

With **Update notifications** on (in Settings, under About), this happens when you open
the app (at most every 30 minutes) and every few hours while your phone is online. Turn it
off and the app checks only when you tap **Check for updates**. Updates are never downloaded
or installed on their own: **Update** opens the download in your browser, and Android asks
you before installing.

### Rating

N Music may ask you once, after you've used it for a while, how many stars you'd give it.
You can also rate it from Settings → Help. If you tap **Submit**, only the **number of stars**
is sent to a Google Form that the developer reads. No name, email, account or device
details are sent. **Not now** sends nothing.

### Feedback

**Send feedback** (Settings → Help) sends your **message**, the **app version**, your
**phone model and Android version** and, only if you type it, your **email address** to a
Google Form that the developer reads. The email is used only to reply to you. If your phone
is offline, the message waits on your phone and is sent when you're back online.

Google Forms is run by Google, which, like any website, can see the IP address a submission
comes from. See [Google's privacy policy](https://policies.google.com/privacy).

## Permissions

| Permission | Why it is needed |
|---|---|
| Music and audio (`READ_MEDIA_AUDIO`, or storage on Android 12 and older) | To find and play the songs on your phone |
| Storage write (Android 9 and older only) | To delete a song file when you choose Delete from phone (on newer Android versions, Android asks you to confirm each deletion instead) |
| Internet | Only for the LRCLIB lyrics lookup, cover search, the GitHub update check, and ratings and feedback you choose to send |
| Notifications | To show the playback controls in the notification and on the lock screen, and to tell you when an update is available |
| Foreground service and wake lock | To keep playing with the screen off |

Choosing a photo for a cover or for the photo theme uses Android's photo picker, which
needs no permission: the app only sees the photo you pick.

To show **which app saved a file** (in Audio information and the hidden-songs list), the app
reads the app name that Android recorded for that file, and may look up the names of other
apps on your phone. This stays on your phone and is never sent anywhere.

## Children

The app collects no personal information from anyone, including children.

## Changes

If this policy changes, the new version will be published in this file with a new
effective date.

## Contact

Questions about privacy: open an issue at
[github.com/Pri9has/NP-Music/issues](https://github.com/Pri9has/NP-Music/issues).
