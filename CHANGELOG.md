# Changelog

## 0.14.38 — 2026-12-26

- The film and show pages are rebuilt to the design Kira approved: the wide picture at the top, the
  title under it, then where he stopped in one card ("47 min watched · 85 min left", the bar, Resume
  and Start over), one row of quiet controls, the story with More, the cast, the facts as plain rows,
  and the other films beside it.
- A show's page opens on the season he is inside and lists its episodes: a tick for the ones he
  finished, the amber hairline and a bar for the one he is in, the length on every row, and the
  download control at the end of each.
- The picture at the top of both pages now follows the home hero's order: the outside source's wide
  picture first, then the panel's own wide picture, then its poster.
- Start over plays the title from the beginning and replaces the saved position.
- Nothing else in the app changed.
## 0.14.37 — 2026-12-25

- The hero now prefers the outside source's wide picture, which is the better-looking one, and falls
  back exactly as before when it has nothing: the panel's own wide picture, then its poster, then the
  band. The poster grid is untouched and stays on the panel's fast path.

## 0.14.36 — 2026-12-25

- The hero's picture can no longer end up on screen at zero opacity. The layer that is meant to be in
  front is now set visible and fully opaque in the same step, and the fade only ever runs on the
  picture being replaced, which is drawn above it. A rebind or the hourly refresh cancelling the
  animation can no longer leave the new picture invisible, which is what the diagnostic line showed:
  visible, with the bitmap in it, at alpha 0.00.
- The diagnostic line describes one hero attempt only: it starts fresh for each title and keeps a
  single draw step, so it fits on a phone.

## 0.14.35 — 2026-12-25

- The hero's picture is fetched and decoded first and then set on the layer in the same step as the
  swap, instead of loading straight into the view and swapping from a second callback. That is the
  one difference between the path a render can prove and the path the real Home was taking.
- The diagnostic line now records what the hero's layers are once the frame is laid out: which layer
  is meant to be showing, its visibility, its alpha, its size in pixels, the bitmap's own size,
  whether the band is drawn above it, and the hero's height. A picture that loaded and did not appear
  is one of those four facts, and the line says which.

## 0.14.34 — 2026-12-25

- A film's hero now asks the panel for a wide picture. The catalogue row for a film carries none, but
  the panel's own detail call carries one for about one film in six. Only the film on screen is
  asked for, never the catalogue, and the answer is remembered for a week either way, so a hero that
  comes back around costs nothing.
- The hero's picture now actually reaches the screen. It was loaded and then swapped out by the next
  pass over the same hero, because which layer was in front came from a flag that two places flipped.
  The layer is now chosen from the views themselves and swapped once, at the moment the picture is in
  the view. Proven by rendering the hero with a real bitmap and checking the pixels.
- The diagnostic line shows the last attempt only, and says "no year" when the panel gives none.
- Measured on his catalogue: films with a wide hero picture go from none to roughly 17% without any
  external service. Bare Arabic shows stay as they are: the panel's metadata for exactly those rows
  is empty, so nothing can identify them.

## 0.14.33 — 2026-12-25

- The hero uses the panel's own wide picture for a show. Every series the panel lists carries a
  backdrop_path with a real TMDB wide image, sometimes as a list rather than one string, and the app
  was reading only the portrait cover. Measured on his catalogue: 6,296 of 14,591 series have one,
  so 43% of his shows get a proper wide hero with no lookup, no key and nothing external.
- Films are unchanged: the panel sends no wide picture for them, so they stay on the poster and then
  the outside source.

## 0.14.32 — 2026-12-25

- Settings > About shows one line about the last hero artwork attempt: the title and year that went
  in, the cleaned name that was searched, whether OMDb returned an id and which one, whether
  fanart.tv had a backdrop, and whether the picture itself loaded. A missing picture can now be read
  off the phone instead of guessed at.
- A title lookup that finds nothing by name now falls back to a name search and takes the first hit
  of the same kind within a year, and the panel's own spelling is tried when the cleaned one misses.
  That is where punctuation and subtitle differences between the panel and IMDb used to lose.

## 0.14.31 — 2026-12-25

- The hero shows the panel's poster, enlarged and dimmed, when there is no wide artwork and the
  outside source has nothing for that title. A dimmed poster reads as artwork; a bare band does not.
  The band stays underneath in case the poster will not load, and a wide picture from the outside
  source still fades in over it when there is one.
- A title with no picture at all no longer leaves an empty rectangle in a row: the cell draws the
  title's own initial over a colour taken from the title, so the same title always looks the same.
  The panel sends nothing for some titles, and that is not ours to fix at the source.

## 0.14.30 — 2026-12-25

- The Outside data section has one Save for both keys, and a visible "Saved" beside it that stays
  until the next edit. Typing no longer stores anything by itself, so there is exactly one way to
  keep a key and one place that confirms it was kept.
- Test uses whatever is in the field: a key can be checked before it is kept, and when it works but
  is not saved yet the line says so instead of pretending it is in use.

## 0.14.29 — 2026-12-25

- Pasting a key now takes effect on the next open. Remembered artwork answers are filed under both
  keys, so a change of either one means the old answers, including "this title has none", are not
  consulted again; the cache is also cleared outright when a key changes. A remembered miss is kept
  for a day instead of a week.
- Each key field has a Test button that makes one real call to that service and says plainly what
  came back: works, rejected, add a key first, or no answer. The OMDb key is checked on its own,
  because the whole chain depends on it: without a valid one there is no IMDb id and no artwork,
  which until now looked exactly like a broken fanart.tv key.
- The two key fields sit together in one block: the label above each field no longer stretches its
  row, which is what left the empty gap between them.

## 0.14.28 — 2026-12-25

- No key is compiled into the app. The fanart.tv key now lives in Settings beside the OMDb one, is
  read at runtime, and a published APK carries neither. With no key the hero still shows the panel's
  artwork and, when there is none, its own band: nothing errors, nothing is missing.
- The key that was in 0.14.27 is retired. A fresh one is in the vault, and it goes in Settings.

## 0.14.27 — 2026-12-25

- The hero asks the outside source for a wide picture when the panel sends none. The panel's own
  artwork still wins; this only runs when there is nothing wide to draw, and what arrives fades in
  over the band instead of replacing it, so the screen is never empty while it waits. A title with
  no match keeps the band. Answers are kept on the phone for a week, misses included, so a hero
  that comes back around costs nothing.
- The key that unlocks that source is put into the build from a local file that is never committed:
  the repository carries no key and the installed app still has one.
- Settings > About credits fanart.tv for the artwork, in both languages.

## 0.14.26 — 2026-12-25

- The hero band is never empty. When no artwork can be drawn, it shows a designed backdrop in the
  app's own colours, lit from the top right, so the title and the buttons always sit on something
  that looks made rather than on black.

## 0.14.25 — 2026-12-25

