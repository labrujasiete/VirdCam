package com.virdcam.app.camara

import android.annotation.SuppressLint
import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CaptureRequest
import android.util.Log
import android.util.Range
import android.util.Size
import android.view.Display
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.CameraInfo
import androidx.camera.core.CameraSelector
import androidx.camera.core.DisplayOrientedMeteringPointFactory
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.virdcam.app.datos.Ajustes
import com.virdcam.app.gl.Motor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.TimeUnit

data class EstadoCamara(
    val abierta: Boolean = false,
    val error: String? = null,
    val frontal: Boolean = false,
    val hayFrontal: Boolean = true,
    val hayTrasera: Boolean = true,
    val tieneFlash: Boolean = false,
    val linterna: Boolean = false,
    val zoom: Float = 1f,
    val zoomMin: Float = 1f,
    val zoomMax: Float = 1f,
    val expIndice: Int = 0,
    val expMin: Int = 0,
    val expMax: Int = 0,
    val expPaso: Float = 0f,
    val soporta60: Boolean = false,
    val soportaEstabilizacion: Boolean = false,
    val resolucionSensor: Size? = null,
)

/** Abre la cámara con CameraX y le pasa los cuadros al motor. */
class Camara(private val context: Context, private val motor: Motor) {
    private var proveedor: ProcessCameraProvider? = null
    private var camara: Camera? = null
    private var preview: Preview? = null
    private var rotacionConstante = 0

    private val _estado = MutableStateFlow(EstadoCamara())
    val estado: StateFlow<EstadoCamara> = _estado

    fun vincular(owner: LifecycleOwner, ajustes: Ajustes) {
        val futuro = ProcessCameraProvider.getInstance(context)
        futuro.addListener({
            try {
                val p = futuro.get()
                proveedor = p
                vincularCon(p, owner, ajustes)
            } catch (t: Throwable) {
                Log.e("VirdCam", "No se pudo abrir la cámara", t)
                _estado.update { it.copy(abierta = false, error = "No se pudo abrir la cámara: ${t.message}") }
            }
        }, ContextCompat.getMainExecutor(context))
    }

