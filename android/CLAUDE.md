# Naice Notes — Android app

This folder is the Gradle root. **Paths and commands below are relative to `android/`.** Repo-wide rules and the sync overview are in `../CLAUDE.md`.

## Build

```bash
export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
./gradlew :app:assemblePersonalDebug      # the S24 build → Naice-Notes.apk
./gradlew :app:assembleStandardRelease    # the public download → Naice-Notes-<version>.apk
```

**Two editions, one codebase** (product flavors, dimension `edition`). Everything in `src/main` ships in both, so a feature is written once.

- **`personal`**: `com.jt.naicenotes`, debug-signed, installs over the S24 app. The only one with the vault inbox push ("Send to Claude"). Debug only: `personalRelease` is disabled in `androidComponents`, since it would carry the inbox secret signed with the public key.
- **`standard`**: the public APK, `com.naicenotes.app` (so it installs next to the personal one), signed in or nothing (`REQUIRE_SIGN_IN`, below), R8-shrunk (~5 MB against ~40 MB), signed with the release key. `keystore.properties` (gitignored) names only the key file (`~/naice-notes-keys/`) and alias. The password never sits in a file: it's in the macOS Keychain (service `naice-notes-release`) and in the password manager. A release reads it for that one command:

```bash
NAICE_KEYSTORE_PASSWORD="$(security find-generic-password -a naice-notes -s naice-notes-release -w)" \
  ./gradlew :app:assembleStandardRelease
```

Without it the release builds unsigned (`…-unsigned.apk`, not copied out), so nothing else needs the key.

The inbox push is kept out of the public APK by the build, not by a flag. `InboxPushClient`, `JwtSigner` and the real `createInboxPush` live in `src/personal/`; `src/standard/` has a no-op `createInboxPush`; `main` only knows the `inbox/InboxPush` interface. The inbox `BuildConfig` fields exist only in `personal`, and `InboxPushTest` lives in `src/testPersonal/`. Claude UI in shared code is gated by `BuildConfig.CLAUDE` (composer toggle, section dialog switch, the account dialog sentence). Anything new that offers sending to Claude needs the same gate. The Claude-section data model (`remoteKind`, `isClaudeSection`) stays shared because the Room schema is. It's inert in `standard`, where no section can be designated. `EditionSplitTest` (in `src/testStandard/`) fails if the standard `BuildConfig` gains an `INBOX_PUSH_*` field or a push class reaches its classpath. After a bigger change to the split, also unzip the standard APK and search its dex for the inbox host. Compare against `local.properties` without printing the value.

**The release key can't be replaced.** Android refuses an update signed with a different key, so losing it means nobody can update the public app. It lives in the password manager plus one offline backup.

`local.properties` holds the SDK path, the Supabase sync config (`SUPABASE_URL`, `SUPABASE_ANON_KEY`) and, for `personal` only, the vault task inbox webhook (`INBOX_PUSH_URL`, `INBOX_PUSH_JWT_SECRET`). It's gitignored, and this repo is public, so **no URL or secret may ever be committed**. A missing key becomes `""` and the matching feature reports itself unconfigured rather than failing at the call site: without it the app still builds, only sync, recipe scan (which goes through sync, see "Recipe scan" below) and the inbox push degrade. The inbox secret is for that webhook only — reusing one token across webhooks is prohibited by the company webhook-security rules.

## Testing on the emulator

AVD `Pixel_9` — API 36, arm64-v8a, an exact match for `targetSdk 36`. Fastest loop for layout work.

```bash
~/Library/Android/sdk/emulator/emulator -avd Pixel_9
adb install -r Naice-Notes.apk
```

Two traps that silently invalidate UI tests — both cost real time before being identified:

- **`hw.keyboard=yes`** in `~/.android/avd/Pixel_9.avd/config.ini` routes typing to the host keyboard and suppresses the soft keyboard entirely. Per-session fix: `adb shell settings put secure show_ime_with_hard_keyboard 1`.
- **Gboard in floating mode reports zero IME insets**, so any keyboard/inset change appears to do nothing. Reset with `adb shell pm clear com.google.android.inputmethod.latin`.

The emulator runs the AOSP/Pixel launcher and stock Gboard. It verifies layout logic but will **not** reproduce One UI launcher or IME behaviour — anything touching the widget or keyboard insets needs the real device before you trust it.

## Testing on the S24 (wireless ADB)

The debugging port rotates every session. Discover it rather than reading it off the phone:

1. Phone: Developer options → Wireless debugging → **ON**
2. `adb mdns services` → prints the `_adb-tls-connect._tcp` endpoint
3. `adb connect <ip>:<port>`

**Pairing does not survive OS updates.** If `adb connect` fails but `nc -z <ip> <port>` succeeds, that's a TLS/auth failure rather than a network one — re-pair via "Pair device with pairing code" (which uses a *different* port from the connect service):

```bash
adb pair <ip>:<pairing-port> <6-digit-code>
```

While the pairing dialog is open, `adb mdns services` also lists a `_adb-tls-pairing._tcp` endpoint. Take the port from there: a mistyped port fails with the unhelpful `protocol fault (couldn't read status message)`.

Networks with client isolation (many public/transport hotspots) block device-to-device TCP entirely; use USB there.

## Platform gotcha ledger

Append here whenever a session burns time on a non-obvious platform quirk. Symptom → cause → fix → how to diagnose.

**Widget renders blank on One UI 8.5 / Android 16 (v1.1).** `notes_widget_info.xml` never declared `android:initialLayout`. Pre-8.5 launchers tolerated its absence, but HoneySpace inflates the initial layout as the first paint — with `initialLayout=#0` it painted nothing, and nothing re-triggered a paint (`updatePeriodMillis=0`, app not running). Fix: `android:initialLayout="@layout/widget_main"`. Diagnose with `adb shell dumpsys appwidget` and look for `initialLayout=#0`.

