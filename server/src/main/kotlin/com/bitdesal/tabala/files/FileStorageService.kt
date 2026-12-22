package com.bitdesal.tabala.files

import com.bitdesal.tabala.api.ErrorCodes
import com.bitdesal.tabala.config.EnvConfig
import com.bitdesal.tabala.database.DatabaseAccess
import com.bitdesal.tabala.db.TabalaDatabase
import com.bitdesal.tabala.error.AppException
import com.bitdesal.tabala.model.FileRef
import migrations.Stored_files
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.PartData
import io.ktor.http.encodeURLPathPart
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.slf4j.LoggerFactory
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.time.Clock
import java.util.UUID

const val MAX_AVATAR_BYTES = 5L * 1024 * 1024
const val MAX_IMAGE_BYTES = 10L * 1024 * 1024
const val MAX_DOCUMENT_BYTES = 50L * 1024 * 1024

private const val STREAM_BUFFER_SIZE = 8 * 1024
private const val MAX_ORIGINAL_FILENAME_LENGTH = 120

private val logger = LoggerFactory.getLogger("FileStorageService")

object FileOwnerTypes {
    const val USER = "user"
    const val EVENT = "event"
    const val GROUP = "group"
    const val ACHIEVEMENT = "achievement"
    const val FIGURE = "figure"
    const val FIGURE_TEMPLATE = "figure_template"
    const val INVENTORY_ITEM = "inventory_item"
    const val DOCUMENT = "document"
}

object FileFields {
    const val AVATAR = "avatar"
    const val IMAGE = "image"
    const val GALLERY = "gallery"
    const val LOGO = "logo"
    const val FILE = "file"
}

private data class BlobKeys(
    val storageKey: String,
    val thumbStorageKey: String?,
)

private data class StagedBlobs(
    val storageKey: String,
    val thumbStorageKey: String?,
    val contentType: String,
    val size: Long,
    val originalName: String,
)

/**
 * Reusable server file storage service (§6.9):
 * - Streams multipart uploads into `FILES_DIR/.tmp/` while enforcing exact byte limits.
 * - Sniffs real MIME types via [MagicByteSniffer] and runs images through [ImagePipeline].
 * - Assigns random UUID storage keys (never uses original filenames on disk).
 * - Cleans up temp/newly-moved blobs on rollback or failure, and deletes replaced/removed blobs
 *   only after the SQLite transaction commits.
 */
