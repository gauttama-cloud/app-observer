package ru.gauttama.appobserver.server.distribution.qr

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

/** SVG QR без AWT (headless-safe). */
object QrSvg {
    fun encode(content: String, size: Int = 8): String {
        val hints = mapOf(
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
            EncodeHintType.MARGIN to 1,
            EncodeHintType.CHARACTER_SET to "UTF-8",
        )
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, 0, 0, hints)
        val width = matrix.width
        val height = matrix.height
        val sb = StringBuilder()
        sb.append("""<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 ${width * size} ${height * size}" shape-rendering="crispEdges">""")
        sb.append("""<rect width="100%" height="100%" fill="#fff"/>""")
        for (y in 0 until height) {
            for (x in 0 until width) {
                if (matrix[x, y]) {
                    sb.append("""<rect x="${x * size}" y="${y * size}" width="$size" height="$size" fill="#111"/>""")
                }
            }
        }
        sb.append("</svg>")
        return sb.toString()
    }
}
