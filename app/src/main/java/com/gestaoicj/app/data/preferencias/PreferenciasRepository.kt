package com.gestaoicj.app.data.preferencias

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

enum class TemaApp(val rotulo: String) {
    Sistema("Sistema"),
    Claro("Claro"),
    Escuro("Escuro");

    fun proximo(): TemaApp = entries[(ordinal + 1) % entries.size]
}

private val Context.dataStore by preferencesDataStore(name = "preferencias")

/** Configurações do aparelho (não vão para a nuvem), guardadas com DataStore. */
@Singleton
class PreferenciasRepository @Inject constructor(
    @ApplicationContext private val context: Context
) {

    private val chaveTema = stringPreferencesKey("tema")

    val tema: Flow<TemaApp> = context.dataStore.data.map { prefs ->
        prefs[chaveTema]?.let { valor -> TemaApp.entries.firstOrNull { it.name == valor } } ?: TemaApp.Sistema
    }

    suspend fun salvarTema(tema: TemaApp) {
        context.dataStore.edit { it[chaveTema] = tema.name }
    }
}
