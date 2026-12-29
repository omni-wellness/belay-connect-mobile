package dev.freedive

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.Executors

/** No listener, arbitrary origin, remote code, screen text or USB authority on this transport.
 * Each new task is acquired once. A restart may deliver the journaled result, never the action.
 */
internal object Hosted {
    private const val API = "/api/agent-hub/viewer/tablet/exchange"
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private lateinit var store: SharedPreferences
    private var busy = false
    private var generation = 0
    var message = ""
        private set
    private val token get() = store.getString("token", null)
    val device get() = store.getString("device", null)
    val enabled get() = device != null && store.getBoolean("enabled", false)
    val activeId get() = store.getString("ticket", null)
    private var current: String? = null
    private val poll = Runnable { cycle() }

    fun init(ctx: Context) {
        store = ctx.getSharedPreferences("routine", Context.MODE_PRIVATE)
        store.getString("qrTarget", null)?.let {
            pairing = TabletPairing(store.getString("qrProof", null)!!, store.getString("qrExpiry", null)!!, it)
        }
    }

    private fun save(edit: SharedPreferences.Editor.() -> Unit) {
        check(store.edit().apply(edit).commit())
    }

    fun schedule(delay: Long = 500) {
        main.removeCallbacks(poll)
        if (pairing != null) {
            main.removeCallbacks(checkQr)
            main.postDelayed(checkQr, delay)
        }
        if (device != null && (enabled || activeId != null)) main.postDelayed(poll, delay)
    }

    private fun update(note: String) {
        if (note == message) return
        message = note
        Desk.activity?.render()
    }

