package com.example.healthme

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

class StepCounter(private val context: Context) : SensorEventListener {
    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val stepSensor = sensorManager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)
    private val _stepCount = MutableStateFlow(0)
    val stepCount: StateFlow<Int> = _stepCount
    private var initialStep = -1
    private var simulationJob: Job? = null
    private val useSimulation = stepSensor == null

    fun start() {
        if (useSimulation) {
            // 模拟器模式：模拟步数增长
            simulationJob = CoroutineScope(Dispatchers.Default).launch {
                var simSteps = 0
                while (isActive) {
                    simSteps += (1..5).random()
                    _stepCount.value = simSteps
                    delay(2000)
                }
            }
        } else {
            stepSensor?.let { sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
        }
    }

    fun stop() {
        simulationJob?.cancel()
        if (!useSimulation) {
            sensorManager.unregisterListener(this)
        }
    }

    override fun onSensorChanged(event: SensorEvent?) {
        event ?: return
        val steps = event.values[0].toInt()
        if (initialStep == -1) initialStep = steps
        _stepCount.value = steps - initialStep
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
}
