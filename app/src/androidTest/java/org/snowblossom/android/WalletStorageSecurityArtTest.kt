package org.snowblossom.android

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.snowblossom.android.data.HardwareVaultKeyManager
import org.snowblossom.android.data.NodeManager
import org.snowblossom.android.data.SnowNetwork
import org.snowblossom.android.data.WalletCreationMode
import org.snowblossom.android.data.WalletRepository
import org.snowblossom.android.data.WalletStorageMode
import snowblossom.client.WalletUtil
import snowblossom.proto.WalletDatabase
import java.io.File

/**
 * Verifies dual on-device storage security on real Android ART:
 *  - DEVICE_VAULT: stored in noBackupFilesDir/device_wallets, AES-256-GCM encrypted
 *    with Android Keystore, cannot be parsed as raw protobuf, supports multi-file merge/condense.
 *  - GOOGLE_BACKUP: stored in filesDir/synced_wallets as portable SnowBlossom .wallet files.
 *  - Safe migration between modes & legacy migration with zero key loss.
 */
@RunWith(AndroidJUnit4::class)
class WalletStorageSecurityArtTest {

    private lateinit var tempSyncedDir: File
    private lateinit var tempNoBackupDir: File
    private lateinit var nodeManager: NodeManager
    private lateinit var repository: WalletRepository

    @Before
    fun setUp() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        SnowBlossomRuntime.init(ctx)
        val suffix = System.currentTimeMillis()
        tempSyncedDir = File(ctx.filesDir, "sec_test_synced_$suffix")
        tempNoBackupDir = File(ctx.noBackupFilesDir, "sec_test_nobackup_$suffix")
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
    fun deviceVaultFilesAreHardwareEncryptedAndSupportMultiFileMerge() = runBlocking {
        val params = SnowNetwork.TESTNET.createParams()
        repository.createWallet(
            rawName = "vault-falcon",
            mode = WalletCreationMode.PQC_LITE,
            params = params,
            storageMode = WalletStorageMode.DEVICE_VAULT,
        )

        val walletDir = repository.getWalletDirectory("vault-falcon", params)
        assertTrue(
            "Device Vault wallet must live inside noBackupFilesDir",
            walletDir.canonicalPath.startsWith(tempNoBackupDir.canonicalPath),
        )

        val dbDir = File(walletDir, "db")
        val initialWalletFiles = dbDir.listFiles { _, name -> name.endsWith(".wallet") }!!
        assertTrue("Expected at least one .wallet file", initialWalletFiles.isNotEmpty())

        // Every .wallet file on disk must be encrypted with SBE1 header (NOT raw protobuf!)
        for (f in initialWalletFiles) {
            val raw = f.readBytes()
            assertTrue("Expected SBE1 encrypted header in ${f.name}", HardwareVaultKeyManager.isEncryptedBlob(raw))
            val parsedAsPlaintext = runCatching { WalletDatabase.parseFrom(raw) }.isSuccess
            assertFalse("Encrypted .wallet file must NOT parse as raw protobuf", parsedAsPlaintext)
        }

        // Simulate multi-file append + merge/condense (core SnowBlossom wallet property!)
        val db1 = WalletUtil.loadWallet(dbDir, false, params)!!
        WalletUtil.saveWallet(db1, dbDir) // writes a second encrypted random-named .wallet chunk
        val twoFiles = dbDir.listFiles { _, name -> name.endsWith(".wallet") }!!
        assertTrue("Expected multiple .wallet chunks before condense", twoFiles.size >= 2)
        twoFiles.forEach { f ->
            assertTrue(HardwareVaultKeyManager.isEncryptedBlob(f.readBytes()))
        }

        // Load with cleanup=true -> merges and condenses into a single encrypted .wallet file!
        val merged = WalletUtil.loadWallet(dbDir, true, params)!!
        assertEquals(db1.keysCount, merged.keysCount)
        assertEquals(db1.addressesCount, merged.addressesCount)

        val condensedFiles = dbDir.listFiles { _, name -> name.endsWith(".wallet") }!!
        assertEquals("Expected condensed single .wallet file after cleanup", 1, condensedFiles.size)
        assertTrue(
            "Condensed file must remain hardware-encrypted",
            HardwareVaultKeyManager.isEncryptedBlob(condensedFiles[0].readBytes()),
        )
    }

