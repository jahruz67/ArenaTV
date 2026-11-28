package com.example.data.api

import com.example.data.models.PpvStreamsResponse
import com.example.BuildConfig
import retrofit2.http.GET

interface PpvApiService {

    @GET(BuildConfig.PPV_STREAMS_PATH)
    suspend fun getStreams(): PpvStreamsResponse
}
