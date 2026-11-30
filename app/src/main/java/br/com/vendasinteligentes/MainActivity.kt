package br.com.vendasinteligentes

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.NavType
import androidx.navigation.navArgument
import androidx.compose.runtime.collectAsState
import br.com.vendasinteligentes.data.local.model.ResumoVendasProduto
import br.com.vendasinteligentes.pix.NotificacoesApp
import br.com.vendasinteligentes.ui.navigation.DestinoApp
import br.com.vendasinteligentes.ui.navigation.ROTA_HISTORICO_PRODUTO
import br.com.vendasinteligentes.ui.navigation.ROTA_PALAVRAS_CHAVE
import br.com.vendasinteligentes.ui.navigation.ROTA_PIX
import br.com.vendasinteligentes.ui.navigation.rotaHistoricoProduto
import br.com.vendasinteligentes.ui.screens.ClientesScreen
import br.com.vendasinteligentes.ui.screens.CompraNotaScreen
import br.com.vendasinteligentes.ui.screens.HistoricoProdutoScreen
import br.com.vendasinteligentes.ui.screens.HistoricoScreen
import br.com.vendasinteligentes.ui.screens.LivroCaixaScreen
import br.com.vendasinteligentes.ui.screens.PalavrasChaveScreen
import br.com.vendasinteligentes.ui.screens.PixScreen
import br.com.vendasinteligentes.ui.screens.ProdutosScreen
import br.com.vendasinteligentes.ui.theme.VendasInteligentesTheme
import br.com.vendasinteligentes.ui.viewmodel.ClientesViewModel
import br.com.vendasinteligentes.ui.viewmodel.CompraNotaViewModel
import br.com.vendasinteligentes.ui.viewmodel.HistoricoViewModel
import br.com.vendasinteligentes.ui.viewmodel.LivroCaixaViewModel
import br.com.vendasinteligentes.ui.viewmodel.PalavrasChaveViewModel
import br.com.vendasinteligentes.ui.viewmodel.PixViewModel
import br.com.vendasinteligentes.ui.viewmodel.ProdutosViewModel

class MainActivity : ComponentActivity() {

    private val livroCaixaViewModel by viewModels<LivroCaixaViewModel> {
        val app = application as VendasApplication
        LivroCaixaViewModel.Factory(app.repository, app.pixRepository)
    }

    private val produtosViewModel by viewModels<ProdutosViewModel> {
        ProdutosViewModel.Factory((application as VendasApplication).repository)
    }

    private val clientesViewModel by viewModels<ClientesViewModel> {
        val app = application as VendasApplication
        ClientesViewModel.Factory(app.repository, app.pixRepository)
    }

    private val historicoViewModel by viewModels<HistoricoViewModel> {
        HistoricoViewModel.Factory((application as VendasApplication).repository)
    }

    private val compraNotaViewModel by viewModels<CompraNotaViewModel> {
        val app = application as VendasApplication
        CompraNotaViewModel.Factory(app.repository) { uri -> app.leitorTextoImagem.ler(uri) }
    }

    private val pixViewModel by viewModels<PixViewModel> {
        val app = application as VendasApplication
        PixViewModel.Factory(app.pixRepository, app.pixConfigStore)
    }

    private val palavrasChaveViewModel by viewModels<PalavrasChaveViewModel> {
        PalavrasChaveViewModel.Factory((application as VendasApplication).repository)
    }

