package com.example.tvadblocker

import android.content.Intent
import android.net.VpnService
import android.os.ParcelFileDescriptor
import android.util.Log
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import kotlin.concurrent.thread

class AdBlockVpnService : VpnService() {

    private var vpnInterface: ParcelFileDescriptor? = null
    @Volatile private var isRunning = false

    private val blockedDomains = hashSetOf(
        "doubleclick.net",
        "googleads.g.doubleclick.net",
        "pagead2.googlesyndication.com",
        "adservice.google.com",
        "ads.pubmatic.com",
        "samsungads.com"
    )

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "STOP") {
            stopVpn()
            return START_NOT_STICKY
        }
        startVpn()
        return START_STICKY
    }

    private fun startVpn() {
        if (isRunning) return

        val builder = Builder()
            .setSession("TVAdBlocker")
            .addAddress("192.0.2.111", 32)
            .addDnsServer("192.0.2.1")
            .addRoute("192.0.2.1", 32)

        vpnInterface = builder.establish() ?: return
        isRunning = true

        thread(start = true) { runPacketLoop() }
    }

    private fun runPacketLoop() {
        val fd = vpnInterface?.fileDescriptor ?: return
        val input = FileInputStream(fd)
        val output = FileOutputStream(fd)
        val buffer = ByteArray(32767)

        while (isRunning) {
            try {
                val length = input.read(buffer)
                if (length <= 0) continue

                val ipVersion = (buffer[0].toInt() shr 4) and 0x0F
                val protocol = buffer[9].toInt() and 0xFF
                if (ipVersion != 4 || protocol != 17) continue

                val ipHeaderLen = (buffer[0].toInt() and 0x0F) * 4
                val dnsStart = ipHeaderLen + 8
                if (length <= dnsStart + 12) continue

                val dnsPayload = buffer.copyOfRange(dnsStart, length)
                val domain = extractDomainName(dnsPayload)

                val dnsResponse = if (isBlocked(domain)) {
                    Log.d("TVAdBlocker", "BLOCKED: $domain")
                    buildBlockedDnsResponse(dnsPayload)
                } else {
                    forwardDnsQuery(dnsPayload)
                }

                if (dnsResponse != null) {
                    val responsePacket = buildUdpIpResponse(buffer, ipHeaderLen, dnsResponse)
                    output.write(responsePacket)
                }
            } catch (e: Exception) {
                if (isRunning) Log.e("TVAdBlocker", "Packet error: ${e.message}")
            }
        }
    }

    private fun isBlocked(domain: String): Boolean {
        val clean = domain.lowercase()
        return blockedDomains.any { clean == it || clean.endsWith(".$it") }
    }

    private fun extractDomainName(dns: ByteArray): String {
        val sb = StringBuilder()
        var pos = 12
        while (pos < dns.size) {
            val len = dns[pos].toInt() and 0xFF
            if (len == 0) break
            if (sb.isNotEmpty()) sb.append('.')
            pos++
            for (i in 0 until len) {
                if (pos + i < dns.size) sb.append(dns[pos + i].toInt().toChar())
            }
            pos += len
        }
        return sb.toString()
    }

    private fun buildBlockedDnsResponse(query: ByteArray): ByteArray {
        val resp = query.copyOf()
        resp[2] = (resp[2].toInt() or 0x80).toByte()
        resp[3] = ((resp[3].toInt() and 0xF0) or 0x83).toByte()
        return resp
    }

    private fun forwardDnsQuery(query: ByteArray): ByteArray? {
        val socket = DatagramSocket()
        return try {
            protect(socket)
            socket.soTimeout = 3000
            val upstream = InetAddress.getByName("8.8.8.8")
            socket.send(DatagramPacket(query, query.size, upstream, 53))

            val respBuf = ByteArray(4096)
            val respPacket = DatagramPacket(respBuf, respBuf.size)
            socket.receive(respPacket)
            respBuf.copyOf(respPacket.length)
        } catch (e: Exception) {
            null
        } finally {
            socket.close()
        }
    }

    private fun buildUdpIpResponse(req: ByteArray, ipLen: Int, dnsResp: ByteArray): ByteArray {
        val totalLen = ipLen + 8 + dnsResp.size
        val packet = ByteArray(totalLen)

        System.arraycopy(req, 0, packet, 0, ipLen)
        System.arraycopy(req, 16, packet, 12, 4)
        System.arraycopy(req, 12, packet, 16, 4)

        packet[2] = (totalLen shr 8).toByte()
        packet[3] = (totalLen and 0xFF).toByte()
        packet[10] = 0
        packet[11] = 0
        val checksum = calculateChecksum(packet, ipLen)
        packet[10] = (checksum shr 8).toByte()
        packet[11] = (checksum and 0xFF).toByte()

        val udpLen = 8 + dnsResp.size
        packet[ipLen] = req[ipLen + 2]
        packet[ipLen + 1] = req[ipLen + 3]
        packet[ipLen + 2] = req[ipLen]
        packet[ipLen + 3] = req[ipLen + 1]
        packet[ipLen + 4] = (udpLen shr 8).toByte()
        packet[ipLen + 5] = (udpLen and 0xFF).toByte()
        packet[ipLen + 6] = 0
        packet[ipLen + 7] = 0

        System.arraycopy(dnsResp, 0, packet, ipLen + 8, dnsResp.size)
        return packet
    }

    private fun calculateChecksum(buf: ByteArray, len: Int): Int {
        var sum = 0
        var i = 0
        while (i < len) {
            val word = ((buf[i].toInt() and 0xFF) shl 8) or (buf[i + 1].toInt() and 0xFF)
            sum += word
            i += 2
        }
        while (sum shr 16 != 0) sum = (sum and 0xFFFF) + (sum shr 16)
        return sum.inv() and 0xFFFF
    }

    private fun stopVpn() {
        isRunning = false
        vpnInterface?.close()
        vpnInterface = null
        stopSelf()
    }

    override fun onDestroy() {
        stopVpn()
        super.onDestroy()
    }
}
