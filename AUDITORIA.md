# Auditoria ponta a ponta (revisão crítica)

## Pontos fortes
- Sem root, sem rede, sem dependências de terceiros (só SDK Android) → superfície de ataque e risco de build mínimos.
- Multitoque correto: um único gesto com todos os dedos, strokes encadeados; tolerante a cancelamento (reinicia a cadeia, limite de 25 cancelamentos seguidos).
- Auto-mapeamento por jogo + por controle; perfil por pacote em JSON, exportável.
- Eixos analógicos só são "sequestrados" quando o perfil precisa deles; fora do jogo o controle navega o sistema normalmente.
- Matemática pura isolada (`Geo`) e testada; templates validados (sem teclas duplicadas, tudo em 0..1).

## Falhas encontradas na revisão e correções aplicadas
1. **Tecla "presa"**: soltar uma tecla cujo pressionar não foi consumido (ex.: tela em retrato) era engolido → agora é repassado ao jogo.
2. **Gatilho/cruz digitais soltavam teclas reais**: eixos geravam "solta" mesmo para controles que só enviam L2/R2 como tecla → eixos só soltam o que eles próprios apertaram (`axisPressed`) e só rodam se o controle tem esses eixos.
3. **Cruz (hat) reenviava toques a cada evento**: agora idempotente por máscara.
4. **Falsos "saiu do jogo"** por diálogos/popups/janelas flutuantes: eventos com `className` do framework são ignorados.
5. **Quebra de apps com controle nativo** (Xbox Cloud, GeForce NOW, Steam Link, Luna…): lista de exclusão; só mapeiam se o usuário adicionar manualmente. Adicionado interruptor por jogo.
6. **Coordenadas em retrato**: perfis são paisagem; em retrato o mapeamento não age.
7. **Leitura de preferências a cada evento de eixo**: cache de 1 s por controle.
8. **Editor encerrado durante `onUnbind`** reentrava no serviço: `dismiss()` separado de `close()`.
9. Lint do release não derruba o build; release assinado com chave debug (instalável por sideload).

## Riscos remanescentes (não resolvidos — exigem teste em aparelho real)
- **Não compilei com Gradle/AGP nem testei em aparelho**: o Kotlin foi checado com `kotlinc` contra o `android.jar` 35 (sem erros) e a lógica pura rodou na JVM; o build final acontece no GitHub Actions. Espere pequenos ajustes no primeiro teste.
- Latência: segmentos de 16 ms (movimento) / 50 ms (parado) → até ~1 quadro extra; depende do OEM.
- Fabricantes que matam serviços em segundo plano (MIUI/HyperOS no Poco): desative a otimização de bateria do PadMapper.
- Jogos com anti-cheat podem recusar toque por acessibilidade.
- Posições automáticas são estimativas por gênero, não leitura da interface do jogo (isso exigiria visão computacional/OCR; fora do escopo de um app leve).

## Ideias futuras
Perfis compartilháveis por link (repositório `profiles/`), gravação do layout do jogo por captura de toques reais, macro/combos, sensibilidade com curva, perfil por controle × jogo.
