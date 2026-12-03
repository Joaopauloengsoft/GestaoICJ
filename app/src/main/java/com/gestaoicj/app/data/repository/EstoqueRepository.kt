package com.gestaoicj.app.data.repository

import androidx.room.withTransaction
import com.gestaoicj.app.data.local.AppDatabase
import com.gestaoicj.app.data.local.dao.MovimentoDao
import com.gestaoicj.app.data.local.dao.ProdutoDao
import com.gestaoicj.app.data.local.dao.UsuarioDao
import com.gestaoicj.app.data.local.entity.MotivoSaida
import com.gestaoicj.app.data.local.entity.MovimentoEntity
import com.gestaoicj.app.data.local.entity.ProdutoEntity
import com.gestaoicj.app.data.local.entity.TipoMovimento
import com.gestaoicj.app.data.notificacao.Notificador
import java.util.UUID
import javax.inject.Inject

class EstoqueRepository @Inject constructor(
    private val db: AppDatabase,
    private val produtoDao: ProdutoDao,
    private val movimentoDao: MovimentoDao,
    private val usuarioDao: UsuarioDao,
    private val scheduler: SyncScheduler,
    private val notificador: Notificador
) {

    private companion object {
        const val QTD_MAX = 1_000_000
    }

    fun observarEstoque(uid: String, busca: String = "") =
        produtoDao.observarEstoque(uid, busca.trim())

    fun observarReposicao(uid: String) =
        produtoDao.observarReposicao(uid)

    fun observarHistorico(
        uid: String,
        tipo: TipoMovimento? = null,
        motivo: MotivoSaida? = null,
        inicio: Long = 0L,
        fim: Long = Long.MAX_VALUE,
        produtoId: String? = null
    ) = movimentoDao.observarHistorico(uid, tipo?.name, motivo?.name, inicio, fim, produtoId)

    suspend fun buscarProdutoPorId(uid: String, id: String): ProdutoEntity? =
        produtoDao.buscarPorId(id)?.takeIf { it.usuarioId == uid && !it.excluido }

    suspend fun buscarProdutoAtivo(uid: String, codigo: String): ProdutoEntity? =
        produtoDao.buscarPorCodigo(uid, codigo.trim())?.takeIf { !it.excluido }

    suspend fun cadastrarProduto(
        uid: String,
        codigo: String,
        nome: String,
        qtdInicial: Int,
        minimo: Int,
        unidade: String = "un",
        imagemUrl: String? = null
    ): Result<ProdutoEntity> = resultado {
        val cod = codigo.trim()
        require(cod.isNotEmpty()) { "Código de barras inválido" }
        require(nome.isNotBlank()) { "Informe o nome do produto" }
        require(unidade.isNotBlank()) { "Informe a unidade" }
        require(qtdInicial in 0..QTD_MAX) { "Quantidade inicial inválida" }
        require(minimo in 0..QTD_MAX) { "Estoque mínimo inválido" }

        val agora = System.currentTimeMillis()

        val produto = db.withTransaction {
            val quem = nomeDe(uid)

            val existente = produtoDao.buscarPorCodigo(uid, cod)
            if (existente != null && !existente.excluido) {
                error("Já existe um produto com este código")
            }

            val salvo = if (existente != null) {
                existente.copy(
                    nome = nome.trim(),
                    estoqueMinimo = minimo,
                    unidade = unidade.trim(),
                    imagemUrl = imagemUrl ?: existente.imagemUrl,
                    quantidade = existente.quantidade + qtdInicial,
                    excluido = false,
                    updatedAt = agora,
                    sincronizado = false
                )
            } else {
                ProdutoEntity(
                    id = UUID.randomUUID().toString(),
                    usuarioId = uid,
                    codigoBarras = cod,
                    nome = nome.trim(),
                    quantidade = qtdInicial,
                    estoqueMinimo = minimo,
                    unidade = unidade.trim(),
                    imagemUrl = imagemUrl,
                    createdAt = agora,
                    updatedAt = agora
                )
            }

            produtoDao.salvar(salvo)
            if (qtdInicial > 0) {
                movimentoDao.inserir(
                    novoMovimento(uid, quem, salvo.id, TipoMovimento.ENTRADA, null, qtdInicial, agora, "Estoque inicial")
                )
            }
            salvo
        }

        scheduler.agendar()
        produto
    }

    suspend fun registrarMovimento(
        uid: String,
        produtoId: String,
        tipo: TipoMovimento,
        quantidade: Int,
        motivo: MotivoSaida? = null,
        observacao: String? = null
    ): Result<MovimentoEntity> = resultado {
        require(quantidade > 0) { "A quantidade deve ser maior que zero" }
        require(quantidade <= QTD_MAX) { "Quantidade muito grande" }

        val motivoFinal: MotivoSaida? = when (tipo) {
            TipoMovimento.ENTRADA -> null
            TipoMovimento.SAIDA ->
                requireNotNull(motivo) { "Informe o motivo da saída: venda ou retirada" }
        }

        var alertaEstoqueBaixo: ProdutoEntity? = null
        val movimento = db.withTransaction {
            val quem = nomeDe(uid)

            val produto = produtoDao.buscarPorId(produtoId)
                ?.takeIf { it.usuarioId == uid && !it.excluido }
                ?: error("Produto não encontrado")

            val nova = when (tipo) {
                TipoMovimento.ENTRADA -> produto.quantidade + quantidade
                TipoMovimento.SAIDA -> produto.quantidade - quantidade
            }
            check(nova >= 0) { "Estoque insuficiente (disponível: ${produto.quantidade})" }

            val agora = System.currentTimeMillis()
            val atualizado = produto.copy(quantidade = nova, updatedAt = agora, sincronizado = false)
            produtoDao.salvar(atualizado)
            // avisa só na saída que fez o produto chegar ao mínimo (não a cada saída)
            if (produto.quantidade > produto.estoqueMinimo && nova <= produto.estoqueMinimo) {
                alertaEstoqueBaixo = atualizado
            }
            novoMovimento(uid, quem, produto.id, tipo, motivoFinal, quantidade, agora, observacao?.trim()?.ifEmpty { null })
                .also { movimentoDao.inserir(it) }
        }

        alertaEstoqueBaixo?.let { notificador.estoqueBaixo(it) }
        scheduler.agendar()
        movimento
    }

    /**
     * Desfaz um movimento registrando o movimento contrário (estorno).
     * O histórico nunca é apagado nem alterado: a correção também fica registrada.
     */
    suspend fun estornarMovimento(uid: String, movimentoId: String): Result<MovimentoEntity> = resultado {
        val original = movimentoDao.buscarPorId(movimentoId)
            ?.takeIf { it.usuarioId == uid }
            ?: error("Movimento não encontrado")

        val (tipo, motivo) = when (original.tipo) {
            TipoMovimento.ENTRADA.name -> TipoMovimento.SAIDA to MotivoSaida.RETIRADA
            else -> TipoMovimento.ENTRADA to null
        }
        registrarMovimento(
            uid = uid,
            produtoId = original.produtoId,
            tipo = tipo,
            quantidade = original.quantidade,
            motivo = motivo,
            observacao = "Estorno: movimento desfeito pelo usuário"
        ).getOrThrow()
    }

    suspend fun editarProduto(
        uid: String,
        produtoId: String,
        nome: String,
        minimo: Int,
        unidade: String
    ): Result<Unit> = resultado {
        require(nome.isNotBlank()) { "Informe o nome do produto" }
        require(unidade.isNotBlank()) { "Informe a unidade" }
        require(minimo in 0..QTD_MAX) { "Estoque mínimo inválido" }

        db.withTransaction {
            val produto = produtoDao.buscarPorId(produtoId)
                ?.takeIf { it.usuarioId == uid && !it.excluido }
                ?: error("Produto não encontrado")

            produtoDao.salvar(
                produto.copy(
                    nome = nome.trim(),
                    estoqueMinimo = minimo,
                    unidade = unidade.trim(),
                    updatedAt = System.currentTimeMillis(),
                    sincronizado = false
                )
            )
        }
        scheduler.agendar()
    }

    suspend fun excluirProduto(uid: String, produtoId: String): Result<Unit> = resultado {
        db.withTransaction {
            val quem = nomeDe(uid)

            val produto = produtoDao.buscarPorId(produtoId)
                ?.takeIf { it.usuarioId == uid && !it.excluido }
                ?: error("Produto não encontrado")

            val agora = System.currentTimeMillis()
            if (produto.quantidade > 0) {
                movimentoDao.inserir(
                    novoMovimento(uid, quem, produto.id, TipoMovimento.SAIDA, MotivoSaida.RETIRADA, produto.quantidade, agora, "Exclusão do produto")
                )
            }
            produtoDao.salvar(produto.copy(quantidade = 0, excluido = true, updatedAt = agora, sincronizado = false))
        }
        scheduler.agendar()
    }

    private suspend fun nomeDe(uid: String): String =
        usuarioDao.buscarPorId(uid)?.nome ?: error("Usuário não encontrado")

    private fun novoMovimento(
        uid: String,
        usuarioNome: String,
        produtoId: String,
        tipo: TipoMovimento,
        motivo: MotivoSaida?,
        quantidade: Int,
        agora: Long,
        observacao: String?
    ) = MovimentoEntity(
        id = UUID.randomUUID().toString(),
        produtoId = produtoId,
        usuarioId = uid,
        usuarioNome = usuarioNome,
        tipo = tipo.name,
        motivo = motivo?.name,
        quantidade = quantidade,
        dataHora = agora,
        observacao = observacao
    )
}
