package com.anima.app.core.engine

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.Locale

/**
 * Ephemeral `127.0.0.1:0` loopback HTTP server serving Anima decrypted `StreamSource.inlinePlaylist`
 * HLS masters (`/anima/<streamId>/master.m3u8`) and rewriting embedded
 * `data:application/vnd.apple.mpegurl;base64,...` child playlists into sibling `/child_<idx>.m3u8`
 * routes while preserving real `https://...` segment URLs untouched.
 */
class LoopbackHlsServer(
    private val maxStreams: Int = DEFAULT_MAX_STREAMS,
) {
    private val lock = Any()
    private val playlistsByStream = object : LinkedHashMap<String, List<String>>(16, 0.75f, true) {}
    private val routes = ConcurrentHashMap<String, ByteArray>()

    @Volatile
    private var serverSocket: ServerSocket? = null

    @Volatile
    private var running = false

    private var workerPool: ExecutorService? = null

    fun ensureStarted(): Int {
        serverSocket?.let { if (!it.isClosed && running) return it.localPort }
        synchronized(lock) {
            serverSocket?.let { if (!it.isClosed && running) return it.localPort }
            val socket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
            val pool = Executors.newCachedThreadPool { r ->
                Thread(r, "anima-loopback-hls").apply { isDaemon = true }
            }
            serverSocket = socket
            workerPool = pool
            running = true
            pool.execute { acceptLoop(socket, pool) }
            return socket.localPort
        }
    }

    fun getPort(): Int = serverSocket?.localPort ?: ensureStarted()

    fun registerPlaylist(streamId: String, inlinePlaylist: String): String {
        val port = ensureStarted()
        val safeId = sanitizeStreamId(streamId)
        val masterPath = "/anima/$safeId/master.m3u8"
        val childEntries = linkedMapOf<String, ByteArray>()
        var childIdx = 0

        val rewrittenMaster = buildString {
            val lines = inlinePlaylist.replace("\r\n", "\n").split('\n')
            lines.forEachIndexed { index, rawLine ->
                val rewritten = rewriteLineDataUris(rawLine, safeId, port) { decodedChildBytes ->
                    val childPath = "/anima/$safeId/child_${childIdx++}.m3u8"
                    childEntries[childPath] = decodedChildBytes
                    "http://127.0.0.1:$port$childPath"
                }
                append(rewritten)
                if (index < lines.lastIndex) append('\n')
            }
        }

        val registeredPaths = ArrayList<String>(1 + childEntries.size)
        registeredPaths += masterPath
        registeredPaths.addAll(childEntries.keys)

        synchronized(lock) {
            removeStreamLocked(safeId)
            routes[masterPath] = rewrittenMaster.encodeToByteArray()
            childEntries.forEach { (path, bytes) -> routes[path] = bytes }
            playlistsByStream[safeId] = registeredPaths
            evictIfNeededLocked()
        }

        return "http://127.0.0.1:$port$masterPath"
    }

    fun clear(streamId: String) {
        val safeId = sanitizeStreamId(streamId)
        synchronized(lock) {
            removeStreamLocked(safeId)
        }
    }

    fun shutdown() {
        synchronized(lock) {
            running = false
            routes.clear()
            playlistsByStream.clear()
            runCatching { serverSocket?.close() }
            serverSocket = null
            workerPool?.shutdownNow()
            workerPool = null
        }
    }

    private fun rewriteLineDataUris(
        line: String,
        @Suppress("UNUSED_PARAMETER") safeId: String,
        @Suppress("UNUSED_PARAMETER") port: Int,
        registerChild: (ByteArray) -> String,
    ): String {
        val trimmed = line.trim()
        if (trimmed.startsWith("data:", ignoreCase = true)) {
            val decoded = decodeMpegUrlDataUri(trimmed)
            return if (decoded != null) registerChild(decoded) else line
        }

        if (!URI_DATA_ATTR_REGEX.containsMatchIn(line)) return line

        return URI_DATA_ATTR_REGEX.replace(line) { match ->
            val dataUri = match.groupValues[1]
            val decoded = decodeMpegUrlDataUri(dataUri)
            if (decoded != null) {
                """URI="${registerChild(decoded)}""""
            } else {
                match.value
            }
        }
    }

    private fun decodeMpegUrlDataUri(uri: String): ByteArray? {
        val commaIdx = uri.indexOf(',')
        if (commaIdx <= 5) return null
        val header = uri.substring(5, commaIdx).lowercase(Locale.ROOT)
        val payload = uri.substring(commaIdx + 1)
        return if (header.contains(";base64")) {
            runCatching { EngineCrypto.base64Decode(payload) }.getOrNull()
        } else {
            runCatching { URLDecoder.decode(payload, Charsets.UTF_8.name()).encodeToByteArray() }
                .getOrElse { payload.encodeToByteArray() }
        }
    }

    private fun removeStreamLocked(safeId: String) {
        playlistsByStream.remove(safeId)?.forEach { path ->
            routes.remove(path)
        }
    }

    private fun evictIfNeededLocked() {
        val it = playlistsByStream.entries.iterator()
        while (playlistsByStream.size > maxStreams && it.hasNext()) {
            val eldest = it.next()
            eldest.value.forEach { path -> routes.remove(path) }
            it.remove()
        }
    }

    private fun sanitizeStreamId(id: String): String =
        id.ifBlank { "default" }.replace(UNSAFE_STREAM_ID_REGEX, "_")

    private fun acceptLoop(socket: ServerSocket, pool: ExecutorService) {
        while (running && !socket.isClosed) {
            try {
                val client = socket.accept()
                pool.execute { handleClient(client) }
            } catch (_: IOException) {
                break
            }
        }
    }

    private fun handleClient(client: Socket) {
        client.use { sock ->
            sock.soTimeout = 5_000
            val input = BufferedInputStream(sock.getInputStream())
            val requestLine = readHttpLine(input) ?: return
            while (true) {
                val headerLine = readHttpLine(input) ?: break
                if (headerLine.isEmpty()) break
            }

            val parts = requestLine.split(' ')
            if (parts.size < 2) return
            val method = parts[0].uppercase(Locale.ROOT)
            val rawTarget = parts[1].substringBefore('?')
            val normalizedPath = File(rawTarget).invariantSeparatorsPath

            val body = routes[normalizedPath]
            val out = sock.getOutputStream()
            val responseHeader = ByteArrayOutputStream()
            if (body == null) {
                val notFound = "Not Found".encodeToByteArray()
                responseHeader.write(
                    (
                        "HTTP/1.1 404 Not Found\r\n" +
                            "Content-Type: text/plain\r\n" +
                            "Content-Length: ${notFound.size}\r\n" +
                            "Connection: close\r\n\r\n"
                        ).encodeToByteArray(),
                )
                out.write(responseHeader.toByteArray())
                if (method != "HEAD") out.write(notFound)
            } else {
                responseHeader.write(
                    (
                        "HTTP/1.1 200 OK\r\n" +
                            "Content-Type: application/vnd.apple.mpegurl; charset=utf-8\r\n" +
                            "Content-Length: ${body.size}\r\n" +
                            "Cache-Control: no-store\r\n" +
                            "Connection: close\r\n\r\n"
                        ).encodeToByteArray(),
                )
                out.write(responseHeader.toByteArray())
                if (method != "HEAD") out.write(body)
            }
            out.flush()
        }
    }

    private fun readHttpLine(input: BufferedInputStream): String? {
        val buf = ByteArrayOutputStream(128)
        while (true) {
            val b = input.read()
            if (b == -1) return if (buf.size() == 0) null else buf.toString(Charsets.UTF_8.name())
            if (b == '\n'.code) break
            if (b != '\r'.code) buf.write(b)
        }
        return buf.toString(Charsets.UTF_8.name())
    }

    companion object {
        const val DEFAULT_MAX_STREAMS = 32
        private val URI_DATA_ATTR_REGEX = Regex("""URI="(data:[^"]+)"""", RegexOption.IGNORE_CASE)
        private val UNSAFE_STREAM_ID_REGEX = Regex("[^a-zA-Z0-9._-]")
    }
}
