# OwnCircle for Android

Android app for OwnCircle, a service for sharing your location within your own private circle. It recognises when you arrive at or leave a place and keeps your circle up to date, with as little battery and mobile data as it can.

The app is one part of a private setup: it talks to an OwnCircle server whose address is built into the APK, and only invited e-mail addresses can sign in. It is not a public service.

Requires Android 12 or newer and Google Play services.

## Install

1. Download `owncircle.apk` from the latest [release](../../releases/latest) on the phone.
2. Open it and allow your browser or file manager to install apps when Android asks.
3. Open OwnCircle and follow the setup: sign in (see below), read and accept the notice, choose the name you are shown with and on the same page accept an invitation or create a circle, grant the permissions, exclude the app from battery optimisation and switch sharing on.

## Updates

The app tells you when there is a newer release: a banner "Update to … available" with the button "Install". Android asks once to allow OwnCircle to install apps; after that you confirm each update in Android's own dialog. Nothing is loaded or installed without your tap.

- The app asks GitHub for the latest release of this repository only when you open it, each time (not again within a minute of its last answer), never in the background. No sign-in, identifier, key or location goes to GitHub; as with any download, GitHub sees your IP address.
- Before installing, the app checks that the file has the same package name and signature as the installed app and is newer.
- An update keeps your sign-in, places and waiting positions, and sharing goes on without opening the app.
- The installed version is shown under "Me". A tap on it opens the page with "Check for updates", which asks GitHub at once and says whether there is an update. Debug builds offer no updates and have no such button.

## Signing in

The first screen shows a map of a fixed example place with two made-up persons; it is only decoration and never shows where you are. There are two ways, and each address uses one of them:

- **Continue with email:** the app's own pages, where you create an account with e-mail address and password, confirm it with the code sent to you and can reset a forgotten password. The password is checked with SRP, so it is never sent, and the app does not store it.
- **Continue with Google:** your Google account, on a page in the browser.

The address has to be invited. Signing in again always asks anew, so you can choose another account.

If somebody else signs in on a phone, sharing stops, everything the app kept about the person before is removed from the phone (positions not yet sent included), and the setup starts again.

## Using it

The app is in German or English. You choose on the first screen or under "Me"; on the very first start the choice is preselected once by the country the server sees, otherwise the language of the phone counts.

