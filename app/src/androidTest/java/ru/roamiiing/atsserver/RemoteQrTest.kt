package ru.roamiiing.atsserver

import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import org.junit.Assert.assertEquals
import org.junit.Test

class RemoteQrTest {
    @Test fun changingAddressUpdatesQrAndPreservesId() {
        val id = "32edf4ba-e01b-4b6a-9b99-933b74d0a956"
        for (address in listOf("192.168.1.25:8888", "10.0.0.17:8888")) {
            val qr = remoteQr(address, id)
            val pixels = IntArray(qr.width * qr.height)
            qr.getPixels(pixels, 0, qr.width, 0, 0, qr.width, qr.height)
            val image = RGBLuminanceSource(qr.width, qr.height, pixels)
            val decoded = QRCodeReader().decode(BinaryBitmap(HybridBinarizer(image)))
            assertEquals("$REMOTE_ORIGIN/#tv=$address&id=$id", decoded.text)
        }
    }
}
