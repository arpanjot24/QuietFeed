# Quiet Feed

Android app for Instagram: stories only behind a button, optional hidden story views, no ads.
Source lives on this `quiet-feed` branch; APKs are published as `quiet-feed-vN` releases (N = versionCode),
which the app checks on launch. GK Prep's releases on `main` use plain `vN` tags and are untouched.

Release: push a tag `quiet-feed-vN` with N above the last one. CI needs the `QUIET_FEED_KEYSTORE_B64` secret.
Local signed build: put the key at `signing/quiet-feed.jks`, then `VERSION_CODE=N ./gradlew assembleRelease`.
