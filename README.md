# Notes for Android

The notes from the laptop (notes.nvim, `~/notas`), on the phone: read them, follow their links and
edit them. They live in the private GitHub repo `NainIglesias/notes`, which the laptop's
`notes-sync` (arch-l480) keeps in step with `~/notas`. Neither side needs git by hand.

## Syncing

| | Brings from GitHub | Sends to GitHub |
|---|---|---|
| **Phone** (this app) | when the app is opened or comes back, never while you use it | 20 s after the last change, and always when you leave the app (in the background, so it finishes after closing it, and waits for a connection if there is none) |
| **Laptop** (`notes-sync`) | at login and each time the screen is unlocked | 30 s after the last change, and before powering off |

While the app is bringing the notes, the pencil waits ("Bringing the changes from GitHub first…").
A snackbar lists the notes that came from the laptop.

Changed in both places: the phone's version stays in the note and the laptop's is saved next to it
as `name (conflict).md` (`(conflict 2)`… if that one is taken), with a message. Nothing is lost.
The laptop does the same the other way round.

Offline, the changes stay on the phone and go when the connection is back. A warning icon in the
top bar says so (tap it for the reason, such as a rejected token).

## Using it

- The index (`index.md`) is the start page; the house icon goes back to it, the menu lists every
  note (with its folder), `+` makes a new one (linked from the index's "## Notas", as notes.nvim
  does) and the gear changes the token.
- `[[note]]` and `[[note|text]]` open that note; one that doesn't exist yet opens empty, and is
  created once you write something. `[text](#a-heading)` scrolls to that heading (or to an
  `<a id="…">`), with the same anchor names as notes.nvim. `[text](other.md)` opens that note, and
  web links open in the browser. Back goes to the previous note.
- Pictures (`![](img/x.png)`, the ones `Space n p` pastes on the laptop) are shown; code blocks have
  colours; tasks, tables, quotes and the rest of GitHub's Markdown are rendered.
- The pencil edits the note as text (saved as you type), the tick goes back to reading it.
- ⋮ → Delete note deletes the note on screen (after asking), and its `- [[note]]` line in the
  index; on the laptop it goes too. Pictures stay, other notes may show them. On the laptop,
  `Space n d` in nvim does the same.

## Setting it up

1. Install the APK (below).
2. On first launch it asks for a GitHub token. Create a **fine-grained** token at
   <https://github.com/settings/personal-access-tokens/new>: Repository access → Only select
   repositories → `notes`; Permissions → Repository → **Contents: Read and write**. Paste it.
   It stays on the phone only (app-private storage, no backup). If it ever leaks, delete it on
   GitHub and paste a new one (Settings → Change the token).

The code has no notes and no token, so the repo can be public: anyone installing the app would
get "not found" from GitHub without a token for your private repo.

## Install on your phone

**From GitHub:** push a tag such as `v0.1.0`. The [build workflow](.github/workflows/build.yml)
attaches `notes-v0.1.0.apk` to a GitHub release; open the release page on the phone, download it,
and allow installing from the browser when Android asks. Every build on `main` also uploads the APK
as an Actions artifact.

**From this machine:** `./gradlew assembleDebug`, then
`~/Android/Sdk/platform-tools/adb install -r app/build/outputs/apk/debug/app-debug.apk` over USB
or Wi-Fi debugging.

> **Signing:** releases are signed with the key in the repository secrets `NOTES_KEYSTORE_BASE64`,
> `NOTES_KEYSTORE_PASSWORD`, `NOTES_KEY_ALIAS` and `NOTES_KEY_PASSWORD`, so each release installs
> over the previous one. Without them CI uses a throwaway key and Android refuses the update until
> the app is uninstalled. Keep the keystore out of the repo.

## Build

JDK 21 (`mise install`, from `mise.toml`) and the Android SDK with `platforms;android-37.0`, pointed
to by `local.properties` (`sdk.dir=/home/you/Android/Sdk`) or `ANDROID_HOME`.

```sh
./gradlew assembleDebug        # APK in app/build/outputs/apk/debug/
./gradlew testDebugUnitTest    # sync (with a GitHub in memory), names, links, anchors
NOTES_TOKEN=$(gh auth token) ./gradlew testDebugUnitTest --tests '*GitHubLiveTest*'  # the real repo, read-only
```

## How it works

| Part | Where |
|---|---|
| GitHub calls (git data API: tree, blobs, commits, the branch) for the one repo | `sync/GitHub.kt` |
| Three-way plan (GitHub / last sync / phone), conflict names, sync state | `sync/Sync.kt` |
| Pull and push: one commit per push, pulling first if the laptop pushed meanwhile | `sync/Syncer.kt` |
| Pushing in the background (WorkManager, waits for the network) | `sync/PushWorker.kt` |
| Note names, the index link (added and removed), `[[links]]` | `data/Notes.kt` |
| Markdown for the renderer (`[[…]]` to links, pictures to files) and anchors | `data/NoteMarkdown.kt` |
| Screen state: opening notes, history, editing, when to pull and push | `ui/NotesViewModel.kt` |
| Compose UI | `ui/NoteScreen.kt`, `ui/NoteView.kt`, `ui/SetupScreen.kt`, `ui/theme/Theme.kt` (tokyonight, as the laptop) |

## Limitations

- Conflicts are per file on the phone (the laptop merges changes to different lines of a note).
- No pictures from the phone yet, no ticking tasks from the reading view, no search: next version.
- Files over 50 MB aren't downloaded.
