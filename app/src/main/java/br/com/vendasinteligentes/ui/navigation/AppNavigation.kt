package br.com.vendasinteligentes.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.ui.graphics.vector.ImageVector

enum class DestinoApp(
    val rota: String,
    val titulo: String,
    val icone: ImageVector
) {
    LIVRO_CAIXA("livro_caixa", "Livro-caixa", Icons.Default.Edit),
    PRODUTOS("produtos", "Produtos", Icons.Default.ShoppingCart),
    COMPRAS("compras", "Compras", Icons.AutoMirrored.Filled.List),
    CLIENTES("clientes", "Clientes", Icons.Default.Person),
    HISTORICO("historico", "Histórico", Icons.Default.DateRange)
}

/** Tela Pix: fora da barra inferior, aberta pela aba Clientes ou por uma notificação. */
const val ROTA_PIX = "pix"

/** Palavras-chave que ligam itens da nota fiscal a produtos (aberta pela aba Compras). */
const val ROTA_PALAVRAS_CHAVE = "palavras_chave"

/** Histórico de vendas de um produto (aberto pela aba Produtos). */
const val ROTA_HISTORICO_PRODUTO = "produto_historico/{produtoId}"
fun rotaHistoricoProduto(produtoId: Long) = "produto_historico/$produtoId"
