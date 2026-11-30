package br.com.vendasinteligentes.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.TextButton
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import br.com.vendasinteligentes.data.local.entity.TipoMovimentacao
import br.com.vendasinteligentes.ui.components.ExcluirPagamentoDialog
import br.com.vendasinteligentes.ui.components.ExcluirVendaDialog
import br.com.vendasinteligentes.ui.theme.ErroVermelho
import br.com.vendasinteligentes.ui.theme.PrimariaVerde
import br.com.vendasinteligentes.ui.viewmodel.FiltroHistorico
import br.com.vendasinteligentes.ui.viewmodel.HistoricoViewModel
import br.com.vendasinteligentes.util.Formatters

import androidx.compose.material3.ExperimentalMaterial3Api

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoricoScreen(viewModel: HistoricoViewModel) {
    val state by viewModel.uiState.collectAsState()
    val vendaParaExcluir by viewModel.vendaParaExcluir.collectAsState()
    val mensagem by viewModel.mensagem.collectAsState()
    val ultimaExclusao by viewModel.ultimaExclusao.collectAsState()
    val pagamentoParaExcluir by viewModel.pagamentoParaExcluir.collectAsState()
    val ultimoPagamentoExcluido by viewModel.ultimoPagamentoExcluido.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }

    // Ao sair da tela, o "Desfazer" da última exclusão deixa de valer
    DisposableEffect(Unit) {
        onDispose {
            viewModel.descartarDesfazer()
            viewModel.descartarDesfazerPagamento()
        }
    }

    LaunchedEffect(ultimaExclusao) {
        val excluida = ultimaExclusao ?: return@LaunchedEffect
        val resultado = snackbarHostState.showSnackbar(
            message = "Venda #${excluida.vendaId} excluída",
            actionLabel = "Desfazer",
            withDismissAction = true,
            // Fica até o usuário fechar ou sair da tela: 10 s se mostraram pouco na prática
            duration = SnackbarDuration.Indefinite
        )
        if (resultado == SnackbarResult.ActionPerformed) viewModel.desfazerExclusao() else viewModel.descartarDesfazer()
    }

    LaunchedEffect(ultimoPagamentoExcluido) {
        val excluido = ultimoPagamentoExcluido ?: return@LaunchedEffect
        val resultado = snackbarHostState.showSnackbar(
            message = "Recebimento de ${Formatters.formatarMoeda(excluido.movimentacao.valorCentavos)} excluído",
            actionLabel = "Desfazer",
            withDismissAction = true,
            duration = SnackbarDuration.Indefinite
        )
        if (resultado == SnackbarResult.ActionPerformed) viewModel.desfazerExclusaoPagamento()
        else viewModel.descartarDesfazerPagamento()
    }

    pagamentoParaExcluir?.let { item ->
        ExcluirPagamentoDialog(
            nomeCliente = item.cliente.nome,
            descricao = item.movimentacao.descricao,
            valorCentavos = item.movimentacao.valorCentavos,
            dataHora = item.movimentacao.dataHoraOcorrencia,
            onConfirmar = { viewModel.confirmarExclusaoPagamento() },
            onCancelar = { viewModel.cancelarExclusaoPagamento() }
        )
    }

    vendaParaExcluir?.let { venda ->
        ExcluirVendaDialog(
            venda = venda,
            onConfirmar = { viewModel.confirmarExclusao() },
            onCancelar = { viewModel.cancelarExclusao() }
        )
    }

    mensagem?.let { texto ->
        AlertDialog(
            onDismissRequest = { viewModel.limparMensagem() },
            text = { Text(texto) },
            confirmButton = { TextButton(onClick = { viewModel.limparMensagem() }) { Text("OK") } }
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = "Histórico de Movimentações",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold
            )

            // Filtros
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = state.filtro == FiltroHistorico.TODOS,
                    onClick = { viewModel.onFiltroSelecionado(FiltroHistorico.TODOS) },
                    label = { Text("Todas") }
                )
                FilterChip(
                    selected = state.filtro == FiltroHistorico.COMPRAS,
                    onClick = { viewModel.onFiltroSelecionado(FiltroHistorico.COMPRAS) },
                    label = { Text("Compras") }
                )
                FilterChip(
                    selected = state.filtro == FiltroHistorico.PAGAMENTOS,
                    onClick = { viewModel.onFiltroSelecionado(FiltroHistorico.PAGAMENTOS) },
                    label = { Text("Pagamentos") }
                )
            }

            if (state.movimentacoes.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Nenhuma movimentação registrada no histórico.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(state.movimentacoes, key = { it.movimentacao.id }) { item ->
                        val isCompra = item.movimentacao.tipo == TipoMovimentacao.COMPRA
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = item.cliente.nome,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = if (isCompra) "- ${Formatters.formatarMoeda(item.movimentacao.valorCentavos)}"
                                               else "+ ${Formatters.formatarMoeda(item.movimentacao.valorCentavos)}",
                                        fontWeight = FontWeight.Bold,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = if (isCompra) ErroVermelho else PrimariaVerde
                                    )
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = item.movimentacao.vendaId?.let { "Venda #$it · ${item.movimentacao.descricao}" }
                                        ?: item.movimentacao.descricao,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Spacer(Modifier.height(4.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = "Ocorrência: ${Formatters.formatarDataHora(item.movimentacao.dataHoraOcorrencia)} | Registro: ${Formatters.formatarDataCurta(item.movimentacao.dataHoraRegistro)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (item.movimentacao.vendaId != null) {
                                        IconButton(onClick = { viewModel.pedirExclusao(item) }) {
                                            Icon(
                                                Icons.Default.Delete,
                                                contentDescription = "Excluir venda",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    } else if (!isCompra) {
                                        IconButton(onClick = { viewModel.pedirExclusaoPagamento(item) }) {
                                            Icon(
                                                Icons.Default.Delete,
                                                contentDescription = "Excluir recebimento",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        SnackbarHost(snackbarHostState, modifier = Modifier.align(Alignment.BottomCenter))
    }
}
