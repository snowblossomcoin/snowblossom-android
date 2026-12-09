package org.snowblossom.android.data

import io.grpc.ManagedChannel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import snowblossom.client.StubException
import snowblossom.client.StubHolder
import snowblossom.client.StubUtil
import snowblossom.lib.NetworkParams
import java.util.TreeSet

sealed class NodeConnectionState {
    data object Disconnected : NodeConnectionState()
    data class Connecting(val candidateUris: List<String>) : NodeConnectionState()
    data class Connected(
        val uri: String,
        val latencyMs: Long,
        val nodeVersion: String,
        val blockHeight: Int,
        val networkName: String,
    ) : NodeConnectionState()

    data class Error(
        val message: String,
        val uriErrors: Map<String, String> = emptyMap(),
    ) : NodeConnectionState()
}

class NodeManager {
    val stubHolder = StubHolder()

    private val connectMutex = Mutex()
    private var activeChannel: ManagedChannel? = null

    private val _state = MutableStateFlow<NodeConnectionState>(NodeConnectionState.Disconnected)
    val state: StateFlow<NodeConnectionState> = _state.asStateFlow()

    fun isConnected(): Boolean =
        _state.value is NodeConnectionState.Connected && stubHolder.blockingStub != null

    fun buildCandidateUris(params: NetworkParams, config: NodeSelectionConfig): List<String> {
        val options = TreeSet<String>()
        if (config.useSeed) {
            options.addAll(params.seedUris)
        }
        if (config.useFallbackSeed) {
            options.addAll(params.fallbackSeedUris)
        }
        if (config.useCustomList) {
            config.customUrisText
                .lineSequence()
                .flatMap { it.split(Regex("\\s+")).asSequence() }
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .forEach { options.add(it) }
        }
        return options.toList()
    }

    suspend fun connect(params: NetworkParams, config: NodeSelectionConfig): NodeConnectionState =
        connectMutex.withLock {
            val candidates = buildCandidateUris(params, config)
            if (candidates.isEmpty()) {
                val err = NodeConnectionState.Error("No node sources selected. Enable Seed or Custom URI List.")
                _state.value = err
                return@withLock err
            }

            _state.value = NodeConnectionState.Connecting(candidates)

            withContext(Dispatchers.IO) {
                try {
                    val t1 = System.currentTimeMillis()
                    val mon = StubUtil.findFastestChannelMonitor(candidates, params)
                    val latency = System.currentTimeMillis() - t1

                    val newChannel = mon.managedChannel
                    val oldChannel = activeChannel
                    activeChannel = newChannel
                    stubHolder.update(newChannel)
                    oldChannel?.shutdownNow()

                    val status = mon.nodeStatus
                    val connected = NodeConnectionState.Connected(
                        uri = mon.uri,
                        latencyMs = latency,
                        nodeVersion = status?.nodeVersion ?: "unknown",
                        blockHeight = status?.headSummary?.header?.blockHeight ?: 0,
                        networkName = params.networkName,
                    )
                    _state.value = connected
                    connected
                } catch (e: StubException) {
                    val err = NodeConnectionState.Error(
                        message = e.message ?: "Unable to connect to any node",
                        uriErrors = e.errorMap ?: emptyMap(),
                    )
                    _state.value = err
                    err
                } catch (t: Throwable) {
                    val err = NodeConnectionState.Error(
                        message = t.message ?: t.toString(),
                    )
                    _state.value = err
                    err
                }
            }
        }

    fun shutdown() {
        activeChannel?.shutdownNow()
        activeChannel = null
        _state.value = NodeConnectionState.Disconnected
    }
}
