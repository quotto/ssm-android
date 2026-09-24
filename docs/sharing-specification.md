# 共有機能設計書

## 1. 目的と参照範囲

本書は登録サブスクリプション共有機能のAndroid設計を定義する。要件は`requirements.md`の`SHR-*`を正とし、Server契約はServer Worktreeの`docs/openapi.yaml`を正とする。既存資料と矛盾する場合は、本書の共有状態に関する記述を優先する。

関連Issueは#80と#81である。共有対象はサブスクリプションとカテゴリだけであり、換算レート、プリセット、プリセット同期状態、その他の端末設定は共有しない。

## 2. 設計原則

- ローカル専用状態ではRoomを正本とし、共有APIへ登録データを送信しない。
- 共有状態ではクラウドを正本、Roomを最後に完全保存できたスナップショットのキャッシュとする。
- 共有中の変更はServer成功前にRoomへ確定しない。オフラインでは閲覧だけを許可する。
- 完全スナップショットは検証後、サブスクリプション、カテゴリ、共有メタデータを1つのRoomトランザクションで反映する。
- 一時的な認証、通信、Server、保存の失敗では最後の完全なRoomデータを削除しない。
- 共有失効またはワークスペース削除をServerから明示的に確認した場合だけ共有対象を初期化する。
- Firebase UID、role、workspace ID、参加者ラベルなどのクライアント値を認可根拠にしない。
- 項目の競合にはServer発行のitem revisionを使い、内容ハッシュを使わない。

対応要件: SHR-SCOPE-001〜003、SHR-SYNC-001〜010、SHR-NFR-001〜013。

## 3. 構成

個人運営で全体像を追いやすくするため、既存構成へ次の最小単位だけを追加する。

| 単位 | 責務 |
| --- | --- |
| `SharingApiClient` | 認証済み共有API、DTO検証、エラー分類、mutation ID付き再送 |
| `SharingRepository` | 共有メタデータとRoomスナップショットの原子的保存・初期化 |
| `SharingCoordinator` | ローカル／共有の切替、同期集約、開始・参加・解除・削除の状態遷移 |
| `SharingViewModel` | 共有タブ、招待結果、メンバー管理、確認画面の表示状態 |
| 既存Repository | ローカル専用CRUDを維持し、共有中はCoordinator経由のCRUDへ委譲 |

`MainViewModel`へ共有ライフサイクル全体を追加しない。共有スナップショット反映後のRoom Flowを既存一覧・サマリー・カテゴリが読むことで、表示経路は共通化する。

## 4. 状態モデル

安定した共有状態は次の4種とする。処理中状態は`sharing_operation`へ永続化し、`sharing_state`を先行変更しない。ViewModelは両者を合成して`STARTING`、`JOINING`、`REFRESHING`、`MUTATING`、`LEAVING`、`DELETING`を表示する。

| 永続状態 | 正本 | 許可される操作 |
| --- | --- | --- |
| `LOCAL_ONLY` | Room | ローカルCRUD、共有開始、招待確認 |
| `SHARED_OWNER` | Cloud | オンライン共有CRUD、招待、メンバー管理、クラウド削除 |
| `SHARED_MEMBER` | Cloud | オンライン共有CRUD、自主解除 |
| `REVOCATION_PENDING` | 直前のRoomキャッシュ | 失効理由の表示と、共有対象初期化の完了待ち |

同時に複数のmutationへ遷移せず、処理中は重複操作を無効化する。LOCAL_ONLYから開始・参加する間は`sharing_state`行を作らず、`sharing_operation`だけを作る。snapshotのRoom適用成功時に`sharing_state`を作成または更新し、同じトランザクションで`sharing_operation`とupload表を削除する。

