package com.miorix.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.miorix.app.Screen

@Composable
fun BenchTopBar(title: String, onBack: (() -> Unit)? = null) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Bench.Panel)
            .padding(horizontal = Space.LG, vertical = Space.MD),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(10.dp).background(Bench.Ember))
        Spacer(Modifier.width(Space.SM))
        Column(Modifier.weight(1f)) {
            Text("MIORIX / ${title.uppercase()}", style = BenchLabel)
            Text(title, style = BenchTitle)
        }
        if (onBack != null) {
            BenchButton("BACK", onBack, primary = false)
        }
    }
}

@Composable
fun BenchNav(current: Screen, onSelect: (Screen) -> Unit) {
    Row(Modifier.fillMaxWidth().background(Bench.Panel).border(1.dp, Bench.Line)) {
        listOf(
            "SEARCH" to Screen.SEARCH,
            "LIBRARY" to Screen.LIBRARY,
            "SETTINGS" to Screen.SETTINGS
        ).forEach { (label, screen) ->
            val active = current == screen
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable { onSelect(screen) }
                    .background(if (active) Bench.Raised else Color.Transparent)
                    .padding(vertical = Space.MD),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    Modifier
                        .width(28.dp)
                        .height(2.dp)
                        .background(if (active) Bench.Ember else Color.Transparent)
                )
                Spacer(Modifier.height(Space.XS))
                Text(
                    label,
                    style = BenchLabel.copy(color = if (active) Bench.Ember else Bench.Muted)
                )
            }
        }
    }
}

@Composable
fun BenchCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val clickable = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .background(Bench.Raised)
            .border(1.dp, Bench.Line, RoundedCornerShape(4.dp))
            .then(clickable)
            .padding(Space.MD),
        content = content
    )
}

@Composable
fun BenchButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    primary: Boolean = true,
    danger: Boolean = false
) {
    val container = when {
        danger -> Bench.Danger
        primary -> Bench.Ember
        else -> Bench.Raised
    }
    val ink = if (primary || danger) Bench.Bg else Bench.Ink
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
        shape = RoundedCornerShape(2.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = container,
            contentColor = ink,
            disabledContainerColor = Bench.Panel,
            disabledContentColor = Bench.Muted
        )
    ) {
        Text(text, style = BenchLabel.copy(color = ink))
    }
}

@Composable
fun BenchField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    maxLines: Int = 1
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, style = BenchSmall) },
        modifier = modifier,
        singleLine = singleLine,
        maxLines = maxLines,
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = Bench.Ink,
            unfocusedTextColor = Bench.Ink,
            focusedBorderColor = Bench.Ember,
            unfocusedBorderColor = Bench.Line,
            focusedLabelColor = Bench.Ember,
            unfocusedLabelColor = Bench.Muted,
            cursorColor = Bench.Ember
        )
    )
}

@Composable
fun BenchToggle(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Bench.Bg,
                checkedTrackColor = Bench.Ember,
                uncheckedThumbColor = Bench.Muted,
                uncheckedTrackColor = Bench.Panel
            )
        )
        Spacer(Modifier.width(Space.SM))
        Text(label, style = BenchBody)
    }
}

@Composable
fun BenchMeter(progress: Int, modifier: Modifier = Modifier) {
    LinearProgressIndicator(
        progress = { progress.coerceIn(0, 100) / 100f },
        modifier = modifier,
        color = Bench.Ember,
        trackColor = Bench.Line
    )
}

@Composable
fun SectionLabel(text: String) {
    Text(text.uppercase(), style = BenchLabel, modifier = Modifier.padding(vertical = Space.SM))
}
