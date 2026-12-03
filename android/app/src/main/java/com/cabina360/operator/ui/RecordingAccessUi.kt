package com.cabina360.operator.ui

import androidx.compose.runtime.Composable
import com.cabina360.operator.data.security.RecordingAccess
import com.cabina360.operator.data.security.RecordingStatus

@Composable
internal fun RecordingStatus.message(): String? = when (access) {
    RecordingAccess.AVAILABLE -> if (trialLimit > 0) {
        tr(
            "Plan de prueba · $trialUsed de $trialLimit videos usados · Con marca de agua",
            "Trial plan · $trialUsed of $trialLimit videos used · Watermarked",
        )
    } else null
    RecordingAccess.PLAN_INACTIVE -> tr("Necesitas un plan activo para grabar.", "Recording requires an active plan.")
    RecordingAccess.PLAN_EXPIRED -> tr("Tu plan venció. Activa un plan para grabar.", "Your plan expired. Activate a plan to record.")
    RecordingAccess.VERIFY_PLAN -> tr("Conéctate para verificar tu plan.", "Connect to verify your plan.")
    RecordingAccess.TRIAL_EXHAUSTED -> tr(
        "Usaste los $trialLimit videos de prueba. Activa un plan para seguir grabando.",
        "You used all $trialLimit trial videos. Activate a plan to keep recording.",
    )
    RecordingAccess.TRIAL_ON_ANOTHER_DEVICE -> tr(
        "Los cupos de prueba disponibles están reservados en otro dispositivo.",
        "The available trial slots are reserved on another device.",
    )
}
