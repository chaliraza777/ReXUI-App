package com.rexui.app

import android.graphics.Bitmap
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter

object Qr {
    fun make(text: String, size: Int): Bitmap {
        val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, mapOf(EncodeHintType.MARGIN to 1))
        val px = IntArray(size * size)
        for (y in 0 until size) for (x in 0 until size) px[y * size + x] = if (m.get(x, y)) -0x1000000 else -0x1
        val b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        b.setPixels(px, 0, size, 0, 0, size, size)
        return b
    }
}
