# android_notes

An Android app (Kotlin + Jetpack Compose) for the notes of notes.nvim: it shows and edits the
notes in the private repo `NainIglesias/notes`, the same one the laptop's `notes-sync` (arch-l480,
`notes/notes-sync`) keeps `~/notas` in step with. See README.md for what it does and the layout.

- Everything here is in English: code, comments, UI text, README, commits.
- The repo is fixed (`sync/GitHub.kt`, `NotesRepo`): this app is not a general GitHub client.
- Syncing rule, shared with the laptop: pull when the app is opened or comes back (never while it
  is in use); push after each change once it has been quiet `PushWorker.IDLE_SECONDS`, and when
  leaving the app. Changed on both sides, the local version stays and the other side's goes to
  `name (conflict).md` (`conflictPath`, the same name notes-sync and notes.nvim use).
- Note names, links and anchors follow notes.nvim (lazyvim repo, `nvim/notes.nvim/lua/notes/`):
  `Notes.clean` is store.lua's clean, `Notes.linkFromIndex` is init.lua's link_from_index,
  `Anchors.slug` is images.lua's slug (the test cases come from running the Lua one).
- The repo is public: never commit keystores, tokens or notes. CI signs releases from the
  `NOTES_KEYSTORE_*` secrets.

## Commands

- Build: `./gradlew assembleDebug`. JDK 21 comes from `mise.toml`; the SDK is in `~/Android/Sdk`
  (`local.properties`, gitignored).
- Tests: `./gradlew testDebugUnitTest`. `GitHubLiveTest` also reads the real repo (and creates
  loose objects, never moving the branch) when `NOTES_TOKEN` is set: `NOTES_TOKEN=$(gh auth token)`.
- Install on the phone over USB or Wi-Fi debugging: `~/Android/Sdk/platform-tools/adb install -r app/build/outputs/apk/debug/app-debug.apk`.
