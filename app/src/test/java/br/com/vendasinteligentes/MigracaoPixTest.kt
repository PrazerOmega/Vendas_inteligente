package br.com.vendasinteligentes

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import br.com.vendasinteligentes.data.local.AppDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Banco v5 real (criado a partir de app/schemas/.../5.json) migrando para v6 sem perder dados. */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class MigracaoPixTest {

    private fun sqlDoSchema(versao: Int): List<String> {
        val arquivo = File("schemas/br.com.vendasinteligentes.data.local.AppDatabase/$versao.json")
        val db = JSONObject(arquivo.readText()).getJSONObject("database")
        val entidades = db.getJSONArray("entities")
        val sqls = mutableListOf<String>()
        for (i in 0 until entidades.length()) {
            val e = entidades.getJSONObject(i)
            val tabela = e.getString("tableName")
            sqls += e.getString("createSql").replace("\${TABLE_NAME}", tabela)
            val indices = e.optJSONArray("indices") ?: continue
            for (j in 0 until indices.length()) {
                sqls += indices.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", tabela)
            }
        }
        return sqls
    }

    @Test
    fun migracao5Para6_preservaVendasEAdicionaTabelasPix(): Unit = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val nome = "test_migration_5_6.db"
        context.deleteDatabase(nome)

        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(nome)
                .callback(object : SupportSQLiteOpenHelper.Callback(5) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        sqlDoSchema(5).forEach { db.execSQL(it) }
                        db.execSQL("INSERT INTO clientes (id, nome, nomeNormalizado) VALUES (1, 'Ana', 'ana')")
                        db.execSQL("INSERT INTO vendas (id, clienteId, dataHoraOcorrencia, dataHoraRegistro, valorTotalCentavos) VALUES (7, 1, 100, 100, 700)")
                        db.execSQL("INSERT INTO movimentacoes_conta (clienteId, tipo, valorCentavos, dataHoraOcorrencia, dataHoraRegistro, descricao, vendaId) VALUES (1, 'COMPRA', 700, 100, 100, 'Compra', 7)")
                    }
                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
                })
                .build()
        )
        helper.writableDatabase.close()
        helper.close()

        // O Room valida o schema resultante contra as entidades e falha se a migração estiver incompleta
        val database = Room.databaseBuilder(context, AppDatabase::class.java, nome)
            .addMigrations(AppDatabase.MIGRATION_3_4, AppDatabase.MIGRATION_4_5, AppDatabase.MIGRATION_5_6, AppDatabase.MIGRATION_6_7, AppDatabase.MIGRATION_7_8, AppDatabase.MIGRATION_8_9)
            .allowMainThreadQueries()
            .build()

        val extrato = database.movimentacaoContaDao().getExtratoCliente(1).first()
        assertEquals(1, extrato.size)
        assertEquals(7L, extrato.first().movimentacao.vendaId)
        assertNull(extrato.first().vendaPagaEm)
        assertTrue(extrato.first().vendaEmAberto)
        assertTrue(database.pixDao().getPendentesSync().isEmpty())

        database.close()
        context.deleteDatabase(nome)
    }

    @Test
    fun migracao6Para7_preservaProdutosECriaPalavrasChave(): Unit = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val nome = "test_migration_6_7.db"
        context.deleteDatabase(nome)

        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(nome)
                .callback(object : SupportSQLiteOpenHelper.Callback(6) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        sqlDoSchema(6).forEach { db.execSQL(it) }
                        db.execSQL("INSERT INTO produtos (id, nome, variante, custoAquisicaoCentavos, precoVendaCentavos, estoqueAtual) VALUES (5, 'monster', NULL, 800, 1200, 6)")
                    }
                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
                })
                .build()
        )
        helper.writableDatabase.close()
        helper.close()

        val database = Room.databaseBuilder(context, AppDatabase::class.java, nome)
            .addMigrations(AppDatabase.MIGRATION_3_4, AppDatabase.MIGRATION_4_5, AppDatabase.MIGRATION_5_6, AppDatabase.MIGRATION_6_7, AppDatabase.MIGRATION_7_8, AppDatabase.MIGRATION_8_9)
            .allowMainThreadQueries()
            .build()

        assertEquals(6, database.produtoDao().getById(5)!!.estoqueAtual)
        val repo = br.com.vendasinteligentes.data.repository.VendasRepository(database)
        repo.adicionarPalavraChave("ENERG MONSTER", 5).getOrThrow()
        assertEquals(5L, repo.getPalavrasChaveSync().single().produtoId)

        database.close()
        context.deleteDatabase(nome)
    }

    @Test
    fun migracao7Para8_preservaProdutosSemPromocao(): Unit = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val nome = "test_migration_7_8.db"
        context.deleteDatabase(nome)

        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(nome)
                .callback(object : SupportSQLiteOpenHelper.Callback(7) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        sqlDoSchema(7).forEach { db.execSQL(it) }
                        db.execSQL("INSERT INTO produtos (id, nome, variante, custoAquisicaoCentavos, precoVendaCentavos, estoqueAtual) VALUES (5, 'monster', NULL, 800, 1200, 6)")
                    }
                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
                })
                .build()
        )
        helper.writableDatabase.close()
        helper.close()

        val database = Room.databaseBuilder(context, AppDatabase::class.java, nome)
            .addMigrations(AppDatabase.MIGRATION_7_8, AppDatabase.MIGRATION_8_9)
            .allowMainThreadQueries()
            .build()

        val produto = database.produtoDao().getById(5)!!
        assertEquals(6, produto.estoqueAtual)
        assertNull(produto.precoPromocionalCentavos)
        assertEquals(1200L, produto.precoEfetivoCentavos)

        database.close()
        context.deleteDatabase(nome)
    }

    @Test
    fun migracao8Para9_preservaItensVendidosSemPromocao(): Unit = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val nome = "test_migration_8_9.db"
        context.deleteDatabase(nome)

        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(nome)
                .callback(object : SupportSQLiteOpenHelper.Callback(8) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        sqlDoSchema(8).forEach { db.execSQL(it) }
                        db.execSQL("INSERT INTO clientes (id, nome, nomeNormalizado) VALUES (1, 'Fulano', 'fulano')")
                        db.execSQL("INSERT INTO produtos (id, nome, variante, custoAquisicaoCentavos, precoVendaCentavos, estoqueAtual) VALUES (5, 'monster', NULL, 800, 1200, 6)")
                        db.execSQL("INSERT INTO vendas (id, clienteId, dataHoraOcorrencia, dataHoraRegistro, valorTotalCentavos) VALUES (7, 1, 1000, 1000, 2400)")
                        db.execSQL("INSERT INTO itens_venda (id, vendaId, produtoId, nomeProdutoSnapshot, quantidade, precoUnitarioCentavos, custoUnitarioCentavos, valorTotalItemCentavos) VALUES (1, 7, 5, 'monster', 2, 1200, 800, 2400)")
                    }
                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
                })
                .build()
        )
        helper.writableDatabase.close()
        helper.close()

        val database = Room.databaseBuilder(context, AppDatabase::class.java, nome)
            .addMigrations(AppDatabase.MIGRATION_8_9)
            .allowMainThreadQueries()
            .build()

        val item = database.vendaDao().getVendaComItensById(7)!!.itens.single()
        assertEquals(2400L, item.valorTotalItemCentavos)
        assertNull(item.precoNormalCentavos)

        database.close()
        context.deleteDatabase(nome)
    }
}
