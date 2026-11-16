# 処理方式設計書

## 1. 目的と方式

本書はAndroidクライアントの処理方式を定義する。対象要件はAR-ENV-001〜003、AR-DATA-001〜008、AR-LIST-001〜019、AR-SUM-001〜026、AR-EDIT-001〜013、AR-CAT-001〜007、AR-PRESET-001〜008、AR-SET-001〜006、AR-SYNC-001〜009、AR-NFR-001〜009およびSHR-*である。画面の入出力と遷移は[画面定義書](./page-specification.md)。

Kotlin、Jetpack Compose、Material 3を使用し、単一Activity内で画面遷移を管理する。トップレベルNavigationBarは一覧・サマリー・カテゴリ・共有・設定の順に保持し、初期ルートは一覧とする。ローカル専用状態では端末の永続データを正本とし、共有状態ではクラウドを正本、Roomを最後に完全保存できたキャッシュとする。画面回転およびプロセス再生成時は保存済みデータから復元する。

対応OSはAndroid 12（API 31）からAndroid 16（API 36）までとする。2026-08-27時点でAndroid 16が現行であることをAndroid Developers公式資料で確認した。

## 2. 入力検証・登録処理

カテゴリ入力は選択専用とし、一覧で選択したカテゴリIDを参照する。未選択はNULLとし、自由入力のカテゴリ名から暗黙作成しない。カテゴリ登録画面の新規保存は、生成されたIDを含む`Category`を`Result<Category>`で呼出元へ返す。

カテゴリマスターの読込失敗時も、新規登録で未選択のカテゴリは保存できる。既存のサブスクリプションデータのカテゴリIDがマスターで解決できない場合は、再試行まで保存を無効にしてIDをNULLへ置き換えない。

サービス名は必須、カテゴリ名は任意とする。各名称は最大100文字（Unicode code point）とし、先頭空白と制御文字を拒否して末尾空白を削除する。支払周期は月額・年額、通貨はJPY・USD、ステータスは有効・無効の列挙値だけを受け付ける。費用はJPYでは100,000,000円以下の0以上の整数、USDでは1,000,000.00米ドル以下の小数点以下2桁までの0以上の金額とする。JPYはASCII数字だけを、USDはASCII数字の整数部と任意の小数点以下1桁または2桁を受け付ける。USDの`.5`、`12.`、小数点以下3桁以上、カンマ、全角数字および負数は拒否する。検証後の金額は浮動小数点を使わず、JPYは円、USDはセントの`Long`へ正規化する。たとえばUSDの`12`、`12.3`、`12.34`はそれぞれ1200、1230、1234セントとする。換算レートは`Long`の範囲内の1以上の整数とし、追加の業務上限は設けない。不正値は保存せず、該当入力項目へエラーを返す。

サブスクリプションは1,000件、カテゴリは100件を共有・非共有共通の上限とする。新規保存は同一トランザクション内で現在件数を検査し、上限到達時は保存しない。上限到達中も既存項目の変更と削除を許可し、削除後に上限未満へ戻れば追加操作を再有効化する。

保存時は新規登録ならIDと作成日時を付与して追加し、変更なら対象IDの入力項目と更新日時を更新する。カテゴリは選択したIDで参照し、未選択はNULLとする。登録・変更画面ではカラー選択を表示せず、保存後にカテゴリ管理画面から変更する。通貨と支払周期はそれぞれ淡い背景上の2択角丸セグメントで表示し、現在値のタップで他方へ即時切り替える。USD小数値のままJPYへ切り替えたときは入力値を変えずに検証エラーを表示し、保存を無効化する。自動の丸めまたは切捨ては行わない。各トグルは選択状態と切替先をアクセシビリティ情報で伝え、操作領域を48dp以上とする。サービス名と費用は角丸アウトライン、カテゴリ欄は選択専用の全幅アンカーとして構成する。費用欄には通貨記号をleading、支払周期の`/月`または`/年`をtrailingに表示する。登録・編集画面ではNavigationBarを表示せず、保存は画面最下部の画面幅いっぱいの主要Buttonで実行する。未変更・不正時は無効化、保存中は二重実行を防止する。戻るは保存せず一覧へ戻り、キャンセル操作は提供しない。サブスクリプションデータの削除は確認後に完全削除する。カテゴリ削除は確認後に実行し、外部キーのON DELETE SET NULLにより紐づくサブスクリプションデータを「カテゴリなし」とする。

