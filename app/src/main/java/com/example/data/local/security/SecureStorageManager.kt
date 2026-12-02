package com.example.data.local.security

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SecureStorageManager @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val masterKey: MasterKey by lazy {
        MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
    }

    private val encryptedPrefs: SharedPreferences by lazy {
        EncryptedSharedPreferences.create(
            context,
            "nihad_caller_secure_prefs",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    val vaultDir: File by lazy {
        File(context.filesDir, "vault_recordings").apply { mkdirs() }
    }

    val vaultExportCacheDir: File by lazy {
        File(context.cacheDir, "vault_exports").apply { mkdirs() }
    }

    // --- SIP Credentials (EncryptedSharedPreferences) ---

    fun saveSipPassword(accountId: Long, password: String) {
        encryptedPrefs.edit().putString("sip_pwd_$accountId", password).apply()
    }

    fun getSipPassword(accountId: Long): String {
        return encryptedPrefs.getString("sip_pwd_$accountId", "") ?: ""
    }

    fun deleteSipPassword(accountId: Long) {
        encryptedPrefs.edit().remove("sip_pwd_$accountId").apply()
    }

    fun exportAllSipPasswords(accountIds: List<Long>): Map<Long, String> {
        return accountIds.associateWith { getSipPassword(it) }
    }

    // --- Vault PIN (Salted SHA-256) ---

    fun hasVaultPin(): Boolean = !encryptedPrefs.getString(KEY_VAULT_PIN_HASH, null).isNullOrEmpty()

    fun setVaultPin(pin: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val hash = hashPin(pin, salt)
        encryptedPrefs.edit()
            .putString(KEY_VAULT_PIN_SALT, Base64.encodeToString(salt, Base64.NO_WRAP))
            .putString(KEY_VAULT_PIN_HASH, Base64.encodeToString(hash, Base64.NO_WRAP))
            .apply()
    }

    fun verifyVaultPin(pin: String): Boolean {
        val saltB64 = encryptedPrefs.getString(KEY_VAULT_PIN_SALT, null) ?: return false
        val expectedB64 = encryptedPrefs.getString(KEY_VAULT_PIN_HASH, null) ?: return false
        val salt = Base64.decode(saltB64, Base64.NO_WRAP)
        val expected = Base64.decode(expectedB64, Base64.NO_WRAP)
        val actual = hashPin(pin, salt)
        return MessageDigest.isEqual(expected, actual)
    }

    private fun hashPin(pin: String, salt: ByteArray): ByteArray {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(salt)
        var result = digest.digest(pin.toByteArray(Charsets.UTF_8))
        repeat(1000) {
            digest.reset()
            digest.update(salt)
            result = digest.digest(result)
        }
        return result
    }

    // --- Google Drive Auth Metadata ---

    fun saveDriveAccount(email: String?, folderId: String?) {
        encryptedPrefs.edit()
            .putString(KEY_DRIVE_EMAIL, email)
            .putString(KEY_DRIVE_FOLDER_ID, folderId)
            .apply()
    }

    fun getDriveEmail(): String? = encryptedPrefs.getString(KEY_DRIVE_EMAIL, null)
    fun getDriveFolderId(): String? = encryptedPrefs.getString(KEY_DRIVE_FOLDER_ID, null)

    // --- Vault Audio File Encryption (AES-256-GCM via AndroidKeyStore) ---

    private fun getOrCreateVaultSecretKey(forceRecreate: Boolean = false): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        if (forceRecreate) {
            runCatching { keyStore.deleteEntry(VAULT_KEY_ALIAS) }
        } else {
            val existing = keyStore.getKey(VAULT_KEY_ALIAS, null) as? SecretKey
            if (existing != null) return existing
        }

        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        val spec = KeyGenParameterSpec.Builder(
            VAULT_KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    suspend fun encryptAndStoreRecording(sourceFile: File, targetFileName: String): File =
        withContext(Dispatchers.IO) {
            val safeName = File(targetFileName).name
            val destFile = File(vaultDir, safeName)
            val plainBytes = sourceFile.readBytes()
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            try {
                cipher.init(Cipher.ENCRYPT_MODE, getOrCreateVaultSecretKey())
            } catch (_: Exception) {
                cipher.init(Cipher.ENCRYPT_MODE, getOrCreateVaultSecretKey(forceRecreate = true))
            }
            val iv = cipher.iv
            val encrypted = cipher.doFinal(plainBytes)

            destFile.outputStream().use { out ->
                out.write(iv.size)
                out.write(iv)
                out.write(encrypted)
            }
            destFile
        }

    suspend fun decryptToTempFile(encryptedFileName: String, suffix: String = ".wav"): File =
        withContext(Dispatchers.IO) {
            val safeName = File(encryptedFileName).name
            val encFile = File(vaultDir, safeName)
            require(encFile.exists()) { "Encrypted recording missing" }
            require(encFile.canonicalPath.startsWith(vaultDir.canonicalPath + File.separator)) {
                "Invalid vault path"
            }
            val bytes = encFile.readBytes()
            require(bytes.size > 16) { "Corrupted encrypted recording" }
            val ivLen = bytes[0].toInt() and 0xFF
            val iv = bytes.copyOfRange(1, 1 + ivLen)
            val cipherText = bytes.copyOfRange(1 + ivLen, bytes.size)

            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateVaultSecretKey(), GCMParameterSpec(128, iv))
            val plainBytes = cipher.doFinal(cipherText)

            val outFile = File(vaultExportCacheDir, "dec_${safeName.substringBeforeLast('.')}$suffix")
            outFile.writeBytes(plainBytes)
            outFile
        }

    suspend fun deleteVaultFile(encryptedFileName: String) = withContext(Dispatchers.IO) {
        val safeName = File(encryptedFileName).name
        val target = File(vaultDir, safeName)
        if (target.canonicalPath.startsWith(vaultDir.canonicalPath + File.separator) && target.exists()) {
            target.delete()
        }
    }

    fun getEncryptedFile(encryptedFileName: String): File {
        val safeName = File(encryptedFileName).name
        return File(vaultDir, safeName)
    }

    companion object {
        private const val VAULT_KEY_ALIAS = "nihad_caller_vault_aes_key"
        private const val KEY_VAULT_PIN_SALT = "vault_pin_salt"
        private const val KEY_VAULT_PIN_HASH = "vault_pin_hash"
        private const val KEY_DRIVE_EMAIL = "drive_email"
        private const val KEY_DRIVE_FOLDER_ID = "drive_folder_id"
    }
}
