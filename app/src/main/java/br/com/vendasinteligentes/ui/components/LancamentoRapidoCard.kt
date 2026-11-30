package br.com.vendasinteligentes.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import br.com.vendasinteligentes.data.local.entity.Cliente
import br.com.vendasinteligentes.data.local.entity.Produto
import br.com.vendasinteligentes.domain.parser.LancamentoRapido
import br.com.vendasinteligentes.domain.parser.LivroCaixaParser
import br.com.vendasinteligentes.ui.theme.ErroVermelho
import br.com.vendasinteligentes.util.Formatters

private enum class TipoLancamento(val rotulo: String) { COMPRA("Compra"), PAGAMENTO("Pagamento") }

/**
 * Formulário de lançamento rápido: cliente → Compra (produto + quantidade) ou
 * Pagamento (valor). "Adicionar" gera a linha de texto e manda para [onAdicionarLinha].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LancamentoRapidoCard(
    clientes: List<Cliente>,
    produtos: List<Produto>,
    onAdicionarLinha: (String) -> Unit
) {
    var cliente by rememberSaveable { mutableStateOf("") }
    var tipo by rememberSaveable { mutableStateOf(TipoLancamento.COMPRA) }
    var produtoId by rememberSaveable { mutableStateOf<Long?>(null) }
    var quantidade by rememberSaveable { mutableIntStateOf(1) }
    var valorTexto by rememberSaveable { mutableStateOf("") }
    var menuProdutos by remember { mutableStateOf(false) }
    var erro by remember { mutableStateOf<String?>(null) }

    val produto = produtos.firstOrNull { it.id == produtoId }

    // Clientes cadastrados que começam com o que foi digitado (ou contêm, se nada começar)
    val termo = Formatters.normalizarNomeCliente(cliente)
    val sugestoesClientes = if (termo.isEmpty()) emptyList() else {
        val inicio = clientes.filter { it.nomeNormalizado.startsWith(termo) }
        (inicio.ifEmpty { clientes.filter { it.nomeNormalizado.contains(termo) } })
            .filter { it.nomeNormalizado != termo }
            .take(5)
    }

    Card(shape = RoundedCornerShape(12.dp)) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Lançamento rápido", fontWeight = FontWeight.Bold)

            OutlinedTextField(
                value = cliente,
                onValueChange = { cliente = it; erro = null },
                label = { Text("Nome do cliente") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                modifier = Modifier.fillMaxWidth()
            )
            if (sugestoesClientes.isNotEmpty()) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    sugestoesClientes.forEach { c ->
                        SuggestionChip(onClick = { cliente = c.nome }, label = { Text(c.nome) })
                    }
                }
            }

            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                TipoLancamento.values().forEachIndexed { i, t ->
                    SegmentedButton(
                        selected = tipo == t,
                        onClick = { tipo = t; erro = null },
                        shape = SegmentedButtonDefaults.itemShape(i, TipoLancamento.values().size)
                    ) { Text(t.rotulo) }
                }
            }

            when (tipo) {
                TipoLancamento.COMPRA -> {
                    ExposedDropdownMenuBox(expanded = menuProdutos, onExpandedChange = { menuProdutos = it }) {
                        OutlinedTextField(
                            value = produto?.let { LancamentoRapido.nomeCompleto(it) } ?: "",
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Item") },
                            placeholder = { Text(if (produtos.isEmpty()) "Nenhum produto cadastrado" else "Escolha o item") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = menuProdutos) },
                            modifier = Modifier.menuAnchor().fillMaxWidth()
                        )
                        ExposedDropdownMenu(expanded = menuProdutos, onDismissRequest = { menuProdutos = false }) {
                            produtos.forEach { p ->
                                DropdownMenuItem(
                                    text = {
                                        Column {
                                            Text(LancamentoRapido.nomeCompleto(p))
                                            Text(
                                                "${Formatters.formatarMoeda(p.precoEfetivoCentavos)}${if (p.emPromocao) " (promoção)" else ""} · estoque ${p.estoqueAtual}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    },
                                    onClick = { produtoId = p.id; menuProdutos = false; erro = null }
                                )
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Quantidade", modifier = Modifier.weight(1f))
                        FilledTonalIconButton(onClick = { if (quantidade > 1) quantidade-- }) {
                            Text("−", style = MaterialTheme.typography.titleLarge)
                        }
                        Text(
                            "$quantidade",
                            style = MaterialTheme.typography.titleMedium,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.width(48.dp)
                        )
                        FilledTonalIconButton(onClick = { quantidade++ }) {
                            Icon(Icons.Default.Add, contentDescription = "Aumentar quantidade")
                        }
                    }
                    if (produto != null) {
                        Text(
                            "Total: ${Formatters.formatarMoeda(produto.precoEfetivoCentavos * quantidade)}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                TipoLancamento.PAGAMENTO -> {
                    OutlinedTextField(
                        value = valorTexto,
                        onValueChange = { novo -> valorTexto = novo.filter { it.isDigit() || it == ',' || it == '.' }; erro = null },
                        label = { Text("Valor pago") },
                        prefix = { Text("R$ ") },
                        placeholder = { Text("0,00") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            erro?.let { Text(it, color = ErroVermelho, style = MaterialTheme.typography.bodySmall) }

            Button(
                onClick = {
                    if (cliente.isBlank()) { erro = "Digite o nome do cliente."; return@Button }
                    val linha = when (tipo) {
                        TipoLancamento.COMPRA -> {
                            if (produto == null) { erro = "Escolha o item."; return@Button }
                            LancamentoRapido.linhaCompra(cliente, quantidade, produto)
                        }
                        TipoLancamento.PAGAMENTO -> {
                            val centavos = LivroCaixaParser.parseValorCentavos(valorTexto)
                            if (centavos == null || centavos <= 0) { erro = "Digite um valor válido, ex.: 10 ou 10,50."; return@Button }
                            LancamentoRapido.linhaPagamento(cliente, centavos)
                        }
                    } ?: return@Button
                    onAdicionarLinha(linha)
                    // Mantém cliente e tipo (é comum lançar vários itens para o mesmo cliente)
                    quantidade = 1
                    produtoId = null
                    valorTexto = ""
                    erro = null
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.Add, contentDescription = null)
                Text("  Adicionar ao rascunho")
            }
        }
    }
}
