package com.zenlauncher.zenmode.widget.glance

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zenlauncher.zenmode.ui.theme.ClashDisplay
import com.zenlauncher.zenmode.ui.theme.Geist
import com.zenlauncher.zenmode.ui.theme.WidgetStyleColors
import com.zenlauncher.zenmode.ui.theme.ZenTheme
import kotlinx.coroutines.launch

/**
 * Settings → Widgets: the family, each drawn live with today's numbers, with an Add button that
 * asks the home screen to place it ([pinWidget]). When the home screen can't take a pinned
 * widget (ZenMode OS itself is the home app, for one), it shows how to add one by hand.
 * Style sets the backdrop of every widget at once; a long press on one still gives it its own.
 */
class WidgetGalleryActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { ZenTheme { Gallery(onBack = ::finish) } }
    }
}

private val placedTiles by lazy { WidgetFamily.all.map { it.placed } }

@Composable
private fun Gallery(onBack: () -> Unit) {
    val colors = ZenTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val canPin = rememberCanPinWidgets()
    val style = rememberWidgetStyle()
    val faces = rememberWidgetFaces(placedTiles, style.current)
    Column(
        Modifier.fillMaxSize().background(colors.bgPrimary).systemBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            "‹ Settings",
            Modifier.clickable(role = Role.Button, onClick = onBack).padding(vertical = 12.dp),
            style = TextStyle(fontFamily = Geist, fontSize = 15.sp, color = colors.textBrand)
        )
        Text("Widgets", style = TextStyle(fontFamily = ClashDisplay, fontSize = 32.sp, lineHeight = 38.sp, color = colors.textPrimary))
        Text(
            if (canPin) "Your week on any home screen. They change with the week, and turn gold when you win it."
            else "Widgets live on other home screens. This is how to put one there.",
            style = TextStyle(fontFamily = Geist, fontSize = 15.sp, lineHeight = 22.sp, color = colors.textSecondary)
        )
        if (!canPin) WidgetShowcase(style.current)
        StyleCard(style)
        WidgetFamily.all.forEach { entry ->
            val tile = entry.placed
            Column(
                Modifier.fillMaxWidth()
                    .border(1.dp, colors.borderSubtle, RoundedCornerShape(24.dp))
                    .background(colors.surfaceElevated, RoundedCornerShape(24.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    Modifier.fillMaxWidth().height((tile.h * 0.8f + 24f).dp).background(Brush.linearGradient(WidgetStyleColors.wallpaper), RoundedCornerShape(16.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    faces[tile]?.let { Image(it, null, Modifier.size((tile.w * 0.8f).dp, (tile.h * 0.8f).dp)) }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(context.getString(entry.nameRes), style = TextStyle(fontFamily = Geist, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = colors.textPrimary))
                            Text(entry.cells, style = ZenTheme.typography.monoLabel.copy(color = colors.textSecondary))
                        }
                        Text(context.getString(entry.descriptionRes), style = TextStyle(fontFamily = Geist, fontSize = 14.sp, lineHeight = 20.sp, color = colors.textSecondary))
                    }
                    if (canPin) {
                        Text(
                            "Add",
                            Modifier.padding(start = 12.dp)
                                .background(colors.actionPrimary, RoundedCornerShape(999.dp))
                                .clickable(role = Role.Button) { scope.launch { pinWidget(context, entry) } }
                                .padding(horizontal = 20.dp, vertical = 12.dp),
                            style = TextStyle(fontFamily = Geist, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = colors.actionPrimaryText)
                        )
                    }
                }
            }
        }
    }
}

/** Style: one backdrop for every widget, the ones already on a home screen included. */
@Composable
private fun StyleCard(style: WidgetStyleState) {
    val colors = ZenTheme.colors
    Column(
        Modifier.fillMaxWidth()
            .border(1.dp, colors.borderSubtle, RoundedCornerShape(24.dp))
            .background(colors.surfaceElevated, RoundedCornerShape(24.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Style", style = TextStyle(fontFamily = Geist, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = colors.textPrimary))
        WidgetStylePicker(style)
    }
}
