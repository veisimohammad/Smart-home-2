package com.example.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.Blinds
import androidx.compose.material.icons.rounded.ElectricalServices
import androidx.compose.material.icons.rounded.Flare
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.ModeFanOff
import androidx.compose.material.icons.rounded.Park
import androidx.compose.material.icons.rounded.Power
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material.icons.rounded.Whatshot
import androidx.compose.material.icons.rounded.WindPower
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.domain.model.RelayIconType

object RelayIconMapper {
    fun iconFor(type: RelayIconType, isOn: Boolean): ImageVector = when (type) {
        RelayIconType.LIGHT -> Icons.Rounded.Lightbulb
        RelayIconType.CHANDELIER -> Icons.Rounded.Flare
        RelayIconType.FAN -> if (isOn) Icons.Rounded.WindPower else Icons.Rounded.ModeFanOff
        RelayIconType.AIR_CONDITIONER -> Icons.Rounded.AcUnit
        RelayIconType.HEATER -> Icons.Rounded.Whatshot
        RelayIconType.OUTLET -> Icons.Rounded.ElectricalServices
        RelayIconType.CURTAIN -> Icons.Rounded.Blinds
        RelayIconType.PUMP -> Icons.Rounded.WaterDrop
        RelayIconType.GARDEN -> Icons.Rounded.Park
        RelayIconType.TV -> Icons.Rounded.Tv
        RelayIconType.SPOTLIGHT -> Icons.Rounded.Power
        RelayIconType.LOCK -> Icons.Rounded.Lock
    }
}
