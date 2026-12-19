# Mega Player

An IPTV player for Android. Sign in with your own Xtream Codes account and watch live TV,
movies and series on your phone.

Mega Player ships no content and is not affiliated with any provider. You need your own
subscription: the app asks for the server address, username and password you were given.

## What works today (0.5.0)

- Several Xtream accounts on one phone: add them with a connection test, switch from the profile
  menu, edit or remove them. Each account keeps its own catalogue, favourites and resume positions.
- Live TV: channels with their logos, filtered by category.
- Movies: poster grid, filtered by category.
- Series: poster grid, then seasons and episodes; tap an episode to play it.
- The catalogue is kept on the phone: opening the app shows your channels, movies and series at once,
  and the lists only refresh in the background once the saved copy is an hour old, or when you tap
  the refresh button in the header.
- One category drawer per tab, from the menu icon in the header: the tab name, a search field and
  every category with its item count. The header names the category you are in, and every category
  keeps its own scroll position. Arabic rows mirror to the right edge.
- Home rows on every tab: Continue watching with a progress bar per title that reopens at the saved
  second, Recently added and Top rated, each with See All.
- Search inside the current category, and sort on Movies and Series (provider order, name, top rated,
  recently added).
- Favourites: a heart on channel rows and posters.
- Playback with two engines: Media3 ExoPlayer (every extractor, FFmpeg audio decoders for AC3/EAC3/DTS)
  as the default, and MPV automatically when ExoPlayer cannot open a stream. The handoff keeps the
  position, the audio language and the subtitle language.
- A Playback section in Settings: engine choice, auto-play next episode, picture-in-picture, seek step,
  audio passthrough, hardware decoding, SSA/ASS subtitles.
- English by default, full Arabic translation, and a language switch in Settings.
- Update check against GitHub Releases on every app open.

Nothing else yet: no EPG guide, no downloads, no casting.

## Install

Download the APK from [Releases](https://github.com/kira-l-codes/mega-player/releases) and
install it on the phone. Newer releases install over the old one and keep your account.

Android 8.0 (API 26) and newer, arm64.

## Build

```
./gradlew assembleRelease
```

The release build needs a signing key. Put `keystore.properties` in the project root:

```
storeFile=/absolute/path/to/mega-player.jks
storePassword=...
keyAlias=megaplayer
keyPassword=...
```

Without that file the release APK is built unsigned.

## How it is put together

- `data/` — the Xtream Codes client (`player_api.php`), JSON parsing and the saved session.
- `ui/` — login, browse (live / movies / series), series details, player, settings.
- `update/` — the GitHub Releases update check.

Kotlin, Android Views, Media3/ExoPlayer, OkHttp, Coil.

## Licence

No licence file yet. The code is here for personal use.
