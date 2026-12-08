# Android port backlog

What the PWA has and the APK doesn't yet, to bring over in one go once the PWA versions have been
tried. Paths are under `android/app/src/main/java/com/jt/naicenotes/`. Delete an entry once it's ported.

Everything up to the PWA of 2026-11-27 (coral look, rail, one counter, menus, voice notes) shipped
in Android 1.6.0 on 2026-11-28.

## Invite links and account (PWA 2026-11-29)

- **Account screen**: "You" (email initial) at the foot of the rail opens it; email + sync state,
  "Share invite link" (RPC `my_invite_link()` → `https://naice-notes.com/invite/#<code>`, Android
  share sheet), Privacy / Impressum / Send feedback, Sign out, Delete account…, version. PWA:
  `pwa/src/ui/AccountSheet.tsx`, `pwa/src/data/account.ts`.
- **Delete account**: lists private sections, owned shared sections (deleted for the others) and
  sections shared with you; type DELETE (any case); Edge Function `delete-account` with
  `{"confirm":"DELETE"}`; then wipe the Room database and sign out.
- **Welcome card** for accounts under a day old, dismissed once per account.
- No port needed: the example lists are made by the server, and invite sign-up happens on the web
  (the link opens the browser).


## Account: appearance, sign out, one-swipe close (PWA 1.8.0, 2026-11-29)

- **Appearance** in Account, above About: Automatic · Light · Dark, saved per device (default
  Automatic = follow the system). Android: override `AppCompatDelegate`/the Compose theme's dark
  flag from a DataStore pref. PWA: `pwa/src/ui/theme.ts`, chips in `pwa/src/ui/AccountSheet.tsx`.
- **Sign out** is a plain row like the others (normal colour, not red), set apart below About;
  Delete account… stays red, apart at the very end.
- **Account closes with one swipe down**: a sheet that opens at full height closes on the first
  drag down instead of collapsing first (`pwa/src/ui/Sheet.tsx`).
- **Drag a sheet from anywhere, not just the grip** (PWA 1.9.1): down while the body is scrolled to
  the top, up while the sheet isn't at full height; otherwise the body scrolls. Sideways moves and
  touches that start in a field are left alone; a drag past 8 px doesn't also click. `GripSheet`
  takes the drag on its grip only, so it needs the same with nested scroll.

## Later and tick-to-repeat (PWA, 2026-12-03, not released yet)

Design and reasoning: `design-mockups/due-05-rethink.html`. **Changes shared logic**, so port it
with its tests (`pwa/src/data/schedule.test.ts`, the "schedule actions" block in `sync.test.ts`).

- **No due styling.** No amber wash/bar/bold, no "N due" in the header: `countsBySection` returns
  only `open`. A date is a "show from" date, not a deadline.
- **"NOT DUE YET" becomes a collapsible "Later · n"** at the foot of the list, sorted by `dueAt`,
  open state per section and device. Later rows have no tick: an outlined arrow-up circle in its
  place opens "Show now?" (one-off: "moves to the top today instead of on <date>"; repeating: plus
  "keeps repeating…"). Show now = `dueAt` null and a sort key above the first note
  (`Notes.showNow`). ⋮ on a Later note offers "Show now…" instead of "Mark as done".
- **Ticking a repeating note = done for now** (`Notes.doneForNow`): not checked, `dueAt =
  nextDueAt(now, repeatWeeks)`; the tick shows for 450 ms, then the snackbar "Repeating note: back
  in **a week**, on **Thu 10 Dec**." with Undo (restores the old `dueAt`), 6 s. Replaces the
  tooltip's Reset timer; Make active now / Remove due are gone too.
