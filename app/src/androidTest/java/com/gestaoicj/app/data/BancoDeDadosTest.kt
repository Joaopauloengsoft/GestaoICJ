package com.gestaoicj.app.data

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.gestaoicj.app.data.local.AppDatabase
import com.gestaoicj.app.data.local.Gatilhos
import com.gestaoicj.app.data.local.entity.MovimentoEntity
import com.gestaoicj.app.data.local.entity.ProdutoEntity
import com.gestaoicj.app.data.local.entity.UsuarioEntity
import com.gestaoicj.app.data.notificacao.Notificador
import com.gestaoicj.app.data.repository.EstoqueRepository
import com.gestaoicj.app.data.repository.SyncScheduler
import com.gestaoicj.app.data.local.entity.MotivoSaida
import com.gestaoicj.app.data.local.entity.TipoMovimento
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Testes do banco local (Room) usando um banco em memória:
 * gatilhos de integridade, consultas dos DAOs e regras do repositório.
 */
@RunWith(AndroidJUnit4::class)
class BancoDeDadosTest {

    private lateinit var db: AppDatabase
    private lateinit var repo: EstoqueRepository
    private val uid = "usuario-teste"

    @Before
    fun criarBanco() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .addCallback(Gatilhos.callback)
            .build()
        repo = EstoqueRepository(db, db.produtoDao(), db.movimentoDao(), db.usuarioDao(), SyncScheduler(context), Notificador(context))
        db.usuarioDao().salvar(UsuarioEntity(uid, "Maria", "maria@teste.com", createdAt = 0L))
    }

    @After
    fun fecharBanco() = db.close()

    private fun produto(id: String, qtd: Int, minimo: Int = 0, codigo: String = id) = ProdutoEntity(
        id = id, usuarioId = uid, codigoBarras = codigo, nome = "Produto $id",
        quantidade = qtd, estoqueMinimo = minimo, createdAt = 0L, updatedAt = 0L
    )

    private fun movimento(id: String, produtoId: String, qtd: Int, tipo: String = "ENTRADA") = MovimentoEntity(
        id = id, produtoId = produtoId, usuarioId = uid, usuarioNome = "Maria",
        tipo = tipo, quantidade = qtd, dataHora = 1L
    )

    private inline fun esperaErroDoBanco(bloco: () -> Unit) {
        try {
            bloco()
        } catch (e: SQLiteConstraintException) {
            return
        }
        throw AssertionError("O banco deveria ter recusado a operação")
    }

    @Test
    fun gatilhoRecusaQuantidadeNegativa() = runBlocking {
        esperaErroDoBanco { runBlocking { db.produtoDao().salvar(produto("p1", -1)) } }
    }

    @Test
    fun gatilhoRecusaMovimentoComQuantidadeZero() = runBlocking {
        db.produtoDao().salvar(produto("p1", 5))
        esperaErroDoBanco { runBlocking { db.movimentoDao().inserir(movimento("m1", "p1", 0)) } }
    }

    @Test
    fun gatilhoRecusaTipoInvalido() = runBlocking {
        db.produtoDao().salvar(produto("p1", 5))
        esperaErroDoBanco { runBlocking { db.movimentoDao().inserir(movimento("m1", "p1", 1, tipo = "TROCA")) } }
    }

    @Test
    fun historicoNaoPodeSerAlterado() = runBlocking {
        db.produtoDao().salvar(produto("p1", 5))
        db.movimentoDao().inserir(movimento("m1", "p1", 2))
        esperaErroDoBanco { runBlocking { db.movimentoDao().salvarTodos(listOf(movimento("m1", "p1", 99))) } }
        // marcar como sincronizado continua permitido
        db.movimentoDao().marcarSincronizado("m1")
    }

    @Test
    fun reposicaoListaSomenteAbaixoDoMinimo() = runBlocking {
        db.produtoDao().salvar(produto("p1", qtd = 2, minimo = 5))
        db.produtoDao().salvar(produto("p2", qtd = 10, minimo = 5))
        val lista = db.produtoDao().observarReposicao(uid).first()
        assertEquals(listOf("p1"), lista.map { it.id })
    }

    @Test
    fun saidaNaoDeixaEstoqueNegativo() = runBlocking {
        val p = repo.cadastrarProduto(uid, "789", "Caneta", qtdInicial = 3, minimo = 1).getOrThrow()
        val resultado = repo.registrarMovimento(uid, p.id, TipoMovimento.SAIDA, 5, MotivoSaida.VENDA)
        assertTrue(resultado.isFailure)
        assertEquals(3, db.produtoDao().buscarPorId(p.id)!!.quantidade)
    }

    @Test
    fun movimentoAtualizaSaldoEGravaHistorico() = runBlocking {
        val p = repo.cadastrarProduto(uid, "789", "Caneta", qtdInicial = 3, minimo = 1).getOrThrow()
        repo.registrarMovimento(uid, p.id, TipoMovimento.ENTRADA, 7).getOrThrow()
        repo.registrarMovimento(uid, p.id, TipoMovimento.SAIDA, 4, MotivoSaida.RETIRADA).getOrThrow()

        assertEquals(6, db.produtoDao().buscarPorId(p.id)!!.quantidade)
        val historico = db.movimentoDao().observarHistorico(uid, null, null, 0, Long.MAX_VALUE).first()
        // estoque inicial + entrada + saída
        assertEquals(3, historico.size)
    }

    @Test
    fun desfazerGeraEstornoSemApagarHistorico() = runBlocking {
        val p = repo.cadastrarProduto(uid, "789", "Caneta", qtdInicial = 10, minimo = 1).getOrThrow()
        val saida = repo.registrarMovimento(uid, p.id, TipoMovimento.SAIDA, 4, MotivoSaida.VENDA).getOrThrow()
        val estorno = repo.estornarMovimento(uid, saida.id).getOrThrow()

        assertEquals(TipoMovimento.ENTRADA.name, estorno.tipo)
        assertEquals(10, db.produtoDao().buscarPorId(p.id)!!.quantidade)
        // estoque inicial + saída + estorno: nada foi apagado
        val historico = db.movimentoDao().observarHistorico(uid, null, null, 0, Long.MAX_VALUE).first()
        assertEquals(3, historico.size)
    }

    @Test
    fun historicoFiltraPorProduto() = runBlocking {
        val a = repo.cadastrarProduto(uid, "111", "Caneta", 1, 0).getOrThrow()
        repo.cadastrarProduto(uid, "222", "Lápis", 1, 0).getOrThrow()
        val doProduto = db.movimentoDao().observarHistorico(uid, null, null, 0, Long.MAX_VALUE, a.id).first()
        assertEquals(listOf(a.id), doProduto.map { it.produtoId })
    }

    @Test
    fun codigoDeBarrasNaoPodeRepetir() = runBlocking {
        repo.cadastrarProduto(uid, "789", "Caneta", 1, 0).getOrThrow()
        assertTrue(repo.cadastrarProduto(uid, "789", "Lápis", 1, 0).isFailure)
    }
}