class FileStorageService(
    private val config: EnvConfig,
    private val databaseAccess: DatabaseAccess,
    private val imagePipeline: ImagePipeline,
    private val clock: Clock = Clock.systemUTC(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val filesRoot: Path = Path.of(config.filesDir).toAbsolutePath().normalize()
    private val tmpDir: Path = filesRoot.resolve(".tmp")

    suspend fun storeImage(
        ownerType: String,
        ownerId: String,
        field: String,
        maxBytes: Long,
        part: PartData.FileItem,
        protectedFlag: Boolean = true,
        attachInTransaction: ((TabalaDatabase, Stored_files) -> String?)? = null,
    ): FileRef = storeImage(
        ownerType = ownerType,
        ownerId = ownerId,
        field = field,
        maxBytes = maxBytes,
        channel = part.provider(),
        originalFilename = part.originalFileName,
        protectedFlag = protectedFlag,
        attachInTransaction = attachInTransaction,
    )

    suspend fun storeImage(
        ownerType: String,
        ownerId: String,
        field: String,
        maxBytes: Long,
        channel: ByteReadChannel,
        originalFilename: String?,
        protectedFlag: Boolean = true,
        attachInTransaction: ((TabalaDatabase, Stored_files) -> String?)? = null,
    ): FileRef {
        val rawTemp = streamToTempFile(channel, maxBytes)
        var processed: ProcessedImage? = null
        var committedStorageKey: String? = null
        var committedThumbKey: String? = null
        var dbCommitted = false
        try {
            val detected = withContext(ioDispatcher) {
                MagicByteSniffer.sniffOrThrow(rawTemp, DetectedFileType.IMAGE_TYPES)
            }
            val img = imagePipeline.process(rawTemp, detected, tmpDir)
            processed = img
            deleteQuietly(rawTemp)

            val storageKey = "${UUID.randomUUID()}.${img.extension}"
            val thumbKey = "${UUID.randomUUID()}_thumb.${img.extension}"
            withContext(ioDispatcher) {
                Files.createDirectories(filesRoot)
                moveAtomically(img.mainPath, filesRoot.resolve(storageKey))
                committedStorageKey = storageKey
                moveAtomically(img.thumbPath, filesRoot.resolve(thumbKey))
                committedThumbKey = thumbKey
            }

            val staged = StagedBlobs(
                storageKey = storageKey,
                thumbStorageKey = thumbKey,
                contentType = img.contentType,
                size = img.mainSizeBytes,
                originalName = sanitizeOriginalName(originalFilename, fallbackBase = field, extension = img.extension),
            )
            val (stored, oldBlobs) = persistStoredFile(
                ownerType = ownerType,
                ownerId = ownerId,
                field = field,
                protectedFlag = protectedFlag,
                staged = staged,
                attachInTransaction = attachInTransaction,
            )
            dbCommitted = true
            oldBlobs?.let { deleteBlobKeys(it) }
            return toFileRef(stored)
        } finally {
            deleteQuietly(rawTemp)
            processed?.let { img ->
                deleteQuietly(img.mainPath)
                deleteQuietly(img.thumbPath)
            }
            if (!dbCommitted) {
                committedStorageKey?.let { deleteQuietly(filesRoot.resolve(it)) }
                committedThumbKey?.let { deleteQuietly(filesRoot.resolve(it)) }
            }
        }
    }

    suspend fun storeDocument(
        ownerId: String,
        part: PartData.FileItem,
        maxBytes: Long = MAX_DOCUMENT_BYTES,
        attachInTransaction: ((TabalaDatabase, Stored_files) -> String?)? = null,
    ): FileRef = storeDocument(
        ownerId = ownerId,
        channel = part.provider(),
        originalFilename = part.originalFileName,
        maxBytes = maxBytes,
        attachInTransaction = attachInTransaction,
    )

    suspend fun storeDocument(
        ownerId: String,
        channel: ByteReadChannel,
        originalFilename: String?,
        maxBytes: Long = MAX_DOCUMENT_BYTES,
        attachInTransaction: ((TabalaDatabase, Stored_files) -> String?)? = null,
    ): FileRef {
        val rawTemp = streamToTempFile(channel, maxBytes)
        var processed: ProcessedImage? = null
        var committedStorageKey: String? = null
        var committedThumbKey: String? = null
        var dbCommitted = false
        try {
            val detected = withContext(ioDispatcher) {
                MagicByteSniffer.sniffOrThrow(rawTemp, DetectedFileType.DOCUMENT_TYPES)
            }

            val staged = if (detected.isImage) {
                val img = imagePipeline.process(rawTemp, detected, tmpDir)
                processed = img
                deleteQuietly(rawTemp)

                val storageKey = "${UUID.randomUUID()}.${img.extension}"
                val thumbKey = "${UUID.randomUUID()}_thumb.${img.extension}"
                withContext(ioDispatcher) {
                    Files.createDirectories(filesRoot)
                    moveAtomically(img.mainPath, filesRoot.resolve(storageKey))
                    committedStorageKey = storageKey
                    moveAtomically(img.thumbPath, filesRoot.resolve(thumbKey))
                    committedThumbKey = thumbKey
                }
                StagedBlobs(
                    storageKey = storageKey,
                    thumbStorageKey = thumbKey,
                    contentType = img.contentType,
                    size = img.mainSizeBytes,
                    originalName = sanitizeOriginalName(
                        originalFilename,
                        fallbackBase = "document",
                        extension = img.extension,
                    ),
                )
            } else {
                val sizeBytes = withContext(ioDispatcher) { Files.size(rawTemp) }
                val storageKey = "${UUID.randomUUID()}.${detected.extension}"
                withContext(ioDispatcher) {
                    Files.createDirectories(filesRoot)
                    moveAtomically(rawTemp, filesRoot.resolve(storageKey))
                    committedStorageKey = storageKey
                }
                StagedBlobs(
                    storageKey = storageKey,
                    thumbStorageKey = null,
                    contentType = detected.mimeType,
                    size = sizeBytes,
                    originalName = sanitizeOriginalName(
                        originalFilename,
                        fallbackBase = "document",
                        extension = detected.extension,
                    ),
                )
            }

            val (stored, oldBlobs) = persistStoredFile(
                ownerType = FileOwnerTypes.DOCUMENT,
                ownerId = ownerId,
                field = FileFields.FILE,
                protectedFlag = true,
                staged = staged,
                attachInTransaction = attachInTransaction,
            )
            dbCommitted = true
            oldBlobs?.let { deleteBlobKeys(it) }
            return toFileRef(stored)
        } finally {
            deleteQuietly(rawTemp)
            processed?.let { img ->
                deleteQuietly(img.mainPath)
                deleteQuietly(img.thumbPath)
            }
            if (!dbCommitted) {
                committedStorageKey?.let { deleteQuietly(filesRoot.resolve(it)) }
                committedThumbKey?.let { deleteQuietly(filesRoot.resolve(it)) }
            }
        }
    }

    suspend fun deleteStoredFile(
        fileId: String,
        detachInTransaction: ((TabalaDatabase) -> Unit)? = null,
    ): Boolean {
        val removed = databaseAccess.writeTransaction { driver ->
            val db = TabalaDatabase(driver)
            db.transactionWithResult<BlobKeys?> {
                val existing = db.filesQueries.findStoredFileById(fileId).executeAsOneOrNull()
                    ?: return@transactionWithResult null
                detachInTransaction?.invoke(db)
                db.filesQueries.deleteStoredFileById(fileId)
                BlobKeys(existing.storage_key, existing.thumb_storage_key)
            }
        } ?: return false

        deleteBlobKeys(removed)
        return true
    }

    suspend fun deleteUserAvatar(userId: String) {
        val removed = databaseAccess.writeTransaction { driver ->
            val db = TabalaDatabase(driver)
            db.transactionWithResult<BlobKeys?> {
                val userRow = db.filesQueries.findUserAvatarVisibility(userId).executeAsOneOrNull()
                    ?: throw AppException(
                        httpStatus = HttpStatusCode.NotFound,
                        errorCode = ErrorCodes.NOT_FOUND,
                        message = "User not found.",
                    )
                val avatarFileId = userRow.avatar_file_id ?: return@transactionWithResult null
                val existing = db.filesQueries.findStoredFileById(avatarFileId).executeAsOneOrNull()
                db.filesQueries.updateUserAvatarFileId(
                    avatarFileId = null,
                    updatedAt = clock.instant().toString(),
                    userId = userId,
                )
                if (existing != null) {
                    db.filesQueries.deleteStoredFileById(avatarFileId)
                    BlobKeys(existing.storage_key, existing.thumb_storage_key)
                } else {
                    null
                }
            }
        }
        removed?.let { deleteBlobKeys(it) }
    }

    suspend fun storeUserAvatar(
        userId: String,
        part: PartData.FileItem,
    ): FileRef = storeUserAvatar(
        userId = userId,
        channel = part.provider(),
        originalFilename = part.originalFileName,
    )

    suspend fun storeUserAvatar(
        userId: String,
        channel: ByteReadChannel,
        originalFilename: String?,
    ): FileRef = storeImage(
        ownerType = FileOwnerTypes.USER,
        ownerId = userId,
        field = FileFields.AVATAR,
        maxBytes = MAX_AVATAR_BYTES,
        channel = channel,
        originalFilename = originalFilename,
        protectedFlag = true,
        attachInTransaction = { db, newFile ->
            val userRow = db.filesQueries.findUserAvatarVisibility(userId).executeAsOneOrNull()
                ?: throw AppException(
                    httpStatus = HttpStatusCode.NotFound,
                    errorCode = ErrorCodes.NOT_FOUND,
                    message = "User not found.",
                )
            val previousAvatarId = userRow.avatar_file_id
            db.filesQueries.updateUserAvatarFileId(
                avatarFileId = newFile.id,
                updatedAt = clock.instant().toString(),
                userId = userId,
            )
            previousAvatarId
        },
    )

    suspend fun findStoredFile(fileId: String): Stored_files? =
        databaseAccess.read { driver ->
            TabalaDatabase(driver).filesQueries.findStoredFileById(fileId).executeAsOneOrNull()
        }

    fun resolveBlobPath(storageKey: String): Path? {
        if (storageKey.isBlank() || '/' in storageKey || '\\' in storageKey) return null
        val candidate = filesRoot.resolve(storageKey).normalize()
        if (!candidate.startsWith(filesRoot) || candidate == filesRoot) return null
        return if (Files.isRegularFile(candidate)) candidate else null
    }

    fun toFileRef(storedFile: Stored_files): FileRef =
        buildFileRef(config.publicBaseUrl, storedFile)

    private suspend fun persistStoredFile(
        ownerType: String,
        ownerId: String,
        field: String,
        protectedFlag: Boolean,
        staged: StagedBlobs,
        attachInTransaction: ((TabalaDatabase, Stored_files) -> String?)?,
    ): Pair<Stored_files, BlobKeys?> {
        val fileId = UUID.randomUUID().toString()
        val createdAt = clock.instant().toString()
        val protectedLong = if (protectedFlag) 1L else 0L
        val newRow = Stored_files(
            id = fileId,
            owner_type = ownerType,
            owner_id = ownerId,
            field_ = field,
            original_name = staged.originalName,
            storage_key = staged.storageKey,
            thumb_storage_key = staged.thumbStorageKey,
            content_type = staged.contentType,
            size = staged.size,
            protected_ = protectedLong,
            created_at = createdAt,
        )

        val oldBlobs = databaseAccess.writeTransaction { driver ->
            val db = TabalaDatabase(driver)
            db.transactionWithResult<BlobKeys?> {
                db.filesQueries.insertStoredFile(
                    id = newRow.id,
                    ownerType = newRow.owner_type,
                    ownerId = newRow.owner_id,
                    field = newRow.field_,
                    originalName = newRow.original_name,
                    storageKey = newRow.storage_key,
                    thumbStorageKey = newRow.thumb_storage_key,
                    contentType = newRow.content_type,
                    size = newRow.size,
                    protectedFlag = newRow.protected_,
                    createdAt = newRow.created_at,
                )
                val replacedId = attachInTransaction?.invoke(db, newRow)
                if (replacedId != null && replacedId != newRow.id) {
                    val replacedRow = db.filesQueries.findStoredFileById(replacedId).executeAsOneOrNull()
                    if (replacedRow != null) {
                        db.filesQueries.deleteStoredFileById(replacedId)
                        BlobKeys(replacedRow.storage_key, replacedRow.thumb_storage_key)
                    } else {
                        null
                    }
                } else {
                    null
                }
            }
        }
        return newRow to oldBlobs
    }

    private suspend fun streamToTempFile(
        channel: ByteReadChannel,
        maxBytes: Long,
    ): Path = withContext(ioDispatcher) {
        Files.createDirectories(tmpDir)
        val tempFile = tmpDir.resolve("${UUID.randomUUID()}.upload")
        var totalBytes = 0L
        var success = false
        try {
            Files.newOutputStream(tempFile).use { output ->
                val buffer = ByteArray(STREAM_BUFFER_SIZE)
                while (true) {
                    val read = channel.readAvailable(buffer, 0, buffer.size)
                    if (read == -1) break
                    if (read == 0) continue
                    totalBytes += read
                    if (totalBytes > maxBytes) {
                        throw AppException(
                            httpStatus = HttpStatusCode.PayloadTooLarge,
                            errorCode = ErrorCodes.FILE_TOO_LARGE,
                            message = "File exceeds the maximum allowed size.",
                        )
                    }
                    output.write(buffer, 0, read)
                }
            }
            if (totalBytes == 0L) {
                throw AppException(
                    httpStatus = HttpStatusCode.BadRequest,
                    errorCode = ErrorCodes.BAD_REQUEST,
                    message = "Uploaded file is empty.",
                )
            }
            success = true
            tempFile
        } finally {
            if (!success) {
                deleteQuietly(tempFile)
            }
        }
    }

    private suspend fun deleteBlobKeys(keys: BlobKeys) = withContext(ioDispatcher) {
        deleteQuietly(filesRoot.resolve(keys.storageKey))
        keys.thumbStorageKey?.let { deleteQuietly(filesRoot.resolve(it)) }
    }

    private fun moveAtomically(source: Path, target: Path) {
        try {
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING)
        }
    }

    private fun deleteQuietly(path: Path) {
        try {
            Files.deleteIfExists(path)
        } catch (e: IOException) {
            logger.warn("Failed to delete file at {}: {}", path, e.message)
        }
    }
}

