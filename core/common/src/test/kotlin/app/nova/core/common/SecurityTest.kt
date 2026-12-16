package app.nova.core.common

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import javax.crypto.KeyGenerator
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SecurityTest {
    @get:Rule val temp = TemporaryFolder()
    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

    private fun seal(data: ByteArray) = ByteArrayOutputStream()
        .also { VaultCrypto.encrypt(key, "secret.txt", ByteArrayInputStream(data), it) }.toByteArray()

    @Test fun vaultRoundTripAcrossChunkSizes() {
        for (size in listOf(0, 1, 65536, 200_000)) {
            val data = ByteArray(size) { (it % 251).toByte() }
            val sealed = seal(data)
            val out = ByteArrayOutputStream()
            VaultCrypto.decrypt(key, ByteArrayInputStream(sealed), out)
            assertArrayEquals(data, out.toByteArray())
            assertEquals("secret.txt", VaultCrypto.readName(key, ByteArrayInputStream(sealed)))
        }
    }

    @Test fun vaultDetectsTamperingAndTruncation() {
        val sealed = seal(ByteArray(200_000))
        val flipped = sealed.copyOf().also { it[it.size - 1] = (it[it.size - 1] + 1).toByte() }
        for (bad in listOf(flipped, sealed.copyOf(sealed.size / 2))) {
            assertThrows(Exception::class.java) {
                VaultCrypto.decrypt(key, ByteArrayInputStream(bad), ByteArrayOutputStream())
            }
        }
    }

    @Test fun parsesLyrics() {
        val lines = Lrc.parse("[ar:someone]\n[00:12.5]b\n[00:01.00][01:00]a")
        assertEquals(listOf(1000L, 12500L, 60000L), lines.map { it.timeMillis })
        assertEquals(listOf("a", "b", "a"), lines.map { it.text })
    }

    @Test fun findsOnlyIdenticalFiles() {
        val a = temp.newFile("a").apply { writeText("same") }
        val b = temp.newFile("b").apply { writeText("same") }
        val c = temp.newFile("c").apply { writeText("diff") }
        temp.newFile("e1")
        assertEquals(listOf(setOf(a, b)), Duplicates.find(listOf(a, b, c)).map { it.toSet() })
    }
}