- Download rows carry one action area: an amber play button, with the overflow beside it, at the same
  size and height on a film, a show and an episode. Delete lives in the overflow and still asks
  first; a show's overflow deletes its whole set.
- An episode inside an open show is named by its own line, not by the show again.
- "1 episode" is singular again.
- A Latin phrase inside a mixed Arabic title is isolated and cannot be split around the Arabic; the
  row wraps before or after it, never through it.
- The hero no longer re-binds itself on every small change, which was cancelling its own artwork
  load; a title with only a poster uses the poster as its backdrop, and a failed image never blanks
  the band.
- "Sort · Provider order" is gone from Home; the order control belongs to a category list.

## 0.14.24 — 2026-12-24

- Downloads, rebuilt as a place rather than a list. What is moving sits at the top under "In
  progress", with its speed; what is on the phone sits below under "Downloaded" with the total size.
  A show is one row that counts its episodes and opens to them, so a half-downloaded season reads as
  one thing. A stopped download keeps its reason on its own row.
- Downloads is in the top bar beside search and refresh, with an amber dot while anything is
  transferring. The drawer entry stays.
- A title that mixes Arabic and Latin is one paragraph in one direction, chosen from the script it
  mostly carries, so it wraps at words and never runs under the controls beside it. Applied to
  Downloads rows, film and series titles, the drawer and the player overlay.

## 0.14.23 — 2026-12-24

- The Downloads header no longer sits in the status bar. Every screen with its own header now takes
  its inset from the same helper, and a test walks each one with a real status bar height.
- The film page and every episode row say what has happened to that download: a check when the file
  is here, an amber download control while it is on its way, and the plain control when it is not.
- A running download shows its speed on the Downloads row, updating as it goes, and a finished or
  stopped row carries no speed at all. Small files read in MB or KB instead of "0 MB".

## 0.14.22 — 2026-12-24

- Downloads, experimental and marked Beta. A Download action on a film and on each episode puts the
  same stream the player would open into the app's own storage, where it plays with no connection.
  The Downloads screen lists what is on the phone, its progress, and a way to play or delete each
  one. The transfer runs in a foreground service with a notification, so leaving the app does not
  stop it. If the phone kills the app mid-transfer, the row says it stopped and why, and the half
  file is never offered as a finished film.

## 0.14.21 — 2026-12-23

- Live is one category at a time. The heading carries the category picker, a search inside that
  category, and the sort control; the channels under it are a grid of three to a row, each with its
  logo, its name beneath, and a heart that toggles the same favourite the channel rows use. Every
  category keeps the place he left it, and the newest channels keep their own row below the grid.

## 0.14.20 — 2026-12-22

- Clear watch history, in Settings under Watch history. It says what it does before it does it, asks
  first, and says when it is done. It empties Recently watched and Continue watching and removes the
  place each title stopped at, so nothing resumes where it left off. Favourites, saved accounts and
  the catalogue are not touched.

## 0.14.19 — 2026-12-22

- The thin light thread along the navigation capsule's edge is gone. It came from the hairline stroke
  and the elevation outline, which both draw a light rim over bright artwork. The capsule is one
  opaque fill now with a soft dark halo outside it, and no stroke and no elevation.

## 0.14.18 — 2026-12-22

- The navigation bar, taken through his review: the active pill wraps the icon only and stops clear
  of the label, the bar is taller with a smaller icon so all three have room, every destination is
  outlined except the current one which is filled, the capsule has a soft shadow and a lighter
  hairline, and the outer destinations have room inside the curve.

## 0.14.17 — 2026-12-22

- The navigation capsule's ends are true semicircles again: its corner radius is half its height, so
  it stays a capsule at every font scale instead of turning into a rounded rectangle as it grew.

## 0.14.16 — 2026-12-22

- Fixed the navigation bar drawing its labels on top of its icons and hanging below the capsule.
  The bar was pinned to a fixed height, and its items need more room than that, so the label was
  pushed up into the icon and the bottom of the item was left outside the capsule. The bar now takes
  the height its items need, and grows with the system font scale instead of squeezing.
- The top row takes the status bar inset again on every inset dispatch and after the artwork is
  attached to the list, so it cannot end up drawn under the clock.

## 0.14.15 — 2026-12-22

- The bottom navigation is a floating capsule now: one solid rounded bar over the page, inset from
  the sides and clear of the gesture area, with a short fade above it so rows pass under it instead
  of being cut off. Four destinations stay in their fixed places, each with its label, the active one
  in an amber pill with a filled icon.
- The page keeps room for the bar, on Home, on both details pages and in search, so nothing ends up
  hidden behind it.
- Tapping the tab you are already on takes you back to the top of it.

## 0.14.14 — 2026-12-22

- Home: the artwork is the list's first item now, so it scrolls away with the rows instead of
  collapsing in place. The bar takes the top the moment its bottom edge leaves the screen, has a
  solid background and a short fade beneath it, and nothing about the list's layout changes on the
  crossing.
- The details pages scroll the same way: the backdrop is part of the page, and the bar carries the
  show or film name.
- Search opened from the bar shows the field instead of an empty screen. The bar was left up by the
  scroll he opened the search from and it sat over the field.
- Trending Now is on the Series tab as well as Movies: shows on one, films on the other. The
  drawer's Trending screen still shows the whole chart.

## 0.14.13 — 2026-12-21

- Episode rows: the panel carries no episode name, only its code, so the name now comes from OMDb
  and the code sits small beneath it. When OMDb has no name for an episode, the code is the title
  once, as before, rather than repeated on both lines.

## 0.14.12 — 2026-12-21

- The scroll works again on Home and on the details screens. The hero's collapse changed its height
  inside the scroll callback, and the distance it collapsed over was read back from the list that
  was itself being resized, so the two fed each other: the screen relaid out on every frame, the
  hero jumped, and the gesture was lost. The collapse is off in this build - the hero and the
  backdrops stay whole while he scrolls - until it is rebuilt as a single scrolling container that
  moves the hero and the list together without a relayout.

## 0.14.11 — 2026-12-21

- Fixed a crash while the section was being stored: a title with no rating was written as a number
  that is not a number, and JSON refuses it, which took the app down from inside the save. A rating
  that is not a real number is now left out of the stored row, and the save itself cannot throw: a
  row that will not write costs the stored copy, never the app.
- The same rule is applied where a rating is read from the panel and where one is written for a
  title from OMDb, so a score that is not a number cannot enter the app in the first place.

## 0.14.8 — 2026-12-21

- The hero gives its room to the rows as you read down, on Movies and on Series. It shrinks and
  fades continuously with the scroll rather than disappearing at a threshold, and it comes back the
  same way on the way up.
- While it is collapsed a small bar holds the top: the app's name and the search, so nothing is
  lost when the artwork goes. The hero's own controls leave first, so the two never sit on top of
  each other.
