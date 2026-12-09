package org.snowblossom.android

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.protobuf.ByteString
import duckutil.ConfigMem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith
import snowblossom.client.PasswordCrypt
import snowblossom.client.Purse
import snowblossom.client.SeedUtil
import snowblossom.client.StubUtil
import snowblossom.client.WalletUtil
import snowblossom.lib.AddressUtil
import snowblossom.lib.ChainHash
import snowblossom.lib.DigestUtil
import snowblossom.lib.Globals
import snowblossom.lib.KeyUtil
import snowblossom.lib.NetworkParamsProd
import snowblossom.lib.NetworkParamsTestnet
import snowblossom.lib.SignatureUtil
import snowblossom.proto.SigSpec
import snowblossom.proto.WalletKeyPair
import java.io.File
import java.security.SecureRandom
import java.security.Security

/**
 * Runs directly on Android ART (emulator/device) to prove SnowBlossom's full
 * crypto stack (including PQC), seed derivation, scrypt, wallet persistence,
 * and live grpc+tls networking work without desktop-only dependencies.
 */
@RunWith(AndroidJUnit4::class)
class SnowBlossomArtIntegrationTest {

    companion object {
        private const val TAG = "SnowBlossomArtTest"

        @JvmStatic
        @BeforeClass
        fun setUpRuntime() {
            SnowBlossomRuntime.init()
        }
    }

    @Test
    fun testRealBouncyCastleProviderInstalled() {
        val provider = Security.getProvider(Globals.getCryptoProviderName())
        assertNotNull("BC provider must be registered", provider)
        Log.i(TAG, "BC provider class=${provider.javaClass.name} info=${provider.info}")
        assertEquals(
            "org.bouncycastle.jce.provider.BouncyCastleProvider",
            provider.javaClass.name,
        )
        assertTrue(
            "Expected BC 1.80+, got: ${provider.info}",
            provider.info.contains("1.80"),
        )
    }

    @Test
    fun testSkeinDigests() {
        val input = ByteString.copyFromUtf8("snowblossom-skein-android")
        val blockHash = DigestUtil.hash(input)
        assertEquals(Globals.BLOCKCHAIN_HASH_LEN, blockHash.size())

        val addrDigest = DigestUtil.getMDAddressSpec().digest(input.toByteArray())
        assertEquals(Globals.ADDRESS_SPEC_HASH_LEN, addrDigest.size)
    }

    @Test
    fun testStandardEcdsaCompressed() {
        verifyKeyPair("ECDSA-secp256k1-compressed") { KeyUtil.generateWalletStandardECKey() }
    }

    @Test
    fun testDstu4145() {
        verifyKeyPair("DSTU4145-curve9") { KeyUtil.generateWalletDSTU4145Key(9) }
    }

    @Test
    fun testPqcFalcon512() {
        verifyKeyPair("PQC-Falcon-512") { KeyUtil.generateWalletFalconKey() }
    }

    @Test
    fun testPqcDilithium5() {
        verifyKeyPair("PQC-Dilithium5") { KeyUtil.generateWalletDilithiumKey() }
    }

    @Test
    fun testPqcSphincsPlusHaraka128s() {
        verifyKeyPair("PQC-SPHINCS+-haraka128s") { KeyUtil.generateWalletSphincsPlusKey() }
    }

    @Test
    fun testSeedUtilBip39AndBip32() {
        val params = NetworkParamsProd()
        val seed = SeedUtil.generateSeed(12)
        SeedUtil.checkSeed(seed)

        val xpub = SeedUtil.getSeedXpub(params, seed, "", 0)
        assertTrue("Expected xpub prefix, got $xpub", xpub.startsWith("xpub"))

        val addrSpecFromXpub = SeedUtil.getAddressSpec(params, xpub, 0, 0)
        val keyPair = SeedUtil.getKey(params, seed, "", 0, 0, 0)
        val addrSpecFromKey = AddressUtil.getSimpleSpecForKey(keyPair)
        assertEquals(
            AddressUtil.getHashForSpec(addrSpecFromXpub),
            AddressUtil.getHashForSpec(addrSpecFromKey),
        )

        val payload = ByteString.copyFrom(ByteArray(32) { it.toByte() })
        val sig = SignatureUtil.sign(keyPair, payload)
        assertTrue(SignatureUtil.checkSignature(addrSpecFromKey.getSigSpecs(0), payload, sig))
    }

    @Test
    fun testPasswordCryptScrypt() {
        val secret = ByteString.copyFromUtf8("super-secret-wallet-payload")
        val encrypted = PasswordCrypt.encrypt(secret, "test-passphrase-123", "scrypt")
        val decrypted = PasswordCrypt.decrypt(encrypted, "test-passphrase-123")
        assertEquals(secret, decrypted)
    }

    @Test
    fun testPurseWalletPersistenceInAppFilesDir() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val walletDir = File(ctx.filesDir, "test_wallet_${System.currentTimeMillis()}")
        try {
            val params = NetworkParamsTestnet()
            val config = ConfigMem(
                mapOf(
                    "wallet_path" to walletDir.absolutePath,
                    "network" to params.networkName,
                    "key_mode" to WalletUtil.MODE_PQC_LITE,
                    "key_count" to "1",
                )
            )
            val purse1 = Purse(null, walletDir, config, params)
            val addr1 = purse1.getUnusedAddress(false, false)
            assertNotNull(addr1)

            val purse2 = Purse(null, walletDir, config, params)
            assertEquals(purse1.db.addressesCount, purse2.db.addressesCount)
            assertEquals(addr1, purse2.getUnusedAddress(false, false))
        } finally {
            walletDir.deleteRecursively()
        }
    }

    @Test
    fun testLiveGrpcTlsNodeStatus() {
        val params = NetworkParamsProd()
        val tlsUris = params.seedUris.filter { it.startsWith("grpc+tls://") }
        assertTrue("Expected grpc+tls seed URIs", tlsUris.isNotEmpty())

        val mon = StubUtil.findFastestChannelMonitor(tlsUris, params)
        try {
            val status = mon.nodeStatus
            assertNotNull("Expected NodeStatus from ${mon.uri}", status)
            val height = status.headSummary.header.blockHeight
            Log.i(
                TAG,
                "LIVE grpc+tls SUCCESS: uri=${mon.uri} version=${status.nodeVersion} height=$height",
            )
            assertTrue("Expected positive block height, got $height", height > 0)
        } finally {
            mon.managedChannel.shutdownNow()
        }
    }

    private fun verifyKeyPair(label: String, generator: () -> WalletKeyPair) {
        val tGenStart = System.nanoTime()
        val wkp = generator()
        val genMs = (System.nanoTime() - tGenStart) / 1e6

        val hashBytes = ByteArray(Globals.BLOCKCHAIN_HASH_LEN)
        SecureRandom().nextBytes(hashBytes)
        val hash = ChainHash(hashBytes)

        val tSignStart = System.nanoTime()
        val sig = SignatureUtil.sign(wkp, hash)
        val signMs = (System.nanoTime() - tSignStart) / 1e6

        val sigSpec = SigSpec.newBuilder()
            .setSignatureType(wkp.signatureType)
            .setPublicKey(wkp.publicKey)
            .build()

        val tVerifyStart = System.nanoTime()
        val valid = SignatureUtil.checkSignature(sigSpec, hash.bytes, sig)
        val verifyMs = (System.nanoTime() - tVerifyStart) / 1e6

        Log.i(
            TAG,
            String.format(
                "ART_BENCH %s: pub=%dB sig=%dB keygen=%.1fms sign=%.1fms verify=%.1fms",
                label,
                wkp.publicKey.size(),
                sig.size(),
                genMs,
                signMs,
                verifyMs,
            )
        )
        assertTrue("Signature verification failed for $label", valid)
    }
}
