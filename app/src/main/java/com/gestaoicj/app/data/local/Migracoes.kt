package com.gestaoicj.app.data.local

import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/*
 * O Room não tem anotação para CHECK, então as regras de integridade do
 * diagrama do banco ficam em gatilhos (triggers) do SQLite. Assim, mesmo
 * que algum código grave direto no DAO, o banco recusa dados inválidos.
 */
object Gatilhos {

    private val comandos = listOf(
        // produtos: quantidade e estoque mínimo nunca negativos
        """
        CREATE TRIGGER IF NOT EXISTS trg_produtos_valida_insert
        BEFORE INSERT ON produtos
        WHEN NEW.quantidade < 0 OR NEW.estoque_minimo < 0
        BEGIN
            SELECT RAISE(ABORT, 'Quantidade do produto nao pode ser negativa');
        END
        """,
        """
        CREATE TRIGGER IF NOT EXISTS trg_produtos_valida_update
        BEFORE UPDATE ON produtos
        WHEN NEW.quantidade < 0 OR NEW.estoque_minimo < 0
        BEGIN
            SELECT RAISE(ABORT, 'Quantidade do produto nao pode ser negativa');
        END
        """,
        // movimentos: quantidade positiva, tipo e motivo válidos
        """
        CREATE TRIGGER IF NOT EXISTS trg_movimentos_valida_insert
        BEFORE INSERT ON movimentos_estoque
        WHEN NEW.quantidade <= 0
          OR NEW.tipo NOT IN ('ENTRADA', 'SAIDA')
          OR (NEW.motivo IS NOT NULL AND NEW.motivo NOT IN ('VENDA', 'RETIRADA'))
        BEGIN
            SELECT RAISE(ABORT, 'Movimento de estoque invalido');
        END
        """,
        // histórico é imutável: só o campo "sincronizado" pode mudar
        """
        CREATE TRIGGER IF NOT EXISTS trg_movimentos_imutavel
        BEFORE UPDATE ON movimentos_estoque
        WHEN NEW.produto_id <> OLD.produto_id
          OR NEW.tipo <> OLD.tipo
          OR NEW.quantidade <> OLD.quantidade
          OR NEW.data_hora <> OLD.data_hora
        BEGIN
            SELECT RAISE(ABORT, 'Movimentos de estoque nao podem ser alterados');
        END
        """
    )

    fun criar(db: SupportSQLiteDatabase) {
        comandos.forEach { db.execSQL(it.trimIndent()) }
    }

    // Chamado quando o banco é criado do zero (instalação nova)
    val callback = object : RoomDatabase.Callback() {
        override fun onCreate(db: SupportSQLiteDatabase) = criar(db)
    }
}

// v2 -> v3: e-mail único, foto do produto e gatilhos de integridade
val MIGRACAO_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_usuarios_email` ON `usuarios` (`email`)")
        db.execSQL("ALTER TABLE `produtos` ADD COLUMN `imagem_url` TEXT")
        Gatilhos.criar(db)
    }
}

val MIGRACOES = arrayOf(MIGRACAO_2_3)
