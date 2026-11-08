# Android CI/CD 運用手順

この文書は、Android リポジトリの品質ゲート、手動配布、環境設定、依存更新を運用するための確定手順です。秘密値、秘密鍵、サービス設定ファイルの内容は、リポジトリ・Issue・ログへ記載しません。

## Workflow の構成

| Workflow | 起動条件 | 主な処理 | 権限・保存 |
| --- | --- | --- | --- |
| `android-pr.yml` | `main` を対象とする同一リポジトリ PR の作成・更新・Ready for review | staging の unit test、lint、release APK 作成、追跡用 metadata/SHA-256 と承認済み Firebase CLI lock 付き成果物保存 | `contents: read`、staging APK と検証情報を14日保存。fork PR にはジョブを実行せず、Secrets は渡さない |
| `android-staging-distribute.yml` | `main` 宛の同一リポジトリ PR 作成・更新・再開・Ready for review | 対象PRの品質ゲート成功を待ち、run の成果物・PR provenance・署名・APK identity を検証し、Firebase App Distribution へ配布 | `actions: read`、`pull-requests: read`、`staging` 環境。配布対象は検証済み成果物のみ |
| `android-production.yml` | `main` への push、または手動実行 | production の unit/lint、staging の Pixel API 31/36 GMD UI テスト、成功後の署名済み production AAB と mapping/native symbols 作成 | `contents: read`、production 環境、AABとmapping/native symbolsのartifactおよび失敗診断を14日保存。E2E失敗は常時非ブロッキングで警告・診断を残す |
| `android-play-internal.yml` | `main` 上の `workflow_dispatch` のみ | 明示した品質ゲートrun IDとversionCodeの run・成果物・provenance・SHA-256・AAB実体を検証し、内部テストへ配布 | `actions: read`、`contents: read`、production 環境、配布実績を90日保存、同時実行をキャンセルしない |

main 品質ゲートのstaging API 31/36 GMD E2Eは常時非ブロッキングです。失敗時もジョブは警告付きで完了し、失敗診断artifactとrun summaryを保存したうえで、unit/lintと署名済みAABの必須ゲートが成功していれば成果物を作成します。Play配布用AAB artifactには従来どおりAAB、metadata、SHA-256だけを保存し、R8 mappingとnative debug symbolsは `production-debug-symbols-<run_id>` artifactへ分けて14日保存します。native debug symbolsのZIPが生成されない場合は、状態ファイルとrun summaryに記録してmappingとAABの保存を続けます。R8の難読化はproductionReleaseだけに適用します。手動配布は品質ゲートのAAB成果物を再ビルドせず、その成果物だけを検証して使用します。全ての外部 Action は完全な commit SHA で固定します。

同一PRの新しい実行を優先するため `android-pr.yml` だけ `cancel-in-progress: true` とし、成果物の検証・配布を行う `android-staging-distribute.yml`、`android-production.yml`、`android-play-internal.yml` は全て `false` です。

## Variables と Secrets

値そのものは記載せず、GitHub の `staging` / `production` Environment またはリポジトリ設定へ登録します。更新責任者は、変更の承認権限を持つリリース管理者です。

### Variables

| 名前 | 用途 | 設定場所 | 更新責任 |
| --- | --- | --- | --- |
| `VERSION_MAJOR` | production、PR staging、staging 配布の version name major | `production` / `staging` Environment Variables、PR はリポジトリ Variables | リリース管理者 |
| `VERSION_MINOR` | production、PR staging、staging 配布の version name minor | `production` / `staging` Environment Variables、PR はリポジトリ Variables | リリース管理者 |
| `API_BASE_URL` | 対象環境のAPI HTTPSベースURL | `staging` / `production` Environment Variables、PRはリポジトリ Variables、ローカルは `local.properties` | サーバー運用責任者とリリース管理者 |
| `SHARING_TERMS_URL` / `SHARING_PRIVACY_URL` | 対象環境の利用規約・プライバシーポリシーURL | `staging` / `production` Environment Variables、PRはリポジトリ Variables、ローカルは `local.properties` | サービス運用責任者とリリース管理者 |
| `SHARING_LINK_BASE_URL` | 対象環境のApp Links HTTPS origin | `staging` / `production` Environment Variables、PRはリポジトリ Variables、ローカルは `local.properties` | サーバー運用責任者とリリース管理者 |
| `FIREBASE_APP_ID_PRODUCTION` | production Firebase Android App ID の照合値 | `production` Environment Variables | Firebase 管理者とリリース管理者 |
| `STAGING_GOOGLE_SERVICES_JSON_BASE64` | PR staging flavor のクライアント設定を一時復元する値 | リポジトリ Variables（または組織 Variables）。workflow 実行時だけ一時ファイルへ復元 | Firebase 管理者とリリース管理者 |
| `FIREBASE_APP_ID_STAGING` | staging Firebase Android App ID | `staging` Environment Variables | Firebase 管理者とリリース管理者 |
| `FIREBASE_TESTER_GROUPS_STAGING` | staging 配布先 tester group | `staging` Environment Variables | QA 管理者とリリース管理者 |

