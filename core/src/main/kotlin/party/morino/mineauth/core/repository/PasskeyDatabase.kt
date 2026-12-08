package party.morino.mineauth.core.repository

import arrow.core.Either
import java.sql.SQLException

/**
 * データベース操作の失敗だけを PasskeyError に変換する
 * それ以外の例外（コルーチンのキャンセルを含む）はそのまま送出する
 *
 * @param block データベース操作
 * @return 操作の結果、またはエラー
 */
internal inline fun <T> catchingPasskeyError(block: () -> T): Either<PasskeyError, T> =
    Either.catchOrThrow<SQLException, T>(block)
        .mapLeft { PasskeyError.DatabaseError(it.message ?: "Unknown error") }
