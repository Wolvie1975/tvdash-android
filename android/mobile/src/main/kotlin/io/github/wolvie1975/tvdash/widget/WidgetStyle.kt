package io.github.wolvie1975.tvdash.widget

import androidx.annotation.LayoutRes
import io.github.wolvie1975.tvdash.R

/** The looks besides the tiles. Each has its own entry in Android's widget picker. */
internal enum class WidgetStyle(
    @param:LayoutRes val layout: Int,
    /** From which height (dp) the widget shows what. The launcher picks the biggest that fits. */
    val sizes: List<WidgetSize>
) {
    FLOATING(
        R.layout.widget_floating,
        listOf(WidgetSize(1), WidgetSize(380, counts = true), WidgetSize(500, counts = true, apps = true))
    ),
    MATERIAL(
        R.layout.widget_material,
        listOf(WidgetSize(1), WidgetSize(450, counts = true), WidgetSize(560, counts = true, apps = true))
    ),
    GLASS(
        R.layout.widget_glass,
        listOf(
            WidgetSize(1),
            WidgetSize(410, alarm = true),
            WidgetSize(490, alarm = true, counts = true),
            WidgetSize(590, alarm = true, counts = true, apps = true)
        )
    )
}

/** [alarm] only matters to the glass widget, where the alarm is a line in the list. */
internal data class WidgetSize(
    val minHeightDp: Int,
    val alarm: Boolean = false,
    val counts: Boolean = false,
    val apps: Boolean = false
)

class FloatingWidgetProvider : TvdashWidgetProvider() {
    internal override val style get() = WidgetStyle.FLOATING
}

class MaterialWidgetProvider : TvdashWidgetProvider() {
    internal override val style get() = WidgetStyle.MATERIAL
}

class GlassWidgetProvider : TvdashWidgetProvider() {
    internal override val style get() = WidgetStyle.GLASS
}
