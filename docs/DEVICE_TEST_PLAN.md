# CutIt device test plan

This checklist is for physical-device testing after Android Studio builds and installs the debug APK. No device validation is implied by this document.

## Core editor

- [ ] Open MP4, MKV, MOV, and WebM sources from the system document picker; confirm unsupported sources show a readable error.
- [ ] Check preview, play/pause, ±10 second seeking, and frame stepping near the beginning and end of the clip.
- [ ] Drag the IN/OUT handles on the clip-range bar; confirm the timestamp fields and selected duration update. Enter exact milliseconds and confirm the handles follow.
- [ ] Tap/drag inside the selected range to scrub. Confirm the preview, ±10 second controls, frame stepping, and playback stay inside IN/OUT.
- [ ] Confirm thumbnails show frames from the selected range and update when its boundaries change.
- [ ] Confirm thumbnails show frames from the selected range and update when its boundaries change.
- [ ] Enter start/end timecodes with milliseconds; verify invalid, reversed, negative, and beyond-duration values are rejected.
- [ ] Try a long source (at least 2.5 hours) and confirm opening the editor does not extract thumbnails for the entire movie.
- [ ] Rotate the device and verify the selection, selected streams, and export status remain understandable.

## Export compatibility and output

- [ ] Fast stream-copy an H.264/AAC MP4 at a keyframe boundary; inspect duration, audio, seeking, and playback in another player.
- [ ] Fast stream-copy at a non-keyframe boundary; confirm the UI explains keyframe-limited cuts and record the actual boundary behavior.
- [ ] Try HEVC and AV1 sources on devices that can decode them; compare preview support with export support.
- [ ] Try MKV, MOV, and WebM stream combinations, including audio and subtitle tracks; confirm incompatible output choices are disabled.
- [ ] Precision-export a short H.264/AAC sample to MP4, MKV, and MOV. Verify the resulting codec, duration, A/V sync, and boundary accuracy.
- [ ] Verify precision mode excludes subtitles and data streams and clearly communicates its MPEG-4/AAC output behavior.
- [ ] Export a long segment while monitoring progress, notification actions, thermal load, memory use, and available storage.
- [ ] Cancel during processing and confirm the job stops, its partial document is removed when the provider permits deletion, and history shows cancellation.
- [ ] Force-stop/relaunch during an export; verify WorkManager continues or reports the final state and the app reconnects to the job.
- [ ] Deny notification permission at export start; verify the user sees the in-app warning and can still monitor/cancel from CutIt.
- [ ] Relaunch after completion and confirm recent export history persists and the Open action resolves to the saved document.
- [ ] Simulate an output provider that rejects writes or deletion; confirm failure is surfaced and no successful export is recorded.

## Device/API coverage

- [ ] Test one API 24–28 device/emulator and one current Android device, including document permissions and background execution.
- [ ] Test a low-memory device with an 8 GB host baseline, and verify scrolling/preview remain responsive during thumbnail generation.
- [ ] Test portrait and landscape layouts, dark theme readability, and large accessibility font scaling.

## Known current scope

- Hybrid boundary stitching (re-encoded boundary GOPs plus a copied middle segment) is not implemented. It needs keyframe discovery and reliable segment concatenation across source codecs and containers; the current modes are fast stream-copy and full selected-track precision re-encode.
- Frame stepping requests an exact Media3 seek, but a decoder can still display the nearest available decoded frame for variable-frame-rate media.
- Precision output currently uses FFmpeg MPEG-4 video and AAC audio; it is not a quality-preserving remux and can be slow on long/high-resolution clips.
- A failed/cancelled export attempts to delete the partial output through the document provider. Providers may deny deletion; verify this with the selected storage provider.