カテゴリ管理一覧はカテゴリ名昇順で、色見本、カテゴリ名、編集操作を表示する。追加・編集は独立画面で行い、保存対象の標準16色だけによる単一選択パレットを使用する。対応するパステル16色は一覧Card背景専用の固定マッピングとして保持し、選択・保存対象にはしない。カラーコードは英字の大小を区別せず大文字の標準表記へ正規化し、標準16色以外または形式不正の値は拒否する。視覚上は色見本と選択マークだけを表示し、色名とカラーコードを表示しない。スクリーンリーダーには色名と選択状態を提供する。サマリーは保存した標準色を使用し、一覧だけが対応するパステル色を背景に使用する。カテゴリ削除はサブスクリプションデータの削除と同じ右スワイプとし、件数を表示しない確認ダイアログで紐づくサブスクリプションデータへの影響を明示する。
サービス名および費用のTextFieldには外部ラベルと同一のアクセシブル名を設定し、空値でも編集対象として扱う。カテゴリ欄は選択専用のアクセシブル名と選択解除操作を提供する。登録・編集のサービス名と費用は全状態で白いsurface、カテゴリ欄は現行のアプリ背景色を維持する。保存Buttonは最小48dp高とし、IME表示中はIME直上へ移動して操作可能とする。保存領域はアプリ本体と同じbackground色を適用する。

## 3. 検索・表示・集計処理

一覧検索はサービス名、プリセット検索はサービス名・プラン名・カテゴリ名を対象に、大文字・小文字を区別しない部分一致で実行する。一覧のカテゴリ絞込みは検索欄直後の展開トグルで開閉し、登録済みカテゴリIDと未設定を複数選択する。カテゴリ間はOR、検索語・無効表示とはAND条件で適用する。カテゴリ未選択時はカテゴリ条件を適用しない。「すべて」は選択を一括解除する。候補は「すべて」→カテゴリ名昇順→「カテゴリなし」とし、サブスクリプションデータが0件のカテゴリも表示する。トグルを閉じても検索語と選択カテゴリを保持し、適用中カテゴリ数・選択名・展開状態をアクセシビリティ情報へ反映する。カテゴリ変更時はIDを基準に選択状態を維持し、削除IDだけを選択から除外する。

一覧では表示切替がオフのとき有効データだけを、オンのとき有効・無効を取得する。USDの一覧金額は設定中の換算レートで円換算して表示する。各サブスクリプションデータはMaterial 3 Cardに収め、Card間に約8dp、Card内に16dpの余白を設ける。表示金額は支払周期を付けた「表示金額円/月」または「表示金額円/年」とし、月額・年額だけのメタ情報は表示しない。カテゴリ未設定時はカテゴリ文言を表示しない。検索TextFieldのコンテナおよび背景はアプリの背景色と同色とし、新規登録の一覧FABは円形とする。標準文字サイズでは設定済みカテゴリを残り幅で1行省略して金額の表示領域を確保し、200%では金額と設定済みカテゴリを縦積みにする。設定変更後はサブスクリプションデータを書き換えず、一覧・サマリーを再計算する。視覚上の削除開始は右スワイプだけとし、スワイプ中だけ削除アイコンと文言を表示する。通常時はCardを不透明なsurfaceで覆い、TalkBackのカスタムアクション「削除」からも同じ確認ダイアログを表示する。確認ダイアログ確定前に削除しない。

計算には浮動小数点数を使用しない。`ceil(a / b)` は正の整数の除算で余りがあれば1を加える。

| 入力周期 | 月額 | 年額 |
| --- | --- | --- |
| 月額 | `円換算後費用` | `円換算後費用 × 12` |
| 年額 | `ceil(円換算後費用 / 12)` | `円換算後費用` |

`円換算後費用`はJPYなら円単位の費用、USDなら`ceil(セント単位の費用 × 換算レート / 100)`とする。USDから円への換算を先に行い、表の月額・年額換算はその円整数に対して行う。小数が生じる換算はすべて小数点以下を切り上げる。サマリーは有効データだけを対象に、換算・周期換算後の整数を合計する。合計が1,000,000,000,000を超える場合は表示値を`1000000000000+`とするが、チャート比率と並び順は上限適用前の実額で計算する。いずれかの項目の換算または集計に失敗した場合は部分結果を表示せず、サマリー全体をエラーとする。

金額契約の確認用ベクターを次に定める。`amount`は保存・API送受信時の最小単位整数であり、表示文字列ではない。

| 通貨・入力表示 | `amount` | 換算レート | 円換算後費用 | 年額入力時の月額 |
| --- | ---: | ---: | ---: | ---: |
| JPY `980` | 980 | 160 | 980 | 82 |
| USD `$0.01` | 1 | 160 | 2 | 1 |
| USD `$12.34` | 1234 | 160 | 1,975 | 165 |

`JPY 12.34`、`USD .5`、`USD 12.`および`USD 12.345`は入力検証で拒否する。USD `$1,000,000.00`は`amount = 100,000,000`として許容し、これを超える値は拒否する。

