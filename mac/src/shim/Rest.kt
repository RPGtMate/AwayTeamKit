@file:Suppress("PackageDirectoryMismatch", "unused", "UNUSED_PARAMETER")
package android.hardware

class Sensor(val type: Int)
class SensorEvent(val sensor: Sensor, val values: FloatArray)
interface SensorEventListener { fun onSensorChanged(e: SensorEvent); fun onAccuracyChanged(s: Sensor?, a: Int) }
/** A Mac has none of the sensors of a phone. */
class SensorManager { fun getDefaultSensor(type: Int): Sensor? = null; fun registerListener(l: SensorEventListener, s: Sensor?, rate: Int) = false; fun unregisterListener(l: SensorEventListener) = Unit
    companion object { const val SENSOR_DELAY_GAME = 1 } }