```mermaid
stateDiagram-v2
    [*] --> LOCAL_ONLY
    LOCAL_ONLY --> STARTING: 共有開始を確定
    STARTING --> LOCAL_ONLY: 失敗・中断
    STARTING --> SHARED_OWNER: activateとRoom保存成功
    LOCAL_ONLY --> JOINING: 招待参加を確定
    JOINING --> LOCAL_ONLY: 失敗・中断
    JOINING --> SHARED_MEMBER: acceptとRoom保存成功
    SHARED_OWNER --> REFRESHING: 起動・復帰・手動・変更後
    SHARED_MEMBER --> REFRESHING: 起動・復帰・手動・変更後
    REFRESHING --> SHARED_OWNER: snapshot保存成功/OWNER
    REFRESHING --> SHARED_MEMBER: snapshot保存成功/MEMBER
    REFRESHING --> REVOCATION_PENDING: SHARING_REVOKED/WORKSPACE_DELETED
    SHARED_MEMBER --> LEAVING: 自主解除を確定
    LEAVING --> SHARED_MEMBER: Server失敗
    LEAVING --> LOCAL_ONLY: Server成功後に初期化
    SHARED_OWNER --> DELETING: cloud deleteを確定
    DELETING --> SHARED_OWNER: refresh/delete失敗
    DELETING --> LOCAL_ONLY: delete成功、最新Roomを維持
    REVOCATION_PENDING --> LOCAL_ONLY: 共有対象初期化完了
```

参加API成功後にRoom保存が失敗した場合は、ローカル既存データを維持したまま`JOINING`を解除しない。保存済みの招待tokenには依存せず、`GET /v1/sharing/workspace`でmembershipを確認してスナップショット適用を再開する。accept送信前から応答受領までの間だけは再送に必要な招待tokenをメモリに保持するが、Room、DataStore、SavedStateHandleへ保存しない。アプリ再起動後はmembership照会で参加確定の有無を回復し、未確定ならユーザーに同じ招待URLを開き直すよう案内する。

共有開始は開始時点のサブスクリプションとカテゴリを同一Roomトランザクションでupload専用表へ複製し、不変のuploadスナップショットとする。`STARTING`中はローカルCRUDを無効化する。回復情報として最初の`POST /workspaces`に使うcreate mutation ID、workspace ID、upload ID、有効期限、checksum、category/subscriptionのchunk数、各chunkの送信済み状態、操作ごとのmutation ID、activate mutation IDをRoomへ永続化する。workspace ID、upload ID、有効期限はServerの作成成功応答を受けて同じ操作行へ原子的に記録し、Server未発行のIDをクライアントで生成しない。最初のPOSTで応答を失った場合も同じcreate mutation ID、件数、checksumで再送する。プロセス再生成後は不変スナップショットから未送信または応答不明のchunkを同じmutation IDで再送し、activate応答喪失時も同じmutation IDを再利用する。既所属応答を受けた場合はworkspace取得によって完了を確認する。upload期限から10分以上経過してServerが`UPLOAD_INCOMPLETE`を返した場合、保存済みworkspace IDでACTIVE snapshotを照会する。完全照合できれば共有状態へ反映し、`NOT_FOUND`ならuploadスナップショットと回復情報だけを破棄する。照会失敗や内容不一致では回復情報を維持する。LOCAL_ONLYの既存データを維持する。

OWNERのcloud delete開始時は`DELETING`、対象workspace ID、expected workspace revision、mutation IDを削除要求前に永続化する。応答喪失後の再送または状態確認で同じworkspaceに対する`WORKSPACE_DELETED`を受けた場合は、削除成功の回復としてサブスクリプションとカテゴリを維持し、server revisionと共有メタデータだけを除去してLOCAL_ONLYへ戻す。通常のOWNER同期中またはMEMBER端末で`WORKSPACE_DELETED`を受けた場合は共有対象を初期化する。

対応要件: SHR-START-005〜007、SHR-JOIN-004〜007、SHR-REFRESH-002〜005、SHR-LEAVE-004〜009、SHR-DELETE-003〜008、SHR-NFR-010〜013。

## 5. 同期方針

