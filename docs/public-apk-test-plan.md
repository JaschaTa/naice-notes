# Public APK: state and test plan

Handover notes for the public Android download (decided 2026-12-08: no Play Store, GitHub Releases,
package `com.naicenotes.app`). Delete this file once the first public release is out.

## Where things stand (2026-12-09)

- **Two editions** (`android/CLAUDE.md`, "Build"): `personal` (`com.jt.naicenotes`, debug-signed, Claude
  inbox push, works signed out) and `standard` (public, `com.naicenotes.app`, R8, release key,
  `REQUIRE_SIGN_IN`). Android is at PWA parity, version 1.14.1 (versionCode 14); bump when the public
  APK ships.
- **Pushed to `main`:** edition split, Keychain signing, all PWA ports (account, appearance and sheet
  gestures, Later and tick-to-repeat, moving notes across spaces and onto the rail, swipe), the
  drag-deletes fix (1.14.1), and the public build's sign-in gate (`e2d74f2`).
- **Step 1 done (2026-12-09):** signed `standard` 1.14.1 built (4.9 MB), certificate as below, no
  inbox URL, host, path or secret anywhere in the APK (the same check finds all four in the personal
  APK). On the S24, cases 1–3 passed, no crash in logcat; 4–11 weren't walked through, the user
  ended testing there. Personal 1.14.1 with `e2d74f2` reinstalled, regression passed.
- **Release signing:** key `~/naice-notes-keys/naice-notes-release.jks`, alias `naice-notes`, CN
  "Naice Notes", certificate SHA-256 `9df03010f50eccbf5a80a640084557a9e0b79c17922ca5ea81bc8fbd23e584ff`.
  Password in Google Password Manager and in the login Keychain (service `naice-notes-release`). Backup
  is a zip on Google Drive. `android/keystore.properties` holds the path and alias only.
- **Security reviews:** every sync-related port was reviewed. The sign-in gate's leak (another
  account's notes after a session ended elsewhere) is closed by owner tracking (`ensureOwner`).

## Open, in order

1. ~~**Test the public build on the S24**~~ (this plan, below). Done, see above.
2. **Privacy policy** (`docs/legal/`, `README.md` "Update the texts when"): add the Android app, and
   that link previews are fetched directly from the phone (the linked site sees the IP). Update
   "Stand". Published text: show the user the diff before committing.
3. **Landing page download section** (`pwa/index.html`, `src/landing/`): link to the GitHub release
   APK, install steps (allow "Install unknown apps" for the browser), the APK's SHA-256. PWA-first
   rule doesn't apply (site, not app), but it deploys on push: show it locally first.
4. **First GitHub release, only on the user's go:** bump to the release version (versionCode up), build
   signed `standard` release, `gh release create v<version> android/Naice-Notes-<version>.apk` with
   the SHA-256 in the notes.

Later, no rush:
- PWA: `lastSyncedAt` should be the time a sync run *started* (Android has it); the Later gate in
  `pwa/src/ui/Home.tsx` compares it with `now`.
- Android: refused rows aren't counted durably in the sign-out warning (only the last run's count).
- Android: Room-backed repository tests (`doneForNow`, `showNow`, `bringBack`, `undoMove`) need
  Robolectric or `androidTest`.
- In-app "update available" banner for the public build.
- Google developer verification: register `com.naicenotes.app` and the key fingerprint when it
  opens in Germany (2027). Free hobbyist tier ≤ 20 devices.

## Test plan: signed public build on the S24

### Build and checks on the Mac

```bash
cd android && export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
./gradlew :app:testPersonalDebugUnitTest :app:testStandardDebugUnitTest
NAICE_KEYSTORE_PASSWORD="$(security find-generic-password -a naice-notes -s naice-notes-release -w)" \
  ./gradlew :app:assembleStandardRelease      # → android/Naice-Notes-<version>.apk
```

- `apksigner verify --print-certs`: signer `CN=Naice Notes`, SHA-256 as above (build-tools in
  `~/Library/Android/sdk/build-tools/<latest>`).
- No inbox URL, host or secret in the dex: compare against `local.properties` with a script that
  never prints the values (the check used on 2026-12-08). Note the APK size (was 4.7 MB).

### Install

Wireless debugging on the phone; `adb mdns services` gives the connect port (it rotates); pairing
survives until an OS update. `adb install` the release APK. It installs **next to** the personal app
and doesn't touch it.

### Cases (public build), pass = behaves like the PWA, nothing lost

R8 only breaks things at runtime, so every path that (de)serialises or loads something counts.

1. **First launch:** sign-in screen, no lists. A made-up address gets "There's no account with this
   address…". The real address gets a code by email; entering it opens the account's lists, synced from
   the server.
2. **Sync both ways:** an edit on the web shows up after resume (or within 60 s), and an edit here
   shows up on the web.
3. **Notes:** add, edit, tick, swipe-delete plus Undo, reorder by long-press.
4. **Later:** schedule a note (sheet), it goes to Later; Show now; tick a repeating note (snackbar
   with Undo); the tooltips.
5. **Move:** via ⋮ → Move to section…, and by dragging onto the rail. Both into and out of a shared
   list (snackbar wording, Undo). **Make sure no note gets deleted.**
6. **Account:** invite link opens the share sheet; Privacy and Impressum open; Send feedback opens
   mail; Appearance Light/Dark/Automatic (status bar icons follow); the sheet closes with one swipe.
7. **Recipe scan, voice note, link preview** (title and image arrive): network and JSON paths.
8. **Widget** (add it from the launcher): shows notes, + quick-add works, a share from another app
   works.
9. **Background:** leave the app closed for 15+ minutes and edit on the web; the widget updates
   (WorkManager).
10. **Sign out:** with an unsynced change (airplane mode) → warning; confirm → sign-in screen, widget
    empty. Sign in again as the same account → lists back.
11. **Account switch (the leak case):** sign out *on the web* (signs out everywhere), reopen the app
    → sign-in screen. Signing in as **another** invited account shows none of the first account's
    notes, and none appear in the second account on the web. Optional: needs a second account.

### Regression on the personal build (S24)

- Reinstall `android/Naice-Notes.apk` (personal). Notes intact; the Claude checkbox still sends to the
  inbox; Send feedback is now there.
- Signed out it still works locally; signing out keeps the notes.

Report failures with the case number. Fixes go through the normal loop (security review when sync is
touched; test drag-to-rail and swipe together after touching either).
