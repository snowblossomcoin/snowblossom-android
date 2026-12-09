package org.snowblossom.android.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.protobuf.ByteString
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.snowblossom.android.data.AddressRow
import org.snowblossom.android.data.AppPreferences
import org.snowblossom.android.data.BroadcastResult
import org.snowblossom.android.data.HistoryResult
import org.snowblossom.android.data.NodeConnectionState
import org.snowblossom.android.data.NodeManager
import org.snowblossom.android.data.NodeSelectionConfig
import org.snowblossom.android.data.PreparedTransaction
import org.snowblossom.android.data.SnowFormatUtil
import org.snowblossom.android.data.SnowNetwork
import org.snowblossom.android.data.WalletCreationMode
import org.snowblossom.android.data.WalletCreationResult
import org.snowblossom.android.data.WalletRepository
import org.snowblossom.android.data.WalletSeedDetails
import org.snowblossom.android.data.WalletStorageMode
import org.snowblossom.android.data.WalletSummary
import snowblossom.lib.Globals
import snowblossom.lib.KeyUtil
import snowblossom.lib.NetworkParams
import snowblossom.lib.SignatureUtil
import snowblossom.proto.SigSpec
import java.security.Security

data class SendUiState(
    val destination: String = "",
    val amount: String = "",
    val extra: String = "",
    val isPreparing: Boolean = false,
    val prepared: PreparedTransaction? = null,
    val countdownProgress: Float = 0f, // 0f..1f
    val readyToBroadcast: Boolean = false,
    val isBroadcasting: Boolean = false,
    val broadcastResult: BroadcastResult? = null,
    val error: String? = null,
)

