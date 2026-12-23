package com.piggyemul.n3ds.netplay

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.URL

/**
 * 공유기 UPnP(IGD)로 방 포트를 자동으로 열고 닫는다. 방을 만들 때만 쓰고, 스레드·소켓을 남기지 않는다.
 * 순서: SSDP로 공유기 찾기 → 장치 설명 XML에서 WANIPConnection/WANPPPConnection 제어 주소 → SOAP AddPortMapping.
 * 모두 네트워크를 쓰므로 UI 스레드에서 부르지 말 것.
 */
class Upnp private constructor(private val control: String, private val service: String) {
    companion object {
        private val SERVICES = listOf(
            "urn:schemas-upnp-org:service:WANIPConnection:2",
            "urn:schemas-upnp-org:service:WANIPConnection:1",
            "urn:schemas-upnp-org:service:WANPPPConnection:1",
        )

        /** 공유기를 찾는다(최대 약 3초). 없으면 null. */
        fun find(): Upnp? {
            val locations = LinkedHashSet<String>()
            try {
                DatagramSocket().use { socket ->
                    socket.soTimeout = 1500
                    val group = InetSocketAddress(InetAddress.getByName("239.255.255.250"), 1900)
                    for (target in listOf("urn:schemas-upnp-org:device:InternetGatewayDevice:1", "urn:schemas-upnp-org:device:InternetGatewayDevice:2")) {
                        val req = "M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nMAN: \"ssdp:discover\"\r\nMX: 1\r\nST: $target\r\n\r\n".toByteArray()
                        socket.send(DatagramPacket(req, req.size, group))
                    }
                    val buf = ByteArray(2048)
                    val end = System.currentTimeMillis() + 2500
                    while (System.currentTimeMillis() < end) {
                        val p = DatagramPacket(buf, buf.size)
                        try { socket.receive(p) } catch (_: java.net.SocketTimeoutException) { break }
                        String(p.data, 0, p.length).lines().firstOrNull { it.startsWith("location:", true) }
                            ?.substringAfter(':')?.trim()?.let { locations.add(it) }
                    }
                }
            } catch (_: Exception) {}
            for (loc in locations) {
                val xml = get(loc) ?: continue
                for (svc in SERVICES) {
                    val at = xml.indexOf(svc)
                    if (at < 0) continue
                    val ctl = Regex("<controlURL>\\s*([^<]+?)\\s*</controlURL>").find(xml, at)?.groupValues?.get(1) ?: continue
                    return Upnp(URL(URL(loc), ctl).toString(), svc)
                }
            }
            return null
        }

        private fun get(url: String): String? = try {
            (URL(url).openConnection() as HttpURLConnection).run {
                connectTimeout = 2000; readTimeout = 2000
                inputStream.use { it.readBytes().toString(Charsets.UTF_8) }.also { disconnect() }
            }
        } catch (_: Exception) { null }

        private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
    }

    /** SOAP 호출. 성공하면 응답 본문, 실패하면 null(오류 코드는 lastError). */
    var lastError: String? = null
        private set

    private fun call(action: String, args: List<Pair<String, String>>): String? {
        val body = buildString {
            append("<?xml version=\"1.0\"?><s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\"><s:Body>")
            append("<u:$action xmlns:u=\"$service\">")
            for ((k, v) in args) append("<$k>${esc(v)}</$k>")
            append("</u:$action></s:Body></s:Envelope>")
        }.toByteArray()
        return try {
            val c = URL(control).openConnection() as HttpURLConnection
            c.connectTimeout = 3000; c.readTimeout = 3000
            c.requestMethod = "POST"; c.doOutput = true
            c.setRequestProperty("Content-Type", "text/xml; charset=\"utf-8\"")
            c.setRequestProperty("SOAPAction", "\"$service#$action\"")
            c.outputStream.use { it.write(body) }
            val ok = c.responseCode in 200..299
            val text = (if (ok) c.inputStream else c.errorStream)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: ""
            c.disconnect()
            if (ok) text else { lastError = Regex("<errorCode>(\\d+)</errorCode>").find(text)?.groupValues?.get(1) ?: c.responseCode.toString(); null }
        } catch (e: Exception) { lastError = e.javaClass.simpleName; null }
    }

    /** 공유기가 아는 공인 IP(통신사 NAT 뒤면 사설 주소일 수 있음). */
    fun externalIp(): String? = call("GetExternalIPAddress", emptyList())
        ?.let { Regex("<NewExternalIPAddress>([^<]*)</NewExternalIPAddress>").find(it)?.groupValues?.get(1) }?.takeIf { it.isNotBlank() }

    /** UDP 포트 열기. 기한 있는 것(2시간)을 먼저, 공유기가 영구만 받으면(725) 영구로. */
    fun open(port: Int, localIp: String): Boolean {
        fun add(lease: Int) = call("AddPortMapping", listOf(
            "NewRemoteHost" to "", "NewExternalPort" to port.toString(), "NewProtocol" to "UDP",
            "NewInternalPort" to port.toString(), "NewInternalClient" to localIp, "NewEnabled" to "1",
            "NewPortMappingDescription" to "Piggy DDDS", "NewLeaseDuration" to lease.toString(),
        )) != null
        return add(7200) || (lastError == "725" && add(0))
    }

    fun close(port: Int) {
        call("DeletePortMapping", listOf("NewRemoteHost" to "", "NewExternalPort" to port.toString(), "NewProtocol" to "UDP"))
    }
}
