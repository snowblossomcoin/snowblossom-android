package org.snowblossom.android.data

import duckutil.ConfigCat
import duckutil.ConfigFile
import duckutil.ConfigMem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import snowblossom.client.HistoryUtil
import snowblossom.client.SeedUtil
import snowblossom.client.SeedWordList
import snowblossom.client.SnowBlossomClient
import snowblossom.client.TransactionFactory
import snowblossom.client.WalletUtil
import snowblossom.lib.AddressSpecHash
import snowblossom.lib.AddressUtil
import snowblossom.lib.ChainHash
import snowblossom.lib.NetworkParams
import snowblossom.lib.NonsenseWordList
import snowblossom.lib.TransactionUtil
import snowblossom.proto.BalanceInfo
import snowblossom.proto.TransactionOutput
import snowblossom.proto.WalletDatabase
import snowblossom.util.proto.TransactionFactoryConfig
import snowblossom.util.proto.TransactionFactoryResult
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.PrintStream
import java.util.TreeMap

enum class WalletCreationMode(
    val label: String,
    val description: String,
    val keyModeValue: String,
) {
    SEED(
        label = "HD Seed (secp256k1)",
        description = "Standard 12-word recoverable BIP39 wallet (Recommended)",
        keyModeValue = WalletUtil.MODE_SEED,
    ),
    PQC_LITE(
        label = "PQC Lite (Falcon-512)",
        description = "Fast post-quantum signatures (not seed-recoverable)",
        keyModeValue = WalletUtil.MODE_PQC_LITE,
    ),
    PQC1(
        label = "PQC1 (Hybrid Multi-Sig)",
        description = "secp256k1 + DSTU4145 + SPHINCS+ + Dilithium5 (~4-5s per sign)",
        keyModeValue = WalletUtil.MODE_PQC1,
    ),
    QHARD(
        label = "QHard (RSA-8192 Multi-Sig)",
        description = "secp256k1 + RSA-8192 + DSTU4145 (slow keygen on mobile)",
        keyModeValue = WalletUtil.MODE_QHARD,
    ),
    STANDARD(
        label = "Old Standard (secp256k1)",
        description = "Legacy non-HD random ECDSA keys",
        keyModeValue = WalletUtil.MODE_STANDARD,
    ),
    IMPORT_SEED(
        label = "Import Seed",
        description = "Restore an existing 12/18/24-word BIP39 seed phrase",
        keyModeValue = WalletUtil.MODE_SEED,
    ),
    IMPORT_XPUB(
        label = "Import xpub (Watch-Only)",
        description = "Monitor balances and receive without private keys",
        keyModeValue = WalletUtil.MODE_SEED,
    ),
}

data class WalletSummary(
    val name: String,
    val confirmedFlakes: Long,
    val unconfirmedFlakes: Long,
    val spendableFlakes: Long,
    val balancePrint: String,
    val freshAddress: String,
    val isWatchOnly: Boolean,
    val keyMode: String,
    val storageMode: WalletStorageMode,
    val addressCount: Int,
)

data class WalletSeedDetails(
    val name: String,
    val keyMode: String,
    val storageMode: WalletStorageMode,
    val isWatchOnly: Boolean,
    val addressCount: Int,
    val keyCount: Int,
    val seeds: Map<String, String>, // seedPhrase -> xpub
    val watchXpubs: List<String>,
    val missingKeys: Int,
)

data class WalletCreationResult(
    val name: String,
    val mode: WalletCreationMode,
    val storageMode: WalletStorageMode,
    val generatedSeed: String? = null,
    val xpub: String? = null,
)

data class AddressRow(
    val address: String,
    val used: Boolean,
    val confirmedFlakes: Long,
    val unconfirmedFlakes: Long,
    val spendableFlakes: Long,
    val balancePrint: String,
)

data class HistoryResult(
    val walletName: String,
    val lines: List<String>,
    val historyDisabledOnNode: Boolean,
)

data class PreparedTransaction(
    val walletName: String,
    val destination: String,
    val amountInput: String,
    val extraInput: String,
    val prettyDisplay: String,
    val txCount: Int,
    val factoryResult: TransactionFactoryResult,
)

