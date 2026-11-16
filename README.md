# Androidクライアント

Kotlin、Jetpack Compose、Material 3、Navigation Compose、ViewModel、RoomおよびPreferences DataStoreを使う単一Activity構成です。API 31〜36を対象とし、サブスクリプションデータ・設定・取得済みプリセットは端末内に保存します。

## 検証

```sh
./gradlew clean testDebugUnitTest lintDebug assembleDebug
./gradlew connectedDebugAndroidTest # 接続端末または起動済みエミュレータが必要
scripts/test_github_documentation.sh # CI/CD運用文書とDependabot設定
```

画面・UIテストの一覧は[テスト仕様書](docs/tests/e2e-specification.yaml)で管理します。対象は`app/src/androidTest/kotlin/com/simplesubscriptionmanager/`直下のテストで、`data/`・`network/`・`sync/`の統合テストは含みません。

- 新しい対象テストを追加するときは、仕様書のルート配列に未使用の5桁`id`、日本語の`case`、実際に遷移する順の画面IDを記した`displayFlows`を追加し、対応する`@Test`の直前に同じIDを`// テスト仕様ID: 00138`のように記載します。画面IDは[画面定義書](docs/page-specification.md)を参照し、画面遷移がないテストは`displayFlows: []`とします。
- 既存テストの操作・期待結果・画面遷移を変えたときは、対応する`case`・`displayFlows`も同じ変更で更新します。テストを削除するときは対応する仕様も削除し、他のIDは振り直しません。
- 索引のみのケースには`given`と`steps`を記載します。`given`はテスト開始時の前提、`steps`内の`when`は操作、`then`はその直後に確認する結果です。複数の操作と確認を順に詳述するケースは、索引のIDを維持したまま`docs/tests/scenarios/<id>.yaml`へ詳細を記載し、索引には`scenarioFile: scenarios/<id>.yaml`を記載します。`scenarioFile`のパスは`docs/tests/`からの相対パスです。各ケースは索引内の`given`・`steps`か`scenarioFile`のどちらか一方を必ず持ちます。詳細ファイルでは`steps`を実際の操作順に並べ、観測できる結果を具体的に記載します。ケースを変更・削除するときは、索引・該当する詳細ファイル・対応する`@Test`を同じ変更で整合させます。

索引の記入例（`docs/tests/e2e-specification.yaml`）:

```yaml
- id: "00024"
  case: "カテゴリ候補の読込エラー時、登録画面にエラーと「再試行」が表示される"
  given: ["登録画面のカテゴリ候補の読込が失敗する"]
  steps:
    - when: "登録画面を表示する"
      then: ["カテゴリ読込エラーと「再試行」が表示される"]
  displayFlows: [SCR-02]
- id: "00005"
  case: "登録、検索、削除、集計の確認、換算レート設定を一連の操作で行える"
  scenarioFile: scenarios/00005.yaml
  displayFlows: [SCR-01, SCR-02, SCR-01, SCR-04, SCR-01]
```

詳細ファイルの記入例（`docs/tests/scenarios/00005.yaml`から抜粋）:

```yaml
given:
  - "サブスクリプションデータはなく、換算レートは1米ドル160円である"
steps:
  - when: "一覧からサービス名「E2Eサービス」・月額120円のサブスクリプションデータを作成して保存する"
    then:
      - "一覧に「E2Eサービス」と「120円/月」が表示される"
  - when: "一覧の検索欄へ「E2E」を入力する"
    then:
      - "検索結果に「E2Eサービス」が表示される"
```

ステージング環境のFirebase/API設定は、端末試験環境へ別途配置し、バージョン管理対象外とします。Android Auto Backupおよび端末間転送はManifestとデータ抽出ルールで無効化しています。

## main本番品質ゲート

mainへのpushでは、次の検証と成果物の作成を行います。

- production環境のAPIベースURLとFirebase Android設定を使い、productionDebugの単体テストと静的検証を実行します。
- staging環境のAPIとFirebase設定を使い、API 31のPixel 6 ProとAPI 36のPixel 9aで同じstagingDebug端末テストを実行します。共有開始・クラウド削除とプリセットからの登録は、ステージングAPIへ接続して確認します。
- UIテストは非ブロッキングです。失敗時は警告を出し、診断artifactを14日間保存します。
- 単体テスト・lint・環境検証・署名済みAAB生成が成功すると、productionReleaseのAABとコミット・ビルド番号・SHA-256を含むメタデータを14日間保存します。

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
