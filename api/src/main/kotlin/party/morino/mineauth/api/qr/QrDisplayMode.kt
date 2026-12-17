package party.morino.mineauth.api.qr

/**
 * QR コードを画面に表示する方式
 *
 * どの方式もパケットだけで表示し、サーバー側のワールドやインベントリは変更しない。
 * 表示は対象のプレイヤー本人にだけ見える。
 */
enum class QrDisplayMode {
    /**
     * オフハンドに地図を持たせ、地図に QR コードを描く
     *
     * 画面の左下（左利きの設定では右下）に固定される。実際のオフハンドのアイテムは変わらず、表示を消すと元に戻る。
     */
    MAP,

    /**
     * 背景色だけの Text Display を並べて QR コードを描く
     *
     * プレイヤーに乗せた Text Display を常にカメラへ向け、画面の右側に固定する。ブロックの向こう側にも描かれる。
     */
    TEXT_DISPLAY,

    /**
     * 黒と白のコンクリートの Block Display を並べて QR コードを描く
     *
     * プレイヤーに乗せた Block Display を常にカメラへ向け、画面の右側に固定する。
     */
    BLOCK_DISPLAY,
}