fun buildFileRef(publicBaseUrl: String, storedFile: Stored_files): FileRef {
    val base = publicBaseUrl.trimEnd('/')
    val encodedName = storedFile.original_name.encodeURLPathPart()
    val url = "$base/api/v1/files/${storedFile.id}/$encodedName"
    val thumbUrl = storedFile.thumb_storage_key?.let {
        "$base/api/v1/files/${storedFile.id}/thumb/$encodedName"
    }
    return FileRef(
        id = storedFile.id,
        url = url,
        thumbUrl = thumbUrl,
        contentType = storedFile.content_type,
        size = storedFile.size,
    )
}

internal fun sanitizeOriginalName(
    raw: String?,
    fallbackBase: String,
    extension: String,
): String {
    val leaf = raw
        ?.substringAfterLast('/')
        ?.substringAfterLast('\\')
        ?.trim()
        .orEmpty()

    val cleaned = buildString {
        for (ch in leaf) {
            if (ch.code in 0x20..0x7E && ch != '"' && ch != ';' && ch != '\\' && ch != '/') {
                append(ch)
            } else if (ch.code > 0x7E && !Character.isISOControl(ch)) {
                append(ch)
            }
        }
    }.trim().trim('.')

    val baseWithoutExt = if (cleaned.isEmpty()) {
        fallbackBase
    } else {
        val lastDot = cleaned.lastIndexOf('.')
        if (lastDot > 0) cleaned.substring(0, lastDot) else cleaned
    }.trim().ifEmpty { fallbackBase }

    val suffix = ".$extension"
    val maxBaseLen = (MAX_ORIGINAL_FILENAME_LENGTH - suffix.length).coerceAtLeast(1)
    val truncatedBase = if (baseWithoutExt.length > maxBaseLen) {
        baseWithoutExt.substring(0, maxBaseLen).trimEnd()
    } else {
        baseWithoutExt
    }.ifEmpty { fallbackBase }

    return "$truncatedBase$suffix"
}
