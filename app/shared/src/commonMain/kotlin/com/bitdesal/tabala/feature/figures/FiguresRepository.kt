package com.bitdesal.tabala.feature.figures

import com.bitdesal.tabala.api.PatchField
import com.bitdesal.tabala.api.client.*
import com.bitdesal.tabala.feature.members.MemberImage
import com.bitdesal.tabala.feature.members.MembersRepository
import com.bitdesal.tabala.model.*
import com.bitdesal.tabala.model.enums.MemberStatus

data class FigureMember(val id: String, val name: String)

interface FiguresRepository {
    suspend fun list(): List<Figure>
    suspend fun get(id: String): Figure
    suspend fun create(input: FigureCreate): Figure
    suspend fun update(original: Figure, input: FigureCreate): Figure
    suspend fun delete(id: String)
    suspend fun preview(file: FileRef): ByteArray
    suspend fun image(id: String, image: MemberImage?)
    suspend fun replace(id: String, request: PutFigurePositionsRequest): Figure
    suspend fun types(): List<PositionType>
    suspend fun saveType(type: PositionType?, name: String): PositionType
    suspend fun deleteType(id: String)
    suspend fun members(board: Boolean): List<FigureMember>
}

private fun <T : Any> T?.change(old: T?): PatchField<T> = when {
    this == old -> PatchField.Absent
    this == null -> PatchField.Null
    else -> PatchField.Value(this)
}

internal fun FigureCreate.patch(old: Figure) = FigurePatch(
    version = old.version, name = name.change(old.name), description = description.change(old.description),
    levels = levels.change(old.levels), peopleRequired = peopleRequired.change(old.peopleRequired),
    difficulty = difficulty.change(old.difficulty), status = status.change(old.status),
    firstPerformedAt = firstPerformedAt.change(old.firstPerformedAt), videoUrl = videoUrl.change(old.videoUrl),
)

class DefaultFiguresRepository(
    private val api: MuixerangaApi,
    private val directory: MembersRepository,
) : FiguresRepository {
    override suspend fun list(): List<Figure> = buildList {
        var page = 1
        do {
            val result = api.listFigures(page = page++, perPage = 200)
            addAll(result.items)
        } while (page <= result.totalPages)
    }

    override suspend fun get(id: String) = api.getFigure(id)
    override suspend fun create(input: FigureCreate) = api.createFigure(input)
    override suspend fun update(original: Figure, input: FigureCreate) = api.patchFigure(original.id, input.patch(original))
    override suspend fun delete(id: String) = api.deleteFigure(id)
    override suspend fun replace(id: String, request: PutFigurePositionsRequest) = api.putFigurePositions(id, request)
    override suspend fun preview(file: FileRef) = api.avatarBytes(file, thumbnail = false)
    override suspend fun image(id: String, image: MemberImage?) {
        if (image == null) api.deleteFigureImage(id) else api.uploadFigureImage(id, image.bytes, image.name, image.type)
    }

    override suspend fun types() = api.listPositionTypes()
    override suspend fun saveType(type: PositionType?, name: String) = if (type == null) {
        api.createPositionType(PositionTypeCreate(name))
    } else {
        api.patchPositionType(type.id, PositionTypePatch(type.version, PatchField.Value(name)))
    }
    override suspend fun deleteType(id: String) = api.deletePositionType(id)
    override suspend fun members(board: Boolean) = directory.directory(board)
        .filter { it.status != MemberStatus.DELETED }
        .map { FigureMember(it.id, it.fullName) }
}
