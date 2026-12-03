package com.gestaoicj.app.ui.historico

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File

/**
 * Gera um arquivo CSV com as movimentações exibidas e abre o menu de
 * compartilhamento do Android (e-mail, WhatsApp, Drive...).
 * O separador é ";" para abrir direto no Excel em português.
 */
fun exportarHistoricoCsv(context: Context, movimentacoes: List<Movimentacao>) {
    fun campo(valor: String?) = "\"" + (valor ?: "").replace("\"", "\"\"") + "\""

    val linhas = buildList {
        add("Data e hora;Tipo;Motivo;Produto;Quantidade;Unidade;Usuário;Observação")
        movimentacoes.forEach { m ->
            add(
                listOf(
                    campo(m.dataHora.replace(" · ", " ")),
                    campo(if (m.tipo == TipoMovimentacao.Entrada) "Entrada" else "Saída"),
                    campo(m.motivo),
                    campo(m.produto),
                    m.quantidade.toString(),
                    campo(m.unidade),
                    campo(m.usuario),
                    campo(m.observacao),
                ).joinToString(";")
            )
        }
    }

    val pasta = File(context.cacheDir, "exportacoes").apply { mkdirs() }
    val arquivo = File(pasta, "historico-estoque.csv")
    // BOM para o Excel reconhecer os acentos (UTF-8)
    arquivo.writeText("﻿" + linhas.joinToString("\r\n"), Charsets.UTF_8)

    val uri = FileProvider.getUriForFile(context, "${context.packageName}.arquivos", arquivo)
    val envio = Intent(Intent.ACTION_SEND).apply {
        type = "text/csv"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_SUBJECT, "Histórico do estoque - Gestão ICJ")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(envio, "Exportar histórico"))
}