初期サマリーはカテゴリIDで集計し、未設定は専用の「カテゴリなし」キーへまとめる。カテゴリ詳細はサービス名を集約キーにせず、サブスクリプションIDを項目キーとして1件ずつ扱う。各階層は小計降順、同額時は表示名を大文字・小文字を区別せず昇順、さらに同名時は安定したサブスクリプションID順とする。正の小計を持つ上位7項目を個別スライスとし、残りを「その他」へ集約する。一覧には0円を含む全項目を個別表示する。期間変更時は換算額、順位、上位7件および「その他」を再計算する。

サマリー状態は表示期間、選択カテゴリID、選択中のサブスクリプションIDまたは「その他」を独立して保持する。表示期間と選択カテゴリはタブ移動と画面再生成で保持し、プロセス終了後の初期期間は月額とする。個別選択は期間変更時に維持するが、カテゴリ詳細を離れると解除する。選択中のサブスクリプションデータが無効化・削除された場合は個別選択を解除し、選択カテゴリが削除された場合は初期サマリーへ戻す。カテゴリ名・色はカテゴリIDを基準に監視し、変更を即時反映する。「その他」選択中の期間変更では、新しい期間の8件目以降を選択対象とする。

## 4. プリセット選択処理

プリセットスナップショットのカテゴリ文字列はAPI受信値としてカテゴリマスターとは独立に保持する。登録・変更画面ではその文字列をカテゴリマスターとの完全一致で解決し、一致時だけ既存カテゴリIDを選択する。不一致時は未選択とし、プリセットからカテゴリを作成しない。

端末内の保存済みプリセットだけを検索対象とする。プリセット検索TextFieldのコンテナおよび背景はアプリの背景色と同色とする。公開プリセットAPIの価格は、JPYでは円単位のJSON整数、USDではドル単位で小数点以下2桁までのJSON数値を受信する。クライアントは浮動小数点へ変換せず、JSON数値を十進値として検証したうえで、USDは100倍してセント整数へ、JPYはそのまま円整数へ正規化して端末へ保存する。USDの小数第3位、JPYの小数、指数表記、負数および通貨別上限超過はレスポンス不正として保存しない。画面ではJPYを円整数、USDを小数点以下2桁固定で表示する。プリセットの月額・年額が両方ある場合は、選択ダイアログで採用周期を決定する。一方だけの場合はその周期を採用する。採用した支払周期、費用、通貨を編集画面へ設定し、カテゴリ名はカテゴリマスターとの完全一致時だけ選択する。サービス名は、プリセットのプラン名が空ならサービス名、空でなければ`サービス名（プラン名）`として組み立てる。組み立てたサービス名が100文字を超える場合は、先頭100文字に切り捨てて編集画面へ設定する。サブスクリプションデータにプラン名は保存しない。反映値は保存前に変更できる。

設定画面の換算入力ブロックには、左上のprimary色ラベル「為替（1USDあたり）」を表示する。TextField内labelとleading表示は使用せず、trailingに「円」を表示する。正常値ではsupporting textを表示せず、不正値だけ固定エラーを表示して保存しない。

## 5. 起動時の認証・同期処理

初回起動時にFirebase Authenticationの匿名認証を実行する。プリセットAPIはFirebase IDトークンを`Authorization: Bearer <token>`として付与し、HTTPSのGETで呼び出す。サブスクリプションデータ、換算レート、検索語その他の端末内情報はリクエスト本文・クエリ・独自ヘッダーへ含めない。

ステージングビルドのAPIベースURLは`https://ssm-stg.wackwack.net`とし、BuildConfigへビルド時に注入する。ベースURLは絶対HTTPS URLでなければならず、認証情報、クエリおよびフラグメントを含めない。FirebaseのAndroid設定ファイルはローカルのステージングビルドにだけ使用し、バージョン管理対象にしない。

1. 起動時、プロセス内で共有する同期用Mutexを取得する。同期中の重複呼び出しは待機・再試行せず省略する。Mutexは成功・失敗・キャンセル時に解放する。
2. 最終バージョン確認日が端末の当日と同じ場合は省略する。異なる場合は日付を保存せず`GET /v1/preset-version`を呼び出す。
3. サーバー版が端末保存版以下なら更新不要の確認成功とする。新しい場合または保存済み版がない場合は`GET /v1/presets`を呼び出す。
4. マスターAPIのレスポンスを検証する。本体版がバージョンAPIの確認版より古ければ失敗とし保存しない。確認版以上なら許容し、本体版とプリセット全件を同一Roomトランザクションで洗い替え保存する。保存完了を更新成功とする。
5. 更新成功または更新不要の確認成功の時点で端末現地日付を取得し、最終確認日としてDataStoreへ保存する。日付をまたいだ場合は成功日の値を保存する。
6. 認証、通信、レスポンス検証、プリセット保存の失敗時は旧プリセット・版・確認日を維持し、一時メッセージで通知する。アプリ利用を継続でき、同日の次回起動でも再試行する。起動中の自動リトライは行わない。
7. 成功後の確認日保存だけが失敗した場合は、保存済みプリセット・版を維持する。汎用同期エラーへ変換せずユーザー通知しない。デバッグビルドのログに固定メッセージと例外の種類だけを記録し、例外本文・スタック・レスポンス・認証情報は出力しない。次回起動で再確認する。

