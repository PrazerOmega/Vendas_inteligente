package br.com.vendasinteligentes.ui.screens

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
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import br.com.vendasinteligentes.ui.theme.ErroVermelho
import br.com.vendasinteligentes.ui.viewmodel.PalavrasChaveViewModel

/**
 * Cadastro de palavras-chave: quando a descrição de um item da nota fiscal tiver a palavra-chave,
 * o item é ligado ao produto escolhido aqui.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PalavrasChaveScreen(viewModel: PalavrasChaveViewModel, onVoltar: () -> Unit) {
    val palavras by viewModel.palavras.collectAsState()
    val produtos by viewModel.produtos.collectAsState()
    val erro by viewModel.erro.collectAsState()

    var termo by rememberSaveable { mutableStateOf("") }
    var produtoId by rememberSaveable { mutableStateOf<Long?>(null) }
    var menuAberto by remember { mutableStateOf(false) }
    val produto = produtos.firstOrNull { it.id == produtoId }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onVoltar) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Voltar")
            }
            Text("Palavras-chave da NF", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
        Text(
            "Quando um item da nota tiver a palavra-chave na descrição, o app liga ele ao produto escolhido. " +
                "Ex.: \"ENERG MONSTER\" → monster. Pode ter várias palavras-chave para o mesmo produto.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Card(shape = RoundedCornerShape(12.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = termo,
                    onValueChange = { termo = it; viewModel.limparErro() },
                    label = { Text("Palavra-chave (como vem na nota)") },
                    placeholder = { Text("ex.: ENERG MONSTER") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                ExposedDropdownMenuBox(expanded = menuAberto, onExpandedChange = { menuAberto = it }) {
                    OutlinedTextField(
                        value = produto?.nomeExibicao ?: "",
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Produto") },
                        placeholder = { Text(if (produtos.isEmpty()) "Cadastre um produto antes" else "Escolha o produto") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = menuAberto) },
                        modifier = Modifier.menuAnchor().fillMaxWidth()
                    )
                    ExposedDropdownMenu(expanded = menuAberto, onDismissRequest = { menuAberto = false }) {
                        produtos.forEach { p ->
                            DropdownMenuItem(
                                text = { Text(p.nomeExibicao) },
                                onClick = { produtoId = p.id; menuAberto = false; viewModel.limparErro() }
                            )
                        }
                    }
                }
                erro?.let { Text(it, color = ErroVermelho, style = MaterialTheme.typography.bodySmall) }
                Button(
                    onClick = { viewModel.adicionar(termo, produtoId) { termo = "" } },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Adicionar palavra-chave") }
            }
        }

        if (palavras.isEmpty()) {
            Text(
                "Nenhuma palavra-chave ainda.",
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            val porProduto = palavras.groupBy { it.produto.id }.values.sortedBy { it.first().produto.nomeExibicao.lowercase() }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                porProduto.forEach { grupo ->
                    item(key = "p-${grupo.first().produto.id}") {
                        Text(
                            grupo.first().produto.nomeExibicao,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(top = 10.dp, bottom = 2.dp)
                        )
                    }
                    items(grupo, key = { "k-${it.palavraChave.id}" }) { pc ->
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Text(pc.palavraChave.termo, modifier = Modifier.weight(1f).padding(start = 8.dp))
                            IconButton(onClick = { viewModel.excluir(pc.palavraChave.id) }) {
                                Icon(
                                    Icons.Default.Delete,
                                    contentDescription = "Excluir palavra-chave ${pc.palavraChave.termo}",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    item(key = "d-${grupo.first().produto.id}") { HorizontalDivider() }
                }
            }
        }
    }
}