- 起動時、5分以上バックグラウンドにいた後の復帰時、手動更新時、共有CRUD成功後に同期を要求する。
- `SharingCoordinator`のMutexで同期を単一実行へ集約する。進行中の要求は同じ結果を待つ。
- 自動同期は直近の成功から30秒以内なら省略する。手動更新は省略しない。
- サブスクリプション一覧とカテゴリ一覧は同じworkspace snapshotを使用する。
- 一覧・カテゴリ画面へ共有状態の常時表示は追加しない。手動更新操作は共有状態のときだけ両画面に表示する。
- ローカル専用・共有の両状態でサブスクリプション1,000件、カテゴリ100件を上限とする。上限到達時は新規追加を無効化して理由を表示し、編集と削除は許可する。削除後に上限未満へ戻れば追加を再有効化する。
- ネットワーク利用可否だけでデータを消さない。オフライン判定は操作抑止の補助であり、最終的な成功・失敗はAPI結果で決める。
- 401はID tokenを1回だけ更新して同じ要求を再送する。再度401なら認証エラーとして保持し、初期化しない。
- 429、503、通信切断、タイムアウトは再試行可能とする。mutationは同じmutation ID・body・expectedRevisionでだけ再送する。
- 通常CRUDも送信前にmutation ID、操作種別、対象ID、検証済みrequest body、expected revisionを`sharing_operation`へ保存する。応答喪失またはプロセス再生成後は同じ内容で再送する。成功応答とRoom反映が完了した後だけ操作行を削除する。

## 6. 競合

更新と削除は編集開始時のitem revisionを`expectedRevision`として送る。409 `ITEM_CONFLICT`ではServerの`currentItem`の有無にかかわらず、入力フォームを保持したまま「このサブスクリプションは更新されています」と警告用アクセントカラーのSnackbarで表示する。`currentItem`が存在する場合は最新版として検証し、ユーザーが確認すると最新版をフォームへ反映して改めて編集できる状態へ戻す。削除済みの場合は一覧へ戻した後に同期する。内部状態の「更新」と「削除」をユーザー向け文言で区別しない。

初期リリースでは差分比較、入力内容のコピー、強制上書きを提供しない。別項目の変更やworkspace revisionの増加だけでは個別更新を拒否しない。

## 7. 画面・ナビゲーション設計

### 7.1 UI参照と方向性

共有中画面と招待発行ダイアログはFigma `SimpleSubscriptionManager`の`share`（node `42:4`）と`invite-dialog`（node `43:4`）を正とする。Androidでは既存のJetpack Compose、Material 3テーマ、Typography、NavigationBarへ置き換え、FigmaのiOS status barと2項目だけのtab barは実装対象にしない。Figmaの情報階層、カード構成、余白、角丸、色、ボタン配置を維持する。

トップレベルNavigationBarは左から「一覧」「サマリー」「カテゴリ」「共有」「設定」とする。一覧・カテゴリには共有状態を常時表示せず、共有状態と管理操作を共有タブへ集約する。

### 7.2 共有タブ

| 状態 | 内容と操作 |
| --- | --- |
| ローカル専用 | 「ほかのユーザーとサブスクリプションとカテゴリを共有できる」旨の短い説明、利用規約リンク、「共有を開始」。長い注意事項は表示しない |
| OWNER | 「共有中」、参加人数、メンバー一覧、「新規招待」、「すべての共有を削除」 |
| MEMBER | 「共有中」、参加人数、OWNERと同じ構成のメンバー一覧、「共有を解除」。編集・削除・招待操作は表示しない |
| オフライン | 保存済み状態を表示し、変更操作を無効化。「オフラインのため共有操作はできません」 |
| 読込失敗 | 保存済み状態を維持し、固定エラーと再試行 |
| 失効 | 共有終了理由を表示し、初期化完了後はローカル専用表示へ戻る |

未共有状態でApp Linkを受け取った場合は、通常の説明より招待プレビューを優先する。参加者ラベル、有効期限、ローカルデータが置換される旨を表示し、「共有に参加」を明示操作とする。

招待確認・参加時の`WORKSPACE_FULL`は満員として表示する。現行APIが期限切れ・使用済み・無効を共通の`INVITATION_UNAVAILABLE`で返す間は、判別不能な理由を推測せず「この招待は利用できません」と表示する。acceptで同エラーを受けた場合は、応答喪失後に招待が消費済みとなった可能性があるためworkspaceを照会し、MEMBER snapshotを取得できれば参加を完了する。`NOT_FOUND`で未所属を確認できた場合だけJOIN回復情報を破棄し、通信失敗時は維持する。理由別表示はServer API契約で識別可能になった後に行う。

