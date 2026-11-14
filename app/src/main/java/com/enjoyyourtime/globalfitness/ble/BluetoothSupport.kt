package com.enjoyyourtime.globalfitness.ble

import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import com.enjoyyourtime.globalfitness.wearable.WearableTransport

/**
 * Bluetooth LE is optional (the manifest does not require it: food and workouts work without it). A
 * phone without it shows the same "not available" state as one without Bluetooth at all.
 */
object BluetoothSupport {
    fun hasLe(context: Context): Boolean = context.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)

    /** Whether [transport] can work on this phone (an adapter, and Bluetooth LE unless it is Classic). */
    fun supported(context: Context, transport: WearableTransport): Boolean =
        supports(transport, context.getSystemService(BluetoothManager::class.java)?.adapter != null, hasLe(context))

    /** Whether [transport] can work on a phone with (or without) a Bluetooth adapter and Bluetooth LE. */
    fun supports(transport: WearableTransport, hasAdapter: Boolean, hasLe: Boolean): Boolean =
        hasAdapter && (transport == WearableTransport.CLASSIC_SPP || hasLe)
}
