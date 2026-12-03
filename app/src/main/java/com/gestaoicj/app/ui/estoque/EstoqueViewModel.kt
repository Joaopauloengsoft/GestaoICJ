package com.gestaoicj.app.ui.estoque

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gestaoicj.app.data.local.dao.MovimentoComProduto
import com.gestaoicj.app.data.local.entity.MotivoSaida
import com.gestaoicj.app.data.local.entity.ProdutoEntity
import com.gestaoicj.app.data.local.entity.TipoMovimento
import com.gestaoicj.app.data.repository.AuthRepository
import com.gestaoicj.app.data.repository.EstoqueRepository
import com.gestaoicj.app.data.repository.ProdutoInfoRepository
import com.gestaoicj.app.data.repository.SugestaoProduto
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import com.gestaoicj.app.data.repository.mensagemAmigavel
import com.gestaoicj.app.ui.historico.FiltroMovimentacao
import com.gestaoicj.app.ui.historico.Movimentacao
import com.gestaoicj.app.ui.historico.PeriodoHistorico
import com.gestaoicj.app.ui.mapper.formatarDia
import com.gestaoicj.app.ui.mapper.formatarDiaCompleto
import com.gestaoicj.app.ui.mapper.paraReposicao
import com.gestaoicj.app.ui.mapper.paraTela
import com.gestaoicj.app.ui.reposicao.ProdutoParaRepor
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class EstoqueViewModel @Inject constructor(
    private val authRepo: AuthRepository,
    private val repo: EstoqueRepository,
    private val infoRepo: ProdutoInfoRepository,
) : ViewModel() {

    private companion object {
        const val UM_DIA_MS = 24L * 60 * 60 * 1000
    }

    private val uid: Flow<String?> = authRepo.uidFlow

    private val _busca = MutableStateFlow("")
    val busca: StateFlow<String> = _busca

    fun onBuscaChange(texto: String) {
        _busca.value = texto
    }

    private val _ordem = MutableStateFlow(OrdemEstoque.Nome)
    val ordem: StateFlow<OrdemEstoque> = _ordem

    fun onOrdemChange(ordem: OrdemEstoque) {
        _ordem.value = ordem
    }

    val produtos: StateFlow<List<Produto>> =
        combine(uid, _busca) { u, b -> u to b }
            .flatMapLatest { (u, b) ->
                if (u == null) flowOf(emptyList<ProdutoEntity>()) else repo.observarEstoque(u, b)
            }
            .map { lista -> lista.map { it.paraTela() } }
            .combine(_ordem) { lista, ordem -> lista.ordenar(ordem) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val totalCadastrados: StateFlow<Int> =
        uid.flatMapLatest { u ->
            if (u == null) flowOf(0) else repo.observarEstoque(u).map { it.size }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    val reposicao: StateFlow<List<ProdutoParaRepor>> =
        uid.flatMapLatest { u ->
            if (u == null) flowOf(emptyList<ProdutoEntity>()) else repo.observarReposicao(u)
        }
            .map { lista -> lista.map { it.paraReposicao() }.sortedByDescending { it.abaixoDoMinimo } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _filtro = MutableStateFlow(FiltroMovimentacao.Todas)
    val filtro: StateFlow<FiltroMovimentacao> = _filtro

    fun onFiltroChange(filtro: FiltroMovimentacao) {
        _filtro.value = filtro
    }

    private val _periodo = MutableStateFlow(PeriodoHistorico.SeteDias)
    val periodo: StateFlow<PeriodoHistorico> = _periodo

    fun onPeriodoChange(periodo: PeriodoHistorico) {
        _periodo.value = periodo
    }

    // Filtro opcional por produto (aberto a partir da tela Editar produto)
    private val _produtoHistorico = MutableStateFlow<Produto?>(null)
    val produtoHistorico: StateFlow<Produto?> = _produtoHistorico

    fun filtrarHistoricoPorProduto(produto: Produto?) {
        _produtoHistorico.value = produto
        if (produto != null) _periodo.value = PeriodoHistorico.Tudo
    }

    fun periodoTexto(periodo: PeriodoHistorico): String {
        val dias = periodo.dias ?: return "Todo o histórico"
        val agora = System.currentTimeMillis()
        return "${formatarDia(agora - dias * UM_DIA_MS)} – ${formatarDiaCompleto(agora)}"
    }

    val movimentacoes: StateFlow<List<Movimentacao>> =
        combine(uid, _filtro, _periodo, _produtoHistorico) { u, f, p, prod -> Quadra(u, f, p, prod?.id) }
            .flatMapLatest { (u, f, p, produtoId) ->
                if (u == null) {
                    flowOf(emptyList<MovimentoComProduto>())
                } else {
                    val tipo = when (f) {
                        FiltroMovimentacao.Todas -> null
                        FiltroMovimentacao.Entradas -> TipoMovimento.ENTRADA
                        FiltroMovimentacao.Saidas -> TipoMovimento.SAIDA
                    }
                    val inicio = p.dias?.let { System.currentTimeMillis() - it * UM_DIA_MS } ?: 0L
                    repo.observarHistorico(u, tipo = tipo, inicio = inicio, produtoId = produtoId)
                }
            }
            .map { lista -> lista.map { it.paraTela() } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _operacaoErro = MutableStateFlow<String?>(null)
    val operacaoErro: StateFlow<String?> = _operacaoErro

    private val _operacaoConcluida = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val operacaoConcluida: SharedFlow<Unit> = _operacaoConcluida

    fun limparErroOperacao() { _operacaoErro.value = null }

    private val _produtoSelecionado = MutableStateFlow<Produto?>(null)
    val produtoSelecionado: StateFlow<Produto?> = _produtoSelecionado

    fun selecionarProduto(produto: Produto) { _produtoSelecionado.value = produto }

    /** Usado pela tela Reposição, que só conhece o id do produto. */
    suspend fun selecionarProdutoPorId(id: String): Boolean {
        val u = authRepo.uidAtual ?: return false
        val entidade = repo.buscarProdutoPorId(u, id) ?: return false
        selecionarProduto(entidade.paraTela())
        return true
    }

    // Sugestão de nome/foto vinda da API Open Food Facts (Retrofit)
    private val _sugestao = MutableStateFlow<SugestaoProduto?>(null)
    val sugestao: StateFlow<SugestaoProduto?> = _sugestao
    private var buscaSugestao: Job? = null

    fun buscarSugestao(codigo: String) {
        buscaSugestao?.cancel()
        val cod = codigo.trim()
        if (_sugestao.value?.codigo != cod) _sugestao.value = null
        if (cod.length < 8) return
        buscaSugestao = viewModelScope.launch {
            delay(500) // espera o usuário parar de digitar
            // sem internet ou código fora da base: o cadastro segue normal
            infoRepo.buscarSugestao(cod).onSuccess { _sugestao.value = it }
        }
    }

    fun limparSugestao() {
        buscaSugestao?.cancel()
        _sugestao.value = null
    }

    fun cadastrarProduto(codigo: String, nome: String, qtdInicial: Int, minimo: Int, unidade: String) {
        viewModelScope.launch {
            val u = authRepo.uidAtual ?: return@launch
            val imagem = _sugestao.value?.takeIf { it.codigo == codigo.trim() }?.imagemUrl
            repo.cadastrarProduto(u, codigo, nome, qtdInicial, minimo, unidade, imagem)
                .onSuccess {
                    limparSugestao()
                    _operacaoConcluida.tryEmit(Unit)
                }
                .onFailure { _operacaoErro.value = it.mensagemAmigavel() }
        }
    }

    /** Avisa a tela que um movimento foi gravado e pode ser desfeito (Snackbar). */
    data class MovimentoDesfazivel(val id: String, val mensagem: String)

    private val _desfazer = MutableSharedFlow<MovimentoDesfazivel>(extraBufferCapacity = 1)
    val desfazer: SharedFlow<MovimentoDesfazivel> = _desfazer

    private val _aviso = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val aviso: SharedFlow<String> = _aviso

    fun registrarEntrada(quantidade: Int, observacao: String? = null) =
        registrar(TipoMovimento.ENTRADA, quantidade, null, observacao)

    fun registrarSaida(quantidade: Int, motivo: MotivoSaida, observacao: String? = null) =
        registrar(TipoMovimento.SAIDA, quantidade, motivo, observacao)

    private fun registrar(tipo: TipoMovimento, quantidade: Int, motivo: MotivoSaida?, observacao: String?) {
        viewModelScope.launch {
            val u = authRepo.uidAtual ?: return@launch
            val produto = _produtoSelecionado.value ?: return@launch
            repo.registrarMovimento(u, produto.id, tipo, quantidade, motivo, observacao)
                .onSuccess { mov ->
                    _operacaoConcluida.tryEmit(Unit)
                    val acao = if (tipo == TipoMovimento.ENTRADA) "Entrada" else "Saída"
                    _desfazer.tryEmit(
                        MovimentoDesfazivel(mov.id, "$acao de ${mov.quantidade} ${produto.unidade} · ${produto.nome}")
                    )
                }
                .onFailure { _operacaoErro.value = it.mensagemAmigavel() }
        }
    }

    fun desfazerMovimento(movimentoId: String) {
        viewModelScope.launch {
            val u = authRepo.uidAtual ?: return@launch
            repo.estornarMovimento(u, movimentoId)
                .onSuccess { _aviso.tryEmit("Movimento desfeito.") }
                .onFailure { _aviso.tryEmit(it.mensagemAmigavel()) }
        }
    }

    fun editarProduto(nome: String, minimo: Int, unidade: String) {
        viewModelScope.launch {
            val u = authRepo.uidAtual ?: return@launch
            val id = _produtoSelecionado.value?.id ?: return@launch
            repo.editarProduto(u, id, nome, minimo, unidade)
                .onSuccess { _operacaoConcluida.tryEmit(Unit) }
                .onFailure { _operacaoErro.value = it.mensagemAmigavel() }
        }
    }

    fun excluirProduto() {
        viewModelScope.launch {
            val u = authRepo.uidAtual ?: return@launch
            val id = _produtoSelecionado.value?.id ?: return@launch
            repo.excluirProduto(u, id)
                .onSuccess { _operacaoConcluida.tryEmit(Unit) }
                .onFailure { _operacaoErro.value = it.mensagemAmigavel() }
        }
    }

    sealed interface ResultadoScan {
        data class ProdutoEncontrado(val produto: Produto) : ResultadoScan
        data class ProdutoNaoEncontrado(val codigo: String) : ResultadoScan
    }

    private val _resultadoScan = MutableStateFlow<ResultadoScan?>(null)
    val resultadoScan: StateFlow<ResultadoScan?> = _resultadoScan

    fun limparResultadoScan() { _resultadoScan.value = null }

    private val _codigoInicialParaCadastro = MutableStateFlow("")
    val codigoInicialParaCadastro: StateFlow<String> = _codigoInicialParaCadastro

    fun definirCodigoInicialParaCadastro(codigo: String) { _codigoInicialParaCadastro.value = codigo }
    fun limparCodigoInicialParaCadastro() { _codigoInicialParaCadastro.value = "" }

    fun buscarProdutoPorCodigo(codigo: String) {
        viewModelScope.launch {
            val u = authRepo.uidAtual ?: return@launch
            val entidade = repo.buscarProdutoAtivo(u, codigo)
            if (entidade != null) {
                selecionarProduto(entidade.paraTela())
                _resultadoScan.value = ResultadoScan.ProdutoEncontrado(entidade.paraTela())
            } else {
                _resultadoScan.value = ResultadoScan.ProdutoNaoEncontrado(codigo)
            }
        }
    }
}


private data class Quadra<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)
