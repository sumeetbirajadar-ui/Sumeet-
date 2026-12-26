# Sameer Camera

An Android camera app for video. It reads the scene and picks the settings, and lets you take over any of them.
Android 10 or later. All processing runs on the phone, and clips are saved to `Movies/Sameer Camera`.

## Build

    ./gradlew :app:assembleRelease        # app/build/outputs/apk/release/app-release.apk
    ./gradlew :app:testDebugUnitTest      # logic tests, plus screenshots in app/build/screens
    ./gradlew :app:lintDebug

Needs JDK 17 or later and the Android SDK (platform 36). Set `SAMEER_STILL=/path/photo.png` to use a photo in the screenshots.

## Layout

- `auto/`: decisions in plain Kotlin, no Android. Scene reading, settings, mood, light coaching, exposure aids.
  `Assistant` understands typed or spoken requests and `ShotCoach` guides shots and camera moves.
- `camera/`: `CameraEngine` drives CameraX. `LightRenderer` draws the live lighting and horizon lock.
- `ui/`: Compose screens, driven by one `CameraState` and the `CameraActions` interface.
- `assets/shaders/`: the lighting shader.

## Things worth knowing

- Phones refuse some mixes of 4K, 60 fps, HDR and stabilization. `RecordingPlan.fallbacks()` lists simpler ones to try, and gives up resolution last.
- Looks are tone curves run by the phone's image processor when it allows that, otherwise by the shader.
- The film shutter is 1/50 s where mains power is 50 Hz. 1/60 s would flicker under lamps there.
- Lamps on 50 Hz power pulse 100 times a second. `SteadyLight` takes over exposure when the phone picks a shutter that would flicker.
- Phone makers can hide lenses and modes from other apps. Settings > Share phone report lists what a phone allows.
- The internet permission comes from ML Kit face detection, which sends Google its own usage statistics. Video is never sent.
