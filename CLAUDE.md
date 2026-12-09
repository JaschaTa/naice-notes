# Naice Notes — development notes

Personal notes app: an Android app sideloaded onto a Samsung Galaxy S24 (SM-S921B), an iPhone/web PWA, and a Supabase sync backend. See [README](./README.md) for what the app is and how to build it from scratch.

## Repository layout

- `android/` — the Android app (Gradle root), in two editions: `personal` (the owner's S24 build, with the Claude inbox push) and `standard` (the public download, `com.naicenotes.app`). Its notes are in `android/CLAUDE.md`.
- `docs/public-apk-test-plan.md` — state, open steps and the device test plan for the public Android download, until its first release.
- `pwa/` — iPhone/web client. Its notes are in `pwa/CLAUDE.md`.
- `supabase/` — sync backend and the sync contract both clients follow.
- `docs/`, `design-mockups/` — screenshots and design explorations.

The repo was `naice-notes-apk` with the Android project at the top level until 2026-11-25; GitHub redirects the old name.

## Working rules

- Single developer, history is linear on `main`, no branches. Commit messages are short neutral summaries, not change logs.
- **The repo is public: no URL or secret may ever be committed.** Keys live in `android/local.properties` and `.env`, both gitignored.
- **New features are built and tested on the PWA first.** Android is not touched (not edited, not built) until the user has tried the PWA version. Then ask whether to bring it to the APK as well, and port only on a yes. What's still waiting for Android is listed in [docs/android-port.md](./docs/android-port.md); add to it when a PWA change isn't ported right away.
- **One version number for the product, shared by both clients**: `pwa/package.json` `version` and Android's `versionName`. A feature release bumps the minor, a fix the patch, in the client that ships it; when the other client catches up it ships under the same number. Bump it in the commit that ships the change (the PWA shows it as `v<version> · <commit>` in Account and on the sign-in screen).
- **Logic shared between the clients is ported key for key, with its tests** — fractional sort keys, `Schedule`, `DateFormat`, `Grapheme`, `Section.glyph`, `Item.displayText`. Until both clients have the change, sync and display drift apart, so when a PWA-first feature changes shared logic, say so when asking about the Android port.
- **The `security-reviewer` runs automatically whenever a change touches sync, sharing, `supabase/migrations`, `supabase/functions` or secrets. `ui-reviewer` and `/code-review` never run without the user's explicit go**; see [docs/review-loop.md](./docs/review-loop.md).

## Sync and sharing

`pwa/` is the iPhone/web client (Vite + Preact + TypeScript), live at https://naice-notes.com via Cloudflare Workers (`pwa/wrangler.jsonc`, auto-deploys ~60s after a push to `main`). The site is the landing page at `/`, the app at `/app/`, and Impressum/privacy pages built from `docs/legal/`. The operator's name and address only come from `LEGAL_*` build variables, never the repo; a build without them fails on purpose and the old deploy stays live. `supabase/` is the sync backend; its README holds the setup and the **sync contract** both clients follow. Android syncs too. Sharing is per section (⋮ → Share…): the section moves into its own shared space, owner-only delete, members can leave. Your S24 notes (minus the Claude section) were imported once into the personal space on 2026-11-11 with `pwa/scripts/import-android-snapshot.mjs`; Android's v8 migration derives the same ids, so its first sync adopts those rows.

**Recipe scan** (photo → ingredient lines → items) runs in both clients through the Edge Function `supabase/functions/scan-recipe`, which calls a vision model via OpenRouter with the user's session; nothing is stored server-side, the items are added locally and sync. Setup and the OpenRouter privacy settings are in `supabase/README.md`.

**Voice notes** (both clients): hold the composer's mic (WhatsApp gesture) and the memo plus every list and note goes to the Edge Function `supabase/functions/voice-notes`. It returns a proposal (new notes with optional dates, tick off or untick, timer changes, new lists) that the user reviews in `VoiceSheet` before `Notes.applyVoice` (Android: `NotesRepository.applyVoice`) writes it locally in one batch, with Undo. Contract, model choice and cost are in `supabase/README.md`.

**Admin page** (operator only): `naice-notes.com/admin`, rendered by the site Worker (`pwa/worker/`) behind Cloudflare Access, with a read-only database login that sees only totals and masked addresses. Setup in `pwa/CLAUDE.md` and `supabase/README.md`.

Client-side sync rules: "Android sync" in `android/CLAUDE.md`, gotchas in `pwa/CLAUDE.md`.