- **Map:** the members of your circle live on a map, with the places and a list that shows where each one is and how their day went. A state older than 60 minutes is marked as such. People whose markers would overlap share one bubble that points to where they are. While somebody is on the way, a dotted line shows the way since their last stay; it is drawn from what the map has anyway and asks for nothing more. The app is connected only while the map is visible. If something is in the way of your own sharing, the map says so.
- **Opening:** the map shows at once what it knew last (persons with the time of their position, colours, places, today's bars, the map style), in the right view, and then refreshes it. Only the last state of each circle is kept on the phone, never in a backup; it is removed when the sign in expires, when you delete your data or somebody else signs in, and for a circle when you leave it.
- **A day:** tap a person in the list to see their day as a 24-hour ring around a map, with the stays and ways listed below. The button with the two arrows at the ring opens a map you can move and zoom, with the same section chosen. You see your own days without limit; others see the last 30 days (today and the 29 days before), and only if you allowed it. The app asks once whether your circles may see your days; "Me" changes it at any time.
- **Notifications:** arrival at and departure from the places of your circle. All are on; under "Circle", "Notifications" you switch them off per person and place, arrival and departure apart, or all together. They come in the language chosen in the app.
- **Circle:** members, invitations (only the creator can invite; no e-mail is sent), keys for the ioBroker adapter (under "ioBroker") and the places: "New place" creates one where you stand, with a radius shown on a map and optionally the connected Wi-Fi, and one of them can be marked as home. The arrow next to the name of the circle switches circles, creates one and shows open invitations. Each place has a symbol out of 16; without a choice home shows a house and every other place a pin. A key created by hand is shown only once.
- **Pair ioBroker:** instead of typing server address and key into the adapter, scan the QR code it shows (see below).
- **Me:** your name with "Change name" (the members of your circle and a connected ioBroker see it; in ioBroker the folder of the person changes too with adapter 0.3.0 or newer, so scripts that use it have to be adjusted); a large card in your colour with the sharing switch and the last report the server confirmed; the place you are at and how it was recognised; and whether everything is in order, or what is in the way, each with a way to fix it, and positions still waiting. Below that: sharing your history with your circles, your devices, the language, the version, the diagnostics with the last tracking events and deleting your data. The admin of the server also finds "Statistics" there: usage per user and circle and the AWS costs of a month, without any location.
- **Noticing that you set off:** while you rest, the app does not locate. Android's motion detection, a geofence around you and, without a known Wi-Fi, the phone's sensor for significant motion wake it. The sensor only leads to a short look whether you have left, at most about every 7 minutes. The app does not go to rest while its last position shows that you are moving.

## Pairing ioBroker

1. In the settings of the [OwnCircle adapter](https://github.com/pnientiedt/ioBroker.owncircle), let it show the pairing code. The phone has to be in the same network as ioBroker.
2. In the app, open "Circle", then "ioBroker", tap "Pair ioBroker" and scan the code. The scanner belongs to Google Play services; OwnCircle needs no camera permission.
3. Choose the circle and confirm. ioBroker can then read all locations of that circle.

The app creates an adapter key and sends it, with the server address, straight to ioBroker in your home network: encrypted with a one-time key from the code, through the Wi-Fi and to private IPv4 addresses only. A VPN that does not allow access to the local network has to be switched off for this. If ioBroker does not confirm, the key is revoked again; if the pairing is interrupted, the app says so at its next start. A code is only accepted from a scan inside the app, not from a link. Unencrypted traffic stays blocked for everything else. Creating a key and entering it by hand still works.

## Your data

- While sharing is on, the app records your location, also when it is closed. A permanent notification shows this.
- The members of your circle see your current location. The server keeps the history of your locations without time limit, until you delete your data. If you allow it, the members of your circle see your days of the last 30 days, with stays, ways and addresses.
- Notifications are sent with Firebase Cloud Messaging (Google) if the server has it set up; without it the app works, just without notifications. Google receives a token of the installation and the content of each message: names of the person, the place and the circle, and the time, but no coordinates. Nothing of Firebase is built into the app (no `google-services.json`): the settings come from the server. Analytics, the advertising ID and automatic registration are switched off; the token is created only after you signed in and is deleted when you sign out, change the account or delete your data.
- The last state of your circle that the map showed stays on the phone, so that it is there at once, with its time.
- The map is drawn with data from [OpenFreeMap](https://openfreemap.org) and OpenStreetMap; loading it tells that service which area you look at, and your IP address. The first screen loads the map of its example place already before you sign in.
- A position with an accuracy of 100 m or worse (cells or Wi-Fi, in a building or tunnel) is not sent and proves no arrival. It is used only to notice that a place was surely left, or while there is no better one yet.
- Positions that could not be sent yet are kept on the phone (at most 10,000) and are removed once the server has confirmed them.
- Nothing is included in Android backups or device transfers. The app writes no coordinates, network names, e-mail addresses or keys to the system log. The list of events under "Diagnostics" holds times, accuracy, the GPS mode and the number of places only.
- **Record diagnostics** (under "Diagnostics", off unless you switch it on, for 3 days at most) is for finding faults in locating. It records your **exact routes**: every reading with position, accuracy, speed, source, GPS mode, motion and whether it was sent, plus Wi-Fi and place changes, signals of the motion sensor, geofence or motion detection Android refused to set up, battery level, app and Android version and device model; never network names, e-mail addresses or keys. It is uploaded to your OwnCircle server, by itself only in Wi-Fi without a data limit or with "Send now", and leaves the phone's storage once uploaded, when you choose "Delete my data" or when another account signs in (at most 5 MB wait there). On the server only you see it in the web app, the operator can fetch it for troubleshooting, and it is deleted after 14 days.
- The pairing code is read with Google's code scanner (ML Kit, part of Google Play services), which may have to be downloaded before the first scan. The picture is processed on the phone; Google collects usage and diagnostic data about the scanner.
- "Delete my data" stops sharing and deletes your account and history on the server.

## Build it yourself

Needs JDK 21 and the Android SDK (`platforms;android-36`, `build-tools;36.0.0`). Point to the SDK with `ANDROID_HOME` or a `local.properties` file (`sdk.dir=…`), which is not part of the repository.

```sh
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

To talk to a server, set its address outside of the repository, for example in `~/.gradle/gradle.properties`:

```properties
owncircle.serverUrl=https://your.server.example
```

Without it the app builds and the tests run, but it cannot sign in.

A release is made by pushing a tag like `v1.2.3`. The workflow needs the repository secrets `ANDROID_KEYSTORE_B64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD` and `OWNCIRCLE_SERVER_URL`.

## Wi-Fi test while the phone sleeps

The app should notice a known Wi-Fi going away and coming back even in deep sleep (Doze). This test measures how long that takes. It needs a real phone, a USB cable and access to the router.

Prepare:

1. Install the app (the release APK, or the debug build with `./gradlew :app:installDebug`).
2. Open the app, grant all permissions and switch "Share location" on while the phone is connected to the Wi-Fi under test.
3. Under "Circle", tap "New place", add the connected Wi-Fi and save. The events under "Me", "Diagnostics" then show that the phone is at the place and GPS is off.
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

Read the result: "Me", "Diagnostics" lists the last 100 events with the time to the second. `WifiLost` marks the moment the loss arrived (GPS changes to `CHECK`), `WifiConnected` the moment the Wi-Fi was back. The difference to your noted times is the delay. The clocks of the phone and of the device you read the time from should agree.
