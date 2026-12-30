package app.chevino.ui.scan

import app.chevino.core.llm.LabelFields
import app.chevino.core.model.Grapes
import app.chevino.core.model.LabelReading
import app.chevino.core.model.LabelReview
import app.chevino.core.model.TextNorm
import app.chevino.core.model.WineColor
import app.chevino.core.model.WineDraft
import app.chevino.core.model.WineStyle
import app.chevino.core.recognition.LabelGuess

/** Campi in cui l'utente può spostare un testo letto, e che l'AI può correggere. */
enum class DraftField { PRODUCER, NAME, DENOMINATION, REGION, COUNTRY, COLOR, STYLE, GRAPES, YEAR, NOTES }

/** Correzione proposta dall'AI per un campo; [accepted] = spuntata dall'utente. */
data class FieldChange(val field: DraftField, val old: String, val new: String, val accepted: Boolean = true)

fun LabelReading.valueOf(field: DraftField): String = when (field) {
    DraftField.PRODUCER -> wine.producer
    DraftField.NAME -> wine.name
    DraftField.DENOMINATION -> wine.denomination
    DraftField.REGION -> wine.region
    DraftField.COUNTRY -> wine.country
    DraftField.COLOR -> wine.color?.name.orEmpty()
    DraftField.STYLE -> wine.style?.name.orEmpty()
    DraftField.GRAPES -> wine.grapes
    DraftField.YEAR -> year?.toString().orEmpty()
    DraftField.NOTES -> wine.notes
}

/** La lettura così com'è: la tipologia resta vuota se l'etichetta non la dice. */
fun LabelGuess.toReading() = LabelReading(
    WineDraft(producer, name, denomination, region, country, color, style, Grapes.join(grapes)),
    vintage,
)

/** I campi per un vino nuovo: se l'etichetta non dice nulla sulle bollicine, il vino si presume fermo. */
fun LabelGuess.toDraft(): WineDraft = toReading().wine.copy(style = style ?: WineStyle.FERMO)

fun LabelReading.toFields() = with(wine.normalized()) {
    LabelFields(producer, name, denomination, region, country, color?.key.orEmpty(), style?.key.orEmpty(), year, Grapes.split(grapes))
}

private fun norm(v: String) = TextNorm.compactKey(v)

/**
 * Differenze tra i valori attuali ([current]) e quelli proposti dall'AI. Un campo svuotato conta solo se il
 * suo valore è finito in un altro campo (es. produttore e nome scambiati): l'AI non cancella dati a caso.
 */
fun fieldChanges(proposed: LabelReading, current: (DraftField) -> String): List<FieldChange> {
    val fields = DraftField.entries - DraftField.NOTES
    val newValues = fields.map { norm(proposed.valueOf(it)) }.filter { it.isNotEmpty() }
    return fields.mapNotNull { field ->
        val old = current(field)
        val new = proposed.valueOf(field)
        when {
            norm(old) == norm(new) -> null
            new.isBlank() && newValues.none { it.contains(norm(old)) } -> null
            else -> FieldChange(field, old, new)
        }
    }
}

/**
 * Correzioni da confermare per un vino salvato: solo nei campi rimasti come li aveva letti l'OCR.
 * [current] ha l'anno dell'annata scansionata; [hasVintage] = false se nel frattempo è stata eliminata.
 */
fun LabelReview.changes(current: LabelReading, hasVintage: Boolean): List<FieldChange> =
    proposed?.let { p -> fieldChanges(p, current::valueOf) }.orEmpty()
        .filter { norm(it.old) == norm(original.valueOf(it.field)) && (hasVintage || it.field != DraftField.YEAR) }

/** I valori con le correzioni accettate. */
fun List<FieldChange>.applyTo(reading: LabelReading): LabelReading = filter { it.accepted }.fold(reading) { r, c ->
    val d = r.wine
    when (c.field) {
        DraftField.PRODUCER -> r.copy(wine = d.copy(producer = c.new))
        DraftField.NAME -> r.copy(wine = d.copy(name = c.new))
        DraftField.DENOMINATION -> r.copy(wine = d.copy(denomination = c.new))
        DraftField.REGION -> r.copy(wine = d.copy(region = c.new))
        DraftField.COUNTRY -> r.copy(wine = d.copy(country = c.new))
        DraftField.COLOR -> r.copy(wine = d.copy(color = WineColor.entries.firstOrNull { it.name == c.new } ?: d.color))
        DraftField.STYLE -> r.copy(wine = d.copy(style = WineStyle.entries.firstOrNull { it.name == c.new } ?: d.style))
        DraftField.GRAPES -> r.copy(wine = d.copy(grapes = c.new))
        DraftField.YEAR -> r.copy(year = c.new.toIntOrNull())
        DraftField.NOTES -> r
    }
}