    @SuppressLint("RestrictedApi")
    @androidx.annotation.OptIn(ExperimentalCamera2Interop::class)
    private fun vincularCon(p: ProcessCameraProvider, owner: LifecycleOwner, ajustes: Ajustes) {
        val hayFrontal = p.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)
        val hayTrasera = p.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)
        val frontal = when {
            ajustes.frontal && hayFrontal -> true
            !ajustes.frontal && hayTrasera -> false
            else -> hayFrontal
        }
        val selector = if (frontal) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
        val info: CameraInfo = p.availableCameraInfos.firstOrNull { selector.filter(listOf(it)).isNotEmpty() }
            ?: error("No hay cámara disponible")
        val c2 = Camera2CameraInfo.from(info)

        motor.configurarCamara(frontal, info.sensorRotationDegrees)

        val ancho = if (ajustes.aspecto43) ajustes.resolucion * 4 / 3 else ajustes.resolucion * 16 / 9
        val selectorResolucion = ResolutionSelector.Builder()
            .setAspectRatioStrategy(
                AspectRatioStrategy(
                    if (ajustes.aspecto43) androidx.camera.core.AspectRatio.RATIO_4_3 else androidx.camera.core.AspectRatio.RATIO_16_9,
                    AspectRatioStrategy.FALLBACK_RULE_AUTO,
                ),
            )
            .setResolutionStrategy(
                ResolutionStrategy(Size(ancho, ajustes.resolucion), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER),
            )
            .build()

        // Cuadros por segundo: el rango que mejor se ajuste (fijo si se puede, para video fluido).
        val rangos = c2.getCameraCharacteristic(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES).orEmpty()
        val soporta60 = rangos.any { it.upper >= 60 }
        val fps = if (ajustes.fps == 60 && soporta60) 60 else 30
        val rango = rangos.filter { it.upper == fps }.maxByOrNull { it.lower }
            ?: rangos.filter { it.upper <= fps }.maxByOrNull { it.upper * 1000 + it.lower }

        val builder = Preview.Builder()
            .setResolutionSelector(selectorResolucion)
            .setTargetRotation(rotacionConstante)
        val extensor = Camera2Interop.Extender(builder)
        if (rango != null) extensor.setCaptureRequestOption(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, Range(rango.lower, rango.upper))

        val soportaEstab = runCatching { Preview.getPreviewCapabilities(info).isStabilizationSupported }.getOrDefault(false)
        if (soportaEstab) builder.setPreviewStabilizationEnabled(ajustes.estabilizacion)

        val nuevo = builder.build()
        nuevo.setSurfaceProvider(motor.proveedorSuperficie)

        camara?.cameraInfo?.let {
            it.zoomState.removeObservers(owner)
            it.torchState.removeObservers(owner)
        }
        p.unbindAll()
        val cam = p.bindToLifecycle(owner, selector, nuevo)
        camara = cam
        preview = nuevo

        val zoom = cam.cameraInfo.zoomState.value
        val exp = cam.cameraInfo.exposureState
        _estado.value = EstadoCamara(
            abierta = true,
            frontal = frontal,
            hayFrontal = hayFrontal,
            hayTrasera = hayTrasera,
            tieneFlash = cam.cameraInfo.hasFlashUnit(),
            zoom = zoom?.zoomRatio ?: 1f,
            zoomMin = zoom?.minZoomRatio ?: 1f,
            zoomMax = zoom?.maxZoomRatio ?: 1f,
            expIndice = exp.exposureCompensationIndex,
            expMin = if (exp.isExposureCompensationSupported) exp.exposureCompensationRange.lower else 0,
            expMax = if (exp.isExposureCompensationSupported) exp.exposureCompensationRange.upper else 0,
            expPaso = exp.exposureCompensationStep.toFloat(),
            soporta60 = soporta60,
            soportaEstabilizacion = soportaEstab,
        )
        cam.cameraInfo.zoomState.observe(owner) { z ->
            _estado.update { it.copy(zoom = z.zoomRatio, zoomMin = z.minZoomRatio, zoomMax = z.maxZoomRatio) }
        }
        cam.cameraInfo.torchState.observe(owner) { t ->
            _estado.update { it.copy(linterna = t == androidx.camera.core.TorchState.ON) }
        }
    }

    /** [grados] = 0/90/180/270; [constante] = Surface.ROTATION_*. */
    fun fijarRotacion(grados: Int, constante: Int) {
        rotacionConstante = constante
        motor.fijarRotacionPantalla(grados)
        preview?.targetRotation = constante
    }

    fun zoom(ratio: Float) {
        val e = _estado.value
        camara?.cameraControl?.setZoomRatio(ratio.coerceIn(e.zoomMin, e.zoomMax))
    }

    fun exposicion(indice: Int) {
        val e = _estado.value
        val i = indice.coerceIn(e.expMin, e.expMax)
        camara?.cameraControl?.setExposureCompensationIndex(i)
        _estado.update { it.copy(expIndice = i) }
    }

    fun linterna(encendida: Boolean) {
        val cam = camara ?: return
        if (cam.cameraInfo.hasFlashUnit()) cam.cameraControl.enableTorch(encendida)
    }

    /**
     * Enfoca y mide la luz en un punto. [x], [y] son relativos a la imagen mostrada, de
     * tamaño [ancho]×[alto]; [volteada] indica si la imagen mostrada está en espejo.
     */
    fun enfocar(display: Display, x: Float, y: Float, ancho: Float, alto: Float, volteada: Boolean) {
        val cam = camara ?: return
        // La fábrica supone que la vista de la cámara frontal se ve en espejo y la trasera no.
        val supuesta = _estado.value.frontal
        val px = if (volteada != supuesta) ancho - x else x
        val fabrica = DisplayOrientedMeteringPointFactory(display, cam.cameraInfo, ancho, alto)
        val punto = fabrica.createPoint(px, y)
        val accion = FocusMeteringAction.Builder(punto, FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE)
            .setAutoCancelDuration(4, TimeUnit.SECONDS)
            .build()
        runCatching { cam.cameraControl.startFocusAndMetering(accion) }
    }

    fun desvincular() {
        proveedor?.unbindAll()
        camara = null
        preview = null
        _estado.update { it.copy(abierta = false) }
    }
}
