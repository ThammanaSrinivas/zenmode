package com.zenlauncher.zenmode.ui.screens

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import com.zenlauncher.zenmode.ui.components.ZenButton
import com.zenlauncher.zenmode.ui.components.ZenRowDivider
import com.zenlauncher.zenmode.ui.components.ZenSettingsGroup
import com.zenlauncher.zenmode.ui.components.ZenSettingsRow
import com.zenlauncher.zenmode.ui.components.isSettingsSearching
import com.zenlauncher.zenmode.ui.components.settingsRowVisible
import com.zenlauncher.zenmode.ui.theme.Geist
import com.zenlauncher.zenmode.ui.theme.ZenTheme
import com.zenlauncher.zenmode.ui.theme.rdp
import com.zenlauncher.zenmode.ui.theme.rsp
import com.zenlauncher.zenmode.widget.glance.WidgetFamily
import com.zenlauncher.zenmode.widget.glance.WidgetGalleryActivity
import com.zenlauncher.zenmode.widget.glance.WidgetShowcase
import com.zenlauncher.zenmode.widget.glance.WidgetStylePicker
import com.zenlauncher.zenmode.widget.glance.pinWidget
import com.zenlauncher.zenmode.widget.glance.rememberCanPinWidgets
import com.zenlauncher.zenmode.widget.glance.rememberPlacedWidgets
import com.zenlauncher.zenmode.widget.glance.rememberWidgetStyle
import kotlinx.coroutines.launch

/**
 * Settings → Widgets: how they look with today's numbers and, until one is placed, how one gets
 * onto a home screen (with an Add when the home screen takes it from here); the style every
 * widget follows; and the way to all seven.
 */
@Composable
internal fun WidgetsSettingsGroup() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val style = rememberWidgetStyle()
    val canPin = rememberCanPinWidgets()
    val placed = rememberPlacedWidgets()

    val trailing = when {
        placed == null -> null
        placed > 0 -> "$placed on home"
        else -> "New"
    }
    ZenSettingsGroup(label = "Widgets", trailingLabel = trailing) {
        // Search lists settings, so the showcase steps aside like the cards above it.
        if (!isSettingsSearching()) {
            Column(Modifier.fillMaxWidth().padding(16.rdp), verticalArrangement = Arrangement.spacedBy(16.rdp)) {
                WidgetShowcase(style.current, howTo = placed == 0)
                if (canPin && placed == 0) {
                    ZenButton(
                        text = "Add Zeno to home screen",
                        onClick = { scope.launch { pinWidget(context, WidgetFamily.zeno) } },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
            ZenRowDivider()
        }
        if (settingsRowVisible("Widget style", "Light glass plain backdrop")) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 16.rdp, vertical = 14.rdp),
                verticalArrangement = Arrangement.spacedBy(12.rdp)
            ) {
                Text(
                    "Widget style",
                    fontFamily = Geist,
                    fontWeight = FontWeight.Medium,
                    fontSize = 16.rsp,
                    lineHeight = 22.rsp,
                    color = ZenTheme.colors.textPrimary
                )
                WidgetStylePicker(style)
            }
            ZenRowDivider()
        }
        ZenSettingsRow(
            title = "All widgets",
            subtitle = "Your week on any home screen. Seven to choose from.",
            onClick = { context.startActivity(Intent(context, WidgetGalleryActivity::class.java)) }
        )
    }
}