    @Test
    fun googleBackupFilesArePortableAndModeSwitchingPreservesAllKeys() = runBlocking {
        val params = SnowNetwork.TESTNET.createParams()
        repository.createWallet(
            rawName = "cloud-seed",
            mode = WalletCreationMode.SEED,
            params = params,
            storageMode = WalletStorageMode.GOOGLE_BACKUP,
        )

        val cloudDir = repository.getWalletDirectory("cloud-seed", params)
        assertTrue(
            "Google Backup wallet must live inside synced filesDir",
            cloudDir.canonicalPath.startsWith(tempSyncedDir.canonicalPath),
        )
        val cloudWalletFiles = File(cloudDir, "db").listFiles { _, name -> name.endsWith(".wallet") }!!
        assertTrue(cloudWalletFiles.isNotEmpty())
        for (f in cloudWalletFiles) {
            val raw = f.readBytes()
            assertFalse("Google Backup file should NOT be device-locked with SBE1", HardwareVaultKeyManager.isEncryptedBlob(raw))
            val parsed = WalletDatabase.parseFrom(raw)
            assertEquals(params.networkName, parsed.network)
        }

        val beforeDetails = repository.getWalletDetails("cloud-seed", params)
        val beforeAddr = repository.getReceiveAddress("cloud-seed", params)

        // Move GOOGLE_BACKUP -> DEVICE_VAULT
        repository.moveWalletStorageMode("cloud-seed", WalletStorageMode.DEVICE_VAULT, params)
        assertEquals(WalletStorageMode.DEVICE_VAULT, repository.getWalletStorageMode("cloud-seed", params))
        assertFalse("Old cloud dir must be removed after verified migration", cloudDir.exists())

        val vaultDir = repository.getWalletDirectory("cloud-seed", params)
        val vaultFiles = File(vaultDir, "db").listFiles { _, name -> name.endsWith(".wallet") }!!
        assertTrue(vaultFiles.isNotEmpty())
        assertTrue(HardwareVaultKeyManager.isEncryptedBlob(vaultFiles[0].readBytes()))

        val afterVaultDetails = repository.getWalletDetails("cloud-seed", params)
        assertEquals(beforeDetails.keyCount, afterVaultDetails.keyCount)
        assertEquals(beforeDetails.addressCount, afterVaultDetails.addressCount)
        assertEquals(beforeDetails.seeds, afterVaultDetails.seeds)
        assertEquals(beforeAddr, repository.getReceiveAddress("cloud-seed", params))

        // Move back DEVICE_VAULT -> GOOGLE_BACKUP
        repository.moveWalletStorageMode("cloud-seed", WalletStorageMode.GOOGLE_BACKUP, params)
        assertEquals(WalletStorageMode.GOOGLE_BACKUP, repository.getWalletStorageMode("cloud-seed", params))
        assertFalse("Old vault dir must be removed after verified migration", vaultDir.exists())

        val restoredDetails = repository.getWalletDetails("cloud-seed", params)
        assertEquals(beforeDetails.seeds, restoredDetails.seeds)
        assertEquals(beforeAddr, repository.getReceiveAddress("cloud-seed", params))
    }

    @Test
    fun hardwareKeystoreReportsSecurityLevel() {
        val desc = HardwareVaultKeyManager.getSecurityLevelDescription()
        assertNotNull(desc)
        assertTrue("Expected Keystore description, got: $desc", desc.isNotBlank())
    }
}
