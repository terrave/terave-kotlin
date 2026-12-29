package com.example.data.network

import com.example.data.model.CountUpdateRequest
import com.example.data.model.CountUpdateResponse
import com.example.data.model.CreateGardenRequest
import com.example.data.model.CreateMonitoringRequest
import com.example.data.model.CreatePlantingRequest
import com.example.data.model.CreateVisitRequest
import com.example.data.model.DataEnvelope
import com.example.data.model.GardenDetailDto
import com.example.data.model.GardenDto
import com.example.data.model.LoginRequest
import com.example.data.model.MonitoringDto
import com.example.data.model.OkPayload
import com.example.data.model.PaginatedResponse
import com.example.data.model.PlantingDto
import com.example.data.model.PolygonRequest
import com.example.data.model.ProfileTemplateDef
import com.example.data.model.SessionPayload
import com.example.data.model.SpeciesDto
import com.example.data.model.UnitListItem
import com.example.data.model.UnitTypeDto
import com.example.data.model.UpdateGardenRequest
import com.example.data.model.VisitDto
import okhttp3.MultipartBody
import okhttp3.RequestBody
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.PartMap
import retrofit2.http.Path
import retrofit2.http.Query

/**
 * Retrofit contract mirroring every route in `{APP_URL}/api/app`.
 */
interface TerraveApiService {
    @POST("login")
    suspend fun login(@Body body: LoginRequest): Response<ResponseBody>

    @POST("logout")
    suspend fun logout(): Response<DataEnvelope<OkPayload>>

    @GET("me")
    suspend fun me(): Response<ResponseBody>

    @GET("assignments")
    suspend fun getAssignments(
        @Query("page") page: Int = 1,
        @Query("per_page") perPage: Int = 20
    ): Response<PaginatedResponse<UnitListItem>>

    @GET("unit-types")
    suspend fun getUnitTypes(): Response<DataEnvelope<List<UnitTypeDto>>>

    @GET("unit-types/{unit_type}/templates")
    suspend fun getUnitTemplates(
        @Path("unit_type") unitTypeId: String
    ): Response<DataEnvelope<List<ProfileTemplateDef>>>

    @GET("units/search")
    suspend fun searchUnits(
        @Query("unit_type_id") unitTypeId: String?,
        @Query("q") query: String,
        @Query("page") page: Int = 1,
        @Query("per_page") perPage: Int = 20
    ): Response<PaginatedResponse<UnitListItem>>

    @GET("units/{unit}")
    suspend fun getUnitDetailRaw(
        @Path("unit") unitId: String
    ): Response<ResponseBody>

    @GET("units/{unit}/children")
    suspend fun getUnitChildren(
        @Path("unit") unitId: String,
        @Query("page") page: Int = 1,
        @Query("per_page") perPage: Int = 20
    ): Response<PaginatedResponse<UnitListItem>>

    @GET("units/{unit}/gardens")
    suspend fun getUnitGardens(
        @Path("unit") unitId: String,
        @Query("page") page: Int = 1,
        @Query("per_page") perPage: Int = 20
    ): Response<PaginatedResponse<GardenDto>>

    @POST("units")
    suspend fun createUnitJson(@Body body: RequestBody): Response<ResponseBody>

    @Multipart
    @POST("units")
    suspend fun createUnitMultipart(
        @PartMap fields: Map<String, @JvmSuppressWildcards RequestBody>,
        @Part uploads: List<MultipartBody.Part>
    ): Response<ResponseBody>

    @PATCH("units/{unit}")
    suspend fun updateUnitJson(
        @Path("unit") unitId: String,
        @Body body: RequestBody
    ): Response<ResponseBody>

    @Multipart
    @POST("units/{unit}")
    suspend fun updateUnitMultipart(
        @Path("unit") unitId: String,
        @PartMap fields: Map<String, @JvmSuppressWildcards RequestBody>,
        @Part uploads: List<MultipartBody.Part>
    ): Response<ResponseBody>

    @GET("gardens/{garden}")
    suspend fun getGardenDetail(
        @Path("garden") gardenId: String
    ): Response<DataEnvelope<GardenDetailDto>>

    @POST("gardens")
    suspend fun createGarden(
        @Body body: CreateGardenRequest
    ): Response<DataEnvelope<GardenDto>>

    @PATCH("gardens/{garden}")
    suspend fun updateGarden(
        @Path("garden") gardenId: String,
        @Body body: UpdateGardenRequest
    ): Response<DataEnvelope<GardenDto>>

    @POST("gardens/{garden}/polygon")
    suspend fun submitPolygon(
        @Path("garden") gardenId: String,
        @Body body: PolygonRequest
    ): Response<DataEnvelope<GardenDto>>

    @PATCH("gardens/{garden}/polygon")
    suspend fun resubmitPolygon(
        @Path("garden") gardenId: String,
        @Body body: PolygonRequest
    ): Response<DataEnvelope<GardenDto>>

    @GET("species")
    suspend fun getSpecies(
        @Query("q") query: String? = null,
        @Query("page") page: Int = 1,
        @Query("per_page") perPage: Int = 20
    ): Response<PaginatedResponse<SpeciesDto>>

    @POST("gardens/{garden}/plantings")
    suspend fun createPlanting(
        @Path("garden") gardenId: String,
        @Body body: CreatePlantingRequest
    ): Response<DataEnvelope<PlantingDto>>

    @POST("gardens/{garden}/plantings/{planting}/count-updates")
    suspend fun recordCountUpdate(
        @Path("garden") gardenId: String,
        @Path("planting") plantingId: String,
        @Body body: CountUpdateRequest
    ): Response<DataEnvelope<CountUpdateResponse>>

    @POST("gardens/{garden}/visits")
    suspend fun createVisit(
        @Path("garden") gardenId: String,
        @Body body: CreateVisitRequest
    ): Response<DataEnvelope<VisitDto>>

    @POST("gardens/{garden}/monitoring")
    suspend fun createMonitoring(
        @Path("garden") gardenId: String,
        @Body body: CreateMonitoringRequest
    ): Response<DataEnvelope<MonitoringDto>>
}
