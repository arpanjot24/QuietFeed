# Quiet Feed: handoff notes

Original cloud session: https://claude.ai/code/session_017ibYAwQgNKZerS85ZkqTZW

## What the user wants
Instagram on Android with the stories hidden. Also: no ads, and in-app updates.

History: versions 1-9 were a native app built on Instagram's unofficial endpoints. Instagram blocked those
requests (`400 {"spam":true}` for the feed, an HTML page for the stories tray). On 2026-12-17 the user chose
to switch to the website instead: version 10 is instagram.com in a WebView with the stories bar hidden.

## Where things are
- Code: public repo `arpanjot24/QuietFeed`, branch `main`.
- Package `com.example.igwrapper`, app name "Quiet Feed", plain Java, minSdk 24, targetSdk 35.
- `FeedActivity.java`: the one screen. instagram.com in a WebView (login happens there too), full screen with
  no title bar; the strips behind the system bars take the page's colour (black on Reels). Settings and
  "Check for updates" are long-press shortcuts on the app icon (`res/xml/shortcuts.xml`). Settings has a switch
  per hidden kind: stories, ads, suggested posts, people to follow (all hidden by default).
  Other sites open in the phone's browser (`Links.java`). Blocks `/stories/` pages while stories are hidden.
- `assets/quiet.js`: added at document start (androidx.webkit). Marks elements with `data-quiet="<kind>"` and
  collapses them to height 0. Never `display:none`: Instagram's feed is virtualized and goes blank with it.
  Stories bar only on the home page (`/`) and only a short wide strip, so Messages and Reels are untouched.
  Ad reels (`reelAd`) keep their height, are invisible, muted, and scrolled past in the swipe direction.
  When Instagram changes its page, this is the file to fix.
- Version 12 extras (each a Settings switch, read by the script via `QuietApp.flags()`): hide Reels in the feed,
  Explore grid (Search stays), Reels tab, counts; stop at "You're all caught up"; Reels auto-scroll (the app sends
  a real swipe, `swipeUp()`), keep sound, daily limit (`reelsTick`), fit video in landscape; pull to refresh
  (`top()` says when the page is at the top); dark mode (values-night theme); Save button (asks
  `/api/v1/media/<id>/info/` like Instagram's page does, then DownloadManager); open instagram.com links
  (the `LinkAlias` activity-alias, enabled from Settings).
- The WebView must be added with MATCH_PARENT: wrap-content makes `100vh` 0 in the page and Reels go black.
- Debugging the page: when USB or wireless debugging is on, the WebView can be inspected
  (`adb forward tcp:9333 localabstract:webview_devtools_remote_<pid>`, then Chrome DevTools protocol).
- `Updater.java`: checks GitHub releases tagged `quiet-feed-vN` (N = versionCode), downloads and installs.
- `.github/workflows/quiet-feed-release.yml`: pushing tag `quiet-feed-vN` builds, signs and publishes.

## Signing key (important)
On 2026-12-17 the app moved to a new key (alias `quietfeed`, random password), made on the user's PC. The old
`androiddebugkey` key is retired, so the phone had to uninstall versions 1-7 once before installing version 8.
Nothing about the key is in git. Local builds read `signing/keystore.properties` and `signing/quiet-feed.jks`
(backup: `C:\Users\hp\android-build-tools\quietfeed.keystore` + `quietfeed-signing.properties`).
CI secrets `QUIET_FEED_KEYSTORE_B64` and `QUIET_FEED_KEYSTORE_PASSWORD` are set on the repo.
A different key means the phone refuses updates.

## Status
- v8 published on GitHub (old native app). v10 (website) tested on the user's Lenovo tablet (TB373FU):
  stories bar hidden, feed visible, opening a story sends you back to the feed.
- The user's Xiaomi phone blocks installs over adb ("Install via USB" off) and Play Protect sometimes blocks
  sideloads: copy the APK to Download and install from the file manager.
- Not done: hiding stories on profile pages (the ring around a profile picture), hiding "seen" on stories.

## Do not
- Disguise the app's identity to get past Meta's security checks (declined in the original session).

## Build
`VERSION_CODE=N ./gradlew testDebugUnitTest assembleRelease` -> `app/build/outputs/apk/release/app-release.apk`
(on this PC: JAVA_HOME and the SDK are in `C:\Users\hp\android-build-tools`).
