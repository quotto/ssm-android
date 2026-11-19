# モジュール構成

## 対象と基本方針

Androidアプリ本体のGradleモジュールは`:app`一つである。`buildSrc`はビルド設定用で、アプリ本体の機能モジュールではない。機能ごとの独立モジュールは設けず、`:app`内のKotlinパッケージで責務を分ける。変更する理由が生じるまでは、個人運営で追いやすいこの構成を維持する。

対象OSはAndroid 12（API 31）〜Android 16（API 36）。UIは単一Activityを入口とするJetpack Compose、Material 3、Navigation Composeで構成し、画面状態は`ui`で管理する。画面の構成と遷移は[画面定義書](page-specification.md)と[UI/UXデザイン仕様書](design-specification.md)に従う。

対応要件: AR-ENV-001、AR-NFR-006。詳細な処理・保存方式は[処理方式設計書](process-specification.md)と[データベース仕様書](database-specification.md)に定める。

## パッケージの責務

| 配置 | 責務 |
| --- | --- |
| ルートパッケージと`ui` | Compose画面、入力の表示、画面状態、ユーザー操作の受付。ルートパッケージで実装を組み立てる。 |
| `domain` | サブスクリプション・カテゴリのモデル、入力検証、通貨換算、月額・年額換算と集計。`ui`・`data`・`network`・`service`から必要に応じて利用され、通信と端末内保存には依存しない。 |
| `data` | RoomのEntity・DAO・Repository、Preferences DataStore。端末内データの読出し、検証を伴う書込み、トランザクションを担当する。 |
| `network` | Firebase匿名認証のIDトークン取得、HTTP通信、API用モデル、JSON解析、応答とエラーの分類。単独のAPI呼出しを担当する。 |
| `service` | API通信と端末内保存をまたぐ処理の手順を調整する。必要な再試行、競合処理、保存への反映を担当する。 |

これらはすべて`:app`内のパッケージであり、独立したGradleモジュールではない。

## 処理の経路

### ローカルで完結する処理

```mermaid
sequenceDiagram
    participant UI as ルートパッケージ / ui
    participant Domain as domain
    participant Data as data
    participant Store as Room / DataStore
    UI->>Domain: 必要に応じて入力検証・計算
    Domain-->>UI: 結果
    UI->>Data: 読出し・書込み
    Data->>Domain: 保存前の検証（必要な場合）
    Domain-->>Data: 検証結果
    Data->>Store: 読出し・書込み
    Store-->>Data: 保存結果・変更通知
    Data-->>UI: 結果・Flow
```

単一の端末内操作は`ui`から`data`へ進み、必要な規則を`domain`で扱う。保存先は`data`が管理し、読出し結果や変更通知を`ui`の画面状態へ反映する。

### API呼び出しを伴う処理

```mermaid
sequenceDiagram
    participant UI as ルートパッケージ / ui
    participant Service as service
    participant Domain as domain
    participant Data as data
    participant Network as network
    participant API as 外部API
    UI->>Service: 操作を依頼
    Service->>Data: 必要な端末内状態を取得
    Data-->>Service: 現在の状態
    opt 業務モデルを利用する場合
        Service->>Domain: モデル・規則を参照
        Domain-->>Service: 業務上の値・判定
    end
    Service->>Network: API呼び出しを依頼
    Network->>API: HTTP通信
    API-->>Network: 応答
    Network->>Domain: 必要な値を業務モデルに変換・検証
    Domain-->>Network: 変換・検証結果
    Network-->>Service: 解析した結果・エラー
    alt 成功
        Service->>Data: 応答を検証して端末内へ反映
        Data->>Domain: 保存前に業務規則を検証（必要な場合）
        Domain-->>Data: 検証結果
        Data-->>Service: 保存結果
        Service-->>UI: 結果
    else 失敗
        Service-->>UI: エラー・再試行に必要な状態
    end
```

`domain`は`service`に内包されない独立したパッケージである。`network`は個々のAPI通信と応答の解析、`service`は通信と端末内保存を組み合わせる。各パッケージは必要な業務モデルや規則を`domain`から利用する。途中状態の保存、競合への対応、再試行、原子的な反映は操作の要件に応じて`service`と`data`で扱う。失敗時は既存の端末内データを保護する。具体的な失敗時の処理とデータの扱いは、処理方式設計書とデータベース仕様書に定める。

対応要件: AR-DATA-002・004・005、AR-SUM-001〜005、AR-SYNC-001〜011、SHR-SCOPE-001〜003、SHR-SYNC-001〜010、SHR-CLIENT-001〜002。更新・失敗時の詳細は[処理方式設計書](process-specification.md)の第5・7章と[データベース仕様書](database-specification.md)の第5・7章を参照する。

## 変更時の判断

単一の端末内操作は、原則として`ui`から`data`を利用する。APIと端末内保存をまたぎ、再試行・競合・原子的な反映などを調整する処理は`service`に置く。UIの表示判断は`ui`、端末や通信に依存しない業務規則は`domain`に置く。新しい層やGradleモジュールは、現在の境界では責務を明確に保てない具体的な理由があるときに検討する。
