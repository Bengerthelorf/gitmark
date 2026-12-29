# GitMark for Android

Read public GitHub documentation on a phone. Paste a link, enter `owner/repository` or share a link from another app. Start with the built-in guide to explore the reader offline.

**[Download 1.1.0 APK](https://github.com/Bengerthelorf/gitmark/releases/download/v1.1.0/GitMark-1.1.0.apk)** · [Release notes](https://github.com/Bengerthelorf/gitmark/releases/tag/v1.1.0) · [SHA-256 checksum](https://github.com/Bengerthelorf/gitmark/releases/download/v1.1.0/SHA256SUMS)

[简体中文](../README.md) · [Design](design.md) · [Build and test](building.md)

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="../screenshot/home-dark.webp">
  <img src="../screenshot/home.webp" width="32%" alt="Home with a paste action and an offline guide">
</picture>
<picture>
  <source media="(prefers-color-scheme: dark)" srcset="../screenshot/repository-dark.webp">
  <img src="../screenshot/repository.webp" width="32%" alt="Branch and file browser">
</picture>
<picture>
  <source media="(prefers-color-scheme: dark)" srcset="../screenshot/reader-dark.webp">
  <img src="../screenshot/reader.webp" width="32%" alt="A project README in the native reader">
</picture>

> [!IMPORTANT]
> **Upgrading from Flutter** — The APK in release `0.0.1` used a debug signing key. Android requires a fresh install because the signing certificate has changed. Record the repositories and branches you want to keep before uninstalling the old app. Uninstalling erases its local history. GitMark Test can stay installed alongside 1.1.0.

## Reading a project

- Enter `Bengerthelorf/pikpak-droid` or open a GitHub `tree`, `blob` or raw Markdown link. A fragment such as `#installation` jumps to its heading.
- Switch branches, navigate folders and search the selected branch by path or file name. A folder remembers its position when you go back.
- Tap **Contents** for headings or **Aa** to change type size, theme and image loading. The reader supports tables, code copying, task lists, relative images, image zoom and LaTeX.
- Resume the most recent document from Home. Bookmark a page to keep it when clearing history. Positions are tracked separately per branch and path.

## Privacy and limits

Public repositories only. GitMark uses the unauthenticated GitHub API, raw content and avatar services. GitHub's rate and file-tree limits apply. External images can contact third-party HTTPS sites. Turn off automatic loading to request individual images on demand. The reader accepts files up to 4 MiB and images up to 12 MiB.

Settings, bookmarks, up to 10 recent repositories and 30 reading positions are local. Reopening an online document requires connectivity. The clipboard is read when you tap **Paste**.

## Building

The native app uses Kotlin, Android Views, SESL 8 and One UI Design. It supports Android 8.0 and later, with English, Simplified Chinese and Traditional Chinese interfaces. The original Flutter code is available in Git history.

With JDK 21, Android SDK Platform 37.1 and Build Tools 36.0.0 installed, run the following in the repository root.

```sh
./tools/prepare-oneui.sh
./gradlew :app:testDebugUnitTest :app:assemblePreview
```

Install `app/build/outputs/apk/preview/app-preview.apk` to try the optimized build alongside the original. Use `:app:assembleDebug` during development. Both use the test application ID and a local debug signing key. A production upgrade must keep the original application ID and signing key. The test app cannot access another installation's private data.

GitMark retains the original project's MIT license declaration. See [third-party notices](../app/src/main/res/raw/notices.txt) for the licenses of bundled components. The example repository is [PikPak-Droid](https://github.com/Bengerthelorf/pikpak-droid).
