package org.snowblossom.android.data

import android.content.Context
import android.content.SharedPreferences

data class NodeSelectionConfig(
    val useSeed: Boolean = true,
    val useFallbackSeed: Boolean = false,
    val useCustomList: Boolean = false,
    val customUrisText: String = "",
)

class AppPreferences(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("snowblossom_prefs", Context.MODE_PRIVATE)

    var network: SnowNetwork
        get() = SnowNetwork.fromId(prefs.getString(KEY_NETWORK, SnowNetwork.MAINNET.id))
        set(value) {
            prefs.edit().putString(KEY_NETWORK, value.id).apply()
        }

    var requireBiometricAuth: Boolean
        get() = prefs.getBoolean(KEY_REQUIRE_BIOMETRIC, true)
        set(value) {
            prefs.edit().putBoolean(KEY_REQUIRE_BIOMETRIC, value).apply()
        }

    fun getSelectedWallet(net: SnowNetwork): String? =
        prefs.getString("${KEY_SELECTED_WALLET}_${net.id}", null)

    fun setSelectedWallet(net: SnowNetwork, walletName: String?) {
        prefs.edit().putString("${KEY_SELECTED_WALLET}_${net.id}", walletName).apply()
    }

    fun getNodeSelection(net: SnowNetwork): NodeSelectionConfig {
        val defaultCustom = net.createParams().seedUris.joinToString("\n")
        return NodeSelectionConfig(
            useSeed = prefs.getBoolean("${KEY_NODE_SEED}_${net.id}", true),
            useFallbackSeed = prefs.getBoolean("${KEY_NODE_FALLBACK}_${net.id}", false),
            useCustomList = prefs.getBoolean("${KEY_NODE_CUSTOM_ENABLED}_${net.id}", false),
            customUrisText = prefs.getString("${KEY_NODE_CUSTOM_LIST}_${net.id}", defaultCustom)
                ?: defaultCustom,
        )
    }

    fun saveNodeSelection(net: SnowNetwork, config: NodeSelectionConfig) {
        prefs.edit()
            .putBoolean("${KEY_NODE_SEED}_${net.id}", config.useSeed)
            .putBoolean("${KEY_NODE_FALLBACK}_${net.id}", config.useFallbackSeed)
            .putBoolean("${KEY_NODE_CUSTOM_ENABLED}_${net.id}", config.useCustomList)
            .putString("${KEY_NODE_CUSTOM_LIST}_${net.id}", config.customUrisText)
            .apply()
    }

    companion object {
        private const val KEY_NETWORK = "network"
        private const val KEY_REQUIRE_BIOMETRIC = "require_biometric_auth"
        private const val KEY_SELECTED_WALLET = "selected_wallet"
        private const val KEY_NODE_SEED = "node_selection_seed"
        private const val KEY_NODE_FALLBACK = "node_selection_fallback_seed"
        private const val KEY_NODE_CUSTOM_ENABLED = "node_selection_list"
        private const val KEY_NODE_CUSTOM_LIST = "select_node_list_box"
    }
}
