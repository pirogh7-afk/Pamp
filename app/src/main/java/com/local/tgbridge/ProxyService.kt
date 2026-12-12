package com.local.tgbridge

import android.app.*
import android.content.Intent
import android.os.Build
import android.os.IBinder
import okhttp3.*
import okio.ByteString
import okio.ByteString.Companion.toByteString
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class ProxyService : Service() {

    private var serverSocket: ServerSocket? = null
    private val executor = Executors.newCachedThreadPool()
    @Volatile private var isRunning = false

    private val client = OkHttpClient.Builder()
        .pingInterval(20, TimeUnit.SECONDS)
        .build()

    private val dcMap = mapOf(
        "149.154.175." to "wss://pluto.web.telegram.org/apiws",
        "149.154.167." to "wss://venus.web.telegram.org/apiws",
        "149.154.171." to "wss://aurora.web.telegram.org/apiws",
        "91.108.56."   to "wss://vesta.web.telegram.org/apiws",
        "91.108.4."    to "wss://flora.web.telegram.org/apiws"
    )

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!isRunning) {
            isRunning = true
            startForeground(1, createNotification())
            executor.execute { startSocksServer() }
        }
        return START_STICKY
    }

    private fun startSocksServer() {
        try {
            serverSocket = ServerSocket(1080, 50, InetAddress.getByName("127.0.0.1"))
            while (isRunning) {
                val clientSocket = serverSocket?.accept() ?: break
                executor.execute { handleClient(clientSocket) }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun handleClient(socket: Socket) {
        try {
            val input = socket.getInputStream()
            val output = socket.getOutputStream()

            val version = input.read()
            val nMethods = input.read()
            if (version != 5 || nMethods < 0) {
                socket.close()
                return
            }
            val methods = ByteArray(nMethods)
            input.read(methods)
            output.write(byteArrayOf(0x05, 0x00))

            val reqHeader = ByteArray(4)
            if (input.read(reqHeader) != 4 || reqHeader[1].toInt() != 1) {
                socket.close()
                return
            }

            val targetIp = when (reqHeader[3].toInt()) {
                1 -> {
                    val ipBytes = ByteArray(4)
                    input.read(ipBytes)
                    ipBytes.joinToString(".") { (it.toInt() and 0xFF).toString() }
                }
                else -> {
                    socket.close()
                    return
                }
            }
            val portBytes = ByteArray(2)
            input.read(portBytes)

            val wsUrl = dcMap.entries.find { targetIp.startsWith(it.key) }?.value
                ?: "wss://venus.web.telegram.org/apiws"

            output.write(byteArrayOf(0x05, 0x00, 0x00, 0x01, 0, 0, 0, 0, 0, 0))

            bridgeToWebSocket(wsUrl, input, output, socket)
        } catch (e: Exception) {
            try { socket.close() } catch (_: Exception) {}
        }
    }

    private fun bridgeToWebSocket(
        url: String,
        input: InputStream,
        output: OutputStream,
        socket: Socket
    ) {
        val request = Request.Builder()
            .url(url)
            .header("Sec-WebSocket-Protocol", "binary")
            .header("Origin", "https://telegram.org")
            .build()

        val ws = client.newWebSocket(request, object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                try {
                    output.write(bytes.toByteArray())
                    output.flush()
                } catch (_: Exception) {
                    webSocket.close(1000, null)
                }
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                try { socket.close() } catch (_: Exception) {}
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                try { socket.close() } catch (_: Exception) {}
            }
        })

        val buffer = ByteArray(16384)
        try {
            while (!socket.isClosed) {
                val read = input.read(buffer)
                if (read == -1) break
                ws.send(buffer.toByteString(0, read))
            }
        } finally {
            ws.close(1000, null)
            try { socket.close() } catch (_: Exception) {}
        }
    }

    private fun createNotification(): Notification {
        val channelId = "tg_bridge_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId, "Локальный прокси Telegram",
                NotificationManager.IMPORTANCE_LOW
            )
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
        return Notification.Builder(this, channelId)
            .setContentTitle("TG Bridge активен")
            .setContentText("Прокси работает на 127.0.0.1:1080")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .build()
    }

    override fun onDestroy() {
        isRunning = false
        try { serverSocket?.close() } catch (_: Exception) {}
        executor.shutdownNow()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