data class MainUiState(
    val network: SnowNetwork = SnowNetwork.MAINNET,
    val requireBiometricAuth: Boolean = true,
    val connectionState: NodeConnectionState = NodeConnectionState.Disconnected,
    val nodeConfig: NodeSelectionConfig = NodeSelectionConfig(),
    val wallets: List<WalletSummary> = emptyList(),
    val selectedWalletName: String? = null,
    val isRefreshingWallets: Boolean = false,
    val walletError: String? = null,
    val isCreatingWallet: Boolean = false,
    val createWalletError: String? = null,
    val lastCreatedWallet: WalletCreationResult? = null,
    val walletDetails: WalletSeedDetails? = null,
    val receiveAddress: String? = null,
    val isLoadingReceive: Boolean = false,
    val receiveError: String? = null,
    val send: SendUiState = SendUiState(),
    val addresses: List<AddressRow> = emptyList(),
    val isLoadingAddresses: Boolean = false,
    val addressesError: String? = null,
    val history: HistoryResult? = null,
    val isLoadingHistory: Boolean = false,
    val historyError: String? = null,
    val isRunningDiagnostic: Boolean = false,
    val diagnosticOutput: String? = null,
) {
    val selectedWallet: WalletSummary?
        get() = wallets.firstOrNull { it.name == selectedWalletName } ?: wallets.firstOrNull()
}

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val prefs = AppPreferences(application)
    private val nodeManager = NodeManager()
    private val repository = WalletRepository(
        syncedFilesDir = application.filesDir,
        noBackupFilesDir = application.noBackupFilesDir,
        nodeManager = nodeManager,
    )

    private var activeParams: NetworkParams = prefs.network.createParams()
    private var sendCountdownJob: Job? = null

    private val _uiState = MutableStateFlow(
        MainUiState(
            network = prefs.network,
            requireBiometricAuth = prefs.requireBiometricAuth,
            nodeConfig = prefs.getNodeSelection(prefs.network),
            selectedWalletName = prefs.getSelectedWallet(prefs.network),
        )
    )
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            nodeManager.state.collect { conn ->
                _uiState.update { it.copy(connectionState = conn) }
            }
        }
        // Load local wallets immediately so UI is usable even before network connects
        refreshWallets(maintainKeys = false, queryNode = false)
        // Connect to node and then perform full sync
        reconnectAndSync()
    }

    fun generateRandomWalletName(): String = repository.generateRandomWalletName()

    fun switchNetwork(newNetwork: SnowNetwork) {
        if (newNetwork == _uiState.value.network) return
        sendCountdownJob?.cancel()
        prefs.network = newNetwork
        activeParams = newNetwork.createParams()
        repository.clearCache()

        _uiState.update {
            MainUiState(
                network = newNetwork,
                requireBiometricAuth = prefs.requireBiometricAuth,
                nodeConfig = prefs.getNodeSelection(newNetwork),
                selectedWalletName = prefs.getSelectedWallet(newNetwork),
            )
        }
        refreshWallets(maintainKeys = false, queryNode = false)
        reconnectAndSync()
    }

    fun updateNodeConfig(config: NodeSelectionConfig, reconnectNow: Boolean = true) {
        val net = _uiState.value.network
        prefs.saveNodeSelection(net, config)
        _uiState.update { it.copy(nodeConfig = config) }
        if (reconnectNow) {
            reconnectAndSync()
        }
    }

    fun reconnectAndSync() {
        viewModelScope.launch {
            val net = _uiState.value.network
            val params = activeParams
            val config = _uiState.value.nodeConfig
            val conn = nodeManager.connect(params, config)
            if (conn is NodeConnectionState.Connected && _uiState.value.network == net) {
                refreshWallets(maintainKeys = true, queryNode = true)
            }
        }
    }

    fun refreshWallets(maintainKeys: Boolean = true, queryNode: Boolean = true) {
        viewModelScope.launch {
            _uiState.update { it.copy(isRefreshingWallets = true, walletError = null) }
            try {
                val list = repository.refreshWallets(
                    params = activeParams,
                    maintainKeys = maintainKeys,
                    queryNode = queryNode,
                )
                val currentSelected = _uiState.value.selectedWalletName
                val effectiveSelected = when {
                    currentSelected != null && list.any { it.name == currentSelected } -> currentSelected
                    list.isNotEmpty() -> list.first().name
                    else -> null
                }
                prefs.setSelectedWallet(_uiState.value.network, effectiveSelected)
                _uiState.update {
                    it.copy(
                        wallets = list,
                        selectedWalletName = effectiveSelected,
                        isRefreshingWallets = false,
                        receiveAddress = list.firstOrNull { w -> w.name == effectiveSelected }?.freshAddress,
                    )
                }
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isRefreshingWallets = false,
                        walletError = t.message ?: t.toString(),
                    )
                }
            }
        }
    }

    fun selectWallet(name: String) {
        if (name == _uiState.value.selectedWalletName) return
        prefs.setSelectedWallet(_uiState.value.network, name)
        resetPreparedSend()
        val matching = _uiState.value.wallets.firstOrNull { it.name == name }
        _uiState.update {
            it.copy(
                selectedWalletName = name,
                receiveAddress = matching?.freshAddress,
                addresses = emptyList(),
                history = null,
                addressesError = null,
                historyError = null,
            )
        }
    }

    fun setRequireBiometricAuth(enabled: Boolean) {
        prefs.requireBiometricAuth = enabled
        _uiState.update { it.copy(requireBiometricAuth = enabled) }
    }

    fun createWallet(
        name: String,
        mode: WalletCreationMode,
        storageMode: WalletStorageMode = WalletStorageMode.DEVICE_VAULT,
        importSeed: String = "",
        importXpub: String = "",
        onSuccess: () -> Unit = {},
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(isCreatingWallet = true, createWalletError = null) }
            try {
                val result = repository.createWallet(
                    rawName = name,
                    mode = mode,
                    params = activeParams,
                    storageMode = storageMode,
                    importSeedInput = importSeed,
                    importXpubInput = importXpub,
                )
                prefs.setSelectedWallet(_uiState.value.network, result.name)
                _uiState.update {
                    it.copy(
                        isCreatingWallet = false,
                        selectedWalletName = result.name,
                        lastCreatedWallet = result,
                    )
                }
                onSuccess()
                refreshWallets(maintainKeys = true, queryNode = nodeManager.isConnected())
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isCreatingWallet = false,
                        createWalletError = t.message ?: t.toString(),
                    )
                }
            }
        }
    }

    fun moveWalletStorageMode(name: String, targetMode: WalletStorageMode) {
        viewModelScope.launch {
            try {
                repository.moveWalletStorageMode(name, targetMode, activeParams)
                refreshWallets(maintainKeys = false, queryNode = nodeManager.isConnected())
                // Refresh open details dialog if viewing this wallet
                if (_uiState.value.walletDetails?.name == name) {
                    val details = repository.getWalletDetails(name, activeParams)
                    _uiState.update { it.copy(walletDetails = details) }
                }
            } catch (t: Throwable) {
                _uiState.update { it.copy(walletError = t.message ?: t.toString()) }
            }
        }
    }

    fun clearCreateWalletError() {
        _uiState.update { it.copy(createWalletError = null) }
    }

    fun dismissLastCreatedWallet() {
        _uiState.update { it.copy(lastCreatedWallet = null) }
    }

    fun loadWalletDetails(name: String) {
        viewModelScope.launch {
            try {
                val details = repository.getWalletDetails(name, activeParams)
                _uiState.update { it.copy(walletDetails = details) }
            } catch (t: Throwable) {
                _uiState.update { it.copy(walletError = t.message ?: t.toString()) }
            }
        }
    }

    fun dismissWalletDetails() {
        _uiState.update { it.copy(walletDetails = null) }
    }

    fun deleteWallet(name: String) {
        viewModelScope.launch {
            try {
                repository.deleteWallet(name, activeParams)
                refreshWallets(maintainKeys = false, queryNode = nodeManager.isConnected())
            } catch (t: Throwable) {
                _uiState.update { it.copy(walletError = t.message ?: t.toString()) }
            }
        }
    }

    fun loadReceiveAddress(forceFresh: Boolean = false) {
        val walletName = _uiState.value.selectedWallet?.name ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingReceive = true, receiveError = null) }
            try {
                val addr = repository.getReceiveAddress(walletName, activeParams, forceFresh)
                _uiState.update {
                    it.copy(
                        receiveAddress = addr,
                        isLoadingReceive = false,
                    )
                }
                if (forceFresh) {
                    refreshWallets(maintainKeys = false, queryNode = false)
                }
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isLoadingReceive = false,
                        receiveError = t.message ?: t.toString(),
                    )
                }
            }
        }
    }

    // --- Send flow (mirrors IceLeaf's 2-step 6-second review delay) ---

    fun onSendDestinationChange(value: String) {
        resetPreparedSend()
        _uiState.update { it.copy(send = it.send.copy(destination = value, error = null)) }
    }

    fun onSendScannedQr(raw: String) {
        val (address, amount) = SnowFormatUtil.parseScannedAddress(raw)
        resetPreparedSend()
        _uiState.update {
            it.copy(
                send = it.send.copy(
                    destination = address,
                    amount = amount ?: it.send.amount,
                    error = null,
                )
            )
        }
    }

    fun onSendAmountChange(value: String) {
        resetPreparedSend()
        _uiState.update { it.copy(send = it.send.copy(amount = value, error = null)) }
    }

    fun onSendExtraChange(value: String) {
        resetPreparedSend()
        _uiState.update { it.copy(send = it.send.copy(extra = value, error = null)) }
    }

    private fun resetPreparedSend() {
        sendCountdownJob?.cancel()
        sendCountdownJob = null
        _uiState.update {
            it.copy(
                send = it.send.copy(
                    prepared = null,
                    countdownProgress = 0f,
                    readyToBroadcast = false,
                    broadcastResult = null,
                )
            )
        }
    }

    fun prepareSend() {
        val walletName = _uiState.value.selectedWallet?.name
        if (walletName == null) {
            _uiState.update { it.copy(send = it.send.copy(error = "Select a wallet first")) }
            return
        }
        val currentSend = _uiState.value.send
        sendCountdownJob?.cancel()

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    send = it.send.copy(
                        isPreparing = true,
                        prepared = null,
                        countdownProgress = 0f,
                        readyToBroadcast = false,
                        broadcastResult = null,
                        error = null,
                    )
                )
            }
            try {
                val prepared = repository.prepareTransaction(
                    walletName = walletName,
                    destination = currentSend.destination,
                    amountInput = currentSend.amount,
                    extraInput = currentSend.extra,
                    params = activeParams,
                )
                _uiState.update {
                    it.copy(
                        send = it.send.copy(
                            isPreparing = false,
                            prepared = prepared,
                            countdownProgress = 0f,
                            readyToBroadcast = false,
                        )
                    )
                }
                startReviewCountdown()
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        send = it.send.copy(
                            isPreparing = false,
                            prepared = null,
                            error = t.message ?: t.toString(),
                        )
                    )
                }
            }
        }
    }

    private fun startReviewCountdown() {
        sendCountdownJob?.cancel()
        sendCountdownJob = viewModelScope.launch {
            val totalMs = 6000L
            val stepMs = 50L
            var elapsed = 0L
            while (elapsed < totalMs) {
                _uiState.update {
                    it.copy(send = it.send.copy(countdownProgress = elapsed.toFloat() / totalMs))
                }
                delay(stepMs)
                elapsed += stepMs
            }
            _uiState.update {
                it.copy(
                    send = it.send.copy(
                        countdownProgress = 1f,
                        readyToBroadcast = true,
                    )
                )
            }
        }
    }

    fun confirmBroadcast() {
        val prepared = _uiState.value.send.prepared ?: return
        if (!_uiState.value.send.readyToBroadcast) return

        viewModelScope.launch {
            _uiState.update { it.copy(send = it.send.copy(isBroadcasting = true, error = null)) }
            try {
                val result = repository.broadcastTransaction(prepared)
                _uiState.update {
                    it.copy(
                        send = SendUiState(
                            broadcastResult = result,
                        )
                    )
                }
                refreshWallets(maintainKeys = true, queryNode = true)
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        send = it.send.copy(
                            isBroadcasting = false,
                            error = t.message ?: t.toString(),
                        )
                    )
                }
            }
        }
    }

    // --- Activity: Addresses & History ---

    fun loadAddresses() {
        val walletName = _uiState.value.selectedWallet?.name ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingAddresses = true, addressesError = null) }
            try {
                val rows = repository.getAddresses(
                    name = walletName,
                    params = activeParams,
                    queryBalances = nodeManager.isConnected(),
                )
                _uiState.update { it.copy(addresses = rows, isLoadingAddresses = false) }
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isLoadingAddresses = false,
                        addressesError = t.message ?: t.toString(),
                    )
                }
            }
        }
    }

    fun loadHistory() {
        val walletName = _uiState.value.selectedWallet?.name ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingHistory = true, historyError = null) }
            try {
                val result = repository.getHistory(walletName, activeParams)
                _uiState.update { it.copy(history = result, isLoadingHistory = false) }
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isLoadingHistory = false,
                        historyError = t.message ?: t.toString(),
                    )
                }
            }
        }
    }

    fun runCryptoSelfTest() {
        viewModelScope.launch {
            _uiState.update { it.copy(isRunningDiagnostic = true, diagnosticOutput = null) }
            val report = withContext(Dispatchers.IO) {
                runCatching {
                    val sb = StringBuilder()
                    val bc = Security.getProvider(Globals.getCryptoProviderName())
                    sb.appendLine("Provider: ${bc?.info ?: "MISSING"}")

                    val msg = ByteString.copyFromUtf8("snowblossom-self-test")
                    listOf(
                        "ECDSA secp256k1" to { KeyUtil.generateWalletStandardECKey() },
                        "DSTU4145" to { KeyUtil.generateWalletDSTU4145Key(9) },
                        "Falcon-512" to { KeyUtil.generateWalletFalconKey() },
                        "Dilithium5" to { KeyUtil.generateWalletDilithiumKey() },
                        "SPHINCS+ haraka_128s" to { KeyUtil.generateWalletSphincsPlusKey() },
                    ).forEach { (label, gen) ->
                        val t0 = System.nanoTime()
                        val wkp = gen()
                        val sig = SignatureUtil.sign(wkp, msg)
                        val spec = SigSpec.newBuilder()
                            .setSignatureType(wkp.signatureType)
                            .setPublicKey(wkp.publicKey)
                            .build()
                        val ok = SignatureUtil.checkSignature(spec, msg, sig)
                        val ms = (System.nanoTime() - t0) / 1_000_000L
                        sb.appendLine("$label: ${if (ok) "OK" else "FAIL"} (${sig.size()}B, ${ms}ms)")
                    }
                    sb.toString().trim()
                }.getOrElse { "Self-test error: ${it.message ?: it}" }
            }
            _uiState.update { it.copy(isRunningDiagnostic = false, diagnosticOutput = report) }
        }
    }

    override fun onCleared() {
        sendCountdownJob?.cancel()
        nodeManager.shutdown()
        super.onCleared()
    }
}
