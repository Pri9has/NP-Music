# Privacy Policy

**N Music** · Effective date: 9 December 2026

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

## The one network request: lyrics

When the app looks up lyrics, it sends the song's **title, artist, album and
duration** to [LRCLIB](https://lrclib.net), a free, community-run lyrics database.
Nothing that identifies you or your device is added by the app. LRCLIB, like any
website, can see the IP address the request comes from.

With **Find lyrics automatically** on (in the lyrics settings), this happens when you
open the lyrics of a song that has none yet. Turn it off and lookups happen only when
you tap **Search**.

## Permissions

| Permission | Why it is needed |
|---|---|
| Music and audio (`READ_MEDIA_AUDIO`, or storage on Android 12 and older) | To find and play the songs on your phone |
| Internet | Only for the LRCLIB lyrics lookup |
| Notifications | To show the playback controls in the notification and on the lock screen |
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
