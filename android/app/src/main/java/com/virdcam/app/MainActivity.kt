package com.virdcam.app

import android.content.Intent
import android.content.pm.ActivityInfo
import android.hardware.display.DisplayManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.KeyEvent
import android.view.Surface
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.virdcam.app.datos.Efectos
import com.virdcam.app.ui.Acciones
import com.virdcam.app.ui.LocalAcciones
import com.virdcam.app.ui.PantallaPrincipal
import com.virdcam.app.ui.TemaVirdCam
import com.virdcam.app.ui.pantallaDe

class MainActivity : ComponentActivity() {
    private val vm: VirdViewModel by viewModels()

    private val pedirPermisos = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        vm.revisarPermisos()
        if (vm.permisoCamara) vm.iniciarCamara(this)
    }

    private val elegirFondos = registerForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(20)) { uris ->
        vm.agregarFondos(uris)
    }

    private val abrirPresets = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importarPresets(uri)
    }

    private val oyentePantalla = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(id: Int) {}
        override fun onDisplayRemoved(id: Int) {}
        override fun onDisplayChanged(id: Int) = actualizarRotacion()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }

        // Abrir con una intención de cámara de video empieza en modo video.
        if (intent?.action == android.provider.MediaStore.INTENT_ACTION_VIDEO_CAMERA) {
            vm.cambiarAjustes { it.copy(modo = com.virdcam.app.datos.Modo.VIDEO) }
        }

        val acciones = Acciones(
            pedirPermisos = { solicitarPermisos() },
            abrirCaptura = { abrirUltimaCaptura() },
            abrirAjustesSistema = {
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
            },
            elegirFondos = {
                elegirFondos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
            importarPresets = { abrirPresets.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
        )

        setContent {
            TemaVirdCam {
                CompositionLocalProvider(LocalAcciones provides acciones) {
                    PantallaPrincipal(vm)
                }
                // Mientras se graba no se gira la pantalla (el video mantiene su orientación).
                LaunchedEffect(vm.grabando) {
                    requestedOrientation = if (vm.grabando) ActivityInfo.SCREEN_ORIENTATION_LOCKED
                    else ActivityInfo.SCREEN_ORIENTATION_FULL_USER
                }
                // Brillo al máximo durante el flash de pantalla.
                LaunchedEffect(vm.flashPantalla) {
                    window.attributes = window.attributes.apply {
                        screenBrightness = if (vm.flashPantalla) 1f else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                    }
                }
            }
        }

        vm.revisarPermisos()
        actualizarRotacion()
        if (vm.permisoCamara) {
            vm.iniciarCamara(this)
            if (!vm.permisoAudio) pedirPermisos.launch(arrayOf(android.Manifest.permission.RECORD_AUDIO))
        } else {
            solicitarPermisos()
        }
    }

    private fun solicitarPermisos() {
        pedirPermisos.launch(arrayOf(android.Manifest.permission.CAMERA, android.Manifest.permission.RECORD_AUDIO))
    }

    override fun onStart() {
        super.onStart()
        getSystemService(DisplayManager::class.java).registerDisplayListener(oyentePantalla, null)
        actualizarRotacion()
        val antes = vm.permisoCamara
        vm.revisarPermisos()
        if (vm.permisoCamara && !antes) vm.iniciarCamara(this)
    }

    override fun onStop() {
        getSystemService(DisplayManager::class.java).unregisterDisplayListener(oyentePantalla)
        vm.alDetener()
        super.onStop()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            WindowCompat.getInsetsController(window, window.decorView).hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    private fun actualizarRotacion() {
        val r = runCatching { pantallaDe(this).rotation }.getOrDefault(Surface.ROTATION_0)
        val grados = when (r) {
            Surface.ROTATION_90 -> 90
            Surface.ROTATION_180 -> 180
            Surface.ROTATION_270 -> 270
            else -> 0
        }
        vm.camara.fijarRotacion(grados, r)
    }

    private fun abrirUltimaCaptura() {
        val (uri, mime) = vm.ultimaCaptura ?: return
        val intent = Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        runCatching { startActivity(intent) }.onFailure { vm.mostrarAviso("No hay una app para abrir la captura") }
    }

    // ---- Botones físicos y teclado -----------------------------------------------

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN -> {
                if (!vm.ajustes.volumenDispara || !vm.permisoCamara) return super.onKeyDown(keyCode, event)
                if (event.repeatCount == 0) vm.disparar()
                return true
            }
            KeyEvent.KEYCODE_CAMERA, KeyEvent.KEYCODE_SPACE -> {
                if (event.repeatCount == 0) vm.disparar()
                return true
            }
        }
        if (event.repeatCount > 0) return super.onKeyDown(keyCode, event)

        // Atajos iguales a los de escritorio (para tablets con teclado).
        if (event.isCtrlPressed) {
            when (keyCode) {
                in KeyEvent.KEYCODE_1..KeyEvent.KEYCODE_4 -> { vm.irASeccion(keyCode - KeyEvent.KEYCODE_1); return true }
                KeyEvent.KEYCODE_B -> { vm.panelAbierto = !vm.panelAbierto; return true }
                KeyEvent.KEYCODE_S -> { if (vm.cantidadActivos > 0) vm.dialogoPreset = true; return true }
            }
            return super.onKeyDown(keyCode, event)
        }
        if (event.isAltPressed && keyCode in KeyEvent.KEYCODE_1..KeyEvent.KEYCODE_9) {
            vm.cargarPreset(keyCode - KeyEvent.KEYCODE_1)
            return true
        }
        if (event.isAltPressed || event.isMetaPressed) return super.onKeyDown(keyCode, event)

        when (keyCode) {
            KeyEvent.KEYCODE_P -> { vm.capturarFoto(); return true }
            KeyEvent.KEYCODE_N -> { vm.siguienteFondo(); return true }
            KeyEvent.KEYCODE_R -> { vm.quitarTodos(); vm.mostrarAviso("Se quitaron todos los efectos"); return true }
            KeyEvent.KEYCODE_TAB -> { vm.cambiarCamara(); return true }
            KeyEvent.KEYCODE_ESCAPE -> if (vm.panelAbierto) { vm.panelAbierto = false; return true }
        }
        val letra = event.unicodeChar.takeIf { it > 0 }?.toChar()?.lowercaseChar()?.toString()
        if (letra != null && letra in Efectos.POR_TECLA) {
            vm.alternarEfecto(letra)
            return true
        }
        return super.onKeyDown(keyCode, event)
    }
}
