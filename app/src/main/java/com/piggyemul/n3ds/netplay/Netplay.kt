package com.piggyemul.n3ds.netplay

import com.piggyemul.n3ds.L

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.piggyemul.n3ds.az.AzNative
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.URL

/**
 * 와이파이 통신(일반 실행, 게임 프로세스 :az). Azahar 방 방식이라 리컴파일 실행·Azahar와도 같은 방에 들어갈 수 있다.
 * - 방 만들기: 이 기기에 방을 열고(포트 기본 24872, UDP), UPnP로 공유기 포트를 자동으로 열어 본다.
 * - 같은 와이파이 찾기: 방장이 1초마다 알림 패킷(BEACON_PORT)을 뿌리고, 찾는 쪽은 찾기 화면에서만 듣는다.
 * 안 쓰면 스레드·소켓이 하나도 없다: 알림 스레드는 방을 연 동안만, 듣기는 찾기 화면에 있는 동안만.
 */
object Netplay {
    const val PORT = 24872
    private const val BEACON_PORT = 24870
    private const val MAGIC = "PIGGYROOM1"

    class Found(val name: String, val address: String, val port: Int, val locked: Boolean, val game: String, val players: String)

    private val main = Handler(Looper.getMainLooper())
    private var app: Context? = null

    // 지금 방 정보(방장일 때)
    var roomName = ""; private set
    var roomPort = PORT; private set
    var hasPassword = false; private set
    var localIp: String? = null; private set
    var publicIp: String? = null; private set
    /** UPnP 결과 안내 문구(방장일 때) */
    var upnpNote = ""; private set
    var joinedAddress = ""; private set
    private var upnp: Upnp? = null
    private var upnpPort = 0
    @Volatile private var beacon: Thread? = null

    fun attach(context: Context) { app = context.applicationContext }

    fun state() = try { AzNative.netState() } catch (_: Throwable) { 0 }

    fun members(): List<Pair<String, String>> = try {
        AzNative.netMembers().map { it.substringBefore('\t') to it.substringAfter('\t', "") }
    } catch (_: Throwable) { emptyList() }

