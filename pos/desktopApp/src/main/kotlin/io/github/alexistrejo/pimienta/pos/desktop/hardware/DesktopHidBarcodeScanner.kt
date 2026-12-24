package io.github.alexistrejo.pimienta.pos.desktop.hardware

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import io.github.alexistrejo.pimienta.pos.hardware.BarcodeRead
import io.github.alexistrejo.pimienta.pos.hardware.BarcodeScanner
import io.github.alexistrejo.pimienta.pos.hardware.PeripheralStatus
import io.github.alexistrejo.pimienta.pos.hardware.ScannerSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

// Accumulates HID wedge characters and only treats a fast burst as a completed barcode.
internal class DesktopScanBurstHelper(
    private val minLength: Int = 4,
    private val maxIntervalMs: Long = 80L,
) {
    private val buffer = StringBuilder()
    private var lastEventAtMs: Long = 0L

    fun onCharacter(char: Char, nowMs: Long = System.currentTimeMillis()) {
        if (buffer.isNotEmpty() && nowMs - lastEventAtMs > maxIntervalMs) {
            buffer.clear()
        }
        buffer.append(char)
        lastEventAtMs = nowMs
    }

    // Returns a completed barcode when Enter closes a fast, long-enough burst; otherwise clears state.
    fun onEnter(nowMs: Long = System.currentTimeMillis()): String? {
        val fresh = buffer.isNotEmpty() && nowMs - lastEventAtMs <= maxIntervalMs
        val code = if (fresh) buffer.toString().trim() else ""
        buffer.clear()
        lastEventAtMs = 0L
        return code.takeIf { it.length >= minLength }
    }

    fun reset() {
        buffer.clear()
        lastEventAtMs = 0L
    }
}

// Converts USB/Bluetooth HID keyboard-wedge scans in a Compose Desktop Window into BarcodeRead events.
// Unlike Android, Desktop has a physical keyboard for search/forms, so printable keys are observed
// without consuming them and only the closing Enter of a fast burst is consumed.
class DesktopHidBarcodeScanner : BarcodeScanner {
    private val _status = MutableStateFlow(PeripheralStatus.DISCONNECTED)
    private val _events = MutableSharedFlow<BarcodeRead>(extraBufferCapacity = 32)
    private val burst = DesktopScanBurstHelper()
    @Volatile private var capturing = false

    override val status: Flow<PeripheralStatus> = _status.asStateFlow()
    override val events: Flow<BarcodeRead> = _events.asSharedFlow()

    fun onPreviewKeyEvent(event: KeyEvent, nowMs: Long = System.currentTimeMillis()): Boolean {
        if (!capturing) return false
        if (event.type != KeyEventType.KeyDown) return false
        if (event.key == Key.Enter || event.key == Key.NumPadEnter) {
            val code = burst.onEnter(nowMs) ?: return false
            DesktopScannerRegistry.noteRead(code)
            _events.tryEmit(BarcodeRead(code, ScannerSource.USB_HID))
            return true
        }
        val codePoint = event.utf16CodePoint
        if (codePoint in 32..126) {
            burst.onCharacter(codePoint.toChar(), nowMs)
        }
        return false
    }

    override suspend fun start() {
        burst.reset()
        capturing = true
        _status.value = PeripheralStatus.READY
    }

    override suspend fun stop() {
        capturing = false
        burst.reset()
        _status.value = PeripheralStatus.DISCONNECTED
    }
}

// Process-wide scanner handle for dialogs that need live barcode reads (like Mobile PosScannerRegistry).
object DesktopScannerRegistry {
    @Volatile var primary: BarcodeScanner? = null
    @Volatile var lastRead: String? = null
        private set

    // Lets "Probar lectura" accept only reads that arrive after it was armed (Mobile lastReadAtMillis).
    @Volatile var lastReadAtMillis: Long = 0L
        private set

    fun noteRead(code: String, atMillis: Long = System.currentTimeMillis()) {
        lastRead = code
        lastReadAtMillis = atMillis
    }
}
