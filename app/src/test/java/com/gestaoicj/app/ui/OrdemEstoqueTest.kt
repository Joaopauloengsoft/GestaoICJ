package com.gestaoicj.app.ui

import com.gestaoicj.app.ui.estoque.OrdemEstoque
import com.gestaoicj.app.ui.estoque.Produto
import com.gestaoicj.app.ui.estoque.ordenar
import org.junit.Assert.assertEquals
import org.junit.Test

class OrdemEstoqueTest {

    private val produtos = listOf(
        Produto("1", "caneta", "1", "", saldo = 30, unidade = "un"),
        Produto("2", "Álcool", "2", "", saldo = 2, unidade = "un", estoqueBaixo = true),
        Produto("3", "Borracha", "3", "", saldo = 10, unidade = "un"),
    )

    @Test
    fun ordenaPorNomeIgnorandoAcentoEMaiusculas() {
        // Álcool, Borracha, caneta
        assertEquals(listOf("2", "3", "1"), produtos.ordenar(OrdemEstoque.Nome).map { it.id })
    }

    @Test
    fun estoqueBaixoVemPrimeiro() {
        assertEquals("2", produtos.ordenar(OrdemEstoque.EstoqueBaixo).first().id)
    }

    @Test
    fun ordenaPorSaldo() {
        assertEquals(listOf("2", "3", "1"), produtos.ordenar(OrdemEstoque.MenorSaldo).map { it.id })
        assertEquals(listOf("1", "3", "2"), produtos.ordenar(OrdemEstoque.MaiorSaldo).map { it.id })
    }
}
