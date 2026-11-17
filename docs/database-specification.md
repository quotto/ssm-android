# データベース仕様書

## 1. 保存方針

対象要件はAR-DATA-001〜008、AR-CAT-001〜006、AR-SET-001〜004、AR-SYNC-001〜009、AR-NFR-001〜005およびAR-NFR-009である。

共有メタデータとsnapshot適用の処理方式は[処理方式設計書](./process-specification.md#77-永続化設計)を参照する。本アプリは公開前のため、本書は移行手順ではなく初期リリース時の完成スキーマを定義する。

アプリ固有の永続データは端末内部ストレージに保存する。Roomが管理するSQLiteデータベースとPreferences DataStoreを使用し、共有ストレージ、外部ファイルおよびアプリ独自のログファイルは使用しない。共有状態ではサブスクリプションとカテゴリだけをクラウドと同期し、設定とプリセットは端末内部だけに保存する。Android Auto Backupおよび端末間転送を無効化する。

Firebase Authenticationの匿名認証状態・トークンはFirebase SDKの管理領域にだけ保持し、アプリのSQLiteデータベースおよびDataStoreに保存しない。アプリ独自のトークン保存またはアプリ独自のログ保存は行わない。サブスクリプションデータはユーザーが明示的に有効化した共有専用APIにだけ送信し、設定値とプリセット配信経路には送信しない。

Crashlyticsの未送信障害レポートはSDK管理領域に保持され得るが、RoomとDataStoreには保存しない。サブスクリプションデータ、カテゴリ名、金額、換算レート、認証情報、招待token、共有API本文を診断情報へ含めない。詳細は[処理方式設計書](./process-specification.md)の6.1節を参照する。

## 2. 永続化構成

| 保存先 | 論理名 | 内容 | 更新単位 |
| --- | --- | --- | --- |
| Room SQLite | `subscription_manager.db` | サブスクリプションデータ、カテゴリマスター、取得済みプリセット、保存済みプリセット版 | トランザクション |
| Preferences DataStore | `app_preferences` | 換算レート、最終バージョン確認日 | キー単位の原子的更新 |

すべての金額はSQLiteのINTEGER（Kotlin `Long`）で保存する。浮動小数点型は使用しない。金額列の単位は通貨により異なり、JPYは円、USDはセントとする。日付・時刻はUTC Unixミリ秒、日付判定用の日付文字列は端末現地時刻のISO 8601形式（`yyyy-MM-dd`）を使用する。

## 3. Room SQLiteスキーマ

### 3.1 subscriptions

ユーザーが登録したサブスクリプションデータを保持する。プリセット更新では変更・削除しない。

| 列名 | 型 | NULL | 制約 | 説明 |
| --- | --- | --- | --- | --- |
| `id` | TEXT | 不可 | PK | UUID文字列。アプリ内で生成する。 |
| `service_name` | TEXT | 不可 | 1〜100文字、先頭空白・制御文字なし | 末尾空白を削除済みのサービス名。 |
| `billing_cycle` | TEXT | 不可 | `MONTHLY` / `ANNUAL` | 入力費用の支払周期。 |
| `amount` | INTEGER | 不可 | JPY: 0〜100,000,000（円）、USD: 0〜100,000,000（セント） | 支払周期に対応する費用。無料の場合は0。 |
| `currency` | TEXT | 不可 | `JPY` / `USD` | 費用の通貨。 |
| `category_id` | TEXT | 可 | FK → `categories.id`、ON DELETE SET NULL | 未入力はNULL（カテゴリなし）。プリセットのカテゴリと独立して扱う。 |
| `status` | TEXT | 不可 | `ACTIVE` / `INACTIVE` | 利用状況。 |
| `created_at` | INTEGER | 不可 | UTC Unixミリ秒 | 新規登録日時。 |
| `updated_at` | INTEGER | 不可 | UTC Unixミリ秒 | 最終更新日時。 |
| `server_revision` | INTEGER | 可 | 1〜9,007,199,254,740,991 | LOCAL_ONLYではNULL。共有snapshot保存時はServerのitem revision。 |

インデックスは `status`、`service_name`、`category_id` に作成する。一覧取得時はcategoriesをLEFT JOINし、名称・カラー変更をサブスクリプションデータの再書込みなしで反映する。

### 3.2 categories

| 列名 | 型 | NULL | 制約 | 説明 |
| --- | --- | --- | --- | --- |
| `id` | TEXT | 不可 | PK | UUID文字列。アプリ内で生成する。 |
| `name` | TEXT | 不可 | UNIQUE、1〜100文字、制御文字なし | 既存の名前検証後の値。完全一致で重複を禁止する。 |
| `color` | TEXT | 不可 | 固定パレットの`#RRGGBB` | 大文字で保存する。カラー重複は許容する。 |
| `server_revision` | INTEGER | 可 | 1〜9,007,199,254,740,991 | LOCAL_ONLYではNULL。共有snapshot保存時はServerのitem revision。 |
| `created_at` | INTEGER | 可 | UTC Unixミリ秒 | LOCAL_ONLYではNULL可。共有snapshot保存時はServer値。 |
| `updated_at` | INTEGER | 可 | UTC Unixミリ秒 | LOCAL_ONLYではNULL可。共有snapshot保存時はServer値。 |

新規DB作成時と共有失効後の端末初期化時に、要件AR-DATA-007の16カテゴリを同一の固定ID、名称、色で投入する。カテゴリマスターはサーバーのプリセットと同期しない。カテゴリの画面上の並びは名前順であり、サーバー側カテゴリの表示順を保存しない。

### 3.3 presets

サーバーから取得したプリセットの現在スナップショットを保持する。サーバーのレスポンス項目をそのまま保存し、サブスクリプションデータの外部キーにはしない。

| 列名 | 型 | NULL | 制約 | 説明 |
| --- | --- | --- | --- | --- |
| `service_id` | TEXT | 不可 | PKの一部、1〜64文字 | APIの`serviceId`。 |
| `plan_id` | TEXT | 不可 | PKの一部、1〜64文字 | APIの`planId`。 |
| `service_name` | TEXT | 不可 | 1〜100文字 | APIの`serviceName`。 |
| `plan_name` | TEXT | 不可 | 0〜100文字 | APIの`planName`。 |
| `category` | TEXT | 不可 | 1〜50文字 | APIの`category`。 |
| `monthly_price` | INTEGER | 可 | JPY: 0〜100,000,000（円）、USD: 0〜100,000,000（セント） | APIの`monthlyPrice`。API上はJPYを円整数、USDをドル単位・小数点以下2桁までの数値で受信し、保存前にUSDをセントへ正規化する。NULLは月額設定なし。 |
| `annual_price` | INTEGER | 可 | JPY: 0〜100,000,000（円）、USD: 0〜100,000,000（セント） | APIの`annualPrice`。API上はJPYを円整数、USDをドル単位・小数点以下2桁までの数値で受信し、保存前にUSDをセントへ正規化する。NULLは年額設定なし。 |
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

### 5.1 サブスクリプションデータ

新規登録時はUUIDと作成・更新日時を設定して `subscriptions` に追加する。未登録カテゴリ名がある場合はカテゴリ作成とsubscription追加を同一トランザクションで行う。変更時は対象IDの入力可能項目と `updated_at` だけを更新する。カテゴリ削除は外部キーのON DELETE SET NULLによりサブスクリプションデータを「カテゴリなし」とし、サブスクリプションデータ自体を保持する。

保存前に、必須性、列挙値、文字数、先頭空白、制御文字、末尾空白の削除および通貨別の金額範囲を検証する。不正な入力はDBへ書き込まない。JPYは0〜100,000,000円、USDは0〜100,000,000セントであり、入力されたUSD小数は保存前にセントへ正規化する。

### 5.2 プリセット同期

1. プロセス内の共有Mutexで同期の重複を抑止する。`last_preset_version_check_local_date` が当日と同じ場合だけ確認を省略する。日付の先行保存は行わない。
2. バージョンAPI失敗時は、`presets`、`preset_sync_state`、最終確認日を変更しない。
3. 取得版が端末版以下なら更新不要の確認成功とする。新しい場合または保存済み版がない場合はマスターAPIを要求する。
4. マスターAPIの本体版がバージョンAPIの確認版以上であり、各プリセットが妥当であることを検証する。古い本体版は保存しない。
5. Roomトランザクションで`presets`と`preset_sync_state`を洗い替え保存する。保存完了を更新成功とする。
6. 更新成功または更新不要の確認成功時点の端末現地日付をDataStoreへ保存する。ネットワーク、認証、JSON検証、プリセットDB書込みが失敗した場合、旧プリセット・版・確認日を保持する。
7. RoomとDataStoreは別トランザクションである。確認日保存だけの失敗時は、Roomの保存結果を巻き戻さず、旧確認日を維持し、次回起動で再確認する。ユーザー通知はせずデバッグログのみ記録する。

対応要件: AR-SYNC-002、005、006、010、011。配信前のため旧確認日の移行は行わない。

API要求はHTTPSのGETだけを用い、`Authorization: Bearer <Firebase ID token>` と必要時の `Accept: application/json` だけを送る。サブスクリプションデータ、設定値、検索条件および端末識別情報をリクエスト本文・クエリ・独自ヘッダーへ含めない。

## 6. 整合性・保護仕様

| 対象 | 仕様 |
| --- | --- |
| サブスクリプションデータとプリセット | 独立して保持する。プリセットの洗い替え、通信失敗およびプリセット削除ではサブスクリプションデータを変更しない。 |
| 通信失敗 | 保存済みプリセットがあれば検索・選択に継続利用する。 |
| 設定変更 | 換算レート更新後、サブスクリプションデータの費用を書き換えず、一覧・集計時に新レートを適用する。 |
| バックアップ・移行 | Android Auto Backupと端末間転送の対象からアプリデータを除外する。アプリ独自のエクスポート・インポートは提供しない。USD最小単位仕様へのDBマイグレーションは提供せず、変更前のDB、共有データおよびプリセット値との金額互換性は対象外とする。 |
| ログ | アプリ独自の永続ログ、サブスクリプションデータ、換算レート、Firebase IDトークンおよびAPIエラー本文を保存・出力しない。 |

## 7. 共有機能のRoomスキーマ

共有用テーブルは初期リリースのDB作成時から含める。表が存在しない状態からのmigration処理は設けない。

### 7.1 sharing_state

共有状態を表す単一行テーブルとする。行がない場合は`LOCAL_ONLY`である。

| 列 | 型・制約 | 説明 |
| --- | --- | --- |
| `state_id` | INTEGER PK、常に1 | 単一行キー |
| `workspace_id` | TEXT NOT NULL、UUID | 現在または回復対象workspace |
| `self_membership_id` | TEXT NOT NULL、UUID | 最後にServerで確認した要求者自身のmembership ID。`sharing_members`の正確に1件と一致する |
| `role` | TEXT NOT NULL、`OWNER` / `MEMBER` | 最後にServerで確認したrole |
| `workspace_revision` | INTEGER NOT NULL、1以上 | 最後に完全保存したrevision |
| `lifecycle_state` | TEXT NOT NULL | `SHARED_OWNER`、`SHARED_MEMBER`、`REVOCATION_PENDING` |
| `last_sync_succeeded_at` | INTEGER NULL | 端末時刻のepoch millis。鮮度表示専用 |

要求者membership ID、role、lifecycle stateはUIの本人表示と権限表示に使用できるが、Server認可の根拠にはしない。

### 7.2 sharing_operation

再送とプロセス再生成後の回復に必要な操作を1件だけ保持する。新しい破壊的操作は既存行の完了後だけ開始する。

| 列 | 型・制約 | 説明 |
| --- | --- | --- |
| `operation_id` | INTEGER PK、常に1 | 単一行キー |
| `operation_type` | TEXT NOT NULL | `START_UPLOAD`、`JOIN`、共有CRUD、`LEAVE`、`CLOUD_DELETE` |
| `create_mutation_id` | TEXT NULL、小文字UUID | 最初のworkspace作成要求の再送用 |
| `workspace_id` | TEXT NULL、UUID | Server発行後または削除対象 |
| `upload_id` | TEXT NULL、UUID | START_UPLOADだけで使用 |
| `expires_at` | INTEGER NULL、Unix epoch milliseconds | upload期限。Serverの作成成功応答後に保存 |
| `checksum` | TEXT NULL | canonical upload checksum |
| `category_chunk_count` | INTEGER NULL、0以上 | 計画chunk数 |
| `subscription_chunk_count` | INTEGER NULL、0以上 | 計画chunk数 |
| `activate_mutation_id` | TEXT NULL、小文字UUID | activate再送用 |
| `expected_workspace_revision` | INTEGER NULL、1以上 | cloud delete再送用 |
| `delete_mutation_id` | TEXT NULL、小文字UUID | cloud delete再送用 |
| `target_item_id` | TEXT NULL、UUID | 通常CRUDの対象ID |
| `item_mutation_id` | TEXT NULL、小文字UUID | 通常CRUD・leaveの再送用 |
| `expected_item_revision` | INTEGER NULL、1以上 | update/delete再送用 |
| `request_body` | TEXT NULL、妥当なJSON | 検証済みmutation本文。ログ出力禁止 |
| `created_at` | INTEGER NOT NULL | 端末epoch millis |

招待tokenとFirebase UIDは保存しない。通常CRUDの検証済みrequest bodyは同じmutation IDで厳密に再送する間だけ保存し、成功・明示失敗・ユーザーによる中止後に削除する。永続ログ、例外、診断出力には含めない。JOINはmembership照会が必要であることだけを保持し、再起動後にtokenなしでacceptを再送しない。

### 7.3 sharing_members

最後に完全保存したsnapshotのメンバーを保持する。

| 列 | 型・制約 | 説明 |
| --- | --- | --- |
| `membership_id` | TEXT PK、UUID | メンバー管理APIの対象ID |
| `role` | TEXT NOT NULL、`OWNER` / `MEMBER` | Server snapshotのrole |
| `label` | TEXT NULL | OWNERはNULL、MEMBERは1〜30文字 |

snapshot適用時に`sharing_state`と同じトランザクションで全置換し、オフライン時の参加人数・ラベル・管理対象を復元する。失効初期化とcloud delete完了時に削除する。

### 7.4 sharing_upload_categories

共有開始時点のカテゴリを固定し、再起動後も同じchecksumとchunk内容を再現する。

| 列 | 型・制約 | 説明 |
| --- | --- | --- |
| `id` | TEXT PK、小文字UUID | `CategoryInput.id`。ID昇順でchunkを構成する。 |
| `name` | TEXT NOT NULL、1〜100文字 | `CategoryInput.name`。開始時点の値。 |
| `color` | TEXT NOT NULL、固定パレットの`#RRGGBB` | `CategoryInput.color`。 |
| `server_revision` | INTEGER NULL | ローカル複製元の値。初回upload本文とchecksumには含めない。 |
| `created_at` | INTEGER NULL | ローカル複製元の値。初回upload本文とchecksumには含めない。 |
| `updated_at` | INTEGER NULL | ローカル複製元の値。初回upload本文とchecksumには含めない。 |

主キーは`id`とする。共有開始完了、明示失敗、取消または期限切れ確定時に、`sharing_operation`および他のupload表と同じトランザクションで全行削除する。

### 7.5 sharing_upload_subscriptions

共有開始時点のサブスクリプションを固定し、再起動後も同じchecksumとchunk内容を再現する。

| 列 | 型・制約 | 説明 |
| --- | --- | --- |
| `id` | TEXT PK、小文字UUID | `SubscriptionInput.id`。ID昇順でchunkを構成する。 |
| `service_name` | TEXT NOT NULL、1〜100文字 | `SubscriptionInput.serviceName`。 |
| `billing_cycle` | TEXT NOT NULL、`MONTHLY` / `ANNUAL` | `SubscriptionInput.billingCycle`。 |
| `amount` | INTEGER NOT NULL、JPY: 0〜100,000,000（円）、USD: 0〜100,000,000（セント） | `SubscriptionInput.amount`。JSON上も通貨最小単位の整数で送信する。 |
| `currency` | TEXT NOT NULL、`JPY` / `USD` | `SubscriptionInput.currency`。 |
| `category_id` | TEXT NULL、小文字UUID | `SubscriptionInput.categoryId`。NULLはカテゴリなし。固定カテゴリ表のIDだけを参照できる。 |
| `status` | TEXT NOT NULL、`ACTIVE` / `INACTIVE` | `SubscriptionInput.status`。 |
| `created_at` | INTEGER NOT NULL | ローカル複製元の値。初回upload本文とchecksumには含めない。 |
| `updated_at` | INTEGER NOT NULL | ローカル複製元の値。初回upload本文とchecksumには含めない。 |
| `server_revision` | INTEGER NULL | ローカル複製元の値。初回upload本文とchecksumには含めない。 |

主キーは`id`とし、`category_id`に検索用インデックスを作成する。upload表は不変スナップショットのため、作成後に行単位で更新しない。

### 7.6 sharing_upload_chunks

固定スナップショットの送信単位と冪等再送状態を保持する。

| 列 | 型・制約 | 説明 |
| --- | --- | --- |
| `kind` | TEXT NOT NULL、`CATEGORY` / `SUBSCRIPTION` | chunkの対象種別。 |
| `chunk_index` | INTEGER NOT NULL、0以上 | 種別内の0始まり連番。 |
| `mutation_id` | TEXT NOT NULL、小文字UUID | 同じchunkの初回送信と再送で固定する。 |
| `state` | TEXT NOT NULL、`PENDING` / `SENDING` / `ACCEPTED` | 送信状態。応答不明の`SENDING`は同じmutation IDで再送する。 |

主キーは`(kind, chunk_index)`とする。chunk境界はID昇順の固定スナップショットから100件単位で決定し、再開時に変更しない。

### 7.7 原子的処理

- snapshot適用: DTO全件検証後、subscriptions、categories、sharing_state、sharing_membersの置換を1トランザクションで行い、完了したsharing_operationとupload表を削除する。失敗時は旧完全版とoperationを維持する。
- 共有開始: 既存データからupload固定スナップショット、chunk計画、sharing operationを1トランザクションで作成する。
- 失効初期化: subscriptions、categories、sharing_state、sharing_operation、upload表を削除し、AR-DATA-007の初期カテゴリ16件を同じトランザクションで再投入する。presets、preset_sync_state、Preferences DataStoreは変更しない。
- OWNER cloud delete成功・回復: subscriptionsとcategoriesを維持して`server_revision`だけNULLに戻し、共有関連表を削除する。

### 7.8 Preferences DataStore追加キー

| キー | 型 | 初期値 | 説明 |
| --- | --- | --- | --- |
| `sharing_consent_version` | String | 未設定 | 初期版は`sharing-consent-v1` |
| `sharing_consent_at_epoch_millis` | Long | 未設定 | 同意時の端末時刻 |
