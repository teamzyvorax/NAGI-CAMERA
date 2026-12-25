# NAGI CAMERA — Development Status

Last verified: 2026-12-25

## Repository
- GitHub: https://github.com/teamzyvorax/NAGI-CAMERA
- Default branch: main
- Development instructions: [AGENTS.md](../AGENTS.md)

## Latest verified CI build
- Build: #21
- Result: SUCCESS
- Commit: 0d680117f4fb61274806a3e6bf61a53e2b0111f3
- Workflow: https://github.com/teamzyvorax/NAGI-CAMERA/actions/runs/51758039418
- Artifact: NAGI-CAMERA-debug
- Artifact ID: 17837482558
- SHA-256: bb2773e2aeebd640851ac8ca6c10a826c18192f9d789424015a2ee8659fe06a0
- Artifact expiry: 2027-01-08

CI success proves the debug APK compiled and was uploaded. It does not prove camera operation on every phone or Play Store release readiness.

## Implemented in source (device validation pending)
- CameraX preview and rear/front lens selection
- Video recording with optional microphone audio
- JPEG still-photo capture
- Zoom and hardware-gated manual exposure/focus controls
- Camera2 capability reporting
- Creative color profiles and .cube LUT import/rendering

## Known limitations / validation required
- Camera hardware capabilities differ by model and vendor camera HAL.
- Preview + video + still-capture stream combinations may not be supported on every device.
- RAW capability is detected, but a verified RAW/DNG still-capture workflow is not confirmed.
- Imported LUT persistence/automatic restore after app restart is not confirmed.
- Histogram, zebra, focus peaking, level guide and other advanced monitoring features are not complete until wired to real frame analysis and tested.
- Physical-device tests are required for capture, recording, audio, camera switching, focus, exposure, storage, thermal behavior and app lifecycle.
- Privacy/backup configuration and release signing require a dedicated pre-release review.

## Bug register
| Issue | Status | Evidence |
|---|---|---|
| Build #20 Kotlin syntax error in photo-button layout | Fixed | Commit 0d680117; Build #21 success |
| Device-specific camera stream compatibility | Open | Requires physical-device test |
| RAW/DNG still capture | Not verified | Capability detection only |
| LUT restore after restart | Not verified | Requires implementation/test |

## Next recommended work
1. Run and test Build #21 APK on the target Vivo Android device.
2. Add runtime fallback if ImageCapture + Preview + VideoCapture cannot bind together.
3. Persist and restore imported LUT selection safely.
4. Implement real overlay/frame-analysis tools or remove misleading placeholders.
5. Add automated tests and complete privacy/backup review before release.