App Linksのhostnameは環境別に、Gradle property `stagingSharingLinkBaseUrl` / `productionSharingLinkBaseUrl` または環境変数 `STAGING_SHARING_LINK_BASE_URL` / `PRODUCTION_SHARING_LINK_BASE_URL` でビルド時に注入する。stagingは`https://ssm-stg.wackwack.net`、productionは`https://ssm.wackwack.net`を使用する。HTTPS originのみを受け付け、stagingとproductionのhostnameは分離する。APIとApp Linksは同じ環境別hostnameを使用できる。manifestは各flavorへ注入されたhostnameの`/invite/*`だけを`autoVerify`対象とし、アプリ側はquery・fragment・userinfo・追加path・不正tokenを拒否する。Android API 31以上の`DomainVerificationManager`でhostnameが`DOMAIN_STATE_VERIFIED`、かつリンク処理が許可されている場合だけ招待tokenを受け取る。実際のverified状態と署名fingerprintの一致はServer #64と配布環境で検証する。stagingの`/.well-known/assetlinks.json`は2026-09-24にHTTP 200、`application/json`、package `com.simplesubscriptionmanager.staging`として配信を確認した。[Android公式（2026-09-22確認）](https://developer.android.com/reference/android/content/pm/verify/domain/DomainVerificationUserState)。

### 7.3 共有開始

共有開始確認は、送信対象、全員が編集可能であること、匿名UID喪失時の回復不能、保持・削除、D1バックアップに最大7日残存し得ることをスクロール可能な本文で示す。利用規約とプライバシーポリシーはビルド時注入URLへ遷移する。`sharing-consent-v1`への同意チェック後だけ開始できる。同意日時は端末時刻で保存する。

URLの入力名はGradle property `sharingTermsUrl` / `sharingPrivacyUrl`、環境変数 `SHARING_TERMS_URL` / `SHARING_PRIVACY_URL` とする。開発用ビルドでは外部設定からダミーHTTPS URLを渡す。両URL未設定のビルドは失敗し、本番品質ゲートでは開発用ダミーURLを許可しない。

ローカル検証例: `SHARING_TERMS_URL=https://example.com/ SHARING_PRIVACY_URL=https://example.com/ ./gradlew testDebugUnitTest lintDebug assembleStagingDebug`。公開前に実際のポリシーページURLを設定する。

### 7.4 招待発行結果

共有画面上にFigma `invite-dialog`準拠のモーダルを表示する。ヘッダー、参加者名入力、「招待URLを生成」、区切り線、生成後の「URLをコピー」「QRコードを表示」、有効期限の順とする。URL全文は常時表示しない。ZXing CoreをQR生成だけに使用し、読取機能やカメラ権限を追加しない。QRコードには「24時間・1回限り」と代替説明を付ける。

招待URLは結果画面を閉じるまでメモリにだけ保持し、Room、DataStore、SavedStateHandle、ログへ保存しない。画面を閉じた後は新しい招待を発行する。コピー時はAndroidの機密クリップ指定を付け、「招待リンクをコピーしました」と通知する。自動消去は行わない。

招待作成APIにはmutation IDがないため、自動再送しない。応答喪失時は未取得の招待が24時間残る可能性を説明し、ユーザーの明示操作でだけ再発行する。

### 7.5 メンバー管理・解除・削除

- 全参加者行に表示名、役割ラベル、表示名の先頭1文字を使う円形アイコンを表示する。アイコン色は表示順に固定したパレットから割り当てる。
- OWNERのメンバー行は参加者ラベルの編集と削除を提供する。OWNER自身は表示名編集だけを提供し、削除対象にしない。
- MEMBERにも同じ情報構成のメンバー一覧を表示するが、編集・削除操作は提供しない。
- MEMBERの自主解除は、共有データが端末から削除され初期カテゴリへ戻ることを確認してから実行する。
- クラウドデータ削除は、先に最新スナップショットを保存する。参加者数、全員の権限と招待が失効すること、バックアップ残存可能性を示し、確認欄へ「削除」と完全一致で入力した場合だけ実行する。
- 全共有削除の表示名は「すべての共有を削除」とし、画面上で「クラウドデータ」を使用しない。Figmaの警告用アクセントに合わせ、通常の主要操作と区別できる色、48dp以上の操作領域、TalkBackの状態説明を持つ。

