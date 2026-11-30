package br.com.vendasinteligentes.ui.screens

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import br.com.vendasinteligentes.data.local.entity.PixRecebido
import br.com.vendasinteligentes.data.local.entity.StatusPixRecebido
import br.com.vendasinteligentes.domain.pix.PixConfig
import br.com.vendasinteligentes.domain.pix.TipoChavePix
import br.com.vendasinteligentes.pix.LeitorNotificacoesPixService
import br.com.vendasinteligentes.pix.NotificacoesApp
import br.com.vendasinteligentes.ui.components.CobrancaPixDialog
import br.com.vendasinteligentes.ui.theme.ErroVermelho
import br.com.vendasinteligentes.ui.theme.PrimariaVerde
import br.com.vendasinteligentes.ui.viewmodel.PixViewModel
import br.com.vendasinteligentes.util.Formatters

@Composable
fun PixScreen(viewModel: PixViewModel, onVoltar: () -> Unit) {
    val config by viewModel.config.collectAsState()
    val pendentes by viewModel.cobrancasPendentes.collectAsState()
    val recebidos by viewModel.pixRecebidos.collectAsState()
    val cobrancaAberta by viewModel.cobrancaAberta.collectAsState()
    val escolha by viewModel.escolha.collectAsState()
    val mensagem by viewModel.mensagem.collectAsState()

    val aguardando = recebidos.filter { it.status == StatusPixRecebido.AGUARDANDO_ESCOLHA }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onVoltar) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Voltar")
                }
                Text("Pix", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            }
        }

        item { ConfigPixCard(config, onSalvar = viewModel::salvarConfig) }
        item { AcessoNotificacoesCard() }

        if (aguardando.isNotEmpty()) {
            item { Secao("Pix aguardando sua escolha") }
            items(aguardando, key = { "a${it.id}" }) { pix ->
                PixRecebidoCard(pix, destaque = true, onClick = { viewModel.abrirEscolha(pix) })
            }
        }

        item { Secao("Cobranças aguardando pagamento") }
        if (pendentes.isEmpty()) {
            item { TextoVazio("Nenhuma cobrança pendente. Gere um QR na conta do cliente (aba Clientes).") }
        } else {
            items(pendentes, key = { "c${it.cobranca.id}" }) { c ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { viewModel.abrirCobranca(c.cobranca.id) },
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(c.cliente.nome, fontWeight = FontWeight.Bold)
                            Text(
                                (c.cobranca.vendaId?.let { "Venda #$it" } ?: "Dívida total") +
                                    " · " + Formatters.formatarDataCurta(c.cobranca.dataHoraCriacao),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(Formatters.formatarMoeda(c.cobranca.valorCentavos), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        val outros = recebidos.filter { it.status != StatusPixRecebido.AGUARDANDO_ESCOLHA }
        if (outros.isNotEmpty()) {
            item { Secao("Pix recebidos recentes") }
            items(outros, key = { "r${it.id}" }) { pix ->
                PixRecebidoCard(
                    pix,
                    destaque = false,
                    onClick = if (pix.status == StatusPixRecebido.SEM_COBRANCA) ({ viewModel.abrirEscolha(pix) }) else null
                )
            }
        }
    }

    cobrancaAberta?.let { c ->
        CobrancaPixDialog(
            item = c,
            onRecebi = { viewModel.registrarRecebimentoManual(c.cobranca.id) },
            onCancelarCobranca = { viewModel.cancelarCobranca(c.cobranca.id) },
            onFechar = { viewModel.fecharCobranca() }
        )
    }

    escolha?.let { e ->
        AlertDialog(
            onDismissRequest = { viewModel.fecharEscolha() },
            title = { Text("De quem é este Pix?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "${Formatters.formatarMoeda(e.pix.valorCentavos)}" +
                            (e.pix.nomePagador?.let { " de $it" } ?: "") +
                            " em ${Formatters.formatarDataHora(e.pix.dataHoraRecebimento)}",
                        fontWeight = FontWeight.Bold
                    )
                    if (e.candidatas.isEmpty()) {
                        Text("Nenhuma cobrança pendente com esse valor.")
                    } else {
                        e.candidatas.forEach { c ->
                            OutlinedButton(
                                onClick = { viewModel.resolverPix(e.pix.id, c.cobranca.id) },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("${c.cliente.nome} · " + (c.cobranca.vendaId?.let { "Venda #$it" } ?: "Dívida total"))
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { viewModel.ignorarPix(e.pix.id) }) { Text("Não é de cliente (ignorar)") }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.fecharEscolha() }) { Text("Depois") }
            }
        )
    }

    mensagem?.let {
        AlertDialog(
            onDismissRequest = { viewModel.limparMensagem() },
            text = { Text(it) },
            confirmButton = { TextButton(onClick = { viewModel.limparMensagem() }) { Text("OK") } }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ConfigPixCard(config: PixConfig?, onSalvar: (PixConfig) -> String?) {
    var tipo by remember(config) { mutableStateOf(config?.tipoChave ?: TipoChavePix.CPF_CNPJ) }
    var chave by remember(config) { mutableStateOf(config?.chave ?: "") }
    var nome by remember(config) { mutableStateOf(config?.nomeRecebedor ?: "") }
    var cidade by remember(config) { mutableStateOf(config?.cidade ?: "") }
    var erro by remember { mutableStateOf<String?>(null) }
    var menuAberto by remember { mutableStateOf(false) }

    Card(shape = RoundedCornerShape(12.dp)) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("1. Sua chave Pix", fontWeight = FontWeight.Bold)
            if (config == null) {
                Text("Preencha para poder gerar QR codes.", style = MaterialTheme.typography.bodySmall, color = ErroVermelho)
            }
            ExposedDropdownMenuBox(expanded = menuAberto, onExpandedChange = { menuAberto = it }) {
                OutlinedTextField(
                    value = tipo.rotulo,
                    onValueChange = {},
                    readOnly = true,
                    label = { Text("Tipo de chave") },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = menuAberto) },
                    modifier = Modifier.menuAnchor().fillMaxWidth()
                )
                ExposedDropdownMenu(expanded = menuAberto, onDismissRequest = { menuAberto = false }) {
                    TipoChavePix.values().forEach { t ->
                        DropdownMenuItem(text = { Text(t.rotulo) }, onClick = { tipo = t; menuAberto = false })
                    }
                }
            }
            OutlinedTextField(value = chave, onValueChange = { chave = it }, label = { Text("Chave Pix") },
                singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = nome, onValueChange = { nome = it }, label = { Text("Nome do recebedor") },
                singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = cidade, onValueChange = { cidade = it }, label = { Text("Cidade") },
                singleLine = true, modifier = Modifier.fillMaxWidth())
            erro?.let { Text(it, color = ErroVermelho, style = MaterialTheme.typography.bodySmall) }
            Button(
                onClick = { erro = onSalvar(PixConfig(tipo, chave.trim(), nome.trim(), cidade.trim())) },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Salvar") }
        }
    }
}

@Composable
private fun AcessoNotificacoesCard() {
    val contexto = LocalContext.current
    var acessoLiberado by remember { mutableStateOf(LeitorNotificacoesPixService.acessoLiberado(contexto)) }
    var podeNotificar by remember { mutableStateOf(NotificacoesApp.podeNotificar(contexto)) }

    // Atualiza o status quando o usuário volta das configurações do Android
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, evento ->
            if (evento == Lifecycle.Event.ON_RESUME) {
                acessoLiberado = LeitorNotificacoesPixService.acessoLiberado(contexto)
                podeNotificar = NotificacoesApp.podeNotificar(contexto)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val pedirPermissao = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        podeNotificar = it
    }

    Card(shape = RoundedCornerShape(12.dp)) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("2. Ler notificações do Nubank", fontWeight = FontWeight.Bold)
            if (acessoLiberado) {
                Text("Ativo: Pix recebidos no Nubank são registrados sozinhos.", color = PrimariaVerde,
                    style = MaterialTheme.typography.bodySmall)
            } else {
                Text(
                    "Desativado. Libere o \"Acesso a notificações\" para o Vendas Inteligentes. " +
                        "Se o Android disser que a configuração é restrita, abra Configurações > Apps > " +
                        "Vendas Inteligentes > menu ⋮ > \"Permitir configurações restritas\" e tente de novo.",
                    style = MaterialTheme.typography.bodySmall
                )
                Button(
                    onClick = { contexto.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Abrir acesso a notificações") }
            }
            if (!podeNotificar && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                OutlinedButton(
                    onClick = { pedirPermissao.launch(Manifest.permission.POST_NOTIFICATIONS) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Permitir avisos de Pix registrado") }
            }
        }
    }
}

@Composable
private fun PixRecebidoCard(pix: PixRecebido, destaque: Boolean, onClick: (() -> Unit)?) {
    val (rotulo, cor) = when (pix.status) {
        StatusPixRecebido.CONCILIADO -> "Registrado" to PrimariaVerde
        StatusPixRecebido.AGUARDANDO_ESCOLHA -> "Toque para escolher o cliente" to ErroVermelho
        StatusPixRecebido.SEM_COBRANCA -> "Sem cobrança (toque para ligar)" to MaterialTheme.colorScheme.onSurfaceVariant
        StatusPixRecebido.IGNORADO -> "Ignorado" to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (destaque) ErroVermelho.copy(alpha = 0.10f) else MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(pix.nomePagador ?: "Pagador não informado", fontWeight = FontWeight.Bold)
                Text(
                    Formatters.formatarDataCurta(pix.dataHoraRecebimento) + " · " + rotulo,
                    style = MaterialTheme.typography.labelSmall,
                    color = cor
                )
            }
            Text("+ ${Formatters.formatarMoeda(pix.valorCentavos)}", fontWeight = FontWeight.Bold, color = PrimariaVerde)
        }
    }
}

@Composable
private fun Secao(titulo: String) {
    Text(titulo, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
}

@Composable
private fun TextoVazio(texto: String) {
    Text(texto, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