    /** 와이파이(또는 유선)에 연결돼 있나 */
    fun onWifi(context: Context): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    }

    /** 이 기기의 와이파이 IPv4와 그 망의 브로드캐스트 주소 */
    private fun lan(context: Context): Pair<String, InetAddress?>? {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return null
        val lp = cm.getLinkProperties(cm.activeNetwork) ?: return null
        val la = lp.linkAddresses.firstOrNull { it.address is Inet4Address } ?: return null
        val ip = la.address.address
        val bits = la.prefixLength
        val mask = if (bits == 0) 0 else -1 shl (32 - bits)
        val v = ((ip[0].toInt() and 255) shl 24) or ((ip[1].toInt() and 255) shl 16) or ((ip[2].toInt() and 255) shl 8) or (ip[3].toInt() and 255)
        val b = v or mask.inv()
        val bcast = InetAddress.getByAddress(byteArrayOf((b ushr 24).toByte(), (b ushr 16).toByte(), (b ushr 8).toByte(), b.toByte()))
        return la.address.hostAddress!! to bcast
    }

    fun message(code: Int, port: Int = PORT): String = when (code) {
        0 -> L.t("됐어요")
        1 -> L.t("통신을 준비하지 못했어요. 게임을 다시 켜 주세요.")
        2 -> L.t("이미 방에 있어요.")
        3 -> L.f("방을 열지 못했어요. 포트 {0} 를 다른 앱이 쓰고 있을 수 있어요.", port)
        4 -> L.t("방에서 응답이 없어요. 주소·포트를 확인하고, 인터넷으로 들어간다면 방장 쪽 포트가 열려 있어야 해요.")
        100 -> L.t("연결이 끊겼어요.")
        101 -> L.t("방장이 내보냈어요.")
        103 -> L.t("같은 사용자 이름이 방에 있어요. 설정 › 시스템 › 사용자 이름을 바꿔 주세요.")
        104 -> L.t("같은 MAC 주소를 쓰는 사람이 방에 있어요.")
        105 -> L.t("같은 본체 ID를 쓰는 사람이 방에 있어요.")
        106 -> L.t("방 버전이 달라요(에뮬레이터 버전이 너무 차이 나요).")
        107 -> L.t("비밀번호가 틀렸어요.")
        108 -> L.t("방에 연결하지 못했어요. 주소·포트와 방장 쪽 포트 열림을 확인하세요.")
        109 -> L.t("방이 꽉 찼어요.")
        110 -> L.t("이 방에서 차단됐어요.")
        else -> L.f("알 수 없는 오류예요({0}).", code)
    }

    /** 방 만들기. 오래 걸리니 백그라운드에서. 결과 코드(0 성공). */
    fun create(context: Context, name: String, password: String, max: Int, port: Int, nickname: String, game: String, gameId: Long): Int {
        attach(context)
        val code = AzNative.netCreate(port, name, password, max, nickname, game, gameId)
        if (code != 0) return code
        roomName = name; roomPort = port; hasPassword = password.isNotEmpty(); joinedAddress = ""
        val lan = lan(context)
        localIp = lan?.first
        // 공유기 포트 자동 열기 → 안 되면 포트포워드/DMZ 안내
        val gw = Upnp.find()
        val opened = gw != null && localIp != null && gw.open(port, localIp!!)
        if (opened) { upnp = gw; upnpPort = port }
        val routerIp = gw?.externalIp()
        publicIp = fetchPublicIp() ?: routerIp
        upnpNote = when {
            gw == null -> L.f("공유기 UPnP를 찾지 못했어요. 인터넷으로 받으려면 공유기 설정에서 포트포워드(UDP {0} → {1})나 DMZ로 이 기기를 열어 주세요.", port, localIp ?: L.t("이 기기"))
            !opened -> L.f("공유기가 포트 자동 열기를 거절했어요({0}). 공유기 설정에서 포트포워드(UDP {1} → {2})나 DMZ를 해 주세요.", gw.lastError, port, localIp)
            routerIp != null && publicIp != null && routerIp != publicIp ->
                L.t("포트는 열었지만 공유기 바깥에 통신사 공유기(NAT)가 또 있어요. 인터넷으로는 들어오기 어려울 수 있어요. 같은 와이파이에서는 돼요.")
            else -> L.t("공유기 포트를 자동으로 열었어요(UPnP). 인터넷 친구는 아래 공인 주소로 들어오면 돼요.")
        }
        startBeacon(context, nickname)
        return 0
    }

    fun join(context: Context, address: String, port: Int, nickname: String, password: String): Int {
        attach(context)
        val code = AzNative.netJoin(address, port, nickname, password)
        if (code == 0) joinedAddress = "${address}:${port}"
        return code
    }

    /** 방 나가기(방장이면 방 닫기). 포트 닫기·알림 스레드 정리까지. 네트워크를 쓰니 백그라운드에서. */
    fun leave() {
        stopBeacon()
        try { AzNative.netLeave() } catch (_: Throwable) {}
        val gw = upnp; val p = upnpPort
        upnp = null; upnpPort = 0
        if (gw != null) try { gw.close(p) } catch (_: Exception) {}
        roomName = ""; publicIp = null; localIp = null; upnpNote = ""; joinedAddress = ""
    }

    private fun fetchPublicIp(): String? = try {
        (URL("https://api.ipify.org").openConnection() as java.net.HttpURLConnection).run {
            connectTimeout = 3000; readTimeout = 3000
            inputStream.use { it.readBytes().toString(Charsets.US_ASCII).trim() }.also { disconnect() }
        }.takeIf { it.matches(Regex("[0-9.]{7,15}")) }
    } catch (_: Exception) { null }

    // ── 같은 와이파이 알림 ──

    private fun startBeacon(context: Context, nickname: String) {
        stopBeacon()
        val t = Thread({
            try {
                DatagramSocket().use { socket ->
                    socket.broadcast = true
                    val all = InetAddress.getByName("255.255.255.255")
                    while (beacon === Thread.currentThread() && state() == 3) {
                        val text = listOf(MAGIC, roomName, roomPort, if (hasPassword) 1 else 0, nickname, "${members().size}").joinToString("\n").toByteArray()
                        val targets = listOfNotNull(lan(context)?.second, all).distinct()
                        for (to in targets) try { socket.send(DatagramPacket(text, text.size, to, BEACON_PORT)) } catch (_: Exception) {}
                        Thread.sleep(1000)
                    }
                }
            } catch (_: Exception) {}
        }, "piggy-beacon")
        beacon = t
        t.isDaemon = true
        t.start()
    }

    private fun stopBeacon() { beacon = null }

    /** 같은 와이파이의 방을 seconds초 동안 듣는다(찾기 화면에서만, 백그라운드에서). */
    fun scan(context: Context, millis: Long): List<Found> {
        val found = LinkedHashMap<String, Found>()
        val wifi = context.applicationContext.getSystemService(android.net.wifi.WifiManager::class.java)
        val lock = try { wifi?.createMulticastLock("piggy-scan")?.apply { setReferenceCounted(false); acquire() } } catch (_: Exception) { null }
        try {
            DatagramSocket(null).use { socket ->
                socket.reuseAddress = true
                socket.broadcast = true
                socket.bind(java.net.InetSocketAddress(BEACON_PORT))
                socket.soTimeout = 300
                val mine = lan(context)?.first
                val buf = ByteArray(1024)
                val end = System.currentTimeMillis() + millis
                while (System.currentTimeMillis() < end) {
                    val p = DatagramPacket(buf, buf.size)
                    try { socket.receive(p) } catch (_: java.net.SocketTimeoutException) { continue }
                    val f = String(p.data, 0, p.length).split('\n')
                    if (f.size < 6 || f[0] != MAGIC) continue
                    val from = p.address.hostAddress ?: continue
                    if (from == mine) continue
                    val port = f[2].toIntOrNull() ?: continue
                    found["${from}:${port}"] = Found(f[1], from, port, f[3] == "1", f[4], f[5])
                }
            }
        } catch (_: Exception) {
        } finally { try { lock?.release() } catch (_: Exception) {} }
        return found.values.toList()
    }

    // ── 방 소식 알림 ──

    fun event(type: Int, nickname: String) {
        val ctx = app ?: return
        val text = when (type) {
            1 -> L.f("{0} 님이 들어왔어요", nickname)
            2 -> L.f("{0} 님이 나갔어요", nickname)
            3 -> L.t("방 연결이 끊겼어요")
            4 -> L.t("방장이 나를 내보냈어요")
            else -> return
        }
        if (type >= 3) Thread { leave() }.start()
        main.post {
            Toast.makeText(ctx, text, Toast.LENGTH_SHORT).show()
            val nm = ctx.getSystemService(NotificationManager::class.java) ?: return@post
            nm.createNotificationChannel(NotificationChannel("netplay", L.t("와이파이 통신"), NotificationManager.IMPORTANCE_DEFAULT))
            val n = android.app.Notification.Builder(ctx, "netplay")
                .setSmallIcon(android.R.drawable.stat_notify_chat)
                .setContentTitle(L.t("와이파이 통신"))
                .setContentText(text)
                .setAutoCancel(true)
                .setTimeoutAfter(15000)
                .build()
            try { nm.notify(4100 + type, n) } catch (_: SecurityException) {}
        }
    }
}
