# AutoStep for Android

[English](#english) · [日本語](#日本語) · [中文说明 · Android 维修工序记录](#中文说明)

## English

Kotlin and Java Android app for workshop records, step timing, photos, Room drafts and submission recovery.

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

## Build

Open the repository root in Android Studio with JDK 17 and Android SDK 36. The minimum device version is Android 10 (API 29). Use `./gradlew :app:assembleDebug` on macOS/Linux or `.\gradlew.bat :app:assembleDebug` on Windows. The wrapper uses Gradle 8.11.1. The first build requires internet access for dependencies.

The portable debug build was compiled locally. Physical device behavior and live service integrations were not tested.

Start in [MainActivity](app/src/main/java/com/dhst/autostep/MainActivity.kt). Follow the editor through [step timing and submission](app/src/main/java/com/dhst/autostep/manager), [local records](app/src/main/java/com/dhst/autostep/data) and [the API client](app/src/main/java/com/dhst/autostep/api/ApiClient.kt). Regression tests are under [app/src/test](app/src/test).

## Public build

The real backend is replaced by `https://api.example.invalid` and the upload key is empty. Login and uploads require your own compatible test backend. No production account or demo credentials are distributed. The portable speech adapter reports unavailable speech input and allows manual typing. The original recognizer source remains in [src/vendor](app/src/vendor). To build that variant, provide an authorized Msc.jar and native libraries under app/libs, configure your own speech resources, then supply -PvoiceSdk. No commercial speech binaries or signing keys are bundled.

---

## 日本語

整備作業の写真・時間・手順を記録する Android アプリです。写真のアップロードが途中で失敗したときに、どこから再開できるかをコードで追えます。

### 実装の見どころ

記録画面では、写真を1枚送るたびに端末内のパスとアップロード先の URL を保存します。3枚目で失敗した場合、再試行時に元ファイルが残っていれば、送信済みの2枚をスキップできます。詳細画面の `uploadDetail` は単一画像の送信に失敗しても処理を続けるため、記録画面との違いも確認できます。

### 確認の手順

[記録画面](app/src/main/java/com/dhst/autostep/MainActivity.kt)から、[Room への下書き保存](app/src/main/java/com/dhst/autostep/data/TaskRepository.kt)と[写真の送信処理](app/src/main/java/com/dhst/autostep/manager/TaskSubmission.kt)を順に追えます。全写真の送信後に作業記録自体の登録結果も確認してください。

JDK 17、Android SDK 36、Android 10 以上を使用します。Windows でのビルドは `.\gradlew.bat :app:assembleDebug` です。公開版は手入力に対応し、ログインと送信には互換性のあるテストサーバーが必要です。実機とオンライン機能は未検証です。

---

## 中文说明

AutoStep 让维修人员按工序拍照、计时、填写说明，并将未完成的记录保存为 Room 草稿。项目使用 Kotlin 和 Java。

**第三张照片上传失败时会怎样？** [提交逻辑](app/src/main/java/com/dhst/autostep/manager/TaskSubmission.kt)每传完一张就保存本地路径和远端地址。第三张失败后，本次上传停止。重试时，如果前两张的本地文件仍在且上传记录有效，应用会跳过它们。照片上传成功和整份维修记录提交成功要分开判断。

从 [MainActivity](app/src/main/java/com/dhst/autostep/MainActivity.kt) 进入编辑流程，再看[草稿管理](app/src/main/java/com/dhst/autostep/data/TaskRepository.kt)和[回归测试](app/src/test)。

使用 JDK 17、Android SDK 36 和 Android 10 及以上设备。Windows 下运行 `.\gradlew.bat :app:assembleDebug`。公开版支持手动输入，登录和上传需要自备兼容测试服务。截图展示原有流程。便携调试版曾编译通过，实机和在线服务尚未验证。