- **Coming back goes to the top**, with the new-note flash: when the screen clock passes a note's
  `dueAt` (`lastLook` per device and account in prefs, first run moves nothing),
  `Notes.bringBack(lastLook, now)` picks the notes from the database and writes sort keys above the
  first note in one batch. **Only after a sync that finished after `now`** (request one if needed;
  offline, don't run): writes are whole rows, and an unpulled copy would undo a tick, delete or
  edit made elsewhere. The screen also wakes at the next `dueAt` (`nextComeBack`), not only on resume.
- **Icons instead of emoji**, outlined, 15 px drawn / 44 px tap: Material `repeat` (repeats),
  `event` (one-off in Later), `history` (one-off that came back). Tapping opens a tooltip in words
  (`describe` in `pwa/src/ui/ItemList.tsx`, `formatSince`/`formatDay`/`formatWeeks`/`repeatLabel`
  in `schedule.ts`) with one action, "Edit schedule…".
- **Schedule sheet** (was Timer): "Show it" Now / Tomorrow / In 1 week / In 2 weeks / In a month /
  Pick a date…, "Repeat" Never / Every week / Every 2 weeks / Every 4 weeks / Custom… (stepper),
  and a summary sentence with the date and interval in bold. Repeat with "Now" stores `dueAt`
  null (was: today). Saving "Now" on a note that came back keeps its past `dueAt`. Menu label
  "Schedule…"/"Edit schedule…", composer button label "Schedule".
- Widget: unchanged rule (Later notes excluded), but drop any due styling there too.

## Move notes between lists, shared ones too (PWA 1.13.0–1.13.1, 2026-12-04)

- **Move across spaces.** "Move to section…" offers every other section, shared ones included
  (with the shared marker). Within a space the row just changes `sectionId`; into or out of a
  shared section the server refuses that, so `Notes.moveItemToSection` tombstones the old row and
  inserts a copy under a new id (text, tick, link fields, `dueAt`, `repeatWeeks`, `createdAt` kept;
  `createdBy` left to the server) in one batch. Port to `NotesRepository` with the tests in
  `pwa/src/data/sync.test.ts` ("moves a private note into a shared section…", "lets a member move
  a note out…", "undoes a move across spaces…", "moves a note to another section of the same space…").
- **Undo** in a 'Moved "<note>" to **X**' snackbar, the note's text (link title for links) with
  line breaks flattened and cut at 24 characters with "…", never through an emoji (`snippet` in
  `pwa/src/data/display.ts`; the Deleted snackbar uses it too, at 30). Into a shared section from
  another space it adds "Everyone there can see it now."; out of a shared section into another
  space "Gone for the others in **Y**."; between two shared ones only the first; both 6 s. No
  confirm step, by choice. The snackbar takes up to three lines (was two) (`Notes.undoMove`): same space, old section and sort
  key back; across spaces, the copy is tombstoned and the original revived under its own id, keeping
  an edit or tick made in between.
- **Drag onto the rail.** Long-press a note as for reordering, then hold it over another section in
  the rail: the entry scales up with an accent ring, the row fades in place and a chip with the
  note's text follows the finger; letting go there moves it to the top of that section (you stay
  on the current one). Not when the rail is hidden; Later notes aren't draggable (menu instead).
  PWA: `pwa/src/ui/useRowGestures.ts` (`dropTargetAt`/`onDrop`), `ItemList.tsx`, `Rail.tsx`.

## Rail indicator and repeat tooltip wording (PWA 1.13.1–1.13.2, 2026-12-04)

- **Rail selection pill centred on the tile**: it sat 4 px high (`top: 6px`); now the entry's top
  padding plus half of tile height minus pill height (`.rail-indicator` in `pwa/src/index.css`).
  Check whether Android's rail has the same offset.
- **Repeat tooltip on a note that's on the list**: "Due since Nov 16." / "Due today." (was "On your
  list since…"), and "Once you tick it off, it's due again in **4 weeks**." without the date (was
  "…comes back in 4 weeks, on Fri, Jan 1"). `describe` in `pwa/src/ui/ItemList.tsx`.

## Gmail-style swipe to delete (PWA 1.14.0, 2026-12-08)

- **Harder to trigger by accident**: a swipe is claimed only if the first move is within ~27° of
  horizontal (`|dx| > 2·|dy|`, was `|dx| > |dy|`), and the row follows the finger from where the
  swipe was recognised, so it doesn't jump. Delete point unchanged at 45 % of the row width.
- **What the row uncovers**: a trash icon at the edge it moves away from, on a neutral ground
  (`surface-highest`), fading and growing in with the travel; the moving row's corners round up to
  16 px. Past the delete point the ground turns `error` red, the icon pops (1 → 1.35 → 1.15) and the
  phone ticks; back under it, it disarms. Released armed: the row slides off (160 ms), the gap
  closes (200 ms), then delete + the Undo snackbar. Released short: springs back (220 ms).
  Reduced motion deletes straight away. PWA: `pwa/src/ui/useRowGestures.ts`, `SwipeBackground` in
  `pwa/src/ui/ItemList.tsx`, `.swipe-bg` / `.row-wrap` in `pwa/src/index.css`. Android's
  `SwipeToDismissBox` in `HomeScreen.kt` also settles on fling velocity; keep its distance-only rule.
