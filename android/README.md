# VirdCam para Android

La cámara de VirdCam en tu teléfono o tablet: los mismos 20 efectos, fondo borroso y
fondo virtual, y presets, pero en lugar de mandar el video a OBS **toma fotos y graba
video** con los efectos ya aplicados. Lo que ves en la vista previa es exactamente lo que
se guarda.

Requiere Android 10 o más nuevo.

## Rendimiento

- Todos los efectos corren en la **GPU** (un shader de OpenGL ES 3 por efecto), no en el
  procesador. Solo se calculan los efectos que tienes activos.
- La silueta para el fondo borroso/virtual se detecta con **MediaPipe** (los mismos
  modelos que en escritorio) en un hilo aparte con una imagen de 256 px; la vista previa
  nunca espera al modelo.
- El video se codifica por hardware (H.264 + AAC) dibujando directo en la superficie del
  codificador: no hay copias de cuadros a la memoria.
- Si los fps bajan, usa 720p (Cámara → Calidad) o quita algún efecto pesado
  (Caricatura, Belleza, fondos). Activa «Mostrar fps» en Ajustes para medirlo.

## Funciones de cámara

| Función | Dónde |
|---------|-------|
| Foto y video (con pausa, y foto mientras grabas) | Botón principal, selector FOTO / VIDEO |
| Cámara frontal / trasera | Botón de cambio, o doble toque en la vista previa |
| Enfoque y exposición en un punto | Toca la vista previa |
| Zoom | Pellizca la vista previa, o los atajos 0.5× / 1× / 2× |
| Flash (encendido / linterna); flash de pantalla con la frontal | Botón del rayo |
| Temporizador 3 s / 10 s | Botón del reloj (tocar el disparador durante la cuenta la cancela) |
| Cuadrícula de tercios | Botón de la cuadrícula (no sale en la foto) |
| Botones de volumen como disparador | Ajustes |
| Compensación de exposición, estabilización, 720p/1080p, 16:9/4:3, 30/60 fps | Cámara |
| Ver la última captura | Miniatura junto al disparador |

Las fotos van a **Imágenes/VirdCam** y los videos a **Películas/VirdCam**.

## Tablets

- En horizontal la pantalla queda como en escritorio: riel de secciones a la izquierda,
  panel fijo (Efectos, Fondo, Cámara, Ajustes), vista previa al centro y controles a la
  derecha. En teléfonos el panel se abre encima de la vista previa.
- En vertical el panel se abre debajo y la vista previa se achica para seguir viéndose
  completa; las tarjetas de efectos se acomodan en varias columnas.
- Funciona en pantalla dividida y ventanas de cualquier tamaño, y gira sin cerrar la
  cámara (mientras grabas, la orientación se bloquea).
- Con teclado funcionan los mismos atajos que en escritorio (`E`, `D`, `X`, `1`…`0`,
  `Ctrl+1…4`, `Alt+1…9`, `Ctrl+S`, `Ctrl+B`, `N`, `R`, `P`), además de `Espacio` para
  disparar y `Tab` para cambiar de cámara.

## Presets

Los presets usan el mismo formato que en escritorio (mismas teclas de efecto). Para
pasar los tuyos, copia el `presets.json` de escritorio al dispositivo y usa
**Ajustes → Importar presets.json**.

## Compilar

1. Abre la carpeta `android/` en **Android Studio** (la primera vez descarga el SDK y
   Gradle solo).
2. Conecta el teléfono con la depuración USB activada y pulsa **Run**.

Desde la terminal, con el SDK instalado:

```
cd android
gradlew assembleRelease
```

El APK queda en `app/build/outputs/apk/release/`.

## Archivos

| Archivo | Qué contiene |
|---------|--------------|
| `MainActivity.kt` | Permisos, botones de volumen, atajos de teclado, rotación |
| `VirdViewModel.kt` | Estado de la app: efectos, presets, fondos, fotos y video |
| `gl/Motor.kt` | Cámara → efectos en la GPU → vista previa, grabación y fotos |
| `gl/Shaders.kt` | Los efectos (versión GPU de `effects.py` y `fondos.py`) |
| `gl/Segmentador.kt` | Detección de silueta con MediaPipe |
| `gl/EglCore.kt`, `gl/Gl.kt` | Utilidades de OpenGL |
| `camara/Camara.kt` | CameraX: lente, resolución, fps, zoom, enfoque, linterna |
| `grabacion/Grabador.kt` | Codificación MP4 (H.264 + AAC) con pausa |
| `grabacion/Galeria.kt` | Guardado de fotos y última captura |
| `datos/` | Registro de efectos, ajustes, presets y fondos |
| `ui/` | Interfaz (Compose): pantalla adaptable, visor, controles y paneles |

## Agregar un efecto

1. Agrega su shader en `gl/Shaders.kt` (recibe `uTex` y la intensidad `uS`).
2. Regístralo en `compilarProgramas()` y en `aplicar()` de `gl/Motor.kt`.
3. Agrégalo a la lista de `datos/Efectos.kt` con una tecla libre: aparece solo en el panel.