**A plain `<View>` in a widget layout makes the launcher say "Couldn't add widget".** RemoteViews only inflates a fixed whitelist of classes, and `android.view.View` is not on it — a single one anywhere in the tree fails the *whole* layout, so the symptom is a dead widget rather than a missing element. It bit when the section tiles' active-state underline was added as a `<View>`. Use `ImageView` with a background drawable instead, which is what the old pill dot already did. Nothing catches this at build time: it compiles, lints clean, and only fails when the launcher inflates it.

**Clamping a one-character field to the first grapheme makes the emoji keyboard look dead.** A `TextField` *appends*, so with 🛒 already in the section icon field, tapping 🍳 delivers `"🛒🍳"` to `onValueChange` — and taking the first grapheme cluster faithfully keeps 🛒. Every tap appeared to do nothing. Fix is `nextIconInput`: if the new text is the old text plus something, that something is what the user just chose and wins; anything else (typing over a selection, pasting, deleting) is still read from the front so `"🛒 shopping"` resolves to 🛒. Unit tests missed this entirely because they only ever exercised an empty field — it took driving the real dialog to see it.

**Widget-launched activities need `android:taskAffinity=""` (v1.2).** `QuickAddActivity` opened the whole app behind its dialog because it shared `MainActivity`'s default task affinity and got stacked into that task on `FLAG_ACTIVITY_NEW_TASK`.

**SwipeToDismissBox ignores both `confirmValueChange` and `positionalThreshold` in Material3 1.4's `onDismiss` overload (v1.14).** Naming `gesturesEnabled` picks that overload, and there a release at 51 % of the row sprang back (Material's own threshold) while the veto below was never called. The row now decides itself, from the finger's travel at release (a pointer observer on the row): at `SWIPE_DELETE_FRACTION` or more it calls `dismiss()` a frame later (so it takes over from Material's settle), then deletes; a dismissal Material reaches with less travel is `reset()`. The same observer gates the start: only a first move within ~27° of horizontal (`|dx| > 2·|dy|`) enables the swipe. **A finger held for the long-press time is never a swipe (v1.14.1):** that's the reorder drag or a drop onto the rail, and in 1.14.0 a note dragged left onto the rail was read as a swipe on release and deleted, after being moved. The observer has its own long-press timer; once it fires, swiping is off for that gesture and the release can't delete, and `gesturesEnabled` is also off while the row `isDragging`. Test drag-to-rail and swipe together after touching either. Diagnose with a log line in `onDismiss` and on `currentValue`/`targetValue`: with `adb shell input motionevent DOWN/MOVE/UP` the target never left `Settled` below ~70 %.

**SwipeToDismissBox dismisses on velocity, not just distance (v1.3).** Material3 1.4.0's `AnchoredDraggable` settles on fling velocity **or** position, and on the fling path `positionalThreshold` is never consulted — so raising it does nothing for quick flicks, which is the accidental-delete case. Material3 1.4.0 exposes no `velocityThreshold` (verified with `javap` against the material3 AAR). The only working guard is to read `state.requireOffset()` — the actual finger travel at release — inside `confirmValueChange` and veto anything shorter than `SWIPE_DELETE_FRACTION` of the row width. Related: `confirmValueChange` must return `true` for `Settled`, otherwise rows cannot spring back to rest.

**Edge-to-edge IME insets stack (v1.3).** With `enableEdgeToEdge()` the window never resizes for the keyboard, so Compose owns the inset. Applying `.imePadding()` to an *unweighted* `Column` child makes its measured height `content + full IME height`, and any `weight(1f)` sibling absorbs the entire loss — the item list collapsed toward zero while the composer's padding filled the screen. Note that `Scaffold`'s `contentWindowInsets.asPaddingValues()` reads *raw* insets, so it does not observe consumption from a nested `imePadding()` either. Fix is one source of truth on the Scaffold:

```kotlin
contentWindowInsets = WindowInsets.systemBars.union(WindowInsets.ime)
```

`union` takes the larger value per side — nav bar when the keyboard is closed, IME height when open, never the sum.

**Material `TextField` enforces a 56dp minimum height.** Too tall for a composer sitting above a keyboard. `BasicTextField` inside a styled `Box` is the compact alternative, used for both the composer and inline row editing.

**Room runs in WAL mode — `cat`ting just the `.db` file gives a stale snapshot (v1.4).** Pulling `databases/naice-notes.db` on its own omits everything still sitting in `naice-notes.db-wal`, so recent writes appear missing and it looks like data was lost. Copy `.db`, `.db-wal` and `.db-shm` together and let SQLite replay the log, or force a checkpoint first. Note the app sandbox has no `sqlite3` binary, so inspect the pulled copy on the host:

```bash
adb exec-out run-as com.jt.naicenotes cat databases/naice-notes.db > pre.db   # incomplete on its own!
```

**`og:` tags are not reliably in `<head>` (v1.4.1).** Pinterest emits them ~1.06 MB into a 1.1 MB document, so an early read cap silently finds nothing. `LinkPreviewClient` reads up to `MAX_HTML_BYTES` (2 MB) rather than a small head window. Find the real offset with `grep -abo 'og:title' page.html`.

**Sites allowlist link-preview crawlers by User-Agent (v1.4.2).** This is why a shared Etsy link previews in WhatsApp but not from a browser-shaped client. Measured against one Etsy listing:

| User-Agent | Result |
|---|---|
| Chrome (mobile) | 403 |
| `facebookexternalhit/1.1` | 403 |
| `Twitterbot/1.0` | 403 |
| `WhatsApp/2.23.20.0` | **200** |
| `Slackbot-LinkExpanding` | **200** |
| `Discordbot/2.0` | **200** |
| `NaiceNotes/1.4` (honest) | 403 |

