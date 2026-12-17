package com.example.remote

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket

class TvRemoteServer(
    private val onStatusRequest: suspend () -> RemoteTvState,
    private val onCommand: suspend (RemoteCommand) -> RemoteTvState,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null

    @Volatile
    var listeningPort: Int = -1
        private set

    fun start(): Int {
        if (listeningPort > 0 && serverSocket?.isClosed == false) {
            return listeningPort
        }
        val socket = runCatching { ServerSocket(DEFAULT_PORT) }
            .getOrElse { ServerSocket(0) }
        serverSocket = socket
        listeningPort = socket.localPort

        acceptJob = scope.launch {
            while (isActive && !socket.isClosed) {
                val client = runCatching { socket.accept() }.getOrNull() ?: break
                launch { handleClient(client) }
            }
        }
        return listeningPort
    }

    private suspend fun handleClient(client: Socket) {
        try {
            client.soTimeout = 3500
            val reader = BufferedReader(InputStreamReader(client.getInputStream(), Charsets.UTF_8))
            val writer = BufferedWriter(OutputStreamWriter(client.getOutputStream(), Charsets.UTF_8))
            val line = reader.readLine() ?: return
            val cmd = runCatching { json.decodeFromString<RemoteCommand>(line) }.getOrNull() ?: return
            val responseState = if (cmd.action == RemoteAction.STATUS) {
                onStatusRequest()
            } else {
                onCommand(cmd)
            }
            writer.write(json.encodeToString(responseState))
            writer.write("\n")
            writer.flush()
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            // Ignore transient malformed or aborted LAN sockets
        } finally {
            runCatching { client.close() }
        }
    }

    fun stop() {
        acceptJob?.cancel()
        acceptJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        listeningPort = -1
    }

    fun release() {
        stop()
        scope.cancel()
    }

    companion object {
        const val DEFAULT_PORT = 8765

        fun getLocalIpv4Address(): String? {
            return runCatching {
                val interfaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching null
                while (interfaces.hasMoreElements()) {
                    val nif = interfaces.nextElement()
                    if (!nif.isUp || nif.isLoopback) continue
                    val addrs = nif.inetAddresses
                    while (addrs.hasMoreElements()) {
                        val addr = addrs.nextElement()
                        if (!addr.isLoopbackAddress && addr is Inet4Address) {
                            return@runCatching addr.hostAddress
                        }
                    }
                }
                null
            }.getOrNull()
        }
    }
}
