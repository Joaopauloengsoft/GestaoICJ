package com.gestaoicj.app.navigation

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.remember
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.gestaoicj.app.auth.AuthViewModel
import com.gestaoicj.app.data.repository.mensagemAmigavel
import com.gestaoicj.app.ui.cadastro.CadastroContaScreen
import com.gestaoicj.app.ui.estoque.EstoqueScreen
import com.gestaoicj.app.ui.estoque.EstoqueViewModel
import com.gestaoicj.app.ui.historico.HistoricoEstoqueScreen
import com.gestaoicj.app.ui.historico.exportarHistoricoCsv
import com.gestaoicj.app.ui.login.LoginScreen
import com.gestaoicj.app.ui.mapper.paraPerfil
import com.gestaoicj.app.ui.movimento.MovimentoScreen
import com.gestaoicj.app.ui.perfil.MeusDadosScreen
import com.gestaoicj.app.ui.produto.CadastroProdutoScreen
import com.gestaoicj.app.ui.produto.EditarProdutoScreen
import com.gestaoicj.app.ui.scanner.ScannerScreen
import com.gestaoicj.app.ui.reposicao.ReposicaoScreen
import com.gestaoicj.app.ui.reposicao.textoListaDeReposicao
import android.content.Intent
import kotlinx.coroutines.launch

