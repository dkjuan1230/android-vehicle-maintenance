# AutoStep for Android

Kotlin and Java Android app for workshop records, step timing, photos, Room drafts and submission recovery.

整備作業の写真・時間・手順を記録する Android アプリです。写真のアップロードが途中で失敗したときに、どこから再開できるかをコードで追えます。

<img src="docs/screens/editor.jpg" width="34%" alt="Android editor with timed disassembly steps"> <img src="docs/screens/steps.jpg" width="34%" alt="Android step list with durations and a new entry">

Android recording screen · 作業手順の入力と工程別タイマー。These captures show the original workflow. The public build needs a test backend and uses manual text input.

[Compare the SwiftUI implementation](https://github.com/dkjuan1230/ios-vehicle-maintenance)

## Architecture · 処理の流れ

```mermaid
flowchart TD
  A[MainActivity] --> B[StepTimer]
  A --> C[Draft storage]
  C --> D[TaskRepository / Room]
  A -->|Snapshot| E[TaskSubmission]
  E -->|Upload photo| F[StepImages]
  E <-->|Progress per task| G[DataManager]
  E -->|Submit record| H[ApiClient]
```

### What happens if photo 3 fails?

In the recording flow, [TaskSubmission.uploadRecording](app/src/main/java/com/dhst/autostep/manager/TaskSubmission.kt) saves each successful local path and remote URL. A failed upload stops that attempt. On retry, the app restores mappings for files that still exist and skips those uploads. [TaskRepository](app/src/main/java/com/dhst/autostep/data/TaskRepository.kt) manages drafts separately. A saved photo URL alone cannot confirm that the final record reached the server.

### 実装の見どころ

記録画面では、写真を1枚送るたびに端末内のパスとアップロード先の URL を保存します。3枚目で失敗した場合、再試行時に元ファイルが残っていれば、送信済みの2枚をスキップできます。詳細画面の `uploadDetail` は単一画像の送信に失敗しても処理を続けるため、記録画面との違いも確認できます。

## Build

Open the repository root in Android Studio with JDK 17 and Android SDK 36. The minimum device version is Android 10 (API 29). Use `./gradlew :app:assembleDebug` on macOS/Linux or `.\gradlew.bat :app:assembleDebug` on Windows. The wrapper uses Gradle 8.11.1. The first build requires internet access for dependencies.

The portable debug build was compiled locally. Physical device behavior and live service integrations were not tested.

Start in [MainActivity](app/src/main/java/com/dhst/autostep/MainActivity.kt). Follow the editor through [step timing and submission](app/src/main/java/com/dhst/autostep/manager), [local records](app/src/main/java/com/dhst/autostep/data) and [the API client](app/src/main/java/com/dhst/autostep/api/ApiClient.kt). Regression tests are under [app/src/test](app/src/test).

## Public build

The real backend is replaced by `https://api.example.invalid` and the upload key is empty. Login and uploads require your own compatible test backend. No production account or demo credentials are distributed. The portable speech adapter reports unavailable speech input and allows manual typing. The original recognizer source remains in [src/vendor](app/src/vendor). To build that variant, provide an authorized Msc.jar and native libraries under app/libs, configure your own speech resources, then supply -PvoiceSdk. No commercial speech binaries or signing keys are bundled.
