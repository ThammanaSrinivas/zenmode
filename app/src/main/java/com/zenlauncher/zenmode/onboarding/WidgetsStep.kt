package com.zenlauncher.zenmode.onboarding

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import com.zenlauncher.zenmode.AppConstants.PRODUCT_NAME
import com.zenlauncher.zenmode.ui.components.staggeredEntrance
import com.zenlauncher.zenmode.ui.theme.Geist
import com.zenlauncher.zenmode.ui.theme.ZenTheme
import com.zenlauncher.zenmode.ui.theme.rdp
import com.zenlauncher.zenmode.ui.theme.rsp
import com.zenlauncher.zenmode.widget.glance.WidgetFamily
import com.zenlauncher.zenmode.widget.glance.WidgetPrefs
import com.zenlauncher.zenmode.widget.glance.WidgetShowcase
import com.zenlauncher.zenmode.widget.glance.pinWidget
import com.zenlauncher.zenmode.widget.glance.rememberCanPinWidgets
import com.zenlauncher.zenmode.widget.glance.rememberPlacedWidgets
import kotlinx.coroutines.launch

/**
 * 08 · Widgets, for anyone keeping their own home screen for now: how the widgets look, the
 * three moves that place one, and an Add that asks the home screen to do it for them. Optional;
 * onboarding is already saved, so there's no going back, and either button (or back) finishes.
 */
@Composable
internal fun WidgetsStep(progress: StepProgress, onDone: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val canPin = rememberCanPinWidgets()
    val added = (rememberPlacedWidgets() ?: 0) > 0
    val style = remember { WidgetPrefs.style(context) }

    OnboardingPage(
        topBar = {
            progress.TopBar(onBack = null, trailing = { OnboardingChip(text = if (added) "Added" else "Optional") })
        },
        bottomBar = {
            if (canPin && !added) {
                OnboardingButton(
                    text = "Add Zeno to home screen",
                    onClick = { scope.launch { pinWidget(context, WidgetFamily.zeno) } },
                    style = OnboardingButtonStyle.Brand
                )
                OnboardingTextButton(text = "Not now", onClick = onDone)
            } else {
                OnboardingButton(text = "Done", onClick = onDone, style = OnboardingButtonStyle.Brand)
                if (added) {
                    Text(
                        text = "On your home screen. Long-press it to change its look.",
                        fontFamily = Geist,
                        fontSize = 12.rsp,
                        color = ZenTheme.colors.textTertiary,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = OnboardingMargin)
        ) {
            Spacer(Modifier.height(20.rdp))
            OnboardingEyebrow("Widgets", modifier = Modifier.staggeredEntrance(0))
            Spacer(Modifier.height(10.rdp))
            OnboardingHeadline("Your week, at a glance.", modifier = Modifier.staggeredEntrance(1))
            Spacer(Modifier.height(12.rdp))
            OnboardingBody(
                "Keeping your own home screen for now? Bring $PRODUCT_NAME onto it. " +
                    "Widgets follow your day and turn gold when you win the week.",
                modifier = Modifier.staggeredEntrance(2)
            )
            Spacer(Modifier.height(18.rdp))
            WidgetShowcase(style, Modifier.staggeredEntrance(3), demo = true, compact = true)
            Spacer(Modifier.height(16.rdp))
        }
    }
}