data class BroadcastResult(
    val txHashes: List<String>,
    val details: String,
)

private data class WalletLocation(
    val name: String,
    val dir: File,
    val storageMode: WalletStorageMode,
)

class WalletRepository(
    private val syncedFilesDir: File,
    private val noBackupFilesDir: File,
    private val nodeManager: NodeManager,
) {
    companion object {
        const val DEVICE_VAULT_DIR_NAME = "device_wallets"
        const val GOOGLE_BACKUP_DIR_NAME = "synced_wallets"
        private const val LEGACY_WALLETS_DIR_NAME = "wallets"
    }

    private val clientCache = HashMap<String, SnowBlossomClient>()

    fun storageRootDir(storageMode: WalletStorageMode, params: NetworkParams): File = when (storageMode) {
        WalletStorageMode.DEVICE_VAULT ->
            File(File(noBackupFilesDir, DEVICE_VAULT_DIR_NAME), params.networkName)

        WalletStorageMode.GOOGLE_BACKUP ->
            File(File(syncedFilesDir, GOOGLE_BACKUP_DIR_NAME), params.networkName)
    }

    private fun legacyNetworkWalletsDir(params: NetworkParams): File =
        File(File(syncedFilesDir, LEGACY_WALLETS_DIR_NAME), params.networkName)

    private fun cacheKey(params: NetworkParams, name: String): String =
        "${params.networkName}::$name"

    fun clearCache() {
        synchronized(clientCache) {
            clientCache.clear()
        }
    }

    fun generateRandomWalletName(): String =
        "${NonsenseWordList.getNonsense(1)}-${SeedWordList.getNonsense(1)}"

    private fun isValidWalletDir(dir: File): Boolean {
        val conf = File(dir, "wallet.conf")
        val db = File(dir, "db")
        return dir.isDirectory && conf.isFile && db.isDirectory && (db.list()?.isNotEmpty() == true)
    }

    /**
     * Migrates any legacy wallets from `<filesDir>/wallets/<network>/` (created before
     * dual-storage support) into `<noBackupFilesDir>/device_wallets/<network>/`,
     * re-saving through WalletUtil so their .wallet files are hardware-encrypted.
     */
    private fun migrateLegacyWalletsIfPresent(params: NetworkParams) {
        val legacyRoot = legacyNetworkWalletsDir(params)
        if (!legacyRoot.exists() || !legacyRoot.isDirectory) return
        val vaultRoot = storageRootDir(WalletStorageMode.DEVICE_VAULT, params)

        legacyRoot.listFiles()?.forEach { oldDir ->
            if (!isValidWalletDir(oldDir)) return@forEach
            val name = oldDir.name
            val newDir = File(vaultRoot, name)
            if (newDir.exists()) return@forEach

            try {
                val oldDbDir = File(oldDir, "db")
                val oldConf = File(oldDir, "wallet.conf")
                val loadedDb = WalletUtil.loadWallet(oldDbDir, false, params) ?: return@forEach

                val newDbDir = File(newDir, "db")
                newDir.mkdirs()
                writeFileAtomically(File(newDir, "wallet.conf"), oldConf.readText())
                WalletUtil.saveWallet(loadedDb, newDbDir)

                // Verify new hardware-encrypted copy loads cleanly before removing old plaintext dir
                val verified = WalletUtil.loadWallet(newDbDir, false, params)
                if (verified != null && verified.addressesCount == loadedDb.addressesCount) {
                    oldDir.deleteRecursively()
                }
            } catch (_: Throwable) {
                // Keep legacy dir intact on any unexpected error so no keys are ever lost
            }
        }
    }

    private fun findAllWalletLocations(params: NetworkParams): List<WalletLocation> {
        migrateLegacyWalletsIfPresent(params)

        val found = LinkedHashMap<String, WalletLocation>()
        for (mode in WalletStorageMode.entries) {
            val root = storageRootDir(mode, params)
            if (!root.exists() || !root.isDirectory) continue
            root.listFiles()
                ?.filter { isValidWalletDir(it) }
                ?.sortedBy { it.name }
                ?.forEach { dir ->
                    if (!found.containsKey(dir.name)) {
                        found[dir.name] = WalletLocation(dir.name, dir, mode)
                    }
                }
        }
        return found.values.sortedBy { it.name }
    }

    private fun findWalletLocation(name: String, params: NetworkParams): WalletLocation {
        return findAllWalletLocations(params).firstOrNull { it.name == name }
            ?: throw IllegalArgumentException("Wallet '$name' not found")
    }

    fun listWalletNames(params: NetworkParams): List<String> =
        findAllWalletLocations(params).map { it.name }

    fun getWalletDirectory(name: String, params: NetworkParams): File =
        findWalletLocation(name, params).dir

    fun getWalletStorageMode(name: String, params: NetworkParams): WalletStorageMode =
        findWalletLocation(name, params).storageMode

    private fun readKeyMode(walletDir: File): String {
        val confFile = File(walletDir, "wallet.conf")
        if (!confFile.isFile) return "unknown"
        return confFile.readLines()
            .firstOrNull { it.trim().startsWith("key_mode=") }
            ?.substringAfter("=")
            ?.trim()
            ?: "seed"
    }

    private fun writeFileAtomically(target: File, content: String) {
        val parent = target.parentFile ?: throw IllegalStateException("Missing parent directory")
        parent.mkdirs()
        val tmp = File(parent, ".${target.name}.tmp")
        tmp.writeText(content)
        if (!tmp.renameTo(target)) {
            tmp.copyTo(target, overwrite = true)
            tmp.delete()
        }
    }

    @Throws(Exception::class)
    fun getOrLoadClient(name: String, params: NetworkParams): SnowBlossomClient {
        val key = cacheKey(params, name)
        synchronized(clientCache) {
            clientCache[key]?.let { return it }
        }

        val loc = findWalletLocation(name, params)
        val configFile = File(loc.dir, "wallet.conf")
        val dbDir = File(loc.dir, "db")

        val configMap = TreeMap<String, String>()
        configMap["wallet_path"] = dbDir.absolutePath
        configMap["network"] = params.networkName

        val conf = ConfigCat(ConfigMem(configMap), ConfigFile(configFile.absolutePath))
        val client = SnowBlossomClient(conf, null, nodeManager.stubHolder)

        synchronized(clientCache) {
            clientCache[key] = client
        }
        return client
    }

    suspend fun createWallet(
        rawName: String,
        mode: WalletCreationMode,
        params: NetworkParams,
        storageMode: WalletStorageMode = WalletStorageMode.DEVICE_VAULT,
        importSeedInput: String = "",
        importXpubInput: String = "",
    ): WalletCreationResult = withContext(Dispatchers.IO) {
        val name = SnowFormatUtil.validateWalletName(rawName)

        // Ensure unique name across BOTH storage roots
        for (m in WalletStorageMode.entries) {
            val candidate = File(storageRootDir(m, params), name)
            if (candidate.exists()) {
                throw IllegalArgumentException("Wallet '$name' already exists")
            }
        }

        val walletDir = File(storageRootDir(storageMode, params), name)

        var seedToImport: String? = null
        var xpubToImport: String? = null
        var generatedSeed: String? = null

        val configLines = mutableListOf("network=${params.networkName}")
        val configMap = TreeMap<String, String>()
        val dbDir = File(walletDir, "db")
        configMap["wallet_path"] = dbDir.absolutePath
        configMap["network"] = params.networkName

        when (mode) {
            WalletCreationMode.SEED -> {
                configLines += "key_mode=seed"
                configMap["key_mode"] = WalletUtil.MODE_SEED
                generatedSeed = SeedUtil.generateSeed(12)
                seedToImport = generatedSeed
            }

            WalletCreationMode.STANDARD -> {
                configLines += "key_mode=standard"
                configMap["key_mode"] = WalletUtil.MODE_STANDARD
            }

            WalletCreationMode.QHARD -> {
                configLines += "key_mode=qhard"
                configLines += "key_pool_size=1"
                configMap["key_mode"] = WalletUtil.MODE_QHARD
                configMap["key_count"] = "1"
                configMap["key_pool_size"] = "1"
            }

            WalletCreationMode.PQC1 -> {
                configLines += "key_mode=pqc1"
                configLines += "key_pool_size=2"
                configMap["key_mode"] = WalletUtil.MODE_PQC1
                configMap["key_count"] = "1"
                configMap["key_pool_size"] = "2"
            }

            WalletCreationMode.PQC_LITE -> {
                configLines += "key_mode=pqc_lite"
                configLines += "key_pool_size=2"
                configMap["key_mode"] = WalletUtil.MODE_PQC_LITE
                configMap["key_count"] = "1"
                configMap["key_pool_size"] = "2"
            }

            WalletCreationMode.IMPORT_SEED -> {
                val cleanedSeed = importSeedInput.trim().replace(Regex("\\s+"), " ")
                require(cleanedSeed.isNotEmpty()) { "Seed phrase cannot be empty" }
                SeedUtil.checkSeed(cleanedSeed)
                configLines += "key_mode=seed"
                configMap["key_mode"] = WalletUtil.MODE_SEED
                seedToImport = cleanedSeed
            }

            WalletCreationMode.IMPORT_XPUB -> {
                val cleanedXpub = importXpubInput.trim()
                require(cleanedXpub.isNotEmpty()) { "xpub cannot be empty" }
                configLines += "key_mode=seed"
                configLines += "watch_only=true"
                configMap["key_mode"] = WalletUtil.MODE_SEED
                configMap["watch_only"] = "true"
                xpubToImport = cleanedXpub
            }
        }

        val db: WalletDatabase = if (xpubToImport == null) {
            WalletUtil.makeNewDatabase(ConfigMem(configMap), params, seedToImport)
        } else {
            WalletUtil.importXpub(params, xpubToImport)
        }

        if (!walletDir.mkdirs()) {
            throw IllegalStateException("Unable to create wallet directory: ${walletDir.absolutePath}")
        }

        try {
            writeFileAtomically(File(walletDir, "wallet.conf"), configLines.joinToString("\n") + "\n")
            WalletUtil.saveWallet(db, dbDir)

            if (mode == WalletCreationMode.SEED ||
                mode == WalletCreationMode.IMPORT_SEED ||
                mode == WalletCreationMode.IMPORT_XPUB
            ) {
                WalletUtil.fillKeyPool(db, dbDir, ConfigMem(configMap), params)
            }
        } catch (t: Throwable) {
            walletDir.deleteRecursively()
            throw t
        }

        val xpub = when {
            generatedSeed != null -> SeedUtil.getSeedXpub(params, generatedSeed, "", 0)
            seedToImport != null -> SeedUtil.getSeedXpub(params, seedToImport, "", 0)
            else -> xpubToImport
        }

        WalletCreationResult(
            name = name,
            mode = mode,
            storageMode = storageMode,
            generatedSeed = generatedSeed,
            xpub = xpub,
        )
    }

    /**
     * Safely moves an existing wallet between DEVICE_VAULT and GOOGLE_BACKUP.
     * Writes and verifies the full merged WalletDatabase in the destination before
     * removing the source directory so no keys can be lost.
     */
    suspend fun moveWalletStorageMode(
        name: String,
        targetMode: WalletStorageMode,
        params: NetworkParams,
    ) = withContext(Dispatchers.IO) {
        val current = findWalletLocation(name, params)
        if (current.storageMode == targetMode) return@withContext

        val destDir = File(storageRootDir(targetMode, params), name)
        require(!destDir.exists()) { "Destination already exists for wallet '$name'" }

        val srcDbDir = File(current.dir, "db")
        val srcConf = File(current.dir, "wallet.conf")
        val mergedDb = WalletUtil.loadWallet(srcDbDir, false, params)
            ?: throw IllegalStateException("Unable to load wallet '$name' for migration")

        val destDbDir = File(destDir, "db")
        try {
            if (!destDir.mkdirs()) {
                throw IllegalStateException("Unable to create destination directory")
            }
            writeFileAtomically(File(destDir, "wallet.conf"), srcConf.readText())
            WalletUtil.saveWallet(mergedDb, destDbDir)

            // Verify destination loads back cleanly before touching source
            val verified = WalletUtil.loadWallet(destDbDir, false, params)
                ?: throw IllegalStateException("Verification failed after writing destination wallet")
            require(verified.keysCount == mergedDb.keysCount && verified.addressesCount == mergedDb.addressesCount) {
                "Verification mismatch after storage migration"
            }
        } catch (t: Throwable) {
            destDir.deleteRecursively()
            throw t
        }

        synchronized(clientCache) {
            clientCache.remove(cacheKey(params, name))
        }
        current.dir.deleteRecursively()
    }

    suspend fun deleteWallet(name: String, params: NetworkParams) = withContext(Dispatchers.IO) {
        synchronized(clientCache) {
            clientCache.remove(cacheKey(params, name))
        }
        for (mode in WalletStorageMode.entries) {
            val dir = File(storageRootDir(mode, params), name)
            if (dir.exists()) {
                dir.deleteRecursively()
            }
        }
    }

    suspend fun refreshWallets(
        params: NetworkParams,
        maintainKeys: Boolean,
        queryNode: Boolean,
    ): List<WalletSummary> = withContext(Dispatchers.IO) {
        val locations = findAllWalletLocations(params)
        locations.map { loc ->
            val keyMode = readKeyMode(loc.dir)
            val client = getOrLoadClient(loc.name, params)

            if (queryNode && maintainKeys && nodeManager.isConnected()) {
                client.maintainKeys()
            }

            val unusedHash: AddressSpecHash? = try {
                client.purse.getUnusedAddress(false, false)
            } catch (_: Throwable) {
                null
            }
            val freshAddress = unusedHash?.let {
                AddressUtil.getAddressString(params.addressPrefix, it)
            } ?: "(No addresses yet — sync with node)"

            val balanceInfo: BalanceInfo? = if (queryNode && nodeManager.isConnected()) {
                client.balance
            } else {
                null
            }

            WalletSummary(
                name = loc.name,
                confirmedFlakes = balanceInfo?.confirmed ?: 0L,
                unconfirmedFlakes = balanceInfo?.unconfirmed ?: 0L,
                spendableFlakes = balanceInfo?.spendable ?: 0L,
                balancePrint = if (balanceInfo != null) {
                    SnowBlossomClient.getBalanceInfoPrint(balanceInfo)
                } else {
                    "Offline"
                },
                freshAddress = freshAddress,
                isWatchOnly = client.purse.isWatchOnly,
                keyMode = keyMode,
                storageMode = loc.storageMode,
                addressCount = client.purse.db.addressesCount,
            )
        }
    }

    suspend fun getWalletDetails(name: String, params: NetworkParams): WalletSeedDetails =
        withContext(Dispatchers.IO) {
            val loc = findWalletLocation(name, params)
            val client = getOrLoadClient(name, params)
            val db = client.purse.db
            val report = WalletUtil.getSeedReport(db)

            WalletSeedDetails(
                name = name,
                keyMode = readKeyMode(loc.dir),
                storageMode = loc.storageMode,
                isWatchOnly = client.purse.isWatchOnly,
                addressCount = db.addressesCount,
                keyCount = db.keysCount,
                seeds = report.seeds.toMap(),
                watchXpubs = report.watch_xpubs.toList(),
                missingKeys = report.missing_keys,
            )
        }

    suspend fun getReceiveAddress(
        name: String,
        params: NetworkParams,
        forceFresh: Boolean = false,
    ): String = withContext(Dispatchers.IO) {
        val client = getOrLoadClient(name, params)
        val hash = client.purse.getUnusedAddress(forceFresh, forceFresh)
        hash.toAddressString(params)
    }

    suspend fun getAddresses(
        name: String,
        params: NetworkParams,
        queryBalances: Boolean,
    ): List<AddressRow> = withContext(Dispatchers.IO) {
        val client = getOrLoadClient(name, params)
        val db = client.purse.db
        val hashes = WalletUtil.getAddressesByAge(db, params)

        hashes.map { hash ->
            val addr = hash.toAddressString(params)
            val used = db.usedAddressesMap.containsKey(addr)
            val bi = if (queryBalances && nodeManager.isConnected()) {
                client.getBalance(hash)
            } else {
                null
            }
            AddressRow(
                address = addr,
                used = used,
                confirmedFlakes = bi?.confirmed ?: 0L,
                unconfirmedFlakes = bi?.unconfirmed ?: 0L,
                spendableFlakes = bi?.spendable ?: 0L,
                balancePrint = if (bi != null) {
                    SnowBlossomClient.getBalanceInfoPrint(bi)
                } else {
                    "Offline"
                },
            )
        }
    }

    suspend fun getHistory(name: String, params: NetworkParams): HistoryResult =
        withContext(Dispatchers.IO) {
            require(nodeManager.isConnected()) { "Connect to a node to view transaction history" }
            val client = getOrLoadClient(name, params)
            val db = client.purse.db

            val baos = ByteArrayOutputStream()
            PrintStream(baos).use { ps ->
                HistoryUtil.printHistory(ps, db, params, client)
            }
            val rawLines = baos.toString(Charsets.UTF_8.name())
                .lineSequence()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .toList()

            val disabledWarning = rawLines.any { it.contains("DOES NOT SUPPORT ADDRESS HISTORY") }
            HistoryResult(
                walletName = name,
                lines = rawLines,
                historyDisabledOnNode = disabledWarning,
            )
        }

    suspend fun prepareTransaction(
        walletName: String,
        destination: String,
        amountInput: String,
        extraInput: String,
        params: NetworkParams,
    ): PreparedTransaction = withContext(Dispatchers.IO) {
        require(nodeManager.isConnected()) { "Not connected to any SnowBlossom node" }
        val client = getOrLoadClient(walletName, params)
        require(!client.purse.isWatchOnly) { "Cannot send from a watch-only wallet" }

        val destTrimmed = destination.trim()
        require(destTrimmed.isNotEmpty()) { "Destination address is required" }
        val destHash = AddressSpecHash(destTrimmed, params)

        val configBuilder = TransactionFactoryConfig.newBuilder()
            .setSign(true)
            .setChangeFreshAddress(true)
            .setInputConfirmedThenPending(true)
            .setFeeUseEstimate(true)
            .setExtra(SnowFormatUtil.convertExtra(extraInput))

        val trimmedAmount = amountInput.trim()
        val outputValue = if (trimmedAmount.equals("all", ignoreCase = true)) {
            configBuilder.setSendAll(true)
            0L
        } else {
            SnowFormatUtil.parseSnowToFlakes(trimmedAmount)
        }

        configBuilder.addOutputs(
            TransactionOutput.newBuilder()
                .setValue(outputValue)
                .setRecipientSpecHash(destHash.bytes)
                .build()
        )

        val result: TransactionFactoryResult =
            TransactionFactory.createTransaction(configBuilder.build(), client.purse.db, client)

        val preview = buildString {
            for (tx in result.txsList) {
                append(TransactionUtil.prettyDisplayTx(tx, params))
                append("\n")
            }
        }.trim()

        PreparedTransaction(
            walletName = walletName,
            destination = destination,
            amountInput = amountInput,
            extraInput = extraInput,
            prettyDisplay = preview,
            txCount = result.txsCount,
            factoryResult = result,
        )
    }

    suspend fun broadcastTransaction(prepared: PreparedTransaction): BroadcastResult =
        withContext(Dispatchers.IO) {
            val stub = nodeManager.stubHolder.blockingStub
                ?: throw IllegalStateException("Not connected to any node")

            val hashes = mutableListOf<String>()
            val details = StringBuilder()
            for (tx in prepared.factoryResult.txsList) {
                val reply = stub.submitTransaction(tx)
                val txHash = ChainHash(tx.txHash).toString()
                hashes += txHash
                details.append(txHash).append("\n").append(reply.toString().trim()).append("\n\n")
            }
            BroadcastResult(
                txHashes = hashes,
                details = details.toString().trim(),
            )
        }
}