Sites *want* shares to preview, so they admit crawlers they recognise and refuse everything else — claiming to be Chrome invites the most scrutiny, since a real Chrome would bring matching TLS fingerprints, JS and cookies. Etsy substring-matches the token, so `UserAgents.PREVIEW_BOT` names this app *and* carries a recognised one. `UserAgents.ORDERED` is tried in turn and only a **block** (401/403/451 → `BlockedException`) advances to the next; a 404 or a page with genuinely no metadata fails identically for every client, so there's no second request. Preview-bot goes first because it strictly out-performed the browser string on tested sites — it gets 200 from both Etsy and kaufland.de, which both 403 the browser one.

Caveat: this is User-Agent spoofing, milder than the Chrome claim it replaced but spoofing nonetheless. If a site starts verifying crawlers by published IP range (as Meta and Slack do), it stops working and the item falls back to its slug label.

**kaufland.de rate-limits repeats.** It serves the first request then 403s identical follow-ups, which is why one duplicate previewed and its twin didn't. `PermanentFetchException` sets `linkFetchFailed` so launch-time retry stops hammering it; `Item.displayText` falls back to a URL-slug label so blocked links still read sensibly.

`linkFetchFailed` records a failure under the *then-current* UA policy, so changing `UserAgents.ORDERED` should come with a migration that clears it — `MIGRATION_3_4` is the precedent.

**Strip scheme *and* host before deriving a slug label (v1.4.1).** `https://www.kaufland.de/` otherwise treats the hostname as a path segment and renders "Www.kaufland". Covered by `ItemDisplayTextTest`, which caught exactly this.

**The widget renders `item.displayText`, not `item.text` (v1.4.1).** Otherwise link rows show raw tracking URLs in the widget while the app shows proper titles.

**Two `items()` blocks over effect-synced state crash the LazyColumn, one frame later.** The rail renders normal sections from `ordered` (a `mutableStateListOf` the drag needs, filled by a `LaunchedEffect`) and Claude sections straight from `sections`. Designating a section puts it in the second list *during composition* while the first is still stale, so for exactly one frame both emit the same key — `IllegalArgumentException: Key "4" was already used`, a hard crash, not a glitch. The symptom is misleading: the app dies on the *next* frame, so it looks like whatever you tapped afterwards. Fix is to make the split authoritative at composition time — filter the effect-backed list by the fresh ids (`ordered.filter { it.id !in claudeIds }`) rather than trusting it to have caught up. Any time a LazyColumn draws from both a derived list and a `LaunchedEffect`-synced one, they can disagree for a frame.

**Wikimedia 403s image requests from unrecognised clients (v1.4).** An `og:image` on `upload.wikimedia.org` fetched fine via OkHttp but failed to load in Coil, because Coil's default User-Agent gets refused. Link thumbnails therefore build an `ImageRequest` with an explicit browser User-Agent. Independently, the thumbnail draws its fallback icon *underneath* the `AsyncImage` rather than in an `else` branch — a failed load then reveals the icon instead of leaving an empty box.

## Debugging on a locked device

Two traps cost real time here, both of which make a working app look broken:

**A dozing phone can't resolve DNS for background work.** Launching via `adb shell monkey` while the screen is locked runs the app, but network fetches fail in ~5s with `UnknownHostException: No address associated with hostname` — not a timeout. It looks like a bug in the fetch code and isn't. Wake and unlock before judging anything network-related.

**logcat drops stack-trace continuation lines under a tag filter.** `Log.w(TAG, msg, throwable)` printed only the message, so the cause was invisible exactly when needed. Failures therefore log the exception **inline** in the message string.

**Unquoted globs in `zsh` silently sabotage diagnosis — this has bitten three times.** `logcat -s NaiceNotes:*` and `grep -r … --include=*.kt` both die with "no matches found" *before* running, and in a compound command the surrounding output makes it look like the tool ran and found nothing. Quote the argument: `logcat "NaiceNotes:I" "*:S"`, `grep -r "pattern" app/src/`. Related: never pipe logcat through `head` while grepping — install-time noise fills the first screenful, and it's easy to conclude wrongly that the app logged nothing.

`retryMissingLinkPreviews()` logs its queue size at `I` on every launch — that one line distinguishes "the query found nothing" from "the fetch failed", which was the crux of this diagnosis.

## Layout invariants worth not breaking

