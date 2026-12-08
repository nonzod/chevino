package app.chevino.ui.scan

import android.net.Uri
import app.chevino.core.model.WineColor
import app.chevino.core.model.WineDraft
import app.chevino.core.model.WineId
import app.chevino.core.model.WineStyle
import app.chevino.core.recognition.RecognitionResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class ScanSnapshotTest {
    private val shot = Uri.fromFile(File.createTempFile("scan_", ".jpg"))
    private val gallery = Uri.parse("content://media/picker/0/42")

    private fun roundTrip(s: ScanUiState) = ScanSnapshot.decode(ScanSnapshot.of(s).encode())!!.restore()

    @Test
    fun `la revisione si ritrova com'era`() {
        val before = ScanUiState(
            step = ScanStep.Review,
            shots = listOf(shot, gallery),
            draft = WineDraft("Gaja", "Barbaresco", "Barbaresco DOCG", "Piemonte", "Italia", WineColor.ROSSO, WineStyle.FERMO, "Nebbiolo", "note"),
            year = "2016",
            ocrTexts = listOf("GAJA\nBARBARESCO"),
            confidence = 0.8f,
            source = RecognitionResult.Source.AI,
            selectedMatchId = WineId("w1"),
        )
        val after = roundTrip(before)
        assertEquals(before.copy(recognizedTexts = ScanUiState.textsFrom(before.ocrTexts)), after)
        assertFalse(after.interrupted)
    }

    @Test
    fun `analisi interrotta - si torna agli scatti e lo si dice`() {
        val after = roundTrip(ScanUiState(step = ScanStep.Analyzing, shots = listOf(shot)))
        assertEquals(ScanStep.Capture, after.step)
        assertEquals(listOf(shot), after.shots)
        assertTrue(after.interrupted)
    }

    @Test
    fun `scatti spariti dalla cache - si riparte puliti`() {
        val gone = Uri.fromFile(File("/non/esiste.jpg"))
        val after = roundTrip(ScanUiState(step = ScanStep.Review, shots = listOf(gone)))
        assertEquals(ScanStep.Capture, after.step)
        assertTrue(after.shots.isEmpty())
        assertFalse(after.interrupted)
    }

    @Test
    fun `testo illeggibile - nessuno stato`() {
        assertNull(ScanSnapshot.decode("non json"))
        assertNull(ScanSnapshot.decode(null))
    }
}
