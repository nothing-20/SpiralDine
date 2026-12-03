package com.spiraldine.waiter.ui.floorplan

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spiraldine.waiter.ui.theme.TextMuted
import com.spiraldine.waiter.ui.theme.TextPrimary
import com.spiraldine.waiter.ui.theme.WaiterTeal

const val ALL_SECTIONS = "All Sections"

/**
 * Section navigation tabs allowing staff to filter the floor plan by dining area/section.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FloorSectionTabs(
    sections: List<String>,
    selectedSection: String,
    onSectionSelected: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    // Always ensure "All Sections" is the first tab
    val allTabs = buildList {
        add(ALL_SECTIONS)
        addAll(sections.filter { !it.equals(ALL_SECTIONS, ignoreCase = true) })
    }

    FlowRow(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        allTabs.forEach { section ->
            val isSelected = section.equals(selectedSection, ignoreCase = true)
            val accessibilityDesc = "Section $section" + if (isSelected) ", selected" else ""

            FilterChip(
                selected = isSelected,
                onClick = { onSectionSelected(section) },
                label = {
                    Text(
                        text = section,
                        fontSize = 12.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                    )
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = WaiterTeal.copy(alpha = 0.15f),
                    selectedLabelColor = WaiterTeal,
                    containerColor = MaterialTheme.colorScheme.surface,
                    labelColor = TextPrimary
                ),
                border = FilterChipDefaults.filterChipBorder(
                    enabled = true,
                    selected = isSelected,
                    borderColor = if (isSelected) WaiterTeal else TextMuted.copy(alpha = 0.3f),
                    selectedBorderColor = WaiterTeal
                ),
                modifier = Modifier.semantics {
                    contentDescription = accessibilityDesc
                }
            )
        }
    }
}