- At rest the hero is exactly as it was: same artwork, same rotation, same dots.
- The details screens move the same way: the backdrop gives its room to the page as he reads down,
  a small bar holds the back arrow and the title while it is collapsed, and the backdrop's own
  controls leave first. At rest they are unchanged.
- The section is kept on the phone as it was worked out: each list's row, its count and when it was
  read. A cold start draws it from the disk in the first frame and only asks the network when what
  is stored is over an hour old, replacing the rows in place when they arrive. Tapping the section
  still asks for today's answer.

## 0.14.7 — 2026-12-21

- The section opens from what Home already worked out. Opening it used to read the catalogue off the
  disk, clean all of it again and ask all eight lists again, which on a large catalogue is seconds
  spent repeating what the screen behind it had just done. Home now hands its work over in memory,
  and the section draws at once and only then asks the network for anything stale.
- The line under a row counts that row's own posters again. A cap of twenty cards meant every list
  his catalogue held more than twenty of said "20 of 40", whichever list it was. The cap is gone;
  each row draws every title it counts.
- The section screen keeps its title clear of the status bar, like the app's other full screens.
- A rebuilt screen or a tab that comes back to Movies takes the rows that are already worked out
  instead of starting with an empty section of its own.

## 0.14.6 — 2026-12-21

- Trending Now no longer takes the app down on a large catalogue. The section used to clean the
  whole catalogue again for every one of its eight lists; it now cleans it once per screen and
  reuses that for all eight, and an exact name is looked up directly instead of walking the shelf.
  This is what crashed on a phone with a big catalogue: eight full copies of the catalogue at once.
- The section fails softly and visibly. A list that cannot be read no longer takes the whole block
  off Home: the heading stays and a line says today's lists could not be read, with a tap to try
  again. The section screen says the same instead of closing.
- Home says it is reading today's lists while it does, instead of leaving a gap that fills later.
- The crash screen keeps our own frames and four of the framework's around them, so the report is
  readable on a phone, and its report card scrolls with the heading and both buttons always in
  place.

## 0.14.5 — 2026-12-21

- A row draws every title its own line counts: "6 of 8 in your catalogue" now means six posters in
  the row, not five. The strip scrolls sideways when there are more than fit.
- The section screen behind See All and the drawer entry is covered by the suite: it opens, it
  lists the eight rows, and it is captured in both languages.
- The drawer entry carries no count: it opens a screen, it is not a list of its own.
- The Apple chart that fed the old single row is no longer read in the background; the row it fed
  is gone. Its screen test goes with it.

## 0.14.4 — 2026-12-21

- Trending Now: eight lists in one section on Movies, in this order - Trending this week, Netflix,
  Prime Video, Disney+, Shahid VIP, OSN+, HBO Max (US), Apple TV. Five posters per row, the row's
  name above them, and one quiet line under them that says how many of that list's titles your own
  catalogue holds ("6 of 8 in your catalogue").
- A title becomes a card only when the catalogue holds it: the name is matched after decoration is
  stripped, in English and in Arabic, and the year has to agree within one. A list with nothing you
  can open is left out rather than drawn empty, and a list that cannot be read today costs its own
  row and nothing else.
- Each list is kept a day and refreshed in the background, so the section is on the screen before
  the network answers.
- The single Apple chart row that sat on Movies and Series is gone: Apple TV is one row inside the
  section now, in the order above.
- The drawer's Trending Now opens the whole section on its own screen.

## 0.14.3 — 2026-12-21

- A length reads in the same order in every place and both languages. The meta line on a film or
  show page is now set left to right and starts at the same edge as the table cell below it, so
  Arabic shows the same three facts in the same order twice: "2024 · 2س 46د · Sci-Fi, Adventure"
  on the line, "2س 46د" in the table.
- An episode with no still and no backdrop no longer shows an empty dark rectangle. The thumbnail
  box is dropped and the number, the code and the length carry the row on their own; a still that
  fails to load hides the box the same way.

## 0.14.2 — 2026-12-21

- Built against the panel's real answer. His panel names episodes only by code ("McMafia S01E01"),
  and the code disagrees with its own numbering (episode 5 titled S01E06), so a row shows the code
  from the panel's season and episode numbers and never the panel's title when that title is only a
  code. A real title still shows.
- Episode titles, air dates, plots and scores come from OMDb: the show's IMDb id from its title and
  year, then one query per episode with the panel's own numbers. With no key the rows keep their
  code, running time and the show's backdrop, exactly as before.
- The Trailer button opens the panel's own video when it sends a YouTube id, in the YouTube app when
  it is installed, and falls back to the search only for titles with no id.
- A show's own cast and director from the panel are shown, and the details table carries the
  director and the episode count.
- The diagnostic long-press export is gone entirely: no toast, no copy, nothing to trigger by
  accident.
- Arabic lengths use Arabic units again ("2س 46د"), held in order by bidi isolation, and Play and
  Continue look the same: no glyph on either.

## 0.14.1 — 2026-12-21

- Opening the full Continue watching list no longer crashes. The list was pre-sized with an
  unlimited cap, which threw before a single card was added, so See all closed the app.
- One heading style on the film and show pages: Story, Cast, Details and More like this all read
  the same size and weight.
- A length reads the same in every place and both languages: "2h 46m" in the meta line and in the
  table, never a different order or a bare minute count.
- A film or show whose panel sent no year, runtime or genres takes those three for its line from the
  same source that filled the table below.
- Episode rows show their own still, the show's backdrop when the episode has none, and close up
  when there is neither.

## 0.14.0 — 2026-12-21

- Film and show pages carry the full details layout: backdrop, title, rating chip, Play and Trailer,
  Story, Cast, a details table and a row of more titles from the same category, each poster with its
  name underneath. A long press on either page copies the panel's own answer for that title, with
  the server and account scrubbed out, ready to paste into a message.
- Outside data fills gaps only. An optional OMDb key, pasted in Settings, fills a missing plot,
  rating, cast, director or writer; the panel always wins and an English plot never replaces Arabic
  text. The key is stored in the app's own settings, never in the build, so a published APK carries
  none and an update keeps whatever was entered. With no key the pages work from panel data alone.
- Dates are written DD/MM/YYYY everywhere, month names never appear, and runtimes are written one
  way: "2h 46m" or "58m". A length the panel sends as "1h 10m" now reads as 70 minutes instead of 1.
- Episode rows show the episode's own still (the show's backdrop when it has none, nothing at all
  when neither exists), its name, the date it aired and two lines of what it is about, beside the
  number and the running time. Rows the panel has no plot for keep their name and length and lose
  nothing else.
- Trailer opens a YouTube search in the YouTube app when it is installed and in the browser
  otherwise, and only appears when there is a title to search for.
- Cast cards are one equal-height band with the text on the reading edge in either language.

## 0.13.1 — 2026-12-21

- A show reached from Continue watching now carries the show's own id, so its hero line gets the
  episode count as well: "S1 E2 · 26 min · 3 episodes". The count was being asked for and kept
  under the episode's id, which the card never read back.

