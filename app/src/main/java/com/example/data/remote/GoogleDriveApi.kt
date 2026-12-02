package com.example.data.remote

import com.squareup.moshi.JsonClass
import okhttp3.MultipartBody
import okhttp3.RequestBody
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.Path
import retrofit2.http.Query

interface GoogleDriveApi {
    @GET("drive/v3/files")
    suspend fun listFiles(
        @Header("Authorization") bearerToken: String,
        @Query("q") query: String,
        @Query("spaces") spaces: String = "drive",
        @Query("fields") fields: String = "files(id,name,mimeType,modifiedTime,size)"
    ): Response<DriveFileListResponse>

    @POST("drive/v3/files")
    suspend fun createMetadataFile(
        @Header("Authorization") bearerToken: String,
        @Body metadata: DriveCreateFileMetadata
    ): Response<DriveFileDto>

    @Multipart
    @POST("upload/drive/v3/files?uploadType=multipart")
    suspend fun uploadMultipart(
        @Header("Authorization") bearerToken: String,
        @Part("metadata") metadata: RequestBody,
        @Part file: MultipartBody.Part
    ): Response<DriveFileDto>

    @GET("drive/v3/files/{fileId}?alt=media")
    suspend fun downloadFile(
        @Header("Authorization") bearerToken: String,
        @Path("fileId") fileId: String
    ): Response<ResponseBody>
}

@JsonClass(generateAdapter = true)
data class DriveFileListResponse(
    val files: List<DriveFileDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class DriveFileDto(
    val id: String,
    val name: String,
    val mimeType: String? = null,
    val modifiedTime: String? = null,
    val size: String? = null
)

@JsonClass(generateAdapter = true)
data class DriveCreateFileMetadata(
    val name: String,
    val mimeType: String,
    val parents: List<String>? = null
)
