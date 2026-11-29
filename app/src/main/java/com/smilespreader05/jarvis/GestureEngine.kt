package com.smilespreader05.jarvis

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.util.Size
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import java.util.concurrent.Executors

class GestureEngine(
    private val ctx: Context,
    private val onDoubleWave: () -> Unit,
    private val onCameraWave: () -> Unit
) : SensorEventListener {

    private val sm = ctx.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val prox = sm.getDefaultSensor(Sensor.TYPE_PROXIMITY)
    private var lastNearTs = 0L
    private var camExecutor = Executors.newSingleThreadExecutor()
    private var lastLuma = -1.0
    private var lastCamTrigger = 0L

    fun startProximity() {
        prox?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
    }

    fun stopProximity() {
        sm.unregisterListener(this)
    }

    override fun onSensorChanged(e: SensorEvent?) {
        val v = e?.values?.firstOrNull() ?: return
        val maxRange = prox?.maximumRange ?: 5f
        if (v < maxRange) {
            val now = System.currentTimeMillis()
            if (now - lastNearTs in 180..1100) {
                lastNearTs = 0L
                onDoubleWave()
            } else {
                lastNearTs = now
            }
        }
    }

    override fun onAccuracyChanged(s: Sensor?, a: Int) {}

    fun startFrontCameraGesture(owner: LifecycleOwner) {
        val future = ProcessCameraProvider.getInstance(ctx)
        future.addListener({
            try {
                val provider = future.get()
                val analysis = ImageAnalysis.Builder()
                    .setTargetResolution(Size(160, 120))
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                analysis.setAnalyzer(camExecutor) { img ->
                    val buf = img.planes[0].buffer
                    var sum = 0L
                    val step = 16
                    var count = 0
                    for (i in 0 until buf.remaining() step step) {
                        sum += (buf.get(i).toInt() and 0xFF)
                        count++
                    }
                    val avg = if (count > 0) sum.toDouble() / count else 0.0
                    if (lastLuma >= 0 && kotlin.math.abs(avg - lastLuma) > 28.0) {
                        val now = System.currentTimeMillis()
                        if (now - lastCamTrigger > 2200) {
                            lastCamTrigger = now
                            onCameraWave()
                        }
                    }
                    lastLuma = avg
                    img.close()
                }
                provider.unbindAll()
                provider.bindToLifecycle(owner, CameraSelector.DEFAULT_FRONT_CAMERA, analysis)
            } catch (_: Exception) {}
        }, ContextCompat.getMainExecutor(ctx))
    }

    fun stopCameraGesture() {
        try { ProcessCameraProvider.getInstance(ctx).get().unbindAll() } catch (_: Exception) {}
    }
}
