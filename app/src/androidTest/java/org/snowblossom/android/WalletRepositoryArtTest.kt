package org.snowblossom.android

import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith
import org.snowblossom.android.data.NodeConnectionState
import org.snowblossom.android.data.NodeManager
import org.snowblossom.android.data.NodeSelectionConfig
import org.snowblossom.android.data.QrCodeUtil
import org.snowblossom.android.data.SnowNetwork
import org.snowblossom.android.data.WalletCreationMode
import org.snowblossom.android.data.WalletRepository
import java.io.File

@RunWith(AndroidJUnit4::class)
class WalletRepositoryArtTest {

    companion object {
        @JvmStatic
        @BeforeClass
        fun setUpRuntime() {
            SnowBlossomRuntime.init()
        }
    }

    private lateinit var tempSyncedDir: File
    private lateinit var tempNoBackupDir: File
    private lateinit var nodeManager: NodeManager
    private lateinit var repository: WalletRepository

    @Before
    fun setUp() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        SnowBlossomRuntime.init(ctx)
        val suffix = System.currentTimeMillis()
        tempSyncedDir = File(ctx.filesDir, "repo_test_synced_$suffix")
        tempNoBackupDir = File(ctx.noBackupFilesDir, "repo_test_nobackup_$suffix")
        tempSyncedDir.mkdirs()
        tempNoBackupDir.mkdirs()
        nodeManager = NodeManager()
        repository = WalletRepository(tempSyncedDir, tempNoBackupDir, nodeManager)
    }

    @After
    fun tearDown() {
        nodeManager.shutdown()
        tempSyncedDir.deleteRecursively()
        tempNoBackupDir.deleteRecursively()
    }

    @Test
    fun testCreateReloadAndDetailsForSeedAndWatchOnlyAndPqc() = runBlocking {
        val params = SnowNetwork.TESTNET.createParams()

        // 1. Seed wallet
        val seedRes = repository.createWallet("seed-wallet", WalletCreationMode.SEED, params)
        assertNotNull(seedRes.generatedSeed)
        assertNotNull(seedRes.xpub)
        assertTrue(seedRes.xpub!!.startsWith("xpub"))

        // 2. Import same seed into a second wallet
        repository.createWallet(
            rawName = "imported-seed",
            mode = WalletCreationMode.IMPORT_SEED,
            params = params,
            importSeedInput = seedRes.generatedSeed!!,
        )

        // 3. Watch-only xpub wallet
        repository.createWallet(
            rawName = "watch-wallet",
            mode = WalletCreationMode.IMPORT_XPUB,
            params = params,
            importXpubInput = seedRes.xpub!!,
        )

        // 4. PQC Lite (Falcon-512) wallet
        repository.createWallet("falcon-wallet", WalletCreationMode.PQC_LITE, params)

        // 5. PQC1 (ECDSA + DSTU4145 + SPHINCS+ + Dilithium5) wallet
        repository.createWallet("pqc1-wallet", WalletCreationMode.PQC1, params)

        // Clear cache and reload fresh from disk
        repository.clearCache()
        val summaries = repository.refreshWallets(params, maintainKeys = false, queryNode = false)
        assertEquals(5, summaries.size)

        val watchSummary = summaries.first { it.name == "watch-wallet" }
        assertTrue(watchSummary.isWatchOnly)
        assertTrue(watchSummary.freshAddress.startsWith(params.addressPrefix + ":"))

        val seedDetails = repository.getWalletDetails("seed-wallet", params)
        assertEquals(0, seedDetails.missingKeys)
        assertEquals(1, seedDetails.seeds.size)

        val pqcDetails = repository.getWalletDetails("pqc1-wallet", params)
        assertTrue(pqcDetails.missingKeys > 0)
        assertEquals("pqc1", pqcDetails.keyMode)

        // Verify receive address + QR bitmap generation
        val receiveAddr = repository.getReceiveAddress("falcon-wallet", params, forceFresh = false)
        assertTrue(receiveAddr.startsWith(params.addressPrefix + ":"))
        val bmp = QrCodeUtil.generateQrBitmap(receiveAddr, 256)
        assertEquals(256, bmp.width)
        assertEquals(256, bmp.height)
        var hasBlack = false
        var hasWhite = false
        for (y in 0 until bmp.height step 4) {
            for (x in 0 until bmp.width step 4) {
                val p = bmp.getPixel(x, y)
                if (p == Color.BLACK) hasBlack = true
                if (p == Color.WHITE) hasWhite = true
            }
        }
        assertTrue("QR bitmap should contain black modules", hasBlack)
        assertTrue("QR bitmap should contain white modules", hasWhite)

        // Verify deleteWallet removes it cleanly
        repository.deleteWallet("pqc1-wallet", params)
        assertFalse(repository.listWalletNames(params).contains("pqc1-wallet"))
    }

    @Test
    fun testRandomWalletNameFormat() {
        val name = repository.generateRandomWalletName()
        assertTrue("Expected hyphenated random name, got $name", name.contains("-"))
        assertTrue(name.length >= 5)
    }

    @Test
    fun testNodeManagerLiveMainnetConnect() = runBlocking {
        val params = SnowNetwork.MAINNET.createParams()
        val state = nodeManager.connect(params, NodeSelectionConfig(useSeed = true))
        assertTrue("Expected Connected state, got $state", state is NodeConnectionState.Connected)
        val connected = state as NodeConnectionState.Connected
        assertTrue(connected.uri.startsWith("grpc+tls://"))
        assertTrue(connected.blockHeight > 0)
    }
}
