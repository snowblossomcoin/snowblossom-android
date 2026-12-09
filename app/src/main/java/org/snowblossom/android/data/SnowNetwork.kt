package org.snowblossom.android.data

import snowblossom.lib.NetworkParams
import snowblossom.lib.NetworkParamsProd
import snowblossom.lib.NetworkParamsTestnet

enum class SnowNetwork(
    val id: String,
    val displayName: String,
    val ticker: String,
) {
    MAINNET(
        id = "snowblossom",
        displayName = "Mainnet",
        ticker = "SNOW",
    ),
    TESTNET(
        id = "testnet",
        displayName = "Testnet",
        ticker = "tSNOW",
    );

    fun createParams(): NetworkParams = when (this) {
        MAINNET -> NetworkParamsProd()
        TESTNET -> NetworkParamsTestnet()
    }

    companion object {
        fun fromId(id: String?): SnowNetwork =
            entries.firstOrNull { it.id == id } ?: MAINNET
    }
}
