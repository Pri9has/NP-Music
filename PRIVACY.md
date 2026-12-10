# Privacy Policy

**N Music** · Effective date: 9 December 2026 (updated for version 1.6.0)

N Music is a music player for the songs already on your phone. It has no account,
no ads, no analytics and no crash reporting. The developer does not run a server
for the app and receives no data from it.

## What stays on your device

Everything the app keeps is stored in its private storage on your phone:

- the library index built from your music files (title, artist, album, duration and so on)
- playlists, favourites, play history and play counts
- lyrics you add, find or edit, and their timing adjustments
- custom album and playlist covers, and how you cropped them
- equalizer presets and all settings

Your music files and their embedded artwork are never changed. Uninstalling the app,
or clearing its storage in Android settings, deletes all of this.

## Backups

**Create backup** (in Settings) writes one file to the place you pick, such as your
phone's storage or a cloud folder you choose in Android's file picker. It holds your
settings, playlists, favourites, listening history, lyrics and custom covers, plus the
titles, artists and file paths of the songs they refer to. The app never uploads it
anywhere. Anyone who has the file can read what's in it, so keep it somewhere private.
Restoring reads only the file you pick.

## Widgets

Home-screen widgets show the song that is playing and its cover. They are drawn on your
phone and send nothing anywhere.

## Network requests

The app makes two kinds of network request, and nothing else.

### Lyrics

When the app looks up lyrics, it sends the song's **title, artist, album and
duration** to [LRCLIB](https://lrclib.net), a free, community-run lyrics database.
Nothing that identifies you or your device is added by the app. LRCLIB, like any
website, can see the IP address the request comes from.

With **Find lyrics automatically** on (in the lyrics settings), this happens when you
open the lyrics of a song that has none yet. Turn it off and lookups happen only when
you tap **Search**.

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

## Permissions

| Permission | Why it is needed |
|---|---|
| Music and audio (`READ_MEDIA_AUDIO`, or storage on Android 12 and older) | To find and play the songs on your phone |
| Internet | Only for the LRCLIB lyrics lookup and the GitHub update check |
| Notifications | To show the playback controls in the notification and on the lock screen, and to tell you when an update is available |
| Foreground service and wake lock | To keep playing with the screen off |

Choosing a photo for a cover uses Android's photo picker, which needs no permission:
the app only sees the photo you pick.

## Children

The app collects no personal information from anyone, including children.

## Changes

If this policy changes, the new version will be published in this file with a new
effective date.

## Contact

Questions about privacy: open an issue at
[github.com/Pri9has/NP-Music/issues](https://github.com/Pri9has/NP-Music/issues).
