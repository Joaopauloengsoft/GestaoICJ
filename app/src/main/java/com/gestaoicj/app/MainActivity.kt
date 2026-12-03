package com.gestaoicj.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.gestaoicj.app.navigation.AppNav
import com.gestaoicj.app.ui.theme.GestaoIcjTheme
import dagger.hilt.android.AndroidEntryPoint
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gestaoicj.app.data.preferencias.PreferenciasRepository
import com.gestaoicj.app.data.preferencias.TemaApp
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject lateinit var preferencias: PreferenciasRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val transparente = android.graphics.Color.TRANSPARENT
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(transparente, transparente),
            navigationBarStyle = SystemBarStyle.auto(transparente, transparente),
        )
        setContent {
            val tema by preferencias.tema.collectAsStateWithLifecycle(initialValue = TemaApp.Sistema)
            val escuro = when (tema) {
                TemaApp.Sistema -> isSystemInDarkTheme()
                TemaApp.Claro -> false
                TemaApp.Escuro -> true
            }
            GestaoIcjTheme(darkTheme = escuro) {
                AppNav()
            }
        }
    }
}