@Composable
fun AppNav(
    authVm: AuthViewModel = viewModel(),
    estoqueVm: EstoqueViewModel = viewModel()
) {
    val nav = rememberNavController()
    val auth by authVm.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    val backStackEntry by nav.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    val mostrarBarra = bottomItems.any { it.screen.route == currentRoute }
    val snackbar = remember { SnackbarHostState() }

    // Android 13+: pede permissão para o aviso de estoque baixo depois do login
    val pedirNotificacao = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* se negar, o app só não mostra o aviso */ }
    LaunchedEffect(auth.logado) {
        if (auth.logado && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            pedirNotificacao.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    // Depois de cada entrada/saída: Snackbar com "Desfazer" (gera um estorno)
    LaunchedEffect(Unit) {
        estoqueVm.desfazer.collect { mov ->
            val resposta = snackbar.showSnackbar(
                message = mov.mensagem,
                actionLabel = "Desfazer",
                duration = SnackbarDuration.Long,
            )
            if (resposta == SnackbarResult.ActionPerformed) estoqueVm.desfazerMovimento(mov.id)
        }
    }
    LaunchedEffect(Unit) {
        estoqueVm.aviso.collect { snackbar.showSnackbar(it) }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (mostrarBarra) {
                IcjBottomBar(currentRoute) { destino ->
                    nav.navigate(destino.route) {
                        popUpTo(Screen.Estoque.route) { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                }
            }
        }
    ) { innerPadding ->

        NavHost(
            navController = nav,
            startDestination = if (auth.logado) Screen.Estoque.route else Screen.Login.route,
            modifier = Modifier
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
        ) {

            composable(Screen.Login.route) {
                LoginScreen(
                    onLogin = { email, senha, _ -> authVm.entrar(email, senha) },
                    onForgotPassword = { email ->
                        scope.launch {
                            authVm.recuperarSenha(email).fold(
                                onSuccess = {
                                    Toast.makeText(
                                        context,
                                        "Confira seu e-mail para redefinir a senha.",
                                        Toast.LENGTH_LONG
                                    ).show()
                                },
                                onFailure = { erro ->
                                    Toast.makeText(
                                        context,
                                        erro.mensagemAmigavel(),
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                            )
                        }
                    },
                    onHelp = {},
                    onPrivacy = {},
                    onTerms = {},
                    erro = auth.erro,
                    carregando = auth.carregando,
                    onCadastrar = { nav.navigate(Screen.CadastroConta.route) }
                )

                LaunchedEffect(auth.logado) {
                    if (auth.logado) goToEstoque(nav)
                }
            }

            composable(Screen.CadastroConta.route) {
                CadastroContaScreen(
                    carregando = auth.carregando,
                    erro = auth.erro,
                    onCadastrar = { nome, email, senha -> authVm.cadastrar(nome, email, senha) },
                    onVoltar = { nav.navigateUp() }
                )
                LaunchedEffect(auth.logado) {
                    if (auth.logado) goToEstoque(nav)
                }
            }

            composable(Screen.Estoque.route) {
                val produtos by estoqueVm.produtos.collectAsStateWithLifecycle()
                val busca by estoqueVm.busca.collectAsStateWithLifecycle()
                val total by estoqueVm.totalCadastrados.collectAsStateWithLifecycle()
                val ordem by estoqueVm.ordem.collectAsStateWithLifecycle()
                EstoqueScreen(
                    ordem = ordem,
                    onOrdemChange = estoqueVm::onOrdemChange,
                    produtos = produtos,
                    busca = busca,
                    onBuscaChange = estoqueVm::onBuscaChange,
                    onEscanear = { nav.navigate(Screen.ScannerMovimento.route) },
                    totalCadastrados = total,
                    onProdutoClick = { produto ->
                        estoqueVm.selecionarProduto(produto)
                        nav.navigate(Screen.Movimento.rota(produto.id))
                    },
                    onEditarProduto = { produto ->
                        estoqueVm.selecionarProduto(produto)
                        nav.navigate(Screen.EditarProduto.rota(produto.id))
                    }
                )
            }

            composable(Screen.CadastroProduto.route) { backStackEntry ->
                val codigoEscaneado by backStackEntry.savedStateHandle
                    .getStateFlow("barcode", "")
                    .collectAsStateWithLifecycle()
                val codigoInicial by estoqueVm.codigoInicialParaCadastro.collectAsStateWithLifecycle()
                val erro by estoqueVm.operacaoErro.collectAsStateWithLifecycle()
                val sugestao by estoqueVm.sugestao.collectAsStateWithLifecycle()
                CadastroProdutoScreen(
                    carregando = false,
                    erro = erro,
                    sugestao = sugestao,
                    onCodigoChange = estoqueVm::buscarSugestao,
                    codigoExterno = codigoInicial.ifEmpty { codigoEscaneado },
                    onEscanear = { nav.navigate(Screen.Scanner.route) },
                    onSalvar = { codigo, nome, qtd, minimo, unidade ->
                        estoqueVm.limparErroOperacao()
                        estoqueVm.cadastrarProduto(codigo, nome, qtd, minimo, unidade)
                    },
                    onVoltar = {
                        estoqueVm.limparCodigoInicialParaCadastro()
                        estoqueVm.limparSugestao()
                        nav.navigateUp()
                    }
                )
                LaunchedEffect(Unit) {
                    estoqueVm.operacaoConcluida.collect {
                        estoqueVm.limparCodigoInicialParaCadastro()
                        nav.navigateUp()
                    }
                }
            }

            composable(Screen.Scanner.route) {
                ScannerScreen(
                    onBarcodeDetected = { codigo ->
                        nav.previousBackStackEntry?.savedStateHandle?.set("barcode", codigo)
                        nav.navigateUp()
                    },
                    onVoltar = { nav.navigateUp() },
                )
            }

            composable(Screen.ScannerMovimento.route) {
                val resultadoScan by estoqueVm.resultadoScan.collectAsStateWithLifecycle()
                LaunchedEffect(resultadoScan) {
                    val resultado = resultadoScan ?: return@LaunchedEffect
                    estoqueVm.limparResultadoScan()
                    when (resultado) {
                        is EstoqueViewModel.ResultadoScan.ProdutoEncontrado -> {
                            nav.navigate(Screen.Movimento.rota(resultado.produto.id)) {
                                popUpTo(Screen.ScannerMovimento.route) { inclusive = true }
                            }
                        }
                        is EstoqueViewModel.ResultadoScan.ProdutoNaoEncontrado -> {
                            estoqueVm.definirCodigoInicialParaCadastro(resultado.codigo)
                            nav.navigate(Screen.CadastroProduto.route) {
                                popUpTo(Screen.ScannerMovimento.route) { inclusive = true }
                            }
                        }
                    }
                }
                ScannerScreen(
                    onBarcodeDetected = { codigo -> estoqueVm.buscarProdutoPorCodigo(codigo) },
                    onVoltar = {
                        estoqueVm.limparResultadoScan()
                        nav.navigateUp()
                    },
                )
            }

            composable(
                route = Screen.Movimento.route,
                arguments = listOf(navArgument(Screen.Movimento.ARG) { type = NavType.StringType })
            ) {
                val produto by estoqueVm.produtoSelecionado.collectAsStateWithLifecycle()
                val erro by estoqueVm.operacaoErro.collectAsStateWithLifecycle()
                MovimentoScreen(
                    produto = produto,
                    carregando = false,
                    erro = erro,
                    onEntrada = { qtd, obs ->
                        estoqueVm.limparErroOperacao()
                        estoqueVm.registrarEntrada(qtd, obs)
                    },
                    onSaida = { qtd, motivo, obs ->
                        estoqueVm.limparErroOperacao()
                        estoqueVm.registrarSaida(qtd, motivo, obs)
                    },
                    onVoltar = { nav.navigateUp() }
                )
                LaunchedEffect(Unit) {
                    estoqueVm.operacaoConcluida.collect { nav.navigateUp() }
                }
            }

            composable(
                route = Screen.EditarProduto.route,
                arguments = listOf(navArgument(Screen.EditarProduto.ARG) { type = NavType.StringType })
            ) {
                val produto by estoqueVm.produtoSelecionado.collectAsStateWithLifecycle()
                val erro by estoqueVm.operacaoErro.collectAsStateWithLifecycle()
                EditarProdutoScreen(
                    produto = produto,
                    carregando = false,
                    erro = erro,
                    onSalvar = { nome, minimo, unidade ->
                        estoqueVm.limparErroOperacao()
                        estoqueVm.editarProduto(nome, minimo, unidade)
                    },
                    onExcluir = {
                        estoqueVm.limparErroOperacao()
                        estoqueVm.excluirProduto()
                    },
                    onVerHistorico = {
                        estoqueVm.filtrarHistoricoPorProduto(produto)
                        nav.navigate(Screen.Historico.route) {
                            popUpTo(Screen.Estoque.route) { saveState = true }
                            launchSingleTop = true
                        }
                    },
                    onVoltar = { nav.navigateUp() }
                )
                LaunchedEffect(Unit) {
                    estoqueVm.operacaoConcluida.collect { nav.navigateUp() }
                }
            }

            composable(Screen.Reposicao.route) {
                val produtos by estoqueVm.reposicao.collectAsStateWithLifecycle()
                ReposicaoScreen(
                    produtos = produtos,
                    onRepor = { item ->
                        scope.launch {
                            if (estoqueVm.selecionarProdutoPorId(item.id)) {
                                nav.navigate(Screen.Movimento.rota(item.id))
                            }
                        }
                    },
                    onCompartilhar = {
                        val envio = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, textoListaDeReposicao(produtos))
                        }
                        context.startActivity(Intent.createChooser(envio, "Compartilhar lista"))
                    },
                )
            }

            composable(Screen.Historico.route) {
                val movimentacoes by estoqueVm.movimentacoes.collectAsStateWithLifecycle()
                val filtro by estoqueVm.filtro.collectAsStateWithLifecycle()
                val periodo by estoqueVm.periodo.collectAsStateWithLifecycle()
                val produtoFiltro by estoqueVm.produtoHistorico.collectAsStateWithLifecycle()
                HistoricoEstoqueScreen(
                    movimentacoes = movimentacoes,
                    filtro = filtro,
                    onFiltroChange = estoqueVm::onFiltroChange,
                    periodo = periodo,
                    onPeriodoChange = estoqueVm::onPeriodoChange,
                    periodoTexto = estoqueVm.periodoTexto(periodo),
                    produtoFiltro = produtoFiltro?.nome,
                    onLimparProduto = { estoqueVm.filtrarHistoricoPorProduto(null) },
                    onExportar = { exportarHistoricoCsv(context, movimentacoes) },
                )
            }

            composable(Screen.Perfil.route) {
                val usuario by authVm.usuario.collectAsStateWithLifecycle()
                val tema by authVm.tema.collectAsStateWithLifecycle()
                MeusDadosScreen(
                    perfil = usuario.paraPerfil(),
                    temaRotulo = tema.rotulo,
                    onAlternarTema = authVm::alternarTema,
                    onSalvarNome = { nome ->
                        scope.launch {
                            authVm.atualizarNome(nome).fold(
                                onSuccess = { avisar(context, "Nome atualizado.") },
                                onFailure = { avisar(context, it.mensagemAmigavel()) }
                            )
                        }
                    },
                    onAlterarSenha = { atual, nova ->
                        scope.launch {
                            authVm.alterarSenha(atual, nova).fold(
                                onSuccess = { avisar(context, "Senha alterada com sucesso.") },
                                onFailure = { avisar(context, it.mensagemAmigavel()) }
                            )
                        }
                    },
                    onSair = {
                        authVm.sair()
                        nav.navigate(Screen.Login.route) {
                            popUpTo(nav.graph.id) { inclusive = true }
                            launchSingleTop = true
                        }
                    }
                )
            }
        }
    }
}

private fun avisar(context: android.content.Context, mensagem: String) =
    Toast.makeText(context, mensagem, Toast.LENGTH_LONG).show()

private fun goToEstoque(nav: NavHostController) {
    nav.navigate(Screen.Estoque.route) {
        popUpTo(Screen.Login.route) { inclusive = true }
        launchSingleTop = true
    }
}
