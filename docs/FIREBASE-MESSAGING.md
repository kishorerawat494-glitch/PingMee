# PingMee Firebase Android setup
- Firebase project: `pingmee-d2876`; Android app: `com.pingmee.app`.
- Put the non-secret Android client config, `google-services.json`, beside `app/build.gradle` (Drive tree `PingMee/app/app/`). Never put a service account or private key in that folder.
- The Groovy Gradle build applies Google Services and includes the Messaging SDK when the verified client config is present. FCM token auto-init and Analytics collection are disabled by default.
- `build-apk.sh` is the legacy standalone build and does not resolve or package the Firebase Gradle dependencies. Family push requires the Gradle-built APK once the receiver and sender are connected.
- This step configures the Android Firebase dependency only. Device registration, the authenticated Family dispatcher, FCM sender authorization, assignment receipt and due-time alarm on a second phone are not live yet.
