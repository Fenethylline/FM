package app.nova

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import app.nova.core.common.FileOps
import app.nova.core.common.VaultCrypto
import java.io.File
import java.io.IOException
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/** Encrypted files live in app-private storage; the key never leaves Android Keystore. */
class Vault(context: Context) {
    private val directory = File(context.filesDir, "vault").apply { mkdirs() }

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val spec = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            .apply { init(spec) }
            .generateKey()
    }

    fun list(): List<Pair<File, String>> = directory.listFiles().orEmpty()
        .filter { it.extension == "vault" }
        .map { file ->
            val name = runCatching { file.inputStream().use { VaultCrypto.readName(key(), it) } }
            file to name.getOrDefault("?")
        }

    /** The original is deleted only after the encrypted copy decrypts to the same content. */
    fun add(source: File) {
        if (!source.isFile) throw IOException("Only files can be added")
        val target = FileOps.uniqueTarget(directory, "${System.currentTimeMillis()}.vault")
        try {
            source.inputStream().use { input ->
                target.outputStream().use { VaultCrypto.encrypt(key(), source.name, input, it) }
            }
            val expected = digest { sink -> source.inputStream().use { it.copyTo(sink) } }
            val actual = digest { sink -> target.inputStream().use { VaultCrypto.decrypt(key(), it, sink) } }
            if (!expected.contentEquals(actual)) throw IOException("Verification failed")
        } catch (e: Exception) {
            target.delete()
            throw IOException("Could not protect file", e)
        }
        FileOps.delete(source)
    }

    private fun digest(write: (java.io.OutputStream) -> Unit): ByteArray {
        val digest = MessageDigest.getInstance("SHA-256")
        java.security.DigestOutputStream(object : java.io.OutputStream() {
            override fun write(b: Int) = Unit
            override fun write(b: ByteArray, off: Int, len: Int) = Unit
        }, digest).use(write)
        return digest.digest()
    }

    fun restore(file: File, directory: File) {
        directory.mkdirs()
        val name = file.inputStream().use { VaultCrypto.readName(key(), it) }
        if (!FileOps.isValidName(name)) throw IOException("Invalid name")
        val target = FileOps.uniqueTarget(directory, name)
        try {
            file.inputStream().use { input -> target.outputStream().use { VaultCrypto.decrypt(key(), input, it) } }
        } catch (e: Exception) {
            target.delete()
            throw IOException("Could not restore file", e)
        }
        FileOps.delete(file)
    }

    private companion object {
        const val ALIAS = "fellas-vault"
    }
}
