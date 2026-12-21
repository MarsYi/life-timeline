package com.chenghuang.ui.components

import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import com.chenghuang.ui.theme.LtAccent
import com.chenghuang.ui.theme.LtInk
import com.chenghuang.ui.theme.LtMuted
import com.chenghuang.ui.theme.LtSurface
import com.chenghuang.util.parseDate
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LtDatePickerDialog(
    initialDate: String?,
    onDismiss: () -> Unit,
    onSelected: (String) -> Unit,
) {
    val initialMillis = remember(initialDate) {
        (parseDate(initialDate) ?: LocalDate.now())
            .atStartOfDay(ZoneOffset.UTC)
            .toInstant()
            .toEpochMilli()
    }
    val state = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
    DatePickerDialog(
        onDismissRequest = onDismiss,
        colors = DatePickerDefaults.colors(containerColor = LtSurface),
        confirmButton = {
            TextButton(onClick = {
                val millis = state.selectedDateMillis
                if (millis != null) {
                    onSelected(Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate().toString())
                }
                onDismiss()
            }) { Text("确定", color = LtAccent) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消", color = LtMuted) }
        },
    ) {
        DatePicker(
            state = state,
            colors = DatePickerDefaults.colors(
                containerColor = LtSurface,
                titleContentColor = LtInk,
                headlineContentColor = LtInk,
                weekdayContentColor = LtMuted,
                subheadContentColor = LtMuted,
                navigationContentColor = LtInk,
                yearContentColor = LtInk,
                currentYearContentColor = LtAccent,
                selectedYearContentColor = Color.White,
                selectedYearContainerColor = LtAccent,
                dayContentColor = LtInk,
                selectedDayContentColor = Color.White,
                selectedDayContainerColor = LtAccent,
                todayContentColor = LtAccent,
                todayDateBorderColor = LtAccent,
            ),
        )
    }
}
