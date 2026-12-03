package com.gestaoicj.app.ui

import com.gestaoicj.app.ui.reposicao.ProdutoParaRepor
import com.gestaoicj.app.ui.reposicao.textoListaDeReposicao
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RegrasDeReposicaoTest {

    private val abaixo = ProdutoParaRepor("1", "Álcool em gel", "ICJ-003", estoqueAtual = 4, estoqueMinimo = 10, unidade = "un")
    private val noMinimo = ProdutoParaRepor("2", "Papel A4", "ICJ-001", estoqueAtual = 24, estoqueMinimo = 24, unidade = "resmas")

    @Test
    fun calculaQuantoFaltaParaOMinimo() {
        assertEquals(6, abaixo.quantidadeFaltante)
        assertEquals(0, noMinimo.quantidadeFaltante)
    }

    @Test
    fun diferenciaAbaixoDoMinimoDeNoMinimo() {
        assertTrue(abaixo.abaixoDoMinimo)
        assertFalse(noMinimo.abaixoDoMinimo)
    }

    @Test
    fun listaCompartilhadaTrazTodosOsProdutos() {
        val texto = textoListaDeReposicao(listOf(abaixo, noMinimo))
        assertTrue(texto.contains("Álcool em gel (ICJ-003): 4/10 un - faltam 6"))
        assertTrue(texto.contains("Papel A4 (ICJ-001): 24/24 resmas - no mínimo"))
    }
}
