package com.gestaoicj.app.data.repository

import com.gestaoicj.app.data.remote.OpenFoodFactsApi
import retrofit2.HttpException
import javax.inject.Inject

data class SugestaoProduto(
    val codigo: String,
    val nome: String,
    val imagemUrl: String?
)

class ProdutoInfoRepository @Inject constructor(
    private val api: OpenFoodFactsApi
) {

    private val cache = mutableMapOf<String, SugestaoProduto?>()

    // Devolve null quando o código não está na base pública
    suspend fun buscarSugestao(codigo: String): Result<SugestaoProduto?> = resultado {
        val cod = codigo.trim()
        require(cod.length in 8..14 && cod.all { it.isDigit() }) { "Código não é um EAN/UPC" }

        if (cache.containsKey(cod)) return@resultado cache[cod]

        val sugestao = try {
            val resposta = api.buscarProduto(cod)
            val p = resposta.product
            if (resposta.status != 1 || p == null) {
                null
            } else {
                val nomeBase = p.nomePt?.takeIf { it.isNotBlank() } ?: p.nome?.takeIf { it.isNotBlank() }
                nomeBase?.let {
                    val base = it.trim()
                    // só acrescenta marca e quantidade se ainda não fizerem parte do nome
                    fun extra(valor: String?) = valor?.trim()
                        ?.takeIf { v -> v.isNotEmpty() && !base.contains(v, ignoreCase = true) }
                    val marca = extra(p.marcas?.split(",")?.firstOrNull())
                    val nome = listOfNotNull(base, marca, extra(p.quantidade)).joinToString(" ")
                    SugestaoProduto(cod, nome, p.imagemUrl)
                }
            }
        } catch (e: HttpException) {
            // a API responde 404 quando o produto não existe
            if (e.code() == 404) null else throw e
        }

        cache[cod] = sugestao
        sugestao
    }
}