## 0.13.0 — 2026-12-21

- Continue watching holds one card per show, not one per episode: the episode watched last stands
  for the show, with its own progress, and the row is still ordered by when you last watched. A film
  is still one card of its own.
- Opening a show lands on where you got to: the page opens the season holding your episode, scrolls
  to it, marks it with its progress, marks the episode straight after it as Next, and marks the ones
  that ran to the credits as Watched.
- A show's hero no longer collapses to a bare title. When the panel sends no rating, genre or
  synopsis for a show, the facts line is filled with what is known: the episode you stopped in, the
  time left on it, and how many episodes the show has. A show's genre and synopsis are read from the
  panel once and kept on the phone, the same way a film's are.

## 0.12.2 — 2026-12-21

- The hero turns by hand again. The drag was being lost before it reached the hero: nothing under
  the artwork was clickable, so the down event was never taken and every later move went nowhere.
  The hero now takes the gesture itself, watches every event before its children, and tells the page
  not to intercept once a drag is clearly sideways. A slow drag counts as well as a flick: it is the
  distance that turns the slide, not the speed, and a swipe that starts on the artwork, on the title
  or over the buttons all work.
- Tests now drive the gesture the way a finger does, through the window and down the real view
  hierarchy, instead of calling into the hero: a drag on the artwork, on the title and over the
  buttons each turn the slide, a drag back returns the first one, and a vertical drag leaves it
  alone.

## 0.12.1 — 2026-12-21

- The hero's synopsis and title now take their direction from the words themselves, while staying
  on the layout's reading edge. An English synopsis under the Arabic interface reads left to right,
  wraps normally and keeps its full stop at the end, instead of opening with the period on the right.
  A Latin title is not reordered either. The facts line stays isolated per fact.
