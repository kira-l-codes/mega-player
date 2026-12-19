# Decisions

Short notes on choices that are easy to get wrong later.

## 2026-12-18 — Written from scratch, not a fork

The mdluex IPTV app we tried first is source-available: the licence allows reading the code
but not modifying it or shipping a build from it. So Mega Player is a new project with its own
code, name, icon and signing key. Nothing is copied from that repository.

## 2026-12-18 — Android Views, not Compose

The app has to stay light and build fast on modest machines. Views with view binding and the
Material components cover every screen here without pulling in the Compose toolchain.

## 2026-12-18 — The account lives in SharedPreferences

The password has to be kept so streams reopen after a restart, and it never leaves the phone.
0.1.0 stores it in the app's private SharedPreferences. Moving it to encrypted storage
(Android Keystore) is worth doing before the app is shared with anyone else.

## 2026-12-18 — GitHub Releases is the update channel

The app is not on a store. It checks `releases/latest` on GitHub when it opens and offers the
APK when the tag is newer than the installed build. Same pattern as our other apps: one main
branch, tagged releases, the APK as the release asset.

## 2026-12-18 — English first, Arabic complete

The UI is written in English and every string has an Arabic translation; the system language
decides, and Settings has an explicit switch (phone language / English / العربية). No Arabic
text is hard-coded in layouts or Kotlin.

## 2026-12-18 — Playback URLs follow the Xtream convention

Live: `/live/{user}/{pass}/{id}.m3u8`. Movies: `/movie/{user}/{pass}/{id}.{ext}`. Episodes:
`/series/{user}/{pass}/{id}.{ext}`. ExoPlayer picks HLS from the URL extension.

## 2026-12-18 — One main branch

All work lands on `main`; releases are tagged from it.

## 2026-12-19 — Accounts are a list on the phone, not a login screen

Each subscription is an entry with its own id, the SHA-1 of server and username, which is also the
name of its saved catalogue folder and of its favourites and resume file. That makes "two accounts
never see each other's data" a property of the file layout instead of something the code has to
remember. The 0.3.1 single login is migrated to the first account on first start.

Adding or editing an account runs a real login against the provider before anything is written, so a
card on the Accounts screen always points at a subscription that works.

## 2026-12-19 — Resume position lives with the account, not the player

The player writes `type:id`, the position, the duration and a timestamp to the active account's file
every five seconds and on pause or stop. Continue watching reads that file, keeps anything started
past five seconds and not yet 95% finished, and the tile's bar is the saved fraction. Reopening looks
the position up by the same key, so the second the tile shows is the second playback starts from.
Recent entries are capped at sixty, newest first.

## 2026-12-19 — The home rows come from the provider's own data

Recently added uses the `added` field (series also carry `last_modified`), top rated uses `rating`,
both already in the catalogue payloads. Nothing is invented locally and no second request is made:
the rows are sorted from the catalogue already in memory or on the phone. A row with fewer than two
items is left out rather than shown half-empty, and live channels have no ratings, so Live shows
Continue watching and Recently added only.

## 2026-12-19 — Two playback engines, and which second one

Measured, arm64-only release builds of the same app: 9.0 MB with only the built-in engine, 32.5 MB
with MPV added, 54.0 MB with libVLC added. MPV therefore costs 23 MB and libVLC 45 MB, and the two
play the same "everything" class of file. MPV is the second engine because the size Kira accepted
("around 30") only fits MPV.

The built-in engine stays the default: Media3 1.11.1 with every extractor and the FFmpeg audio
decoders, which alone fixes the common case (AC3/EAC3/DTS inside an mkv). The second engine is for
what is left. Google does not publish the FFmpeg extension as a binary, so the LGPL build published
on Maven Central (io.put:media3-ffmpeg-decoder) is used; the MPV library is the community build the
Jellyfin Android TV client publishes (dev.jdtech.mpv:libmpv). Both are licence-visible dependencies
and both require minSdk 26.

The handoff is one class, EngineHandoff, with a test: the failing engine is stopped, and the second
one receives the same media, the same position, the audio language and the subtitle language. A
stream is handed over at most once, so two failing engines end in a clear message rather than a loop.
