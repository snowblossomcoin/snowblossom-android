# Keep BouncyCastle providers & PQC SPI classes loaded via reflection by JCA
-keep class org.bouncycastle.** { *; }
-dontwarn org.bouncycastle.**

# Keep SnowBlossom & DuckUtil classes (includes reflection & protobuf descriptors)
-keep class snowblossom.** { *; }
-keep class duckutil.** { *; }
-dontwarn snowblossom.**
-dontwarn duckutil.**

# Keep Protobuf & gRPC ServiceLoader providers
-keep class com.google.protobuf.** { *; }
-keep class io.grpc.** { *; }
-dontwarn io.grpc.**
-dontwarn com.google.protobuf.**

# Keep bitcoinj & scrypt
-keep class org.bitcoinj.crypto.** { *; }
-keep class com.lambdaworks.** { *; }
-dontwarn org.bitcoinj.**
-dontwarn com.lambdaworks.**
-dontwarn javax.annotation.**
-dontwarn com.google.errorprone.**
-dontwarn org.slf4j.**
-dontwarn net.minidev.json.**
