# NAGI CAMERA

A Kotlin Android camera app focused on a cinematic mobile workflow.

## Current implementation
- CameraX live preview and front/rear camera switching
- Video recording with optional microphone audio
- JPEG still-photo capture
- Zoom controls
- Camera2 capability detection and hardware-gated manual exposure/focus controls
- Creative color profiles and .cube 3D LUT import/rendering

Hardware support varies by Android device and vendor camera HAL. CI build success does not guarantee that every camera stream combination or manual control works on every phone.

## Build from GitHub Actions
1. Open the [Actions workflow](https://github.com/teamzyvorax/NAGI-CAMERA/actions/workflows/android-apk.yml).
2. Select a successful run.
3. Download the NAGI-CAMERA-debug artifact.

The workflow also runs on pushes to main. The artifact is a debug APK, not a signed Play Store release.

## Latest verified build
- Build #21: successful
- Commit: 0d680117f4fb61274806a3e6bf61a53e2b0111f3
- [Build logs and APK artifact](https://github.com/teamzyvorax/NAGI-CAMERA/actions/runs/51758039418)

## Development instructions
See [AGENTS.md](AGENTS.md) for the ZYVORA All-in-One Autonomous Development Skill and engineering/quality rules.
See [docs/DEVELOPMENT_STATUS.md](docs/DEVELOPMENT_STATUS.md) for verified progress, known limitations and next steps.

## LOG and RAW accuracy
Creative software profiles are not genuine manufacturer-native LogC3/S-Log3/V-Log capture unless the camera pipeline actually provides that encoding. RAW capability detection alone does not mean RAW/DNG capture is implemented. Formats, bit depth, frame rates and manual controls depend on the device.

## License
MIT