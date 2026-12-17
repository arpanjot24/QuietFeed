# Quiet Feed: handoff notes

Original cloud session: https://claude.ai/code/session_017ibYAwQgNKZerS85ZkqTZW

## What the user asked for
An Android app for their own Instagram account where:
1. Stories are hidden by default; a button shows if anyone posted and opens them.
2. A switch decides whether people see that they viewed their story (off by default).
3. No ads.
4. It is a real Android app (native screens), not the website in a frame.
5. Auto-update: the app shows "Update available" when a new version is published.

## Where things are
- Code: public repo `arpanjot24/QuietFeed`, branch `main` (moved from the `quiet-feed` branch of `gk-prep-releases` on 2026-12-17; releases v1-7 were never published there).
- Package `com.example.igwrapper`, app name "Quiet Feed", plain Java, minSdk 24, targetSdk 35.
- `Api.java`: Instagram's unofficial web endpoints with the login cookies (timeline, reels_tray, reels_media, likes, story seen). Ads are dropped while parsing. Unit tests in `ApiTest.java`.
- `LoginActivity.java`: Instagram's own login page in a WebView; leaves for the native feed once logged in (`Links.isPastLogin`).
- `FeedActivity` (feed + Stories button + menu), `StoriesActivity` (who posted), `ViewerActivity` (full-screen photos/videos/stories).
- `Updater.java`: checks GitHub releases tagged `quiet-feed-vN` (N = versionCode), downloads and installs.
- `.github/workflows/quiet-feed-release.yml`: pushing tag `quiet-feed-vN` builds, signs and publishes. It skips until the repo secrets `QUIET_FEED_KEYSTORE_B64` and `QUIET_FEED_KEYSTORE_PASSWORD` exist.

## Signing key (important)
On 2026-12-17 the app moved to a new key (alias `quietfeed`, random password), made on the user's PC. The old
`androiddebugkey` key is retired, so the phone had to uninstall versions 1-7 once before installing version 8.
Nothing about the key is in git. Local builds read `signing/keystore.properties` and `signing/quiet-feed.jks`
(backup: `C:\Users\hp\android-build-tools\quietfeed.keystore` + `quietfeed-signing.properties`).
CI needs the secrets `QUIET_FEED_KEYSTORE_B64` (contents of `signing/quiet-feed.jks.b64.txt`) and `QUIET_FEED_KEYSTORE_PASSWORD`.
A different key means the phone refuses updates.

## Status at handoff
- Latest build: version 7 (sent to the user as an APK; no GitHub release published yet).
- Login: worked after waiting out Meta's captcha loop. Version 7 fixes being left on the website after login.
- Not yet confirmed with a real account: whether the native feed and stories load (the endpoints are unofficial and may need adjusting).
- User has not yet added the `QUIET_FEED_KEYSTORE_B64` secret, so in-app auto-update has nothing to find yet.
- Not built yet: creating posts, comments, profiles, search, DMs, Reels tab, notifications, inline video in the feed.

## Do not
- Disguise the app's identity to get past Meta's security checks (declined in the original session).

## Build
`VERSION_CODE=N ./gradlew testDebugUnitTest assembleRelease` -> `app/build/outputs/apk/release/app-release.apk`