    private fun post(secret: String, mode: String, data: JSONObject): JSONObject {
        val origin = when (mode) {
            "main" -> "https://api.omni-wellness.org"
            "dev" -> "https://api.dev.omni-wellness.org"
            "test" -> { check(BuildConfig.DEBUG); "http://127.0.0.1:38691" }
            else -> error("Connection unavailable")
        }
        val connection = URL(origin + API).openConnection() as HttpURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 5000
            connection.readTimeout = 5000
            connection.requestMethod = "POST"
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setRequestProperty("X-Belay-Tablet", secret)
            connection.doOutput = true
            val bytes = data.toString().toByteArray()
            connection.setFixedLengthStreamingMode(bytes.size)
            connection.outputStream.use { it.write(bytes) }
            if (connection.responseCode == 403) return JSONObject().put("denied", true)
            check(connection.responseCode == 200)
            val body = connection.inputStream.bufferedReader().use { reader ->
                val buffer = CharArray(100000)
                var count = 0
                while (count < buffer.size) {
                    val n = reader.read(buffer, count, buffer.size - count)
                    if (n < 0) break
                    count += n
                }
                check(count < buffer.size)
                String(buffer, 0, count)
            }
            return JSONObject(body)
        } finally {
            connection.disconnect()
        }
    }

    var pairing: TabletPairing? = null
        private set
    private val checkQr = Runnable { checkPairing() }

    fun showQr() {
        if (busy || pairing != null || device != null || Desk.pending != null || Desk.review != null ||
            Desk.followUp != null || Desk.activity?.ready() != true) return
        pairing = TabletPairing()
        message = ""
        Desk.activity?.render()
        main.postDelayed(checkQr, 1500)
    }

    fun leaveQr() {
        main.removeCallbacks(checkQr)
        if (pairing?.accepted == null) pairing = null
    }

    fun acceptQr(shown: TabletPairing.Offer) {
        val session = pairing ?: return
        if (busy || session.expired || session.offer !== shown || Desk.activity?.ready() != true ||
            Desk.pending != null || Desk.review != null || device != null) return
        // Persist consent for this exact reservation before the first delivery.
        save {
            putString("qrProof", session.proof)
            putString("qrExpiry", session.expires)
            putString("qrTarget", shown.id)
        }
        pairing = TabletPairing(session.proof, session.expires, shown.id)
        Desk.activity?.render()
        checkPairing()
    }

    private fun checkPairing() {
        main.removeCallbacks(checkQr)
        val session = pairing ?: return
        val target = session.accepted
        if (Desk.activity == null) return
        if (target == null && session.expired) {
            pairing = null
            message = "That QR code expired. Show a new one to try again."
            Desk.activity?.render()
            return
        }
        if (busy || Desk.activity?.ready() != true || session.offer != null) {
            main.postDelayed(checkQr, 1000)
            return
        }
        val mode = when {
            !BuildConfig.DEBUG -> "main"
            BuildConfig.APPLICATION_ID.endsWith(".qrtest") -> "test"
            else -> "dev"
        }
        val body = JSONObject().put("expires", session.expires)
            .put("op", if (target == null) "qr_check" else "qr_link").put("device", target)
        busy = true
        io.execute {
            val response = runCatching { post(session.proof, mode, body) }.getOrNull()
            main.post result@{
                busy = false
                if (pairing !== session) return@result
                val previous = session.problem
                val id = response?.optString("device").orEmpty()
                val key = response?.optString("token").orEmpty()
                session.problem = ""
                when {
                    response == null -> session.problem = "Can’t reach Omni. Retrying…"
                    response.optBoolean("denied") -> {
                        save { remove("qrProof"); remove("qrExpiry"); remove("qrTarget") }
                        pairing = null
                        message = "This code is no longer valid. Show a new code or enter a pairing code."
                    }
                    target != null && id == target && key.matches(Regex("[0-9a-f]{64}")) -> {
                        save {
                            clear()
                            putString("token", key)
                            putString("device", id)
                            putString("mode", mode)
                        }
                        pairing = null
                        message = ""
                    }
                    target != null -> session.problem = "Checking the connection again…"
                    session.expired -> return@result checkPairing()
                    id.matches(Regex("[0-9a-f]{32}")) && response.optString("scope") in listOf("account", "practice") &&
                        response.optString("practice").isNotBlank() ->
                        session.offer = TabletPairing.Offer(id, response.getString("practice"),
                            response.optString("owner"), response.optString("scope") == "practice")
                }
                if (previous != session.problem || session.offer != null || pairing == null) Desk.activity?.render()
                if (pairing === session && Desk.activity != null) main.postDelayed(checkQr, 2500)
            }
        }
    }

    fun pair(code: String) {
        if (pairing != null || device != null || busy || Desk.pending != null || Desk.review != null) return
        val clean = code.trim().lowercase().replace("-", "").replace(" ", "")
        val mode = when {
            clean.startsWith("dev") -> "dev"
            clean.startsWith("test") && BuildConfig.DEBUG -> "test"
            else -> "main"
        }
        val secret = if (mode == "main") clean else clean.removePrefix(mode)
        if (!secret.matches(Regex("[a-f0-9]{20}"))) return update("Check the code in Automations.")
        busy = true
        update("Connecting…")
        io.execute {
            val res = runCatching { post(secret, mode, JSONObject().put("op", "redeem")) }.getOrNull()
            main.post {
                busy = false
                if (res == null || !res.optString("token").matches(Regex("[0-9a-f]{64}")) ||
                    !res.optString("device").matches(Regex("[0-9a-f]{32}"))) {
                    update("Couldn’t connect. Get a new code in Automations.")
                } else {
                    save {
                        putString("token", res.getString("token"))
                        putString("device", res.getString("device"))
                        putString("mode", mode)
                    }
                    update("Check the tablet number in Automations before starting.")
                }
            }
        }
    }

    fun enable(on: Boolean) {
        generation++
        save { putBoolean("enabled", on) }
        if (!on) Desk.interrupt()
        message = ""
        Desk.activity?.render()
        schedule()
    }

    fun disconnect() {
        val key = token ?: return
        val mode = store.getString("mode", "")!!
        enable(false)
        save { clear() }
        Desk.activity?.render()
        io.execute { runCatching { post(key, mode, JSONObject().put("op", "disconnect")) } }
    }

    private fun cycle() {
        if (current != null || busy) return schedule(1000)
        val key = token ?: return
        val id = activeId
        if (id == null && (!enabled || Desk.activity?.ready() != true ||
                TabletControls.active == null || Desk.review != null || Desk.pending != null || Desk.followUp != null)) {
            return schedule(3000)
        }
        val body = if (id == null) JSONObject().put("op", "poll") else
            JSONObject().put("op", "receipt").put("id", id).put("result", Desk.state(id).let {
                if (it == "missing") "unknown" else it
            })
        val epoch = generation
        val mode = store.getString("mode", "")!!
        val sent = SystemClock.elapsedRealtime()
        busy = true
        io.execute {
            val res = runCatching { post(key, mode, body) }.getOrNull()
            main.post {
                busy = false
                if (token != key) return@post
                when {
                    res == null -> update("Can’t reach Belay. We’ll try again.")
                    res.optBoolean("denied") -> {
                        enable(false)
                        main.removeCallbacks(poll)
                        return@post update("Access stopped. Check the link in Automations.")
                    }
                    id != null -> {
                        save { remove("ticket") }
                        if (!res.optBoolean("accepted")) {
                            enable(false)
                            update("Check the last result in Automations before restarting.")
                        }
                    }
                    res.has("id") -> {
                        val ticket = res.optString("id")
                        if (!ticket.matches(Regex("[0-9a-f]{64}"))) return@post enable(false)
                        save { putString("ticket", ticket) }
                        if (epoch == generation && enabled && SystemClock.elapsedRealtime() - sent < 10000) {
                            val started = runCatching {
                                val source = res.getString("body")
                                check(MessageDigest.getInstance("SHA-256").digest(source.toByteArray())
                                    .joinToString("") { "%02x".format(it) } == res.getString("version"))
                                res.put("plan", JSONObject(source))
                                current = ticket
                                Desk.hosted(res)
                            }.getOrDefault(false)
                            if (!started) current = null
                        }
                    }
                    else -> update("")
                }
                schedule(if (activeId != null) 600 else if (mode == "test") 1500 else 15000)
            }
        }
    }

    // Revalidate the server grant immediately before navigating or pressing an effectful control.
    fun checkLive(id: String, reply: (Boolean) -> Unit) {
        val key = token ?: return reply(false)
        val mode = store.getString("mode", "")!!
        val sent = SystemClock.elapsedRealtime()
        io.execute {
            val allowed = runCatching {
                post(key, mode, JSONObject().put("op", "check").put("id", id)).optBoolean("accepted")
            }.getOrDefault(false)
            main.post {
                reply(allowed && token == key && current == id && enabled && SystemClock.elapsedRealtime()-sent < 5000)
            }
        }
    }

    fun finish(id: String, result: String) {
        if (current != id) return
        current = null
        if (result == "interrupted" || result == "unknown") enable(false)
        schedule()
        // Never bring Belay over an unrelated app or a locked device.
        val svc = TabletControls.active as? TabletControls ?: return
        if (svc.root()?.packageName?.toString() != store.getString("target", null)) return
        runCatching {
            svc.startActivity(Intent(svc, MobileActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    fun launched(pkg: String) = save { putString("target", pkg) }
}
