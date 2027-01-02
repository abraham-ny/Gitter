<div align="center">

<img src="docs/icon.svg" alt="Gitter icon" width="128" height="128">

# Gitter

**A complete, GUI-only Git workspace for Android.**

[![Build](https://github.com/abraham-ny/Gitter/actions/workflows/android.yml/badge.svg)](https://github.com/abraham-ny/Gitter/actions/workflows/android.yml)
[![Release](https://img.shields.io/github/v/release/abraham-ny/Gitter?include_prereleases)](https://github.com/abraham-ny/Gitter/releases)
![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.0-7F52FF?logo=kotlin&logoColor=white)
![libgit2](https://img.shields.io/badge/libgit2-1.9-F05032?logo=git&logoColor=white)

[Download](https://github.com/abraham-ny/Gitter/releases) · [Features](#features) · [Build](#building) · [Limitations](#limitations)

</div>

Gitter brings everyday and advanced Git to your phone without a command line. It works with any Git server over HTTPS or SSH and depends on no hosting service's API.

## Screenshots

| Files | Repository | History | Diff |
|:---:|:---:|:---:|:---:|
| <img src="docs/screenshots/files.png" width="200" alt="File explorer"> | <img src="docs/screenshots/repository.png" width="200" alt="Repository view"> | <img src="docs/screenshots/history.png" width="200" alt="Commit graph"> | <img src="docs/screenshots/diff.png" width="200" alt="Diff viewer"> |

## Features

**Repositories and files**
- Git-aware file explorer, Repo Finder, search, rename, move and delete
- Initialize, clone, export as ZIP, worktrees and submodule updates
- Status symbols and colours for every file, plus a `.gitignore` editor

**Commits and history**
- Commit whole files or selected hunks, amend, discard and stash
- Commit graph with search, dates, line counts, blame and comparisons
- Revert, cherry-pick, reset, rebase and interactive rebase
- SSH commit signing

**Branches and collaboration**
- Create, switch, rename, delete, merge and track branches
- Conflict resolution with ours, theirs or both
- Lightweight and annotated tags, multiple remotes
- Pull and push in the background with progress and cancel

**Patch Center**
- Apply `.patch`, `.diff`, ZIP or pasted patches, including multi-commit files
- Review changes, edit the author and message, or reverse the patch

**App**
- Recent repositories, optional exit confirmation and update checks against GitHub releases

**Security**
- Named credentials encrypted with Android Keystore
- On-device ECDSA SSH key with server fingerprint confirmation
- A console of Git operations that never logs tokens

Code and diffs are view-only by design: Gitter is a Git client, so edit files in the editor you prefer.

## Getting started

1. Install the APK from [Releases](https://github.com/abraham-ny/Gitter/releases).
2. In **Settings**, set your commit name and email, then add a credential or create an SSH key.
3. Open a repository from **Files**, or clone one from **Workspaces**.

File access lets Gitter open existing folders. Repositories kept inside the app are private and are deleted on uninstall.

## Building

GitHub Actions builds every push, so no local toolchain is needed. To build locally, use JDK 17, Android SDK 35, NDK 27.2.12479018, CMake 3.22.1 and Gradle 8.11.1:

```sh
gradle testDebugUnitTest assembleDebug
```

### Releasing

Push a version tag to publish a release:

```sh
git tag v0.1.0
git push origin v0.1.0
```

Releases are signed when these repository secrets exist. Without them, a debug-signed pre-release is published, which can't update an earlier install.

| Secret | Value |
|---|---|
| `KEYSTORE_BASE64` | Base64 of your `.jks` file |
| `KEYSTORE_PASSWORD` | Keystore password |
| `KEY_ALIAS` | Optional, defaults to `gitter` |
| `KEY_PASSWORD` | Optional, defaults to the keystore password |

## Architecture

| Path | Contents |
|---|---|
| `app/` | Jetpack Compose UI, view models and background service |
| `core/git/` | Kotlin Git service, JNI bridge and native build |

Built with [libgit2](https://libgit2.org), [libssh2](https://libssh2.org) and [Mbed TLS](https://github.com/Mbed-TLS/mbedtls).

## Limitations

- No Git LFS or nested submodules, and submodules can't be added or removed
- Tags aren't signed, and a non-interactive rebase leaves commits unsigned
- SSH keys are ECDSA only, with no import or passphrase
- A conflicting rebase is aborted rather than resolved
