package dev.freedive

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.Process
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Only the trusted USB host, never a web link, intent extra or model-controlled shell. */
class MobileProvider : ContentProvider() {
    private val io = Executors.newFixedThreadPool(2)
    private val main = Handler(Looper.getMainLooper())
    private val replies = ConcurrentHashMap<String, CompletableFuture<String>>()

    override fun onCreate(): Boolean {
        Desk.init(requireNotNull(context))
        return true
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (Binder.getCallingUid() != Process.SHELL_UID) throw SecurityException()
        val nonce = uri.pathSegments.single()
        require(nonce.matches(Regex("[0-9a-f]{32}")))
        val pipe = ParcelFileDescriptor.createPipe()
        if (mode == "r") {
            val answer = replies.remove(nonce)
            io.execute {
                runCatching {
                    ParcelFileDescriptor.AutoCloseOutputStream(pipe[1]).use { stream ->
                        val state = answer?.get(5, TimeUnit.SECONDS) ?: "unknown"
                        stream.write(state.toByteArray())
                    }
                }
            }
            return pipe[0]
        }
        val reply = CompletableFuture<String>()
        if (mode !in setOf("w", "wt") || replies.size >= 16 || replies.putIfAbsent(nonce, reply) != null) {
            pipe.forEach { it.close() }
            throw SecurityException()
        }
        main.postDelayed({ replies.remove(nonce, reply) }, 15000)
        io.execute {
            val request = runCatching {
                ParcelFileDescriptor.AutoCloseInputStream(pipe[0]).use { stream ->
                    val bytes = ByteArrayOutputStream()
                    val buffer = ByteArray(1024)
                    while (true) {
                        val n = stream.read(buffer)
                        if (n < 0) break
                        require(bytes.size() + n <= 32768)
                        bytes.write(buffer, 0, n)
                    }
                    JSONObject(bytes.toString("UTF-8"))
                }
            }.getOrNull()
            main.post {
                val result = runCatching { Desk.receive(requireNotNull(request)) }.getOrDefault("refused")
                reply.complete(result)
            }
        }
        return pipe[1]
    }

    override fun getType(uri: Uri): String? = null
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?,
                       selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
}
