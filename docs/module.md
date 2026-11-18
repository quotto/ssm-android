# モジュール構成

## 対象と基本方針

Androidアプリ本体のGradleモジュールは`:app`一つである。`buildSrc`はビルド設定用で、アプリ本体の機能モジュールではない。機能ごとの独立モジュールは設けず、`:app`内のKotlinパッケージで責務を分ける。変更する理由が生じるまでは、個人運営で追いやすいこの構成を維持する。

対象OSはAndroid 12（API 31）〜Android 16（API 36）。UIは単一Activityを入口とするJetpack Compose、Material 3、Navigation Composeで構成し、画面状態は`MainViewModel`が管理する。画面の構成と遷移は[画面定義書](page-specification.md)と[UI/UXデザイン仕様書](design-specification.md)に従う。

対応要件: AR-ENV-001、AR-NFR-006。詳細な処理・保存方式は[処理方式設計書](process-specification.md)と[データベース仕様書](database-specification.md)に定める。

## パッケージの責務

| 配置 | 責務 |
| --- | --- |
| ルートパッケージと`ui` | Compose画面、入力の表示、画面状態。`MainActivity`で実装を組み立て、`MainViewModel`がユーザー操作を受ける。 |
| `domain` | サブスクリプション・カテゴリのモデル、入力検証、通貨換算、月額・年額換算と集計。通信と端末内保存には依存しない。 |
| `data` | RoomのEntity・DAO・Repository、Preferences DataStore。端末内データの読出し、検証を伴う書込み、トランザクションを担当する。 |
| `network` | Firebase匿名認証のIDトークン取得、HTTP通信、API用モデル、JSON解析、応答とエラーの分類。単独のAPI呼出しを担当する。 |
| `sync` | APIと端末内保存をまたぐ処理の手順を調整する。プリセットの版確認・更新、共有の同期・開始・参加・CRUD・解除などを担当する。 |

`network`は個々のAPI通信を担当し、`sync`は通信と端末内保存を組み合わせた操作を担当する。両者は`:app`内のパッケージであり、独立したGradleモジュールではない。

## 処理の経路

ローカル専用状態の登録・変更・削除は、画面 → `MainViewModel` → `SubscriptionRepository` / `CategoryRepository` → Room DAOの順で進む。入力規則は`domain`に置き、Repositoryも保存前に検証する。専用のローカルサービス層は設けない。換算レートは`MainViewModel`から`PreferencesRepository`を通じてDataStoreへ保存する。集計は`domain`の関数を使い、RoomとDataStoreのFlowを`MainViewModel`で画面状態へ合成する。

プリセット更新は、`MainViewModel` → `PresetSynchronizer` → `PresetApiClient`と`PresetRepository` / `PreferencesRepository`の順で進む。APIの版と本体を検証し、Roomトランザクションでプリセットを更新する。通信・検証・保存の失敗時は旧プリセットを保持する。プリセットとユーザー登録データは独立して扱い、プリセット更新で登録データを書き換えない。

共有状態の操作は、`MainViewModel` → 対応する`Sharing*Coordinator` → `Sharing*ApiClient`と`SharingRepository`の順で進む。共有データの正本はクラウド上のワークスペースで、端末にはスナップショットを保持する。操作の途中状態を保存し、通信失敗後は保存済み操作を再開する。オフライン時は共有の変更操作を許可せず、既存の端末内データを保護する。共有状態でない場合、ユーザー登録データを共有APIへ送らない。

対応要件: AR-DATA-002・004・005、AR-SUM-001〜005、AR-SYNC-001〜011、SHR-SCOPE-001〜003、SHR-SYNC-001〜010、SHR-CLIENT-001〜002。更新・失敗時の詳細は[処理方式設計書](process-specification.md)の第5・7章と[データベース仕様書](database-specification.md)の第5・7章を参照する。

## 変更時の判断

単一のRepository呼出しで完結するローカル処理は、原則としてViewModelとRepositoryに置く。APIと端末内保存をまたぎ、再試行・競合・原子的な反映などを調整する処理は`sync`に置く。UIの表示判断は画面側、端末や通信に依存しない業務規則は`domain`に置く。新しい層やGradleモジュールは、現在の境界では責務を明確に保てない具体的な理由があるときに検討する。