### Secrets

| 名前 | 用途 | 設定場所 | 更新責任 |
| --- | --- | --- | --- |
| `PRODUCTION_GOOGLE_SERVICES_JSON_BASE64` | production Firebase Android 設定の一時復元 | `production` Environment Secrets | Firebase 管理者 |
| `ANDROID_UPLOAD_KEYSTORE_BASE64` | production AAB / staging APK 署名用 keystore の一時復元 | `production` / `staging` Environment Secrets | Android リリース管理者 |
| `ANDROID_UPLOAD_KEY_ALIAS` | production / staging 署名鍵 alias | `production` / `staging` Environment Secrets | Android リリース管理者 |
| `ANDROID_UPLOAD_KEYSTORE_PASSWORD` | production / staging keystore の復号 | `production` / `staging` Environment Secrets | Android リリース管理者 |
| `ANDROID_UPLOAD_KEY_PASSWORD` | production / staging 署名鍵の復号 | `production` / `staging` Environment Secrets | Android リリース管理者 |
| `PLAY_SERVICE_ACCOUNT_JSON` | Google Play 内部テストへの配布認証 | `production` Environment Secrets | Play Console 管理者 |
| `FIREBASE_SERVICE_ACCOUNT_JSON` | staging Firebase App Distribution 最終配布認証 | `staging` Environment Secrets | Firebase 管理者 |

Secrets は必要な step の `env` または Action 入力にだけ渡します。値の echo、artifact 化、例外メッセージへの出力を禁止します。

## 初期設定

1. GitHub に `production` Environment を作成し、必要な承認者と `main` branch 制限を設定します。
2. GitHub に `staging` Environment を作成し、配布を許可する `main` branch 制限と必要な承認者を設定します。staging配布workflowをこのEnvironmentに紐付けます。
3. `staging` と `production` Environment に `API_BASE_URL`、`SHARING_TERMS_URL`、`SHARING_PRIVACY_URL`、`SHARING_LINK_BASE_URL` を同じ名前で登録します。stagingとproductionにはそれぞれの接続先を設定してください。PRおよびローカルstagingビルドでAPI URLとApp Links originを省略した場合は `https://ssm-stg.wackwack.net` を使用します。App Links URLはHTTPS originとし、stagingとproductionのhostnameを分けます。PR staging ビルドには同名の repository Variables を用意します。
4. Firebase 管理者が production の Android 設定を Secret として登録します。品質ゲートは package と App ID の対応を検証します。
5. Android リリース管理者が production と staging の署名用 Secrets を各 Environment へ登録します。実鍵はローカル・リポジトリ・ログへ保存しません。
6. Play Console で package `com.simplesubscriptionmanager` のアプリと `internal` track を用意し、配布専用サービスアカウントへ必要最小限の権限を付与します。認証 Secret は `PLAY_SERVICE_ACCOUNT_JSON` として登録します。
7. flavor は `staging` と `production` を使用します。production の品質ゲートは production Environment の設定が揃った場合だけ実行します。

## CI 実行とローカル実行

CI の production 品質ゲートは workflow 内で次の構成を実行します。

1. production unit test と lint、および stagingDebug を使う software rendering の Pixel API 31、API 36 GMD UI テストを別runnerで並列実行する。
2. unit/lintが成功すれば、E2Eの成否にかかわらず署名済み production AAB、metadata、SHA-256 と productionRelease の mapping/native symbols を作成し、それぞれのartifactを14日保存する。native symbolsのZIP生成には `mergeProductionReleaseNativeDebugMetadata` も明示実行する。ZIPが生成されない場合は状態をartifactとrun summaryに残して、AABとmappingの保存を続ける。E2E失敗時は警告、run summary、失敗診断artifactを残す。

