# HomeVoice 2.0 experimental branch

This iteration keeps the existing Legacy engine intact and adds the first base of the HomeVoice 2.0 audio architecture.

## Added

- Engine selector in the app UI: `Legacy estable` / `HomeVoice 2.0`.
- Continuous `AudioRecord` pipeline at 16 kHz mono.
- 5-second PCM ring buffer.
- Basic RMS-based VAD telemetry.
- Runtime telemetry in the Status screen:
  - Pipeline state
  - VAD active/inactive
  - RMS level
  - Estimated noise floor
  - Ring buffer fill duration
- Notification now includes `Legacy` or `2.0`.

## Current limitation

The 2.0 pipeline does not execute commands yet. This base is intentionally for validating the single-audio-stream architecture before adding:

1. real wake-word detection, e.g. openWakeWord/ONNX;
2. real VAD, e.g. Silero VAD/ONNX;
3. ASR, preferably local/server Whisper.

Legacy mode remains the stable mode for daily use.

## Iteración 2.0-A2 · VAD RMS calibrado

Ajuste añadido tras observar que con un ambiente alrededor de -34 dBFS el VAD básico quedaba permanentemente en "Voz detectada".

Cambios:

- Añadida calibración inicial de ambiente durante 2.5 s.
- El VAD ya no puede marcar voz durante esa calibración.
- El suelo de ruido parte del ambiente real medido, no de un valor fijo demasiado bajo.
- Umbrales relativos al suelo de ruido:
  - ambiente normal: inicio ≈ suelo + 10 dB, fin ≈ suelo + 5 dB.
  - ambiente ruidoso: inicio ≈ suelo + 12 dB, fin ≈ suelo + 7 dB.
- Reducidos los umbrales absolutos que antes forzaban falsos positivos en entornos ruidosos.
- Telemetría y Logcat muestran ahora estado de calibración y umbral aplicado.

Qué probar:

1. Activar HomeVoice 2.0 y esperar 3 segundos sin hablar.
2. Confirmar que pasa por "Calibrando ambiente" y luego queda en "Escuchando audio".
3. Con ambiente estable de -34 dBFS no debería quedarse permanentemente en "Voz detectada".
4. Hablar cerca del teléfono y confirmar que sí cambia a "Voz detectada".

## Iteración 2.0-A3 · VAD RMS anti-bloqueo por ruido sostenido

Ajuste añadido tras observar que el VAD empezaba bien, pero después de un rato podía quedarse en `Voz detectada` cuando el ambiente cambiaba y se mantenía alrededor de -54 / -50 dBFS.

Causa:

- Mientras `vadActive=true`, el suelo de ruido quedaba congelado.
- Si el ambiente real subía de forma sostenida, por ejemplo TV, música, ventilador o ruido doméstico, el VAD seguía comparando contra un suelo antiguo demasiado bajo.
- El resultado era un segmento de voz que no terminaba hasta encontrar silencio real por debajo del umbral de fin.

Cambios:

- El VAD básico ahora mide duración del segmento activo.
- Si el segmento activo dura demasiado y parece ruido continuo, se reclasifica como ambiente.
- El suelo de ruido se actualiza al nuevo nivel sostenido.
- La UI puede mostrar `Ruido` / `Mucho ruido` / `Ruido sostenido` en vez de quedarse permanentemente en `Voz detectada`.
- Añadidos logs:
  - `[V2][VAD][RECLASSIFY_NOISE]`
  - `[V2][VAD][HARD_LIMIT]`

Este sigue siendo un VAD RMS experimental. La solución real de 2.0 será conectar Silero VAD u otro VAD neuronal.
