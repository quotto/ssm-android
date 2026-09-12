# データベース仕様書

## 1. 保存方針

対象要件はAR-DATA-001〜008、AR-CAT-001〜006、AR-SET-001〜004、AR-SYNC-001〜009、AR-NFR-001〜005およびAR-NFR-009である。

リリース前の新規インストールだけを対象とし、旧スキーマからのMigrationおよび既存DB破棄処理は定義しない。

アプリ固有の永続データは端末内部ストレージだけに保存する。Roomが管理するSQLiteデータベースとPreferences DataStoreを使用し、共有ストレージ、外部ファイル、クラウド同期およびアプリ独自のログファイルは使用しない。Android Auto Backupおよび端末間転送を無効化する。

Firebase Authenticationの匿名認証状態・トークンはFirebase SDKの管理領域にだけ保持し、アプリのSQLiteデータベースおよびDataStoreに保存しない。アプリ独自のトークン保存、登録データ・設定値の送信、またはアプリ独自のログ保存は行わない。

## 2. 永続化構成

| 保存先 | 論理名 | 内容 | 更新単位 |
| --- | --- | --- | --- |
| Room SQLite | `subscription_manager.db` | 登録データ、カテゴリマスター、取得済みプリセット、保存済みプリセット版 | トランザクション |
| Preferences DataStore | `app_preferences` | 換算レート、最終バージョン確認日 | キー単位の原子的更新 |

すべての金額はSQLiteのINTEGER（Kotlin `Long`）で保存する。浮動小数点型は使用しない。日付・時刻はUTC Unixミリ秒、日付判定用の日付文字列は端末現地時刻のISO 8601形式（`yyyy-MM-dd`）を使用する。

## 3. Room SQLiteスキーマ

### 3.1 subscriptions

ユーザーが登録したサブスクリプションを保持する。プリセット更新では変更・削除しない。

| 列名 | 型 | NULL | 制約 | 説明 |
| --- | --- | --- | --- | --- |
| `id` | TEXT | 不可 | PK | UUID文字列。アプリ内で生成する。 |
| `service_name` | TEXT | 不可 | 1〜100文字、制御文字なし | 末尾空白を削除済みのサービス名。 |
| `billing_cycle` | TEXT | 不可 | `MONTHLY` / `ANNUAL` | 入力費用の支払周期。 |
| `amount` | INTEGER | 不可 | 0以上100,000,000以下 | 支払周期に対応する費用。無料の場合は0。 |
| `currency` | TEXT | 不可 | `JPY` / `USD` | 費用の通貨。 |
| `category_id` | TEXT | 可 | FK → `categories.id`、ON DELETE SET NULL | 未入力はNULL（カテゴリなし）。プリセットのカテゴリと独立して扱う。 |
| `status` | TEXT | 不可 | `ACTIVE` / `INACTIVE` | 利用状況。 |
| `created_at` | INTEGER | 不可 | UTC Unixミリ秒 | 新規登録日時。 |
| `updated_at` | INTEGER | 不可 | UTC Unixミリ秒 | 最終更新日時。 |

インデックスは `status`、`service_name`、`category_id` に作成する。一覧取得時はcategoriesをLEFT JOINし、名称・カラー変更を登録データの再書込みなしで反映する。

### 3.2 categories

| 列名 | 型 | NULL | 制約 | 説明 |
| --- | --- | --- | --- | --- |
| `id` | TEXT | 不可 | PK | UUID文字列。アプリ内で生成する。 |
| `name` | TEXT | 不可 | UNIQUE、1〜100文字、制御文字なし | 既存の名前検証後の値。完全一致で重複を禁止する。 |
| `color` | TEXT | 不可 | 固定パレットの`#RRGGBB` | 大文字で保存する。カラー重複は許容する。 |

新規DB作成時に「動画配信 / #EF5350」と「AIアシスタント / #9CCC65」を一度だけ投入する。

### 3.3 presets

サーバーから取得したプリセットの現在スナップショットを保持する。サーバーのレスポンス項目をそのまま保存し、登録データの外部キーにはしない。

| 列名 | 型 | NULL | 制約 | 説明 |
| --- | --- | --- | --- | --- |
| `service_id` | TEXT | 不可 | PKの一部、1〜64文字 | APIの`serviceId`。 |
| `plan_id` | TEXT | 不可 | PKの一部、1〜64文字 | APIの`planId`。 |
| `service_name` | TEXT | 不可 | 1〜100文字 | APIの`serviceName`。 |
| `plan_name` | TEXT | 不可 | 0〜100文字 | APIの`planName`。 |
| `category` | TEXT | 不可 | 1〜50文字 | APIの`category`。 |
| `monthly_price` | INTEGER | 可 | 0以上 | APIの`monthlyPrice`。NULLは月額設定なし。 |
| `annual_price` | INTEGER | 可 | 0以上 | APIの`annualPrice`。NULLは年額設定なし。 |
| `currency` | TEXT | 不可 | `JPY` / `USD` | APIの`currency`。 |

