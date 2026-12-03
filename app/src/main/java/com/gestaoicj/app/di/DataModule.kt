package com.gestaoicj.app.di

import android.content.Context
import androidx.room.Room
import com.gestaoicj.app.data.local.AppDatabase
import com.gestaoicj.app.data.local.Gatilhos
import com.gestaoicj.app.data.local.MIGRACOES
import com.gestaoicj.app.data.local.dao.MovimentoDao
import com.gestaoicj.app.data.local.dao.ProdutoDao
import com.gestaoicj.app.data.local.dao.UsuarioDao
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.firestore
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DataModule {

    @Provides @Singleton
    fun provideAuth(): FirebaseAuth = Firebase.auth

    @Provides @Singleton
    fun provideFirestore(): FirebaseFirestore = Firebase.firestore

    @Provides @Singleton
    fun provideDatabase(@ApplicationContext context: Context): AppDatabase =
        Room.databaseBuilder(context, AppDatabase::class.java, "estoque.db")
            .addMigrations(*MIGRACOES)
            .addCallback(Gatilhos.callback)
            // a v1 nunca foi distribuída; só ela pode ser recriada do zero
            .fallbackToDestructiveMigrationFrom(true, 1)
            .build()

    @Provides fun provideUsuarioDao(db: AppDatabase): UsuarioDao = db.usuarioDao()
    @Provides fun provideProdutoDao(db: AppDatabase): ProdutoDao = db.produtoDao()
    @Provides fun provideMovimentoDao(db: AppDatabase): MovimentoDao = db.movimentoDao()
}
