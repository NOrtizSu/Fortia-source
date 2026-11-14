package com.enjoyyourtime.globalfitness.ble

import com.enjoyyourtime.globalfitness.wearable.WearableTransport
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BluetoothSupportTest {
    @Test
    fun withoutBluetoothNothingConnects() {
        for (transport in WearableTransport.entries) {
            assertFalse(BluetoothSupport.supports(transport, hasAdapter = false, hasLe = false))
            assertFalse(BluetoothSupport.supports(transport, hasAdapter = false, hasLe = true))
        }
    }

    @Test
    fun withoutBluetoothLeOnlyClassicLinksWork() {
        assertFalse(BluetoothSupport.supports(WearableTransport.BLE_GATT, hasAdapter = true, hasLe = false))
        assertFalse(BluetoothSupport.supports(WearableTransport.BLE_UART, hasAdapter = true, hasLe = false))
        assertTrue(BluetoothSupport.supports(WearableTransport.CLASSIC_SPP, hasAdapter = true, hasLe = false))
    }

    @Test
    fun withBluetoothLeEverythingWorks() {
        for (transport in WearableTransport.entries) assertTrue(BluetoothSupport.supports(transport, hasAdapter = true, hasLe = true))
    }
}
