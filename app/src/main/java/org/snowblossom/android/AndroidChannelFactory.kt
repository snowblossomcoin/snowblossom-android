package org.snowblossom.android

import io.grpc.ManagedChannel
import io.grpc.okhttp.OkHttpChannelBuilder
import snowblossom.client.StubUtil
import snowblossom.lib.AddressSpecHash
import snowblossom.lib.NetworkParams
import snowblossom.lib.tls.SnowTrustManagerFactorySpi
import java.security.SecureRandom
import javax.net.ssl.SSLContext

/**
 * Android gRPC channel factory backed by grpc-okhttp.
 *
 * For grpc+tls://, uses SnowBlossom's SnowTrustManagerFactorySpi to verify the
 * node's signed claim in X.509 extension OID 2.5.29.134 against expected_key.
 */
class AndroidChannelFactory : StubUtil.ChannelFactory {
    override fun openChannel(
        host: String,
        port: Int,
        scheme: String,
        expectedKey: AddressSpecHash?,
        params: NetworkParams,
    ): ManagedChannel {
        return when (scheme) {
            "grpc" -> {
                OkHttpChannelBuilder
                    .forAddress(host, port)
                    .usePlaintext()
                    .maxInboundMessageSize(params.grpcMaxMessageSize)
                    .build()
            }

            "grpc+tls" -> {
                val tmf = SnowTrustManagerFactorySpi.getFactory(expectedKey, params)
                val sslContext = SSLContext.getInstance("TLS")
                sslContext.init(null, tmf.trustManagers, SecureRandom())

                OkHttpChannelBuilder
                    .forAddress(host, port)
                    .useTransportSecurity()
                    .sslSocketFactory(sslContext.socketFactory)
                    // SnowBlossom authenticates peers via cryptographic key pinning
                    // inside SnowTrustManagerFactorySpi rather than DNS SANs.
                    .hostnameVerifier { _, _ -> true }
                    .maxInboundMessageSize(params.grpcMaxMessageSize)
                    .build()
            }

            else -> throw IllegalArgumentException("Unknown scheme: $scheme")
        }
    }
}
