# Quiet Feed

Instagram for Android with the stories hidden: instagram.com in the app, with the stories bar and sponsored
posts removed, plus suggested posts and accounts to follow. Each one comes back with a switch in Settings
(long-press the app icon).
APKs are published as `quiet-feed-vN` releases (N = versionCode), which the app checks on launch.

Release: push a tag `quiet-feed-vN` with N above the last one. CI needs the `QUIET_FEED_KEYSTORE_B64`
and `QUIET_FEED_KEYSTORE_PASSWORD` secrets.
Local signed build: put `quiet-feed.jks` and `keystore.properties` in `signing/` (never committed),
then `VERSION_CODE=N ./gradlew assembleRelease`.
