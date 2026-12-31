# CutIt Release Checklist

Use this checklist before promoting a build to Google Play Production. A debug build is not a release candidate.

## Product & reliability
- [ ] Complete applicable tests in `DEVICE_TEST_PLAN.md` on representative ARM64 physical phones.
- [ ] Verify Fast Copy vs. Precision exports, multi-part Cut Out stitching, Crop + Blur Canvas, Color Filters, Speed/Reverse, Merge + Crossfade, Audio Waveform trim + Preview, Loudness Normalize, Target Size compression, Track Info metadata editing, and Logo/Text PiP overlays (including GIF export).
- [ ] Verify access to saved outputs after app restart and after provider permission revocation.
- [ ] Test long exports under low storage, thermal throttling, memory pressure, and denied notification permission.
- [ ] Validate TalkBack labels, font scaling, contrast, landscape/tablet layouts, and small screens.

## Privacy & Play compliance
- [x] Privacy policy (`docs/index.html`) updated with SAF/Photo Picker, `MEDIA_PROCESSING`, `POST_NOTIFICATIONS`, optional `WRITE_SETTINGS`, local data/deletion, fonts, and contact email (`bnaveen806@gmail.com`).
- [ ] Push updated `docs/index.html` and confirm `https://naveen-kumar-bollu.github.io/CutIt/` is live over HTTPS.
- [x] `android:allowBackup="false"` set; no `INTERNET` permission, analytics, ads, or crash-upload SDKs.
- [x] In-app disclosure added before launching Android's "Modify system settings" screen for Ringtone/Notification/Alarm assignment.
- [ ] Upload a screen recording showing a background export + progress notification for the `FOREGROUND_SERVICE_MEDIA_PROCESSING` Play Console declaration.

## Open source & legal
- [x] In-app **Settings > About & Legal > Open Source Licenses** refreshed with full **FFmpegKit Maintained & FFmpeg (LGPL v2.1 / Apache 2.0)** notice and **SIL Open Font License 1.1** notices for Inter, Space Grotesk, and JetBrains Mono.
- [x] Unused `play-services-*` license entries removed and newly shipped Compose/VectorDrawable entries added.
- [ ] Review codec patent/licensing requirements for target distribution territories before launch.
- [ ] Confirm `ffmpeg-kit-full:8.1.9` LGPL build configuration matches your commercial/legal compliance requirements (note: publishes `arm64-v8a` and `x86_64`, no 32-bit ARM/x86).

## Android distribution & signing
- [x] In-app Settings screen includes App Version (`VERSION_NAME` / `VERSION_CODE`), Privacy Policy link, and Open Source Licenses viewer.
- [ ] Create and securely back up a production upload keystore outside git and configure `keystore.properties`.
- [ ] Increment `VERSION_CODE` and `VERSION_NAME` in `version.properties` when cutting updates.
- [ ] Build signed release AAB (`./gradlew :app:bundleRelease`), install on a clean device, and pass all Play Console pre-launch checks (including 16 KB page-size alignment).
- [ ] Upload store listing assets (512×512 icon, 1024×500 feature graphic, 2–8 phone screenshots).