## 8. 永続化設計

公開前の初期スキーマとして共有用テーブルと列を定義する。既存UUIDをServer item IDとして使用する。

| 対象 | 追加情報 |
| --- | --- |
| `subscriptions` | nullable `server_revision`。LOCAL_ONLYではNULL、共有snapshotでは1以上 |
| `categories` | nullable `server_revision`、ServerのcreatedAt/updatedAtが必要ならnullable列 |
| `sharing_state` | 単一行。workspace ID、role、workspace revision、状態、最終同期成功時刻 |
| `sharing_members` | membership ID、role、参加者ラベル。完全snapshotごとに全置換 |
| `sharing_operation` | 共有開始・参加・削除の回復状態。workspace/upload ID、有効期限、checksum、chunk進捗、操作別mutation ID、expected workspace revision。招待tokenは保存しない。通常CRUDの検証済みrequest bodyは、同一mutation IDで厳密に再送する間だけ保持する |

共有同意版と同意日時はPreferences DataStoreへ保存する。換算レートとプリセット関連テーブルはスナップショット適用・解除・失効初期化の対象外とする。

スナップショット適用前に次を全件検証する。不正項目を`mapNotNull`で捨てず、全体を失敗として旧スナップショットを維持する。

- workspace、membership、category、subscriptionのIDがUUIDで、各集合内に重複しない。
- workspace revisionと全item revisionが1〜9,007,199,254,740,991である。
- membersは1〜3件、OWNERが正確に1件で、snapshot roleが`OWNER`または`MEMBER`である。
- カテゴリは100件以下、サブスクリプションは1,000件以下で、名称は1〜100 Unicode code point、制御文字と末尾空白を含まない。Android要件では先頭空白を許容する。
- カテゴリ名は既存検証後の完全一致で重複せず、色は標準12色である。
- subscriptionの列挙値、0〜100,000,000の安全な整数、カテゴリ参照、ID重複を検証する。
- createdAtとupdatedAtが必須のUnix epoch millisecondsで、1〜9,007,199,254,740,991かつcreatedAtがupdatedAtより後でない。

失効初期化はサブスクリプション、カテゴリ、sharing state、pending mutationを同一トランザクションで削除し、初期カテゴリ2件を再投入する。OWNERのcloud delete成功時はサブスクリプションとカテゴリを維持してserver revisionと共有メタデータだけを除去する。

## 9. Server API契約

### 9.1 共通ヘッダーと応答

- 全`/v1/sharing/*`へ`Authorization: Bearer <Firebase ID token>`を付与する。
- JSON mutationは`Content-Type: application/json`を付け、本文を256KiB以下にする。
- 再送安全が必要な操作へ小文字UUIDの`X-Mutation-Id`を付け、同一処理では同じ値を使う。
- 共有済み要求には保存済みworkspace IDを`X-Workspace-Id`へ付ける。この値を認可根拠とみなさない。
- JSON以外のCloudflare/WAFエラーも扱い、本文をログやユーザー表示へ出さない。
- 成功応答も全DTOを検証してから保存する。

### 9.2 API対応表

| 操作 | API | 成功後のAndroid処理 |
| --- | --- | --- |
| 共有開始準備 | `POST /v1/sharing/workspaces` | workspace/upload情報を一時保持 |
| カテゴリupload | `PUT .../categories/{chunkIndex}` | 全chunk成功までLOCAL_ONLY維持 |
| subscription upload | `PUT .../subscriptions/{chunkIndex}` | 全chunk成功までLOCAL_ONLY維持 |
| activate | `POST .../activate` | snapshotを原子的保存後OWNERへ遷移 |
| snapshot | `GET /v1/sharing/workspace` | 完全検証後にRoom置換 |
| 招待preview | `GET /v1/sharing/invitations/{token}` | label、有効期限、参加可否を表示 |
| 招待accept | `POST .../{token}/accept` | snapshot保存後MEMBERへ遷移 |
| CRUD | `/v1/sharing/categories`、`subscriptions` | 応答revisionを反映後に同期要求 |
| member更新・削除 | `/v1/sharing/members/{membershipId}` | OWNER画面を同期 |
| 自主解除 | `POST /v1/sharing/leave` | 成功後に共有対象を初期化 |
| cloud delete | `DELETE /v1/sharing/workspace` | OWNERはローカルデータ維持、共有情報除去 |