対応要件: AR-SYNC-002、005、006、009〜011。配信前のため、旧仕様の確認日の移行・互換処理は追加しない。

手動更新操作は提供しない。保存済みプリセットがある場合は、同期失敗後も検索・選択に利用する。

## 6. 永続化・セキュリティ

サブスクリプションデータ、プリセット、設定は端末内部ストレージに保存する。永続データの詳細は[データベース仕様書](./database-specification.md)に定義する。プリセットの洗い替えはサブスクリプションデータを変更・削除しない。

Android Auto Backupと端末間転送を無効化する。アプリ独自のエクスポート、インポート、永続ログは提供しない。クラウド同期はユーザーが明示的に有効化した共有機能に限る。Firebase IDトークン、招待token、Firebase UID、設定値およびAPIエラー本文をアプリ独自に保存・出力しない。サブスクリプションデータは共有専用API以外へ送信しない。

### 6.1 障害診断（AR-NFR-001、AR-NFR-010、SHR-POLICY-003/004）

Firebase Crashlyticsで致命的クラッシュとANRを起動時から自動収集する。stagingとproductionは各環境のFirebase Appへ送信し、debugビルドは試験による不要な報告を避けるため収集を無効にする。stagingの送信試験は試験用端末と専用のrelease相当ビルドで行う。Google Analytics、非致命的例外の手動記録、custom key、ユーザーID、Crashlytics独自ログは使用しない。

障害レポートにはSDKが取得するスタックトレース、例外クラス・メッセージ、アプリ・端末情報、識別子が含まれる。サブスクリプションデータ、カテゴリ名、金額、換算レート、Firebase UID・IDトークン、招待token、共有APIの要求・応答本文を例外メッセージやcauseへ含めない。送信前に全例外経路を監査し、混入する経路があれば除去する。ローカル専用状態でもこの制約を適用する。

通信がない間もユーザーのサブスクリプションデータと設定を保持し、Crashlyticsの送信失敗をアプリの起動・保存・共有操作の失敗に結び付けない。Crashlytics SDKが端末内に保持する未送信レポートは再接続後に送信され得るため、プライバシーポリシーとGoogle Play Data safetyへ自動送信の対象・目的・保存期間を反映する。productionでの送信開始前に公開内容との整合を確認する。

