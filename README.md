# Logos Duo

This is a simple app made specifically for LOGOS Bible Software users with AYN THOR or similar devices.

This app lets you use the top and bottom screens separately to view two resources at once. Great for research and when you're able to view multiple
sources without having to swap between them.

Tested and currently works on AYN THOR; not tested on other devices, though it loads a little slowly and is still being debugged.

This is an unofficial personal project. It is not made or endorsed by Logos or Faithlife, and it needs your own Logos account.

Each screen has its own row of tabs, and any tab can hold any resource. The app shows Logos' own web app (app.logos.com), so it needs an
internet connection.

## Install on the Thor

1. Download the newest `.apk` from the list of files at the top of this page, or from https://huggingface.co/mariobasketball/logos-duo, and tap it in the Files app.
2. Allow installs from that app if Android asks.
3. Open **Logos Duo**. It fills both screens.
4. Tap **Sign in** on one screen and use your Logos email and password. Google blocks its
   sign-in button inside apps like this one.

## Use

| Control | What it does |
|---|---|
| **+** | New tab on this screen: Library, Bible, Search, Factbook, Notes, or a copy of this tab |
| **↓ / ↑** | Open this page on the other screen too |
| Hold a tab | Move it to the other screen, open it there too, or close it |
| **Link on / Link off** | On (gold) = both screens follow the same verse, led by the screen you touch. Turning it on brings the other screen to your verse. Off (grey) = separate |
| **⋮** | Swap screens, rotate, text size for this screen, another app on this screen, check for updates, help |
| Left / right stick | Scroll the top / bottom screen |
| L1, R1 / L2, R2 | Change tabs on the top / bottom screen |

Tabs, books and places are remembered when you close the app.

In the Library, tap anywhere on a book to open it.

Both screens use Logos' full view. **⋮ > Limited view on this screen** changes one of them to Logos' own **limited view**:
the same books as plain text, without the highlighting tools and Insights. **⋮ > Full view on this screen** changes it back.
If a book does not appear within about 15 seconds, or its page stays empty, a bar offers that switch; the app never
switches by itself. **Find out why** (also in ⋮ as **Books won't open? Check this screen**) opens a book in up to six ways
and shows which of them work. The result stays on the device.

Each screen runs as a program of its own, so that both have room to show a book in full view.

When no book is open, the screen shows the Library.

**Keyboard:** on a device that shows its keyboard on one screen only, it may not come up for a text box on the other
one. The other screen then opens a line to type in, and the text goes straight into the text box. Closing that line
without using it keeps it from opening by itself again; **⋮ > Type here from the other screen** opens it at any time.

**Rotate** (in ⋮) turns this screen or both, for holding the Thor like a book. The choice is remembered.

**Another app on this screen** (in ⋮) lists your apps and opens one here while Logos Duo stays on the other
screen. To bring Logos Duo back, use ⋮ on the other screen, or tap the Logos Duo icon for both screens. For
downloaded books without internet, pick the regular Logos app from that list.

## Privacy

Logos Duo collects nothing and has no tracking of its own. It blocks the tracking, advertising and
usage-reporting services that Logos' website normally loads, and web-viewer statistics to Google.
What still connects: Logos itself (including its sign-in cookie, which is what keeps you signed in; the app copies it
between the two screens, on the device only, so that one sign-in covers both),
Google's "not a robot" check on the Logos sign-in page, and Hugging Face for the update check, which
sends no name or device details. What you type is not kept by the app. The list of your apps is only shown on screen and never leaves the device.

## Updates

The app looks for a new version when it opens, or from **⋮ > Check for updates**. Android asks once
for permission to install.

To publish a version:

1. Raise `versionCode` and `versionName` in `AndroidManifest.xml`.
2. Run `bash release.sh "What changed"`.
3. Upload the new `.apk` from `dist` to the page that `BASE` in `Updater.java` names, and then `latest.json`.

## Build

On Windows, in Git Bash, without Gradle. You need the Android SDK (build-tools 36.0.0 and platform 35) and a JDK, 17 or newer:

```bash
export ANDROID_HOME="C:/path/to/Android/Sdk"
export JAVA_HOME="C:/path/to/jdk"
export LOGOSDUO_KEY_PASS="a password for your signing key"
bash build.sh
```

The first build makes a signing key in `.android` in your user folder. Keep that key private and safe: updates only install over the
existing app when they are signed with the same key. For the same reason, an app you build yourself does not install over the one from
this page; remove that one first.

## License

The code of this app is under the [MIT License](LICENSE).

That license covers this app's own code only. It gives no rights to Logos' software, website, books, name or logos, which belong to
Logos (Faithlife, LLC) and its partners. Using Logos through this app is still subject to Logos' own terms.

The four small files in `src/org/chromium` are not covered either. They repeat names from the [Chromium project](https://www.chromium.org/),
which has its own license, so that the app can talk to Android's web viewer.
