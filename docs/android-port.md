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
