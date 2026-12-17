package party.morino.mineauth.core.qr

/**
 * 文字列を QR コードにできなかった理由
 */
sealed interface QrEncodeError {
    /** 空の文字列は QR コードにしない */
    data object Empty : QrEncodeError

    /** 選んだ誤り訂正レベルの最大の QR コード（バージョン 40）にも入らない */
    data object TooLong : QrEncodeError
}
