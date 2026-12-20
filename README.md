# ArLogic Player

Android Auto–compatible media player built with AndroidX Media3 (`MediaLibraryService` + ExoPlayer).

## Features
- **Android Auto / Bluetooth / lock screen**: media-session library tree (Songs, Albums, Artists, Folders, Playlists, Favorites, Podcasts & streams), search and voice-search, background playback with a media notification.
- **Local media**: MP3, FLAC, WAV, AAC and anything ExoPlayer supports are scanned via MediaStore; local videos (MP4, MKV, …) play as audio only.
- **Playlists, favorites, albums, artists, folders**.
- **Podcasts / RSS / direct streams** play in the background and in Android Auto.
- **YouTube links**: save and group them into playlists; they open in the official YouTube app (YouTube's terms don't allow background audio extraction, so they don't play through Android Auto).
- Dark Spotify-style UI: artwork, search, mini-player, full-screen player, shuffle / repeat / queue.

## Build
GitHub Actions builds a debug and a release APK on every push (see the *Actions* tab → *Artifacts*, and the *Releases* page for pushes to `main`).
Locally: `./gradlew assembleDebug assembleRelease` (JDK 17 + Android SDK 35).
The release APK is signed with the debug key so it installs directly; use your own keystore for Play Store releases.

## Using it in Android Auto
Apps installed outside Google Play only show up in Android Auto after enabling developer mode:
Android Auto settings → tap *Version* 10× → ⋮ → *Developer settings* → enable **Unknown sources**.
Then grant the app its media/notification permissions on first launch.

## Known limits
- AVI isn't supported by ExoPlayer's built-in extractors.
- Local scan runs at launch and when Android Auto first browses; pull a fresh scan by reopening the app.
