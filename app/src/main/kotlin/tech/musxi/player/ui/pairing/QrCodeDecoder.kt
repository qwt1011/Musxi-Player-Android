package tech.musxi.player.ui.pairing

import android.graphics.Bitmap
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.InvertedLuminanceSource
import com.google.zxing.LuminanceSource
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader

/** Pure open-source ZXing Core QR decoder (Apache-2.0, zero GMS). */
object QrCodeDecoder {
    private val hints = mapOf(
        DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
        DecodeHintType.TRY_HARDER to true,
        DecodeHintType.CHARACTER_SET to "UTF-8",
    )

    fun decodeYuvPlane(yBytes: ByteArray, width: Int, height: Int, rowStride: Int): String? {
        if (width <= 0 || height <= 0 || rowStride < width || yBytes.size < rowStride * (height - 1) + width) {
            return null
        }
        val compact = if (rowStride == width) {
            yBytes
        } else {
            ByteArray(width * height).also { out ->
                for (row in 0 until height) {
                    System.arraycopy(yBytes, row * rowStride, out, row * width, width)
                }
            }
        }
        val source = PlanarYUVLuminanceSource(compact, width, height, 0, 0, width, height, false)
        return decodeSource(source)
    }

    fun decodeBitmap(bitmap: Bitmap): String? {
        val scaled = downscaleIfNeeded(bitmap, maxSide = 1600)
        val width = scaled.width
        val height = scaled.height
        if (width <= 0 || height <= 0) return null
        val pixels = IntArray(width * height)
        scaled.getPixels(pixels, 0, width, 0, 0, width, height)
        if (scaled !== bitmap) scaled.recycle()
        val source = RGBLuminanceSource(width, height, pixels)
        return decodeSource(source)
    }

    private fun decodeSource(source: LuminanceSource): String? {
        val reader = QRCodeReader()
        try {
            return reader.decode(BinaryBitmap(HybridBinarizer(source)), hints).text
        } catch (_: ReaderException) {
            // Fall through to inverted-luminance attempt for dark-theme screenshots.
        }
        return try {
            reader.reset()
            reader.decode(BinaryBitmap(HybridBinarizer(InvertedLuminanceSource(source))), hints).text
        } catch (_: ReaderException) {
            null
        }
    }

    private fun downscaleIfNeeded(bitmap: Bitmap, maxSide: Int): Bitmap {
        val longest = maxOf(bitmap.width, bitmap.height)
        if (longest <= maxSide) return bitmap
        val ratio = maxSide.toFloat() / longest.toFloat()
        val w = (bitmap.width * ratio).toInt().coerceAtLeast(1)
        val h = (bitmap.height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, w, h, true)
    }
}
