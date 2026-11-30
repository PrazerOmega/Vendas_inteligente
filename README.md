# Vendas Inteligentes

Aplicativo Android para controlar as vendas fiado de um pequeno comércio. Você digita as vendas e os pagamentos do dia em texto livre, e o app lança tudo na conta de cada cliente e baixa o estoque sozinho.

```
Wellington comprou 2 amendoins de 90 g
Carlos me pagou 50 reais
Wellington pagou 10,50
```

O app funciona 100% offline, e os dados ficam salvos só no aparelho.

## Funcionalidades

O app tem cinco abas na barra inferior:

| Aba | O que faz |
| --- | --- |
| **Livro-caixa** | Recebe as movimentações em texto, uma por linha. Mostra uma prévia com os itens reconhecidos e os erros de cada linha, e só grava depois que você confirma. O texto fica salvo como rascunho enquanto você digita. |
| **Produtos** | Cadastro de produtos com variante (ex.: "90g", "Lata", "Uva"), custo, preço de venda, margem e estoque. |
| **Compras** | Registro das notas de compra de mercadoria (fornecedor, número da nota, data, itens). Soma a quantidade ao estoque, atualiza o custo e cadastra produtos novos. Se a nota for excluída, o estoque é estornado. |
| **Clientes** | Lista os clientes com o saldo de cada um e o extrato de movimentações. |
| **Histórico** | Mostra todas as movimentações, com filtro para ver só compras ou só pagamentos. |

### Cobrança por Pix

Cada venda tem um número (`Venda #123`), que aparece no extrato do cliente junto com a situação **Paga** ou **Em aberto**.

- **QR de uma venda:** no extrato do cliente, toque em **QR** ao lado de uma venda em aberto.
- **QR da dívida toda:** no extrato, toque em **Cobrar dívida toda via Pix**.

O QR é um Pix "copia e cola" já com o valor. Dá para mostrar na tela, copiar o código ou enviar pelo WhatsApp. Ele é gerado no próprio aparelho, sem internet.

**Registro automático:** o app lê as notificações do Nubank. Quando chega "Você recebeu um Pix de R$ X de Fulano":

- Se só uma cobrança pendente tem esse valor (e o nome do pagador bate com o cliente, quando o banco informa), o pagamento é lançado sozinho e a venda fica como paga.
- Se houver dúvida (duas cobranças com o mesmo valor, ou um pagador com outro nome), o app avisa e você escolhe o cliente na tela **Pix**.
- Pix recebidos sem cobrança correspondente ficam listados na tela **Pix** e não mexem em nenhuma conta.

Um pagamento lançado pelo livro-caixa que zera o saldo do cliente também marca todas as vendas dele como pagas.

**Configuração (tela Pix, pelo botão "Pix" na aba Clientes):**

1. Cadastre a chave Pix, o nome do recebedor e a cidade.
2. Toque em **Abrir acesso a notificações** e ative o Vendas Inteligentes. No Android 13 ou superior, um app instalado por APK pode aparecer como "configuração restrita": abra *Configurações > Apps > Vendas Inteligentes > ⋮ > Permitir configurações restritas* e tente de novo.
3. Permita os avisos do app para saber quando um Pix foi registrado.

Para isso funcionar, as notificações do Nubank precisam estar ativas no celular. Se você tocar numa notificação do Nubank antes de ela ser lida pelo app, ele ainda a recebe normalmente; o que ele não consegue ler são notificações que o Nubank não chegou a mostrar.

### Formato do livro-caixa

Cada linha deve seguir um destes formatos:

- **Compra:** `<Cliente> comprou <Quantidade> <Produto>`
- **Pagamento:** `<Cliente> me pagou <Valor>` (o "me" é opcional)

O que o leitor de texto aceita:

- **Valores:** `10`, `10,50`, `10.5`, `10 reais`, `50 centavos`, `15 reais e 50 centavos`.
- **Produtos:** a busca é aproximada. Ignora acentos, maiúsculas e plural, e entende `90g` como `90 g`. Se o produto tiver várias variantes e você não disser qual, o app escolhe a primeira que tiver estoque.
- **Clientes:** o mesmo nome escrito de formas diferentes (maiúsculas, acentos, espaços a mais) cai sempre no mesmo cadastro. Nomes parecidos, mas não iguais, aparecem como sugestão, e o app nunca junta dois clientes por conta própria.
- **Erros:** linhas fora do formato, quantidade inválida, produto não cadastrado ou linha com "comprou" e "pagou" ao mesmo tempo aparecem como erro, com o número da linha.
- **Estoque:** se faltar estoque para algum item, nada do lote é gravado.

### Saldo do cliente

Uma compra é um **débito** e um pagamento é um **crédito**. O saldo é a soma dos dois, então um saldo negativo significa que o cliente está devendo.

## Tecnologias

- Kotlin 1.9 e Jetpack Compose (Material 3)
- Room 2.6, com o banco SQLite local na versão 6 e migrações
- ZXing (core) para desenhar o QR code Pix
- Navigation Compose, ViewModel e Coroutines/Flow
- Testes com JUnit 4, Robolectric e kotlinx-coroutines-test

**Requisitos:** Android 8.0 (API 26) ou superior. O app é compilado com o SDK 34.

## Como compilar e rodar

Você vai precisar do JDK 17 e do Android SDK. O jeito mais simples é usar o Android Studio.

```bash
git clone https://github.com/PrazerOmega/Vendas_inteligente.git
cd Vendas_inteligente

# Gerar o APK de uso (otimizado com R8, ~1,2 MB)
./gradlew assembleRelease

# Instalar num aparelho ou emulador conectado
./gradlew installRelease

# APK de debug (maior e mais lento; para depurar)
./gradlew assembleDebug

# Rodar os testes de unidade
./gradlew testDebugUnitTest
```

O APK otimizado fica em `app/build/outputs/apk/release/` (o de debug, em `app/build/outputs/apk/debug/`).

A versão release é assinada com a chave de debug, para poder atualizar por cima do app instalado sem perder os dados. Para publicar na Play Store, configure uma chave de release própria em `app/build.gradle.kts`.

## Estrutura do projeto

```
app/src/main/java/br/com/vendasinteligentes/
├── data/
│   ├── local/          # Banco Room: entidades, DAOs, migrações e conversores
│   └── repository/     # VendasRepository: regras de negócio e transações
├── domain/parser/      # LivroCaixaParser: interpreta o texto do livro-caixa
├── ui/
│   ├── navigation/     # Abas da barra inferior
│   ├── screens/        # Telas em Compose
│   ├── viewmodel/      # Um ViewModel por tela
│   └── theme/
└── util/               # Formatação de moeda e data, normalização de nomes
app/schemas/            # Esquemas exportados do Room (usados para testar migrações)
app/src/test/           # Testes de unidade e de integração com o banco
```

Todos os valores em dinheiro são guardados em **centavos** (`Long`), para evitar erros de arredondamento.
