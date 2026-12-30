package fr.outilsmaison.ialocale

import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Tout petit serveur HTTP/1.1 en clair, lié uniquement à l'adresse Tailscale.
 * Le chiffrement est assuré par Tailscale (WireGuard) ; sans Tailscale, le serveur
 * n'écoute nulle part.
 */
class RemoteHttpServer(
    private val bindAddress: InetAddress,
    private val port: Int,
    private val handle: (Request) -> Response
) {
    data class Request(
        val method: String,
        val path: String,
        val query: Map<String, String>,
        val headers: Map<String, String>,
        val body: ByteArray
    )

    data class Response(
        val status: Int,
        val contentType: String,
        val body: ByteArray
    ) {
        companion object {
            fun json(status: Int, obj: JSONObject): Response =
                Response(status, "application/json; charset=utf-8", obj.toString().toByteArray(Charsets.UTF_8))

            fun error(status: Int, message: String): Response =
                json(status, JSONObject().put("ok", false).put("error", message))
        }
    }

    private var serverSocket: ServerSocket? = null
    private val active = AtomicBoolean(false)
    private val pool = Executors.newFixedThreadPool(8)

    val isActive: Boolean
        get() = active.get() && serverSocket?.isClosed == false

    fun start() {
        if (!active.compareAndSet(false, true)) return
        val ss = ServerSocket()
        ss.reuseAddress = true
        ss.bind(InetSocketAddress(bindAddress, port), 16)
        serverSocket = ss
        Thread({ acceptLoop(ss) }, "remote-http-accept").apply { isDaemon = true }.start()
    }

    fun stop() {
        if (!active.compareAndSet(true, false)) return
        try {
            serverSocket?.close()
        } catch (_: Throwable) {
        }
        serverSocket = null
        pool.shutdownNow()
    }

    private fun acceptLoop(ss: ServerSocket) {
        try {
            while (active.get()) {
                val socket = try {
                    ss.accept()
                } catch (_: Throwable) {
                    break
                }
                try {
                    pool.execute { handleSocket(socket) }
                } catch (_: Throwable) {
                    try {
                        socket.close()
                    } catch (_: Throwable) {
                    }
                }
            }
        } finally {
            active.set(false)
        }
    }

    private fun handleSocket(socket: Socket) {
        try {
            socket.soTimeout = 10_000
            val input = BufferedInputStream(socket.getInputStream())
            val output = BufferedOutputStream(socket.getOutputStream())
            val request = readRequest(input)
            val response = if (request == null) {
                Response.error(400, "requête invalide")
            } else {
                try {
                    handle(request)
                } catch (_: Throwable) {
                    Response.error(500, "erreur interne")
                }
            }
            write(output, response)
        } catch (_: Throwable) {
        } finally {
            try {
                socket.close()
            } catch (_: Throwable) {
            }
        }
    }

    private fun readLine(input: InputStream, max: Int): String? {
        val buf = ByteArrayOutputStream()
        while (true) {
            val c = input.read()
            if (c == -1) return null
            if (c == '\n'.code) {
                val text = buf.toString("UTF-8")
                return if (text.endsWith("\r")) text.dropLast(1) else text
            }
            if (buf.size() >= max) return null
            buf.write(c)
        }
    }

    private fun readRequest(input: InputStream): Request? {
        val first = readLine(input, 8192) ?: return null
        if (first.isEmpty()) return null
        val parts = first.split(" ")
        if (parts.size < 3) return null
        val method = parts[0].uppercase()
        if (method != "GET" && method != "POST") return null
        val target = parts[1]
        val qIndex = target.indexOf('?')
        val rawPath = if (qIndex >= 0) target.substring(0, qIndex) else target
        val rawQuery = if (qIndex >= 0) target.substring(qIndex + 1) else ""
        val headers = HashMap<String, String>()
        var totalHeader = first.length
        while (true) {
            val line = readLine(input, 8192) ?: return null
            if (line.isEmpty()) break
            totalHeader += line.length
            if (totalHeader > 32768) return null
            val idx = line.indexOf(':')
            if (idx <= 0) continue
            headers[line.substring(0, idx).trim().lowercase()] = line.substring(idx + 1).trim()
        }
        val len = headers["content-length"]?.toIntOrNull() ?: 0
        if (len < 0 || len > 1_048_576) return null
        val body = ByteArray(len)
        var read = 0
        while (read < len) {
            val n = input.read(body, read, len - read)
            if (n < 0) return null
            read += n
        }
        val query = HashMap<String, String>()
        if (rawQuery.isNotEmpty()) {
            for (pair in rawQuery.split('&')) {
                if (pair.isEmpty()) continue
                val eq = pair.indexOf('=')
                val k = if (eq >= 0) pair.substring(0, eq) else pair
                val v = if (eq >= 0) pair.substring(eq + 1) else ""
                try {
                    query[URLDecoder.decode(k, "UTF-8")] = URLDecoder.decode(v, "UTF-8")
                } catch (_: Throwable) {
                }
            }
        }
        val path = try {
            URLDecoder.decode(rawPath, "UTF-8")
        } catch (_: Throwable) {
            rawPath
        }
        return Request(method, path, query, headers, body)
    }

    private fun write(output: BufferedOutputStream, r: Response) {
        val reason = when (r.status) {
            200 -> "OK"
            400 -> "Bad Request"
            401 -> "Unauthorized"
            403 -> "Forbidden"
            404 -> "Not Found"
            405 -> "Method Not Allowed"
            409 -> "Conflict"
            500 -> "Internal Server Error"
            501 -> "Not Implemented"
            503 -> "Service Unavailable"
            504 -> "Gateway Timeout"
            else -> "OK"
        }
        val head = StringBuilder()
            .append("HTTP/1.1 ").append(r.status).append(' ').append(reason).append("\r\n")
            .append("Content-Type: ").append(r.contentType).append("\r\n")
            .append("Content-Length: ").append(r.body.size).append("\r\n")
            .append("Cache-Control: no-store\r\n")
            .append("Connection: close\r\n")
            .append("\r\n")
            .toString()
        output.write(head.toByteArray(Charsets.UTF_8))
        output.write(r.body)
        output.flush()
    }
}
