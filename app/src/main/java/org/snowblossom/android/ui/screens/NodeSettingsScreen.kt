package org.snowblossom.android.ui.screens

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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.snowblossom.android.data.HardwareVaultKeyManager
import org.snowblossom.android.data.NodeConnectionState
import org.snowblossom.android.data.NodeSelectionConfig
import org.snowblossom.android.data.SnowNetwork
import org.snowblossom.android.security.BiometricAuthHelper
import org.snowblossom.android.ui.MainUiState
import snowblossom.lib.Globals
import java.security.Security

@Composable
fun NodeSettingsScreen(
    state: MainUiState,
    onSwitchNetwork: (SnowNetwork) -> Unit,
    onToggleBiometricAuth: (Boolean) -> Unit,
    onSaveNodeConfig: (NodeSelectionConfig) -> Unit,
    onReconnect: () -> Unit,
    onRunSelfTest: () -> Unit,
) {
    val context = LocalContext.current
    var useSeed by remember { mutableStateOf(state.nodeConfig.useSeed) }
    var useFallback by remember { mutableStateOf(state.nodeConfig.useFallbackSeed) }
    var useCustom by remember { mutableStateOf(state.nodeConfig.useCustomList) }
    var customText by remember { mutableStateOf(state.nodeConfig.customUrisText) }

    LaunchedEffect(state.network, state.nodeConfig) {
        useSeed = state.nodeConfig.useSeed
        useFallback = state.nodeConfig.useFallbackSeed
        useCustom = state.nodeConfig.useCustomList
        customText = state.nodeConfig.customUrisText
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Network switcher
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Network",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    SnowNetwork.entries.forEachIndexed { idx, net ->
                        SegmentedButton(
                            selected = state.network == net,
                            onClick = { onSwitchNetwork(net) },
                            shape = SegmentedButtonDefaults.itemShape(
                                index = idx,
                                count = SnowNetwork.entries.size,
                            ),
                        ) {
                            Text("${net.displayName} (${net.ticker})")
                        }
                    }
                }
            }
        }

        // Live node connection status
        Card(modifier = Modifier.fillMaxWidth()) {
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
                        text = "Node Connection",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    OutlinedButton(onClick = onReconnect) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Reconnect")
                    }
                }

                when (val conn = state.connectionState) {
                    NodeConnectionState.Disconnected -> {
                        Text("Disconnected", style = MaterialTheme.typography.bodyMedium)
                    }

                    is NodeConnectionState.Connecting -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Text("Racing ${conn.candidateUris.size} node URI(s)...")
                        }
                    }

                    is NodeConnectionState.Connected -> {
                        Text(
                            text = "Connected in ${conn.latencyMs} ms",
                            color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.labelLarge,
                        )
                        Text(
                            text = "URI: ${conn.uri}\nBlock height: ${conn.blockHeight}\nNode version: ${conn.nodeVersion}",
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        )
                    }

                    is NodeConnectionState.Error -> {
                        Text(
                            text = conn.message,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                        )
                        if (conn.uriErrors.isNotEmpty()) {
                            val detail = conn.uriErrors.entries.joinToString("\n") { (k, v) ->
                                "$k -> $v"
                            }
                            Text(
                                text = detail,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        // Node sources (IceLeaf NodeSelectionPanel parity)
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "Node Sources",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "Checked node sets are raced in parallel and the fastest responding node is used.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                CheckboxRow(
                    label = "Seed nodes (grpc+tls with key pinning)",
                    checked = useSeed,
                    onCheckedChange = { useSeed = it },
                )
                CheckboxRow(
                    label = "Seed Fallback (plaintext grpc, no TLS)",
                    checked = useFallback,
                    onCheckedChange = { useFallback = it },
                )
                CheckboxRow(
                    label = "Custom URI list",
                    checked = useCustom,
                    onCheckedChange = { useCustom = it },
                )

                OutlinedTextField(
                    value = customText,
                    onValueChange = { customText = it },
                    label = { Text("Custom node URIs (one per line)") },
                    minLines = 4,
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    modifier = Modifier.fillMaxWidth(),
                )

                Button(
                    onClick = {
                        onSaveNodeConfig(
                            NodeSelectionConfig(
                                useSeed = useSeed,
                                useFallbackSeed = useFallback,
                                useCustomList = useCustom,
                                customUrisText = customText,
                            )
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Save Node Sources & Reconnect")
                }
            }
        }

        // Security & Key Storage
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "Security & Key Storage",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )

                val keystoreLevel = remember { HardwareVaultKeyManager.getSecurityLevelDescription() }
                val authStatus = remember { BiometricAuthHelper.getAuthStatusSummary(context) }

                Text(
                    text = "Device Vault Keystore: $keystoreLevel\nDevice Lock / Biometrics: $authStatus",
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Require Biometric / Device PIN",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            text = "Prompt before broadcasting sends or revealing recovery seeds",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = state.requireBiometricAuth,
                        onCheckedChange = onToggleBiometricAuth,
                    )
                }
            }
        }

        // Diagnostics & About
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "Diagnostics & About",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                val bcInfo = remember {
                    Security.getProvider(Globals.getCryptoProviderName())?.info ?: "Not loaded"
                }
                Text(
                    text = "SnowBlossom Core: ${Globals.VERSION}\nCrypto Provider: $bcInfo",
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                )

                HorizontalDivider()

                OutlinedButton(
                    onClick = onRunSelfTest,
                    enabled = !state.isRunningDiagnostic,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (state.isRunningDiagnostic) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("Running ECDSA + PQC Self-Test...")
                    } else {
                        Icon(Icons.Default.VerifiedUser, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Run Crypto & PQC Self-Test")
                    }
                }

                state.diagnosticOutput?.let { out ->
                    Text(
                        text = out,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    )
                }
            }
        }

        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun CheckboxRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = onCheckedChange)
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}
