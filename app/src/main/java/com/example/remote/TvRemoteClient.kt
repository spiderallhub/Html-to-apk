package com.example.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetSocketAddress
import java.net.Socket

class TvRemoteClient {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun fetchStatus(host: String, port: Int): RemoteTvState? =
        sendCommand(host, port, RemoteCommand(action = RemoteAction.STATUS))

    suspend fun sendCommand(
        host: String,
        port: Int,
        command: RemoteCommand,
    ): RemoteTvState? = withContext(Dispatchers.IO) {
        runCatching {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(host, port), 2000)
                socket.soTimeout = 3500
                val writer = BufferedWriter(OutputStreamWriter(socket.getOutputStream(), Charsets.UTF_8))
                val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
                writer.write(json.encodeToString(command))
                writer.write("\n")
                writer.flush()
                val responseLine = reader.readLine() ?: return@use null
                json.decodeFromString<RemoteTvState>(responseLine)
            }
        }.getOrNull()
    }
}
