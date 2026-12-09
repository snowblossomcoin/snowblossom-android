package org.snowblossom.android.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.snowblossom.android.data.WalletCreationMode
import org.snowblossom.android.data.WalletCreationResult
import org.snowblossom.android.data.WalletSeedDetails
import org.snowblossom.android.data.WalletStorageMode
import org.snowblossom.android.data.WalletSummary
import org.snowblossom.android.ui.MainUiState
import org.snowblossom.android.ui.components.CopyableMonoRow

@Composable
fun WalletsScreen(
    state: MainUiState,
    onRefresh: () -> Unit,
    onSelectWallet: (String) -> Unit,
    onShowDetails: (String) -> Unit,
    onDismissDetails: () -> Unit,
    onDeleteWallet: (String) -> Unit,
    onMoveStorageMode: (String, WalletStorageMode) -> Unit,
    onRequestAuth: (title: String, subtitle: String, onSuccess: () -> Unit) -> Unit,
    onGenerateRandomName: () -> String,
    onCreateWallet: (
        name: String,
        mode: WalletCreationMode,
        storageMode: WalletStorageMode,
        importSeed: String,
        importXpub: String,
        onDone: () -> Unit,
    ) -> Unit,
    onClearCreateError: () -> Unit,
    onDismissCreatedResult: () -> Unit,
    onCopy: (String, String) -> Unit,
) {
    var showCreateDialog by remember { mutableStateOf(false) }
    var pendingDeleteName by remember { mutableStateOf<String?>(null) }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            if (state.isRefreshingWallets) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${state.network.displayName} Wallets (${state.wallets.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                FilledTonalButton(
                    onClick = onRefresh,
                    enabled = !state.isRefreshingWallets,
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Sync")
                }
            }

            state.walletError?.let { err ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                    ),
                ) {
                    Text(
                        text = err,
                        modifier = Modifier.padding(12.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                }
            }

            if (state.wallets.isEmpty() && !state.isRefreshingWallets) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = "No ${state.network.displayName} wallets yet",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Create an HD Seed, Post-Quantum (Falcon / PQC1), or import an existing seed or watch-only xpub.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(20.dp))
                    Button(onClick = { showCreateDialog = true }) {
                        Icon(Icons.Default.Add, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Create or Import Wallet")
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 4.dp,
                        bottom = 88.dp,
                    ),
                ) {
                    items(state.wallets, key = { it.name }) { wallet ->
                        WalletCard(
                            wallet = wallet,
                            isSelected = wallet.name == state.selectedWallet?.name,
                            onSelect = { onSelectWallet(wallet.name) },
                            onDetails = { onShowDetails(wallet.name) },
                            onDelete = { pendingDeleteName = wallet.name },
                            onCopyAddress = { onCopy("Address", it) },
                        )
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = {
                onClearCreateError()
                showCreateDialog = true
            },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp),
        ) {
            Icon(Icons.Default.Add, contentDescription = "Create or Import Wallet")
        }
    }

    if (showCreateDialog) {
        CreateWalletDialog(
            isCreating = state.isCreatingWallet,
            error = state.createWalletError,
            onGenerateRandomName = onGenerateRandomName,
            onDismiss = {
                if (!state.isCreatingWallet) {
                    onClearCreateError()
                    showCreateDialog = false
                }
            },
            onCreate = { name, mode, storageMode, seed, xpub ->
                onCreateWallet(name, mode, storageMode, seed, xpub) {
                    showCreateDialog = false
                }
            },
        )
    }

    state.lastCreatedWallet?.let { created ->
        CreatedWalletDialog(
            result = created,
            onCopy = onCopy,
            onDismiss = onDismissCreatedResult,
        )
    }

    state.walletDetails?.let { details ->
        WalletDetailsDialog(
            details = details,
            onMoveStorageMode = { target -> onMoveStorageMode(details.name, target) },
            onRequestAuth = onRequestAuth,
            onCopy = onCopy,
            onDismiss = onDismissDetails,
        )
    }

    pendingDeleteName?.let { nameToDelete ->
        AlertDialog(
            onDismissRequest = { pendingDeleteName = null },
            title = { Text("Delete wallet '$nameToDelete'?") },
            text = {
                Text(
                    "This permanently removes this wallet's local files from this device. " +
                        "Make sure you have backed up your seed phrase or keys first!"
                )
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                    ),
                    onClick = {
                        onDeleteWallet(nameToDelete)
                        pendingDeleteName = null
                    },
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteName = null }) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Composable
private fun WalletCard(
    wallet: WalletSummary,
    isSelected: Boolean,
    onSelect: () -> Unit,
    onDetails: () -> Unit,
    onDelete: () -> Unit,
    onCopyAddress: (String) -> Unit,
) {
    ElevatedCard(
        onClick = onSelect,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.elevatedCardColors(
            containerColor = if (isSelected) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = wallet.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AssistChip(
                        onClick = onDetails,
                        leadingIcon = {
                            Icon(
                                imageVector = if (wallet.storageMode == WalletStorageMode.DEVICE_VAULT) {
                                    Icons.Default.Lock
                                } else {
                                    Icons.Default.Cloud
                                },
                                contentDescription = wallet.storageMode.label,
                                modifier = Modifier.size(14.dp),
                            )
                        },
                        label = { Text(wallet.storageMode.badgeText) },
                    )
                    AssistChip(
                        onClick = onDetails,
                        label = { Text(wallet.keyMode.uppercase()) },
                    )
                    if (wallet.isWatchOnly) {
                        AssistChip(
                            onClick = onDetails,
                            label = { Text("WATCH ONLY") },
                        )
                    }
                }
            }

            Text(
                text = wallet.balancePrint,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = wallet.freshAddress,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = { onCopyAddress(wallet.freshAddress) },
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.ContentCopy,
                        contentDescription = "Copy address",
                        modifier = Modifier.size(16.dp),
                    )
                }
            }

            HorizontalDivider()

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${wallet.addressCount} addresses",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row {
                    TextButton(onClick = onDetails) {
                        Icon(Icons.Default.Info, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Details / Seed")
                    }
                    IconButton(onClick = onDelete) {
                        Icon(
                            Icons.Default.Delete,
                            contentDescription = "Delete wallet",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CreateWalletDialog(
    isCreating: Boolean,
    error: String?,
    onGenerateRandomName: () -> String,
    onDismiss: () -> Unit,
    onCreate: (
        name: String,
        mode: WalletCreationMode,
        storageMode: WalletStorageMode,
        seed: String,
        xpub: String,
    ) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var selectedMode by remember { mutableStateOf(WalletCreationMode.SEED) }
    var selectedStorageMode by remember { mutableStateOf(WalletStorageMode.DEVICE_VAULT) }
    var importSeed by remember { mutableStateOf("") }
    var importXpub by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create or Import Wallet") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Wallet name") },
                        singleLine = true,
                        enabled = !isCreating,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        onClick = { name = onGenerateRandomName() },
                        enabled = !isCreating,
                    ) {
                        Icon(Icons.Default.Casino, contentDescription = "Random name")
                    }
                }

                Text(
                    text = "Storage & backup",
                    style = MaterialTheme.typography.labelLarge,
                )

                WalletStorageMode.entries.forEach { storage ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectable(
                                selected = selectedStorageMode == storage,
                                enabled = !isCreating,
                                onClick = { selectedStorageMode = storage },
                                role = Role.RadioButton,
                            )
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = selectedStorageMode == storage,
                            onClick = null,
                            enabled = !isCreating,
                        )
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(storage.label, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                storage.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                HorizontalDivider()

                Text(
                    text = "Wallet mode",
                    style = MaterialTheme.typography.labelLarge,
                )

                WalletCreationMode.entries.forEach { mode ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectable(
                                selected = selectedMode == mode,
                                enabled = !isCreating,
                                onClick = { selectedMode = mode },
                                role = Role.RadioButton,
                            )
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = selectedMode == mode,
                            onClick = null,
                            enabled = !isCreating,
                        )
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(mode.label, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                mode.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                if (selectedMode == WalletCreationMode.IMPORT_SEED) {
                    OutlinedTextField(
                        value = importSeed,
                        onValueChange = { importSeed = it },
                        label = { Text("BIP39 seed phrase (12/18/24 words)") },
                        minLines = 2,
                        enabled = !isCreating,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                if (selectedMode == WalletCreationMode.IMPORT_XPUB) {
                    OutlinedTextField(
                        value = importXpub,
                        onValueChange = { importXpub = it },
                        label = { Text("Extended public key (xpub...)") },
                        minLines = 2,
                        enabled = !isCreating,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                if (isCreating) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        Text(
                            text = if (selectedMode == WalletCreationMode.QHARD) {
                                "Generating RSA-8192 + DSTU4145 + ECDSA keys (this may take a moment)..."
                            } else {
                                "Generating keys..."
                            },
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }

                error?.let {
                    Text(
                        text = it,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isCreating && name.trim().isNotEmpty(),
                onClick = { onCreate(name, selectedMode, selectedStorageMode, importSeed, importXpub) },
            ) {
                Text("Create")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isCreating) {
                Text("Cancel")
            }
        },
    )
}

@Composable
private fun CreatedWalletDialog(
    result: WalletCreationResult,
    onCopy: (String, String) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Wallet '${result.name}' Created") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("Mode: ${result.mode.label}", style = MaterialTheme.typography.bodyMedium)
                Text("Storage: ${result.storageMode.label}", style = MaterialTheme.typography.bodySmall)

                result.generatedSeed?.let { seed ->
                    Text(
                        text = "Write down your secret recovery seed phrase and keep it safe:",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.error,
                    )
                    CopyableMonoRow(text = seed, onCopy = { onCopy("Seed phrase", it) })
                }

                result.xpub?.let { xpub ->
                    Text("Public xpub:", style = MaterialTheme.typography.labelLarge)
                    CopyableMonoRow(text = xpub, onCopy = { onCopy("xpub", it) })
                }

                if (result.generatedSeed == null && result.mode != WalletCreationMode.IMPORT_SEED && result.mode != WalletCreationMode.IMPORT_XPUB) {
                    Text(
                        text = "Note: ${result.mode.label} keys are not derived from a BIP39 seed phrase. Back up the device/wallet files accordingly.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) {
                Text("Done")
            }
        },
    )
}

@Composable
private fun WalletDetailsDialog(
    details: WalletSeedDetails,
    onMoveStorageMode: (WalletStorageMode) -> Unit,
    onRequestAuth: (title: String, subtitle: String, onSuccess: () -> Unit) -> Unit,
    onCopy: (String, String) -> Unit,
    onDismiss: () -> Unit,
) {
    var revealSeed by remember { mutableStateOf(false) }
    val alternateStorage = if (details.storageMode == WalletStorageMode.DEVICE_VAULT) {
        WalletStorageMode.GOOGLE_BACKUP
    } else {
        WalletStorageMode.DEVICE_VAULT
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Wallet: ${details.name}") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Mode: ${details.keyMode} | Storage: ${details.storageMode.label}\nAddresses: ${details.addressCount} | Keys: ${details.keyCount}",
                    style = MaterialTheme.typography.bodySmall,
                )

                OutlinedButton(
                    onClick = { onMoveStorageMode(alternateStorage) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Default.SwapHoriz, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Move to ${alternateStorage.label}")
                }

                if (details.seeds.isNotEmpty()) {
                    OutlinedButton(
                        onClick = {
                            if (revealSeed) {
                                revealSeed = false
                            } else {
                                onRequestAuth(
                                    "Reveal Secret Seed",
                                    "Authenticate to display recovery seed for '${details.name}'",
                                ) {
                                    revealSeed = true
                                }
                            }
                        }
                    ) {
                        Icon(
                            if (revealSeed) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(if (revealSeed) "Hide Secret Seed" else "Reveal Secret Seed")
                    }

                    details.seeds.forEach { (seedPhrase, xpub) ->
                        Text("Public xpub:", style = MaterialTheme.typography.labelMedium)
                        CopyableMonoRow(text = xpub, onCopy = { onCopy("xpub", it) })
                        if (revealSeed) {
                            Text(
                                "Secret Seed:",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.error,
                            )
                            CopyableMonoRow(text = seedPhrase, onCopy = { onCopy("Seed phrase", it) })
                        }
                    }
                }

                if (details.watchXpubs.isNotEmpty()) {
                    details.watchXpubs.forEach { xpub ->
                        Text("Watch-only xpub:", style = MaterialTheme.typography.labelMedium)
                        CopyableMonoRow(text = xpub, onCopy = { onCopy("Watch-only xpub", it) })
                    }
                }

                if (details.watchXpubs.isEmpty()) {
                    if (details.missingKeys > 0) {
                        Text(
                            text = "WARNING: This wallet contains ${details.missingKeys} key(s) that do NOT come from seeds. It cannot be completely restored from seed phrases alone.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    } else if (details.seeds.isNotEmpty()) {
                        Text(
                            text = "All keys in this wallet are derived from the seed(s) above and can be recovered from them.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) {
                Text("Close")
            }
        },
    )
}
