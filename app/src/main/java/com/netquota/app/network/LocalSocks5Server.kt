package com.netquota.app.network

import android.util.Log
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.ByteBuffer
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/**
 * Lightweight local SOCKS5 proxy bound to 127.0.0.1 for hev-socks5-tunnel.
 * Supports TCP CONNECT and UDP ASSOCIATE (needed for DNS & QUIC/WebRTC).
 * Enforces TokenBucket rate limiting on shared RX/TX streams.
 */
class LocalSocks5Server(initialKbps: Int) {

    private val running = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private val executor = Executors.newCachedThreadPool()

    private val downloadBucket = TokenBucket(initialKbps)
    private val uploadBucket = TokenBucket(initialKbps)

    val rxBytes = AtomicLong(0L)
    val txBytes = AtomicLong(0L)

    var listenPort: Int = 0
        private set

    fun updateRateKbps(kbps: Int) {
        downloadBucket.updateRateKbps(kbps)
        uploadBucket.updateRateKbps(kbps)
    }

    fun start(): Int {
        if (running.get()) return listenPort
        val ss = ServerSocket()
        ss.reuseAddress = true
        ss.bind(InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0))
        serverSocket = ss
        listenPort = ss.localPort
        running.set(true)

        executor.execute {
            while (running.get()) {
                try {
                    val client = ss.accept()
                    client.tcpNoDelay = true
                    executor.execute { handleClient(client) }
                } catch (_: Exception) {
                    if (running.get()) {
                        Log.w(TAG, "SOCKS5 accept error")
                    }
                }
            }
        }
        Log.i(TAG, "Local SOCKS5 server listening on 127.0.0.1:$listenPort")
        return listenPort
    }

    fun stop() {
        if (!running.compareAndSet(true, false)) return
        runCatching { serverSocket?.close() }
        serverSocket = null
        executor.shutdownNow()
    }

    private fun handleClient(client: Socket) {
        client.use { c ->
            c.soTimeout = 30_000
            val input = c.getInputStream()
            val output = c.getOutputStream()

            // 1. SOCKS5 Greeting
            val ver = input.read()
            if (ver != 0x05) return
            val nMethods = input.read()
            if (nMethods < 0) return
            val methods = ByteArray(nMethods)
            readFully(input, methods)
            // Respond: version 5, no auth (0x00)
            output.write(byteArrayOf(0x05, 0x00))
            output.flush()

            // 2. Request
            val reqVer = input.read()
            val cmd = input.read()
            input.read() // RSV
            val atyp = input.read()
            if (reqVer != 0x05 || cmd < 0 || atyp < 0) return

            val dstAddr = readAddress(input, atyp) ?: return
            val portBuf = ByteArray(2)
            readFully(input, portBuf)
            val dstPort = ((portBuf[0].toInt() and 0xFF) shl 8) or (portBuf[1].toInt() and 0xFF)

            when (cmd) {
                0x01 -> handleConnect(c, input, output, dstAddr, dstPort)
                0x03 -> handleUdpAssociate(c, input, output)
                else -> {
                    sendReply(output, 0x07) // Command not supported
                }
            }
        }
    }

    private fun handleConnect(
        client: Socket,
        clientIn: InputStream,
        clientOut: OutputStream,
        dstHost: String,
        dstPort: Int
    ) {
        val remote = Socket()
        try {
            remote.tcpNoDelay = true
            remote.connect(InetSocketAddress(dstHost, dstPort), 10_000)
            sendReply(clientOut, 0x00)
            client.soTimeout = 0
            remote.soTimeout = 0

            val remoteIn = remote.getInputStream()
            val remoteOut = remote.getOutputStream()

            val upFuture = executor.submit {
                relay(clientIn, remoteOut, uploadBucket, txBytes)
                runCatching { remote.shutdownOutput() }
            }
            relay(remoteIn, clientOut, downloadBucket, rxBytes)
            runCatching { client.shutdownOutput() }
            runCatching { upFuture.get() }
        } catch (_: Exception) {
            runCatching { sendReply(clientOut, 0x05) }
        } finally {
            runCatching { remote.close() }
        }
    }

    private fun handleUdpAssociate(
        client: Socket,
        clientIn: InputStream,
        clientOut: OutputStream
    ) {
        DatagramSocket(0, InetAddress.getByName("127.0.0.1")).use { localRelay ->
            DatagramSocket().use { remoteSocket ->
                localRelay.soTimeout = 30_000
                remoteSocket.soTimeout = 30_000

                val relayPort = localRelay.localPort
                val reply = byteArrayOf(
                    0x05, 0x00, 0x00, 0x01,
                    127, 0, 0, 1,
                    ((relayPort shr 8) and 0xFF).toByte(),
                    (relayPort and 0xFF).toByte()
                )
                clientOut.write(reply)
                clientOut.flush()

                val lastClientAddr = AtomicReference<InetAddress?>(null)
                val lastClientPort = AtomicInteger(-1)
                val active = AtomicBoolean(true)

                // Return thread: remote -> localRelay (SOCKS5 UDP header)
                val returnTask = executor.submit {
                    val buf = ByteArray(65535)
                    while (active.get() && running.get()) {
                        try {
                            val resp = DatagramPacket(buf, buf.size)
                            remoteSocket.receive(resp)
                            val cAddr = lastClientAddr.get() ?: continue
                            val cPort = lastClientPort.get()
                            if (cPort <= 0) continue

                            downloadBucket.acquire(resp.length)
                            rxBytes.addAndGet(resp.length.toLong())

                            val wrapped = wrapUdpHeader(resp.address, resp.port, resp.data, resp.length)
                            localRelay.send(DatagramPacket(wrapped, wrapped.size, cAddr, cPort))
                        } catch (_: Exception) {
                            if (!active.get() || !running.get()) break
                        }
                    }
                }

                // Close watch on TCP control socket
                val watchTask = executor.submit {
                    runCatching {
                        while (active.get() && clientIn.read() != -1) {
                            // wait until TCP control connection closes
                        }
                    }
                    active.set(false)
                    runCatching { localRelay.close() }
                    runCatching { remoteSocket.close() }
                }

                val buf = ByteArray(65535)
                while (active.get() && running.get()) {
                    try {
                        val pkt = DatagramPacket(buf, buf.size)
                        localRelay.receive(pkt)
                        lastClientAddr.set(pkt.address)
                        lastClientPort.set(pkt.port)

                        val parsed = parseUdpPacket(pkt.data, pkt.length) ?: continue
                        uploadBucket.acquire(parsed.payload.size)
                        txBytes.addAndGet(parsed.payload.size.toLong())

                        val targetAddr = InetAddress.getByName(parsed.host)
                        remoteSocket.send(
                            DatagramPacket(parsed.payload, parsed.payload.size, targetAddr, parsed.port)
                        )
                    } catch (_: Exception) {
                        if (!active.get() || !running.get()) break
                    }
                }

                active.set(false)
                returnTask.cancel(true)
                watchTask.cancel(true)
            }
        }
    }

    private fun relay(
        input: InputStream,
        output: OutputStream,
        bucket: TokenBucket,
        counter: AtomicLong
    ) {
        val buffer = ByteArray(4096)
        try {
            while (running.get()) {
                val read = input.read(buffer)
                if (read <= 0) break
                bucket.acquire(read)
                output.write(buffer, 0, read)
                output.flush()
                counter.addAndGet(read.toLong())
            }
        } catch (_: Exception) {
            // Stream closed
        }
    }

    private fun readAddress(input: InputStream, atyp: Int): String? {
        return when (atyp) {
            0x01 -> { // IPv4
                val addr = ByteArray(4)
                readFully(input, addr)
                InetAddress.getByAddress(addr).hostAddress
            }
            0x03 -> { // Domain
                val len = input.read()
                if (len <= 0) return null
                val domain = ByteArray(len)
                readFully(input, domain)
                String(domain, Charsets.UTF_8)
            }
            0x04 -> { // IPv6
                val addr = ByteArray(16)
                readFully(input, addr)
                InetAddress.getByAddress(addr).hostAddress
            }
            else -> null
        }
    }

    private fun readFully(input: InputStream, target: ByteArray) {
        var offset = 0
        while (offset < target.size) {
            val n = input.read(target, offset, target.size - offset)
            if (n < 0) throw IllegalStateException("Unexpected EOF")
            offset += n
        }
    }

    private fun sendReply(output: OutputStream, status: Byte) {
        output.write(byteArrayOf(0x05, status, 0x00, 0x01, 0, 0, 0, 0, 0, 0))
        output.flush()
    }

    private data class UdpPayload(val host: String, val port: Int, val payload: ByteArray)

    private fun parseUdpPacket(data: ByteArray, length: Int): UdpPayload? {
        if (length < 10) return null
        if (data[2].toInt() != 0) return null // FRAG not supported
        val atyp = data[3].toInt() and 0xFF
        var pos = 4
        val host = when (atyp) {
            0x01 -> {
                if (length < pos + 4 + 2) return null
                val addr = data.copyOfRange(pos, pos + 4)
                pos += 4
                InetAddress.getByAddress(addr).hostAddress ?: return null
            }
            0x03 -> {
                val dLen = data[pos].toInt() and 0xFF
                pos += 1
                if (length < pos + dLen + 2) return null
                val str = String(data, pos, dLen, Charsets.UTF_8)
                pos += dLen
                str
            }
            0x04 -> {
                if (length < pos + 16 + 2) return null
                val addr = data.copyOfRange(pos, pos + 16)
                pos += 16
                InetAddress.getByAddress(addr).hostAddress ?: return null
            }
            else -> return null
        }
        val port = ((data[pos].toInt() and 0xFF) shl 8) or (data[pos + 1].toInt() and 0xFF)
        pos += 2
        return UdpPayload(host, port, data.copyOfRange(pos, length))
    }

    private fun wrapUdpHeader(addr: InetAddress, port: Int, data: ByteArray, length: Int): ByteArray {
        val rawAddr = addr.address
        val isIpv6 = rawAddr.size == 16
        val out = ByteArrayOutputStream(length + 24)
        out.write(byteArrayOf(0, 0, 0, if (isIpv6) 0x04 else 0x01))
        out.write(rawAddr)
        out.write(ByteBuffer.allocate(2).putShort(port.toShort()).array())
        out.write(data, 0, length)
        return out.toByteArray()
    }

    companion object {
        private const val TAG = "LocalSocks5Server"
    }
}
