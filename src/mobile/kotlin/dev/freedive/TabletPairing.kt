package dev.freedive

import android.graphics.Bitmap
import android.graphics.Color
import android.os.SystemClock
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import java.security.MessageDigest
import java.security.SecureRandom

/** Only the challenge is displayed. Neither the proof nor a device credential leaves in the QR. */
internal class TabletPairing(
    val proof: String = SecureRandom().generateSeed(32).hex(),
    val expires: String = (System.currentTimeMillis() / 1000 + 300).toString(),
    val accepted: String? = null
) {
    data class Offer(val id: String, val practice: String, val owner: String, val shared: Boolean)
    private val deadline = SystemClock.elapsedRealtime() + 300_000
    val expired get() = SystemClock.elapsedRealtime() >= deadline || System.currentTimeMillis() / 1000 >= expires.toLong()
    var offer: Offer? = null
    var problem = ""

    val image by lazy {
        val challenge = MessageDigest.getInstance("SHA-256").digest("qr:$expires:$proof".toByteArray()).hex()
        val matrix = QRCodeWriter().encode("belay-tablet:1:$expires:$challenge", BarcodeFormat.QR_CODE, 600, 600)
        val pixels = IntArray(matrix.width * matrix.height) {
            if (matrix[it % matrix.width, it / matrix.width]) Color.BLACK else Color.WHITE
        }
        Bitmap.createBitmap(pixels, matrix.width, matrix.height, Bitmap.Config.RGB_565)
    }
}

private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }
