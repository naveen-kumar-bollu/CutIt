# CutIt release checklist

Use this checklist after the physical-device test plan passes. A debug build is not a release candidate.

## Product and reliability

- [ ] Complete every applicable item in `DEVICE_TEST_PLAN.md` on representative ARM64 phones and an x86_64 emulator.
- [ ] Decide and publish the exact supported input/output codec and container matrix from tested results.
- [ ] Add a deterministic error when no decoder/encoder/muxer supports a chosen operation; verify failure never appears as success.
- [ ] Verify a killed worker cannot leave a confusing active job forever; reconcile terminal WorkManager states with history.
- [ ] Verify access to a saved output after app restart and after provider permission revocation.
- [ ] Check long exports for storage exhaustion, thermal throttling, memory pressure, and Android foreground-service time limits.
- [ ] Validate TalkBack, switch access, font scaling, contrast, landscape, and small-screen layouts.

## Privacy and user-facing behavior

- [ ] Publish a privacy policy that accurately describes local processing, diagnostics, permissions, and third-party libraries.
- [ ] Verify file contents are never uploaded; review all runtime dependencies and their network behavior.
- [ ] Review the requested notification permission wording and verify exports remain understandable if permission is denied.
- [ ] Confirm the app does not back up selected URIs or export history. The manifest currently disables Android backup.
- [ ] Add support/contact information, app version display, and a clear explanation of fast-copy versus precision behavior.

## FFmpeg and legal review

- [ ] Review FFmpegKit Maintained's exact pinned artifact, included components, notices, and license obligations before distribution.
- [ ] Include required license and third-party notices in the app's About/legal screen and release package.
- [ ] Review codec patent and distribution requirements for the territories where CutIt will be offered.
- [ ] Confirm the selected artifact supplies the intended encoders; the current `ffmpeg-kit-full` artifact is LGPL, not the GPL encoder bundle.
- [ ] Test the produced APK/AAB on all shipped ABIs. Version 8.1.9 publishes `arm64-v8a` and `x86_64`, not 32-bit ARM/x86.
- [ ] Inspect final app size and split delivery behavior; the full FFmpeg artifact is large.

## Android distribution

- [ ] Select final application id, version code/name, launcher icon, screenshots, and store listing.
- [ ] Create a production signing key, back it up securely, and keep it outside the repository.
- [ ] Build a signed release AAB, inspect its manifest and native libraries, and install a release-signed artifact on a clean device.
- [ ] Run Play Console pre-launch checks and resolve policy, target API, native page-size, and compatibility findings.
- [ ] Confirm crash reporting/diagnostics policy and add a support process before inviting external users.

## Still outside the current implementation

- Hybrid boundary stitching (re-encoded edge GOPs with a stream-copied middle) is not implemented. It requires safe keyframe discovery, codec-compatible joins, and per-container validation.
- The current precision path re-encodes the selected video/audio to MPEG-4/AAC. It is not lossless and may be slow for long or high-resolution sources.
- A complete in-app settings/about/legal/support experience and production signing configuration remain to be built.
