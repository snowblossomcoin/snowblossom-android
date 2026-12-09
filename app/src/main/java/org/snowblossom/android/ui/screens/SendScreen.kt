package org.snowblossom.android.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import org.snowblossom.android.data.NodeConnectionState
import org.snowblossom.android.ui.MainUiState
import org.snowblossom.android.ui.components.CopyableMonoRow
import org.snowblossom.android.ui.components.WalletSelectorBar

@Composable
fun SendScreen(
    state: MainUiState,
    onSelectWallet: (String) -> Unit,
    onDestinationChange: (String) -> Unit,
    onScannedQr: (String) -> Unit,
    onAmountChange: (String) -> Unit,
    onExtraChange: (String) -> Unit,
    onPrepare: () -> Unit,
    onConfirmBroadcast: () -> Unit,
    onCopy: (String, String) -> Unit,
) {
    val selected = state.selectedWallet
    val send = state.send
    val isConnected = state.connectionState is NodeConnectionState.Connected

    val qrScannerLauncher = rememberLauncherForActivityResult(ScanContract()) { result ->
        result.contents?.let { scanned ->
            onScannedQr(scanned)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        WalletSelectorBar(
            wallets = state.wallets,
            selectedWallet = selected,
            onSelect = onSelectWallet,
        )

        if (selected?.isWatchOnly == true) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "This wallet is watch-only and has no private keys to sign transactions.",
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(12.dp),
                )
            }
        }

        if (!isConnected) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "Connect to a ${state.network.displayName} node to build and send transactions.",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(12.dp),
                )
            }
        }

        OutlinedTextField(
            value = send.destination,
            onValueChange = onDestinationChange,
            label = { Text("Destination address") },
            placeholder = {
                Text(if (state.network.id == "snowblossom") "snow:..." else "snowtest:...")
            },
            singleLine = true,
            enabled = !send.isPreparing && !send.isBroadcasting,
            trailingIcon = {
                IconButton(
                    onClick = {
                        val options = ScanOptions().apply {
                            setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                            setPrompt("Scan SnowBlossom destination address QR")
                            setBeepEnabled(false)
                            setOrientationLocked(false)
                        }
                        qrScannerLauncher.launch(options)
                    }
                ) {
                    Icon(Icons.Default.QrCodeScanner, contentDescription = "Scan QR code")
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = send.amount,
                onValueChange = onAmountChange,
                label = { Text("Amount (${state.network.ticker} or 'all')") },
                singleLine = true,
                enabled = !send.isPreparing && !send.isBroadcasting,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.weight(1f),
            )
            FilterChip(
                selected = send.amount.trim().equals("all", ignoreCase = true),
                onClick = {
                    if (send.amount.trim().equals("all", ignoreCase = true)) {
                        onAmountChange("")
                    } else {
                        onAmountChange("all")
                    }
                },
                label = { Text("All") },
            )
        }

        OutlinedTextField(
            value = send.extra,
            onValueChange = onExtraChange,
            label = { Text("Extra data (public, max 100 bytes; optional base64:...)") },
            singleLine = true,
            enabled = !send.isPreparing && !send.isBroadcasting,
            modifier = Modifier.fillMaxWidth(),
        )

        Button(
            onClick = onPrepare,
            enabled = selected != null &&
                !selected.isWatchOnly &&
                isConnected &&
                send.destination.isNotBlank() &&
                send.amount.isNotBlank() &&
                !send.isPreparing &&
                !send.isBroadcasting,
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (send.isPreparing) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary,
                )
                Spacer(Modifier.width(8.dp))
                Text("Building & Signing Transaction...")
            } else {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Prepare & Review Transaction")
            }
        }

        send.error?.let { err ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = err,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(12.dp),
                )
            }
        }

        send.prepared?.let { prepared ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = if (send.readyToBroadcast) {
                            "Review complete — ready to broadcast (${prepared.txCount} tx)"
                        } else {
                            "Review transaction carefully before broadcasting..."
                        },
                        style = MaterialTheme.typography.titleSmall,
                    )

                    LinearProgressIndicator(
                        progress = { send.countdownProgress },
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Text(
                        text = prepared.prettyDisplay,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    )

                    Button(
                        onClick = onConfirmBroadcast,
                        enabled = send.readyToBroadcast && !send.isBroadcasting,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        if (send.isBroadcasting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Broadcasting...")
                        } else {
                            Text(
                                if (send.readyToBroadcast) "Confirm & Broadcast" else "Please Wait to Review..."
                            )
                        }
                    }
                }
            }
        }

        send.broadcastResult?.let { res ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "Transaction Broadcast Submitted",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    res.txHashes.forEach { txHash ->
                        CopyableMonoRow(
                            text = txHash,
                            onCopy = { onCopy("TX Hash", it) },
                        )
                    }
                    Text(
                        text = res.details,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    )
                }
            }
        }

        Spacer(Modifier.height(16.dp))
    }
}
