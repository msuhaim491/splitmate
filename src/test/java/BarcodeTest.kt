package dev.suhaim.splitmate

import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.google.zxing.qrcode.QRCodeWriter
import org.junit.Assert.assertEquals
import org.junit.Test

class BarcodeTest {
    @Test fun scanGeneratedQr() {
        val sample = example()
        val bits = QRCodeWriter().encode(Exchange.invite(sample),BarcodeFormat.QR_CODE,900,900)
        val pixels = IntArray(900*900) { if (bits[it%900,it/900]) 0xff000000.toInt() else -1 }
        val input = BinaryBitmap(HybridBinarizer(RGBLuminanceSource(900,900,pixels)))
        assertEquals(sample, Exchange.read(QRCodeReader().decode(input).text))
    }
}
