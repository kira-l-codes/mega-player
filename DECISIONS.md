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
play the same "everything" class of file. MPV is the second engine because the agreed size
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

## 2026-12-19 — Artwork Led, and why the hero is one control

The redesign follows the direction picked in Stitch: an artwork hero on every home, dense rows
under it. Two rules came out of building it.

The hero carries exactly one action (Play) and one way to search, in its own top row. A second
control bar under the hero would have been a duplicate of the bottom bar and of the search, which is
what the earlier version did and what we agreed to stop.

The rows stay dense on purpose: 64dp with a 40dp logo and two lines of text, 1dp dividers, no card
chrome. With providers that carry tens of thousands of channels, the list is the screen, and the hero
is the top of it rather than a separate page.

## 2026-12-19 — Search covers every kind, not just the open tab

Search used to filter the current tab. It now searches the channels, the movies and the series at
once and puts each kind under its own heading. The catalogue for all three is already on the phone,
so this costs nothing, and a name is no longer missed because it happened to live in another tab.
While a search is open the hero steps aside: the field belongs at the top of the screen.

## 2026-12-19 — Channel info reads the provider's EPG, and a long press opens it

Channel info shows what is on now, how far through it is, and the rest of the day, from
`get_short_epg` and `get_simple_data_table`. Titles arrive base64 encoded; the decoder only trusts a
decode that round-trips, because a plain title like "Movie Night" also decodes to bytes and would
otherwise show as garbage. A channel with no EPG says so instead of showing an empty list.

A tap on a channel row still goes straight to the player, because zapping is the common action. The
channel's page is one long press away, so the information exists without adding a step to watching.

## 2026-12-19 — A movie gets its own screen

Tapping a movie poster used to start playback. It now opens the movie's screen, with the poster as
the hero, the panel's plot and cast, one Play button, and the other movies from the same category.
The container extension comes from the catalogue first (it is what the provider listed) and from
`get_vod_info` only when the catalogue has none, so a film that played as mkv keeps playing as mkv.


## 2026-12-19 — Search is a screen of its own, and its results are a grid

Option A of the two designs was picked: search leaves the home behind. The back arrow and the field
sit pinned at the top under the status bar, and everything below them is the result list. The other
option, a card of compact rows floating over a dimmed home, was rejected because a result you have to
read through a scrim is worse than a clean list.

Results are always laid out three across, whichever tab the search was opened from. That is not only
a proportion choice: opening search from Live left the list in the live tab's full-width layout, so a
single movie rendered as a poster the size of the phone. The layout belongs to the search screen, not
to the tab that happened to be open.

Each heading counts its own matches instead of the screen showing one total, because the three kinds
are read at different speeds: a channel is a row, a movie is a poster.

## 2026-12-19 — The player has one overlay, and it is dark slate with a hairline

A player from another app set the language we built: the controls over the picture, a
brightness slider on the left, and one row of labelled buttons. We rebuilt ours that way, with what
our app actually has: the engine chip stays, TV Guide reads the EPG we already pull for channel
info, and the audio and subtitle tracks share one sheet.