主キーは `(service_id, plan_id)` とする。検索用に `service_name`、`plan_name`、`category` のインデックスを作成する。APIレスポンス検証時に、月額・年額の少なくとも一方がNULL以外であることを確認する。

### 3.4 preset_sync_state

保存済みプリセットのスナップショット版を保持する単一行の表である。

| 列名 | 型 | NULL | 制約 | 説明 |
| --- | --- | --- | --- | --- |
| `state_id` | INTEGER | 不可 | PK、常に`1` | 単一行を表す固定値。 |
| `preset_version` | INTEGER | 不可 | 0以上の整数 | 現在の`presets`に対応するマスターAPIの`version`。 |

プリセット未取得時は行を持たない。`presets`の洗い替えでは、既存行を削除して新しい版の行を追加するまでを同一Roomトランザクションで実行する。

## 4. Preferences DataStoreレイアウト

| キー | 型 | 初期値 | 説明 |
| --- | --- | --- | --- |
| `exchange_rate_jpy_per_usd` | Long | `160` | 1 USDを何JPYとして扱うか。`Long`の範囲内の1以上の整数。追加の業務上限は設けない。 |
| `last_preset_version_check_local_date` | String | 未設定 | プリセット更新または更新不要の確認に成功した時点の端末現地日付。`yyyy-MM-dd`。 |

プリセット版はDataStoreには保存しない。`presets`と`preset_sync_state`を同一Roomトランザクションで更新するため、永続化途中の不整合を生じさせない。

## 5. 保存・更新処理

### 5.1 登録データ

新規登録時はUUIDと作成・更新日時を設定して `subscriptions` に追加する。未登録カテゴリ名がある場合はカテゴリ作成とsubscription追加を同一トランザクションで行う。変更時は対象IDの入力可能項目と `updated_at` だけを更新する。カテゴリ削除は外部キーのON DELETE SET NULLにより登録データを「カテゴリなし」とし、登録データ自体を保持する。

保存前に、必須性、列挙値、文字数、制御文字、末尾空白の削除および金額の0以上100,000,000以下の整数を検証する。不正な入力はDBへ書き込まない。

### 5.2 プリセット同期

1. プロセス内の共有Mutexで同期の重複を抑止する。`last_preset_version_check_local_date` が当日と同じ場合だけ確認を省略する。日付の先行保存は行わない。
2. バージョンAPI失敗時は、`presets`、`preset_sync_state`、最終確認日を変更しない。
3. 取得版が端末版以下なら更新不要の確認成功とする。新しい場合または保存済み版がない場合はマスターAPIを要求する。
4. マスターAPIの本体版がバージョンAPIの確認版以上であり、各プリセットが妥当であることを検証する。古い本体版は保存しない。
5. Roomトランザクションで`presets`と`preset_sync_state`を洗い替え保存する。保存完了を更新成功とする。
6. 更新成功または更新不要の確認成功時点の端末現地日付をDataStoreへ保存する。ネットワーク、認証、JSON検証、プリセットDB書込みが失敗した場合、旧プリセット・版・確認日を保持する。
7. RoomとDataStoreは別トランザクションである。確認日保存だけの失敗時は、Roomの保存結果を巻き戻さず、旧確認日を維持し、次回起動で再確認する。ユーザー通知はせずデバッグログのみ記録する。

対応要件: AR-SYNC-002、005、006、010、011。配信前のため旧確認日の移行は行わない。

API要求はHTTPSのGETだけを用い、`Authorization: Bearer <Firebase ID token>` と必要時の `Accept: application/json` だけを送る。登録データ、設定値、検索条件および端末識別情報をリクエスト本文・クエリ・独自ヘッダーへ含めない。

## 6. 整合性・保護仕様

| 対象 | 仕様 |
| --- | --- |
| 登録データとプリセット | 独立して保持する。プリセットの洗い替え、通信失敗およびプリセット削除では登録データを変更しない。 |
| 通信失敗 | 保存済みプリセットがあれば検索・選択に継続利用する。 |
| 設定変更 | 換算レート更新後、登録データの費用を書き換えず、一覧・集計時に新レートを適用する。 |
| バックアップ・移行 | Android Auto Backupと端末間転送の対象からアプリデータを除外する。アプリ独自のエクスポート・インポートは提供しない。 |
| ログ | アプリ独自の永続ログ、登録内容、換算レート、Firebase IDトークンおよびAPIエラー本文を保存・出力しない。 |
