package com.watermark.camera.data.repository

import com.watermark.camera.data.local.PhotoDao
import com.watermark.camera.data.local.PhotoEntity
import com.watermark.camera.domain.repository.DatabaseRepository
import com.watermark.camera.util.Logger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Implementation of DatabaseRepository using Room.
 */
@Singleton
class DatabaseRepositoryImpl @Inject constructor(
    private val photoDao: PhotoDao,
    private val media: PhotoMedia,
) : DatabaseRepository {

    companion object {
        private const val TAG = "DatabaseRepo"
    }

    override suspend fun insertPhoto(photo: PhotoEntity): Result<Unit> {
        return try {
            photoDao.insert(photo)
            Logger.i(TAG, "Photo indexed: ${photo.uri}")
            Result.success(Unit)
        } catch (e: Exception) {
            Logger.e(TAG, "Failed to index photo", e)
            Result.failure(e)
        }
    }

    override suspend fun deletePhoto(uri: String): Result<Unit> {
        return try {
            photoDao.deleteByUri(uri)
            Logger.i(TAG, "Photo removed from index: $uri")
            Result.success(Unit)
        } catch (e: Exception) {
            Logger.e(TAG, "Failed to delete photo index", e)
            Result.failure(e)
        }
    }

    override fun getAllPhotos(): Flow<List<PhotoEntity>> {
        return photoDao.getAllPhotos()
    }

    override suspend fun getRecentPhotos(limit: Int): List<PhotoEntity> {
        return withContext(Dispatchers.IO) {
            val recent = mutableListOf<String>()
            var offset = 0
            while (recent.size < limit) {
                val page = photoDao.getPage(60, offset)
                recent += media.visible(page.map { it.uri })
                if (page.size < 60) break
                offset += page.size
            }
            photosFor(recent.distinct().take(limit))
        }
    }

    override suspend fun getPhotoByUri(uri: String): PhotoEntity? {
        return photoDao.getPhotoByUri(uri)
    }

    override suspend fun getPhotoCount(): Int {
        return visibleUris().size
    }

    override suspend fun clearAll(): Result<Unit> {
        return try {
            photoDao.deleteAll()
            Logger.w(TAG, "All photo indexes cleared")
            Result.success(Unit)
        } catch (e: Exception) {
            Logger.e(TAG, "Failed to clear indexes", e)
            Result.failure(e)
        }
    }

    override suspend fun exists(uri: String): Boolean {
        return photoDao.getPhotoByUri(uri) != null
    }

    // ---- 相册分页 / 搜索 / 批量删除 ----

    override suspend fun visibleUris(): List<String> = withContext(Dispatchers.IO) {
        media.visible(photoDao.orderedUris().distinct())
    }

    override suspend fun visibleUrisBetween(from: Long, until: Long): List<String> = withContext(Dispatchers.IO) {
        media.visible(photoDao.orderedUrisBetween(from, until).distinct())
    }

    override suspend fun visibleProjectUris(id: String, from: Long, until: Long): List<String> =
        withContext(Dispatchers.IO) {
            media.visible(photoDao.orderedProjectUris(id, from, until).distinct())
        }

    override suspend fun photosFor(uris: List<String>): List<PhotoEntity> = withContext(Dispatchers.IO) {
        uris.chunked(400).flatMap { chunk ->
            val rows = photoDao.byUris(chunk).distinctBy { it.uri }.associateBy { it.uri }
            chunk.mapNotNull { rows[it] }
        }
    }

    override suspend fun getPage(limit: Int, offset: Int): List<PhotoEntity> =
        photoDao.getPage(limit, offset)

    override fun getPhotoCountFlow(): Flow<Int> = photoDao.countFlow()

    override suspend fun newestTimestamp(): Long? = photoDao.newestTimestamp()

    override suspend fun deletePhotos(uris: List<String>): Result<Unit> = try {
        if (uris.isNotEmpty()) photoDao.deleteByUris(uris)
        Result.success(Unit)
    } catch (e: Exception) {
        Logger.e(TAG, "Failed to delete ${uris.size} photo indexes", e)
        Result.failure(e)
    }

    override fun searchPhotos(query: String): Flow<List<PhotoEntity>> =
        photoDao.search("%$query%")
}
