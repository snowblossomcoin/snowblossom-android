package org.snowblossom.android.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.util.Base64

class SnowFormatUtilTest {

    @Test
    fun parseSnowToFlakes_handlesExactDecimalsWithoutFloatDrift() {
        assertEquals(290_000L, SnowFormatUtil.parseSnowToFlakes("0.29"))
        assertEquals(1_000_000L, SnowFormatUtil.parseSnowToFlakes("1"))
        assertEquals(1_000_001L, SnowFormatUtil.parseSnowToFlakes("1.000001"))
        assertEquals(1L, SnowFormatUtil.parseSnowToFlakes("0.000001"))
        assertEquals(123_456_789_000L, SnowFormatUtil.parseSnowToFlakes("123456.789"))
    }

    @Test
    fun parseSnowToFlakes_rejectsInvalidAmounts() {
        assertThrows(IllegalArgumentException::class.java) { SnowFormatUtil.parseSnowToFlakes("") }
        assertThrows(IllegalArgumentException::class.java) { SnowFormatUtil.parseSnowToFlakes("0") }
        assertThrows(IllegalArgumentException::class.java) { SnowFormatUtil.parseSnowToFlakes("-1.5") }
        assertThrows(IllegalArgumentException::class.java) { SnowFormatUtil.parseSnowToFlakes("0.0000001") }
        assertThrows(IllegalArgumentException::class.java) { SnowFormatUtil.parseSnowToFlakes("not-a-number") }
        assertThrows(IllegalArgumentException::class.java) { SnowFormatUtil.parseSnowToFlakes("99999999") }
    }

    @Test
    fun formatFlakes_formatsToSixDecimals() {
        assertEquals("0.000000", SnowFormatUtil.formatFlakes(0L))
        assertEquals("1.000000", SnowFormatUtil.formatFlakes(1_000_000L))
        assertEquals("0.290000", SnowFormatUtil.formatFlakes(290_000L))
        assertEquals("42.000005", SnowFormatUtil.formatFlakes(42_000_005L))
    }

    @Test
    fun convertExtra_handlesUtf8Base64AndMaxLength() {
        assertEquals(0, SnowFormatUtil.convertExtra("").size())
        assertEquals("hello grandma", SnowFormatUtil.convertExtra("hello grandma").toStringUtf8())

        val raw = byteArrayOf(0x01, 0x02, 0x7f, 0x42)
        val b64 = "base64:" + Base64.getEncoder().encodeToString(raw)
        assertArrayEquals(raw, SnowFormatUtil.convertExtra(b64).toByteArray())

        // Invalid base64 falls back to literal UTF-8 (matching IceLeaf SendPanel)
        val invalidB64 = "base64:!!!not-valid!!!"
        assertEquals(invalidB64, SnowFormatUtil.convertExtra(invalidB64).toStringUtf8())

        assertThrows(IllegalArgumentException::class.java) {
            SnowFormatUtil.convertExtra("x".repeat(101))
        }
    }

    @Test
    fun parseScannedAddress_handlesPlainAndUriFormats() {
        val plain = SnowFormatUtil.parseScannedAddress("  snow:abc123def456  ")
        assertEquals("snow:abc123def456", plain.first)
        assertNull(plain.second)

        val uri = SnowFormatUtil.parseScannedAddress("snowblossom:snow:abc123def456?amount=12.5")
        assertEquals("snow:abc123def456", uri.first)
        assertEquals("12.5", uri.second)
    }

    @Test
    fun validateWalletName_rejectsTraversalAndEmpty() {
        assertEquals("my-wallet", SnowFormatUtil.validateWalletName("  my-wallet  "))
        assertThrows(IllegalArgumentException::class.java) { SnowFormatUtil.validateWalletName("   ") }
        assertThrows(IllegalArgumentException::class.java) { SnowFormatUtil.validateWalletName("../evil") }
        assertThrows(IllegalArgumentException::class.java) { SnowFormatUtil.validateWalletName("a/b") }
        assertThrows(IllegalArgumentException::class.java) { SnowFormatUtil.validateWalletName("..") }
    }
}
