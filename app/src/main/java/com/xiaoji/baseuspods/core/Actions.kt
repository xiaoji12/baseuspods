package com.xiaoji.baseuspods.core

object Actions {
    const val PREFIX = "com.xiaoji.baseuspods.action."

    // UI -> Bluetooth
    const val UI_INIT = "${PREFIX}UI_INIT"
    const val REFRESH_STATUS = "${PREFIX}REFRESH_STATUS"
    const val CONNECT_REQUEST = "${PREFIX}CONNECT_REQUEST"
    const val DISCONNECT_REQUEST = "${PREFIX}DISCONNECT_REQUEST"
    const val SPATIAL_SET = "${PREFIX}SPATIAL_SET"
    const val EQ_SET = "${PREFIX}EQ_SET"
    const val DUAL_DEVICE_SET = "${PREFIX}DUAL_DEVICE_SET"
    const val GESTURE_CMD = "${PREFIX}GESTURE_CMD"
    const val FIND_SET = "${PREFIX}FIND_SET"
    const val CONFIG_CHANGED = "${PREFIX}CONFIG_CHANGED"

    // Bluetooth -> UI / MiLink / Xiaomi BT
    const val PODS_CONNECTED = "${PREFIX}PODS_CONNECTED"
    const val PODS_DISCONNECTED = "${PREFIX}PODS_DISCONNECTED"
    const val STATE_CHANGED = "${PREFIX}STATE_CHANGED"
    const val BATTERY_CHANGED = "${PREFIX}BATTERY_CHANGED"
    const val SPATIAL_CHANGED = "${PREFIX}SPATIAL_CHANGED"
    const val EQ_CHANGED = "${PREFIX}EQ_CHANGED"
    const val DUAL_DEVICE_CHANGED = "${PREFIX}DUAL_DEVICE_CHANGED"
    const val GESTURE_REPORT = "${PREFIX}GESTURE_REPORT"
    const val FIND_STATE_CHANGED = "${PREFIX}FIND_STATE_CHANGED"

    // Bluetooth -> Xiaomi BT notifications & islands
    const val SEND_ISLAND = "${PREFIX}SEND_ISLAND"
    const val UPDATE_NOTIFICATION = "${PREFIX}UPDATE_NOTIFICATION"
    const val CANCEL_NOTIFICATION = "${PREFIX}CANCEL_NOTIFICATION"

    // UI popup action
    const val SHOW_POPUP = "${PREFIX}SHOW_POPUP"
    const val EXTRA_RESULT_RECEIVER = "result_receiver"
}
