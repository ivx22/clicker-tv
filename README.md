# Clicker

Phone remote for Android TV / Google TV that is just a web page: nothing to install on the phone. A replacement for the Google TV app's remote when that keeps dropping.

- Swipe pad or arrow buttons, OK, long press, Back, Home, power
- Volume and mute done on the TV itself, for TV sets that ignore volume commands over HDMI
- Play/pause, previous/next, rewind/forward
- Open apps and type into the TV's text boxes from the phone
- Held buttons repeat on the TV and stop within a second if the phone disappears
- Phones pair once with a 6-digit code shown on the TV; only home-network requests with a paired token are accepted

## Install

Android 13 or newer. Needs JDK 17 and Android SDK 35 to build.

```sh
./gradlew assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk
adb shell am start -n tv.clicker/.MainActivity
```

Then turn on Clicker under Settings › System › Accessibility on the TV. Open the address shown in the app on your phone, enter the code, and add the page to the home screen.

## Limits

- Long press does nothing in YouTube
- The page is plain HTTP, so use it only on a network you trust