- Items and sections are ordered `sortKey, createdAt, uuid` (v8+; `position` is a dead column). Sort keys are fractional (`data/sync/FractionalIndex.kt`, a key-for-key port of the npm package the PWA uses), so adding at the top is one key before the first row and a drag rewrites only the moved row (`rekeyForOrder`, longest-increasing-run). Nothing renumbers a section any more — that's what keeps a synced add a one-row push.
- Undo-delete deliberately restores an item to its *original* position, not the top.
- Sections live in a fixed-width left rail (`RAIL_WIDTH`), running the full height under the status and navigation bars like the PWA's. Its background is fixed rather than Material You (`Brand.colors.rail`: light grey `#F4F3F6`, `#0E0E11` in dark) with a 1dp outline-variant hairline on its right. The active tile has a ring with a gap, the indicator bar and active name are on-surface, and the badge is one coral style counting open notes. It collapses to zero width via a header toggle, persisted in `UiPrefs` — the toggle is the active section's glyph tile in *both* states, never a chevron, so the tile always means "this section". Collapsing is a tap, not a left-edge swipe: on One UI gesture nav that edge is system back.
- Every gesture on an item row is already taken — tap the circle toggles, tap the text edits, long-press drags, swipe deletes — which is why per-item actions hang off an explicit `⋮` menu rather than a press-reveal bar. Rows in the Claude section are the one exception: all of those are gated off, leaving the send arrow as the only thing to touch.
- **Moving a note to another section** (PWA 1.13): "Move to section…" in ⋮ offers every other section, shared ones with their marker, or long-press a note as for reordering and hold it over another section in the rail. There the entry scales up with a coral ring, the row fades in place and a chip with its text follows the finger (`DragChip`); letting go moves it to the top of that section and you stay where you are. The reorder library owns the gesture, so `HomeScreen` only watches the finger (`PointerEventPass.Initial`, never consumed) while a note is held, against rail bounds the tiles report (`railBounds`). The release reads the target through `rememberUpdatedState`: the library keeps the callbacks from when the drag began. Not when the rail is hidden; Later notes aren't draggable. The snackbar names the note (`snippet`, 24 characters, never through an emoji) and says who sees it now: "Everyone there can see it now." into a shared section from another space, "Gone for the others in Y." out of one; 6 s with Undo.
- **The `⋮` menu carries no "Edit text".** Tapping the text already does it, and a menu entry for a gesture that's always available is just a longer route to the same place. The menu is for what the gestures *can't* reach: mark done, add/edit timer, move to section, delete.
- The item list draws **two blocks** — the list, then a collapsible **Later** — from a single `partition` on one hoisted `now`, so a row lands in exactly one of them. The drag indices it reports are therefore *rendered* positions while `orderedItems` is still in stored order; `reorderWithin` matches by id to translate, and only active ids are passed to `reorderItems` so a drag can't renumber Later.
- Inside a bounded `Column`, a `LazyColumn` sibling must use `weight(1f)`, not `fillMaxSize()` — the latter requests the full parent height and overflows by the height of whatever sits beside it.
- Link rows are capped at a single-line title (`maxLines = 1`) so they stay a predictable two lines tall. Variable-height cards were explicitly rejected during design — see `../design-mockups/link-0*.html`.
- **Swipe to delete is Gmail-style** (PWA 1.14): a trash icon at the edge the row moves away from, on `surfaceContainerHighest`, fading and growing in with the travel, and the moving row's corners round up to 16 dp. Past the delete point the ground turns `error`, the icon pops (1 → 1.35 → 1.15) and the phone ticks (`CLOCK_TICK`); back under it, it disarms. Released armed, the row slides off, then the delete and its Undo snackbar (the note's `snippet`, 30 characters). The list is clipped (`clipToBounds`), so a swiped row can't slide over the rail.
- **A link row has no edit mode.** Tapping opens the page, which is the only thing there is to do with a URL. `LinkContent` takes `onOpen` and nothing else.

## Icons and theme

