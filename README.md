# SwipeLab Agent

**Un agente Android que lee la interfaz de otras apps, decide según tus filtros y toca ❤ o ✗ por ti, explicando cada decisión.**

[⬇ Descargar APK (v0.2.0)](https://github.com/Anampa-dev/SwipeLab/releases/latest)

El caso de uso: apps de citas. Configuras lo que buscas (género, edad, distancia, ciudad, si fuma, qué busca, hijos, palabras clave) y el agente evalúa cada perfil que aparece en pantalla, mostrando una tarjeta flotante con el porqué:

```
❤ LIKE · 100%
✓ Mujer · ✓ 27 años · ✓ 4 km · ✓ Lima · ✓ no fuma · ✓ algo serio · ★ cat lover
Bumble · Automático: ❤ en 1.5 s
```

```
✗ PASAR · 75%
✓ Mujer · ✓ 29 años · ✓ Lima · ✗ fumador
Badoo · Asistente: tú decides
```

> 🎥 _GIF del agente operando la app demo: pendiente_

## Qué demuestra este proyecto

| Área | Cómo |
|---|---|
| Leer la UI de otras apps | `AccessibilityService` recorre el árbol de nodos (`text` + `contentDescription`) de la ventana activa |
| Entender texto desordenado | `ProfileExtractor`: patrones ES/EN, normalización de tildes, pares "ícono / valor" en nodos separados |
| Reglas explicables | `RuleEngine`: cada filtro devuelve ✓ / ✗ / ?, con una política configurable para datos faltantes |
| Operar otra app | Tres estrategias en cascada: clic al botón por su nombre accesible (`ButtonMatcher`), toque en puntos calibrados (`dispatchGesture`) o deslizar la tarjeta. Verifica que pasó al siguiente perfil y reintenta |
| Leer lo que no se ve | Si falta un dato, desplaza el perfil (`ACTION_SCROLL_DOWN`), acumula el texto y vuelve arriba |
| Capa sobre otras apps | `TYPE_ACCESSIBILITY_OVERLAY`: tarjeta que no bloquea toques, botón ⏸ flotante y pantalla de calibración |
| UI moderna | Panel de configuración en Jetpack Compose + Material 3, persistencia en JSON |
| Calidad | Tests unitarios del extractor, el motor de reglas y el buscador de botones + CI en GitHub Actions que compila los APK |

## Arquitectura

```
┌──────────── app de citas (Bumble, Tinder, demo…) ────────────┐
│  árbol de accesibilidad                                     │
└──────────────┬───────────────────────────────────────────────┘
               │ eventos (debounce 350 ms)
               ▼
   SwipeAgentService ──► collectLines() ──► ProfileExtractor ──► Profile
               │                                                  │
               │                FilterRepository (tus filtros) ───┤
               │                                                  ▼
               │                                            RuleEngine ──► Evaluation
               │                                                  │
               ├──► OverlayController (tarjeta con el porqué) ◄───┤
               ├──► AgentState ──► Panel (diagnóstico, estadísticas)
               └──► modo Automático: botón por nombre → toque calibrado → deslizar
```

```
agent/   el agente + panel de filtros (dev.swipelab.agent)
  model/    Filters, Profile, TargetApps
  engine/   ProfileExtractor, RuleEngine, ButtonMatcher   ← lógica pura, con tests
  service/  SwipeAgentService, OverlayController, AgentState
  ui/       PanelScreen (Compose)
demo/    app de citas simulada con perfiles ficticios (dev.swipelab.demo)
```

## Modos por app

En el panel, cada app (SwipeLab Demo, Bumble, Badoo, Tinder, Hinge, OkCupid) tiene su modo:

- **Apagado:** el agente no lee nada en esa app.
- **Asistente:** muestra la recomendación y el porqué; tú tocas.
- **Automático:** decide y toca ❤ o ✗ por ti. Para tocar el botón correcto:
  1. lo busca por su nombre accesible ("Like", "Me gusta", "Pasar", "Nope"…), solo en la mitad inferior y nunca "Super Like";
  2. si no lo encuentra, usa los puntos que **calibraste** (tocas una vez ❤ y una vez ✗);
  3. si no hay calibración, desliza la tarjeta.

  Si después de tocar sigue en el mismo perfil, reintenta una vez y luego se pausa y te avisa. Si un filtro no se puede comprobar y en *Cómo decide* elegiste "Avisarme", espera a que decidas tú; con "Contar como sí/no" nunca se detiene.

Controles: botón flotante **⏸/▶**, **espera** configurable antes de cada toque y **límite de acciones** por sesión (100 por defecto).

> ⚠️ Las apps de citas prohíben la automatización en sus términos de uso y pueden suspender la cuenta. El modo Automático en apps reales es bajo tu responsabilidad; viene apagado por defecto (en Asistente).

## Privacidad

- **Sin permiso de internet.** Nada de lo que el agente lee sale del teléfono.
- Solo lee el contenido de las apps que no están en **Apagado**; en las demás solo mira el nombre del paquete para esconder la tarjeta.
- El panel guarda **solo el último perfil leído**, en memoria, para el diagnóstico. No hay historial.
- La app demo usa perfiles generados; ninguno corresponde a una persona real.

## Instalar

1. Descarga los APK de la [última versión](https://github.com/Anampa-dev/SwipeLab/releases/latest):
   - [SwipeLab-Agent-v0.2.0.apk](https://github.com/Anampa-dev/SwipeLab/releases/download/v0.2.0/SwipeLab-Agent-v0.2.0.apk): el agente
   - [SwipeLab-Demo-v0.2.0.apk](https://github.com/Anampa-dev/SwipeLab/releases/download/v0.2.0/SwipeLab-Demo-v0.2.0.apk): la app demo

   O compílalos tú mismo con `./gradlew :agent:assembleDebug :demo:assembleDebug`.
2. Instala los dos APK (Android 8.0 o superior).
3. Abre **SwipeLab Agent** › *Abrir ajustes de accesibilidad* › activa **SwipeLab Agent**.
   - En Android 13+, si el interruptor aparece en gris: *Ajustes › Apps › SwipeLab Agent › ⋮ › Permitir ajustes restringidos*. Android lo bloquea por defecto en apps instaladas fuera de Play Store.
4. Configura tus filtros y toca **Probar con la app demo**.
5. Para una app real: ponla en **Automático**, toca **Calibrar botones**, y en la app toca ❤ y luego ✗ cuando te lo pida.

## Ajustar a una app real

Cada app muestra los datos de forma distinta y cambia su interfaz seguido. Si un dato aparece como *"no detectado"*:

1. Abre el perfil en la app de citas.
2. En el panel › **Último perfil leído** › *Ver texto leído*. Cada línea muestra también el id interno de la vista (‹profile_smoking›), útil para mapear datos que solo se muestran con un ícono.
3. Agrega el patrón que falta en `ProfileExtractor` y un test con un ejemplo **inventado** en `ProfileExtractorTest`.

## Tests

```bash
./gradlew :agent:testDebugUnitTest
```

## Stack

Kotlin 2.0 · Jetpack Compose (Material 3) · AccessibilityService API · Coroutines/StateFlow · JUnit · GitHub Actions
