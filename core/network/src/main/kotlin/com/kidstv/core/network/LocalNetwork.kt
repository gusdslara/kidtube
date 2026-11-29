package com.kidstv.core.network

import android.graphics.Bitmap
import android.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import java.net.Inet4Address
import java.net.NetworkInterface

object LocalNetwork {
    /** The device's LAN IPv4 (Wi-Fi/Ethernet first), for the Parents' panel URL. */
    fun ipv4Address(): String? = runCatching {
        NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            .filter { it.isUp && !it.isLoopback && !it.isVirtual }
            .flatMap { intf ->
                intf.inetAddresses.toList().filterIsInstance<Inet4Address>().filter { !it.isLoopbackAddress }.mapNotNull { addr ->
                    val ip = addr.hostAddress ?: return@mapNotNull null
                    val priority = when {
                        intf.name.startsWith("wlan") || intf.name.startsWith("eth") -> 0
                        ip.startsWith("192.168.") -> 1
                        ip.startsWith("10.") -> 2
                        else -> 3
                    }
                    priority to ip
                }
            }
            .minByOrNull { it.first }?.second
    }.getOrNull()
}

object QrCodes {
    fun bitmap(content: String, sizePx: Int = 640): Bitmap? = runCatching {
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, mapOf(EncodeHintType.MARGIN to 1))
        val pixels = IntArray(sizePx * sizePx) { i -> if (matrix[i % sizePx, i / sizePx]) Color.BLACK else Color.WHITE }
        Bitmap.createBitmap(pixels, sizePx, sizePx, Bitmap.Config.RGB_565)
    }.getOrNull()
}
