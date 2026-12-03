package com.gestaoicj.app.data.repository

import com.gestaoicj.app.data.local.dao.MovimentoDao
import com.gestaoicj.app.data.local.dao.ProdutoDao
import com.gestaoicj.app.data.remote.toMap
import com.gestaoicj.app.data.remote.toMovimentoEntity
import com.gestaoicj.app.data.remote.toProdutoEntity
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await
import javax.inject.Inject

/*
 * Estratégia offline-first: o Room é a fonte da verdade e o Firestore é a
 * cópia na nuvem. Estrutura no Firestore:
 *   usuarios/{uid}
 *   usuarios/{uid}/produtos/{produtoId}
 *   usuarios/{uid}/movimentos/{movimentoId}
 */
class SyncRepository @Inject constructor(
    private val db: FirebaseFirestore,
    private val produtoDao: ProdutoDao,
    private val movimentoDao: MovimentoDao
) {

    private companion object {
        // limite do Firestore é 500 operações por lote
        const val TAMANHO_LOTE = 400
    }

    suspend fun enviarPendentes(uid: String) {
        val ref = db.collection("usuarios").document(uid)

        // Produtos antes dos movimentos, para o histórico nunca apontar
        // para um produto que ainda não existe na nuvem
        for (lote in produtoDao.pendentes(uid).chunked(TAMANHO_LOTE)) {
            val batch = db.batch()
            lote.forEach { batch.set(ref.collection("produtos").document(it.id), it.toMap()) }
            batch.commit().await()
            // só marca se o produto não mudou enquanto o lote era enviado
            lote.forEach { produtoDao.marcarSincronizado(it.id, it.updatedAt) }
        }

        for (lote in movimentoDao.pendentes(uid).chunked(TAMANHO_LOTE)) {
            val batch = db.batch()
            lote.forEach { batch.set(ref.collection("movimentos").document(it.id), it.toMap()) }
            batch.commit().await()
            lote.forEach { movimentoDao.marcarSincronizado(it.id) }
        }
    }

    // Produtos antes de movimentos por causa da FK no Room
    suspend fun baixarTudo(uid: String) {
        val ref = db.collection("usuarios").document(uid)

        val produtosDaNuvem = ref.collection("produtos").get().await().documents
            .map { it.toProdutoEntity(uid) }

        for (daNuvem in produtosDaNuvem) {
            val local = produtoDao.buscarPorId(daNuvem.id)
            // última escrita vence, mas nunca sobrescreve alteração local pendente
            val deveSobrescrever = local == null ||
                    (local.sincronizado && daNuvem.updatedAt >= local.updatedAt)
            if (deveSobrescrever) produtoDao.salvar(daNuvem)
        }

        // ignora movimentos cujo produto não existe localmente (evita erro de FK)
        val movimentos = ref.collection("movimentos").get().await().documents
            .map { it.toMovimentoEntity(uid) }
            .filter { produtoDao.buscarPorId(it.produtoId) != null }

        movimentoDao.salvarTodos(movimentos)
    }
}
