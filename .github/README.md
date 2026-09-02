# Android CI/CD 運用手順

この文書は、Android リポジトリの品質ゲート、手動配布、環境設定、依存更新を運用するための確定手順です。秘密値、秘密鍵、サービス設定ファイルの内容は、リポジトリ・Issue・ログへ記載しません。

## Workflow の構成

| Workflow | 起動条件 | 主な処理 | 権限・保存 |
| --- | --- | --- | --- |
| `android-production.yml` | `main` への push、または手動実行 | production の設定検証、unit/lint、Pixel API 31/36 の GMD UI テスト、成功後の署名済み production AAB 作成 | `contents: read`、production 環境、成功成果物と失敗診断を14日保存 |
| `android-play-internal.yml` | `main` 上の `workflow_dispatch` のみ | 最新成功済み production 品質ゲートの run・成果物・provenance・SHA-256・AAB実体を検証し、内部テストへ配布 | `actions: read`、`contents: read`、production 環境、配布実績を90日保存、同時実行をキャンセルしない |

production 品質ゲートは API 31 と API 36 の両端末が成功するまで署名・配布用成果物を作成しません。手動配布は品質ゲートの成果物を再ビルドせず、その成果物だけを検証して使用します。全ての外部 Action は完全な commit SHA で固定します。

## Variables と Secrets

値そのものは記載せず、GitHub の `production` Environment またはリポジトリ設定へ登録します。更新責任者は、変更の承認権限を持つリリース管理者です。

### Variables

| 名前 | 用途 | 設定場所 | 更新責任 |
| --- | --- | --- | --- |
| `VERSION_MAJOR` | production version name の major | `production` Environment Variables | リリース管理者 |
| `VERSION_MINOR` | production version name の minor | `production` Environment Variables | リリース管理者 |
| `PRODUCTION_API_BASE_URL` | production API の HTTPS ベースURL | `production` Environment Variables | サーバー運用責任者とリリース管理者 |
| `STAGING_API_BASE_URL` | staging API の HTTPS ベースURL | `production` Environment Variables またはローカル環境 | サーバー運用責任者とリリース管理者 |
| `FIREBASE_APP_ID_PRODUCTION` | production Firebase Android App ID の照合値 | `production` Environment Variables | Firebase 管理者とリリース管理者 |

### Secrets

| 名前 | 用途 | 設定場所 | 更新責任 |
| --- | --- | --- | --- |
| `PRODUCTION_GOOGLE_SERVICES_JSON_BASE64` | production Firebase Android 設定の一時復元 | `production` Environment Secrets | Firebase 管理者 |
| `ANDROID_UPLOAD_KEYSTORE_BASE64` | production AAB 署名用 keystore の一時復元 | `production` Environment Secrets | Android リリース管理者 |
| `ANDROID_UPLOAD_KEY_ALIAS` | 署名鍵 alias | `production` Environment Secrets | Android リリース管理者 |
| `ANDROID_UPLOAD_KEYSTORE_PASSWORD` | keystore の復号 | `production` Environment Secrets | Android リリース管理者 |
| `ANDROID_UPLOAD_KEY_PASSWORD` | 署名鍵の復号 | `production` Environment Secrets | Android リリース管理者 |
| `PLAY_SERVICE_ACCOUNT_JSON` | Google Play 内部テストへの配布認証 | `production` Environment Secrets | Play Console 管理者 |

Secrets は必要な step の `env` または Action 入力にだけ渡します。値の echo、artifact 化、例外メッセージへの出力を禁止します。

## 初期設定

1. GitHub に `production` Environment を作成し、必要な承認者と branch 制限を設定します。
2. Variables を登録します。API URL は HTTPS、userinfo・query・fragment・末尾 `/` を含めず、production と staging は異なる値にします。
3. Firebase 管理者が production の Android 設定を Secret として登録します。品質ゲートは package と App ID の対応を検証します。
4. Android リリース管理者が署名用 Secrets を登録します。実鍵はローカル・リポジトリ・ログへ保存しません。
5. Play Console で package `com.simplesubscriptionmanager` のアプリと `internal` track を用意し、配布専用サービスアカウントへ必要最小限の権限を付与します。認証 Secret は `PLAY_SERVICE_ACCOUNT_JSON` として登録します。
6. flavor は `staging` と `production` を使用します。production の品質ゲートは production Environment の設定が揃った場合だけ実行します。

## CI 実行とローカル実行

CI の production 品質ゲートは workflow 内で次の順序を実行します。

1. Firebase/API/version の設定を検証する。
2. production unit test と lint を実行する。
3. software rendering の Pixel API 31、API 36 GMD UI テストを順番に実行する。
4. 両端末成功後だけ署名済み production AAB、metadata、SHA-256 を作成し、14日保存する。

ローカルでは、設定ファイルを別途配置した上で staging の通常検証を実行します。

```sh
./gradlew testDebugUnitTest lintDebug assembleDebug
ANDROID_SERIAL=<起動済み端末のシリアル> ./gradlew connectedDebugAndroidTest
```

設定を持たない環境でのビルド確認には `-PskipGoogleServices` を付けられますが、これは Firebase 接続を検証する CI の代替ではありません。CI と同じ構成の静的検証は次で実行します。

```sh
scripts/test_android_production_gate.sh
scripts/test_android_play_internal.sh
scripts/test_github_documentation.sh
```

