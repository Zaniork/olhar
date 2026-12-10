# Olhar

App Android que fica por cima dos jogos, ouve um comando de voz, lê a tela e toca por você.

## Baixar

O APK pronto fica na página de **Releases** deste repositório (`olhar.apk`).
Link direto da versão 1.2: https://github.com/Zaniork/olhar/releases/download/v1.2/olhar.apk
O workflow em `.github/workflows/build-apk.yml` compila e publica o APK a cada push.

## O que ele faz

1. Um pontinho azul bem pequeno (18 dp) fica na tela, por cima do jogo.
2. Você toca no pontinho e fala: "quero ganhar essa partida".
   Se a voz falhar, toque de novo no pontinho e digite o objetivo numa caixa de texto.
3. O app tira uma foto da tela, manda para a IA e recebe pontos para tocar.
4. Os toques são feitos pelo serviço de acessibilidade. O ciclo repete até 30 vezes.

Dois cérebros:

- **Local (sem internet):** reconhecimento de texto no próprio aparelho (Google ML Kit) e regras.
  Ele acha nomes de habilidade e os números 1 a 4 na tela e toca neles.
- **Online (IA grátis da internet):** qualquer serviço compatível com OpenAI que aceite imagem.
  A IA vê a tela e devolve os toques. Você escolhe endereço, modelo e chave no app.

## Instalar

Baixe `olhar.apk` na página de Releases e abra no celular.
O Android vai pedir para permitir instalação de fontes desconhecidas.

## Configurar (na ordem)

1. **Botão por cima dos apps** – abre a tela de sobreposição.
2. **Toques automáticos** – Ativar em Acessibilidade: "Olhar: toques automáticos".
3. **Ver a tela** – aceita o aviso de captura de tela.
4. **Microfone** – aceita o pedido.
5. **Ligar botão flutuante** – depois saia do app e abra o jogo.

No modo online, cole o endereço, o modelo e a chave da API, e toque em **Salvar** e **Testar a IA**.
Sem chave o modo online não funciona: o servidor responde HTTP 401. Crie uma chave grátis em
https://openrouter.ai/keys e cole no campo **Chave da API**.

Modelos grátis com visão mudam de tempo em tempo. Exemplos de endereço:

- OpenRouter: `https://openrouter.ai/api/v1/chat/completions`
- Groq: `https://api.groq.com/openai/v1/chat/completions`

Modelos grátis com imagem em dezembro de 2026 no OpenRouter:
`nvidia/nemotron-3.5-super-vl:free`, `google/gemma-4-31b-it:free`,
`meta/muse-ember-1.1:free`. O roteador `openrouter/free` escolhe um modelo grátis sozinho.

## Limites (leia)

- Isto **não ganha partidas de forma confiável**. Um modelo de visão leva 1 a 4 segundos por
  olhada, e jogos de luta precisam de reação em menos de meio segundo. O app joga mal e perde.
- O modo local só entende **texto**. Jogos 3D sem texto na tela (como Roblox) não têm botões
  reconhecíveis por OCR, então o modo local fica quase cego neles. Para esses jogos use o online.
- Não há leitura real de recarga: o app só vê pixels. Ele pode errar o estado do botão.
- Automação em jogos online pode violar as regras do jogo e causar banimento da conta.
  Use por sua conta e risco, e prefira testes em jogos offline.
- A chave da API fica só no armazenamento do app no seu aparelho.
- O reconhecimento de voz usa o serviço do Android. Sem o app Google (ou outro reconhecedor),
  a voz não funciona. Nesse caso o app pede o objetivo digitado.

## Compilar

No Android Studio, abra esta pasta. Na linha de comando, com JDK 17 e Android SDK 34:

```bash
gradle assembleDebug
```

O APK sai em `app/build/outputs/apk/debug/app-debug.apk`.
O wrapper do Gradle pode ser gerado com `gradle wrapper --gradle-version 8.7`.
