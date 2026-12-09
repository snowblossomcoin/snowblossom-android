package org.snowblossom.android

import android.content.Context
import org.snowblossom.android.data.AndroidWalletFileCodec
import snowblossom.client.StubUtil
import snowblossom.client.WalletUtil
import snowblossom.lib.Globals
import java.security.Security

/**
 * Idempotent initialization of SnowBlossom's crypto provider, gRPC transport,
 * and Android hardware-backed wallet file codec.
 */
object SnowBlossomRuntime {
    @Volatile
    private var initialized = false

    @Volatile
    private var codecInstalled = false

    @Synchronized
    fun init(context: Context? = null) {
        if (!initialized) {
            // Android ships a stripped-down built-in "BC" provider that lacks Skein,
            // secp256k1, DSTU4145, and PQC algorithms (SPHINCS+, Dilithium, Falcon).
            // Remove it first so Globals.addCryptoProvider() registers real bcprov-jdk18on.
            // Appending at the end (via Security.addProvider) keeps Android's Conscrypt
            // as the default TLS provider and AndroidKeyStore for hardware crypto.
            Security.removeProvider("BC")
            Globals.addCryptoProvider()

            StubUtil.setChannelFactory(AndroidChannelFactory())
            initialized = true
        }

        if (context != null && !codecInstalled) {
            WalletUtil.setWalletFileCodec(AndroidWalletFileCodec(context.applicationContext.noBackupFilesDir))
            codecInstalled = true
        }
    }
}