    /** Tela pedida por uma notificação (ex.: "Pix precisa de confirmação"). */
    private var destinoPendente by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        destinoPendente = intent?.getStringExtra(NotificacoesApp.EXTRA_DESTINO)
        setContent {
            VendasInteligentesTheme {
                MainApp(
                    livroCaixaViewModel = livroCaixaViewModel,
                    produtosViewModel = produtosViewModel,
                    clientesViewModel = clientesViewModel,
                    historicoViewModel = historicoViewModel,
                    compraNotaViewModel = compraNotaViewModel,
                    pixViewModel = pixViewModel,
                    palavrasChaveViewModel = palavrasChaveViewModel,
                    destinoPendente = destinoPendente,
                    onDestinoConsumido = { destinoPendente = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra(NotificacoesApp.EXTRA_DESTINO)?.let { destinoPendente = it }
    }
}

@Composable
fun MainApp(
    livroCaixaViewModel: LivroCaixaViewModel,
    produtosViewModel: ProdutosViewModel,
    clientesViewModel: ClientesViewModel,
    historicoViewModel: HistoricoViewModel,
    compraNotaViewModel: CompraNotaViewModel,
    pixViewModel: PixViewModel,
    palavrasChaveViewModel: PalavrasChaveViewModel,
    destinoPendente: String?,
    onDestinoConsumido: () -> Unit
) {
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val rotaAtual = navBackStackEntry?.destination?.route

    LaunchedEffect(destinoPendente) {
        if (destinoPendente == NotificacoesApp.DESTINO_PIX) {
            navController.navigate(ROTA_PIX) { launchSingleTop = true }
        }
        if (destinoPendente != null) onDestinoConsumido()
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        bottomBar = {
            NavigationBar {
                DestinoApp.values().forEach { destino ->
                    // Telas fora da barra (Pix, histórico do produto) acendem a aba de onde vieram
                    val selecionado = rotaAtual == destino.rota ||
                        (rotaAtual == ROTA_HISTORICO_PRODUTO && destino == DestinoApp.PRODUTOS) ||
                        (rotaAtual == ROTA_PALAVRAS_CHAVE && destino == DestinoApp.COMPRAS)
                    NavigationBarItem(
                        selected = selecionado,
                        onClick = {
                            if (rotaAtual != destino.rota) {
                                // Pix e histórico do produto não são abas: fecha antes de trocar, senão
                                // ficam salvos na pilha da aba e reaparecem ao voltar para ela
                                if (rotaAtual == ROTA_PIX || rotaAtual == ROTA_HISTORICO_PRODUTO || rotaAtual == ROTA_PALAVRAS_CHAVE) {
                                    navController.popBackStack()
                                }
                                navController.navigate(destino.rota) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            }
                        },
                        icon = { Icon(destino.icone, contentDescription = destino.titulo) },
                        label = { Text(destino.titulo, maxLines = 1, softWrap = false) }
                    )
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = DestinoApp.LIVRO_CAIXA.rota,
            modifier = Modifier.padding(innerPadding)
        ) {
            composable(DestinoApp.LIVRO_CAIXA.rota) {
                LivroCaixaScreen(viewModel = livroCaixaViewModel)
            }
            composable(DestinoApp.PRODUTOS.rota) {
                ProdutosScreen(
                    viewModel = produtosViewModel,
                    onAbrirHistorico = { id -> navController.navigate(rotaHistoricoProduto(id)) { launchSingleTop = true } }
                )
            }
            composable(
                ROTA_HISTORICO_PRODUTO,
                arguments = listOf(navArgument("produtoId") { type = NavType.LongType })
            ) { entry ->
                val produtoId = entry.arguments?.getLong("produtoId") ?: 0L
                val estado by produtosViewModel.uiState.collectAsState()
                HistoricoProdutoScreen(
                    produto = estado.todosProdutos.firstOrNull { it.id == produtoId },
                    resumo = estado.vendasPorProduto[produtoId] ?: ResumoVendasProduto.VAZIO,
                    onVoltar = { navController.popBackStack() }
                )
            }
            composable(DestinoApp.COMPRAS.rota) {
                CompraNotaScreen(
                    viewModel = compraNotaViewModel,
                    onAbrirPalavrasChave = { navController.navigate(ROTA_PALAVRAS_CHAVE) { launchSingleTop = true } }
                )
            }
            composable(ROTA_PALAVRAS_CHAVE) {
                PalavrasChaveScreen(viewModel = palavrasChaveViewModel, onVoltar = { navController.popBackStack() })
            }
            composable(DestinoApp.CLIENTES.rota) {
                ClientesScreen(
                    viewModel = clientesViewModel,
                    onAbrirPix = { navController.navigate(ROTA_PIX) { launchSingleTop = true } }
                )
            }
            composable(ROTA_PIX) {
                PixScreen(viewModel = pixViewModel, onVoltar = { navController.popBackStack() })
            }
            composable(DestinoApp.HISTORICO.rota) {
                HistoricoScreen(viewModel = historicoViewModel)
            }
        }
    }
}
