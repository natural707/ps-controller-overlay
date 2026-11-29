# PS Controller Overlay — Android APK

> **REGRA DO PROJETO:** este README é o documento de continuidade. Toda mudança de
> código deve atualizar a seção afetada **na mesma alteração**. Quem pegar o projeto
> depois deve conseguir entender o estado, o porquê das decisões e o próximo passo sem
> precisar ler todo o código. Se você mudou algo e não atualizou aqui, a tarefa não
> terminou.

Controlador PlayStation flutuante para Android. Desenha os controles sobre qualquer
app/jogo e injeta toques reais via Accessibility Service, com mapeamento por controle.

---

## 1. Estado atual

Implementado e pronto para teste em aparelho:

- Overlay com D-Pad, △ ○ × □, L1/R1/L2/R2 e dois analógicos.
- Cada controle é uma janela de overlay própria (não uma janela full-screen).
- Motor de multi-toque: um único gesto contínuo sustenta vários botões/analógicos ao mesmo tempo.
- Analógico como arrasto contínuo (dirige o joystick virtual do jogo).
- Modo edição: mover controles e definir o **alvo** de injeção de cada um.
- Layout e alvos persistidos entre reinícios.
- Notificação com atalhos **Editar** e **Parar**.
- `MainActivity` lê o estado real do serviço e bloqueia o start sem permissões.

Pendente de validação em aparelho real (não há Android SDK nesta máquina, então não
foi compilado/rodado aqui):

- Comportamento do encadeamento `continueStroke` do `TouchEngine` em holds longos
  (ver §7). É o ponto mais sensível do motor.
- Injeção de gesto em jogos específicos sob anti-cheat.

---

## 2. Build

Sem Android Studio, via GitHub Actions (recomendado). O repositório já está ligado:

```
origin = https://github.com/natural707/ps-controller-overlay.git  (branch main)
```

Cada `push` na `main` dispara `.github/workflows/build.yml`, que:

1. sobe JDK 17 (`actions/setup-java@v5`);
2. usa o Android SDK já presente no runner `ubuntu-latest` e garante
   `platforms;android-34` + `build-tools;34.0.0` via `sdkmanager`;
3. roda `./gradlew assembleDebug --no-daemon`;
4. publica o artefato `ps-controller-overlay-debug-apk` (30 dias).

> Não reintroduza `android-actions/setup-android`: essa action quebrou o passo de
> setup no runner atual (Node 24). O SDK do runner + `sdkmanager` resolve.

Baixe o APK em **Actions → último run → Artifacts**. Também dá para rodar manualmente
por **workflow_dispatch**.

O Gradle wrapper está commitado (`gradle/wrapper/gradle-wrapper.jar`, `gradlew`,
`gradlew.bat`) — se sumir, o CI quebra. Não remova.

Local (exige Android SDK + JDK compatível):

```bash
./gradlew assembleDebug        # Linux/Mac
gradlew.bat assembleDebug      # Windows
```

APK: `app/build/outputs/apk/debug/app-debug.apk`.

Stack: AGP 8.1.1 · Kotlin 1.9.0 · Gradle 8.6 · compileSdk 34 · minSdk 24 · targetSdk 34.

---

## 3. Instalação e uso

1. Instalar o APK (permitir fontes desconhecidas).
2. Abrir o app e conceder:
   - **Overlay** → "Exibir sobre outros apps".
   - **Acessibilidade** → ativar "PS Controller Overlay Service".
   - **Notificações** (Android 13+) para a notificação do serviço.
3. **Iniciar Controller Overlay**.
4. Abrir o jogo.

### Mapear os controles (essencial)

O ponto onde o dedo aperta e o ponto que o jogo recebe são **diferentes**.

1. Toque na **alça** no topo → modo edição (fica âmbar).
2. **Arraste um botão** para posicioná-lo onde o dedo alcança.
3. **Segure um botão (~0,4 s) e arraste** a mira ciano até o controle do jogo; solte.
   Esse ponto vira o alvo de injeção daquele botão.
4. Repita para todos, inclusive os analógicos (alvo = centro do joystick do jogo).
5. Toque na alça de novo → modo jogo.

Sem alvo definido, apertar o botão só mostra um aviso — não injeta nada.

---

## 4. Arquitetura

```
MainActivity
  └─ permissões + start/stop do serviço + botão "Editar"

FloatingControllerService   (foreground service)
  ├─ cria 1 janela TYPE_APPLICATION_OVERLAY por controle
  ├─ modo jogo  : toque → injeta no alvo via PSAccessibilityService
  ├─ modo edição: arrasta controle / define alvo com mira
  └─ persiste posições e alvos em SharedPreferences

PSAccessibilityService      (AccessibilityService, canPerformGestures)
  └─ ponte fina: pointerDown / pointerMove / pointerUp / releaseAll

TouchEngine
  └─ junta todos os ponteiros em UM GestureDescription contínuo
```

### Arquivos

| Arquivo | Papel |
|---|---|
| `app/src/main/java/com/pscontroller/overlay/MainActivity.kt` | Permissões, estado, start/stop, atalho de edição |
| `.../FloatingControllerService.kt` | Janelas, layout, edição, alvos, persistência, notificação |
| `.../TouchEngine.kt` | Motor de multi-toque (gesto único continuado) |
| `.../PSAccessibilityService.kt` | Ponte para `dispatchGesture` |
| `res/drawable/*` | Visuais dos botões/analógicos/alça/mira |
| `res/xml/accessibility_service_config.xml` | `canPerformGestures=true` |
| `res/layout/overlay_gamepad.xml` | **Legado, não usado** (o overlay é montado em código). Pode ser removido. |

