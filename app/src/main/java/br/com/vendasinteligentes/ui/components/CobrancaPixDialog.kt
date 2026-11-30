package br.com.vendasinteligentes.ui.components

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import br.com.vendasinteligentes.data.local.entity.StatusCobranca
import br.com.vendasinteligentes.data.local.model.CobrancaComCliente
import br.com.vendasinteligentes.ui.theme.ErroVermelho
import br.com.vendasinteligentes.ui.theme.PrimariaVerde
import br.com.vendasinteligentes.util.Formatters

/** Mostra o QR Pix de uma cobrança, com copia e cola, compartilhamento e baixa manual. */
@Composable
fun CobrancaPixDialog(
    item: CobrancaComCliente,
    onRecebi: () -> Unit,
    onCancelarCobranca: () -> Unit,
    onFechar: () -> Unit
) {
    val cobranca = item.cobranca
    val contexto = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var confirmarRecebi by remember { mutableStateOf(false) }

    val referencia = cobranca.vendaId?.let { "Venda #$it" } ?: "Dívida total"
    val valor = Formatters.formatarMoeda(cobranca.valorCentavos)

    AlertDialog(
        onDismissRequest = onFechar,
        title = { Text("Cobrar via Pix", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("${item.cliente.nome} · $referencia", style = MaterialTheme.typography.bodyMedium)
                Text(valor, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)

                when (cobranca.status) {
                    StatusCobranca.PENDENTE -> {
                        QrCodeImage(cobranca.payload)
                        Text(
                            "Aguardando o Pix. Quando a notificação do Nubank chegar, o pagamento é lançado sozinho.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = {
                                clipboard.setText(AnnotatedString(cobranca.payload))
                                Toast.makeText(contexto, "Código Pix copiado", Toast.LENGTH_SHORT).show()
                            }) { Text("Copiar código") }
                            OutlinedButton(onClick = {
                                val envio = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(
                                        Intent.EXTRA_TEXT,
                                        "Olá, ${item.cliente.nome}! Segue o Pix de $valor ($referencia).\n\n" +
                                            "Pix copia e cola:\n${cobranca.payload}"
                                    )
                                }
                                contexto.startActivity(Intent.createChooser(envio, "Enviar cobrança"))
                            }) {
                                Icon(Icons.Default.Share, contentDescription = null)
                                Text(" Enviar")
                            }
                        }
                        Text(
                            "ID da cobrança: ${cobranca.txid}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    StatusCobranca.PAGA -> StatusCard(
                        "Pago em ${cobranca.dataHoraPagamento?.let { Formatters.formatarDataHora(it) } ?: "-"}",
                        PrimariaVerde
                    )
                    StatusCobranca.CANCELADA -> StatusCard("Cobrança cancelada", ErroVermelho)
                }
            }
        },
        confirmButton = {
            if (cobranca.status == StatusCobranca.PENDENTE) {
                TextButton(onClick = { confirmarRecebi = true }) { Text("Recebi") }
            } else {
                TextButton(onClick = onFechar) { Text("Fechar") }
            }
        },
        dismissButton = {
            if (cobranca.status == StatusCobranca.PENDENTE) {
                Row {
                    TextButton(onClick = onCancelarCobranca) { Text("Cancelar cobrança", color = ErroVermelho) }
                    TextButton(onClick = onFechar) { Text("Fechar") }
                }
            }
        }
    )

    if (confirmarRecebi) {
        AlertDialog(
            onDismissRequest = { confirmarRecebi = false },
            title = { Text("Registrar recebimento?") },
            text = { Text("Lançar $valor como pago por ${item.cliente.nome} ($referencia)? Use só se o Pix já caiu e não foi registrado sozinho.") },
            confirmButton = {
                TextButton(onClick = { confirmarRecebi = false; onRecebi() }) { Text("Registrar") }
            },
            dismissButton = {
                TextButton(onClick = { confirmarRecebi = false }) { Text("Voltar") }
            }
        )
    }
}

@Composable
private fun StatusCard(texto: String, cor: androidx.compose.ui.graphics.Color) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(8.dp),
        colors = CardDefaults.cardColors(containerColor = cor.copy(alpha = 0.12f))
    ) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = cor)
            Text("  $texto", fontWeight = FontWeight.Bold, color = cor)
        }
    }
}
