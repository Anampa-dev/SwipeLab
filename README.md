# SwipeLab Agent

**Un agente Android que mira las fotos y el perfil en tu app de citas, deja que una IA *dentro del teléfono* decida si encaja con lo que buscas y toca ❤ o ✗ por ti.**

[⬇ Descargar APK](https://github.com/Anampa-dev/SwipeLab/releases/latest)

Escribes lo que buscas, como se lo dirías a un amigo:

> *"Mujer de 22 a 32, estilo natural, que no fume ni salga con cigarro en las fotos, que no busque nada serio, sin hijos. Nada de perfiles solo con fotos en grupo."*

Abres Tinder o Facebook Parejas y el agente trabaja solo. Por cada perfil:

1. captura la pantalla y va pasando las fotos (2 a 4 capturas);
2. una IA local, **Gemma 4 E2B**, mira las capturas y el texto y responde ❤ o ✗ con el motivo;
3. muestra la decisión en una tarjeta flotante y toca el botón;
4. guarda el resultado en el **historial**: a quién le dio ❤, por qué, con miniatura.

```
❤ LIKE
Sonrisa natural, fotos al aire libre, sin cigarro y busca algo casual.
Tinder · Automático: ❤ en 1.5 s
```

**Gratis y privado.** La IA corre en el teléfono: no hay API de pago y las fotos no salen del dispositivo. Internet solo se usa una vez, para descargar el modelo (2,6 GB).

## Qué demuestra este proyecto

| Área | Cómo |
|---|---|
| IA multimodal en el dispositivo | Gemma 4 E2B con [LiteRT-LM](https://github.com/google-ai-edge/LiteRT-LM): imágenes y texto en el teléfono, GPU con fallback a CPU |
| Ver lo que hay en pantalla | `AccessibilityService.takeScreenshot` (Android 11+); la tarjeta del agente se vuelve transparente durante la captura para no salir en ella |
| Leer la UI de otras apps | El árbol de accesibilidad da el texto del perfil y el nombre y la edad, que identifican a cada persona y evitan juzgarla dos veces |
| Operar otra app | Pasa las fotos (toque a la derecha o scroll según la app) y toca ❤/✗ con tres estrategias en cascada: botón por su nombre accesible (`ButtonMatcher`), puntos calibrados (`dispatchGesture`) o deslizar la tarjeta. Verifica que pasó al siguiente perfil y reintenta |
| Respuestas de IA robustas | `JudgePrompt`: instrucciones en español y un parser tolerante (negritas, tildes, respuestas sueltas). Si la IA no es clara, **no toca nada** |
| Trabajo desatendido | La pantalla no se apaga mientras el agente trabaja, botón ⏸ flotante, límite de acciones por sesión |
| UI moderna | Panel en Jetpack Compose + Material 3: descripción libre, descarga del modelo con progreso, modo por app e historial |
| Calidad | Tests unitarios del parser de la IA, el extractor y el buscador de botones, y CI en GitHub Actions |

## Arquitectura

```
┌──────────── app de citas (Tinder, Facebook Parejas, demo…) ────────────┐
│  pantalla + árbol de accesibilidad                                     │
└──────────────┬─────────────────────────────────────────────────────────┘
               │ eventos (debounce 350 ms)
               ▼
   SwipeAgentService ── ¿perfil nuevo? (nombre|edad vía ProfileExtractor)
               │
               ├─► captura + pasar foto × N ──► Screenshots (recorte, JPEG 576 px)
               │                                        │
               │      lo que buscas (SettingsRepository)│
               │                     ▼                  ▼
               │        LocalModel (Gemma 4 E2B, LiteRT-LM) ──► JudgePrompt.parse ──► Judgment
               │                                                                  │
               ├─► OverlayController (tarjeta con la decisión y el porqué) ◄──────┤
               ├─► HistoryStore (historial con miniaturas, solo en el teléfono) ◄─┤
               └─► modo Automático: botón por nombre → toque calibrado → deslizar ◄┘
```

```
agent/   el agente + panel (dev.swipelab.agent)
  ai/       LocalModel: descarga, carga y consulta la IA local
  engine/   JudgePrompt, ProfileExtractor, ButtonMatcher   ← lógica pura, con tests
  service/  SwipeAgentService, OverlayController, Screenshots, AgentState
  data/     SettingsRepository, HistoryStore
  ui/       PanelScreen (Compose)
demo/    app de citas simulada con perfiles ficticios (dev.swipelab.demo)
```

## Modos por app

Cada app (SwipeLab Demo, Tinder, Facebook Parejas, Bumble, Badoo, Hinge, OkCupid) tiene su modo:

- **Apagado:** el agente no lee ni captura nada en esa app.
- **Asistente:** la IA mira la foto visible y te muestra su recomendación; tocas tú.
- **Automático:** mira varias fotos, decide y toca ❤ o ✗. Para tocar el botón correcto:
  1. lo busca por su nombre accesible ("Like", "Me gusta", "Pasar", "Nope"…), solo en la mitad inferior y nunca "Super Like";
  2. si no lo encuentra, usa los puntos que **calibraste** (tocas una vez ❤ y una vez ✗);
  3. si no hay calibración, desliza la tarjeta.

  Si la IA no da una respuesta clara, el agente no toca nada y espera a que decidas tú. Si después de tocar sigue en el mismo perfil, reintenta una vez y luego se pausa y te avisa.

**Para dejarlo trabajando solo:** abre la app de citas y deja el teléfono enchufado. La pantalla no se apaga mientras el agente está activo. Android solo permite tocar la app que está en pantalla, así que el agente no trabaja mientras usas otra app.

> ⚠️ Las apps de citas prohíben la automatización en sus términos de uso y pueden suspender la cuenta. El modo Automático en apps reales es bajo tu responsabilidad; viene apagado por defecto (en Asistente).

## Requisitos

- Android 11 o superior (para capturar pantalla desde el servicio de accesibilidad).
- 6 GB de RAM o más y 3 GB libres para la IA. Con GPU compatible tarda unos segundos por perfil; solo con CPU es más lento.

## Privacidad

- Las capturas y el texto de los perfiles **se procesan dentro del teléfono** y nunca se envían a ningún servidor. Internet solo se usa para descargar el modelo desde Hugging Face.
- Solo se captura la pantalla en las apps que no están en **Apagado**.
- El historial (nombre, edad, decisión, motivo y una miniatura pequeña) se guarda en el almacenamiento privado de la app y se borra desde el panel.
- La app demo usa perfiles generados; ninguno corresponde a una persona real.

## Instalar

1. Descarga los APK de la [última versión](https://github.com/Anampa-dev/SwipeLab/releases/latest) (`SwipeLab-Agent` y, para probar, `SwipeLab-Demo`), o compílalos con `./gradlew :agent:assembleDebug :demo:assembleDebug`.
2. Abre **SwipeLab Agent** › *Abrir ajustes de accesibilidad* › activa **SwipeLab Agent**.
   - Si el interruptor aparece en gris: *Ajustes › Apps › SwipeLab Agent › ⋮ › Permitir ajustes restringidos*. Android lo bloquea por defecto en apps instaladas fuera de Play Store.
3. En **IA en el teléfono**, toca *Descargar con Wi-Fi* (2,6 GB, una sola vez).
4. Escribe **Lo que buscas** y toca **Probar con la app demo**.
5. Para una app real: ponla en **Automático** y, si no encuentra los botones sola, toca **Calibrar botones**.

## Tests

```bash
./gradlew :agent:testDebugUnitTest
```

## Stack

Kotlin 2.4 · Jetpack Compose (Material 3) · LiteRT-LM + Gemma 4 E2B · AccessibilityService API (capturas, gestos, overlays) · Coroutines/StateFlow · JUnit · GitHub Actions

El modelo Gemma 4 E2B es de Google, con licencia Apache 2.0 ([model card](https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm)).
