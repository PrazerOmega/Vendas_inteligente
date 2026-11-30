package br.com.vendasinteligentes.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

/** Desenha [conteudo] como QR code. Fundo sempre branco para os apps de banco lerem bem, inclusive no tema escuro. */
@Composable
fun QrCodeImage(conteudo: String, modifier: Modifier = Modifier, tamanho: Dp = 240.dp) {
    val bitmap = remember(conteudo) { gerarQrBitmap(conteudo) }
    Image(
        bitmap = bitmap,
        contentDescription = "QR code Pix",
        filterQuality = FilterQuality.None, // mantém os módulos nítidos ao ampliar
        modifier = modifier
            .size(tamanho)
            .background(Color.White)
    )
}

fun gerarQrBitmap(conteudo: String): ImageBitmap {
    val hints = mapOf(
        EncodeHintType.MARGIN to 2,
        EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
        EncodeHintType.CHARACTER_SET to "UTF-8"
    )
    // Tamanho 0: um pixel por módulo; a ampliação fica por conta do Image
    val matriz = QRCodeWriter().encode(conteudo, BarcodeFormat.QR_CODE, 0, 0, hints)
    val largura = matriz.width
    val altura = matriz.height
    val pixels = IntArray(largura * altura) { i ->
        if (matriz[i % largura, i / largura]) android.graphics.Color.BLACK else android.graphics.Color.WHITE
    }
    return Bitmap.createBitmap(pixels, largura, altura, Bitmap.Config.ARGB_8888).asImageBitmap()
}
