package com.dsh.e1pen.protocol

import java.util.UUID

/**
 * E1 / S1 (S1E1 协议) 的 GATT 定义，来自 APK 中 S1E1GattCallbackHandler。
 */
object E1Uuids {
    val MAIN: UUID = UUID.fromString("00001910-0000-1000-8000-00805f9b34fb")
    val WRITE: UUID = UUID.fromString("00002bb1-0000-1000-8000-00805f9b34fb")
    val NOTIFY: UUID = UUID.fromString("00002bb0-0000-1000-8000-00805f9b34fb")

    val BATTERY_SERVICE: UUID = UUID.fromString("0000180f-0000-1000-8000-00805f9b34fb")
    val BATTERY_LEVEL: UUID = UUID.fromString("00002a19-0000-1000-8000-00805f9b34fb")

    val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
}