---

## 5. Fluxo de um toque

1. Dedo encosta no botão (janela do controle) → `ACTION_DOWN`.
2. Modo jogo: `startPlay()` valida o alvo e chama
   `PSAccessibilityService.pointerDown(id, targetX, targetY)`.
3. `TouchEngine` agenda um frame: um `StrokeDescription` no alvo, `willContinue=true`.
4. Enquanto o dedo está down, frames de 40 ms continuam o mesmo stroke (keep-alive) —
   o toque não levanta.
5. `ACTION_UP` → `pointerUp(id)` → o próximo frame continua o stroke com
   `willContinue=false` → o toque termina.
6. Vários botões simultâneos = vários strokes no **mesmo** `GestureDescription`
   (Android cancela qualquer gesto em voo quando outro é despachado, por isso é um só).

---

## 6. Decisões técnicas (o porquê)

- **Uma janela por controle, não uma full-screen.** Uma janela full-screen intercepta
  todo toque dentro dos seus limites, mesmo em áreas transparentes, e o jogo embaixo
  para de receber. Janelas pequenas deixam o resto da tela passar.
- **Alvo separado da posição do botão.** Um gesto injetado via acessibilidade cai na
  janela tocável mais acima naquele ponto. Se o alvo ficasse sob o próprio botão, o
  overlay engoliria o próprio gesto e entraria em loop. Por isso a mira é rejeitada se
  cair sobre qualquer janela do overlay (`targetBlocked`).
- **`continueStroke` em vez de toques curtos.** Hold real (mira, freio, acelerar) exige
  um toque que não levanta; continuar o stroke é a única forma de manter e depois soltar
  sem cancelar os outros dedos.
- **O stroke continuado começa no ponto final do anterior.** O framework exige que o
  path de continuação comece exatamente onde o segmento anterior terminou. O `Pointer`
  guarda `endX`/`endY` (último ponto despachado) e o novo path faz
  `moveTo(endX,endY)` → `lineTo(posição atual)`. Sem isso o gesto é rejeitado/cancelado.
- **IDs de ponteiro fixos por controle.** Permite holds simultâneos independentes e
  liberação correta de cada um.
- **Estado em `SharedPreferences`, não em memória.** O serviço pode ser morto e
  reiniciado pelo sistema; layout e alvos precisam sobreviver.

---

## 7. Modelo de dados (SharedPreferences)

`ps_overlay_layout` (posições e alvos, em pixels absolutos):

| Chave | Valor |
|---|---|
| `<controle>_x`, `<controle>_y` | posição da janela do botão |
| `<controle>_tx`, `<controle>_ty` | alvo de injeção (ausente = não definido) |

Controles: `lstick`, `rstick`, `dpad_up`, `dpad_down`, `dpad_left`, `dpad_right`,
`triangle`, `cross`, `square`, `circle`, `l1`, `r1`, `l2`, `r2`, `handle`.

`ps_overlay_prefs`:

| Chave | Valor |
|---|---|
| `overlay_active` | serviço em execução (lido pela `MainActivity`) |

IDs de ponteiro (`TouchEngine`): 1–2 sticks, 11–14 D-Pad, 21–24 ações, 31–34 ombros.

---

## 8. Limitações conhecidas

- Acessibilidade precisa ser ativada manualmente (segurança do Android).
- O alvo não pode ficar sob nenhuma janela do overlay; o editor recusa.
- Jogos com anti-cheat podem bloquear injeção por acessibilidade.
- Rotação de tela mantém posições absolutas — reajustar após girar.
- `overlay_gamepad.xml` está sem uso.
- Holds longos dependem do encadeamento `continueStroke`; a continuidade do path já é
  garantida (`endX`/`endY`), falta validar em aparelho (§1).

---

## 9. Próximos passos (backlog)

1. **Validar em aparelho** o hold longo e o multi-toque; se o `continueStroke` falhar,
   cair para segmentos maiores (ex.: 120 ms) ou estratégia de stroke longo.
2. Reancorar layout na rotação (`onConfigurationChanged` ou recalcular por fração de tela).
3. Perfis por jogo (salvar layout/alvos com nome e trocar rápido).
4. Presets de layout (FPS, plataforma) e importar/exportar JSON.
5. Botão "resetar layout" na `MainActivity`.
6. Reduzir churn: avaliar segmento de keep-alive adaptativo (parado = maior, movendo = menor).
7. Remover `overlay_gamepad.xml` e strings `btn_l1..r2` não usadas.
8. Opção de opacidade/escala do overlay.

---

## 10. Permissões

- `SYSTEM_ALERT_WINDOW` — desenhar o overlay.
- `BIND_ACCESSIBILITY_SERVICE` — injetar toques.
- `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_SPECIAL_USE` — manter o overlay vivo.
- `POST_NOTIFICATIONS` — notificação do serviço.

---

## 11. Histórico de decisões

- v1.0 — protótipo: overlay visual full-screen, injeção em coordenadas fixas por
  proporção de tela. Não funcionava sobre jogos reais.
- v1.1 — reescrita: janelas por controle, motor de multi-toque, alvo separado do botão,
  modo edição com mira, persistência, notificação com ações. Versão atual.

---

## Licença

MIT — livre para modificar e distribuir.
