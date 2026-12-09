package org.snowblossom.android

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch
import org.snowblossom.android.data.SnowNetwork
import org.snowblossom.android.security.BiometricAuthHelper
import org.snowblossom.android.ui.MainViewModel
import org.snowblossom.android.ui.components.ConnectionStatusPill
import org.snowblossom.android.ui.screens.ActivityScreen
import org.snowblossom.android.ui.screens.NodeSettingsScreen
import org.snowblossom.android.ui.screens.ReceiveScreen
import org.snowblossom.android.ui.screens.SendScreen
import org.snowblossom.android.ui.screens.WalletsScreen
import org.snowblossom.android.ui.theme.SnowBlossomTheme

class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            SnowBlossomTheme {
                SnowBlossomApp(activity = this)
            }
        }
    }
}

private enum class AppTab(
    val label: String,
    val icon: ImageVector,
) {
    WALLETS("Wallets", Icons.Default.AccountBalanceWallet),
    RECEIVE("Receive", Icons.Default.QrCode2),
    SEND("Send", Icons.AutoMirrored.Filled.Send),
    ACTIVITY("Activity", Icons.AutoMirrored.Filled.List),
    NODE("Node", Icons.Default.Settings),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SnowBlossomApp(
    activity: FragmentActivity,
    viewModel: MainViewModel = viewModel(),
) {
    val state by viewModel.uiState.collectAsState()
    var currentTabIndex by rememberSaveable { mutableIntStateOf(0) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    fun copyToClipboard(label: String, text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
        scope.launch {
            snackbarHostState.showSnackbar("$label copied to clipboard")
        }
    }

    fun shareAddress(address: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, address)
        }
        context.startActivity(Intent.createChooser(intent, "Share SnowBlossom Address"))
    }

    fun requestSensitiveAuth(title: String, subtitle: String, onAuthenticated: () -> Unit) {
        BiometricAuthHelper.authenticateIfRequired(
            activity = activity,
            requireAuth = state.requireBiometricAuth,
            title = title,
            subtitle = subtitle,
            onAuthenticated = onAuthenticated,
            onError = { msg ->
                scope.launch { snackbarHostState.showSnackbar(msg) }
            },
        )
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_snowblossom),
                            contentDescription = "SnowBlossom logo",
                            modifier = Modifier.size(28.dp),
                        )
                        Text(
                            text = if (state.network == SnowNetwork.TESTNET) {
                                "SnowBlossom Testnet"
                            } else {
                                "SnowBlossom"
                            },
                            style = MaterialTheme.typography.titleLarge,
                        )
                    }
                },
                actions = {
                    Box(modifier = Modifier.padding(end = 12.dp)) {
                        ConnectionStatusPill(
                            state = state.connectionState,
                            onClick = { currentTabIndex = AppTab.NODE.ordinal },
                        )
                    }
                },
            )
        },
        bottomBar = {
            NavigationBar {
                AppTab.entries.forEachIndexed { idx, tab ->
                    NavigationBarItem(
                        selected = currentTabIndex == idx,
                        onClick = { currentTabIndex = idx },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                        label = { Text(tab.label) },
                    )
                }
            }
        },
    ) { innerPadding ->
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            when (AppTab.entries[currentTabIndex]) {
                AppTab.WALLETS -> WalletsScreen(
                    state = state,
                    onRefresh = { viewModel.refreshWallets(maintainKeys = true, queryNode = true) },
                    onSelectWallet = viewModel::selectWallet,
                    onShowDetails = viewModel::loadWalletDetails,
                    onDismissDetails = viewModel::dismissWalletDetails,
                    onDeleteWallet = viewModel::deleteWallet,
                    onMoveStorageMode = { name, target ->
                        viewModel.moveWalletStorageMode(name, target)
                        scope.launch {
                            snackbarHostState.showSnackbar("Moved '$name' to ${target.label}")
                        }
                    },
                    onRequestAuth = ::requestSensitiveAuth,
                    onGenerateRandomName = viewModel::generateRandomWalletName,
                    onCreateWallet = { name, mode, storageMode, seed, xpub, onDone ->
                        viewModel.createWallet(name, mode, storageMode, seed, xpub, onDone)
                    },
                    onClearCreateError = viewModel::clearCreateWalletError,
                    onDismissCreatedResult = viewModel::dismissLastCreatedWallet,
                    onCopy = ::copyToClipboard,
                )

                AppTab.RECEIVE -> ReceiveScreen(
                    state = state,
                    onSelectWallet = viewModel::selectWallet,
                    onRefreshAddress = viewModel::loadReceiveAddress,
                    onCopyAddress = { copyToClipboard("Address", it) },
                    onShareAddress = ::shareAddress,
                )

                AppTab.SEND -> SendScreen(
                    state = state,
                    onSelectWallet = viewModel::selectWallet,
                    onDestinationChange = viewModel::onSendDestinationChange,
                    onScannedQr = viewModel::onSendScannedQr,
                    onAmountChange = viewModel::onSendAmountChange,
                    onExtraChange = viewModel::onSendExtraChange,
                    onPrepare = viewModel::prepareSend,
                    onConfirmBroadcast = {
                        requestSensitiveAuth(
                            title = "Confirm Send",
                            subtitle = "Authenticate to broadcast this SnowBlossom transaction",
                        ) {
                            viewModel.confirmBroadcast()
                        }
                    },
                    onCopy = ::copyToClipboard,
                )

                AppTab.ACTIVITY -> ActivityScreen(
                    state = state,
                    onSelectWallet = viewModel::selectWallet,
                    onLoadHistory = viewModel::loadHistory,
                    onLoadAddresses = viewModel::loadAddresses,
                    onCopyAddress = { copyToClipboard("Address", it) },
                )

                AppTab.NODE -> NodeSettingsScreen(
                    state = state,
                    onSwitchNetwork = viewModel::switchNetwork,
                    onToggleBiometricAuth = viewModel::setRequireBiometricAuth,
                    onSaveNodeConfig = { viewModel.updateNodeConfig(it, reconnectNow = true) },
                    onReconnect = viewModel::reconnectAndSync,
                    onRunSelfTest = viewModel::runCryptoSelfTest,
                )
            }
        }
    }
}
