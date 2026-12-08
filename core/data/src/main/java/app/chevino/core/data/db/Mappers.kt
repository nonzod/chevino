package app.chevino.core.data.db

import app.chevino.core.model.Cellar
import app.chevino.core.model.CellarId
import app.chevino.core.model.CellarMember
import app.chevino.core.model.Descriptor
import app.chevino.core.model.DescriptorId
import app.chevino.core.model.Photo
import app.chevino.core.model.PhotoHash
import app.chevino.core.model.PhotoId
import app.chevino.core.model.Rack
import app.chevino.core.model.RackId
import app.chevino.core.model.Rating
import app.chevino.core.model.RatingAverage
import app.chevino.core.model.Slot
import app.chevino.core.model.SlotStock
import app.chevino.core.model.StockItem
import app.chevino.core.model.Tasting
import app.chevino.core.model.TastingEntry
import app.chevino.core.model.TastingId
import app.chevino.core.model.User
import app.chevino.core.model.UserId
import app.chevino.core.model.Vintage
import app.chevino.core.model.VintageId
import app.chevino.core.model.VintageStock
import app.chevino.core.model.Wine
import app.chevino.core.model.WineId
import app.chevino.core.model.WineSummary
import java.time.LocalDate

/*
 * Adattatori dallo schema del database al modello di dominio (un'estensione per tipo).
 * Sono l'unico punto in cui le colonne diventano tipi: id tipizzati, date, voti.
 */

internal fun UserEntity.toDomain() = User(UserId(id), displayName, isSelf, lastSyncAt)

internal fun WineEntity.toDomain() = Wine(
    id = WineId(id), producer = producer, name = name, denomination = denomination, region = region,
    country = country, color = color, style = style, grapes = grapes, notes = notes, createdBy = UserId(createdBy),
)

internal fun VintageEntity.toDomain() = Vintage(VintageId(id), WineId(wineId), year)

internal fun PhotoEntity.toDomain() = Photo(
    id = PhotoId(id), wineId = WineId(wineId), vintageId = vintageId?.let(::VintageId), kind = kind,
    hash = PhotoHash(sha256), width = width, height = height, ocrText = ocrText,
)

internal fun TastingEntity.toDomain() = Tasting(
    id = TastingId(id), vintageId = VintageId(vintageId), authorId = UserId(authorId),
    date = LocalDate.ofEpochDay(date), rating = Rating.ofHalvesClamped(ratingHalves),
    review = review, place = place, descriptorIds = descriptorIds.mapTo(LinkedHashSet(), ::DescriptorId),
)

internal fun TastingWithContext.toDomain() = TastingEntry(tasting.toDomain(), authorName, vintageYear)

internal fun DescriptorEntity.toDomain() = Descriptor(DescriptorId(id), kind, category, labelIt, labelEn, predefined)

internal fun CellarEntity.toDomain() = Cellar(CellarId(id), name, shared, UserId(createdBy))

internal fun MemberWithName.toDomain() = CellarMember(CellarId(cellarId), UserId(userId), displayName, isSelf == true)

internal fun RackEntity.toDomain() = Rack(RackId(id), CellarId(cellarId), name, rows, cols, position)

internal fun WineSummaryRow.toDomain() = WineSummary(
    wine = wine.toDomain(),
    tastingCount = tastingCount,
    average = avgHalves?.let(::RatingAverage),
    lastTasted = lastTastedDay?.let(LocalDate::ofEpochDay),
    cover = coverSha?.let(::PhotoHash),
)

internal fun StockRow.toDomain() = StockItem(
    CellarId(cellarId), VintageId(vintageId), quantity, year, wine.toDomain(), coverSha?.let(::PhotoHash),
)

internal fun VintageCellarStock.toDomain() = VintageStock(VintageId(vintageId), CellarId(cellarId), quantity)

internal fun SlotStockRow.toDomain() = SlotStock(
    cellarId = CellarId(cellarId),
    vintageId = VintageId(vintageId),
    slot = if (rackId != null && slotRow != null && slotCol != null) Slot(RackId(rackId), slotRow, slotCol) else null,
    quantity = quantity,
    lastAt = lastAt,
    wineId = WineId(wineId),
    producer = producer,
    name = name,
    color = color,
    year = year,
)

