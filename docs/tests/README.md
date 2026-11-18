# UIテスト仕様の記入規則

画面・UIテストの一覧は[テスト仕様書](e2e-specification.yaml)で管理する。対象は`app/src/androidTest/kotlin/com/simplesubscriptionmanager/`直下のテストで、`data/`・`network/`・`service/`の統合テストは含まない。

- 新しい対象テストを追加するときは、仕様書のルート配列に未使用の5桁`id`、日本語の`case`、実際に遷移する順の画面IDを記した`displayFlows`を追加し、対応する`@Test`の直前に同じIDを`// テスト仕様ID: 00138`のように記載する。画面IDは[画面定義書](../page-specification.md)を参照し、画面遷移がないテストは`displayFlows: []`とする。
- 既存テストの操作・期待結果・画面遷移を変えたときは、対応する`case`・`displayFlows`も同じ変更で更新する。テストを削除するときは対応する仕様も削除し、他のIDは振り直さない。
- 索引のみのケースには`given`と`steps`を記載する。`given`はテスト開始時の前提、`steps`内の`when`は操作、`then`はその直後に確認する結果である。複数の操作と確認を順に詳述するケースは、索引のIDを維持したまま`docs/tests/scenarios/<id>.yaml`へ詳細を記載し、索引には`scenarioFile: scenarios/<id>.yaml`を記載する。`scenarioFile`のパスは`docs/tests/`からの相対パスである。各ケースは索引内の`given`・`steps`か`scenarioFile`のどちらか一方を必ず持つ。詳細ファイルでは`steps`を実際の操作順に並べ、観測できる結果を具体的に記載する。ケースを変更・削除するときは、索引・該当する詳細ファイル・対応する`@Test`を同じ変更で整合させる。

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
