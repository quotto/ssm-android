package com.simplesubscriptionmanager.data

/**
 * 新規DB作成時と共有失効後の端末初期化で共通して投入するカテゴリマスター。
 * サーバーのプリセットとは同期しないため、IDを含めてクライアント内で固定する。
 */
internal val INITIAL_CATEGORIES = listOf(
    CategoryEntity("978d58ca-2c53-4b90-864c-fac219ffb756", "動画配信", "#EF5350"),
    CategoryEntity("2e6eb8c7-3e4d-4ef4-92cb-2014fa35c5d5", "音楽配信", "#EC407A"),
    CategoryEntity("fd57a7c8-1184-4ee2-b661-e55d3d0700c2", "ゲーム", "#AB47BC"),
    CategoryEntity("7f318d84-aede-4afb-9ed1-7bb2b58c43e5", "クラウドストレージ", "#5C6BC0"),
    CategoryEntity("a0c3edb4-121d-4ec0-b959-b3a37632ec59", "コミュニケーション", "#42A5F5"),
    CategoryEntity("57d44eac-e031-4394-a198-a42b2c1fd2f9", "電子書籍・オーディオブック", "#26C6DA"),
    CategoryEntity("982a18cf-30cf-4af5-9a6e-86db1d9f65bc", "教育", "#26A69A"),
    CategoryEntity("c84ff671-66dd-483b-a214-34ae047cfe22", "ニュース・雑誌", "#66BB6A"),
    CategoryEntity("13c69979-a4d4-4dc3-8dae-3e7b24d6ca22", "仕事・業務ツール", "#7E57C2"),
    CategoryEntity("5e0d01e8-2dbe-4c67-9a15-4d2f852a0aeb", "クリエイティブ制作", "#FFCA28"),
    CategoryEntity("9f366b86-c8b8-40de-8a46-d93483a4ac1b", "AIアシスタント", "#9CCC65"),
    CategoryEntity("cd243fcd-2ab6-4df1-8a7e-25cc3d1cb8e0", "セキュリティ・VPN", "#FFA726"),
    CategoryEntity("7db4e8c7-8f1d-4d0b-983a-862faa309b17", "健康・フィットネス", "#8D6E63"),
    CategoryEntity("a075bf9a-7b59-4ba6-a72d-bf1812537f3d", "ファイナンス", "#29B6F6"),
    CategoryEntity("5f6a52c6-8f4a-4900-a31c-0f02448d39c6", "開発者ツール", "#43A047"),
    CategoryEntity("df8ce960-f0e0-4c86-8fd4-9f1e1d07ee39", "その他", "#78909C"),
)
