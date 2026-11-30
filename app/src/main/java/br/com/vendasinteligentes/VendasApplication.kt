package br.com.vendasinteligentes

import android.app.Application
import br.com.vendasinteligentes.data.local.AppDatabase
import br.com.vendasinteligentes.data.ocr.LeitorTextoImagem
import br.com.vendasinteligentes.data.repository.PixConfigStore
import br.com.vendasinteligentes.data.repository.PixRepository
import br.com.vendasinteligentes.data.repository.VendasRepository
import br.com.vendasinteligentes.pix.NotificacoesApp

class VendasApplication : Application() {
    val database: AppDatabase by lazy { AppDatabase.getInstance(this) }
    val repository: VendasRepository by lazy { VendasRepository(database) }
    val pixConfigStore: PixConfigStore by lazy { PixConfigStore(this) }
    val pixRepository: PixRepository by lazy { PixRepository(database, { pixConfigStore.atual() }) }
    val leitorTextoImagem: LeitorTextoImagem by lazy { LeitorTextoImagem(this) }

    override fun onCreate() {
        super.onCreate()
        NotificacoesApp.criarCanais(this)
    }
}
