package app.nova.core.common

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * AES-GCM in independent chunks so large files never sit in memory. Each chunk authenticates its
 * index and whether it is the last one, so reordering and truncation are detected.
 * Layout per chunk: last flag, IV length, IV, cipher length, cipher. The original name is chunk 0.
 */
object VaultCrypto {
    private const val CHUNK = 64 * 1024
    private const val TRANSFORM = "AES/GCM/NoPadding"

    fun encrypt(key: SecretKey, name: String, input: InputStream, output: OutputStream) {
        val out = DataOutputStream(output)
        writeChunk(out, key, 0, false, name.toByteArray())
        val buffer = ByteArray(CHUNK)
        var index = 1
        while (true) {
            var size = 0
            while (size < CHUNK) {
                val read = input.read(buffer, size, CHUNK - size)
                if (read < 0) break
                size += read
            }
            val last = size < CHUNK
            writeChunk(out, key, index++, last, buffer.copyOf(size))
            if (last) break
        }
        out.flush()
    }

    fun readName(key: SecretKey, input: InputStream): String =
        String(readChunk(DataInputStream(input), key, 0).second)

    fun decrypt(key: SecretKey, input: InputStream, output: OutputStream) {
        val data = DataInputStream(input)
        readChunk(data, key, 0)
        var index = 1
        while (true) {
            val (last, plain) = readChunk(data, key, index++)
            output.write(plain)
            if (last) break
        }
        output.flush()
    }

    private fun aad(index: Int, last: Boolean) =
        ByteBuffer.allocate(5).putInt(index).put(if (last) 1 else 0).array()

    private fun writeChunk(out: DataOutputStream, key: SecretKey, index: Int, last: Boolean, plain: ByteArray) {
        val cipher = Cipher.getInstance(TRANSFORM)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        cipher.updateAAD(aad(index, last))
        val sealed = cipher.doFinal(plain)
        out.writeBoolean(last)
        out.writeByte(cipher.iv.size)
        out.write(cipher.iv)
        out.writeInt(sealed.size)
        out.write(sealed)
    }

    private fun readChunk(data: DataInputStream, key: SecretKey, index: Int): Pair<Boolean, ByteArray> {
        val last = data.readBoolean()
        val iv = ByteArray(data.readUnsignedByte()).also { data.readFully(it) }
        val length = data.readInt()
        if (length < 0 || length > CHUNK + 64) throw IOException("Corrupt vault file")
        val sealed = ByteArray(length).also { data.readFully(it) }
        val cipher = Cipher.getInstance(TRANSFORM)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
        cipher.updateAAD(aad(index, last))
        return last to cipher.doFinal(sealed)
    }
}
