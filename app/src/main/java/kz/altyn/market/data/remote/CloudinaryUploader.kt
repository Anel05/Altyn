package kz.altyn.market.data.remote

import android.content.Context
import android.net.Uri
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object CloudinaryUploader {

    private const val CLOUD_NAME = "ffeykjz1"
    private const val UPLOAD_PRESET = "altyn_products"
    private const val MAX_FILE_SIZE = 5L * 1024 * 1024
    private const val MAX_VIDEO_SIZE = 20L * 1024 * 1024

    /** Видео для историй бренда (mp4 / mov / webm, до 20 МБ). Загружается в Cloudinary как video. */
    suspend fun uploadVideo(
        context: Context,
        videoUri: Uri
    ): String = upload(
        context, videoUri,
        resourceType = "video",
        allowedTypes = setOf("video/mp4", "video/quicktime", "video/webm", "video/3gpp"),
        maxSize = MAX_VIDEO_SIZE,
        typeError = "Разрешены только видео MP4, MOV и WEBM",
        sizeError = "Размер видео не должен превышать 20 МБ",
        folder = "altyn/stories"
    )

    suspend fun uploadImage(
        context: Context,
        imageUri: Uri
    ): String = upload(
        context, imageUri,
        resourceType = "image",
        allowedTypes = setOf("image/jpeg", "image/png", "image/webp"),
        maxSize = MAX_FILE_SIZE,
        typeError = "Разрешены только JPG, PNG и WEBP",
        sizeError = "Размер изображения не должен превышать 5 МБ",
        folder = "altyn/products"
    )

    private suspend fun upload(
        context: Context,
        imageUri: Uri,
        resourceType: String,
        allowedTypes: Set<String>,
        maxSize: Long,
        typeError: String,
        sizeError: String,
        folder: String
    ): String = withContext(Dispatchers.IO) {

        val resolver = context.contentResolver
        val mimeType = resolver.getType(imageUri)
            ?: throw IllegalArgumentException("Не удалось определить формат изображения")

        require(mimeType in allowedTypes) { typeError }

        val fileSize = resolver.openAssetFileDescriptor(imageUri, "r")?.use {
            it.length
        } ?: -1L

        require(fileSize == -1L || fileSize <= maxSize) { sizeError }

        val boundary = "Altyn-${UUID.randomUUID()}"
        val connection = URL(
            "https://api.cloudinary.com/v1_1/$CLOUD_NAME/$resourceType/upload"
        ).openConnection() as HttpURLConnection

        try {
            connection.apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 15000
                // Видео Cloudinary обрабатывает дольше; файл отправляем частями, не держа целиком в памяти.
                readTimeout = if (resourceType == "video") 90000 else 30000
                if (resourceType == "video") setChunkedStreamingMode(64 * 1024)
                setRequestProperty(
                    "Content-Type",
                    "multipart/form-data; boundary=$boundary"
                )
            }

            connection.outputStream.use { output ->
                fun writeText(name: String, value: String) {
                    output.write(
                        "--$boundary\r\n".toByteArray()
                    )
                    output.write(
                        "Content-Disposition: form-data; name=\"$name\"\r\n\r\n"
                            .toByteArray()
                    )
                    output.write(value.toByteArray())
                    output.write("\r\n".toByteArray())
                }

                writeText("upload_preset", UPLOAD_PRESET)
                writeText("folder", folder)

                output.write("--$boundary\r\n".toByteArray())
                output.write(
                    "Content-Disposition: form-data; name=\"file\"; filename=\"product_image\"\r\n"
                        .toByteArray()
                )
                output.write(
                    "Content-Type: $mimeType\r\n\r\n".toByteArray()
                )

                resolver.openInputStream(imageUri)?.use { input ->
                    input.copyTo(output)
                } ?: throw IllegalStateException(
                    "Не удалось прочитать выбранное изображение"
                )

                output.write("\r\n--$boundary--\r\n".toByteArray())
            }

            val responseCode = connection.responseCode

            val responseStream = if (responseCode in 200..299) {
                connection.inputStream
            } else {
                connection.errorStream
            }

            val response = responseStream.bufferedReader().use {
                it.readText()
            }

            if (responseCode !in 200..299) {
                val message = runCatching {
                    JSONObject(response).optString("error")
                }.getOrNull()

                throw IllegalStateException(
                    message?.takeIf { it.isNotBlank() }
                        ?: "Ошибка Cloudinary: HTTP $responseCode"
                )
            }

            val secureUrl = JSONObject(response)
                .getString("secure_url")

            secureUrl
        } finally {
            connection.disconnect()
        }
    }
}