初回uploadのchecksumはServer仕様の正規形と一致させるための完全性検証にだけ使用し、競合制御には使用しない。トップレベルを`{"categories":[...],"subscriptions":[...]}`の順とし、各配列をIDのUnicode code unit昇順に並べる。カテゴリはキー順を`id`,`name`,`color`、サブスクリプションは`id`,`serviceName`,`billingCycle`,`amount`,`currency`,`categoryId`,`status`に固定する。空白なしのECMAScript `JSON.stringify`互換表現をUTF-8へ符号化し、SHA-256を小文字16進64桁の`sha256:<digest>`として送る。文字列はJSON規則でquote、backslash、制御文字をescapeし、非ASCII文字はUTF-8として保持する。amountは先頭ゼロ・小数点・指数表記のない10進整数、categoryId未設定は`null`とする。chunk indexはOpenAPIどおり0〜1000に制限する。

共通テストベクターのcanonical JSONは次とする。

```json
{"categories":[{"id":"11111111-1111-4111-8111-111111111111","name":"動画","color":"#EF5350"}],"subscriptions":[{"id":"22222222-2222-4222-8222-222222222222","serviceName":"Example","billingCycle":"MONTHLY","amount":980,"currency":"JPY","categoryId":"11111111-1111-4111-8111-111111111111","status":"ACTIVE"}]}
```

期待値は`sha256:361e159640380c76ac07300d10178303e0197ca2a7fb19e90c3777c67ebe69a3`とする。

この正規化定義と共通テストベクターはServer `openapi.yaml`にも追加する必要がある。AndroidはServer契約へテストベクターが追加され、両実装で同じdigestを確認できるまで初回uploadを完成扱いにしない。

Server実装は現在名称の先頭空白も拒否するが、AndroidのAR-DATA-001-2は末尾空白だけを除去し、先頭空白を有効としている。既存の有効なローカルデータを欠落なく共有できるよう、Server入力・snapshot契約を「制御文字禁止、末尾空白禁止、先頭空白許容」へ合わせる必要がある。契約が一致するまで共有開始を完成扱いにしない。

### 9.3 エラー対応

| code / status | 分類 | UI・状態処理 |
| --- | --- | --- |
| `UNAUTHORIZED` / 401 | 認証 | token更新後1回再送。再失敗はデータ維持 |
| `INVALID_REQUEST` / 400 | 修正不能または入力 | 入力箇所または固定エラー。自動再送なし |
| `FORBIDDEN` / 403 | 権限 | 操作を中止してsnapshot再取得。単独では初期化しない |
| `NOT_FOUND` / 404 | 対象なし | 対象操作を中止して同期 |
| `ALREADY_MEMBER` / 409 | 状態確認 | workspace取得で現在状態を回復 |
| `WORKSPACE_FULL` / 409 | 定員 | 招待作成・参加を中止し固定文言 |
| `ITEM_CONFLICT` / 409 | 項目競合 | 入力保持、最新版確認、強制上書きなし |
| `WORKSPACE_CONFLICT` / 409 | 全体競合 | 最新snapshot取得後に削除確認をやり直す |
| `IDEMPOTENCY_KEY_REUSED` / 409 | クライアント不整合 | 新規自動再送せず固定エラー |
| `DUPLICATE_CATEGORY_NAME` / 409 | 入力競合 | カテゴリ名エラー、入力保持 |
| `UPLOAD_INCOMPLETE` / 409 | 開始失敗 | LOCAL_ONLY維持、同じ処理の再開を案内 |
| `INVITATION_UNAVAILABLE` / 410 | 招待無効 | 期限切れ・使用済みをまとめて参加不可表示 |
| `SHARING_REVOKED` / 410 | 明示失効 | 編集破棄を通知し共有対象初期化 |
| `WORKSPACE_DELETED` / 410 | 明示削除 | MEMBERまたは通常同期では共有対象初期化。永続化済みOWNER delete回復ではローカルデータを維持して削除成功として完了 |
| `LIMIT_EXCEEDED` / 422 | 件数上限 | 新規追加を中止しsnapshot同期 |
| 429、`SERVICE_UNAVAILABLE` / 503、5xx、通信失敗 | 一時失敗 | データ・入力維持、再試行可能 |
| 未知code、非JSON非2xx | 安全側の失敗 | データ維持、内部詳細を出さず再同期または再試行 |