Crashlytics Gradle pluginはFirebase設定があるproductionReleaseビルドのR8 mappingをFirebaseへアップロードする。CIで保存する`mapping.txt`は別途の監査・再確認用で、アップロードの代替ではない。`-PskipGoogleServices`はGoogle ServicesとCrashlytics Gradle pluginを適用しないため、これを付けたローカルビルドではSDKの実送信とmappingアップロードを確認できない。stagingで合成クラッシュと送信内容を確認し、プライバシーポリシーとPlay Data safetyを整合させてからproduction配布へ進む。

ローカルでは、staging または production の対象環境値を `local.properties` に設定して、片方の flavor を検証します。

```sh
./gradlew testStagingDebugUnitTest lintStagingDebug assembleStagingDebug
ANDROID_SERIAL=<起動済み端末のシリアル> ./gradlew connectedStagingDebugAndroidTest
```

設定を持たない環境でのビルド確認には `-PskipGoogleServices` を付けられますが、これは Firebase 接続を検証する CI の代替ではありません。CI と同じ構成の静的検証は次で実行します。

```sh
scripts/test_android_production_gate.sh
scripts/test_android_play_internal.sh
scripts/test_github_documentation.sh
```

CI では `VERSION_MAJOR=1`、`VERSION_MINOR=4`、品質ゲート run number が `27` の場合、versionName は `1.4.27`、versionCode は `27` になります。ローカルでは `localVersionName=0.9`、`localVersionCode=12` を指定した場合、versionName は `0.9`、versionCode は `12` です。ローカル値を何も指定しない場合の既定値は versionName `0.1`、versionCode `1` です。CI の動的値とローカルの静的値を同じ成果物へ混在させません。

staging 配布 workflow は、PR 成果物に含まれる承認済み依存 lock（SHA-256 `3efb6a5cad832881099e3d4d7894dffb9e75fbf09eed0f6f48be1c9ab810ce38`）を検証して `npm ci --ignore-scripts` を実行します。`npm ci` はlock内の各依存のSRI integrityで実体を固定します。これとは別にFirebase CLI `15.28.2` の npm tarballを固定 SHA-256 (`200d7ff9fdeb1b88446386b1b0f3d0b5d0739920e11ac0b5fdbcb13a42576b7d`) で検証します。これらは秘密値なしの step で実施し、`firebase --version` を確認した実行ファイルだけを最後のサービスアカウント Secret 使用 step から呼び出します。production 品質ゲートと Play 配布は Firebase CLI を使用しません。更新はレビュー済み PR でバージョン、checksum、lock、検証テストを同時に変更し、staging 配布を再実行します。手動更新は次の手順で行います。

```sh
FIREBASE_CLI_VERSION=<承認済み固定版>
FIREBASE_CLI_SHA256=<公式公開checksum>
tmp_dir="$(mktemp -d)"
cd "$tmp_dir"
npm pack --ignore-scripts --pack-destination "$tmp_dir" "firebase-tools@${FIREBASE_CLI_VERSION}"
printf '%s  %s\n' "$FIREBASE_CLI_SHA256" "firebase-tools-${FIREBASE_CLI_VERSION}.tgz" | sha256sum --check --status
npm install --prefix "$tmp_dir/cli" --ignore-scripts --package-lock=true --audit=false --fund=false "./firebase-tools-${FIREBASE_CLI_VERSION}.tgz"
test "$("$tmp_dir/cli/node_modules/.bin/firebase" --version)" = "$FIREBASE_CLI_VERSION"
```

checksum は公式配布物から取得して PR に記録し、コマンド実行時に secret を環境変数へ渡しません。検証失敗時は更新を取り込まず、成功時だけ品質ゲートの設定検証を再実行します。
承認済みの lock は `.github/firebase-cli/package-lock.json` として管理し、更新時は同ディレクトリの `package.json` と lock を `--save-exact` で更新したうえで、PR 成果物へ含める lock/package の SHA-256 と workflow の期待値を同じ PR で変更します。構成テストと staging 配布の dry-run 相当検証が成功するまで更新を承認しません。

## テストカバレッジ

CIでは `-Pcoverage=true` を指定し、debugのunitテストとandroidTestをJaCoCoで計測します。採用済みAGPのレポート生成機能を使用し、HTML（`index.html`）とXML（`report.xml`）をGitHub ActionsのArtifactsへ14日間保存します。

| パイプライン | 計測対象 | Artifact名 |
| --- | --- | --- |
| Android PR | stagingDebug unit | `staging-unit-coverage-<run_id>` |
| production品質ゲート | productionDebug unit | `production-unit-coverage-<run_id>` |
| staging UI API 31 / 36 | 各APIのstagingDebug androidTest | `staging-androidTest-coverage-api-<api>-<run_id>` |

