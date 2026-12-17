# Quiet Feed

Android app for Instagram: stories only behind a button, optional hidden story views, no ads.
APKs are published as `quiet-feed-vN` releases (N = versionCode), which the app checks on launch.

Release: push a tag `quiet-feed-vN` with N above the last one. CI needs the `QUIET_FEED_KEYSTORE_B64`
and `QUIET_FEED_KEYSTORE_PASSWORD` secrets.
Local signed build: put `quiet-feed.jks` and `keystore.properties` in `signing/` (never committed),
then `VERSION_CODE=N ./gradlew assembleRelease`.