The buttons are solid slate (#CC1D222D) with a 1dp hairline rather than the translucent black they
had. The old fill vanished on the black bars of a letterboxed channel, which read as buttons without
a background; a surface that does not depend on what is behind it is the fix, not a stronger tint.

The built-in engine's controller is off. Two sets of controls on one screen is the duplicate-control
problem ruled out before, and the overlay now carries everything the controller did.

The overlay hides itself after three and a half seconds but never while the stream is paused or a
sheet is open: a paused picture is a screen someone is reading, and a sheet is a task in progress.

## 2026-12-19 — The overlay's scrims fade out, and the timeline lives in the overlay

A semi-transparent panel with an edge reads as a black rectangle laid on the picture, which is what showed on a bright frame. The scrims are now full bleed and fade to nothing before their own edge:
top, bottom, and a short one on the side the sliders are on. A gradient does not mirror itself, so in
Arabic that side gets the other drawable.

Turning the built-in controller off removed the seek bar with it, and a player without a timeline is
not a player. The position, the seek bar, the duration and the ten-second jump back are part of the
overlay now, shown for anything with a duration and hidden for a live channel.

The auto-hide rule got one more condition: a finger on a control holds the panel open. The panel
reports the start and end of every touch, so dragging the bar, holding a button or scrubbing can
never be interrupted by the timer.

## 2026-12-19 — The timeline is a control of ours, and the way out of a lock lives above the panel

Three failures on a real phone, each with a cause worth remembering.

A gradient drawable does not mirror itself. The side scrim was a drawable on a view that moves to
the other side in Arabic, so its dark end stayed on the left of the view, which in Arabic is the
inside of the picture. It is a small view that draws its own gradient from the edge it sits on now,
and the pixel scan is the same on both sides.

The unlock pill was inside the panel, and locking hides the panel, so the way out of a lock was
hidden by the lock. Anything that has to survive the panel being hidden belongs above the panel.

The timeline is not a SeekBar any more. A SeekBar cannot draw a buffered stretch, cannot show the
time being scrubbed above the knob, and cannot grow its knob on touch. It is a view of our own with
one height, so the row never changes size between states.

## 2026-12-19 — Mirroring is a property of the track, not of the drawing calls

The knob moved to the right in Arabic and the fill stayed on the left, because the fill was drawn
from the left edge of the view while the knob's position was already mirrored. Both now come from
one value, the end playback begins at, so they cannot disagree again. The tests sample the rendered
pixels on the track row and assert which side of the knob carries the amber.

## 2026-12-19 — The player's control set, and why live is not a recording

The transport is the centre of the picture, not a row at the bottom: a thumb reaches the middle of
a landscape phone without moving the hand that holds it, and every reference player puts play and
pause there. The skip interval is one number, kept in Settings, used by the buttons, the gesture
and the drawn numeral, because two intervals in one screen is a way to make a viewer distrust both.

Live is separated by capability, not by looks. A channel gets no timeline, no skip and no speed
because there is nothing behind the broadcast to seek into; pretending otherwise would be a lie the
screen tells every time someone drags it. Pausing a channel says "Paused · Resume live" and nothing
more, because that is exactly what happens: playback stops and comes back at the live edge.

Channel stepping reads the catalogue already on the phone instead of asking the server, so it works
on a slow link, and it stays inside the channel's own category, which is the list the channel was
opened from.

Icon legibility is a shape problem, not an opacity problem: a software shadow layer draws nothing
on a hardware canvas, so the outline is made by repeating the icon in a dark tint around itself. A
numeral inside an open ring needs its own ground, which is why the skip interval sits on a slate
disc rather than straight on the picture.

Channel stepping no longer depends on the screen that opened the channel. The player loads the
lineup itself, from the phone's cache and then from the panel, because a channel can be opened from
the home card, the guide or a resume row and zapping has to work from all of them. In live both
chevrons stay on screen and go dim rather than disappear: a control that vanishes reads as a broken
screen, while a dimmed one reads as "nothing there".

The channel list is a panel from the end edge, not a sheet from the bottom. In landscape a bottom
sheet leaves a strip of picture and you cannot see what you are watching, which is the whole point of
picking another channel without leaving the stream. It takes 42% of the width and opens from the
same edge as the row it was opened from: right in English, left in Arabic, resolved from the layout
direction rather than from a guess about which language is running.

The crash report is an allowlist, never a dump. It carries the app version, the Android version, the
device model, the exception type and up to eight code locations, and it cannot carry the exception
message, a URL, the provider's host or name, an account or a log, because an IPTV address contains
all of those. The handler writes the report and starts the crash screen in its own process, so the
screen that explains a crash does not need the process that just died, and every step of the handler
is guarded so it cannot fail while failing. Nothing is uploaded: the report leaves the phone only
when you share it.

Engine callbacks are not main-thread callbacks. libmpv reports its events from its own handler
thread, so every engine callback that can touch a view goes through one hop that runs inline when it
is already on the main thread and posts when it is not. This was learned the hard way: a live
channel that ExoPlayer refused and MPV then failed to open crashed the app with
CalledFromWrongThreadException from deep inside ViewRootImpl.requestLayout, and the report could not
name our own frame because the framework frames had filled it.

The crash report keeps the app's own frames first. A framework stack can be thirty frames deep before
it reaches our code, and the innermost frame under com.kiralcodes is the only one that says where to
look, so our frames are kept whole and the rest fill what is left.

The provider's episode title is data, not a label. Panels send one string that repeats the show name,
the season and episode markers and a title, so printing it raw puts the show name on every row and
the number on it three times. The title is parsed for SxxExx, the season grouping follows what the
title says rather than the panel's own field, and a placeholder like "Episode 1" is replaced by the
number in the reader's language instead of being shown as if it were a name.

Where you stopped is shown, not just remembered. Saving the position per episode per account was
already there; the show's page and the player's sheet now show how much is left on the row, and an
episode within a minute of its end counts as finished rather than something to continue. Resume is
the prominent action and Start over is a visible control beside it, because a hidden gesture is not
a choice.

A card in Continue watching opens the title, not the player. Tapping it used to start playback, which
made the row a set of play buttons and skipped the page that says what the title is. The card now
opens the film's or the show's own page and you choose to play there; a live channel has no page, so
it still starts on tap, and the play badge stays only on cards that play.

A season opens and closes, and the one you stopped in starts open. The page is a way back in, so the
season holding your episode is already showing and the rest are folded away with their episode counts
in view. The Continue button under the artwork exists for the same reason: one tap from the top of
the page to the second you stopped at, instead of scrolling a list to find the row.

A row that cannot be built says so. The trending row was drawn only when it had posters, and the
chart was only read once both catalogues had loaded in the same session, so a saved catalogue meant
the row never ran and an empty one meant it vanished - two different failures that both looked like
a row nobody had asked for. The row now always has its header, and under it either the posters, the
word that the chart is being read, the reason it could not be, or the honest statement that none of
today's chart titles are in the catalogue. A failure is kept on the phone with its reason, so the
next cold start says it too.

The chart is read per kind, not per session. Filtering the movies chart needs the movies catalogue
and nothing else, so gating the read on both catalogues was a dependency with no reason behind it -
and one that silently never fired on a phone whose lists were already saved.

The drawer's four rows belong to the account, not to the panel. Favorites, Trend Now, Recently Added
and Recently Watched are computed on the phone from what you saved and what you played, so they are
there before any panel answers and they never depend on a category the provider happens to publish.


## Refresh is a menu, and the interval is yours

The header refresh button opens a menu rather than firing a refresh: the last time the catalogue was
read, Refresh now, and the refresh interval. The interval is one setting for the whole app and the
choice is yours: every hour (default), every day, every three days. Picking one closes the menu and
applies at once, so the fixed one-hour rule is gone. Last-updated time reads in words, with Arabic
plurals, and the menu sits flush with the header edge on the reading side, clamped inside the screen.

## The hero moves by scrolling with the list, not by being resized (2026-12-21)

Two attempts at a collapsing hero were built and both were wrong on the phone. The first derived the
collapse from the list's scroll offset and changed the hero's height every frame; the offset moves
when the hero's room changes, so the state fed itself and the hero never came back on the way up.
The second kept the height change but made it a handful of steps, and computed the collapse distance
from the list's own range; the range changed as the hero shrank, so the distance changed with it, the
screen relaid out on every frame, and the list lost the drag entirely.

The rule from here: a collapsing header is part of the scroll, not a thing that is resized while the
list scrolls. The hero becomes the first item of the list, so it moves with the content for free and
nothing in the scroll path measures or lays anything out. Its fade and scale are applied to that one
item's drawing when it is bound and when the list moves, the sticky bar is driven by the header's own
top position, and each tab keeps its row and its offset because the list is never rebuilt to make the
hero collapse. 0.14.12 ships with the hero static; the rebuild follows this rule.

## What the details screens still need (2026-12-22)

Home is done: the hero is the list's first item, the bar is an overlay that cannot feed the scroll,
and the harness now proves it by opening a row's See All - the only page in the app long enough to
scroll - and asserting the hero leaves, the bar comes up with its own alpha and the rows padded under
it, and the top restores everything.

The series screen is not the same shape: its backdrop, title, buttons, cast and facts are a fixed
column above a list that holds only the episodes, so the page is not one scrolling surface. Making
the backdrop leave with the page means moving that whole header into the list as items, the same way
Home's hero moved. The film screen is closer - its backdrop already sits inside a NestedScrollView -
so it needs only the bar and the fade wired to that scroll.

Do them in that order, with the same test shape, and do not ship one of the two as "the details
screen".

## 2026-12-22 — One scroll, and the bar follows the backdrop's own position

Home and both details pages keep the artwork inside the scrolling page and decide the bar from the
backdrop's own bottom edge. A distance-based crossing was late, because a grid's scroll offset is an
average across its children; a collapse changed the layout inside the scroll callback, which is what
ate the gesture. Nothing about the layout changes on the crossing now, and the bar's short fade lets
rows pass under it instead of being cut off.

## 2026-12-22 — The Trending section follows the tab, the drawer does not

One chart is read once and filtered where it is drawn: shows on the Series tab, films on the Movies
tab. The drawer's own Trending screen is the whole chart, unfiltered, as it always was.

## 2026-12-22 — The bar floats, and it is solid, not glass

The navigation floats over the page as one capsule: four fixed destinations, every one labelled, the
active one in an amber pill, a hairline border, and a short fade above it. It is deliberately not a
translucent glass sheet: it sits over bright artwork on every screen here, which is exactly where the
3:1 contrast the icons and labels need disappears. The page keeps room for it on Home, both details
pages and search, and it clears the gesture area.

## 2026-12-22 — Clearing history is one store, and it clears resume too

Recently watched, Continue watching and where a title resumes all read the same list of recents in
the account's own file. Clearing history removes that list and nothing else: favourites, saved
accounts and the catalogue live elsewhere in the same file and are untouched. So a cleared title
does not resume, which is the consistent choice; a row that emptied while a title still resumed would
be a lie. Single-item removal is not built yet, and the list is stored item by item, so it is a
removal of one entry rather than a new shape.

## 2026-12-25 — The hero's wide picture comes from fanart.tv, by IMDb id

The panel sends a portrait poster and, for many titles, no wide picture at all. The hero used to
stretch that poster, which read as a mistake, and then showed only a band, which read as a bug.

So the hero asks for a wide picture in this order: the panel's own wide artwork, then fanart.tv,
then the designed band. The middle step needs an id both sides understand: OMDb turns the panel's
title and year into an IMDb id, and fanart.tv answers that id with a wide background. Checked
against the live service: the film endpoint and the show endpoint both accept an IMDb id (a film
by `tt…`, a show by `tt…`), so no TMDB id is needed anywhere in the chain. Nothing is guessed: no
OMDb match means no fanart.tv lookup, and no backdrop means the band.

The lookup runs after the screen is usable, only when the panel sent nothing wide, and what
arrives fades in over the band. A late answer for a hero that has already moved on is dropped.
Answers are cached on the phone for a week, misses included, so a hero that comes back around
costs nothing.

The key lives in a local `fanart.properties` that is never committed, and the build copies it into
the APK. The public repository carries no key; the app Kira installs has one. With no key the
middle step is simply off.

## 2026-12-25 — Keys live in Settings, never in the build

0.14.27 put the fanart.tv key into the APK from an uncommitted local file. That was wrong: the APK
is published on a public repository, so a constant compiled into it is published too, whatever the
repository holds. The gate ("move it to Settings before publishing") was the wrong shape for an app
that is published continuously.

From 0.14.28 both outside keys are the owner's, entered in Settings and read at runtime: OMDb's as
before, fanart.tv's beside it. The build compiles no key of any kind, and the check is made on the
shipped artifact, not on the source tree: the APK is unpacked and searched for every key value and
for the name of any constant that used to hold one. A key that leaked is rotated at the source, not
just removed from the next build.

With no key the artwork chain still runs as far as it can: the panel's artwork, then the band. The
outside steps are simply off, and the screen never shows an error for it.

## 2026-12-25 — A key change invalidates what the old key answered

A cache that outlives the key that produced it turns a fix into a mystery: a title looked up before
a key was pasted stays "no artwork" for as long as the cache lives, so pasting a working key appears
to do nothing. Remembered artwork answers are therefore filed under a folder named after both keys,
a change of either one starts from nothing, and a change clears the folder outright. A hit is kept
for a week; a miss for a day only, because a miss usually means the panel spells the title
differently, which a later pass with better data may fix.

Each key also has to be checkable on its own. The chain runs OMDb then fanart.tv, so a broken OMDb
key and a broken fanart.tv key look identical from the hero. Both fields carry a Test button that
makes one real call and answers in four states: works, rejected, add a key first, no answer.

## 2026-12-25 — A dimmed poster beats a bare band, and an initial beats an empty box

The hero's artwork order is the panel's wide picture, then the outside source's wide picture, then
the panel's poster enlarged and dimmed, then the designed band. The poster step came out when the
outside source was added, and its absence was visible: a title whose poster is in the row right
under the hero sat over an empty band. A portrait picture cropped across the hero, with a heavier
scrim over it, reads as artwork; the band is what shows when there is truly nothing.

Rows get the same treatment for the opposite reason: some titles arrive with no picture at all, and
an empty rectangle reads as a broken app. The cell draws the title's initial over a colour derived
from the title, so it looks made and stays stable for that title.

## 2026-12-25 — The panel's own wide picture comes first, and it is a list

The hero used to treat a show's cover as its wide picture, because that was the only field the app
read. The panel also sends backdrop_path on series, a TMDB wide image, and on his catalogue 43% of
shows have one. It is read now, first element when it arrives as a list, and it outranks everything
external: a picture the panel already has needs no key, no lookup and no network beyond the panel.

Measured on his real catalogue, the outside chain alone was never going to cover the hero: OMDb
resolves 65% of films and 49% of series on a first lookup, and Arabic titles fail about seven times
in ten, because OMDb's search does not know those names. fanart.tv then has a backdrop for only
about half of the ids that do resolve. That is why the panel's own field matters more than any
improvement to the external steps.

## 2026-12-25 — Ask the panel for a film's wide picture, one hero at a time

The catalogue row for a film carries a poster and no wide picture. The panel's detail call carries a
wide one for about one film in six, measured over forty of his films. Fetching it for 48,945 films
would be tens of thousands of requests for a picture most of them do not have, so the app asks only
for the film currently on the hero, remembers the answer (including "none") for a week, and never
walks the catalogue for artwork.

Bare Arabic shows are a different case, and the measurement closes it: for the 935 Arabic series
with no picture at all, the panel's detail call is empty too — no backdrop, no TMDB id, no cast, no
trailer. There is nothing to identify them by, so no matcher, however clever, can resolve them
without a source that understands Arabic titles. That is where a new provider would be needed, and
it would serve about 1.6% of the catalogue, which is why it is not being bought.

## 2026-12-25 — The hero's front layer is read from the views, never from a flag

The hero keeps two image layers so one picture can fade into the next. Which of them was in front was
tracked by a boolean that both the loader and the crossfade flipped, and the loader flipped it before
the picture had arrived. Two passes over the same hero therefore left both layers behind the band: the
picture had loaded, and the screen showed nothing. The front layer is now derived from the views
(visible and opaque wins), the swap happens once, inside the success callback, and a failure only
hides the layer it was loading into.
