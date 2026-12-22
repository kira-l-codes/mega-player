# Mega Player

An IPTV player for Android. Sign in with your own Xtream Codes account and watch live TV,
movies and series on your phone.

Mega Player ships no content and is not affiliated with any provider. You need your own
subscription: the app asks for the server address, username and password you were given.

## What works today (0.14.2)

- Several Xtream accounts on one phone: add them with a connection test, switch from the profile
  menu, edit or remove them. Each account keeps its own catalogue, favourites and resume positions.
- A full-bleed artwork hero on every home: the picture runs from the top of the screen and melts
  into the page at its foot, with the title, the rating in an outlined chip, the year, genre and
  running time, two lines of synopsis, Play (or Continue, with the time left) and Details over it, a
  hairline resume bar on its bottom edge and page dots underneath. It turns itself with a slow zoom
  and a crossfade, can be swiped by hand, holds still while you touch it or scroll, and can be
  turned off in Settings. A title with no artwork gets a gradient of its own colours instead.
- A tab opens its Home, and a category is a branch off it. Live, Movies and Series each land on
  their own home rather than on a wall of everything; a category opens its own screen with its name
  and count as the heading, the row you left off in, then that category's titles a page at a time as
  you scroll. Nothing in the app is called All, and no screen loads or holds the whole catalogue.
- Live channels keep their logos in dense rows with the category on the second line; movies and
  series are poster grids, and a series opens its seasons and episodes, one tap to play.
- Every row that has its own list draws the same three-across poster cards the home rows use, with
  the progress bar and time left kept: Continue watching, Favorites List, Recently watched and every
  See All. No list in the app is a single full-width column.
- A movie's own screen: poster hero, the panel's plot and cast, one Play button, and the other
  movies from the same category.
- Channel info: what is on now with how far through it is, then the rest of the day's schedule, read
  from the provider's EPG. Long press a channel row to open it; a tap plays.
- The catalogue is kept on the phone: opening the app shows your channels, movies and series at once,
  and the lists only refresh in the background once the saved copy is older than the refresh
  interval you picked. The refresh button in the header opens a menu: when the catalogue was last
  read, Refresh now, and the interval, every hour (the default), every day or every three days.
- One category drawer per tab, from the menu icon in the header: the tab name, a search field, its
  own four rows (Favorites List, Trend Now, Recently Added, Recently Watched, each with its count)
  and every category with its item count. The header names the category you are in, and every
  category keeps its own scroll position. Arabic rows mirror to the right edge.
- Home rows on every tab: Continue watching, one card per show with the episode you watched last
  and its progress, each reopening at the saved second, Trending on Apple TV (the storefront chart filtered to the titles the catalogue holds,
  read once a day and kept on the phone), Recently added and Top rated, each with See All. The
  trending row never disappears: when the chart cannot be read it says so and offers a tap to try
  again.
- Search is its own screen: a back arrow and the field pinned under the status bar, then the
  matching channels, movies and series, each under a heading that carries how many it found.
  Channels stay dense rows; movies and series are posters three across, so one result is one card
  and never a poster stretched across the phone. No bottom bar while it is open, and the back arrow
  or the system back returns to the home exactly as it was. Sort on Movies and Series (provider
  order, name, top rated, recently added).
- Favourites: a heart on channel rows, and on a movie's or series' own screen, gathered in the
  drawer's Favorites List.
- The player is one overlay: a back arrow, the live dot with the channel name and what is on,
  fullscreen; brightness and volume on the left; and one row of buttons at the bottom, Lock,
  Audio & Subtitles, Channels, TV Guide and Info, all the same height in a slate pill with a
  hairline border so they read over the black bars and the picture alike. The engine chip appears
  only when MPV has taken over, because that is the one case worth knowing about mid-film. A tap brings the overlay up, it
  goes away after three and a half seconds, and it stays while the stream is paused or a sheet is
  open. Lock leaves one button on the screen; TV Guide reads the provider's EPG for the channel that
  is playing.
- Live zapping: both chevrons beside play/pause step through the channels in the category the
  channel was opened from, whichever screen opened it, and they stay on screen dimmed rather than
  disappearing when there is no neighbour. The Channels pill opens the channel list as a panel in
  from the end edge, over the picture and beside it: numbered rows, the channel playing marked, a
  search field that matches a name or a number, and one tap to switch without leaving the stream.
  It comes in from the right in English and the left in Arabic.
- A crash shows a screen instead of a silent close: what broke and where, a preview of the exact
  report, and Copy or Share. Nothing is uploaded. The report is an allowlist, app version, Android
  version, device model, exception type and up to eight code locations, and never carries the
  exception message, a URL, the provider's host or name, an account or a log. Settings opens the
  same screen without waiting for a crash.
- Playback with two engines: Media3 ExoPlayer (every extractor, FFmpeg audio decoders for AC3/EAC3/DTS)
  as the default, and MPV automatically when ExoPlayer cannot open a stream. The handoff keeps the
  position, the audio language and the subtitle language.
- Settings grouped into cards: the account, Playback (engine choice, auto-play next episode,
  picture-in-picture, seek step, audio passthrough, hardware decoding, SSA/ASS subtitles),
  Appearance and language, Storage (real cache size, clear it) and About.
- English by default, full Arabic translation, and a language switch in Settings.
- Update check against GitHub Releases on every app open.

Nothing else yet: no full EPG grid, no downloads, no casting.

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
