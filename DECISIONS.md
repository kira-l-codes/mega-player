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
