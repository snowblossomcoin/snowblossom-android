package org.snowblossom.android.data

enum class WalletStorageMode(
    val id: String,
    val label: String,
    val badgeText: String,
    val description: String,
) {
    DEVICE_VAULT(
        id = "device_vault",
        label = "Device-Locked Vault",
        badgeText = "VAULT",
        description = "Hardware Keystore AES-256-GCM encrypted; excluded from all backups and never leaves this device.",
    ),
    GOOGLE_BACKUP(
        id = "google_backup",
        label = "Google Account Backup",
        badgeText = "GOOGLE BACKUP",
        description = "Included in Android's E2E-encrypted Google Auto Backup (restores automatically on a new device).",
    );

    companion object {
        fun fromId(id: String?): WalletStorageMode =
            entries.firstOrNull { it.id == id } ?: DEVICE_VAULT
    }
}
