package io.github.sumirenokai.vesqen.premium

import java.security.MessageDigest

internal object PurchaseCode {
    private const val Alphabet = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"

    fun normalize(input: String): String? {
        val compact = buildString(16) {
            for (character in input) {
                if (character == ' ' || character == '-') continue
                if (character !in 'A'..'Z' && character !in 'a'..'z' && character !in '0'..'9') return null
                val digit = when (val upper = character.uppercaseChar()) {
                    'O' -> '0'
                    'I', 'L' -> '1'
                    else -> upper
                }
                if (digit !in Alphabet || length == 16) return null
                append(digit)
            }
        }
        if (compact.length != 16) return null
        val digest = MessageDigest.getInstance("SHA-256").digest(compact.substring(0, 14).toByteArray(Charsets.US_ASCII))
        val first = (digest[0].toInt() and 255)
        val second = (digest[1].toInt() and 255)
        return compact.takeIf {
            it[14] == Alphabet[first ushr 3] && it[15] == Alphabet[((first and 7) shl 2) or (second ushr 6)]
        }
    }

    fun display(code: String): String = code.chunked(4).joinToString("-")
}