Android Gradle Plugin 9.1.1、Google Services plugin 4.4.4、Firebase BoM 34.2.0の現行構成にCrashlytics SDKとGradle pluginを追加する。stagingReleaseとproductionReleaseはR8を使用するため、それぞれのmapping.txtをCrashlyticsへアップロードする。productionのmappingは既存のCI artifactにも14日間保存する。採用バージョンとプラグイン互換性は実装時点の公式資料で再確認する。参考: [導入手順](https://firebase.google.com/docs/crashlytics/android/get-started)、[収集情報](https://firebase.google.com/support/privacy/)、[難読化レポート](https://firebase.google.com/docs/crashlytics/android/get-deobfuscated-reports)（2026-11-03確認）。


## 7. 共有機能の処理方式

### 7.1 目的と参照範囲

共有機能の処理方式は`requirements.md`の`SHR-*`を正とし、Server契約はServer Worktreeの`docs/openapi.yaml`を正とする。

関連Issueは#80と#81である。共有対象はサブスクリプションとカテゴリだけであり、換算レート、プリセット、プリセット同期状態、その他の端末設定は共有しない。

共有CRUD、共有開始upload、snapshotおよび競合応答のサブスクリプション`amount`は、通貨最小単位のJSON整数とする。JPYは0〜100,000,000円、USDは0〜100,000,000セントであり、JSON小数値、指数表記および文字列で金額を表現しない。これは公開プリセットAPIとは別契約であり、公開プリセットAPIの`monthlyPrice`および`annualPrice`はJPYでは円整数、USDではドル単位の小数点以下2桁までのJSON数値とする。クライアントは受信時にUSDをセント整数へ正規化する。

### 7.2 設計原則

- ローカル専用状態ではRoomを正本とし、共有APIへサブスクリプションデータを送信しない。
- 共有状態ではクラウドを正本、Roomを最後に完全保存できたスナップショットのキャッシュとする。
- 共有中の変更はServer成功前にRoomへ確定しない。オフラインでは閲覧だけを許可する。
- 完全スナップショットは検証後、サブスクリプション、カテゴリ、共有メタデータを1つのRoomトランザクションで反映する。
- 一時的な認証、通信、Server、保存の失敗では最後の完全なRoomデータを削除しない。
- 共有失効またはワークスペース削除をServerから明示的に確認した場合だけ共有対象を初期化する。
- Firebase UID、role、workspace ID、参加者ラベルなどのクライアント値を認可根拠にしない。
- 項目の競合にはServer発行のitem revisionを使い、内容ハッシュを使わない。

対応要件: SHR-SCOPE-001〜003、SHR-SYNC-001〜010、SHR-NFR-001〜013。

### 7.3 構成

個人運営で全体像を追いやすくするため、既存構成へ次の最小単位だけを追加する。

| 単位 | 責務 |
| --- | --- |
| `SharingApiClient` | 認証済み共有API、DTO検証、エラー分類、mutation ID付き再送 |
| `SharingRepository` | 共有メタデータとRoomスナップショットの原子的保存・初期化 |
| `SharingCoordinator` | ローカル／共有の切替、同期集約、開始・参加・解除・削除の状態遷移 |
| `SharingViewModel` | 共有タブ、招待結果、メンバー管理、確認画面の表示状態 |
| 既存Repository | ローカル専用CRUDを維持し、共有中はCoordinator経由のCRUDへ委譲 |

`MainViewModel`へ共有ライフサイクル全体を追加しない。共有スナップショット反映後のRoom Flowを既存一覧・サマリー・カテゴリが読むことで、表示経路は共通化する。

### 7.4 状態モデル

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

### 7.5 同期方針

- 起動時、5分以上バックグラウンドにいた後の復帰時、手動更新時、共有CRUD成功後に同期を要求する。
- `SharingCoordinator`のMutexで同期を単一実行へ集約する。進行中の要求は同じ結果を待つ。
- 自動同期は直近の成功から30秒以内なら省略する。手動更新は省略しない。
- サブスクリプション一覧とカテゴリ一覧は同じworkspace snapshotを使用する。
- 一覧・カテゴリ画面へ共有状態の常時表示は追加しない。共有状態では一覧・サマリー・共有画面の更新ボタンとプルトゥリフレッシュ、およびカテゴリ画面の既存の更新ボタンから、同じ`manualRefresh()`を要求する。更新中の重複操作を抑え、通信または保存に失敗した場合は直前の完全なRoomデータを表示し、固定メッセージで失敗を通知する。ローカル専用状態ではこれらの手動更新操作を表示しない。
- ローカル専用・共有の両状態でサブスクリプション1,000件、カテゴリ100件を上限とする。上限到達時は新規追加を無効化して理由を表示し、編集と削除は許可する。削除後に上限未満へ戻れば追加を再有効化する。
- ネットワーク利用可否だけでデータを消さない。オフライン判定は操作抑止の補助であり、最終的な成功・失敗はAPI結果で決める。
- 401はID tokenを1回だけ更新して同じ要求を再送する。再度401なら認証エラーとして保持し、初期化しない。
- 429、503、通信切断、タイムアウトは再試行可能とする。mutationは同じmutation ID・body・expectedRevisionでだけ再送する。
- Firebaseの匿名ユーザーが存在しない場合は新しい匿名UIDを発行する。過去UIDのmembershipへ自動的に関連付けず、共有中のRoomキャッシュはServerが新UIDに対して`SHARING_REVOKED`または`WORKSPACE_DELETED`を明示するまで維持する。明示失効後は通常の失効初期化を行い、OWNER権限の復旧や移譲は行わない。
- coroutineのキャンセルは上位へ伝播し、その場でAPI要求を自動再送しない。結果不明の永続化済みmutationは操作行を維持し、次回回復時に同じmutation ID・body・expected revisionで再送する。GETとmutationの一時失敗も即時ループせず、次の明示操作またはライフサイクル同期で再試行する。
- 通常CRUDも送信前にmutation ID、操作種別、対象ID、検証済みrequest body、expected revisionを`sharing_operation`へ保存する。応答喪失またはプロセス再生成後は同じ内容で再送する。成功応答とRoom反映が完了した後だけ操作行を削除する。

### 7.6 競合

更新と削除は編集開始時のitem revisionを`expectedRevision`として送る。409 `ITEM_CONFLICT`ではServerの`currentItem`の有無にかかわらず、入力フォームを保持したまま「このサブスクリプションは更新されています」と警告用アクセントカラーのSnackbarで表示する。`currentItem`が存在する場合は最新版として検証し、ユーザーが確認すると最新版をフォームへ反映して改めて編集できる状態へ戻す。削除済みの場合は一覧へ戻した後に同期する。内部状態の「更新」と「削除」をユーザー向け文言で区別しない。

初期リリースでは差分比較、入力内容のコピー、強制上書きを提供しない。別項目の変更やworkspace revisionの増加だけでは個別更新を拒否しない。

### 7.7 永続化設計

公開前の初期スキーマとして共有用テーブルと列を定義する。既存UUIDをServer item IDとして使用する。

| 対象 | 追加情報 |
| --- | --- |
| `subscriptions` | nullable `server_revision`。LOCAL_ONLYではNULL、共有snapshotでは1以上 |
| `categories` | nullable `server_revision`、ServerのcreatedAt/updatedAtが必要ならnullable列 |
| `sharing_state` | 単一行。workspace ID、要求者membership ID、role、workspace revision、状態、最終同期成功時刻 |
| `sharing_members` | membership ID、role、参加者ラベル。完全snapshotごとに全置換 |
| `sharing_operation` | 共有開始・参加・削除の回復状態。workspace/upload ID、有効期限、checksum、chunk進捗、操作別mutation ID、expected workspace revision。招待tokenは保存しない。通常CRUDの検証済みrequest bodyは、同一mutation IDで厳密に再送する間だけ保持する |

共有同意版と同意日時はPreferences DataStoreへ保存する。換算レートとプリセット関連テーブルはスナップショット適用・解除・失効初期化の対象外とする。

スナップショット適用前に次を全件検証する。不正項目を`mapNotNull`で捨てず、全体を失敗として旧スナップショットを維持する。

- workspace、membership、category、subscriptionのIDがUUIDで、各集合内に重複しない。
- workspace revisionと全item revisionが1〜9,007,199,254,740,991である。
- membersは1〜3件、OWNERが正確に1件である。`selfMembership`のmembership IDとroleがmembers内の正確に1件と一致する。
- Serverが`INVALID_SNAPSHOT`を返した場合は非再試行エラーとして扱い、保存済みの操作を終端して同じmutationを自動再送しない。
- カテゴリは100件以下、サブスクリプションは1,000件以下で、名称は1〜100 Unicode code point、制御文字と末尾空白を含まない。Android要件は先頭空白の許否を明記していない。現行Android実装は末尾だけを正規化するため先頭空白を保持する。
- カテゴリ名は既存検証後の完全一致で重複せず、色は標準16色である。
- subscriptionの列挙値、JPYでは0〜100,000,000円、USDでは0〜100,000,000セントの安全な整数、カテゴリ参照、ID重複を検証する。
- createdAtとupdatedAtが必須のUnix epoch millisecondsで、1〜9,007,199,254,740,991かつcreatedAtがupdatedAtより後でない。

失効初期化はサブスクリプション、カテゴリ、sharing state、pending mutationを同一トランザクションで削除し、AR-DATA-007の初期カテゴリ16件を再投入する。OWNERのcloud delete成功時はサブスクリプションとカテゴリを維持してserver revisionと共有メタデータだけを除去する。

### 7.8 Server API契約

#### 7.8.1 共通ヘッダーと応答

- 全`/v1/sharing/*`へ`Authorization: Bearer <Firebase ID token>`を付与する。
- JSON mutationは`Content-Type: application/json`を付け、本文を256KiB以下にする。
- 再送安全が必要な操作へ小文字UUIDの`X-Mutation-Id`を付け、同一処理では同じ値を使う。
- 共有済み要求には保存済みworkspace IDを`X-Workspace-Id`へ付ける。この値を認可根拠とみなさない。
- JSON以外のCloudflare/WAFエラーも扱い、本文をログやユーザー表示へ出さない。
- 成功応答も全DTOを検証してから保存する。

#### 7.8.2 API対応表

| 操作 | API | 成功後のAndroid処理 |
| --- | --- | --- |
| 共有開始準備 | `POST /v1/sharing/workspaces` | workspace/upload情報を一時保持 |
| カテゴリupload | `PUT .../categories/{chunkIndex}` | 全chunk成功までLOCAL_ONLY維持 |
| subscription upload | `PUT .../subscriptions/{chunkIndex}` | 全chunk成功までLOCAL_ONLY維持 |
| activate | `POST .../activate` | `{ snapshot, selfMembership }`を原子的保存後OWNERへ遷移 |
| snapshot | `GET /v1/sharing/workspace` | `{ snapshot, selfMembership }`を完全検証後にRoom置換 |
| 招待preview | `GET /v1/sharing/invitations/{token}` | labelと参加可否を表示する。`expiresAt`は応答検証に使用するが、共有自体の期限との誤解を避けるため画面には表示しない |
| 招待accept | `POST .../{token}/accept` | `{ snapshot, selfMembership }`保存後MEMBERへ遷移 |
| CRUD | `/v1/sharing/categories`、`subscriptions` | 応答revisionを反映後に同期要求 |
| member更新・削除 | `/v1/sharing/members/{membershipId}` | OWNER画面を同期 |
| 自主解除 | `POST /v1/sharing/leave` | 成功後に共有対象を初期化 |
| cloud delete | `DELETE /v1/sharing/workspace` | OWNERはローカルデータ維持、共有情報除去 |

初回uploadのchecksumはServer仕様の正規形と一致させるための完全性検証にだけ使用し、競合制御には使用しない。トップレベルを`{"categories":[...],"subscriptions":[...]}`の順とし、各配列をIDのUnicode code unit昇順に並べる。カテゴリはキー順を`id`,`name`,`color`、サブスクリプションは`id`,`serviceName`,`billingCycle`,`amount`,`currency`,`categoryId`,`status`に固定する。空白なしのECMAScript `JSON.stringify`互換表現をUTF-8へ符号化し、SHA-256を小文字16進64桁の`sha256:<digest>`として送る。文字列はJSON規則でquote、backslash、制御文字をescapeし、非ASCII文字はUTF-8として保持する。amountは通貨最小単位の10進整数とし、JPYでは円、USDではセントを表す。小数点・指数表記は使用せず、categoryId未設定は`null`とする。chunk indexはOpenAPIどおり0〜1000に制限する。

共通テストベクターのcanonical JSONは次とする。

```json
{"categories":[{"id":"11111111-1111-4111-8111-111111111111","name":"動画","color":"#EF5350"}],"subscriptions":[{"id":"22222222-2222-4222-8222-222222222222","serviceName":"Example","billingCycle":"MONTHLY","amount":980,"currency":"JPY","categoryId":"11111111-1111-4111-8111-111111111111","status":"ACTIVE"}]}
```

期待値は`sha256:361e159640380c76ac07300d10178303e0197ca2a7fb19e90c3777c67ebe69a3`とする。

AndroidとServerは、同じキー順、ID昇順、ECMAScript互換文字列escape、UTF-8 SHA-256を実装している。Androidは上記固定ベクター、Serverは入力順を入れ替えたchecksumテストで決定性を検証する。

Server PR #95で共有対象のカテゴリ名・サービス名は先頭・末尾空白を含めず、Serverは正規化せず拒否する契約が確定した。Androidは入力時に先頭空白を拒否し、保存前に末尾空白を削除する。共有APIへ送信する名称と受信snapshotは先頭・末尾空白を含まないことを検証する。

#### 7.8.3 契約レビュー記録

2026-10-01にServer #63の承認済み仕様、要求者membership変更 `9ad5829`、Static Assets構成 `c8dfe47`とAndroid実装を照合した。

- 認証はFirebase匿名ID token、401時の強制更新1回、UID消失時の新規匿名UID、明示失効までのキャッシュ維持で一致する。
- workspace、member、invite、snapshot envelope、CRUD、leave、deleteのpath、header、成功DTO、revisionと件数上限は一致する。
- mutation receiptの24時間、同一mutation ID・body・revisionによる結果不明要求の回復、キャンセル時の操作行維持は一致する。
- エラー分類は7.8.4の対応表に従う。`INVALID_SNAPSHOT`だけは500でも非再試行とし、その他の500、503、429、通信切断とtimeoutはデータを維持して再試行可能とする。
- App Linksは環境別API hostnameの`/invite/{token}`、公開`/.well-known/assetlinks.json`、Android側のhost・path・token再検証で一致する。
- Server PR #95とAndroidの名称検証を照合し、先頭空白を拒否する契約へ統一した。staging結合確認を#81の最終承認条件とする。

#### 7.8.4 エラー対応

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

### 7.9 App Links

招待URLは環境別HTTPSホストの`/invite/{token}`とする。Manifestには環境別hostを使う`VIEW`、`DEFAULT`、`BROWSABLE`、`android:autoVerify="true"`のintent filterを追加する。Serverの`/.well-known/assetlinks.json`にapplicationIdと署名証明書が一致することをリリースゲートで確認する。

Activityは受領URIのscheme、host、path形式、token形式を検証する。Serverが返す`inviteUrl`も同じ検証器へ通し、不一致URLをコピーまたはQR表示しない。検証後はtokenを専用のメモリ状態へ移し、元のActivity Intentのdataを直ちに消去する。tokenをログ、例外本文、画面タイトル、SavedStateHandle、診断状態へ出さない。未インストール時のWeb案内はServerが担当し、Deferred Deep Linkは扱わない。

### 7.10 ビルド設定と依存関係

- `SHARING_TERMS_URL`と`SHARING_PRIVACY_URL`をGradle propertyまたは環境変数からBuildConfigへ注入する。GitHub Actionsではstaging / production Environmentごとに同名の値を登録する。開発用ビルドでは外部注入されたダミーHTTPS URLを許容し、そのまま外部ページへ遷移する。
- App Links hostも環境別設定から注入し、stagingとproductionで異なるHTTPSホストを必須とする。各環境ではAPI base URLと同じhostnameを使用できる。
- ZXing CoreをQR生成に限定して追加する。カメラ権限、QR読取、履歴保存は追加しない。
- 現段階では外部注入されたダミーHTTPS URLでもビルド可能とし、そのページへ通常どおり遷移する。
- AR-SET-006のライセンス情報はAboutLibraries Android Gradle plugin `15.3.0`でビルド時に収集し、生成された`res/raw/aboutlibraries`をSCR-07で読み込む。表示のための実行時ライブラリは追加しない。生成物はdebug / releaseの双方で監査し、依存関係を更新するときは名称・ライセンス・本文の欠落を確認する。内容は端末内で表示し、ネットワーク要求やユーザーデータへのアクセスを行わない。Google OSS Licenses pluginはdebugで実一覧を生成せず、POM由来の本文も提供しないため採用しない。2026-10-25に[AboutLibraries公式資料](https://github.com/mikepenz/AboutLibraries)と[Google公式資料](https://developers.google.com/android/guides/opensource)を確認した。
- Firebase AuthからGoogle Play servicesを経由して旧版Fragmentが製品ランタイムに含まれるため、`androidx.fragment:fragment:1.9.1`を明示依存として選択する。アプリはFragment APIを直接利用しない。単一の依存指定で警告対象の1.1.0を置き換え、追加の画面層や実行時処理を設けない。アプリサイズとライセンス一覧への影響は製品AABで確認する（AR-NFR-006、AR-SET-006）。2026-10-31に[AndroidX Fragment公式リリース](https://developer.android.com/jetpack/androidx/releases/fragment)を確認した。
- AGP 9.1.1ではリソース縮小をrelease BuildTypeへ設定し、R8のコード縮小と併用する。`productionRelease`と`stagingRelease`の両方に適用し、staging配布物も製品版に近い縮小構成で検証する。既存のproduction限定コード縮小設定はBuildTypeへ統合する。生成ライセンスJSONは`aboutlibraries_keep.xml`で保持し、AABと端末表示の両方で欠落を確認する。保存データ、プリセット、API通信、エラー時の振る舞いは変更しない（AR-SET-006、AR-NFR-001、SHR-NFR-013）。2026-10-31に[Android公式リソース縮小資料](https://developer.android.com/topic/performance/app-optimization/customize-which-resources-to-keep)を確認した。
- `MainActivity`の`enableEdgeToEdge()`はAndroidX Activityの互換実装を使う。Play Consoleが挙げた`setStatusBarColor`、`setNavigationBarColor`、`LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES`は同実装に参照がある。API 30以上では切り欠きモードを`ALWAYS`に設定するため、対象OSで`SHORT_EDGES`を選ぶ実行経路ではない。システムバー色APIの呼び出しはAndroidX内部に残るが、Android 15ではステータスバー色に効果がなく、ナビゲーションバー色もジェスチャー操作には効果がない。2026-11-01に[AndroidX Activityの実装](https://android.googlesource.com/platform/frameworks/support/+/4fd5f193177e5835872ea21e23857ca511bf99f5/activity/activity/src/main/java/androidx/activity/EdgeToEdge.kt)と[Android 15の公式挙動](https://developer.android.com/about/versions/15/behavior-changes-15)を確認した（AR-NFR-006）。

### 7.11 要件トレーサビリティ

| 設計節 | 主な対応要件 |
| --- | --- |
| 7.2〜7.4 | SHR-SCOPE-*、SHR-AUTH-*、SHR-START-*、SHR-JOIN-*、SHR-LEAVE-*、SHR-DELETE-* |
| 7.5〜7.6 | SHR-SYNC-*、SHR-REFRESH-*、SHR-CLIENT-001〜002、006 |
| [画面定義書 8.1](./page-specification.md#81-状態別表示とナビゲーション) | SHR-START-003〜004、SHR-INV-*、SHR-POLICY-*、SHR-CLIENT-005〜010 |
| 7.7 | SHR-LIMIT-*、SHR-JOIN-004〜005、SHR-LEAVE-008〜009、SHR-NFR-013 |
| 7.8 | SHR-NFR-001〜013、SHR-SYNC-006〜010、SHR-DELETE-008 |
| 7.9〜7.10 | SHR-INV-009〜010、SHR-NFR-004〜006、SHR-CLIENT-003〜004、007、010 |
| 7.10・[画面定義書 SCR-07](./page-specification.md#scr-07-オープンソースライセンス) | AR-SET-006、SHR-CLIENT-017、SHR-CLIENT-019 |
| [画面定義書 8.2](./page-specification.md#82-共有画面のアクセシビリティと検証) | SHR-NFR-012〜013、SHR-POLICY-001、SHR-CLIENT-005〜010 |
