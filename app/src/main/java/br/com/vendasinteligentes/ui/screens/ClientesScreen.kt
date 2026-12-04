package br.com.vendasinteligentes.ui.screens

import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import br.com.vendasinteligentes.data.local.entity.TipoMovimentacao
import br.com.vendasinteligentes.data.local.model.ClienteComSaldo
import br.com.vendasinteligentes.data.local.model.StatusSaldo
import br.com.vendasinteligentes.ui.theme.ErroVermelho
import br.com.vendasinteligentes.ui.theme.PrimariaVerde
import br.com.vendasinteligentes.ui.theme.SaldoQuitado
import br.com.vendasinteligentes.ui.components.CobrancaPixDialog
import br.com.vendasinteligentes.ui.components.ExcluirVendaDialog
import br.com.vendasinteligentes.ui.components.VendaParaExcluir
import br.com.vendasinteligentes.ui.viewmodel.ClientesViewModel
import br.com.vendasinteligentes.util.Formatters

@Composable
fun ClientesScreen(viewModel: ClientesViewModel, onAbrirPix: () -> Unit) {
    val state by viewModel.uiState.collectAsState()
    val cobrancaAberta by viewModel.cobrancaAberta.collectAsState()
    val mensagemPix by viewModel.mensagemPix.collectAsState()
    val mensagem by viewModel.mensagem.collectAsState()
    val ultimaExclusao by viewModel.ultimaExclusao.collectAsState()
    var vendaParaExcluir by remember { mutableStateOf<VendaParaExcluir?>(null) }
    val clienteExcluido by viewModel.clienteExcluido.collectAsState()
    var clienteParaExcluir by remember { mutableStateOf<ClienteComSaldo?>(null) }

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(
                onClick = { viewModel.abrirDialogoNovoCliente() },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            ) {
                Icon(Icons.Default.Add, contentDescription = "Novo Cliente")
            }
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Clientes & Contas",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold
                )
                TextButton(onClick = onAbrirPix) { Text("Pix") }
            }

            OutlinedTextField(
                value = state.termoBusca,
                onValueChange = { viewModel.onBuscaAlterada(it) },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Buscar cliente por nome...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                shape = RoundedCornerShape(12.dp),
                singleLine = true
            )

            clienteExcluido?.let { excluido ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.inverseSurface),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "${excluido.cliente.nome} excluído",
                            color = MaterialTheme.colorScheme.inverseOnSurface,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { viewModel.desfazerExclusaoCliente() }) {
                            Text("Desfazer", color = MaterialTheme.colorScheme.inversePrimary)
                        }
                        IconButton(onClick = { viewModel.descartarDesfazerCliente() }) {
                            Icon(
                                Icons.Default.Close,
                                contentDescription = "Fechar",
                                tint = MaterialTheme.colorScheme.inverseOnSurface
                            )
                        }
                    }
                }
            }

            if (state.clientesComSaldo.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (state.termoBusca.isBlank())
                            "Nenhum cliente cadastrado ainda.\nEles são criados automaticamente pelo Livro-caixa ou pelo botão +."
                        else "Nenhum cliente encontrado para \"${state.termoBusca}\".",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(state.clientesComSaldo, key = { it.cliente.id }) { item ->
                        ClienteCard(
                            clienteComSaldo = item,
                            onClick = { viewModel.selecionarCliente(item) }
                        )
                    }
                }
            }
        }

        // Diálogo de Detalhes / Extrato da Conta Corrente do Cliente
        state.clienteSelecionado?.let { selecionado ->
            AlertDialog(
                onDismissRequest = { viewModel.selecionarCliente(null) },
                title = {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(selecionado.cliente.nome, fontWeight = FontWeight.Bold)
                        IconButton(onClick = { viewModel.selecionarCliente(null) }) {
                            Icon(Icons.Default.Close, contentDescription = "Fechar")
                        }
                    }
                },
                text = {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        // Resumo do saldo atual
                        val corSaldo = when (selecionado.statusSaldo) {
                            StatusSaldo.DEVEDOR -> ErroVermelho
                            StatusSaldo.CREDOR -> PrimariaVerde
                            StatusSaldo.QUITADO -> SaldoQuitado
                        }
                        val textoSaldo = when (selecionado.statusSaldo) {
                            StatusSaldo.DEVEDOR -> "Saldo Devedor: ${Formatters.formatarMoeda(-selecionado.saldoCentavos)}"
                            StatusSaldo.CREDOR -> "Crédito Disponível: ${Formatters.formatarMoeda(selecionado.saldoCentavos)}"
                            StatusSaldo.QUITADO -> "Conta Quitada (R$ 0,00)"
                        }

                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = corSaldo.copy(alpha = 0.12f)),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = textoSaldo,
                                modifier = Modifier.padding(12.dp),
                                fontWeight = FontWeight.Bold,
                                color = corSaldo
                            )
                        }

                        ultimaExclusao?.let { excluida ->
                            Spacer(Modifier.height(8.dp))
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.inverseSurface),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(start = 12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "Venda #${excluida.vendaId} excluída",
                                        color = MaterialTheme.colorScheme.inverseOnSurface,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                    TextButton(onClick = { viewModel.desfazerExclusao() }) {
                                        Text("Desfazer", color = MaterialTheme.colorScheme.inversePrimary)
                                    }
                                }
                            }
                        }

                        if (selecionado.statusSaldo == StatusSaldo.DEVEDOR) {
                            Spacer(Modifier.height(8.dp))
                            Button(
                                onClick = { viewModel.cobrarDividaTotal(selecionado.cliente.id) },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Cobrar dívida toda via Pix")
                            }
                        }

                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = "Histórico de Movimentações:",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(8.dp))

                        if (state.extratoSelecionado.isEmpty()) {
                            Text(
                                text = "Nenhuma movimentação registrada.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            LazyColumn(
                                modifier = Modifier.height(240.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                items(state.extratoSelecionado, key = { it.movimentacao.id }) { linha ->
                                    val mov = linha.movimentacao
                                    val isCompra = mov.tipo == TipoMovimentacao.COMPRA
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 4.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = mov.descricao,
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.Medium
                                            )
                                            Text(
                                                text = Formatters.formatarDataCurta(mov.dataHoraOcorrencia),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            mov.vendaId?.let { vendaId ->
                                                Text(
                                                    text = "Venda #$vendaId · " + if (linha.vendaEmAberto) "Em aberto" else "Paga",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Medium,
                                                    color = if (linha.vendaEmAberto) ErroVermelho else PrimariaVerde
                                                )
                                            }
                                        }
                                        if (linha.vendaEmAberto) {
                                            TextButton(onClick = { viewModel.cobrarVenda(mov.vendaId!!) }) {
                                                Text("QR")
                                            }
                                        }
                                        if (mov.vendaId != null) {
                                            IconButton(onClick = {
                                                vendaParaExcluir = VendaParaExcluir(
                                                    vendaId = mov.vendaId,
                                                    nomeCliente = selecionado.cliente.nome,
                                                    descricao = mov.descricao,
                                                    valorCentavos = mov.valorCentavos,
                                                    paga = !linha.vendaEmAberto
                                                )
                                            }) {
                                                Icon(
                                                    Icons.Default.Delete,
                                                    contentDescription = "Excluir venda",
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                        Text(
                                            text = if (isCompra) "- ${Formatters.formatarMoeda(mov.valorCentavos)}"
                                                   else "+ ${Formatters.formatarMoeda(mov.valorCentavos)}",
                                            fontWeight = FontWeight.Bold,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (isCompra) ErroVermelho else PrimariaVerde
                                        )
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { viewModel.selecionarCliente(null) }) {
                        Text("Fechar")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { clienteParaExcluir = selecionado }) {
                        Text("Excluir cliente", color = MaterialTheme.colorScheme.error)
                    }
                }
            )
        }

        clienteParaExcluir?.let { alvo ->
            val oQueSome = when (alvo.statusSaldo) {
                StatusSaldo.DEVEDOR -> "A dívida de ${Formatters.formatarMoeda(-alvo.saldoCentavos)} será apagada."
                StatusSaldo.CREDOR -> "O crédito de ${Formatters.formatarMoeda(alvo.saldoCentavos)} será apagado."
                StatusSaldo.QUITADO -> "A conta dele está quitada."
            }
            AlertDialog(
                onDismissRequest = { clienteParaExcluir = null },
                title = { Text("Excluir ${alvo.cliente.nome}?") },
                text = {
                    Text(
                        "$oQueSome\n\nAs vendas e pagamentos continuam no Histórico como " +
                            "\"Cliente excluído\", e o estoque não muda."
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        viewModel.excluirCliente(alvo.cliente.id)
                        clienteParaExcluir = null
                    }) {
                        Text("Excluir", color = MaterialTheme.colorScheme.error)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { clienteParaExcluir = null }) { Text("Cancelar") }
                }
            )
        }

        cobrancaAberta?.let { cobranca ->
            CobrancaPixDialog(
                item = cobranca,
                onRecebi = { viewModel.registrarRecebimentoManual(cobranca.cobranca.id) },
                onCancelarCobranca = { viewModel.cancelarCobranca(cobranca.cobranca.id) },
                onFechar = { viewModel.fecharCobranca() }
            )
        }

        vendaParaExcluir?.let { venda ->
            ExcluirVendaDialog(
                venda = venda,
                onConfirmar = {
                    viewModel.excluirVenda(venda.vendaId)
                    vendaParaExcluir = null
                },
                onCancelar = { vendaParaExcluir = null }
            )
        }

        mensagem?.let { texto ->
            AlertDialog(
                onDismissRequest = { viewModel.limparMensagem() },
                text = { Text(texto) },
                confirmButton = { TextButton(onClick = { viewModel.limparMensagem() }) { Text("OK") } }
            )
        }

        mensagemPix?.let { mensagem ->
            AlertDialog(
                onDismissRequest = { viewModel.limparMensagemPix() },
                title = { Text("Pix") },
                text = { Text(mensagem) },
                confirmButton = {
                    TextButton(onClick = { viewModel.limparMensagemPix() }) { Text("OK") }
                },
                dismissButton = {
                    TextButton(onClick = { viewModel.limparMensagemPix(); onAbrirPix() }) { Text("Configurar Pix") }
                }
            )
        }

        // Diálogo para Novo Cliente
        if (state.mostrarDialogoNovoCliente) {
            NovoClienteDialog(
                erro = state.erro,
                onSalvar = { nome -> viewModel.salvarCliente(nome) },
                onCancelar = { viewModel.fecharDialogo() }
            )
        }
    }
}

