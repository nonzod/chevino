package app.chevino.core.data.sync

import app.chevino.core.data.db.CellarMemberEntity
import app.chevino.core.data.sync.wire.CellarRecord
import app.chevino.core.data.sync.wire.DescriptorRecord
import app.chevino.core.data.sync.wire.MemberRecord
import app.chevino.core.data.sync.wire.MovementRecord
import app.chevino.core.data.sync.wire.PhotoRecord
import app.chevino.core.data.sync.wire.RackRecord
import app.chevino.core.data.sync.wire.TastingRecord
import app.chevino.core.data.sync.wire.UserRecord
import app.chevino.core.data.sync.wire.VintageRecord
import app.chevino.core.data.sync.wire.WineRecord
import app.chevino.core.data.sync.wire.WireRecord
import app.chevino.core.model.PhotoHash
import app.chevino.core.model.Rack
import app.chevino.core.model.Rating
import app.chevino.core.model.Vintage

/**
 * Controlli sui dati ricevuti (sync o file di backup scelto dall'utente) prima che entrino nel
 * database: un record malformato viene scartato invece di finire nelle tabelle e far chiudere
 * l'app più tardi. Sono controlli di struttura (formati, limiti), non di permesso: quelli li fa
 * [MergeRules].
 */
internal object BundleValidator {
    private const val MAX_ID = 100
    private const val MAX_TEXT = 20_000
    private const val MAX_DELTA = 10_000

    /** Il pacchetto con i soli record validi, e quanti ne sono stati scartati. */
    fun clean(bundle: SyncBundle): Pair<SyncBundle, Int> {
        var rejected = 0
        fun <T : WireRecord> List<T>.valid(check: (T) -> Boolean): List<T> =
            filter { r -> (common(r) && check(r)).also { if (!it) rejected++ } }

        val cleaned = bundle.copy(
            users = bundle.users.valid(::user),
            wines = bundle.wines.valid(::wine),
            vintages = bundle.vintages.valid(::vintage),
            photos = bundle.photos.valid(::photo),
            tastings = bundle.tastings.valid(::tasting),
            descriptors = bundle.descriptors.valid(::descriptor),
            cellars = bundle.cellars.valid(::cellar),
            members = bundle.members.valid(::member),
            movements = bundle.movements.valid(::movement),
            racks = bundle.racks.valid(::rack),
        )
        return cleaned to rejected
    }

    private fun id(s: String?) = s != null && s.isNotBlank() && s.length <= MAX_ID && s.none { it.isISOControl() }
    private fun text(s: String?) = s == null || s.length <= MAX_TEXT

    private fun common(r: WireRecord) = id(r.id) && r.updatedAt.isNotBlank() && r.updatedAt.length <= MAX_ID

    private fun user(r: UserRecord) = text(r.displayName)

    private fun wine(r: WineRecord) =
        id(r.createdBy) && (r.mergedInto == null || id(r.mergedInto)) &&
            listOf(r.producer, r.name, r.denomination, r.region, r.country, r.grapes, r.notes).all(::text)

    private fun vintage(r: VintageRecord) = id(r.wineId) && id(r.createdBy) && (r.year == null || r.year in Vintage.YEARS)

    private fun photo(r: PhotoRecord) =
        id(r.wineId) && (r.vintageId == null || id(r.vintageId)) && PhotoHash.isValid(r.sha256) &&
            r.width >= 0 && r.height >= 0 && text(r.ocrText) && id(r.createdBy)

    private fun tasting(r: TastingRecord) =
        id(r.vintageId) && id(r.authorId) && r.ratingHalves in Rating.MIN_HALVES..Rating.MAX_HALVES &&
            text(r.review) && text(r.place) && r.descriptorIds.all(::id)

    private fun descriptor(r: DescriptorRecord) = text(r.labelIt) && text(r.labelEn) && text(r.category) && id(r.createdBy)

    private fun cellar(r: CellarRecord) = text(r.name) && id(r.createdBy)

    /** L'id di un membro è deterministico: un id diverso da cantina:utente è un record falsato. */
    private fun member(r: MemberRecord) = id(r.cellarId) && id(r.userId) && r.id == CellarMemberEntity.idFor(r.cellarId, r.userId)

    private fun movement(r: MovementRecord): Boolean {
        val slotFields = listOf(r.rackId, r.slotRow, r.slotCol)
        val slotOk = slotFields.all { it == null } ||
            (id(r.rackId) && r.slotRow != null && r.slotCol != null && r.slotRow in 0 until Rack.MAX_SIDE && r.slotCol in 0 until Rack.MAX_SIDE)
        return id(r.cellarId) && id(r.vintageId) && id(r.authorId) && r.delta != 0 && r.delta in -MAX_DELTA..MAX_DELTA &&
            (r.unitPriceCents == null || r.unitPriceCents >= 0) && (r.tastingId == null || id(r.tastingId)) &&
            text(r.note) && text(r.location) && slotOk
    }

    private fun rack(r: RackRecord) = id(r.cellarId) && id(r.createdBy) && r.rows in Rack.SIDES && r.cols in Rack.SIDES && text(r.name)
}
