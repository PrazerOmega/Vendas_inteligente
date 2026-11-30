package br.com.vendasinteligentes.data.ocr

import android.content.Context
import android.net.Uri
import br.com.vendasinteligentes.domain.compra.TrechoOcr
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Lê o texto de uma foto no próprio aparelho (ML Kit). A foto não sai do celular. */
class LeitorTextoImagem(private val context: Context) {

    suspend fun ler(uri: Uri): List<TrechoOcr> {
        // fromFilePath já corrige a rotação da foto (EXIF)
        val imagem = InputImage.fromFilePath(context, uri)
        val reconhecedor = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            val texto = suspendCancellableCoroutine<Text> { cont ->
                reconhecedor.process(imagem)
                    .addOnSuccessListener { cont.resume(it) }
                    .addOnFailureListener { cont.resumeWithException(it) }
            }
            return texto.textBlocks.flatMap { bloco ->
                bloco.lines.mapNotNull { linha ->
                    linha.boundingBox?.let { TrechoOcr(linha.text, it.left, it.top, it.right, it.bottom) }
                }
            }
        } finally {
            reconhecedor.close()
            // Foto tirada pelo app (cache): não precisa ficar guardada
            if (uri.authority == "${context.packageName}.fotos") {
                runCatching { context.contentResolver.delete(uri, null, null) }
            }
        }
    }
}
