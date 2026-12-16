package app.nova.core.design

import androidx.compose.ui.unit.dp

/** Shared measurements. Screens use these instead of their own numbers. */
object Space {
    val xs = 4.dp
    val s = 8.dp
    val m = 12.dp
    val l = 16.dp
    val xl = 24.dp
}

object Radius {
    val small = 12.dp
    val medium = 18.dp
    val large = 24.dp
}

object IconSize {
    val inline = 20.dp
    val tile = 44.dp
    val category = 52.dp
}

/** Widest a single column of content may grow on large screens. */
val MaxContentWidth = 720.dp