**The app depends on `material-icons-core`, not `-extended`.** Extended is a 34 MB artifact shipping ~6,400 icons × 5 themes; this app uses 8, and with `isMinifyEnabled = false` nothing tree-shakes it — it accounted for roughly half the debug APK (69 MB → 36 MB when swapped). A new icon therefore needs **either** a name that exists in core **or** a vector drawable in `res/drawable`. Three already went that route: `ic_widget_check_off` (shared with the widget; identical to Material's `radio_button_unchecked`), `ic_link`, `ic_photo_camera`. Use `Icon(painter = painterResource(...), tint = ...)` — tint semantics match the `imageVector` overload.

**One accent: the brand coral (since 1.6, matching the PWA).** `NaiceNotesTheme` keeps the dynamic (Material You) neutrals but overrides `primary`, `inversePrimary` and `secondaryContainer` with coral, so text buttons, switches, chips and the date picker match. The fixed colours live in `ui/theme/Brand.kt`: `Coral` `#F0806A` for fills, `accentInk` (`#D4503A` light, `#F0806A` dark) for coral text and letters, the rail colour, and the fixed amber (offline dot in Account), green (armed schedule, synced dot) and red (recording). `sections.color` is **not painted any more**, here or in the PWA; it still syncs, so new sections are written with `BRAND_COLOR`, the PWA's `0xfff0806a | 0` (`BrandColorTest`). There is no colour picker.

**A section's tile is one composable, `ui/common/SectionTile`.** The emoji, or the name's initial in coral ink, on a ~22% coral wash; optional active ring and shared marker. Rail, header toggle, move picker, section dialog preview, quick-add and voice review all use it; the widget's `renderTile` draws the same in RemoteViews, so change both together. `Section.glyph` picks emoji or initial; `sections.emoji` is nullable and everything falls back to the initial. `SectionGlyphTest` locks the fallback rules.

**The icon picker ships no emoji — the system keyboard is the picker.** The dialog's "Icon" field is a plain `OutlinedTextField`; the user taps it and uses their keyboard's emoji tab, which brings search, skin tones and their own recents for free. Input goes through `nextIconInput` (see the ledger entry on why the naive version looked dead), which clamps to a grapheme cluster because one visible character is neither one `Char` nor one code point: truncating otherwise turns ❤️ into a monochrome ❤ and 👍🏽 into a yellow 👍. `GraphemeTest` locks both rules. Don't add quick-pick emoji shortcuts: the keyboard does it better, and they pushed the dialog into scrolling.

The alternative was `androidx.emoji2:emoji2-emojipicker`, measured at **+4.44 MB (12.3%)** on the debug APK — nothing shrinks it with `isMinifyEnabled = false`. Rejected on the same grounds as `material-icons-extended`: the platform already does this, and a text field costs nothing.


## Database migrations

**Currently at schema version 8**; every migration from 1→2 to 7→8 is registered in `AppDatabase.get()`. The next schema change is 8→9. From v8 the schema is exported to `app/schemas/` (commit it) — earlier versions never were.

The DB holds the only copy of real notes and there is no export yet, so `AppDatabase` deliberately does **not** call `fallbackToDestructiveMigration()`. Every schema change needs a real `Migration`; adding nullable columns needs no backfill. Verify an upgrade against populated data before shipping — install over the previous build and confirm `PRAGMA user_version` advanced and row counts held (reading the WAL, per the gotcha above). Take a backup first: `~/naice-notes-backups/` holds one set per migration so far.

## Tests

```bash
./gradlew :app:testPersonalDebugUnitTest :app:testStandardDebugUnitTest   # JVM only, no device needed
```

All plain JVM — deliberately no Compose UI tests, because every run would need an emulator and the emulator can't reproduce the One UI launcher or IME behaviour where the real layout risk lives.

- `ItemDisplayTextTest` — `Item.displayText` / `linkDomain`, including the slug fallback for sites that block metadata fetches.
- `BrandColorTest` — the stored brand colour equals the PWA's signed int and the coral the app paints with.
- `VoiceTest` — the voice-notes context (refs, order, dates, the Claude section left out) and how a proposal maps back to rows, case for case with the PWA's `voice.test.ts`. `applyVoice`/`undoVoice` need Room and are untested here, like the rest of the data layer.
- `InboxPushTest` — issue title derivation, dedupe-key stability and the JWT wire format for the inbox push. The dedupe assertions are the load-bearing ones: if the key stops being stable, a retry creates a duplicate task.
- `SectionGlyphTest` — `Section.glyph` / `hasEmoji`, including blank-emoji handling, the nameless-section fallback and the multi-codepoint case. Drawn in four places and unobservable inside RemoteViews, so it's locked here instead.
- `PushedAtFormatTest` — `formatPushedAt` and `formatDueRelative` (still used by the voice review's "Done · next in 1w" chip). Zone and locale are parameters purely so these can pin them; a zone bug here would read as plausible rather than wrong.
- `ScheduleTest` — `countsBySection`, `nextDueAt`, `startOfDayIn`, `utcDateToLocalStartOfDay`, the `isDue`/`isWaiting` rules, and Later: `cameBack`, `nextComeBack`, `comeBackKeys`, `showNowKey`, `formatSince`/`formatDay`, case for case with the PWA. The DST case is the load-bearing one: millisecond-based week arithmetic passes every test that doesn't cross a boundary.
- `FractionalIndexTest` — key-for-key against vectors generated by the JS package, the legacy UUIDv5s against the import script, and `rekeyForOrder` writing one row per drag. If it drifts, the PWA rejects Android's keys or the first sync uploads duplicates.
- `SyncEngineTest` — the protocol against in-memory server/device fakes: dirty wins, clear-if-unchanged, tombstones, offline, refused rows kept, joined/vanished spaces, the first-sync reconciliation.
- `ReorderWithinTest` — the rendered-index → stored-index translation for drag. Untestable through Compose, and wrong silently: it only misbehaves in sections that actually hold a scheduled note.

`androidTest/` is empty but its Gradle config is kept on purpose: zero runtime cost, and it's what a first instrumented test would need. The data layer is untested — `NotesRepository`, the DAO position-shift invariants (`insertAtTop`, `moveToSectionTop`) and the migrations all have no coverage.

Everything still uncovered needs an Android runtime, so it's blocked behind one of two choices: add Robolectric (keeps it in the fast JVM `test` task) or start using `androidTest/` with an emulator. Migrations additionally need `exportSchema = true` plus committed schema JSONs before `MigrationTestHelper` can run. Migrations are the highest-value gap — the DB is the only copy of real notes, there's no export, and `fallbackToDestructiveMigration()` is off on purpose, so a bad one is unrecoverable and is currently verified only by hand on the device.

## Link previews

Share target (`share/ShareTargetActivity`) accepts `text/plain`, extracts a URL via `LinkDetector`, and hands the text to the repository. `NotesRepository.addItem` detects the URL and fires the `onLinkDetected` callback, which `NaiceNotesApp` wires to a background Open Graph fetch — so *every* add path (composer, widget quick-add, share) gets previews without knowing about networking. Fetching is direct from the device, best-effort: a failure leaves the raw URL showing, and `retryMissingLinkPreviews()` retries on next launch for links shared while offline.

## Section menu

Three entries: **Clear…**, **Edit section…**, **Delete section** — plus **Share…** / **Sharing…** once signed in (never on the Claude section), and **Account** below a divider, which is app-level rather than about the section and opens the same thing as the rail's foot (see "Account"). In a section someone shared *with* you, **Leave section** replaces Delete — only the owner deletes. `ShareDialog` is a port of the PWA's `ShareSheet` (same wording, same three server functions); like there, these calls are online-only and sync before and after. A shared section shows a person badge on its rail tile and "· shared" in the header; the widget doesn't mark it yet. After a successful share both apps call the Edge Function `send-invite` (see `../supabase/README.md`), which emails the invitee — best-effort, a failed email never undoes the share.

`SectionDialog` handles create *and* edit — name, icon, and (editing only) the Claude toggle, saved by one `updateSection` write. One dialog and one write on purpose: separate dialogs each wrote from a copy the others had already made stale. The Claude switch can only be turned **on**: the flag moves by designating another section, so it can't be switched off into a state where the composer's checkbox has nowhere to file a note.

In `ClearItemsDialog` the choice **is** the confirmation — each option carries its own count, so the destructive one can't be mistaken for the tidy one, and clearing checked items doesn't cost two dialogs.

## Account

A port of the PWA's `AccountSheet` (same wording). The foot of the rail is **You** (your initial on a dark disc) once signed in, **Sign in** before; it stays at the bottom while the sections scroll above it. Signed out it opens `AccountDialog`, which is sign-in only and closes itself once the code is accepted. Signed in it opens `ui/common/AccountSheet`: email and sync state, **Share invite link** (RPC `my_invite_link` → `https://naice-notes.com/invite/#<code>`, Android share sheet), About (Privacy, Impressum, Send feedback), Sign out, Delete account…, version. Shared logic is in `data/sync/Account.kt`, tested case for case with the PWA's `account.test.ts` in `AccountTest`.

- **Signed in or nothing in the public build** (`BuildConfig.REQUIRE_SIGN_IN`, `standard` only; `SyncController.requiresSignIn` is false for a build without sync config). Signed out, `NotesNavHost` shows `ui/signin/SignInScreen` instead of the lists: a port of the PWA's `SignIn`, sign-in only (accounts are created on the web through an invite link), the PWA's "no account with this address" wording for an address that isn't invited, Privacy and Impressum. No local example lists are seeded (the server makes them). The widget's + and the share target say "Sign in to Naice Notes first" and open the app. After Delete account, the sign-in screen says the account is deleted (`accountDeleted`).
- **Sign out:** the personal build keeps the notes on the phone and forgets only the server link (see "Android sync"). The public build clears the phone, like the web, after a warning if anything hasn't synced (`unsyncedCount`): otherwise the next account to sign in on that phone would upload the last one's notes into its own.
- **Whose notes Room holds (public build).** The account last signed in is the owner (`naice_data_owner` SharedPreferences, deliberately separate from the auth prefs, which a refused refresh clears). A session can end without Sign out — a sign-out everywhere from the web, a deleted account, a revoked token — and then the phone still holds the last account's notes behind the sign-in screen. `SyncController.ensureOwner` runs under the run lock on every sign-in and at the start of every sync run: another account's notes are wiped before anything syncs; the same account keeps its unsynced notes. Notes of nobody recorded are wiped only on a fresh sign-in; a sync run adopts them (an install from before the owner was kept). A stored session that isn't the owner starts as SignedOut until the first run has cleared the phone. Sign out is `NonCancellable` and wipes before logging out, so a crash leaves at worst a signed-in, empty phone. The personal build skips all of this (`PersonalEditionTest`).
- **Delete account** lists private sections, owned shared sections ("deleted for them too", with the number of people when the server can be asked) and sections shared with you; typing DELETE in any case arms it. `SyncController.deleteAccount` calls the Edge Function `delete-account` with `{"confirm":"DELETE"}` **first**, and only then forgets the session and clears every table, all under the sync run lock so no run can push or pull in between. A failed server call touches nothing here. The Claude section goes too, in the personal build.
- **Send feedback** is a `mailto:` to `BuildConfig.CONTACT_EMAIL`, from `LEGAL_EMAIL` in `local.properties` (the PWA's variable of the same name); blank hides the row.
- **The welcome card** shows above the composer for an account made in the last day (`isNewAccount`, from GoTrue's `created_at`, now kept with the session) until dismissed, once per account and phone (`UiPrefs.welcomed.<user>`). Sessions saved before the date was kept never count as new.
- **Appearance** (Automatic · Light · Dark, per phone) lives in `ui/theme/Appearance.kt`, read by `NaiceNotesTheme`. It's plain SharedPreferences, not DataStore: the theme is needed for the first frame, and an async read made a phone set to Dark flash light on launch. The theme also re-runs `enableEdgeToEdge` with the chosen mode, so the status bar icons follow the app rather than the phone. The widget still follows the phone (RemoteViews use the system night mode).
- "Add to home screen" is web-only.

## Scheduled and repeating notes (Later)

A port of the PWA's 1.12 rework (design: `../design-mockups/due-05-rethink.html`), case for case. A note can carry `items.dueAt` and `items.repeatWeeks`, both nullable. **A date is a "show from" date, not a deadline**: until then the note waits in Later; there is no due styling anywhere (no amber, no "n due", one coral badge counting open notes).

- **Schedule sheet** (`ui/common/ScheduleDialog.kt` → `ScheduleSheet`, a `GripSheet`): "Show it" Now · Tomorrow · In 1 week · In 2 weeks · In a month · Pick a date…, "Repeat" Never · Every week · Every 2 weeks · Every 4 weeks · Custom… (stepper 1–52), and a sentence saying what will happen. Repeat with Now stores `dueAt = null`. Saving Now on a note that came back keeps its past `dueAt`, so the tooltip can still say how long it's been back. Three ways in: the composer's **Schedule** button (arms green, clears on submit, exclusive with the Claude checkbox), **Schedule… / Edit schedule…** in a row's ⋮ menu, and a voice proposal's date chip.
- **Later** is a collapsible **"› Later n"** at the foot of the list, sorted by `dueAt`, closed by default, open state per section and phone (`UiPrefs.laterOpen.<id>`). Later rows are muted and have no tick: an outlined arrow-up circle (`ic_show_now`) in its place asks **"Show now?"**, and ⋮ offers "Show now…" instead of "Mark as done". Show now (`NotesRepository.showNow`) drops the date, keeps the repeat and gives the note a key above the first one (`showNowKey`). Saving a schedule that takes a note out of Later does the same; saving one that puts it in says "Moved to Later, back on Thu 10 Dec."
- **Ticking a repeating note = done for now** (`doneForNow`): not checked, `dueAt = nextDueAt(now, repeatWeeks)`. The tick shows for 450 ms, then the snackbar "Repeating note: back in a week, on Thu 10 Dec." with Undo (old `dueAt` back) for 6 s. There's no Reset timer, Make active now or Remove due any more.
- **Coming back goes to the top.** When the screen's clock passes a note's `dueAt`, `bringBack(lastLook, now)` picks those notes from the database and writes keys above everything else in their section, the most recent first, in one transaction (`comeBackKeys`), with the new-note flash. `lastLook` is per phone and account (`local` signed out); a first run moves nothing. **Signed in, only after a sync that finished after `now`** (it asks for one; offline it doesn't run): a push sends whole rows, so an unpulled copy would undo a tick, delete or edit made elsewhere.
- **Icons, not emoji** (vector drawables, the PWA's paths): `ic_repeat` (repeats), `ic_event` (one-off in Later), `ic_history` (one-off that came back), 15 dp. Tapping opens a `RichTooltip` in words (`describeSchedule`, a port of the PWA's `describe`; phrases in `ui/util/DateFormat.kt`) with one action, **Edit schedule…**.
- The widget keeps excluding Later notes; with only those left it says "Only Later notes in X".

Three things that look like details and aren't:

- **The clock is hoisted once.** `rememberNow(wakeAt)` re-reads it on `ON_RESUME` and at the next note's `dueAt` (`HomeScreen` takes the soonest future `dueAt` from the buckets), and nowhere else: a foreground ticker would reshuffle the list under a finger mid-drag. Anything calling `System.currentTimeMillis()` inline can disagree with it inside one frame.
- **The counts query must never take the clock.** `observeItemBuckets` groups by `(sectionId, dueAt)` and `countsBySection` applies `now` in Kotlin, because a Room `Flow` built with a `:now` argument keeps answering for the instant it was created.
- **`nextDueAt` uses `ZonedDateTime.plusWeeks`, not `weeks * 604_800_000`.** Millisecond arithmetic drifts an hour across a DST boundary, and a fortnightly chore eventually lands on the wrong day. `ScheduleTest` locks it, along with the Later rules (`cameBack`, `nextComeBack`, `comeBackKeys`, `showNowKey`, `formatSince`) case for case with the PWA's `schedule.test.ts` and the ordering cases of `sync.test.ts`. The repository side (`doneForNow`, `showNow`, `bringBack`) needs Room and is untested, like the rest of the data layer.

## Vault task inbox push

**`personal` edition only** (see "Build"): the public APK has none of this code.

Sending is decided **per note**, by a "Claude" checkbox in the composer's tool rail that's available in every section. Checked, the note is written to the **Claude section** instead of the one you're standing in, and a snackbar confirms it; the checkbox is sticky until unchecked, so a run of captures doesn't mean re-arming it each time. Notes POST to an n8n webhook that opens a GitLab issue in the vault's task inbox, which `/process-tasks` later turns into a real task. Capture only — nothing is ever read back.

Don't bring back a per-section "send everything typed here" mode: it hid a one-way send behind a mode you had to remember you were in.

**The Claude section** is any section with `remoteKind = 'inbox'` (the stored literal predates the rename and stays for migration reasons — `Section.REMOTE_KIND_CLAUDE`/`isClaudeSection` are the Kotlin names). At most one exists: `designateClaudeSection` clears the flag from whichever section held it, rather than a unique index. There's **no undesignate** — the ⋮ entry only appears on sections that aren't it, so the flag can be moved but never cleared, and "none" stays a starting state rather than one you can back into. Nothing else assumes exactly one — `listUnpushedInRemoteSections` matches `remoteKind IS NOT NULL` and the rail renders however many it finds.

It's a receipt log, not a list: rows have no ⋮ menu and can't be ticked, edited, swiped or reordered, and the send arrow is their one control — tapping it shows the delivery time (or "not sent yet") in a `PlainTooltip`, not a dialog, since a timestamp isn't worth a modal to dismiss. In the rail it's pinned **last behind a divider**, held out of the reorderable list entirely so its stored `position` never decides where it sits.

**With no Claude section configured the checkbox still sends.** `NaiceNotesApp.pushTextDirectly` (→ `InboxPush.pushText`) pushes text alone via a transient never-inserted `Item` carrying `DIRECT_PUSH_SENTINEL_ID` (0, which Room ids never take), and the snackbar says to add a Claude section to track sent notes. Nothing is stored, so there's no row for the launch-time retry to find: a failure on this path is lost rather than retried. That's deliberate — the alternative was a nullable `sectionId` and orphan rows for a fallback state.

Moving an existing note into the Claude section does **not** push it. `moveItemToSection` deliberately doesn't fire `onInboxItem`: `pushedAt` records whether a note ever reached the vault, and re-pushing on every move would duplicate tasks. So the only way to send something is to create it there.

The mechanism deliberately copies link previews: `onInboxItem` is a repository callback in the same shape as `onLinkDetected`, so composer, share target and widget quick-add all push without any of them knowing. `InboxPushClient` is a plain OkHttp client with a blank-means-unconfigured URL, and `inboxPush.retryPending()` sits next to `retryMissingLinkPreviews()` in `onCreate`.

Two things that differ from link previews, both on purpose:

- **No give-up flag.** There is no `pushedAt` counterpart to `linkFetchFailed`. A dead URL is worth abandoning; a captured task that never reached the inbox is not, so "never sent" and "send failed" are the same state and get retried forever.
- **Auth is a signed JWT, not a static header secret.** `JwtSigner` hand-rolls HS256 (~15 lines, no library) and mints a fresh short-lived token per request — including on the retry path, which must never reuse a stored token or it arrives expired. Company rules rank JWT above a static bearer secret for callers we control. Note the honest limit: a secret inside a sideloaded APK is extractable, so what expiry buys is bounded replay, not secrecy.

Item identity for the webhook's duplicate check is `inboxDedupeKey(id, createdAt)` — immutable fields only, so editing a note before a retry lands doesn't make it look like a new capture. `InboxPushTest` locks this.

## Recipe scan

`ScanRecipeScreen` opens the photo picker, downscales with `ImageProcessor` (≤1024 px, JPEG 85) and calls `SyncController.scanRecipe`, which posts the image base64 in JSON to the Edge Function `scan-recipe` with the sync session (`SupabaseClient.scanRecipe`, same `authorized` refresh-and-retry as every other call). The function calls a vision model through OpenRouter; setup and privacy settings are in `../supabase/README.md`. The PWA has the same flow (`pwa/src/ui/ScanSheet.tsx`), same wording.

- **It needs a sync session.** Signed out (or a build without `SUPABASE_URL`), the screen says "Sign in to sync to scan recipes." — `scanError` maps every failure to a human message and the raw cause goes to logcat.
- **Its own OkHttp client with 60 s timeouts** (`scanClient`, derived from the sync client): the model takes several seconds, while sync calls keep the 30 s ones so a dead connection doesn't stall a sync run.
- Until 2026-11-25 this went to an n8n webhook in the work environment with a static `X-Auth` secret; `RECIPE_SCAN_URL`/`RECIPE_SCAN_SECRET` are gone from `local.properties`.

## Voice notes

Same feature and contract as the PWA (`../supabase/README.md`, "Voice notes"). With nothing typed and a sync session, the composer's send button is a mic: hold to record, release to send, slide left to cancel, slide up to lock (`ui/common/Composer.kt`, a port of the PWA's `Composer.tsx`). `RECORD_AUDIO` is asked for on the first hold, never at launch. `ui/voice/VoiceRecorder` records AAC in MPEG-4 (`m4a`), mono 16 kHz at 32 kbps, into the cache dir; the review sheet deletes the file when it closes. `data/voice/Voice.kt` builds the context (every list and note under short refs, **minus the Claude section**, so voice can never file into it or push to the inbox) and resolves the answer back to rows; `ui/voice/VoiceSheet` is the review; `NotesRepository.applyVoice` writes the kept part in one transaction and `undoVoice` takes it back from the snackbar.

- The mic is one node for the whole hold (`MicButton`, `pointerInput` placed before the scale so travel is measured unscaled). Swapping it mid-gesture would lose the release, as on the web.
- Leaving the app (`ON_STOP`) sends what was recorded if it's past the half-second tap threshold; leaving the screen throws it away.
- The review is a `ui/common/GripSheet`, a port of the PWA's `Sheet` (up: full height; down: back to normal, then close, or straight closed for a `full` sheet such as Account; scrim taps can be switched off, the drag and back can't). The body drags too, through nested scrolling: the sheet gets whatever the content's own scroll leaves over, so down works only at the top and up only below full height, and a drag cancels the tap under it. An empty `scrollable` around the body covers content with no scroller of its own. Material's `ModalBottomSheet` was tried first: guarding it against scrim taps with `confirmValueChange` also made a drag down snap back, and it has no state taller than its content.
- The widget's quick-add has the mic too. Applied from there, a toast replaces the undo snackbar, since the sheet is gone.

## Adding from outside the app

The widget's + (`QuickAddActivity`) and the share target (`ShareTargetActivity`) open the same `ui/common/QuickAddPanel`: a sheet on the keyboard with the section tiles, then the app's own `Composer` (timer; mic from the widget only). One note and it closes, as the old dialogs did. The Claude section isn't offered there. Both activities are edge-to-edge with `adjustResize|stateAlwaysVisible`, and the panel pads for `ime ∪ navigationBars` itself.

## Android sync

Everything except the Claude section syncs to Supabase — the personal space, plus any shared spaces the account is in. Room stays the source of truth on the phone: the widget, composer, share target and quick-add all read and write Room exactly as before, and sync is a background mirror. Same contract as the PWA (`../supabase/README.md`); plain OkHttp, no SDK.

- `data/sync/SupabaseClient.kt` — GoTrue email-code sign-in and PostgREST. The session lives in the `naice_sync_auth` SharedPreferences, excluded from cloud backup and device transfer in `res/xml/`. `SUPABASE_URL` / `SUPABASE_ANON_KEY` come from `local.properties`; blank means "Sync & account" says unconfigured.
- `data/sync/SyncEngine.kt` — one run: list spaces → file unassigned sections under the personal space → push section upserts, item upserts, item then section tombstones → pull by rev. Android-free, tested with fakes.
- `data/sync/RoomSyncStore.kt` + `data/db/SyncDao.kt` — the sync side of Room. Never marks rows dirty, so applying a pull can't queue a push.
- `sync/SyncController.kt` — triggers and status. A local write → 1.5s debounce → sync; resume and every 60s while the app is on screen (`MainActivity`); `SyncWorker` every 15 min in the background. Runs never overlap. A pull that changed rows re-renders the widget.

Rules that look like details and aren't:

- **Every repository write marks its row dirty** (`TOUCH` in the DAOs). A push clears `dirty` only if `version` is unchanged, so an edit made mid-push stays queued. Full-row `@Update`s are gone from the local write path on purpose: a stale `Item` copy would overwrite a pulled change *and* the sync bookkeeping.
- **Deletes stay hard deletes** plus a `pending_deletes` row. Undo withdraws it and re-inserts with the same uuid, so the server row is revived, not duplicated.
- **The Claude section never leaves the device.** Designating a section as Claude tombstones its server copy and gives it and its notes fresh uuids, so the tombstone coming back can't delete them; pulls never touch a local Claude row.
- **Moving a note across spaces** (e.g. personal → a shared section) is a tombstone plus a new uuid on the same local row — the server refuses cross-space moves. Undo (`undoMove`) puts the old uuid back (withdrawing its tombstone, or reviving the server row with the next push) and tombstones the copy's uuid **blank** (`PendingDelete.KIND_ITEM_BLANK`: the PATCH also empties text and link), since members can read tombstones until they're purged. The PWA's `blankTombstone`; `SyncEngineTest` covers the push and the whole undo after both halves were pushed. Accepted gap: removed from the target space before the undo's push, the blank PATCH matches no row under RLS (204, outbox cleared), so the copy stays there as the user left it. The Claude section is never a move target (picker or rail): a note there that never reached the inbox would be sent by the next launch's retry.
- **A refused row is kept, not discarded** (the PWA discards). It stops retrying and the next pull re-reads everything. Shown in the account dialog.
- **The first sync reconciles the 2026-11-11 import once.** A pulled row with a pre-sync id (`LegacyUuid`, up to the max ids recorded in `sync_meta` by the migration) that the phone no longer has was deleted here since the import, so it's tombstoned rather than re-created. Every pre-v8 row starts dirty, so the phone's state wins over the import on that first sync.
- **No realtime on Android.** A partner's edit shows up on resume, within 60s while open, or within ~15 min for the widget. A pull landing mid-drag would reset the list — rare, accepted.
- **Signing out keeps every note** and forgets only the server mapping; signing in again re-uploads (deduplicated by uuid).
