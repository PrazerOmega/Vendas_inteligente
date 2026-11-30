package br.com.vendasinteligentes.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import br.com.vendasinteligentes.ui.theme.ErroVermelho
import br.com.vendasinteligentes.util.Formatters

/** Venda escolhida para exclusão, com o que o usuário precisa ver antes de confirmar. */
data class VendaParaExcluir(
    val vendaId: Long,
    val nomeCliente: String,
    val descricao: String,
    val valorCentavos: Long,
    val paga: Boolean
)

@Composable
fun ExcluirVendaDialog(
    venda: VendaParaExcluir,
    onConfirmar: () -> Unit,
    onCancelar: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onCancelar,
        title = { Text("Excluir Venda #${venda.vendaId}?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${venda.nomeCliente} · ${Formatters.formatarMoeda(venda.valorCentavos)}", fontWeight = FontWeight.Bold)
                Text(venda.descricao, style = MaterialTheme.typography.bodySmall)
                Text(
                    "Os itens voltam para o estoque e o valor sai da conta do cliente. " +
                        "Cobranças Pix pendentes desta venda são canceladas.",
                    style = MaterialTheme.typography.bodySmall
                )
                if (venda.paga) {
                    Text(
                        "Esta venda já foi paga. O pagamento não é apagado: ele continua na conta " +
                            "do cliente como crédito.",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Bold,
                        color = ErroVermelho
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirmar) { Text("Excluir", color = ErroVermelho) }
        },
        dismissButton = {
            TextButton(onClick = onCancelar) { Text("Cancelar") }
        }
    )
}

@Composable
fun ExcluirPagamentoDialog(
    nomeCliente: String,
    descricao: String,
    valorCentavos: Long,
    dataHora: Long,
    onConfirmar: () -> Unit,
    onCancelar: () -> Unit
) {
    val ehPix = descricao.startsWith("Pix", ignoreCase = true)
    AlertDialog(
        onDismissRequest = onCancelar,
        title = { Text("Excluir dinheiro recebido?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("$nomeCliente · ${Formatters.formatarMoeda(valorCentavos)}", fontWeight = FontWeight.Bold)
                Text("$descricao · ${Formatters.formatarDataHora(dataHora)}", style = MaterialTheme.typography.bodySmall)
                Text(
                    "O valor volta para a dívida do cliente, e as vendas que esse pagamento " +
                        "tinha quitado voltam a ficar em aberto.",
                    style = MaterialTheme.typography.bodySmall
                )
                if (ehPix) {
                    Text(
                        "A cobrança Pix ligada a este pagamento é cancelada. Para cobrar de novo, gere outro QR.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirmar) { Text("Excluir", color = ErroVermelho) }
        },
        dismissButton = {
            TextButton(onClick = onCancelar) { Text("Cancelar") }
        }
    )
}
