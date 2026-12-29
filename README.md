# Clicker

Phone remote for Android TV / Google TV that is just a web page: nothing to install on the phone. A replacement for the Google TV app's remote when that keeps dropping.

- Swipe pad or arrow buttons, OK, long press, Back, Home, power
- Volume and mute done on the TV itself, with its own on-screen bar, for TV sets that ignore volume commands over HDMI
- Play/pause, previous/next, rewind/forward
- Open apps and type into the TV's text boxes from the phone
- Held buttons repeat on the TV and stop within a second if the phone disappears
- Phones pair once with a 6-digit code shown on the TV; only home-network requests with a paired token are accepted

## Install

You install one app on the TV. Phones only open a web page, so there is nothing to install on them.

### 1. On the TV

Needs Android 13 or newer, and a computer with [adb](https://developer.android.com/tools/releases/platform-tools) on the same Wi-Fi.

1. Turn on developer options: Settings › System › About, then press OK on **Android TV OS build** seven times.
2. Go to Settings › System › Developer options › **Wireless debugging**, turn it on and choose **Pair device with pairing code**.
3. On the computer, pair with the address and code shown there, then connect with the address on the main Wireless debugging screen (the two ports are different):

   ```sh
   adb pair <tv-ip:pairing-port>
   adb connect <tv-ip:port>
   ```

4. Download [clicker.apk](https://github.com/ivx22/clicker-tv/releases/latest/download/clicker.apk) and install it:

   ```sh
   adb install -r clicker.apk
   ```

5. Turn on **Clicker** under Settings › System › Accessibility. This is what lets it press buttons. Or from the computer:

   ```sh
   adb shell 's=$(settings get secure enabled_accessibility_services); c=tv.clicker/tv.clicker.RemoteService; [ "$s" = null ] && s=; case "$s" in *$c*) ;; *) settings put secure enabled_accessibility_services "${s:+$s:}$c";; esac; settings put secure accessibility_enabled 1'
   ```

6. Open **Clicker** on the TV. It shows the address for your phones, like `http://192.168.0.5:8765`.

You can turn Wireless debugging off again afterwards.

> **Tip: reserve the TV's address in your router.** Routers can give the TV a different address after a restart, and then the page saved on your phone stops opening. To keep it the same:
>
> 1. Open your router's settings page and find **Static DHCP**, **DHCP reservation** or **Address reservation**, usually under LAN or DHCP.
> 2. Pick the TV from the list of connected devices, or type in its MAC address (on the TV: Settings › Network & Internet › your Wi-Fi).
> 3. Give it the address Clicker shows now, and save.

### 2. On an iPhone or iPad

1. On the same Wi-Fi, open the address from the TV in **Safari**.
2. Tap **Show the code** and type the six digits the TV shows. You do this once per phone.
3. Tap Share › **Add to Home Screen**. Clicker now opens full screen, like an app.

If it asks for a code again the first time you open it from the home screen, pair once more there.

### 3. On an Android phone

1. On the same Wi-Fi, open the address from the TV in **Chrome**.
2. Tap **Show the code** and type the six digits the TV shows.
3. Tap ⋮ › **Add to Home screen**.

### If it doesn't work

- **Page doesn't open:** check the phone is on the same Wi-Fi (not mobile data, a guest network or a VPN), and that the address still matches the one in Clicker on the TV.
- **"Clicker is off" on the TV:** turn it on again under Accessibility.
- **Lost or sold a phone:** open Clicker on the TV and choose **Unpair all phones**.

### Build it yourself

JDK 17 and Android SDK 35: `./gradlew assembleRelease`

## Limits

- Long press does nothing in YouTube
- Volume can only go down from the TV set's own level, so set that to the loudest you want
- The page is plain HTTP, so use it only on a network you trust