CI では `VERSION_MAJOR=1`、`VERSION_MINOR=4`、品質ゲート run number が `27` の場合、versionName は `1.4.27`、versionCode は `27` になります。ローカルでは `localVersionName=0.9`、`localVersionCode=12` を指定した場合、versionName は `0.9`、versionCode は `12` です。ローカル値を何も指定しない場合の既定値は versionName `0.1`、versionCode `1` です。CI の動的値とローカルの静的値を同じ成果物へ混在させません。

Firebase CLI は現行 workflow の必須依存ではありません。導入または手動更新する場合は、workflow とローカルで同じ明示的な CLI バージョンを固定し、取得元を HTTPS に限定して checksum を検証し、実行前に `firebase --version` が期待値と一致することを確認します。更新はレビュー済みの依存更新 PR で行い、更新後に production 設定検証を再実行します。手動更新は次の手順で行います。

```sh
FIREBASE_CLI_VERSION=<承認済み固定版>
FIREBASE_CLI_SHA256=<公式公開checksum>
tmp_dir="$(mktemp -d)"
cd "$tmp_dir"
npm pack --ignore-scripts "firebase-tools@${FIREBASE_CLI_VERSION}"
printf '%s  %s\n' "$FIREBASE_CLI_SHA256" "firebase-tools-${FIREBASE_CLI_VERSION}.tgz" | sha256sum --check --status
npm install --prefix "$tmp_dir/cli" --ignore-scripts "./firebase-tools-${FIREBASE_CLI_VERSION}.tgz"
test "$("$tmp_dir/cli/node_modules/.bin/firebase" --version)" = "$FIREBASE_CLI_VERSION"
```

checksum は公式配布物から取得して PR に記録し、コマンド実行時に secret を環境変数へ渡しません。検証失敗時は更新を取り込まず、成功時だけ品質ゲートの設定検証を再実行します。

## Staging / production / Play の runbook

### Staging

1. `STAGING_API_BASE_URL` をローカル環境変数または `local.properties` の `stagingApiBaseUrl` に設定します。未設定時は既定の staging API URL が使われます。HTTPS、query/fragment/userinfo なし、末尾 `/` なしであることを確認します。
2. staging Firebase Android 設定を端末試験環境へ別途配置します。これは GitHub の production Secrets ではなく、バージョン管理対象外のローカル設定です。設定の package は staging flavor の applicationId suffix と一致させます。
3. `staging` flavor を build し、接続端末を `ANDROID_SERIAL` で指定して UI テストを実行します。
4. API 接続先と package を確認し、production 用設定を staging 端末へ混在させません。staging build は Play の production/internal track へ配布しません。

```sh
./gradlew assembleStagingDebug
ANDROID_SERIAL=<起動済み端末のシリアル> ./gradlew connectedStagingDebugAndroidTest
adb -s <起動済み端末のシリアル> install -r app/build/outputs/apk/staging/debug/app-staging-debug.apk
```

### Production 品質ゲート

1. main へ変更を push します。手動実行する場合も main の ref から起動します。
2. production Environment の保護承認後、設定検証、unit/lint、API 31/36 GMD の順に完了することを確認します。
3. 成果物の metadata と SHA-256 を run に紐付けて保存します。失敗時は14日保存された診断 artifact と最初の失敗 step を確認します。

### Play 内部テスト手動配布

1. main を対象に `Android Play internal distribution` を `workflow_dispatch` で起動し、配布対象の versionCode を入力します。
2. workflow が最新成功済み production 品質ゲートの run、commit SHA、run attempt、成果物の有効期限、metadata、SHA-256、AAB の applicationId/versionCode を照合します。
3. 過去の配布実績と品質ゲート run ID・配布元 commit SHA・versionCode のいずれかが一致した場合は、安全停止します。
4. 検証成功時だけ `internal` track、`completed` status へ配布します。配布後に非機密の配布実績を90日保存します。

### Retry とトラブルシュート

- workflow は `cancel-in-progress: false` です。実行中の品質ゲートまたは配布を重複起動せず、終了後に失敗原因を確認してから再実行します。
- URL または UI テスト設定が未設定の場合は、production Environment の Variables と保護設定を確認します。値をログへ貼り付けません。
- UI テストが遅延する場合は、GMD の起動、容量、system image、ソフトウェア描画指定を確認し、失敗 artifact を14日以内に保存します。
- Firebase 障害の場合は Firebase 管理者が App ID 対応、サービス状態、Secret の有効性を確認します。設定値を出力せず、復旧後に品質ゲートを再実行します。
- Play 障害の場合は Play Console の package、internal track、サービスアカウント権限、versionCode の未配布状態を確認します。配布実績の重複検出を解除するために記録を削除・改変しません。
- 鍵または認証情報の漏えいが疑われる場合は、直ちに利用を停止し、Firebase/Play/署名の管理者が該当 credential を失効・ローテーションし、新しい値を Environment Secrets へ登録します。漏えい値を Issue、ログ、artifact に転載せず、影響範囲を監査記録へ記載してから再実行します。

## FTL の判断基準

Firebase Test Lab は通常の代替ではありません。GMD がホスト容量、emulator 起動、system image の問題で実行不能な場合、またはクラウド実機での再現確認が必要な場合に限り、同じ production build の補助検証として使用します。FTL の成功は API 31/36 GMD の品質ゲート成功条件を置き換えません。

## 依存更新

Dependabot は GitHub Actions の依存だけを毎月更新します。Action の更新 PR は完全な commit SHA、変更された release note、構成テスト、unit/lint/build の結果を確認してから取り込みます。Firebase CLI を追加した場合も、固定バージョン・checksum・`firebase --version` 検証を満たす更新だけを承認します。
