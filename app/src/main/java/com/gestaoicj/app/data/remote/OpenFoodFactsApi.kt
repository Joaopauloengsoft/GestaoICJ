package com.gestaoicj.app.data.remote

import com.google.gson.annotations.SerializedName
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

/*
 * API pública e gratuita do Open Food Facts, consumida com Retrofit.
 * Usada só como sugestão: quando o código lido não existe no estoque,
 * o app tenta descobrir o nome e a foto do produto.
 * Documentação: https://openfoodfacts.github.io/openfoodfacts-server/api/
 */
interface OpenFoodFactsApi {

    @GET("api/v2/product/{codigo}.json")
    suspend fun buscarProduto(
        @Path("codigo") codigo: String,
        @Query("fields") campos: String = "product_name,product_name_pt,brands,quantity,image_front_small_url"
    ): RespostaProdutoDto

    companion object {
        const val URL_BASE = "https://world.openfoodfacts.org/"
    }
}

data class RespostaProdutoDto(
    val code: String? = null,
    // 1 = encontrado, 0 = não encontrado
    val status: Int = 0,
    val product: ProdutoDto? = null
)

data class ProdutoDto(
    @SerializedName("product_name") val nome: String? = null,
    @SerializedName("product_name_pt") val nomePt: String? = null,
    @SerializedName("brands") val marcas: String? = null,
    @SerializedName("quantity") val quantidade: String? = null,
    @SerializedName("image_front_small_url") val imagemUrl: String? = null
)
