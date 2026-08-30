# Androidクライアント

Kotlin、Jetpack Compose、Material 3、Navigation Compose、ViewModel、RoomおよびPreferences DataStoreを使う単一Activity構成です。API 31〜36を対象とし、登録データ・設定・取得済みプリセットは端末内に保存します。

## 検証

```sh
./gradlew clean testDebugUnitTest lintDebug assembleDebug
./gradlew connectedDebugAndroidTest # 接続端末または起動済みエミュレータが必要
```

ステージング環境のFirebase/API設定は、端末試験環境へ別途配置し、バージョン管理対象外とします。Android Auto Backupおよび端末間転送はManifestとデータ抽出ルールで無効化しています。

## リリースゲート検証記録

2026-08-30時点の検証結果です。端末上の検証では、試験開始前に対象端末のBluetoothを無効化しました。

| 検証 | 結果 |
| --- | --- |
| `testDebugUnitTest` | 成功（全単体テスト） |
| `lintDebug` | 成功 |
| `assembleDebug` | 成功 |
| `assembleRelease` | 成功 |
| `assembleDebugAndroidTest` | 成功 |
| `connectedDebugAndroidTest`（API 31 `Pixel_6_Pro`） | 成功（49テスト） |
| `connectedDebugAndroidTest`（API 36 `Pixel_9`） | 成功（49テスト） |
| 新規登録→編集→無効化→検索→削除→集計→設定変更 | 成功（`ReleaseGateE2ETest`） |
| オフライン・同期失敗後の既存プリセット利用 | 成功（同期単体・統合テスト） |
| API送信データ・永続ログ・バックアップ除外 | 成功（APIクライアント、Manifest、データ抽出ルールおよび端末テストで確認） |
