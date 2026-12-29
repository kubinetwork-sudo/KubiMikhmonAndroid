package id.kubinetwork.mikhmon.routeros

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.security.KeyStore
import java.security.cert.CertificateFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLParameters
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManagerFactory
import java.io.ByteArrayInputStream
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

data class RouterProfile(
    val id: String,
    val name: String,
    val host: String,
    val port: Int = 8729,
    val username: String,
    val password: String,
    val useTls: Boolean = true,
    val caCertificatePem: String = ""
)

class RouterOsAuthenticationException(message: String) : IOException(message)
class RouterOsCommandException(message: String) : IOException(message)

interface RouterOsTransport {
    fun connect(profile: RouterProfile)
    fun request(words: List<String>): RouterOsResponse
    fun close()
}

class SocketRouterOsTransport : RouterOsTransport {
    private var socket: Socket? = null
    private var input: java.io.InputStream? = null
    private var output: java.io.OutputStream? = null

    override fun connect(profile: RouterProfile) {
        require(profile.host.isNotBlank()) { "Host router wajib diisi" }
        require(profile.port in 1..65535) { "Port router tidak valid" }
        val raw = if (profile.useTls) {
            val factory = sslFactory(profile.caCertificatePem)
            factory.createSocket()
        } else Socket()
        raw.connect(InetSocketAddress(profile.host, profile.port), 10_000)
        raw.soTimeout = 15_000
        if (raw is SSLSocket) {
            val parameters = raw.sslParameters ?: SSLParameters()
            parameters.endpointIdentificationAlgorithm = "HTTPS"
            raw.sslParameters = parameters
            raw.startHandshake()
        }
        socket = raw
        input = raw.getInputStream()
        output = raw.getOutputStream()

        val login = request(listOf("/login", "=name=${profile.username}", "=password=${profile.password}"))
        val challenge = login.sentences.firstOrNull()?.attributes?.get("ret")
        if (challenge != null) {
            val response = "00" + md5Hex(byteArrayOf(0) + profile.password.toByteArray(StandardCharsets.UTF_8) + challenge.hexBytes())
            val legacy = request(listOf("/login", "=name=${profile.username}", "=response=$response"))
            if (legacy.trap != null || !legacy.done) throw RouterOsAuthenticationException("Authentication RouterOS gagal")
        } else if (login.trap != null || !login.done) {
            throw RouterOsAuthenticationException(login.trap?.attributes?.get("message") ?: "Authentication RouterOS gagal")
        }
    }

    override fun request(words: List<String>): RouterOsResponse {
        val out = output ?: throw IOException("Transport RouterOS belum terhubung")
        val inp = input ?: throw IOException("Transport RouterOS belum terhubung")
        RouterOsProtocol.writeSentence(out, words)
        val sentences = mutableListOf<RouterOsSentence>()
        while (true) {
            val raw = RouterOsProtocol.readSentence(inp) ?: throw IOException("RouterOS menutup koneksi")
            val sentence = RouterOsProtocol.parseSentence(raw)
            sentences += sentence
            if (sentence.type == "!done" || sentence.type == "!trap" || sentence.type == "!fatal") break
        }
        return RouterOsResponse(sentences)
    }

    override fun close() {
        runCatching { socket?.close() }
        socket = null
        input = null
        output = null
    }

    private fun sslFactory(caCertificatePem: String): SSLSocketFactory {
        if (caCertificatePem.isBlank()) return SSLSocketFactory.getDefault() as SSLSocketFactory
        val certificate = CertificateFactory.getInstance("X.509").generateCertificate(
            ByteArrayInputStream(caCertificatePem.replace("\\n", "\n").toByteArray(StandardCharsets.US_ASCII))
        )
        val keyStore = KeyStore.getInstance(KeyStore.getDefaultType()).apply {
            load(null, null)
            setCertificateEntry("routeros-ca", certificate)
        }
        val trust = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply { init(keyStore) }
        return SSLContext.getInstance("TLS").apply { init(null, trust.trustManagers, null) }.socketFactory
    }

    private fun String.hexBytes(): ByteArray {
        require(length % 2 == 0) { "Challenge RouterOS tidak valid" }
        return chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    }

    private fun md5Hex(bytes: ByteArray): String = MessageDigest.getInstance("MD5").digest(bytes).joinToString("") { "%02x".format(it) }
}

class RouterOsClient(
    private val transportFactory: () -> RouterOsTransport = { SocketRouterOsTransport() }
) {
    private val mutex = Mutex()
    private var transport: RouterOsTransport? = null
    private var profile: RouterProfile? = null

    suspend fun connect(profile: RouterProfile) = withContext(Dispatchers.IO) {
        mutex.withLock {
            closeLocked()
            val next = transportFactory()
            next.connect(profile)
            transport = next
            this@RouterOsClient.profile = profile
        }
    }

    suspend fun execute(words: List<String>, retry: Boolean = true): RouterOsResponse = withContext(Dispatchers.IO) {
        mutex.withLock {
            val currentProfile = profile ?: throw IOException("Belum ada router yang dipilih")
            try {
                (transport ?: throw IOException("RouterOS belum terhubung")).request(words)
            } catch (failure: IOException) {
                if (!retry) throw failure
                closeLocked()
                val next = transportFactory()
                next.connect(currentProfile)
                transport = next
                next.request(words)
            }
        }
    }

    suspend fun testConnection(profile: RouterProfile): RouterOsResponse = withContext(Dispatchers.IO) {
        connect(profile)
        execute(listOf("/system/resource/print", "=.proplist=version,uptime,cpu-load,free-memory"), retry = false)
    }

    suspend fun close() = withContext(Dispatchers.IO) { mutex.withLock { closeLocked() } }

    private fun closeLocked() {
        runCatching { transport?.close() }
        transport = null
        profile = null
    }
}

