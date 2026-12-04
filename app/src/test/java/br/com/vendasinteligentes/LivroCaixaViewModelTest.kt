package br.com.vendasinteligentes

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import br.com.vendasinteligentes.data.local.AppDatabase
import br.com.vendasinteligentes.data.local.entity.Produto
import br.com.vendasinteligentes.data.repository.PixRepository
import br.com.vendasinteligentes.data.repository.VendasRepository
import br.com.vendasinteligentes.ui.viewmodel.LivroCaixaUiState
import br.com.vendasinteligentes.ui.viewmodel.LivroCaixaViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExecutorCoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.newSingleThreadContext
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Confirmação do lote no livro-caixa: nunca grava duas vezes nem grava a prévia de um texto antigo. */
@OptIn(ExperimentalCoroutinesApi::class, kotlinx.coroutines.DelicateCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class LivroCaixaViewModelTest {

    private lateinit var database: AppDatabase
    private lateinit var repository: VendasRepository
    private lateinit var viewModel: LivroCaixaViewModel
    private lateinit var main: ExecutorCoroutineDispatcher
    private var cocaId = 0L

    @Before
    fun setup() = runBlocking {
        // Main em thread própria: o ViewModel roda de verdade (debounce, Room, Dispatchers.Default)
        main = newSingleThreadContext("main-teste")
        Dispatchers.setMain(main)

        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = VendasRepository(database)
        cocaId = database.produtoDao().insert(
            Produto(nome = "Coca", custoAquisicaoCentavos = 300, precoVendaCentavos = 500, estoqueAtual = 10)
        )
        viewModel = LivroCaixaViewModel(repository, PixRepository(database, { null }))
    }

    @After
    fun tearDown() {
        database.close()
        Dispatchers.resetMain()
        main.close()
    }

    private suspend fun esperar(condicao: (LivroCaixaUiState) -> Boolean): LivroCaixaUiState =
        withTimeout(5_000) { viewModel.uiState.first(condicao) }

    private suspend fun vendas() = database.vendaDao().getAllVendasComItens().first()

    private suspend fun estoqueCoca() = database.produtoDao().getById(cocaId)!!.estoqueAtual

    @Test
    fun confirmarVariasVezes_gravaOLoteUmaVezSoELimpaORascunho() = runBlocking {
        viewModel.onTextoAlterado("Maria comprou 1 Coca")
        esperar { it.podeConfirmar }

        // Dois toques seguidos, antes da primeira gravação terminar
        viewModel.confirmarLote()
        viewModel.confirmarLote()
        val depois = esperar { it.mensagemSucesso != null }
        // E mais um toque depois de gravado
        viewModel.confirmarLote()
        esperar { !it.emExecucao }

        assertEquals(1, vendas().size)
        assertEquals(9, estoqueCoca())
        assertEquals("", depois.textoRascunho)
        assertNull(depois.resultado)
        assertFalse(depois.podeConfirmar)
        assertEquals(1, depois.vendasRegistradas.size)
        assertNull(database.rascunhoDao().getRascunhoSync())
    }

    @Test
    fun confirmarLogoAposEditar_naoGravaAPreviaDoTextoAntigo() = runBlocking {
        viewModel.onTextoAlterado("Maria comprou 1 Coca")
        esperar { it.podeConfirmar }

        // Troca a quantidade e confirma antes da nova interpretação (debounce de 400 ms)
        viewModel.onTextoAlterado("Maria comprou 2 Coca")
        assertFalse(viewModel.uiState.value.podeConfirmar)
        viewModel.confirmarLote()
        assertEquals(0, vendas().size)

        // Quando a prévia do texto novo fica pronta, grava a quantidade nova
        esperar { it.podeConfirmar && it.textoInterpretado == "Maria comprou 2 Coca" }
        viewModel.confirmarLote()
        esperar { it.mensagemSucesso != null }

        val itens = vendas().single().itens
        assertEquals(2, itens.single().quantidade)
        assertEquals(8, estoqueCoca())
    }
}
