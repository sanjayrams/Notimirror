package com.notimirror.app.model

enum class DeviceRole {
    UNSET,
    SENDER,   // Main Phone in Pocket
    RECEIVER, // Bike Mounted Cockpit (2-phone mode)
    SOLO      // Single Phone Cockpit (no second phone needed)
}

