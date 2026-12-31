# License Notices

The in-app **Settings > About & Legal > Open Source Licenses** screen reads the checked-in files in `app/src/main/assets/licenses/{metadata,text}` in both debug and release builds.

Included notices cover:
- AndroidX, Media3, WorkManager, Kotlin, and Compose dependencies
- **FFmpegKit Maintained & FFmpeg** (`dev.ffmpegkit-maintained:ffmpeg-kit-full:8.1.9`) — Apache 2.0 wrapper + full **GNU LGPL v2.1** license text and source links
- Bundled fonts in `app/src/main/res/font/` — **Inter**, **Space Grotesk**, and **JetBrains Mono** under the **SIL Open Font License 1.1**

When changing Gradle dependencies, run `./gradlew :app:releaseOssLicensesTask` to review the updated dependency list under `app/build/generated/res/releaseOssLicensesTask/raw/`, then update `app/src/main/assets/licenses/{metadata,text}` while keeping the full FFmpeg LGPL v2.1 and bundled font OFL 1.1 entries intact.
