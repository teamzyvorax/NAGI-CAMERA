# NAGI CAMERA

A free Android camera app project focused on a clean cinematic workflow.

## Current status

This repository is being initialized. The first milestone is a working CameraX preview and video recording app. Manual camera controls, LOG recording capability detection, and LUT tools are planned as later milestones.

## Important about LOG / ARRI LogC3

The app will not claim to record genuine ARRI LogC3 unless the Android device's camera pipeline exposes a compatible recording path. A flat-looking filter is not the same as true LogC3 encoding. Actual formats, bit depth, frame rates, and manual controls depend on the phone's camera hardware and Android camera HAL.

## Build

1. Open this repository in Android Studio.
2. Let Gradle sync.
3. Run the `app` configuration on a physical Android device.
4. Grant camera and microphone permissions when prompted.

## Planned milestones

- [x] Android project scaffold
- [ ] Camera preview and video recording
- [ ] Device capability inspection
- [ ] Manual exposure, focus, and white balance where supported
- [ ] LOG profile support only where the device pipeline supports it
- [ ] LUT preview and color grading tools

## License

MIT
