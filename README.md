# PadMapper

Mapeador de controle Bluetooth → toques para Android, **grátis, sem root, sem anúncios, sem internet**.
Reconhece o controle conectado e o jogo em primeiro plano e cria o mapeamento sozinho.

## Como funciona
- **Serviço de acessibilidade** lê os botões do controle (`onKeyEvent`) e, no Android 14+, os analógicos/gatilhos/cruz (`onMotionEvent` + `motionEventSources`).
- **Toques** são injetados com `dispatchGesture`. Todos os dedos ativos vão no mesmo gesto, em segmentos curtos encadeados (`continueStroke`), o que permite segurar vários botões + mover o joystick ao mesmo tempo.
- **Jogo atual**: eventos `TYPE_WINDOW_STATE_CHANGED`; um app é tratado como jogo se declara a categoria "jogo" ou se está na lista de conhecidos. Perfil automático por gênero (tiro, MOBA, corrida, ação, sandbox, genérico).
- **Controle**: detectado pelo `InputManager` (nome, vendor/product, eixos). Cada controle tem zona morta e troca A↔B / X↔Y próprias.
- **Editor sobre o jogo** (botão 🎮 flutuante): aperte um botão do controle e toque onde ele deve clicar; arraste para mover; toque num analógico para trocar o raio; segure para apagar.
- Analógico direito = **câmera**: arrasta o dedo virtual e recentraliza sozinho ao chegar na borda.

## Instalar sem computador (GitHub grátis)
1. Crie um repositório no GitHub e envie estes arquivos.
2. Aba **Actions → Build APK** compila sozinha (ou rode manualmente em *Run workflow*).
3. Baixe `PadMapper-apk` em *Artifacts*. Para uma página de download fixa: crie a tag `v1.0.0` e o APK aparece em **Releases**.
4. Instale o APK, abra o app, ative **Acessibilidade → PadMapper**.

Build local: `gradle assembleRelease` (Gradle 8.10+, JDK 17, Android SDK 35).

## Limitações honestas
- Analógicos precisam de **Android 14+**; antes disso só botões (e cruz, quando enviada como tecla).
- As posições dos botões dos perfis automáticos são **estimativas por gênero**: ajuste uma vez no editor e o perfil fica salvo.
- Jogos que detectam toque injetado por acessibilidade podem bloquear; jogos online competitivos podem considerar mapeadores uso indevido — use por sua conta e risco.
- Apps de nuvem/streaming (Xbox, GeForce NOW, Steam Link…) já têm suporte nativo e são ignorados automaticamente.
- Perfis assumem tela em **paisagem**.

## Origem das ideias (e licença)
Padrões estudados: [TouchMapper (Shyri, GPL-3.0)](https://github.com/Shyri/TouchMapper) — controle → toque, sem root;
[Key Mapper (sds100, GPL-3.0)](https://github.com/sds100/KeyMapper) — filtro de teclas e detecção do app em foco por acessibilidade;
[documentação oficial do Android](https://developer.android.com/reference/android/accessibilityservice/AccessibilityService) para `dispatchGesture`/`onMotionEvent`.
O código aqui foi escrito do zero a partir desses conceitos; licenciado em **GPL-3.0** por compatibilidade com a origem.
