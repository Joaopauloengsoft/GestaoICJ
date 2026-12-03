package com.gestaoicj.app.data.notificacao

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.gestaoicj.app.MainActivity
import com.gestaoicj.app.R
import com.gestaoicj.app.data.local.entity.ProdutoEntity
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Notificações locais do app (sem servidor): hoje só o aviso de estoque baixo. */
@Singleton
class Notificador @Inject constructor(
    @ApplicationContext private val context: Context
) {

    private companion object {
        const val CANAL_ESTOQUE = "estoque-baixo"
    }

    private fun criarCanal() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val canal = NotificationChannel(
            CANAL_ESTOQUE,
            "Estoque baixo",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply { description = "Avisa quando um produto chega ao estoque mínimo" }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(canal)
    }

    private fun podeNotificar(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED

    fun estoqueBaixo(produto: ProdutoEntity) {
        if (!podeNotificar()) return
        criarCanal()

        val abrirApp = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val falta = (produto.estoqueMinimo - produto.quantidade).coerceAtLeast(0)
        val texto = if (falta > 0) {
            "Restam ${produto.quantidade} ${produto.unidade}; faltam $falta para o mínimo."
        } else {
            "Restam ${produto.quantidade} ${produto.unidade}, exatamente o mínimo."
        }

        val notificacao = NotificationCompat.Builder(context, CANAL_ESTOQUE)
            .setSmallIcon(R.drawable.ic_notificacao_estoque)
            .setContentTitle("Repor: ${produto.nome}")
            .setContentText(texto)
            .setContentIntent(abrirApp)
            .setAutoCancel(true)
            .build()

        try {
            // um id por produto: a notificação do mesmo item é substituída
            NotificationManagerCompat.from(context).notify(produto.id.hashCode(), notificacao)
        } catch (_: SecurityException) {
            // permissão revogada entre a verificação e o envio
        }
    }
}
