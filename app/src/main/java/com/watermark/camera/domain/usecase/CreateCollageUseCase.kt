package com.watermark.camera.domain.usecase

import android.content.Context
import android.net.Uri
import com.watermark.camera.data.collage.CollageFrame
import com.watermark.camera.data.collage.CollageHeading
import com.watermark.camera.data.collage.CollageTemplate
import com.watermark.camera.data.collage.renderCollageSheet
import com.watermark.camera.data.local.PhotoEntity
import com.watermark.camera.domain.repository.DatabaseRepository
import com.watermark.camera.domain.repository.StorageRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import javax.inject.Inject

class CreateCollageUseCase @Inject constructor(
    @ApplicationContext private val context: Context,
    private val storageRepository: StorageRepository,
    private val databaseRepository: DatabaseRepository,
    @com.watermark.camera.di.IoDispatcher dispatcher: CoroutineDispatcher,
) : UseCase<CreateCollageUseCase.Params, Uri>(dispatcher) {
    data class Params(
        val photoPaths: List<String>,
        val template: CollageTemplate = CollageTemplate.Grid4,
        val frame: CollageFrame = CollageFrame.PLAIN,
        val heading: CollageHeading = CollageHeading(),
        val turns: Map<String, Int> = emptyMap(),
        val spacing: Float = 4f,
        val corner: Float = 0f,
    )

    override suspend fun execute(params: Params): Result<Uri> {
        return try {
            val bitmap = renderCollageSheet(context, params.photoPaths, params.template, params.frame,
                params.heading, params.turns, preview = false, spacing = params.spacing, corner = params.corner).bitmap
            try {
                val fileName = storageRepository.generateCollageFileName()
                val result = storageRepository.saveCollage(bitmap, fileName, 90)
                result.onSuccess { uri ->
                    databaseRepository.insertPhoto(
                        PhotoEntity(
                            uri = uri.toString(),
                            filePath = null,
                            fileName = fileName,
                            timestamp = System.currentTimeMillis(),
                            width = bitmap.width,
                            height = bitmap.height,
                            hasWatermark = false,
                            hasExifVerification = false,
                        )
                    ).onFailure { com.watermark.camera.util.Logger.w("Collage", "Could not index saved collage", it) }
                }
                result
            } finally { bitmap.recycle() }
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { Result.failure(e) }
    }
}
