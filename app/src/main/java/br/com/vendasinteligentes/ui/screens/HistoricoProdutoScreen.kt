package br.com.vendasinteligentes.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import br.com.vendasinteligentes.data.local.entity.Produto
import br.com.vendasinteligentes.data.local.model.MesDeVendas
import br.com.vendasinteligentes.data.local.model.ResumoVendasProduto
import br.com.vendasinteligentes.util.Formatters
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val ptBr = Locale("pt", "BR")

private fun nomeDoMes(m: MesDeVendas): String {
    val c = Calendar.getInstance().apply { clear(); set(m.ano, m.mes, 1) }
    return SimpleDateFormat("MMMM 'de' yyyy", ptBr).format(c.time).replaceFirstChar { it.uppercase(ptBr) }
}

private fun diaEHora(t: Long): String = SimpleDateFormat("dd/MM · HH:mm", ptBr).format(Date(t))

/**
 * Histórico de vendas de um produto, separado por mês. Só o mês mais recente vem aberto,
 * então a tela continua curta mesmo depois de muitos meses de vendas.
 */
@Composable
fun HistoricoProdutoScreen(
    produto: Produto?,
    resumo: ResumoVendasProduto,
    onVoltar: () -> Unit
) {
    val meses = remember(resumo) { resumo.porMes() }
    // Guarda quais meses estão abertos (chave = ano*12+mes); começa com o mais recente
    var abertos by rememberSaveable(meses.firstOrNull()?.let { it.ano * 12 + it.mes }) {
        mutableStateOf(listOfNotNull(meses.firstOrNull()?.let { it.ano * 12 + it.mes }))
    }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onVoltar) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Voltar")
            }
            Column {
                Text("Histórico de vendas", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(
                    produto?.nomeExibicao ?: "Produto",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Row(modifier = Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Column {
                    Text("Total vendido", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("${resumo.totalVendido} unid.", fontWeight = FontWeight.Bold)
                }
                Column {
                    Text("Este mês", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("${resumo.vendidosNoMes()} unid.", fontWeight = FontWeight.Bold)
                }
                Column {
                    Text("Faturado", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(Formatters.formatarMoeda(resumo.vendas.sumOf { it.valorTotalCentavos }), fontWeight = FontWeight.Bold)
                }
            }
        }

        if (meses.isEmpty()) {
            Text("Nenhuma venda deste produto ainda.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            return@Column
        }

        LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            meses.forEach { mes ->
                val chave = mes.ano * 12 + mes.mes
                val aberto = chave in abertos
                item(key = "mes-$chave") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { abertos = if (aberto) abertos - chave else abertos + chave }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(nomeDoMes(mes), fontWeight = FontWeight.Bold)
                            Text(
                                "${mes.unidades} unid. · ${Formatters.formatarMoeda(mes.valorCentavos)} · ${mes.vendas.size} venda(s)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(
                            if (aberto) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                            contentDescription = if (aberto) "Fechar ${nomeDoMes(mes)}" else "Abrir ${nomeDoMes(mes)}"
                        )
                    }
                }
                if (aberto) {
                    items(mes.vendas, key = { "venda-${it.vendaId}-$chave" }) { v ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(start = 8.dp, top = 4.dp, bottom = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(v.nomeCliente, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    "${diaEHora(v.dataHora)} · Venda #${v.vendaId}" + if (v.emPromocao) " · promoção" else "",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text("${v.quantidade}x", fontWeight = FontWeight.Bold)
                                Text(
                                    Formatters.formatarMoeda(v.valorTotalCentavos),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
                item(key = "div-$chave") { HorizontalDivider() }
            }
        }
    }
}
