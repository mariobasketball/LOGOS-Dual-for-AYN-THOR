# Logos Duo

**[Download the app](https://github.com/mariobasketball/LOGOS-Dual-for-AYN-THOR/raw/main/LogosDuo-Beta-1.0.7.apk)** (Android, a small `.apk` file).
Then see [Install](#install-on-the-thor), [Use](#use) or [What's in this project](#whats-in-this-project).

This is a simple app made specifically for LOGOS Bible Software users with AYN THOR or similar devices.

This app lets you use the top and bottom screens separately to view two resources at once. Great for research and when you're able to view multiple
sources without having to swap between them.

Tested and currently works on AYN THOR; not tested on other devices, though it loads a little slowly and is still being debugged.

This is an unofficial personal project. It is not made or endorsed by Logos or Faithlife, and it needs your own Logos account.

Each screen has its own row of tabs, and any tab can hold any resource. The app shows Logos' own web app (app.logos.com), so it needs an
internet connection.

## Install on the Thor

1. Download the app with the link at the top of this page, or from https://huggingface.co/mariobasketball/logos-duo, and tap it in the Files app.
2. Allow installs from that app if Android asks.
3. Open **Logos Duo**. It fills both screens.
4. Tap **Sign in** on one screen and use your Logos email and password. Google blocks its
   sign-in button inside apps like this one.

## Use

The same steps are in the app: **⋮ > Controls and help**.

1. **Sign in once**, on either screen, with your Logos email and password. The other screen follows. You can also look around without signing in.
2. **Open a book.** **+** opens a new tab on that screen: Library, Bible, Search, Factbook, Notes, or a copy of this tab. In the Library, tap
   anywhere on a book.
3. **Tabs.** Every tab stays in the dark bar at the top of its screen. Tap a tab to go back to it; **✕** closes it. Swipe the bar sideways to see
   more tabs. Hold a tab to move it to the other screen. Tabs, books and places are remembered when you close the app.
4. **The arrow** (↓ or ↑, or sideways → or ←) opens this page on the other screen, in a new tab. Nothing is removed there: the page you had is still in
   that screen's dark bar. The arrow is now a gold **↩** on both screens. Tap it to bring back what each screen had, even after you opened other books in the
   meantime. Those stay in the dark bar, and Link and the lock go back to how they were too. To send another page while ↩ shows: **⋮**, then
   **Open this on the other screen**.
5. **The chain and the lock.** Two switches, each with a job of its own. Gold means on. The app starts with both off.
   - **The lock is for scrolling.** 🔓 Unlocked: each screen scrolls by itself. 🔒 Locked: both scroll together, whichever one you move.
   - **The chain (Link) is for verses.** While it is whole, a verse you go to on one screen, typed or tapped, opens on the other one too. Broken: each
     screen keeps its own place.
   - What you see while locked: the same book on both reads like one long page, and the bottom screen goes on where the top one ends. Two different
     Bibles do that too, or stay on the same verse if the chain is whole, which is good for comparing them.
   - For one book across both screens, tap the arrow first and then the lock. A line that is cut off at the end of one screen shows again on the other.
     Books without Bible verses in common stay separate.
6. **Turn the screens** by turning the device: both screens turn with it, so you can hold it like a book. **↻** has three choices:
   - **Auto Rotate: On/Off.** Off keeps both screens as they are.
   - **Fix rotation**, if the picture is the wrong way: it matches both screens to how you hold the device. If that does not help, choose it again and
     put the device down on a table when it asks.
   - **Manual rotate:** turn both screens with ← and →, on the screen or on the D-pad.
   - While locked, the left screen comes first when sideways, otherwise the upper one. If the device itself refuses to turn, the app turns its own
     picture; Android's keyboard and messages then stay as they were.
7. **Dark mode: ⋮ > Dark mode.** It turns both screens dark at once, books included, and stays on until you switch it off. Pictures and covers keep
   their colors, and the words of Christ stay red.
8. **More, in ⋮:** text size for this screen (− and +), swap screens, another app on this screen, check for updates, help. In every menu the D-pad
   and A choose, and B closes it.

| Button | What it does |
|---|---|
| Left / right stick | Scroll the top (or left) / the other screen |
| L1, R1 / L2, R2 | Change tabs on the top / bottom screen |

**Another app on this screen** lists your apps and opens one here while Logos Duo stays on the other screen. To bring Logos Duo back, use ⋮ on the
other screen, or tap the Logos Duo icon for both screens. For downloaded books without internet, pick the regular Logos app from that list.

**Typing:** on a device that shows its keyboard on one screen only, it may not come up for a text box on the other one. The other screen then opens a
line to type in, and the text goes straight into the text box. Closing that line without using it keeps it from opening by itself again;
**⋮ > Type here from the other screen** opens it at any time.

**If a book does not appear** within about 15 seconds, or its page stays empty, a bar offers Logos' own **limited view**: the same books as plain
text, without the highlighting tools and Insights. The app never switches by itself. **⋮ > Limited view on this screen** and **Full view on this
screen** change it at any time. **Find out why** (also in ⋮ as **Books won't open? Check this screen**) opens a book in up to six ways and shows which
of them work. The result stays on the device.

## Privacy

Logos Duo collects nothing, tracks no one and sets no cookies of its own. It blocks the tracking, advertising and
usage-reporting services that Logos' website normally loads, and web-viewer statistics to Google.
What still connects: Logos itself (its pages keep you signed in with Logos' own sign-in cookie, and remember a few settings the same way;
the app copies the sign-in between the two screens, on the device only, so that one sign-in covers both),
Google's "not a robot" check on the Logos sign-in page, and Hugging Face for the update check, which
sends no name or device details. What you type is not kept by the app. The list of your apps is only shown on screen and never leaves the device.
The same goes for the motion sensor, which is only read to turn the screens (**Auto Rotate** and **Fix rotation**).

## Updates

The app looks for a new version when it opens, or from **⋮ > Check for updates**. Android asks once
for permission to install.

To publish a version:

1. Raise `versionCode` and `versionName` in `AndroidManifest.xml`.
2. Run `bash release.sh "What changed"`.
3. Upload the new `.apk` from `dist` to the page that `BASE` in `Updater.java` names, and then `latest.json`.

## What's in this project

To use the app you only need the `.apk` file. Everything else is the source code.

| File or folder | What it is |
|---|---|
| `LogosDuo-Beta-1.0.7.apk` | The app |
| `AndroidManifest.xml` | Its name, version and permissions |
| `src/app/logosduo` | The code, see below |
| `res/raw/pages.js` | Runs in each book's page: keeps the two screens together, exact to the line |
| `res/drawable`, `res/values` | The icon and the colors |
| `src/org/chromium` | Four names that Android's web viewer needs |
| `build.sh`, `release.sh` | Build the app and make a new version |

In `src/app/logosduo`:

| Looking for | File |
|---|---|
| One screen: its tabs, bar, menus, turning, buttons and help | `PaneActivity.java` |
| What the two screens do together: Link, lock, swapping | `Hub.java`, `Link.java` |
| Auto Rotate, and turning the picture | `Held.java`, `Turner.java` |
| One sign-in for both screens | `Own.java` |
| Blocking ads and tracking | `Blocker.java` |
| Updates | `Updater.java` |
| Typing from the other screen | `Typing.java` |
| Limited view, and the check for books that don't open | `Limited.java`, `Check.java` |
| Another app on one screen | `Apps.java` |
| Menus | `Choices.java` |
| Starting up | `LaunchActivity.java`, `TopActivity.java`, `BottomActivity.java`, `Duo.java` |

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
