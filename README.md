# AutoStep for Android

Kotlin and Java Android app for workshop records, step timing, photos, Room drafts and submission recovery.

## Build

Open the repository root in Android Studio with JDK 17 and Android SDK 36. The minimum device version is Android 10 (API 29). Use `./gradlew :app:assembleDebug` on macOS/Linux or `.\gradlew.bat :app:assembleDebug` on Windows. The wrapper uses Gradle 8.11.1. The first build requires internet access for dependencies.

The portable debug build was compiled locally. Physical device behavior and live service integrations were not tested.

Start in [MainActivity](app/src/main/java/com/dhst/autostep/MainActivity.kt). Follow the editor through [step timing and submission](app/src/main/java/com/dhst/autostep/manager), [local records](app/src/main/java/com/dhst/autostep/data) and [the API client](app/src/main/java/com/dhst/autostep/api/ApiClient.kt). Regression tests are under [app/src/test](app/src/test).

## Public build

The real backend is replaced by `https://api.example.invalid` and the upload key is empty. Login and uploads require your own compatible test backend. No production account or demo credentials are distributed. The portable speech adapter reports unavailable speech input and allows manual typing. The original recognizer source remains in [src/vendor](app/src/vendor). To build that variant, provide an authorized Msc.jar and native libraries under app/libs, configure your own speech resources, then supply -PvoiceSdk. No commercial speech binaries or signing keys are bundled.

## 日本語

自動車の整備手順を写真・作業時間・テキストで記録する Android アプリです。下書き保存と送信処理の実装を確認できます。公開版は接続先と認証情報を差し替えています。
