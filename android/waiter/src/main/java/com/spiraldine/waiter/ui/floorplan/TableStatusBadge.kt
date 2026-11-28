package com.spiraldine.waiter.ui.floorplan

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spiraldine.waiter.data.model.TableStatus
import com.spiraldine.waiter.data.model.TableSubStatus
import com.spiraldine.waiter.ui.theme.ErrorRed
import com.spiraldine.waiter.ui.theme.ErrorRedLight
import com.spiraldine.waiter.ui.theme.InfoBlue
import com.spiraldine.waiter.ui.theme.InfoBlueLight
import com.spiraldine.waiter.ui.theme.SuccessGreen
import com.spiraldine.waiter.ui.theme.SuccessGreenLight
import com.spiraldine.waiter.ui.theme.WarningAmber
import com.spiraldine.waiter.ui.theme.WarningAmberLight

// Additional semantic palette for Reserved and Unknown statuses
private val ReservedPurple = Color(0xFF7C3AED)
private val ReservedPurpleLight = Color(0xFFEDE9FE)
private val UnknownSlate = Color(0xFF475569)
private val UnknownSlateLight = Color(0xFFF1F5F9)

/**
 * Reusable visual badge rendering table dining status with accessibility support.
 *
 * Invariant: Never converts UNKNOWN, null, or corrupted statuses to AVAILABLE.
 */
@Composable
fun TableStatusBadge(
    status: TableStatus,
    subStatus: TableSubStatus = TableSubStatus.NONE,
    modifier: Modifier = Modifier
) {
    val (bgColor, textColor, dotColor, label) = when (status) {
        TableStatus.AVAILABLE -> Quadruple(
            SuccessGreenLight,
            SuccessGreen,
            SuccessGreen,
            "Available"
        )
        TableStatus.OCCUPIED -> {
            val subLabel = when (subStatus) {
                TableSubStatus.SEATED -> "Occupied • Seated"
                TableSubStatus.BROWSING -> "Occupied • Browsing"
                TableSubStatus.ORDERED -> "Occupied • Ordered"
                TableSubStatus.DINING -> "Occupied • Dining"
                TableSubStatus.BILL_REQUESTED -> "Occupied • Bill Req"
                TableSubStatus.NONE -> "Occupied"
            }
            Quadruple(InfoBlueLight, InfoBlue, InfoBlue, subLabel)
        }
        TableStatus.CLEANING -> Quadruple(
            WarningAmberLight,
            WarningAmber,
            WarningAmber,
            "Cleaning"
        )
        TableStatus.RESERVED -> Quadruple(
            ReservedPurpleLight,
            ReservedPurple,
            ReservedPurple,
            "Reserved"
        )
        TableStatus.DISABLED -> Quadruple(
            ErrorRedLight,
            ErrorRed,
            ErrorRed,
            "Disabled"
        )
        TableStatus.UNKNOWN -> Quadruple(
            UnknownSlateLight,
            UnknownSlate,
            UnknownSlate,
            "Unknown"
        )
    }

    val accessibilityDescription = "Table status: $label"

    Row(
        modifier = modifier
            .background(color = bgColor, shape = RoundedCornerShape(12.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .semantics { contentDescription = accessibilityDescription },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .background(color = dotColor, shape = CircleShape)
        )
        Spacer(modifier = Modifier.width(5.dp))
        Text(
            text = label,
            color = textColor,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            style = MaterialTheme.typography.labelSmall
        )
    }
}

private data class Quadruple<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
