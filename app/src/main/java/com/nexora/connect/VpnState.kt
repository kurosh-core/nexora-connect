package com.nexora.connect

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

enum class VpnStatus { DISCONNECTED, CONNECTING, CONNECTED, RECONNECTING, DISCONNECTING, ERROR }

data class VpnUiState(
    val status: VpnStatus = VpnStatus.DISCONNECTED,
    val profileId: String = "",
    val profileName: String = "",
    val errorKey: String = "",
    val errorDetail: String = "",
    val connectedAt: Long = 0L,
    val downBytes: Long = 0L,
    val upBytes: Long = 0L,
    val downBps: Long = 0L,
    val upBps: Long = 0L,
    val pingMs: Int = -1,
    val pingMinMs: Int = -1,
    val pingMaxMs: Int = -1,
    val pingLossPct: Int = 0
)

object VpnState {
    private val mutable = MutableStateFlow(VpnUiState())
    val flow: StateFlow<VpnUiState> = mutable

    fun update(f: (VpnUiState) -> VpnUiState) {
        mutable.update(f)
    }
}

object AppVisibility {
    @Volatile
    var visible: Boolean = false
}
