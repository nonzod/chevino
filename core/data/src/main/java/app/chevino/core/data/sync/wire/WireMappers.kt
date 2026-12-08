package app.chevino.core.data.sync.wire

import app.chevino.core.data.db.CellarEntity
import app.chevino.core.data.db.CellarMemberEntity
import app.chevino.core.data.db.CellarMovementEntity
import app.chevino.core.data.db.DescriptorEntity
import app.chevino.core.data.db.PhotoEntity
import app.chevino.core.data.db.RackEntity
import app.chevino.core.data.db.TastingEntity
import app.chevino.core.data.db.UserEntity
import app.chevino.core.data.db.VintageEntity
import app.chevino.core.data.db.WineEntity

/*
 * Conversioni tra schema del database e formato del sync. I campi solo locali (ultimo sync con un
 * amico, impronta visiva delle foto) non escono dal telefono: all'arrivo restano quelli già presenti.
 */

internal fun UserEntity.toRecord() = UserRecord(id, displayName, isSelf, updatedAt)
internal fun UserRecord.toEntity(lastSyncAt: Long?) = UserEntity(id, displayName, isSelf = false, updatedAt = updatedAt, lastSyncAt = lastSyncAt)

internal fun WineEntity.toRecord() =
    WineRecord(id, producer, name, denomination, region, country, color, style, grapes, notes, mergedInto, createdBy, updatedAt, deleted)
internal fun WineRecord.toEntity() =
    WineEntity(id, producer, name, denomination, region, country, color, style, grapes, notes, mergedInto, createdBy, updatedAt, deleted)

internal fun VintageEntity.toRecord() = VintageRecord(id, wineId, year, createdBy, updatedAt, deleted)
internal fun VintageRecord.toEntity() = VintageEntity(id, wineId, year, createdBy, updatedAt, deleted)

internal fun PhotoEntity.toRecord() =
    PhotoRecord(id, wineId, vintageId, kind, sha256, width, height, ocrText, createdBy, updatedAt, deleted)
internal fun PhotoRecord.toEntity(embedding: ByteArray?) =
    PhotoEntity(id, wineId, vintageId, kind, sha256, width, height, ocrText, embedding, createdBy, updatedAt, deleted)

internal fun TastingEntity.toRecord() =
    TastingRecord(id, vintageId, authorId, date, ratingHalves, review, place, descriptorIds, updatedAt, deleted)
internal fun TastingRecord.toEntity() =
    TastingEntity(id, vintageId, authorId, date, ratingHalves, review, place, descriptorIds, updatedAt, deleted)

internal fun DescriptorEntity.toRecord() =
    DescriptorRecord(id, kind, category, labelIt, labelEn, predefined, createdBy, updatedAt, deleted)
internal fun DescriptorRecord.toEntity() =
    DescriptorEntity(id, kind, category, labelIt, labelEn, predefined, createdBy, updatedAt, deleted)

internal fun CellarEntity.toRecord() = CellarRecord(id, name, shared, createdBy, updatedAt, deleted)
internal fun CellarRecord.toEntity() = CellarEntity(id, name, shared, createdBy, updatedAt, deleted)

internal fun CellarMemberEntity.toRecord() = MemberRecord(id, cellarId, userId, updatedAt, deleted)
internal fun MemberRecord.toEntity() = CellarMemberEntity(id, cellarId, userId, updatedAt, deleted)

internal fun CellarMovementEntity.toRecord() = MovementRecord(
    id, cellarId, vintageId, delta, reason, date, authorId, note, tastingId, updatedAt, deleted,
    unitPriceCents, location, rackId, slotRow, slotCol,
)
internal fun MovementRecord.toEntity() = CellarMovementEntity(
    id, cellarId, vintageId, delta, reason, date, authorId, note, tastingId, updatedAt, deleted,
    unitPriceCents, location, rackId, slotRow, slotCol,
)

internal fun RackEntity.toRecord() = RackRecord(id, cellarId, name, rows, cols, position, createdBy, updatedAt, deleted)
internal fun RackRecord.toEntity() = RackEntity(id, cellarId, name, rows, cols, position, createdBy, updatedAt, deleted)
