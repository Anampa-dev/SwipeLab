# SwipeLab Agent

**Un agente Android que lee la interfaz de otras apps, entiende lo que ve y explica sus decisiones.**

[⬇ Descargar APK (v0.1.0)](https://github.com/Anampa-dev/SwipeLab/releases/latest)

El caso de uso: apps de citas. Configuras lo que buscas (género, edad, distancia, ciudad, si fuma, qué busca, hijos, palabras clave) y el agente evalúa cada perfil que aparece en pantalla, mostrando una tarjeta flotante con el porqué:

```
❤ LIKE · 100%
✓ Mujer · ✓ 27 años · ✓ 4 km · ✓ Lima · ✓ no fuma · ✓ algo serio · ★ cat lover
Bumble · Asistente: tú decides
```

```
✗ PASAR · 75%
✓ Mujer · ✓ 29 años · ✓ Lima · ✗ fumador
SwipeLab Demo · Automático: actúa en 1.5 s
```

> 🎥 _GIF del agente operando la app demo: pendiente_

## Qué demuestra este proyecto

| Área | Cómo |
|---|---|
| Leer la UI de otras apps | `AccessibilityService` recorre el árbol de nodos (`text` + `contentDescription`) de la ventana activa |
| Entender texto desordenado | `ProfileExtractor`: patrones ES/EN, normalización de tildes, pares "ícono / valor" en nodos separados |
| Reglas explicables | `RuleEngine`: cada filtro devuelve ✓ / ✗ / ?, con una política configurable para datos faltantes |
| Operar otra app | `performAction(ACTION_CLICK)` sobre el botón correcto, verificando antes que el perfil no cambió |
| Capa sobre otras apps | `TYPE_ACCESSIBILITY_OVERLAY`, sin permiso de "mostrar sobre otras apps" y sin bloquear toques |
| UI moderna | Panel de configuración en Jetpack Compose + Material 3, persistencia en JSON |
| Calidad | Tests unitarios del extractor y del motor de reglas + CI en GitHub Actions que compila los APK |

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
               └──► solo en la demo: toca ✗ / ❤
```

```
agent/   el agente + panel de filtros (dev.swipelab.agent)
  model/    Filters, Profile, TargetApps
  engine/   ProfileExtractor, RuleEngine        ← lógica pura, con tests
  service/  SwipeAgentService, OverlayController, AgentState
  ui/       PanelScreen (Compose)
demo/    app de citas simulada con perfiles ficticios (dev.swipelab.demo)
```

## Modo asistente y modo automático

- **Apps reales (Bumble, Badoo, Tinder, Hinge, OkCupid):** modo **asistente**. El agente lee y recomienda; **tú das el toque**. Automatizar likes va contra los términos de esas plataformas, así que el proyecto no lo hace.
- **SwipeLab Demo:** modo **automático**. El agente decide y toca ✗ o ❤ por sí mismo, con una pausa configurable para ver qué está pasando. Es el campo de pruebas y lo que aparece en el GIF.

## Privacidad

- **Sin permiso de internet.** Nada de lo que el agente lee sale del teléfono.
- Solo lee el contenido de las apps que habilitas en el panel; en las demás solo mira el nombre del paquete para esconder la tarjeta.
- El panel guarda **solo el último perfil leído**, en memoria, para el diagnóstico. No hay historial.
- La app demo usa perfiles generados; ninguno corresponde a una persona real.

## Instalar

1. Descarga los APK de la [última versión](https://github.com/Anampa-dev/SwipeLab/releases/latest):
   - [SwipeLab-Agent-v0.1.0.apk](https://github.com/Anampa-dev/SwipeLab/releases/download/v0.1.0/SwipeLab-Agent-v0.1.0.apk): el agente
   - [SwipeLab-Demo-v0.1.0.apk](https://github.com/Anampa-dev/SwipeLab/releases/download/v0.1.0/SwipeLab-Demo-v0.1.0.apk): la app demo

   O compílalos tú mismo con `./gradlew :agent:assembleDebug :demo:assembleDebug`.
2. Instala los dos APK (Android 8.0 o superior).
3. Abre **SwipeLab Agent** › *Abrir ajustes de accesibilidad* › activa **SwipeLab Agent**.
   - En Android 13+, si el interruptor aparece en gris: *Ajustes › Apps › SwipeLab Agent › ⋮ › Permitir ajustes restringidos*. Android lo bloquea por defecto en apps instaladas fuera de Play Store.
4. Configura tus filtros y toca **Probar con la app demo**.

## Ajustar a una app real

Cada app muestra los datos de forma distinta y cambia su interfaz seguido. Si un dato aparece como *"no detectado"*:

1. Abre el perfil en la app de citas.
2. En el panel › **Último perfil leído** › *Ver texto leído*.
3. Agrega el patrón que falta en `ProfileExtractor` y un test con un ejemplo **inventado** en `ProfileExtractorTest`.

## Tests

```bash
./gradlew :agent:testDebugUnitTest
```

## Stack

Kotlin 2.0 · Jetpack Compose (Material 3) · AccessibilityService API · Coroutines/StateFlow · JUnit · GitHub Actions
