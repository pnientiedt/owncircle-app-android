# OwnCircle for Android

Android app for OwnCircle, a service for sharing your location within your own private circle.

## Build

Needs JDK 21 and the Android SDK (`platforms;android-36`, `build-tools;36.0.0`). Point to the SDK with `ANDROID_HOME` or a `local.properties` file (`sdk.dir=…`), which is not part of the repository.

```sh
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

## Wi-Fi test while the phone sleeps

The app should notice a known Wi-Fi going away and coming back even in deep sleep (Doze). This test measures how long that takes. It needs a real phone, a USB cable and access to the router.

Prepare:

1. Install the debug build: `./gradlew :app:installDebug`.
2. Open the app, grant all permissions and switch "Share location" on while the phone is connected to the Wi-Fi under test.
3. Tap "Add connected Wi-Fi as a known place" (debug build only). The last events then show that the phone is at the place and GPS is off.
4. For the run with the battery exemption, set the app to "Unrestricted" in the Android battery settings; for the run without it, to "Optimized".

Run:

```sh
adb shell dumpsys battery unplug        # pretend not to be charging
adb shell dumpsys deviceidle force-idle # enter Doze, screen off
```

Switch the Wi-Fi off at the router, note the time to the second, wait, switch it on again and note that time too. Do this three times with and three times without the battery exemption, then restore the phone:

```sh
adb shell dumpsys deviceidle unforce
adb shell dumpsys battery reset
```

Read the result: the debug screen lists the last 100 events with the time to the second. `WifiLost` marks the moment the loss arrived (GPS changes to `CHECK`), `WifiConnected` the moment the Wi-Fi was back. The difference to your noted times is the delay. The clocks of the phone and of the device you read the time from should agree.
