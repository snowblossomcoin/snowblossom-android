package org.snowblossom.android.data

import com.google.protobuf.ByteString
import snowblossom.lib.Globals
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import java.util.Base64

object SnowFormatUtil {
    private val SNOW_DECIMALS = BigDecimal(Globals.SNOW_VALUE)

    /**
     * Parses a user-entered SNOW amount string into integer flakes without
     * floating-point rounding drift. Throws IllegalArgumentException on invalid input.
     */
    fun parseSnowToFlakes(raw: String): Long {
        val trimmed = raw.trim()
        require(trimmed.isNotEmpty()) { "Amount cannot be empty" }
        val bd = try {
            BigDecimal(trimmed)
        } catch (e: NumberFormatException) {
            throw IllegalArgumentException("Invalid amount: $raw", e)
        }
        require(bd > BigDecimal.ZERO) { "Amount must be greater than zero" }

        val flakesBd = bd.multiply(SNOW_DECIMALS)
        require(flakesBd.stripTrailingZeros().scale() <= 0) {
            "Amount has more than 6 decimal places (1 SNOW = 1,000,000 flakes)"
        }
        val flakes = try {
            flakesBd.longValueExact()
        } catch (e: ArithmeticException) {
            throw IllegalArgumentException("Amount is out of range", e)
        }
        require(flakes <= Globals.MAX_VALUE) { "Amount exceeds maximum supply" }
        return flakes
    }

    fun formatFlakes(flakes: Long): String {
        val df = DecimalFormat("0.000000")
        val bd = BigDecimal(flakes).divide(SNOW_DECIMALS, 6, RoundingMode.HALF_UP)
        return df.format(bd)
    }

    /**
     * Converts Send screen extra text into ByteString, matching IceLeaf's SendPanel.convertExtra:
     * strings starting with "base64:" are base64-decoded if valid, otherwise UTF-8 encoded.
     */
    fun convertExtra(extra: String): ByteString {
        if (extra.isEmpty()) return ByteString.EMPTY
        val bytes = if (extra.startsWith("base64:")) {
            try {
                Base64.getDecoder().decode(extra.substring(7).trim())
            } catch (_: IllegalArgumentException) {
                extra.toByteArray(Charsets.UTF_8)
            }
        } else {
            extra.toByteArray(Charsets.UTF_8)
        }
        require(bytes.size <= Globals.MAX_TX_EXTRA) {
            "Extra data is ${bytes.size} bytes (max ${Globals.MAX_TX_EXTRA} bytes)"
        }
        return ByteString.copyFrom(bytes)
    }

    /**
     * Extracts a SnowBlossom address from plain text or a URI like "snowblossom:snow:abc...?amount=1".
     */
    fun parseScannedAddress(raw: String): Pair<String, String?> {
        val trimmed = raw.trim()
        val withoutScheme = if (trimmed.startsWith("snowblossom:", ignoreCase = true)) {
            trimmed.substringAfter(":")
        } else {
            trimmed
        }
        val address = withoutScheme.substringBefore("?").trim()
        var amount: String? = null
        if (withoutScheme.contains("?")) {
            val query = withoutScheme.substringAfter("?")
            for (pair in query.split("&")) {
                val kv = pair.split("=", limit = 2)
                if (kv.size == 2 && kv[0].equals("amount", ignoreCase = true)) {
                    amount = kv[1].trim().ifEmpty { null }
                }
            }
        }
        return address to amount
    }

    fun validateWalletName(name: String): String {
        val trimmed = name.trim()
        require(trimmed.isNotEmpty()) { "Wallet name cannot be empty" }
        require(!trimmed.contains("/") && !trimmed.contains("\\") && trimmed != "." && trimmed != "..") {
            "Wallet name contains invalid path characters"
        }
        require(trimmed.length <= 64) { "Wallet name is too long (max 64 characters)" }
        return trimmed
    }
}
