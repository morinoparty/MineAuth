package party.morino.mineauth.core.qr

/**
 * 描画中の QR コード
 */
fun interface QrRenderSession {
    /**
     * 表示を消す。2 回目以降の呼び出しは何もしない実装にすること
     */
    fun hide()
}
