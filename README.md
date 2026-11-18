# Androidクライアント

サブスクリプションの登録・集計・プリセット検索と、明示的に開始する共有機能を備えたAndroidアプリである。実装と運用の詳細は以下の文書を参照する。

| 文書 | 内容 |
| --- | --- |
| [要件定義](requirements.md) | 機能、データ、非機能要件と要件ID |
| [モジュール構成](docs/module.md) | Gradleモジュール、パッケージの責務、処理の呼び出し経路 |
| [処理方式設計](docs/process-specification.md) | 入力検証、同期、共有操作、API契約 |
| [データベース仕様](docs/database-specification.md) | RoomとDataStoreの保存方式 |
| [画面定義](docs/page-specification.md)・[UI/UXデザイン仕様](docs/design-specification.md) | 画面の操作と表示設計 |
| [テスト仕様](docs/tests/e2e-specification.yaml)・[記入規則](docs/tests/README.md) | UIテストのシナリオと管理方法 |
| [CI/CD運用手順](docs/ci-cd-runbook.md) | ローカル検証、品質ゲート、配布、環境設定 |

AIエージェントによる変更時は[AGENTS.md](AGENTS.md)も参照する。
