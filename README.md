<div align="center">

# 🎥 VirdCam

**Tu cámara con efectos en tiempo real: en la PC para transmitir y en Android para fotos y video.**

[![Descargar APK](https://img.shields.io/badge/Android-Descargar_APK-7C5CFF?style=for-the-badge&logo=android&logoColor=white)](https://github.com/labrujasiete/VirdCam/releases/latest/download/VirdCam.apk)
[![Descargar para Windows](https://img.shields.io/badge/Windows-Descargar_.exe-22C3E6?style=for-the-badge&logo=windows&logoColor=white)](https://github.com/labrujasiete/VirdCam/releases/latest/download/VirdCam-Windows.zip)

![VirdCam en escritorio con los efectos Espejo, Fondo borroso, Térmica, Solarizado, Posterizado, Caricatura y Pixelado](docs/escritorio.png)

*El preset «Psyco» en la versión de escritorio: siete efectos encadenados, enviados en vivo a OBS Virtual Camera.*

</div>

---

## ✨ Qué hace

VirdCam toma la imagen de tu cámara, le aplica efectos en tiempo real y la manda a donde la necesites:

| | 🖥️ Escritorio (Windows) | 📱 Android (teléfono y tablet) |
|---|---|---|
| **Descarga** | [VirdCam-Windows.zip](https://github.com/labrujasiete/VirdCam/releases/latest/download/VirdCam-Windows.zip) (.exe) | [VirdCam.apk](https://github.com/labrujasiete/VirdCam/releases/latest/download/VirdCam.apk) |
| **Salida** | OBS Virtual Camera → OBS, TikTok LIVE Studio, Discord, Zoom… | Fotos y video MP4 en tu galería |
| **Efectos** | 20, combinables y con intensidad | Los mismos 20, en la GPU |
| **Fondo borroso / virtual** | ✅ MediaPipe | ✅ MediaPipe (mismos modelos, sin internet) |
| **Presets** | ✅ | ✅ Compatibles: importa tu `presets.json` |
| **Atajos de teclado** | ✅ | ✅ Con teclado en tablets |

Nada se dibuja encima del video: **lo que ves es exactamente lo que se transmite o se guarda.**

### 🎨 Los efectos

| Ajustes | Color | Estilo | Retro y glitch |
|---|---|---|---|
| Espejo · Belleza · Cálido · Frío | Gris · Sepia · Térmica · Invertido · Solarizado · Posterizado | Caricatura · Boceto · Neón · Pixelado · Desenfoque | Glitch · VHS · Viñeta |

Además del **fondo borroso** y el **fondo virtual**, con fondos incluidos (chroma verde/azul y degradados) o tus propias imágenes.

Combínalos como quieras: se aplican de arriba hacia abajo, cada uno con su intensidad, y puedes guardar la mezcla como preset.

---

## 📱 Android

### Instalar

1. Descarga **[VirdCam.apk](https://github.com/labrujasiete/VirdCam/releases/latest/download/VirdCam.apk)** desde el teléfono o la tablet.
2. Ábrelo y permite instalar apps de esta fuente si Android lo pide.
3. Da permiso de cámara (y de micrófono, si quieres video con sonido).

Requiere **Android 10 o más nuevo**.

> El APK está firmado con una clave de desarrollo: Android puede avisar que es de un origen desconocido. Es normal para apps que no vienen de Google Play.

### Funciones

- 📸 **Foto y video** con pausa, y foto mientras grabas
- 🔄 Cámara frontal y trasera (doble toque en la vista previa para cambiar)
- 🎯 Toca para enfocar y medir la luz · 🔍 pellizca para hacer zoom, o usa 0.5× / 1× / 2×
- ⚡ Flash, linterna y flash de pantalla para selfies
- ⏱️ Temporizador de 3 y 10 s · #️⃣ cuadrícula de tercios
- 🔊 Botones de volumen como disparador
- ☀️ Exposición, estabilización, 720p / 1080p, 16:9 / 4:3, 30 / 60 fps
- 🖼️ Las fotos van a **Imágenes/VirdCam** y los videos a **Películas/VirdCam**

### Pensada para tablets

- **En horizontal** se ve como la versión de escritorio: secciones a la izquierda, panel fijo de efectos, vista previa al centro y controles a la derecha.
- **En vertical** el panel se abre debajo y la vista previa se achica para seguir viéndose completa.
- Funciona en **pantalla dividida** y gira sin cerrar la cámara.
- Con **teclado** funcionan los mismos atajos que en la PC.

### Rendimiento

Cada efecto es un shader de OpenGL ES y solo se calculan los que tienes activos. La silueta se detecta en un hilo aparte, así que la vista previa nunca la espera, y el video se codifica por hardware. Si los fps bajan, prueba 720p o quita algún efecto pesado (Caricatura, Belleza, fondos). Activa **Ajustes → Mostrar fps** para medirlo.

Detalles técnicos y cómo compilarla: **[android/README.md](android/README.md)**.

---

## 🖥️ Escritorio (Windows)

### Instalar (.exe, sin Python)

1. Instala **[OBS Studio](https://obsproject.com/)**: trae el driver «OBS Virtual Camera» que usa VirdCam.
2. Descarga **[VirdCam-Windows.zip](https://github.com/labrujasiete/VirdCam/releases/latest/download/VirdCam-Windows.zip)** (145 MB) y descomprímelo donde quieras (por ejemplo en `Documentos`).
3. Abre **`VirdCam\VirdCam.exe`**. Si Windows SmartScreen avisa, pulsa *Más información → Ejecutar de todas formas* (la app no está firmada).

Es portable: tu configuración, presets, capturas y fondos se guardan junto a `VirdCam.exe`, así que puedes llevarte la carpeta completa a otra PC. Si la pones en una carpeta protegida (como *Archivos de programa*), se guardan en `%LOCALAPPDATA%\VirdCam`.

> ¿Algo no funciona? Ejecuta `VirdCam.exe --probar` desde una terminal: revisa OpenCV, Qt, la cámara virtual y el modelo de silueta sin abrir la webcam.

### Desde el código

Con **Python 3.10** o más nuevo, doble clic en **`iniciar.bat`**. La primera vez crea el entorno `.venv` e instala las dependencias.

Para generar el .exe tú mismo:

```
.venv\Scripts\python -m pip install pyinstaller
.venv\Scripts\python -m PyInstaller virdcam.spec --noconfirm
```

Queda en `dist\VirdCam\`.

### La ventana

```
┌──────┬──────────────────┬───────────────────────────────────────┐
│ Menú │ Panel de la      │  Vista previa (solo el video)         │
│      │ sección elegida  │                                       │
│ Efec │                  │                                       │
│ Fond │  tarjetas con    │                                       │
│ Cám  │  interruptor y   │                                       │
│ Sal  │  intensidad      ├───────────────────────────────────────┤
│      │                  │ ● En vivo · efectos activos · Capturar│
└──────┴──────────────────┴───────────────────────────────────────┘
```

- **Efectos**: tarjetas agrupadas en secciones plegables, cada una con interruptor, atajo de teclado y control de intensidad. Hay buscador.
- **Presets**: guarda los efectos activos con sus intensidades (`Ctrl+S`) y cárgalos con `Alt+1…9`. Se guardan en `presets.json`.
- **Fondo**: Ninguno / Borroso / Virtual, intensidad y galería. «Agregar imágenes» copia tus fotos a `fondos/`.
- **Cámara**: webcam, resolución y fps. Usa Media Foundation (30 fps en HD con muchas webcams USB) y DirectShow como respaldo.
- **Salida**: encender/apagar OBS Virtual Camera y vista previa en espejo (solo para ti).

### ⚠️ La webcam solo la puede usar un programa a la vez

Si OBS o TikTok LIVE Studio tienen tu webcam real como fuente, VirdCam dirá «No se pudo abrir la cámara». Quítala de ahí y usa **OBS Virtual Camera**:

- **OBS Studio**: Fuentes → `+` → *Dispositivo de captura de video* → **OBS Virtual Camera**. No pulses *Iniciar cámara virtual* en OBS mientras VirdCam esté abierto.
- **TikTok LIVE Studio**: Agregar fuente → *Cámara* → **OBS Virtual Camera**. Si sale en negro, vuelve a elegirla con VirdCam ya abierto.

### ⌨️ Atajos de teclado

| Tecla | Acción | Tecla | Acción |
|-------|--------|-------|--------|
| `E` | Espejo | `5` | Caricatura |
| `D` | Fondo borroso | `6` | Boceto |
| `X` | Fondo virtual | `7` | Neón |
| `B` | Belleza | `8` | Pixelado |
| `C` / `F` | Cálido / Frío | `9` | Desenfoque |
| `1` `2` `3` `4` | Gris, Sepia, Térmica, Invertido | `0` | Glitch |
| `S` / `T` | Solarizado / Posterizado | `V` / `I` | VHS / Viñeta |
| `N` | Siguiente fondo | `P` | Capturar imagen |
| `R` | Quitar todos los efectos | `Ctrl+1…4` | Cambiar de sección |
| `Ctrl+S` | Guardar preset | `Alt+1…9` | Cargar preset |
| `Ctrl+B` | Mostrar/ocultar panel | `F1` | Ver todos los atajos |

Los efectos, la cámara, el fondo y el tamaño de la ventana se guardan en `config.json` al cerrar. Si la app falla al abrir, el detalle queda en `virdcam.log`.

### Agregar tus propios efectos

En `effects.py`, escribe una función que reciba `(frame, s)` (imagen BGR e intensidad de 0 a 1) y devuelva la imagen nueva. Luego agrégala a la lista `EFECTOS` con una tecla libre, una categoría y una descripción: aparece sola en el panel. Para tenerla también en Android, mira [android/README.md](android/README.md#agregar-un-efecto).

---

## 📂 Estructura

```
VirdCam/
├── virdcam.py, interfaz.py, …   App de escritorio (Python + PySide6 + OpenCV)
├── virdcam.spec                  Empaquetado del .exe (PyInstaller)
├── effects.py, fondos.py         Efectos y fondos (CPU)
├── modelos/                      Modelos de silueta de MediaPipe
└── android/                      App de Android (Kotlin + CameraX + OpenGL ES + Compose)
    └── app/src/main/java/com/virdcam/app/
        ├── gl/                   Motor y efectos en la GPU
        ├── camara/               CameraX
        ├── grabacion/            Video MP4 y galería
        ├── datos/                Efectos, ajustes, presets y fondos
        └── ui/                   Interfaz adaptable a teléfono y tablet
```
