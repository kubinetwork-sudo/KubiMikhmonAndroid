package id.kubinetwork.mikhmon.routeros

import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets

data class RouterOsSentence(
    val type: String,
    val attributes: Map<String, String> = emptyMap()
)

data class RouterOsResponse(val sentences: List<RouterOsSentence>) {
    val trap: RouterOsSentence? get() = sentences.firstOrNull { it.type == "!trap" }
    val done: Boolean get() = sentences.any { it.type == "!done" }
    val rows: List<Map<String, String>>
        get() = sentences.filter { it.type == "!re" }.map { it.attributes }
}

object RouterOsProtocol {
    fun writeSentence(output: OutputStream, words: List<String>) {
        words.forEach { word ->
            val bytes = word.toByteArray(StandardCharsets.UTF_8)
            writeLength(output, bytes.size)
            output.write(bytes)
        }
        output.write(0)
        output.flush()
    }

    fun readSentence(input: InputStream): List<String>? {
        val words = mutableListOf<String>()
        while (true) {
            val length = readLength(input) ?: return if (words.isEmpty()) null else throw EOFException("RouterOS closed a partial sentence")
            if (length == 0) return words
            val bytes = input.readExactly(length)
            words += bytes.toString(StandardCharsets.UTF_8)
        }
    }

    fun parseSentence(words: List<String>): RouterOsSentence {
        require(words.isNotEmpty()) { "RouterOS sentence kosong" }
        val attributes = linkedMapOf<String, String>()
        words.drop(1).forEach { word ->
            if (word.startsWith("=") && word.indexOf('=', 1) > 1) {
                val separator = word.indexOf('=', 1)
                attributes[word.substring(1, separator)] = word.substring(separator + 1)
            }
        }
        return RouterOsSentence(words.first(), attributes)
    }

    fun writeLength(output: OutputStream, length: Int) {
        require(length >= 0) { "Panjang word tidak boleh negatif" }
        when {
            length < 0x80 -> output.write(length)
            length < 0x4000 -> {
                output.write((length shr 8) or 0x80)
                output.write(length and 0xff)
            }
            length < 0x200000 -> {
                output.write((length shr 16) or 0xc0)
                output.write((length shr 8) and 0xff)
                output.write(length and 0xff)
            }
            length < 0x10000000 -> {
                output.write((length shr 24) or 0xe0)
                output.write((length shr 16) and 0xff)
                output.write((length shr 8) and 0xff)
                output.write(length and 0xff)
            }
            else -> {
                output.write(0xf0)
                output.write((length shr 24) and 0xff)
                output.write((length shr 16) and 0xff)
                output.write((length shr 8) and 0xff)
                output.write(length and 0xff)
            }
        }
    }

    fun readLength(input: InputStream): Int? {
        val first = input.read()
        if (first < 0) return null
        return when {
            first and 0x80 == 0 -> first
            first and 0xe0 == 0x80 -> ((first and 0x3f) shl 8) or input.readRequired()
            first and 0xf0 == 0xc0 -> ((first and 0x1f) shl 16) or
                (input.readRequired() shl 8) or input.readRequired()
            first and 0xf0 == 0xe0 -> ((first and 0x0f) shl 24) or
                (input.readRequired() shl 16) or (input.readRequired() shl 8) or input.readRequired()
            first == 0xf0 -> (input.readRequired() shl 24) or (input.readRequired() shl 16) or
                (input.readRequired() shl 8) or input.readRequired()
            else -> throw IllegalArgumentException("Format panjang RouterOS tidak didukung: 0x${first.toString(16)}")
        }
    }

    private fun InputStream.readRequired(): Int = read().takeIf { it >= 0 } ?: throw EOFException("RouterOS closed while reading length")
    private fun InputStream.readExactly(length: Int): ByteArray {
        val result = ByteArray(length)
        var offset = 0
        while (offset < length) {
            val count = read(result, offset, length - offset)
            if (count < 0) throw EOFException("RouterOS closed while reading word")
            offset += count
        }
        return result
    }
}

