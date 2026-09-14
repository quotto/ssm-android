# Androidクライアント

Kotlin、Jetpack Compose、Material 3、Navigation Compose、ViewModel、RoomおよびPreferences DataStoreを使う単一Activity構成です。API 31〜36を対象とし、登録データ・設定・取得済みプリセットは端末内に保存します。

## 検証

```sh
./gradlew clean testDebugUnitTest lintDebug assembleDebug
./gradlew connectedDebugAndroidTest # 接続端末または起動済みエミュレータが必要
scripts/test_github_documentation.sh # CI/CD運用文書とDependabot設定
```

ステージング環境のFirebase/API設定は、端末試験環境へ別途配置し、バージョン管理対象外とします。Android Auto Backupおよび端末間転送はManifestとデータ抽出ルールで無効化しています。

## main本番品質ゲート

mainへのpushでは、保護されたproduction環境のAPIベースURLとFirebase Android設定を事前検証したうえで、Gradle Managed DevicesのPixel 2（API 31、API 36）をソフトウェア描画で起動し、productionDebugの単体・静的検証およびUIテストを実行します。UIテストは常時非ブロッキングで、失敗時も警告と診断artifactを14日間保存します。unit/lint、環境検証、署名済みAAB生成の必須ゲートが成功すれば、productionReleaseのAABとコミット・ビルド番号・SHA-256を含むメタデータを14日間保存します。

Firebase Test Lab（FTL）は通常の代替実行環境ではありません。GMDがホストの容量・エミュレータ起動・対象システムイメージの問題で実行不能な場合、またはクラウド実機での再現確認が必要な場合に限り、同一のproductionビルドを用いた診断補完として実施します。E2E失敗は非ブロッキングですが、FTLが成功してもGMDの失敗を成功へ読み替えず、原因切り分けの補助情報として扱います。

## Google Play内部テストへの手動配布

配布workflowは`workflow_dispatch`からmain上でだけ実行します。実行時に`quality_gate_run_id`と`expected_version_code`を明示指定し、指定runをGitHub APIから取得します。main上の成功済みpushまたはworkflow_dispatch、run_attempt=1であることを確認し、runの状態・コミット・artifact名・有効期限・メタデータ・SHA-256・AAB形式を検証します。同じ品質ゲートrun、コミット、versionCodeの成功済み配布run、versionCode不一致は安全のため拒否します。検証済みAABだけを`internal` trackへ`completed` statusで配布します。配布成功後は品質ゲートrun ID、配布元コミットSHA、versionCodeを含む非機密の実績artifactを90日間保存し、これらの一致を次回実行前に検出します。

入力するrun IDは品質ゲートrunのURL `https://github.com/<owner>/<repo>/actions/runs/<ID>` の末尾の値です。たとえばrun number #23の品質ゲートでは、成果物のversionCode 23になるため、`expected_version_code`には23を入力します。

配布にはproduction環境のPlay専用サービスアカウントsecret（`PLAY_SERVICE_ACCOUNT_JSON`）が必要です。サービスアカウントはPlay Consoleの内部テスト配布に必要な最小権限だけを付与し、workflow以外へ保存・出力しません。Google Play Console側のアプリ登録、内部テストtrackおよびサービスアカウント権限の設定が完了していることが実行前提です。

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