レポートは `app/build/reports/coverage/` に生成されます。Artifactには計測の元データ（unitの `.exec`、androidTestの `.ec`）も含めます。テスト失敗時も回収できたデータからレポート生成を試みますが、その場合の値は完了した試験分の部分的な計測です。データ未回収・レポート生成失敗時は警告とステップの失敗結果を確認してください。未計測を0%とは扱いません。カバレッジの生成・アップロードは非ブロッキングで、カバレッジ率の閾値は設けません。

レポート生成時は既存のテストタスクを `-x` で除外し、再実行を避けます。API別ジョブではAPI 31 / 36の両GMDテストタスクを除外して、そのジョブが回収したデータのみを使用します。通常のローカルビルドとreleaseでは計測を有効にしません。unitのレポート生成までローカルで確認する場合は次を実行します。

```sh
./gradlew -Pcoverage=true createStagingDebugUnitTestCoverageReport
```

GMDのandroidTestレポートは、`-Pcoverage=true` 付きの端末試験後に `createManagedDeviceStagingDebugAndroidTestCoverageReport -x pixelApi31StagingDebugAndroidTest -x pixelApi36StagingDebugAndroidTest -Pcoverage=true` で生成できます。接続済み端末の試験は、`createStagingDebugAndroidTestCoverageReport -x connectedStagingDebugAndroidTest -Pcoverage=true` を使用します。端末の準備と環境設定は通常の端末試験と同じです。

## 共有開始画面の実環境ポリシーリンクE2E（#84）

`SharingPolicyLinkE2ETest` は、共有開始画面の「利用規約」「プライバシーポリシー」を押し、`BuildConfig` に注入されたURLがリダイレクトせずHTTP 200のHTMLを返すこと、HTTP応答本文に各ページの見出し・本文の一節があること、同じURLの `ACTION_VIEW` と、外部ブラウザーに文書タイトル・設定URLが表示されることを確認します。ブラウザーから共有開始画面へ戻れることも検証します。共有開始や匿名認証、登録データの作成・削除は行いません。対応要件は SHR-START-003、SHR-CLIENT-004、SHR-CLIENT-007 です。

実行前に、対象環境の実URLを `SHARING_TERMS_URL` / `SHARING_PRIVACY_URL` に設定します。対象は未保存データのない試験用エミュレーターとし、ネット接続と、HTTPSリンクを処理する既定Chromeの初期設定が完了していることを確認してください。通信失敗、HTTPエラーやリダイレクト、HTTP応答に想定する見出し・本文がない場合、ブラウザーに文書タイトル・設定URLが表示されない場合、ブラウザー未設定の場合は試験を失敗とします。

```sh
adb devices -l
adb -s <serial> shell getprop sys.boot_completed
ANDROID_SERIAL=<serial> ./gradlew connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.simplesubscriptionmanager.SharingPolicyLinkE2ETest \
  -Pandroid.testInstrumentationRunnerArguments.runSharingPolicyE2E=true
```

共通タスクは同じ注入設定で staging / production の両flavorを実行します。環境別に検証する場合は各環境の設定で `connectedStagingDebugAndroidTest` または `connectedProductionDebugAndroidTest` を指定します。Firebase設定を持たないローカル端末でも、このテストに限っては `-PskipGoogleServices` で実行できます。通常の端末試験では実配信ページに依存しないよう、明示引数 `runSharingPolicyE2E=true` がない場合はこの2件をスキップします。#84の受入記録には、実行環境、flavor、対象URL、端末API、2件の実行結果を残してください。

## Staging / production / Play の runbook

### Staging

1. PR の CI 実行には repository/org Variables の `API_BASE_URL`、`SHARING_TERMS_URL`、`SHARING_PRIVACY_URL`、`SHARING_LINK_BASE_URL` と staging Firebase Android 設定値を用意します。ローカルでは同じキーを`local.properties`へ設定できます。API URLとApp Links origin未設定時はstagingの既定値を使用し、Firebase設定未設定時はジョブを失敗させます。値をログへ出力せず、URL は HTTPS、query/fragment/userinfo なし、末尾 `/` なしであることを確認します。
2. `android-pr.yml` を `main` 対象の同一リポジトリ PR で実行し、unit test、lint、staging release APK と metadata/SHA-256、承認済みCLI lockの成功を確認します。成果物は14日間だけ保存されます。
3. PR の作成・更新時に `android-staging-distribute.yml` が起動し、対象コミットの `android-pr.yml` 成功を待ちます。staging Environment Variables/Secrets と staging API 設定を使い、run と PR の provenance、成果物 identity、署名を検証してから、固定lock・checksum 検証済み Firebase CLI で App Distribution の `completed` 配布を行います。
4. API 接続先と package を確認し、production 用設定を staging 端末へ混在させません。staging build は Play の production/internal track へ配布しません。