Server実装が返し得る`METHOD_NOT_ALLOWED`は現行OpenAPI enumにないため、既知のUI分岐には使わず未知codeとして扱う。OpenAPIのchunkIndex上限とServer実装の差異はクライアント側で0〜1000へ制限する。

## 10. App Links

招待URLは環境別HTTPSホストの`/invite/{token}`とする。Manifestには環境別hostを使う`VIEW`、`DEFAULT`、`BROWSABLE`、`android:autoVerify="true"`のintent filterを追加する。Serverの`/.well-known/assetlinks.json`にapplicationIdと署名証明書が一致することをリリースゲートで確認する。

Activityは受領URIのscheme、host、path形式、token形式を検証する。Serverが返す`inviteUrl`も同じ検証器へ通し、不一致URLをコピーまたはQR表示しない。検証後はtokenを専用のメモリ状態へ移し、元のActivity Intentのdataを直ちに消去する。tokenをログ、例外本文、画面タイトル、SavedStateHandle、診断状態へ出さない。未インストール時のWeb案内はServerが担当し、Deferred Deep Linkは扱わない。

## 11. ビルド設定と依存関係

- `SHARING_TERMS_URL`と`SHARING_PRIVACY_URL`をGradle propertyまたは環境変数からBuildConfigへ注入する。現時点では外部注入されたダミーHTTPS URLを許容し、そのまま外部ページへ遷移する。
- App Links hostも環境別設定から注入し、stagingとproductionで異なるHTTPSホストを必須とする。各環境ではAPI base URLと同じhostnameを使用できる。
- ZXing CoreをQR生成に限定して追加する。カメラ権限、QR読取、履歴保存は追加しない。
- 現段階では外部注入されたダミーHTTPS URLでもビルド可能とし、そのページへ通常どおり遷移する。

## 12. アクセシビリティと検証

- NavigationBarの5項目は表示順とTalkBack順を一致させ、各操作領域を48dp以上とする。
- QRコードには招待用途と有効期限を伝える代替説明を付ける。コピー操作だけでも同じ目的を達成できるようにする。
- 読込、空、オフライン、失敗、競合、失効、処理中を色だけで区別しない。
- 200%文字サイズでも同意、参加、メンバー操作、削除確認へ到達できる縦スクロール構成とする。
- mutation中の画面回転、プロセス再生成、通信応答喪失、Room保存失敗を検証する。
- API 31とAPI 36、ライト／ダーク、TalkBack、App Links検証を対象にする。
- 同意、参加、競合、失効、cloud delete確認の初期フォーカスは画面タイトルまたは説明へ置く。入力エラーは最初のエラー欄、処理失敗はlive region、処理完了は結果見出しへ移す。ダイアログを閉じた場合は起点操作へ戻し、破壊確認の初期操作はキャンセルとする。

## 13. 要件トレーサビリティ

| 設計節 | 主な対応要件 |
| --- | --- |
| 2〜4 | SHR-SCOPE-*、SHR-AUTH-*、SHR-START-*、SHR-JOIN-*、SHR-LEAVE-*、SHR-DELETE-* |
| 5〜6 | SHR-SYNC-*、SHR-REFRESH-*、SHR-CLIENT-001〜002、006 |
| 7 | SHR-START-003〜004、SHR-INV-*、SHR-POLICY-*、SHR-CLIENT-005〜010 |
| 8 | SHR-LIMIT-*、SHR-JOIN-004〜005、SHR-LEAVE-008〜009、SHR-NFR-013 |
| 9 | SHR-NFR-001〜013、SHR-SYNC-006〜010、SHR-DELETE-008 |
| 10〜11 | SHR-INV-009〜010、SHR-NFR-004〜006、SHR-CLIENT-003〜004、007、010 |
| 12 | SHR-NFR-012〜013、SHR-POLICY-001、SHR-CLIENT-005〜010 |
