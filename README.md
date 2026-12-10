# Card Lock

Personal Android app. Blocks the apps you pick; tap your registered NFC card to unlock. Each lock has its own card and its own apps.

Every push builds a signed APK and publishes it to the `card-lock-latest` release, which the app checks for updates (open the app, tap Install update). The APK is signed with the fixed key in `app/cardlock.keystore` so each build can update the last one.

The card number is never stored, only a salted PBKDF2 hash, in private app storage.