```sh
./gradlew assembleStagingDebug
ANDROID_SERIAL=<起動済み端末のシリアル> ./gradlew connectedStagingDebugAndroidTest
adb -s <起動済み端末のシリアル> install -r app/build/outputs/apk/staging/debug/app-staging-debug.apk
```

### Production 品質ゲート

1. main へ変更を push します。手動実行する場合も main の ref から起動します。
2. production と staging Environment の保護承認後、unit/lintとstaging API 31/36 GMDが並列実行され、すべて完了することを確認します。
3. API 31/36のE2Eが失敗しても品質ゲートは警告付きで継続します。失敗診断とrun summaryを確認し、unit test、lintおよび署名の失敗とは分けて対応します。
4. AABとmetadata/SHA-256を含む `production-release-<run_id>`、mappingとnative symbolsを含む `production-debug-symbols-<run_id>` がrunに紐付いて保存されることを確認します。各artifactと失敗診断は14日保存されます。失敗時は診断artifactと最初の失敗stepを確認します。

### Play 内部テスト手動配布

1. main を対象に `Android Play internal distribution` を `workflow_dispatch` で起動し、配布対象の `quality_gate_run_id` と `expected_version_code` を明示入力します。
2. workflow が指定runをGitHub APIから取得し、main上の成功済み `push` または `workflow_dispatch`、run attempt=1、commit SHA、成果物の有効期限、metadata、SHA-256、AAB の applicationId/versionCode を照合します。
3. 過去の配布実績と品質ゲート run ID・配布元 commit SHA・versionCode のいずれかが一致した場合は、安全停止します。
4. 検証成功時だけ `internal` track、`completed` status へ配布します。配布後に非機密の配布実績を90日保存します。

入力するrun IDは品質ゲートrunのURL `https://github.com/<owner>/<repo>/actions/runs/<ID>` の末尾の値です。たとえばrun number #23の品質ゲートでは、成果物のversionCode 23になるため、`expected_version_code`には23を入力します。

### Retry とトラブルシュート

- workflow は `cancel-in-progress: false` です。実行中の品質ゲートまたは配布を重複起動せず、終了後に失敗原因を確認してから再実行します。
- URL または UI テスト設定が未設定の場合は、production Environment の Variables と保護設定を確認します。値をログへ貼り付けません。
- UI テストが遅延する場合は、GMD の起動、容量、system image、ソフトウェア描画指定を確認し、失敗 artifact を14日以内に保存します。
- production AAB はアーカイブ署名の整合性を検証します。アップロード鍵の自己署名証明書は信頼チェーン警告の対象ですが、署名破損とは扱いません。証明書の有効期限とPlay Console側のアップロード鍵一致は別途管理します。
- Firebase 障害の場合は Firebase 管理者が App ID 対応、サービス状態、Secret の有効性を確認します。設定値を出力せず、復旧後に品質ゲートを再実行します。
- Play 障害の場合は Play Console の package、internal track、サービスアカウント権限、versionCode の未配布状態を確認します。配布実績の重複検出を解除するために記録を削除・改変しません。
- 鍵または認証情報の漏えいが疑われる場合は、直ちに利用を停止し、Firebase/Play/署名の管理者が該当 credential を失効・ローテーションし、新しい値を Environment Secrets へ登録します。漏えい値を Issue、ログ、artifact に転載せず、影響範囲を監査記録へ記載してから再実行します。

## FTL の判断基準

Firebase Test Lab（FTL）は通常の代替ではありません。GMD がホスト容量、emulator 起動、system image の問題で実行不能な場合、またはクラウド実機での再現確認が必要な場合に限り、同じ staging build の診断補完として使用します。E2E失敗は非ブロッキングですが、FTLが成功してもGMDの失敗を成功へ読み替えず、原因切り分けの補助情報として扱います。

## 依存更新

Dependabot は GitHub Actions の依存だけを毎月更新します。Action の更新 PR は完全な commit SHA、変更された release note、構成テスト、unit/lint/build の結果を確認してから取り込みます。Firebase CLI を追加した場合も、固定バージョン・checksum・`firebase --version` 検証を満たす更新だけを承認します。
