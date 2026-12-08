package dev.namdev.hmimode.sample.signals

import android.car.Car
import android.car.hardware.CarPropertyValue
import android.car.hardware.property.CarPropertyManager
import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import dev.namdev.hmimode.vehicle.VehicleEvent
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/** Where gear, speed and ignition come from. Null in the app means the on-screen simulator. */
fun interface VehicleSignals {
    fun events(): Flow<VehicleEvent>

    companion object {
        /** The vehicle HAL on Android Automotive; null elsewhere, so the app uses its simulator. */
        fun forDevice(context: Context): VehicleSignals? =
            if (context.packageManager.hasSystemFeature(PackageManager.FEATURE_AUTOMOTIVE)) {
                CarVehicleSignals(context.applicationContext)
            } else {
                null
            }
    }
}

/**
 * Reads GEAR_SELECTION, IGNITION_STATE and PERF_VEHICLE_SPEED through [CarPropertyManager]. Registering a callback
 * delivers each property's current value straight away, so the chart starts in step with the vehicle. A property
 * whose permission is missing (speed needs the runtime permission CAR_SPEED) is skipped.
 */
private class CarVehicleSignals(private val context: Context) : VehicleSignals {

    override fun events(): Flow<VehicleEvent> = callbackFlow {
        val car = Car.createCar(context)
        val properties = car?.getCarManager(Car.PROPERTY_SERVICE) as? CarPropertyManager
        if (properties == null) {
            Log.w(TAG, "Car service is not available")
            close()
            return@callbackFlow
        }
        val callback = object : CarPropertyManager.CarPropertyEventCallback {
            override fun onChangeEvent(value: CarPropertyValue<*>) {
                if (value.status == CarPropertyValue.STATUS_AVAILABLE) {
                    VhalMapping.toEvent(value.propertyId, value.value)?.let { trySend(it) }
                }
            }

            override fun onErrorEvent(propertyId: Int, areaId: Int) {
                Log.w(TAG, "Property error: 0x${propertyId.toString(HEX)}")
            }
        }
        WATCHED.forEach { (propertyId, rate) ->
            try {
                properties.registerCallback(callback, propertyId, rate)
            } catch (e: SecurityException) {
                Log.i(TAG, "No permission for property 0x${propertyId.toString(HEX)}; skipped", e)
            }
        }
        awaitClose {
            properties.unregisterCallback(callback)
            car.disconnect()
        }
    }

    private companion object {
        const val TAG = "CarVehicleSignals"
        const val HEX = 16
        const val SPEED_RATE_HZ = 5f

        val WATCHED = listOf(
            VhalMapping.IGNITION_STATE to CarPropertyManager.SENSOR_RATE_ONCHANGE,
            VhalMapping.GEAR_SELECTION to CarPropertyManager.SENSOR_RATE_ONCHANGE,
            VhalMapping.PERF_VEHICLE_SPEED to SPEED_RATE_HZ,
        )
    }
}
