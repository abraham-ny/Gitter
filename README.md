# Gitter
GUI-only Git client for Android. Push to GitHub and the Actions workflow builds it.

## Status
- [x] Scaffold and theme
- [x] CI and NDK/CMake (first run pending)
- [x] libgit2 1.9.8 + JNI service (create, status, HTTPS clone/pull/push; no SSH yet)
- [x] Local workflow: files, read-only file view, commit all, history (last 100)
- [ ] Folder picker (root-level detection only)
- [ ] File browser, Repo Finder, clone, selective staging, diffs, auth, sync, history, patches, conflicts, editor, advanced, release

- [x] Branches (create, switch, rename, delete, conflict-free merge), diffs, APK releases

- [x] Patch review and apply (one commit per file), commit graph

- [x] Git-aware file explorer (all-files access), floating navigation

- [x] Tags, remote settings, saved HTTPS login, rename/move/delete, search, Repo Finder
- [ ] SSH

- [x] Merge conflict resolution (ours, theirs, both), abort and finish

- [x] Hunk staging, stash, revert, reset, file icons

- [x] .gitignore editor, named credentials, console

- [x] Commit dates and line counts, repository info, public clone folder

- [x] SSH with an on-device ECDSA key and host fingerprint confirmation

- [x] Background operations with progress and cancel, delete, ZIP export, cherry-pick, blame

- [x] Rebase (aborts on conflict), comparisons, highlighted unified and split diffs

- [x] More settings, multi-commit patches, annotated tags, history search

- [x] Patch reversal and pasting, SSH commit signing, worktrees

- [x] Interactive rebase, submodule update, ZIP patch import
- [ ] Git LFS, nested submodules, signed tags, signed non-interactive rebase

## Limitations
Releases carry a debug APK unless KEYSTORE_BASE64 and KEYSTORE_PASSWORD secrets are set. The AAB is unsigned. Bare repositories and parent repositories are not detected yet.
