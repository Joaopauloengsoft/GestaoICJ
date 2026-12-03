package com.gestaoicj.app.data

import com.gestaoicj.app.data.remote.OpenFoodFactsApi
import com.gestaoicj.app.data.remote.ProdutoDto
import com.gestaoicj.app.data.remote.RespostaProdutoDto
import com.gestaoicj.app.data.repository.ProdutoInfoRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Testa o tratamento da resposta da API com uma implementação falsa (sem internet). */
class ProdutoInfoRepositoryTest {

    private class ApiFalsa(private val resposta: RespostaProdutoDto) : OpenFoodFactsApi {
        var chamadas = 0
        override suspend fun buscarProduto(codigo: String, campos: String): RespostaProdutoDto {
            chamadas++
            return resposta
        }
    }

    @Test
    fun montaNomeComMarcaEQuantidade() = runBlocking {
        val api = ApiFalsa(
            RespostaProdutoDto(
                status = 1,
                product = ProdutoDto(nome = "Refrigerante", marcas = "Marca X, Outra", quantidade = "2l", imagemUrl = "http://img")
            )
        )
        val sugestao = ProdutoInfoRepository(api).buscarSugestao("7894900011517").getOrThrow()!!
        assertEquals("Refrigerante Marca X 2l", sugestao.nome)
        assertEquals("http://img", sugestao.imagemUrl)
    }

    @Test
    fun naoRepeteMarcaQueJaEstaNoNome() = runBlocking {
        val api = ApiFalsa(
            RespostaProdutoDto(
                status = 1,
                product = ProdutoDto(nome = "Refrigerante Coca-Cola 2Lt", marcas = "Coca-Cola", quantidade = "2l")
            )
        )
        val sugestao = ProdutoInfoRepository(api).buscarSugestao("7894900011517").getOrThrow()!!
        assertEquals("Refrigerante Coca-Cola 2Lt", sugestao.nome)
    }

    @Test
    fun produtoNaoEncontradoDevolveNull() = runBlocking {
        val api = ApiFalsa(RespostaProdutoDto(status = 0))
        assertNull(ProdutoInfoRepository(api).buscarSugestao("7894900011517").getOrThrow())
    }

    @Test
    fun codigoInternoNaoConsultaApi() = runBlocking {
        val api = ApiFalsa(RespostaProdutoDto(status = 0))
        val resultado = ProdutoInfoRepository(api).buscarSugestao("ICJ-001")
        assertTrue(resultado.isFailure)
        assertEquals(0, api.chamadas)
    }

    @Test
    fun repeteConsultaUsandoCache() = runBlocking {
        val api = ApiFalsa(RespostaProdutoDto(status = 1, product = ProdutoDto(nome = "Café")))
        val repo = ProdutoInfoRepository(api)
        repo.buscarSugestao("7891234567895")
        repo.buscarSugestao("7891234567895")
        assertEquals(1, api.chamadas)
    }
}
