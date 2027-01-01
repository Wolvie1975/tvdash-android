package io.github.wolvie1975.tvdash.dream

import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import io.github.wolvie1975.tvdash.R

/** Both fonts are variable, so each weight has to be asked for by name to be drawn. */
@OptIn(ExperimentalTextApi::class)
private fun family(resId: Int, vararg weights: Int) = FontFamily(
    weights.map { w ->
        Font(resId, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
    }
)

internal object DreamType {
    val Metro = family(R.font.open_sans, 300, 400)
    val Outfit = family(R.font.outfit, 300, 400, 500)
}

/** These screens are fitted to the glass, so their text doesn't grow with Android's font size. */
@Composable
internal fun fixedSp(dp: Float): TextUnit = with(LocalDensity.current) { dp.dp.toSp() }

@Composable
internal fun DreamText(
    text: String,
    size: Float,
    color: Color,
    modifier: Modifier = Modifier,
    weight: Int = 400,
    family: FontFamily = DreamType.Outfit
) {
    BasicText(
        text,
        modifier,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        style = TextStyle(
            color = color,
            fontSize = fixedSp(size),
            fontFamily = family,
            fontWeight = FontWeight(weight)
        )
    )
}
