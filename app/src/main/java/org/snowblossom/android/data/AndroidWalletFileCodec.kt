package org.snowblossom.android.data

import duckutil.AtomicFileOutputStream
import snowblossom.client.WalletUtil
import snowblossom.proto.WalletDatabase
import java.io.File

/**
 * WalletUtil.WalletFileCodec implementation for Android.
 *
 * - Files stored inside [noBackupRoot]/.../device_wallets/... are transparently
 *   AES-256-GCM encrypted using [HardwareVaultKeyManager] (non-exportable
 *   Android Keystore key) and are excluded from all device/cloud backups.
 * - Files stored outside that tree (e.g. filesDir/synced_wallets for Android's
 *   E2E-encrypted Auto Backup) use standard SnowBlossom .wallet protobuf bytes
 *   so they can be restored cleanly onto a new device.
 */
class AndroidWalletFileCodec(
    noBackupRoot: File,
) : WalletUtil.WalletFileCodec {

    private val noBackupRootPath: String = noBackupRoot.canonicalFile.path + File.separator
    private val deviceVaultSegment: String = "${File.separator}${WalletRepository.DEVICE_VAULT_DIR_NAME}${File.separator}"

    fun isInsideDeviceVault(file: File): Boolean {
        val path = file.canonicalFile.path
        return path.startsWith(noBackupRootPath) && path.contains(deviceVaultSegment)
    }

    override fun read(file: File): WalletDatabase {
        val raw = file.readBytes()
        val plaintext = if (HardwareVaultKeyManager.isEncryptedBlob(raw)) {
            HardwareVaultKeyManager.decrypt(raw)
        } else {
            raw
        }
        return WalletDatabase.parseFrom(plaintext)
    }

    override fun write(db: WalletDatabase, file: File) {
        val payload = if (isInsideDeviceVault(file)) {
            HardwareVaultKeyManager.encrypt(db.toByteArray())
        } else {
            db.toByteArray()
        }
        val out = AtomicFileOutputStream(file)
        out.write(payload)
        out.flush()
        out.close()
    }
}
