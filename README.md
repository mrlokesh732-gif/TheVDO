# Video Player (Android)

A simple local video player for Android, built with Kotlin, Jetpack Compose and Media3 (ExoPlayer).

## Features
- Lists all videos on the phone, grouped by folder
- Play / pause, 10-second forward and backward (buttons and double tap)
- Seek bar with current time and total duration
- Playback speed: 0.5x, 1x, 1.25x, 1.5x, 2x
- Aspect mode: Fit, Fill, Zoom
- Brightness control: swipe up/down on the left half
- Volume control: swipe up/down on the right half
- Lock button (hides controls and disables gestures; tap to show the unlock button)
- Resume: continues from where you stopped
- Landscape fullscreen
- Opens from file managers ("Open with")

## Requirements
- Android Studio (Ladybug or newer)
- JDK 17 (bundled with Android Studio)
- Android 8.0 (API 26) or newer on the device

## How to build and run
1. Open Android Studio, choose **Open**, and select this `VideoPlayer` folder.
2. Wait for Gradle sync to finish. If Android Studio asks to create a Gradle wrapper, accept.
3. Connect your phone (USB debugging on) or start an emulator.
4. Press **Run** (green triangle).

To get an APK: **Build > Build Bundle(s) / APK(s) > Build APK(s)**.

## Project structure
```
app/src/main/java/com/example/videoplayer/
  MainActivity.kt          Entry point, permission handling, screen switching
  data/VideoRepository.kt  Reads videos from MediaStore
  data/ResumeStore.kt      Saves last playback position per video
  ui/VideoListScreen.kt    Video list and permission screen
  ui/PlayerScreen.kt       Player, gestures, controls
  ui/Format.kt             Time and size formatting
```

## Notes
- Android 13+ uses `READ_MEDIA_VIDEO`; older versions use `READ_EXTERNAL_STORAGE`.
- Brightness changes only apply to this app's window and reset when you leave the player.
