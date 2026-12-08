package dev.namdev.hmimode.vehicle

import dev.namdev.hmimode.statechart.Configuration

/** What the HMI should show, read from the chart's active states. The UI renders this and nothing else. */
data class HmiView(
    val poweredOn: Boolean = false,
    /** [HmiState.Parked], [HmiState.Idling] or [HmiState.Moving]; null while off. */
    val driving: HmiState? = null,
    /** The open app, or null while the camera is up or the HMI is off. */
    val app: App? = null,
    val camera: CameraMode = CameraMode.Hidden,
    val valet: Boolean = false,
    val pinLockout: Boolean = false,
) {
    enum class CameraMode { Hidden, Live, Hold }

    /** Video, keyboards and long lists are blocked while moving. */
    val uxRestricted: Boolean get() = driving == HmiState.Moving

    companion object {
        fun from(configuration: Configuration<HmiState>): HmiView {
            if (HmiState.On !in configuration) return HmiView()
            return HmiView(
                poweredOn = true,
                driving = listOf(HmiState.Parked, HmiState.Idling, HmiState.Moving).firstOrNull { it in configuration },
                app = App.entries.firstOrNull { it.state in configuration },
                camera = when {
                    HmiState.CameraLive in configuration -> CameraMode.Live
                    HmiState.CameraHold in configuration -> CameraMode.Hold
                    else -> CameraMode.Hidden
                },
                valet = HmiState.Valet in configuration,
                pinLockout = HmiState.PinLockout in configuration,
            )
        }
    }
}
