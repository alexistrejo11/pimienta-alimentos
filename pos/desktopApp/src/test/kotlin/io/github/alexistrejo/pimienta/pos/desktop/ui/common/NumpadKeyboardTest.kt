package io.github.alexistrejo.pimienta.pos.desktop.ui.common

import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import io.github.alexistrejo.pimienta.pos.desktop.hardware.DesktopHidBarcodeScanner
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.awt.event.KeyEvent as AwtKeyEvent

class NumpadKeyboardTest {
    private val base = Any()
    private val dialog = Any()
    private val router = NumpadKeyboardRouter().apply { baseLayer = base }
    private val scanner = DesktopHidBarcodeScanner()
    private var now = 1_000L
    private var submitted = 0

    private fun target(layer: Any = base, decimal: Boolean = true, value: String = "") = NumpadTarget(layer).apply {
        this.decimal = decimal
        this.value = value
        onSubmit = { submitted++ }
        router.register(this)
    }

    @OptIn(InternalComposeUiApi::class)
    private fun event(code: Int, char: Char = AwtKeyEvent.CHAR_UNDEFINED, ctrl: Boolean = false): KeyEvent =
        KeyEvent(Key(code), KeyEventType.KeyDown, char.code, isCtrlPressed = ctrl)

    private fun press(code: Int, char: Char = AwtKeyEvent.CHAR_UNDEFINED, gap: Long = 300): Boolean {
        now += gap
        return router.dispatch(scanner, event(code, char), now)
    }

    private fun type(text: String, gap: Long = 300) = text.forEach { char ->
        val code = when (char) {
            '.' -> AwtKeyEvent.VK_PERIOD
            ',' -> AwtKeyEvent.VK_COMMA
            else -> AwtKeyEvent.getExtendedKeyCodeForChar(char.code)
        }
        press(code, char, gap)
    }

    private fun enter(gap: Long = 300) = press(AwtKeyEvent.VK_ENTER, '\n', gap)

    @Test
    fun digitsDecimalsAndDeletionFollowNumpadRules() {
        val pad = target()
        type("12,345")
        assertEquals("12.34", pad.value)
        press(AwtKeyEvent.VK_BACK_SPACE, '\b')
        assertEquals("12.3", pad.value)
        press(AwtKeyEvent.VK_DELETE, '\u007f')
        assertEquals("", pad.value)
        press(AwtKeyEvent.VK_NUMPAD7, '7')
        press(AwtKeyEvent.VK_DECIMAL, '.')
        press(AwtKeyEvent.VK_NUMPAD5, '5')
        assertEquals("7.5", pad.value)
        assertEquals("20", applyNumpadKey("20.00", NUMPAD_BACKSPACE, true))
    }

    @Test
    fun integerPadsIgnoreDecimalsAndShortcuts() {
        val pad = target(decimal = false)
        type("1.2")
        assertFalse(router.dispatch(scanner, event(AwtKeyEvent.VK_3, '3', ctrl = true), now + 300))
        assertFalse(press(AwtKeyEvent.VK_A, 'a'))
        assertEquals("12", pad.value)
    }

    @Test
    fun enterSubmitsOnlyWithAValueAndAnAction() {
        val pad = target()
        enter()
        assertEquals(0, submitted)
        type("5")
        assertTrue(enter())
        assertEquals(1, submitted)
        pad.onSubmit = null
        assertFalse(enter())
    }

    @Test
    fun dialogsWinOverTheScreenBehindThem() {
        val front = target(dialog)
        val back = target(base)
        type("4")
        assertEquals("4", front.value)
        assertEquals("", back.value)
        front.blocked = true
        type("6")
        assertEquals("", back.value)
        router.unregister(front)
        type("6")
        assertEquals("6", back.value)
    }

    @Test
    fun focusedTextFieldKeepsItsKeysOnTheSameLayer() {
        val pad = target(dialog)
        router.setFieldFocused("behind", base, true)
        type("1")
        router.setFieldFocused("inside", dialog, true)
        type("2")
        assertFalse(enter())
        router.setFieldFocused("inside", dialog, false)
        type("3")
        assertEquals("13", pad.value)
        assertEquals(0, submitted)
    }

    @Test
    fun barcodeScanIsUndoneAndDoesNotSubmit() {
        runBlocking { scanner.start() }
        val pad = target(value = "50")
        type("7501055300075", gap = 10)
        assertTrue(enter(gap = 10))
        assertEquals("50", pad.value)
        assertEquals(0, submitted)
        type("0")
        assertEquals("500", pad.value)
    }
}
