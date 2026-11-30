package com.miorix.app.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object Bench {
    val Bg = Color(0xFF0B0D0E)
    val Panel = Color(0xFF121516)
    val Raised = Color(0xFF191D1F)
    val Line = Color(0xFF2B3134)
    val Ink = Color(0xFFEDE7DD)
    val Muted = Color(0xFF8A8F8C)
    val Ember = Color(0xFFFF6B35)
    val Acid = Color(0xFFC8FF5A)
    val Danger = Color(0xFFFF5B5B)
}

object Space {
    val XS = 4.dp
    val SM = 8.dp
    val MD = 16.dp
    val LG = 20.dp
    val XL = 28.dp
}

val BenchLabel = TextStyle(
    fontSize = 11.sp,
    fontWeight = FontWeight.SemiBold,
    letterSpacing = 1.6.sp,
    color = Bench.Muted
)

val BenchTitle = TextStyle(
    fontSize = 22.sp,
    fontWeight = FontWeight.Bold,
    letterSpacing = 0.4.sp,
    color = Bench.Ink
)

val BenchBody = TextStyle(
    fontSize = 14.sp,
    fontWeight = FontWeight.Normal,
    color = Bench.Ink
)

val BenchSmall = TextStyle(
    fontSize = 12.sp,
    fontWeight = FontWeight.Normal,
    color = Bench.Muted
)

val BenchNumber = TextStyle(
    fontSize = 13.sp,
    fontWeight = FontWeight.Bold,
    letterSpacing = 0.8.sp,
    color = Bench.Ember
)
