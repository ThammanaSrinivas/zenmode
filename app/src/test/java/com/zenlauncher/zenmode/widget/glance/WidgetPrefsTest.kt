package com.zenlauncher.zenmode.widget.glance

import android.content.Context
import android.content.SharedPreferences
import com.zenlauncher.zenmode.widget.art.Backdrop
import org.junit.Assert.assertEquals
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

/** Settings → Widgets → Style sets every widget; a long press on one still gives it its own. */
class WidgetPrefsTest {

    private val context = mock<Context>()
    private val prefs = mock<SharedPreferences>()
    private val editor = mock<SharedPreferences.Editor>()

    init {
        whenever(context.getSharedPreferences(any(), any())).thenReturn(prefs)
        whenever(prefs.edit()).thenReturn(editor)
        whenever(editor.putString(any(), anyOrNull())).thenReturn(editor)
        whenever(editor.remove(any())).thenReturn(editor)
    }

    private fun stored(widget: String?, style: String?) {
        whenever(prefs.getString(eq(ZenWidgets.backdropKey(7)), anyOrNull())).thenReturn(widget)
        whenever(prefs.getString(eq("widget_style_all"), anyOrNull())).thenReturn(style)
    }

    @Test
    fun `a widget with no choice of its own follows the style`() {
        stored(widget = null, style = "GLASS")
        assertEquals(Backdrop.GLASS, WidgetPrefs.backdrop(context, 7))
    }

    @Test
    fun `a widget's own choice wins over the style`() {
        stored(widget = "PLAIN", style = "GLASS")
        assertEquals(Backdrop.PLAIN, WidgetPrefs.backdrop(context, 7))
    }

    @Test
    fun `with nothing chosen anywhere every widget is light`() {
        stored(widget = null, style = null)
        assertEquals(Backdrop.LIGHT, WidgetPrefs.backdrop(context, 7))
        assertEquals(Backdrop.LIGHT, WidgetPrefs.style(context))
    }

    @Test
    fun `setting the style clears every widget's own choice and nothing else`() {
        whenever(prefs.all).thenReturn(mapOf(ZenWidgets.backdropKey(3) to "PLAIN", ZenWidgets.backdropKey(9) to "LIGHT", "promise_hours" to 4))
        WidgetPrefs.setStyle(context, Backdrop.GLASS)
        verify(editor).putString("widget_style_all", "GLASS")
        verify(editor).remove(ZenWidgets.backdropKey(3))
        verify(editor).remove(ZenWidgets.backdropKey(9))
        verify(editor, never()).remove("promise_hours")
    }
}