@Composable
fun ClienteCard(
    clienteComSaldo: ClienteComSaldo,
    onClick: () -> Unit
) {
    val corSaldo = when (clienteComSaldo.statusSaldo) {
        StatusSaldo.DEVEDOR -> ErroVermelho
        StatusSaldo.CREDOR -> PrimariaVerde
        StatusSaldo.QUITADO -> SaldoQuitado
    }

    val labelSaldo = when (clienteComSaldo.statusSaldo) {
        StatusSaldo.DEVEDOR -> "Deve ${Formatters.formatarMoeda(-clienteComSaldo.saldoCentavos)}"
        StatusSaldo.CREDOR -> "Crédito ${Formatters.formatarMoeda(clienteComSaldo.saldoCentavos)}"
        StatusSaldo.QUITADO -> "Conta quitada"
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = clienteComSaldo.cliente.nome,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }

            Text(
                text = labelSaldo,
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.bodyMedium,
                color = corSaldo
            )
        }
    }
}

@Composable
fun NovoClienteDialog(
    erro: String?,
    onSalvar: (nome: String) -> Unit,
    onCancelar: () -> Unit
) {
    var nome by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onCancelar,
        title = { Text("Novo Cliente") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (erro != null) {
                    Text(erro, color = ErroVermelho, style = MaterialTheme.typography.bodySmall)
                }
                OutlinedTextField(
                    value = nome,
                    onValueChange = { nome = it },
                    label = { Text("Nome do Cliente") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSalvar(nome) }) {
                Text("Salvar")
            }
        },
        dismissButton = {
            TextButton(onClick = onCancelar) {
                Text("Cancelar")
            }
        }
    )
}
