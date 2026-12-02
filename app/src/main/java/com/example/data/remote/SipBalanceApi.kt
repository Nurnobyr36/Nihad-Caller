package com.example.data.remote

import com.squareup.moshi.JsonClass
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Url

interface SipBalanceApi {
    @GET
    suspend fun fetchRawBalance(@Url url: String): Response<ResponseBody>
}

@JsonClass(generateAdapter = true)
data class GenericBalancePayload(
    val balance: Double? = null,
    val credit: Double? = null,
    val amount: Double? = null,
    val currency: String? = null,
    val formatted: String? = null
)