- The Continue button carries the time left in hours and minutes ("Continue · 2h 10m", "متابعة ·
  2س 10د") rather than a long "minutes left" label, and the hero of a title already in progress
  keeps its rating, year, genre and synopsis.

## 0.12.0 — 2026-12-21

- The hero is rebuilt to the approved design: the artwork runs full bleed from the top of the
  screen, under the header, and melts into the page at its foot so there is no visible box edge.
- Over it, on the reading edge: the title, a row with the rating in an outlined amber chip, the year,
  the genre and the running time, two lines of the synopsis, then Play and Details. Play carries on
  from where you stopped and says so, with the time left on the button. Details opens the title's
  own page. A hairline bar along the hero's bottom edge shows how far in you are, and the page dots
  sit centred underneath it.
- No rating means no chip: the line starts with the year.
- The hero turns itself every seven seconds, with a slow Ken Burns zoom and a crossfade, and the
  text fades in with each slide. It can also be swiped left and right by hand, and it holds still
  while a finger is on it or the page is scrolling, picking up again after a swipe or a moment of
  stillness.
- What it shows is what is nearest you: what you are in the middle of, then the chart, then the
  newest titles.
- A title with no artwork gets a gradient built from its own colours with its title large on it,
  instead of an empty black box.
- Arabic: everything mirrored, the text on the reading edge, the resume bar filling from the right,
  the buttons mirrored, and the facts line isolated so Latin words and Western digits keep their
  order.
- The catalogue now keeps each title's rating, year, genre and synopsis, so the hero has its facts
  the moment the app opens; a movie's genre and running time are read from the panel once and kept.

## 0.11.0 — 2026-12-21

- The refresh control now opens a menu instead of firing a refresh: the last time the catalogue was
  read, Refresh now, and the refresh interval. It pops under the icon over a light scrim, closed by
  tapping outside or the icon again.
- The interval is your choice and one setting for the whole app: every hour, every day or every three
  days. Picking one closes the menu and takes effect at once; the fixed one-hour rule is gone.
- The last-updated line reads in words in both languages ("Last updated 5 min ago" / "آخر تحديث قبل
  5 دقائق"), and says "لم يتم التحديث بعد" when the catalogue has never been read.
- Arabic menu fixes: the same row heights and padding as English, the chosen interval's check on the
  leading (right) edge with its label pushed in, no diacritics anywhere, and the menu flush with the
  header edge on the reading side, clamped inside the screen.

## 0.10.1 — 2026-12-21

- A row's own list is the app's own grid, not one giant column. Continue watching, Favorites List,
  Recently watched and every See All draw the same poster-sized card the home rows use, three across,
  keeping the progress bar and the time left. No list in the app is a single full-width column any
  more, so four titles no longer fill the screen with blown-up artwork.

## 0.10.0 — 2026-12-21

- The structure is the agreed one: a tab opens its Home, a category is a branch off it, and the
  drawer is the only way into a category.
- Home carries Continue watching, Trending and Recently added, in that order. On Live, the channels
  you watched last take the first row's place.
- A category opens its own screen: its name and count as the heading, the row you left off in, then
  that category's titles, a page at a time as you scroll.
- The drawer is the search, Favorites List, Recently watched, then the categories.
- The category strip and the All row are gone: nothing in the app is called All, and no screen holds
  or loads the whole catalogue. Recently added stays a capped window and is worked out once when the
  catalogue arrives instead of on every draw.
- The Arabic plurals, the RTL alignment of every list row and the folding hero from 0.9.1 are kept.

## 0.9.1 — 2026-12-21

- A category opened from the strip is that category's own screen: its titles from the first row,
  instead of the tab's home rows with the section somewhere below the fold.
- A hero with no artwork folds to the top bar instead of standing at full height as a black block.
  Every screen now opens on its heading, whatever the featured title's artwork is.
- Arabic "minutes left" follows the number: "بقيت 9 دقائق" for three to ten, "بقي 12 دقيقة" above
  that, "بقيت دقيقة" for one. The same plural is used everywhere the time left is printed: the home
  rows, the show's page, the episode list and the player's sheet.

## 0.9.0 — 2026-12-21

- A category strip across the top of every browse screen: one line of the drawer's own sections,
  the one you are in as an amber pill, the rest as outlines. A section is now one tap from the screen
  you are on; the drawer keeps the search and the full list.
- All is its own screen, not the library: Continue watching, Trending on Apple TV, Recently added,
  Recently watched and the best rated. The per-category shelves are gone from it, because the strip
  is now the way into a category and the first screen should not be the whole catalogue.
- The app opens where you left off: the last tab and the last category are kept per account, and the
  saved catalogue is what it opens from. Nothing waits on the network.
- Recently Added is a window again: the newest titles only, capped at sixty, and the drawer's count
  says that number instead of the size of the catalogue.
- A row's own list (Continue watching, Favorites List, Trend Now, and the rest) loses the dead black
  block above it, carries one heading instead of the same words twice, and every card in it is the
  same 16:9 crop.
- The line under a card in those lists takes the same edge as its title in Arabic.

## 0.8.1 — 2026-12-21

- The line under a poster sits on the same edge as the title. In Arabic the title took the reading
  edge and the year under it stayed against the left edge of the card; both now state their
  alignment and text direction, in the poster grid and in the home rows alike.
- Nothing else changed from 0.8.0.

## 0.8.0 — 2026-12-21

- The trending row is on the screen again, and it can no longer disappear. The row was only built
  after both the Movies and the Series catalogue had been read in the same session, so on a phone
  whose catalogues were already saved it never ran at all - the row was missing, not empty. Each
  kind is now read against its own catalogue as soon as that catalogue is on the phone.
- A chart that fails leaves a line instead of a hole. If the feed is slow, refused, empty or full of
  titles you do not have, the row is still there with what happened in words ("Couldn't read
  today's chart - HTTP 500. Tap to try again"), and a tap reads it again. A saved chart shows at
  once while the new one is being read, and the last result is kept on the phone so the row can
  still say it after a restart.
- The chart has its own deadline: fifteen seconds and one retry, instead of the catalogue's minute
  and a half and three, so a slow feed never holds the row.
- The drawer opens with its own four rows above All and the panel's categories, each with its own
  count: Favorites List, Trend Now, Recently Added and Recently Watched. Each opens its own list in
  the content area with a way back. Favourites finally have somewhere to gather: a heart tapped on a
  film, a series or a channel resolves against the catalogues on the phone.
- Settings carries a "Trending chart" line: when it was last read and how many titles it held, or
  when it failed and why, with a tap to read it again.

## 0.7.9 — 2026-12-21

- The chooser's rows mirror in Arabic. Each row is now the app's own two-line row - the entry, then
  the category under it - aligned to the reading edge of the layout, so in Arabic the text sits on
  the right like the title above it, instead of against the left edge as it did.
- The channel panel's rows and the category drawer's rows were checked the same way and now state
  their alignment and text direction explicitly, so no list in the app depends on a default that
  happens to be right.

## 0.7.8 — 2026-12-21

- The chooser is in the app's own colours: a dark panel with amber actions instead of the grey
  Material dialog, so it reads as part of Mega Player rather than a system prompt.
- Nothing else changed. "Top rated" and every other label this work touched already had an Arabic
  resource; the English label in the earlier capture came from the capture's own fixture, which now
  reads the app's string too.

## 0.7.7 — 2026-12-21

- Trending on Apple TV: a row at the top of Movies and Series, filled from Apple's public storefront
  chart and showing only the titles your own catalogue holds. Nothing is padded: a chart title with no
  entry in the catalogue never appears. The row is labelled with its source because that is what it
  is - what people buy and rent on Apple TV in that storefront - and it is read once a day and kept
  on the phone.
- A chart title often answers to several entries in a panel ("Shelter", "Take Shelter", "Gimme
  Shelter", "Shelter in Place HD"). Tapping the poster lists every match with its category and you
  pick; nothing is chosen for you. Matching cleans the panel's decoration off a title (parentheses,
  "مترجم", quality tags, years) and uses the year to order the matches.
- The chart request carries nothing about you: no account, no server, no catalogue terms, only the
  storefront. Filtering happens on the phone against the active account's catalogue, and each account
  keeps its own copy, so a title that exists only in one account never appears in another's row.
- Browsing Movies or Series now reads as shelves: Top rated, then one row per category with its
  count beside the name, instead of one long grid. Picking a category from the drawer still gives the
  full grid for it.
- The panel's TMDB id is read and kept wherever the panel supplies one, so matching can become exact
  instead of name-based once a keyed source is added.
- Arabic: a closed season's chevron now mirrors and points left, into the page.

## 0.7.6 — 2026-12-20

- One number system in the Arabic UI. Android formats "%d" with Arabic-Indic digits under an Arabic
  locale, so the Arabic show page read "بقي ٢٩ دقيقة" on a row whose badge said "3", two systems a
  few pixels apart. Every count the app formats now uses Western digits in every language: the time
  left, the running time, the season and episode numbers and the episode counts.

## 0.7.5 — 2026-12-20

- Continue watching is a way back into a title, not a play button. A card for a film or an episode
  now opens that title's own page - artwork, synopsis, the episode list - and you decide there
  whether to play; playback no longer starts from the row. Live channels have no such page, so they
  still start straight away, and only they keep the play badge on the card.
- The show's page was rebuilt around getting back in one tap. The season you stopped in opens by
  itself and the rest start closed; a tap on a season header opens or closes it, and each header
  says how many episodes it holds. Episode rows carry the number, the name and the running time,
  and the episode you stopped in keeps its amber number, a bold name, a progress line and how much is
  left, so it is visible without opening anything.
- A Continue button sits directly under the artwork, reading for example "Continue S1 E3 - 29 min
  left", and starts that episode from your saved second. It only appears when there is a position to
  continue.
- Arabic: the sheet and list rows now mirror their text, so an Arabic row reads from the right like
  the header above it.
- The episode marker also parses when a panel writes it with Arabic-Indic digits.

## 0.7.4 — 2026-12-20

- The episode list was rebuilt. The provider's title is taken apart instead of printed raw: the show
  name came off every row, the season and episode come from the SxxExx markers in the title itself,
  and one line per episode carries its number and its name. When the provider only sends a
  placeholder like "Episode 1", the row says "Episode 1" in English and "الحلقة 1" in Arabic rather
  than inventing a name.
- Seasons are grouped under a header each, so the numbering that restarts makes sense, and the rows
  are 52dp so more than eight episodes fit on a screen. The player's Episodes sheet parses and groups
  the same way.
- Where you stopped is visible on the show's page: the episode you were in shows a thin amber progress
  line and "29 min left", and one tap continues from that second. The same line appears in the
  player's Episodes sheet. An episode within a minute of its end is finished, not something to
  continue, so it does not come back as Continue at the credits.
- The player offers Start over beside Info when it resumes, so the way back to the beginning is a
  control you can see. Resume itself is unchanged: per episode, per account, saved every five
  seconds and on pause, background and leaving, on the phone only.

## 0.7.3 — 2026-12-20

- Fixed a crash on live channels: `CalledFromWrongThreadException`, a view touched off the main
  thread. libmpv reports its events from its own thread, and the player's engine callbacks changed
  views straight from them. Every engine callback, the playing-state change and the live lineup's
  landing now go through one main-thread hop, and a test fails if a callback is wired around it.
- The crash report keeps the app's own frames. A framework stack can be thirty frames deep before
  it reaches our code, and the old cap filled up on `ViewRootImpl` frames, so the report named
  nothing of ours. Frames under `com.kiralcodes` are now kept whole, the rest fill what is left, and
  the cap rose from eight to twenty-four.

## 0.7.2 — 2026-12-20

- The seek knob is a whole circle at every position. It was drawn centred 1px above the bottom of
  its view, so the lower half fell outside and got cut flat on a real phone.
- Zapping works in live however the channel was opened. The player loads the lineup itself, from
  the phone's cache and then from the panel, instead of depending on what the screen that opened
  it happened to pass. Both chevrons are on screen from the first frame, dimmed while the lineup
  loads, and dimmed rather than removed when a channel genuinely has no neighbour.
- A channel list inside the live player: a panel in from the end edge, 42% of the width, so the
  stream stays in view beside it. Numbers, the channel now playing marked in amber, a search field
  on top that matches a name or a number, and one tap to switch the stream in place. It mirrors
  with the language: right in English, left in Arabic.
- The engine chip only appears when the fallback engine takes over mid-film, and Info names the
  engine and the rating source instead of printing the stream address.
- The provider's rating reads as one decimal, "★ 7.0", and shows nothing when the provider sends
  none.
- A crash shows a screen instead of a silent close: what broke and where, a preview of the exact
  report, and Copy or Share. Nothing is uploaded. The report is an allowlist (app version, Android
  version, device model, exception type, up to eight code locations) and never carries the
  exception message, a URL, the provider's host or name, an account, or a log. It runs in its own
  process, and Settings opens the same screen without waiting for a crash.

## 0.7.1 — 2026-12-19

- The skip pill after a double tap stays inside the safe edge on both sides, with a real inset
  instead of running under the screen edge, and no longer sits on the volume rail.
- The Episodes sheet says Episodes in its header instead of borrowing the tracks sheet's title.

## 0.7.0 — 2026-12-19
## 0.7.0 — 2026-12-19

The player grew a transport, and live stopped pretending to be a recording.

- Play and pause sit in the middle of the picture, larger than anything else on the screen, and
  turn into Replay at the end of a movie. Pause while buffering still shows pause, so the button
  never lies about the intent.
- Fifteen seconds back and fifteen seconds on, as arcs at either side of play/pause with the
  interval drawn inside them on a slate disc so the number reads on any picture. The interval
  comes from the Settings value, so the buttons, the double tap and the arc all agree. The old
  ten-second button is gone.
- Double tap the picture: the outer third on either side jumps back or forward and says what it
  did, in a pill that shows the signed jump and the time you landed on. Tapping the same side again
  inside 650ms adds another step from the pending target rather than from the lagging position.
  The middle of the picture does not seek, and a linear channel ignores the gesture entirely.
- Swipe up or down on the outer thirds to change brightness or volume without leaving the picture;
  the rail label follows the swipe.
- The rails moved apart: brightness and its percentage on the start side, volume on the end side,
  each with real space around its icon and its label. Labels are measured against their own text
  at 0, 3, 73 and 100 percent at 200% font, in both languages, and a test fails if one would clip.
- Lock moved out of the utility row into the header end, where a thumb does not rest on it. The
  utility row is Audio & Subtitles, TV Guide, Episodes and Next episode, each shown only where it
  can do something: the guide on live, the episode pair on series.
- A series can move to the next episode from the player without going back to the series screen.
- Speed lives in the Audio & Subtitles sheet, for on-demand only, and never appears on a channel.
- Live channels have no timeline, no skip and no speed. The centre slots hold previous and next
  channel instead, stepping through the channel's own category in the catalogue's order, offline,
  and stopping at the ends rather than wrapping. Pausing a channel replaces the now-playing line
  with "Paused · Resume live" and takes the red dot away; there is no buffer and no pretence of one.
- Fullscreen is a real immersive toggle now: the system bars go and come back without touching the
  picture or the position. The orientation lock is a setting of its own in Settings.
- Auto-hide waits four seconds, and stays up while a finger is on the screen, a sheet is open, the
  stream is paused or the screen is locked.
- Text and icons keep a dark edge so they read over a white or bright picture without bringing the
  panel back, and the timeline is a screen-reader adjustable that announces the position and steps
  by the same interval as the buttons.

## 0.6.7 — 2026-12-19

- The watched part of the timeline sat on the wrong side of the knob in Arabic: the fill was
  measured from the left edge of the track instead of from the end playback begins at, so with
  12:04 of 1:58:30 played the amber covered almost the whole bar and the slate sat in the last
  sliver. The fill and the buffered stretch are now measured from that starting end, so in Arabic
  the amber runs from the knob to the right edge and the slate covers everything to its left. Two
  tests read the drawn pixels and fail if the fill does not follow the knob in either direction.

## 0.6.6 — 2026-12-19

The three defects found in 0.6.5, and a timeline worth dragging.

- The side scrim no longer runs backwards in Arabic. A gradient drawable does not mirror itself, so
  in Arabic its dark end sat on the inside of the picture. It is drawn by a small view now that puts
  the dark end on the screen edge and fades to nothing inward, whichever side it sits on.
- Locking cannot leave a screen with no way out. The unlock pill and the "tap to unlock" hint were
  children of the panel, so hiding the panel hid them too; they live above the panel now. The pill
  stays in the corner while locked, a tap brings the hint to the middle of the picture, and the
  first lock shows it by itself.
- The sliders have one fixed height and one fixed place, in every state, with a fixed gap to the row
  below, so the percentages never land on the timeline. A test measures the slider column, its
  labels and the row beneath in the bright, dark and pillarboxed cases and fails if they move.
- The timeline is its own control: a thick track with rounded ends, the watched part in amber and
  the rest in slate, the buffered stretch ahead of the knob in a faint tone, and a larger knob that
  grows while it is held. While dragging, the time you are scrubbing to shows in a small slate pill
  just above the knob, with the elapsed time and the duration still at the ends, and the ten-second
  jump back stays beside the elapsed time. It mirrors in Arabic, drag direction included.

## 0.6.5 — 2026-12-19

Three defects found on the phone in 0.6.4.

- The black rectangle is gone. The panel's scrims are now full bleed and fade all the way to
  transparent: one at the top behind the header, one at the bottom behind the timeline and the
  buttons, and a short one at the side the sliders sit on, which fades from that edge inward in both
  directions of writing. Nothing has an edge on the picture any more.
- The timeline is back, and it stays. The overlay carries the position, the seek bar, the duration
  and a ten-second jump back for a movie or an episode; a live channel shows no timeline. The
  auto-hide timer is 3.5 seconds, and it no longer fires while a finger is on the seek bar, while any
  control is being touched, while the stream is paused, while a sheet is open, or in picture in
  picture. Letting go restarts it, and a tap on the picture always brings the whole panel back,
  timeline included.
- Locking cannot trap you. The unlock pill stays in the corner the whole time the controls are
  locked, and a tap anywhere on the picture brings up a pill in the middle of the screen that says
  "Tap to unlock" («اضغط لإلغاء القفل»); either one unlocks. The first time you ever lock the player
  the hint shows by itself.
- The seek bar's fill and the jump-back arrow mirror with the layout in Arabic, and nothing sits
  under the cutout or the gesture bar on either side.

## 0.6.4 — 2026-12-19

The player overlay, in the language of the reference player.

- One overlay instead of a title bar and a row of buttons: a back arrow, the red live dot with the
  channel name and the programme that is on, the engine chip, and fullscreen across the top;
  brightness and volume as two thin vertical sliders on the left with their percentages; and one row
  at the bottom with Lock, Audio & Subtitles, TV Guide and Info.
- The four buttons share one style, one height and one surface: a solid slate pill with a hairline
  border, so they read the same over the picture and over the black bars of a 4:3 channel. The old
  row was filled with 40% black, which disappeared entirely on a letterboxed broadcast; that is what
  looked like a missing background on the phone.
- The panel takes the safe insets on every side, so nothing sits under the gesture bar or the cutout
  in either landscape direction, and the channel name has one line with the programme under it
  instead of a duplicated meta line.
- Tap on the picture shows the overlay, a second tap hides it, and it hides itself after three and a
  half seconds. It stays up while the stream is paused, while a sheet is open, and while a finger is
  on a slider. Lock hides everything but the unlock button, and a tap cannot bring the panel back
  while it is locked.
- Audio & Subtitles is one sheet with both kinds in it, as a proper sheet with section headers and a
  tick on the current track, instead of a list of text lines. TV Guide opens the provider's EPG for
  the channel that is playing, with the current programme marked. Fullscreen lets the phone turn
  upright and locks it back to landscape.
- The built-in player's own controller is off, so there is one set of controls on the screen and not
  two.

## 0.6.3 — 2026-12-19

The search screen, and the defect it fixes.

- Search is now its own screen, as designed: a back arrow and the field pinned under the status bar,
  then the results underneath. Each heading carries how many matches it has (Channels 3, Movies 12),
  channels stay the dense rows they are on the home, and movies and series are posters three across.
  The hero, the count line, the sort control and the bottom bar are all out of the way while it is
  open, and the screen starts empty instead of showing the home rows under the field.
- One movie result no longer takes the whole width of the phone. Results are laid out in the
  three-across grid whichever tab the search was opened from; a single hit was falling into the live
  tab's full-width list. A test measures the poster it finds and asserts it is at most a third of the
  list.
- The back arrow and the system back both leave the search and put the home back as it was; the × in
  the field only clears what was typed.
- A search poster carries the same second line as the grid it belongs to (year and rating for a
  movie, year and genre for a series) instead of arriving bare.
- The field's hint names what a search covers, in both languages.

## 0.6.2 — 2026-12-19

- Search is a state of the home screen, not a row under the hero. Its own header sits at the top
  under the status bar, the hero, the count line and the bottom bar all step out of the way while it
  is open, and the results begin underneath it. In 0.6.1 the status bar inset was pushed into the
  44dp field row, which collapsed the field and left the home content showing through.
- A test opens search on the real activity and asserts the header is at the top of the window, the
  hero and the bottom bar are gone, the field is focused with real height, and typing shows matching
  results only.

## 0.6.1 — 2026-12-19

Fixes from the first day on a real phone, plus the moving hero.

- Search opens again. Tapping the icon brought the keyboard up over the home screen with no field
  and no results: the window was panning for the keyboard while the field was still laid out below
  the hero. The window resizes now, the hero leaves the layout first, and the field takes focus on
  the next frame. A test opens search on the real activity and checks the field is on screen,
  focused and has room.
- Search covers every kind on the first keystroke: the movies and the series are read from the phone
  (or asked for once) instead of only existing after their tabs had been opened.
- The hero rotates through the first three Recently added titles that have artwork, in the row's
  order, every 6 seconds: a 600ms crossfade on two layers, a slow 1.06 zoom while a title is up, the
  title, meta and Play animating in, and three page dots. A touch stops it and it resumes 8 seconds
  later, it stops when the screen is not visible, and it is off when the system asks for less motion
  or when the new "Animated hero" switch in Settings is off.
- A live hero no longer draws a broken-image glyph: no logo means an empty slate, a logo means the
  logo sharp over a soft, enlarged copy of itself.
- "LIVE NOW · Live" reads just "LIVE NOW" when the category repeats the label.
- Continue watching no longer repeats the time left ("★ 4 · 87 min left · 86 min left"): the saved
  line is cleaned on display and a resumed title no longer stores it again.
- Continue watching cards are 2:3 tiles with a two-line title, so the poster is not cropped and the
  title stops clipping mid-word.
- The player carries the engine chip, and Audio, Subtitles, Aspect and Info: the audio and subtitle
  sheet lists what the stream really has with the current one checked, Aspect cycles fit, zoom and
  fill, Info names the engine, the title and the URL.
- The update prompt is a card: the app mark, the new version, what changed, one amber button.
- Empty and offline states carry an icon, a title, a line of explanation and an amber retry.

## 0.6.0 — 2026-12-19

The Artwork Led redesign, screen by screen, on the direction approved in Stitch. Everything 0.5.1
does is still here: both engines with the MPV fallback, the Playback settings, the 10-second seek and
the update check on every open.

- Every home opens with an artwork hero: the channel logo on the slate for live, the poster for a
  movie or a series, the title, one line of meta and a single amber Play button. The search moved
  into the hero's top row, so there is no second bar under it.
- The lists under the hero are dense again: 64dp channel rows with a 40dp logo, the name and its
  category on two lines, the red dot and LIVE, and a 1dp divider. Poster cards are 2:3 tiles with
  the title and the year under them, without the heart that used to sit on every card.
- The bottom bar is flat: no active pill, 22dp icons, a 10sp label, amber on the current tab.
- The drawer rows carry their count and a divider, and the row you are in is tinted.
- Settings is grouped into cards: the account, Playback, Appearance and language, Storage and About,
  with 52dp rows, values, chevrons and switches. Storage shows the real cache size and clears it.
- Accounts is a list again: name, server, expiry, a check on the active account, an overflow that
  edits it, and Add account at the bottom.
- Adding an account has a Test connection button that says Connected, with the account and its
  expiry, before anything is saved.
- Search covers every kind at once: the channels, the movies and the series that match, each under
  its own heading, so a name is never missed because it sat in another tab.
- New: a movie's own screen, with the poster as the hero, the panel's plot and cast, one Play
  button and the other movies from the same category.
- New: channel info, with what is on now and how far through it is, then the rest of the day's
  schedule. It reads the provider's EPG (get_short_epg and get_simple_data_table) and marks the
  current programme. Long press a channel row to open it; a tap still goes straight to the player.
- The launch screen shows the app mark on the dark background while the app starts, on every
  Android version, with no extra wait.

## 0.5.1 — 2026-12-19

- MPV has its own small control row now (back, play/pause, forward), shown when the stream is
  playing in the second engine, so the seek step applies there too.
- The Settings screenshot that ships with the app now prints the build's own version; the app itself
  already read it from the build, so About never showed a stale number on a device.

## 0.5.0 — 2026-12-19

Two engines, so a stream that one refuses plays in the other.

- The built-in engine (Media3 ExoPlayer with every extractor and the FFmpeg audio decoders) stays the
  default. When it cannot open a stream, the same URL, the same second, the audio language and the
  subtitle language are handed to MPV, which carries its own demuxers and decoders.
- The switch is quiet: one small line says it moved to the second player, and it fades on its own.
- If MPV cannot open the stream either, the screen says so and keeps the position saved, so the title
  resumes where it stopped once the provider or the file is fixed.
- A Playback section in Settings: player engine (Automatic / ExoPlayer / MPV), auto-play next episode,
  picture-in-picture, seek step, audio passthrough, hardware-accelerated decoding, SSA/ASS subtitles.
- Finishing an episode rolls into the next one at 00:00, and Continue watching follows it.
- Picture-in-picture when leaving the player.
- arm64 only: 32.5 MB with both engines, against 54 MB with VLC as the second engine.

## 0.4.2 — 2026-12-19

The first half of the player work: sound where there used to be none.

- The FFmpeg audio decoders are in the player, so AC3, EAC3, DTS and MP2 tracks inside an mkv or a
  live mpeg-ts channel decode in software instead of failing.
- A hardware decoder that refuses a stream now falls back to software before the stream is called
  broken.
- Engine upgraded to Media3 1.11.1, which brings every extractor ExoPlayer ships (mkv, mp4, ts, avi).
- Android 8.0 (API 26) or newer, and the APK is arm64 only, which keeps it small.
- No external player: everything stays inside the app.

## 0.4.1 — 2026-12-19

Movies that would not play: we were asking the provider for a .mp4 file for every movie.

- The provider gives each movie its own container extension (mkv for most Arabic films, mp4 for
  others). That value now travels from the catalogue, through the saved copy on the phone, into the
  playback URL, so an mkv title is opened as .mkv.
- Movies opened from Continue watching carry the right extension too, and an entry saved before this
  fix corrects itself on the next attempt by asking the panel for that title's own VOD info.
- The player now says what actually happened: the provider has no working link for the title, or the
  stream is in a format the built-in player cannot open, instead of one generic line.
- Episodes already used their own extension and are unchanged.

## 0.4.0 — 2026-12-19

Several accounts, and the home rows from the approved design.

- Accounts: a card grid with the initial, the name, "Xtream Codes", the expiry and a gear on every
  card, the active card outlined, and a dashed tile to add one. Reached from the profile menu only;
  the app never opens on this screen.
- Add or edit an account with a real connection test: nothing is saved until the provider accepts the
  login, so every card on that screen works. Removing an account asks first and deletes its saved
  lists and resume positions with it.
- Profile menu from the account chip: the active account block, Switch account, Manage accounts,
  Refresh playlist and Settings, exactly as drawn.
- Every account is kept apart: its own saved catalogue, favourites, recently watched and resume
  positions. Two subscriptions on the same phone never read each other's data.
- Home rows on Live, Movies and Series, in this order above the section: Continue watching (wide tile
  with the progress bar, opens at the saved second), Recently added and Top rated, each capped at
  twelve with See All opening the full list. Rows with no data for that tab are left out: live has no
  ratings, so Top rated does not appear there.
- Resume: the player writes the position to the active account every five seconds and on leaving, and
  reopening starts at that second. A title past 95% drops out of Continue watching.
- Search moved to its own full-width row under the title, searching inside the current category.
- Sort on Movies and Series: provider order, name A–Z, top rated or recently added.
- Favourites: a heart on every channel row and every poster, filled amber when it is on.
- Refresh playlist in the profile menu clears this account's saved catalogue and fetches it again.

## 0.3.1 — 2026-12-19

The catalogue stays on the phone, so opening the app no longer waits for the provider.

- Channels, movies and series are saved on the device per account, and the next start shows them at
  once with their categories and counts. No loading screen when a saved copy exists.
- The server is only asked again when the saved copy is more than an hour old (the rule Mdluex uses),
  and that refresh runs in the background at least five seconds after the lists appear, one catalogue
  at a time, so it never blocks or clears the list you are looking at.
- If the refresh brings something new, the list updates in place and keeps your category and scroll.
- A refresh button in the header does the same thing on demand, with a small spinner, without
  touching the list while it runs.
- The saved catalogue is cleared when the account changes or the provider stops accepting the login.
- A saved copy is used when the provider cannot be reached, instead of an error screen.


## 0.3.0 — 2026-12-18

The category drawer, from the approved design.

- One drawer per tab, opened from the menu icon in the header: the tab name and a close button,
  a search field, and every category with the number of items it holds. The current category is
  marked with the amber bar and amber text.
- The chip row is gone. The header names the category you are in, so nothing on the screen does the
  same job twice.
- Every category keeps its own scroll position: coming back to a category returns you where you left it.
- Arabic category rows mirror the Latin ones exactly: name against the right edge, count on the left,
  amber bar on the right. Latin rows keep their own geometry on the same screen.
- The drawer is a virtualised list and filters as you type: 50,000 categories open and filter in well
  under a second on the test source.
- Long Arabic names wrap to a second line instead of clipping.

## 0.2.0 — 2026-12-18

Large-source rewrite, after the first real provider (thousands of channels, movies and series).

- Live, movies and series each load from their own endpoints (`get_live_streams`, `get_vod_streams`,
  `get_series`) with their own category endpoints. A movie can never appear as a live channel.
- Each catalogue is fetched once, grouped by category on the phone and cached in memory, so the
  category chips and tab switches are instant after the first load. Chips show how many items they hold.
- Loading state shows what is happening instead of a frozen screen; long lists render in pages of 120.
- At most two requests to the provider at a time, retries with a growing pause, and a 90 second
  timeout for a whole catalogue: panels ban addresses that send bursts.
- Panels that put a byte-order mark or a PHP warning before the JSON no longer break parsing.
- Header stays below the status bar and the notch (real edge-to-edge insets), one title per screen.
- Cards: movies and series are 2:3 posters with the name on two lines; live rows are a logo, the full
  name and a LIVE badge that no longer overlaps the text.

## 0.1.2 — 2026-12-18

- Screens now stay clear of the status bar and the clock (Android 15 draws apps edge to edge).
- Login: the server field no longer puts the label on top of the example address.
- Settings: the language buttons fit; "System" replaces the truncated "Phone language".

## 0.1.1 — 2026-12-18

- Channel logos now sit on a rounded tile instead of a white box when the provider has no
  logo for a channel.
- Softer placeholder on poster cards so the grid does not look like a wall of white icons.

## 0.1.0 — 2026-12-18

First build.

- Sign in with an Xtream account; the account is remembered on the phone.
- Live TV list with channel logos and category filter.
- Movies poster grid with category filter.
- Series list, series details with seasons and episodes, tap to play.
- Player: HLS live streams, movies and episodes, landscape full screen, system bars hidden.
- English UI with full Arabic translation and an in-app language switch.
- Update check against GitHub Releases on app open and from Settings.
