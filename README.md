# Gestão ICJ

Aplicativo Android de controle de estoque com leitura de código de barras e QR Code. O usuário escaneia (ou digita) um código, o app identifica o produto e registra entradas e saídas, mantendo o saldo e o histórico de cada movimentação.

## Funcionalidades

- Cadastro de conta, login e recuperação de senha (Firebase Authentication)
- Lista de estoque com busca por nome ou código e indicador de estoque baixo
- Lista de estoque ordenável (nome, estoque baixo, saldo)
- Scanner com CameraX + ML Kit, lanterna, bipe/vibração e entrada manual do código; código novo abre o cadastro já preenchido
- Sugestão de nome e foto do produto pela API pública **Open Food Facts** (Retrofit + OkHttp + Coil)
- Entrada e saída (venda ou retirada) com observação, bloqueio de estoque negativo e **Desfazer** (estorno registrado no histórico)
- Histórico com quem fez, motivo e observação; filtros por tipo, período (7/30/90 dias ou tudo) e produto; exportação em CSV
- Reposição: produtos no estoque mínimo, quanto falta, atalho para registrar a entrada e compartilhamento da lista
- Notificação local quando uma saída deixa o produto no estoque mínimo
- Meus Dados: editar nome, alterar senha, tema claro/escuro (DataStore) e sair
- Funciona offline e sincroniza com o Cloud Firestore em segundo plano

## Arquitetura

```
Telas (Compose) → ViewModels → Repositories → Room (fonte da verdade)
                                     │               │
                                     │        SyncWorker (WorkManager)
                                     │               │
                           Firebase Auth       Cloud Firestore
                           Open Food Facts (Retrofit)
```

- **MVVM + Repository**, injeção de dependência com **Hilt**
- **Room** (SQLite) guarda usuários, produtos e movimentos. A estrutura evolui por migrações (`data/local/Migracoes.kt`) e o esquema de cada versão fica em `app/schemas/`
- Gatilhos (triggers) do SQLite garantem as regras do banco: quantidade nunca negativa, movimento com quantidade positiva e tipo válido, e histórico imutável
- **WorkManager** envia as alterações pendentes (`sincronizado = 0`) em lotes e depois baixa os dados da nuvem

### Banco local (Room, versão 3)

| Tabela | Campos principais |
|---|---|
| `usuarios` | id (uid do Firebase), nome, email (único), photo_url, created_at |
| `produtos` | id, usuario_id, codigo_barras (único por usuário), nome, quantidade, estoque_minimo, unidade, imagem_url, created_at, updated_at, sincronizado, excluido |
| `movimentos_estoque` | id, produto_id, usuario_id, usuario_nome, tipo (ENTRADA/SAIDA), motivo (VENDA/RETIRADA), quantidade, data_hora, observacao, sincronizado |

### Firestore

```
usuarios/{uid}
usuarios/{uid}/produtos/{produtoId}
usuarios/{uid}/movimentos/{movimentoId}
```

As regras de segurança estão em `firestore.rules`: cada usuário só acessa os próprios documentos, os dados são validados e o histórico não pode ser apagado nem alterado. Para publicar:

```
firebase deploy --only firestore:rules
```

## Como executar

1. Abrir o projeto no Android Studio (JDK 21 da própria IDE)
2. O arquivo `app/google-services.json` já aponta para o projeto Firebase
3. Executar em um aparelho com câmera (o emulador lê mal códigos de barras)

### Testes

```
./gradlew testDebugUnitTest            # testes de JVM (API Open Food Facts)
./gradlew connectedDebugAndroidTest    # testes do banco Room (precisa de aparelho/emulador)
```

## Tecnologias

Kotlin · Jetpack Compose · Material 3 · Navigation Compose · Hilt · Room · DataStore · Coroutines/Flow · WorkManager · CameraX · ML Kit · Firebase Auth · Cloud Firestore · Retrofit · OkHttp · Coil
