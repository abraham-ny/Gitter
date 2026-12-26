# Gitter
GUI-only Git client for Android. Push to GitHub and the Actions workflow builds it.

## Status
- [x] Scaffold and theme
- [x] CI and NDK/CMake (first run pending)
- [x] libgit2 1.9.8 + JNI service (create, status, HTTPS clone/pull/push; no SSH yet)
- [x] Local workflow: files, text editing, commit all, history (last 100)
- [ ] Folder picker (root-level detection only)
- [ ] File browser, Repo Finder, clone, selective staging, diffs, auth, sync, history, patches, conflicts, editor, advanced, release

## Limitations
Release APK and AAB are unsigned. Bare repositories and parent repositories are not detected yet.
