package com.notimirror.app.model

enum class ConnectionStatus {
    DISCONNECTED,
    LISTENING,
    CONNECTING,
    CONNECTED
}

data class ConnectionInfo(
    val status: ConnectionStatus = ConnectionStatus.DISCONNECTED,
    val connectedDeviceName: String? = null,
    val connectedDeviceAddress: String? = null,
    val errorMessage: String? = null
)

