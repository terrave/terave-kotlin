package com.example.data.network

import android.content.Context
import android.net.Uri
import com.example.BuildConfig
import com.example.core.AppConfig
import com.example.core.GeoMath
import com.example.core.LatLngPoint
import com.example.data.TerraveRepository
import com.example.data.local.SecureTokenStore
import com.example.data.model.ApiErrorResponse
import com.example.data.model.CountUpdateRequest
import com.example.data.model.CountUpdateResponse
import com.example.data.model.CreateGardenRequest
import com.example.data.model.CreateMonitoringRequest
import com.example.data.model.CreatePlantingRequest
import com.example.data.model.CreateVisitRequest
import com.example.data.model.GardenDetailDto
import com.example.data.model.GardenDto
import com.example.data.model.GeoPolygonDto
import com.example.data.model.LocationValue
import com.example.data.model.LoginRequest
import com.example.data.model.MonitoringDto
import com.example.data.model.PaginatedResponse
import com.example.data.model.PlantingDto
import com.example.data.model.PolygonRequest
import com.example.data.model.ProfileTemplateDef
import com.example.data.model.SaveUnitRequest
import com.example.data.model.ServerCheckResult
import com.example.data.model.SessionPayload
import com.example.data.model.SpeciesDto
import com.example.data.model.UnitDetail
import com.example.data.model.UnitDetailTemplate
import com.example.data.model.UnitFieldValue
import com.example.data.model.UnitIdentifier
import com.example.data.model.UnitListItem
import com.example.data.model.UnitParentRef
import com.example.data.model.UnitTypeDto
import com.example.data.model.UnitTypeRef
import com.example.data.model.UpdateGardenRequest
import com.example.data.model.VisitDto
import com.squareup.moshi.JsonDataException
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.logging.HttpLoggingInterceptor
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

/**
 * Production Retrofit repository calling `{AppConfig.BASE_URL}` (default: `http://10.0.2.2:8000/api/app/`).
 */
class RealTerraveRepository(
    private val context: Context,
    private val tokenStore: SecureTokenStore,
    baseUrl: String = AppConfig.BASE_URL
) : TerraveRepository {

    private val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()

    private val okHttp = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            val original = chain.request()
            val dynamicOrigin = AppConfig.getServerOrigin(context).toHttpUrlOrNull()
            val updatedUrl = if (dynamicOrigin != null) {
                original.url.newBuilder()
                    .scheme(dynamicOrigin.scheme)
                    .host(dynamicOrigin.host)
                    .port(dynamicOrigin.port)
                    .build()
            } else {
                original.url
            }
            val builder = original.newBuilder()
                .url(updatedUrl)
                .header("Accept", "application/json")
            val isLogin = updatedUrl.encodedPath.endsWith("/login")
            val token = tokenStore.readToken()
            if (!isLogin && !token.isNullOrBlank()) {
                builder.header("Authorization", "Bearer $token")
            }
            val orgId = tokenStore.readOrganisationId()
            if (!isLogin && !orgId.isNullOrBlank()) {
                builder.header("X-Organisation-Id", orgId)
            }
            chain.proceed(builder.build())
        }
        .apply {
            if (BuildConfig.DEBUG) {
                addInterceptor(
                    HttpLoggingInterceptor().apply {
                        level = HttpLoggingInterceptor.Level.BASIC
                    }
                )
            }
        }
        .build()

    // Dedicated lightweight client for unauthenticated GET /api/version checks
    private val probeClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .callTimeout(12, TimeUnit.SECONDS)
        .build()

    private val api: TerraveApiService = Retrofit.Builder()
        .baseUrl(baseUrl)
        .client(okHttp)
        .addConverterFactory(MoshiConverterFactory.create(moshi))
        .build()
        .create(TerraveApiService::class.java)

    override fun getStoredToken(): String? = tokenStore.readToken()
    override fun getStoredEmail(): String? = tokenStore.readEmail()

    override suspend fun checkServerVersion(): ServerCheckResult = withContext(Dispatchers.IO) {
        val origin = AppConfig.getServerOrigin(context)
        val url = "$origin/api/version"
        val startedAt = System.currentTimeMillis()
        try {
            val request = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .get()
                .build()
            probeClient.newCall(request).execute().use { response ->
                val elapsed = System.currentTimeMillis() - startedAt
                val body = runCatching { response.body?.string() }.getOrNull()?.trim().orEmpty()
                if (response.isSuccessful) {
                    val summary = extractVersionSummary(body)
                    ServerCheckResult.Reachable(
                        url = url,
                        statusCode = response.code,
                        elapsedMs = elapsed,
                        versionSummary = summary,
                        rawBody = body.take(400).ifBlank { null }
                    )
                } else {
                    val details = buildString {
                        appendLine("GET $url")
                        appendLine("HTTP ${response.code} ${response.message} (${elapsed}ms)")
                        if (body.isNotBlank()) append("Response: ${body.take(500)}")
                    }.trim()
                    ServerCheckResult.Unreachable(
                        url = url,
                        statusCode = response.code,
                        elapsedMs = elapsed,
                        title = "Server replied with HTTP ${response.code}",
                        hint = when (response.code) {
                            404 -> "The server is reachable, but /api/version was not found. Check your server route or base URL."
                            in 500..599 -> "The server is reachable, but returned an internal error. Check your backend logs."
                            else -> "The server responded with an unexpected status code."
                        },
                        technicalDetails = details
                    )
                }
            }
        } catch (e: Exception) {
            val elapsed = System.currentTimeMillis() - startedAt
            val rootMsg = buildExceptionChain(e)
            val details = buildString {
                appendLine("GET $url")
                appendLine("Failed after ${elapsed}ms")
                appendLine("Exception: ${e::class.java.name}")
                append("Message: $rootMsg")
            }.trim()
            ServerCheckResult.Unreachable(
                url = url,
                statusCode = null,
                elapsedMs = elapsed,
                title = shortFailureTitle(e),
                hint = buildTroubleshootingHint(origin, e),
                technicalDetails = details
            )
        }
    }

    override suspend fun login(
        email: String,
        password: String,
        deviceName: String,
        organisationId: String?
    ): SessionPayload {
        val resp = safeCall("POST", "login") {
            api.login(LoginRequest(email.trim(), password, deviceName, organisationId))
        }
        if (!resp.isSuccessful) throw parseError(resp, "POST ${currentApiUrl("login")}")
        val raw = resp.body()?.string()
            ?: throw TerraveApiException(resp.code(), "Empty response body from login.")
        val payload = parseSessionPayload(raw, "POST ${currentApiUrl("login")}", resp.code())
        payload.token?.let { tokenStore.saveSession(it, email.trim(), payload.organisation.id) }
        return payload
    }

    override suspend fun logout() {
        runCatching { api.logout() }
        tokenStore.clear()
    }

    override suspend fun me(): SessionPayload {
        val resp = safeCall("GET", "me") { api.me() }
        if (!resp.isSuccessful) throw parseError(resp, "GET ${currentApiUrl("me")}")
        val raw = resp.body()?.string()
            ?: throw TerraveApiException(resp.code(), "Empty response body from /me.")
        return parseSessionPayload(raw, "GET ${currentApiUrl("me")}", resp.code())
    }

    override suspend fun getUnitTypes(): List<UnitTypeDto> = unwrapEnvelope(safeCall { api.getUnitTypes() })

    override suspend fun getAssignments(page: Int, perPage: Int): PaginatedResponse<UnitListItem> =
        unwrapBody(safeCall { api.getAssignments(page, perPage) })

    override suspend fun getUnitDetail(unitId: String): UnitDetail {
        val resp = safeCall { api.getUnitDetailRaw(unitId) }
        if (!resp.isSuccessful) throw parseError(resp)
        val raw = resp.body()?.string() ?: throw TerraveApiException(resp.code(), "Empty response body.")
        return parseUnitDetailJson(raw)
    }

    override suspend fun getUnitChildren(unitId: String, page: Int, perPage: Int): PaginatedResponse<UnitListItem> =
        unwrapBody(safeCall { api.getUnitChildren(unitId, page, perPage) })

    override suspend fun getUnitGardens(unitId: String, page: Int, perPage: Int): PaginatedResponse<GardenDto> =
        unwrapBody(safeCall { api.getUnitGardens(unitId, page, perPage) })

    override suspend fun searchUnits(
        unitTypeId: String?,
        query: String,
        page: Int,
        perPage: Int
    ): PaginatedResponse<UnitListItem> =
        unwrapBody(safeCall { api.searchUnits(unitTypeId, query, page, perPage) })

    override suspend fun getUnitTemplates(unitTypeId: String): List<ProfileTemplateDef> =
        unwrapEnvelope(safeCall { api.getUnitTemplates(unitTypeId) })

    override suspend fun createUnit(request: SaveUnitRequest): UnitDetail {
        val hasUploads = request.uploadUris.any { it.value.startsWith("content://") }
        val resp = if (hasUploads) {
            val (fields, parts) = buildMultipartPayload(request, includeTypeAndParent = true, isPatchMethod = false)
            safeCall { api.createUnitMultipart(fields, parts) }
        } else {
            val body = buildUnitJsonBody(request, includeTypeAndParent = true)
            safeCall { api.createUnitJson(body) }
        }
        if (!resp.isSuccessful) throw parseError(resp)
        val raw = resp.body()?.string() ?: throw TerraveApiException(resp.code(), "Empty response body.")
        return parseUnitDetailJson(raw)
    }

    override suspend fun updateUnit(unitId: String, request: SaveUnitRequest): UnitDetail {
        val hasUploads = request.uploadUris.any { it.value.startsWith("content://") }
        val resp = if (hasUploads) {
            val (fields, parts) = buildMultipartPayload(request, includeTypeAndParent = false, isPatchMethod = true)
            safeCall { api.updateUnitMultipart(unitId, fields, parts) }
        } else {
            val body = buildUnitJsonBody(request, includeTypeAndParent = false)
            safeCall { api.updateUnitJson(unitId, body) }
        }
        if (!resp.isSuccessful) throw parseError(resp)
        val raw = resp.body()?.string() ?: throw TerraveApiException(resp.code(), "Empty response body.")
        return parseUnitDetailJson(raw)
    }

    override suspend fun getGardenDetail(gardenId: String): GardenDetailDto =
        unwrapEnvelope(safeCall { api.getGardenDetail(gardenId) })

    override suspend fun createGarden(unitId: String, gardenCode: String?, plantedAt: String?): GardenDto =
        unwrapEnvelope(safeCall { api.createGarden(CreateGardenRequest(unitId, gardenCode, plantedAt)) })

    override suspend fun updateGarden(gardenId: String, gardenCode: String, plantedAt: String?): GardenDto =
        unwrapEnvelope(safeCall { api.updateGarden(gardenId, UpdateGardenRequest(gardenCode, plantedAt)) })

    override suspend fun submitPolygon(gardenId: String, points: List<LatLngPoint>): GardenDto =
        unwrapEnvelope(
            safeCall {
                api.submitPolygon(
                    gardenId,
                    PolygonRequest(GeoPolygonDto(coordinates = listOf(GeoMath.toGeoJsonRing(points))))
                )
            }
        )

    override suspend fun resubmitPolygon(gardenId: String, points: List<LatLngPoint>): GardenDto =
        unwrapEnvelope(
            safeCall {
                api.resubmitPolygon(
                    gardenId,
                    PolygonRequest(GeoPolygonDto(coordinates = listOf(GeoMath.toGeoJsonRing(points))))
                )
            }
        )

    override suspend fun getSpecies(query: String?, page: Int, perPage: Int): PaginatedResponse<SpeciesDto> =
        unwrapBody(safeCall { api.getSpecies(query, page, perPage) })

    override suspend fun createPlanting(
        gardenId: String,
        speciesId: String,
        plantedAt: String,
        ageYears: Int,
        plantedCount: Int
    ): PlantingDto = unwrapEnvelope(
        safeCall { api.createPlanting(gardenId, CreatePlantingRequest(speciesId, plantedAt, ageYears, plantedCount)) }
    )

    override suspend fun recordCountUpdate(
        gardenId: String,
        plantingId: String,
        updateType: String,
        treeCount: Int,
        recordedAt: String
    ): CountUpdateResponse = unwrapEnvelope(
        safeCall { api.recordCountUpdate(gardenId, plantingId, CountUpdateRequest(updateType, treeCount, recordedAt)) }
    )

    override suspend fun createVisit(gardenId: String, visitedAt: String, notes: String?): VisitDto =
        unwrapEnvelope(safeCall { api.createVisit(gardenId, CreateVisitRequest(visitedAt, notes)) })

    override suspend fun createMonitoring(
        gardenId: String,
        treeCountAlive: Int,
        treeCountDead: Int,
        healthScore: Int?,
        notes: String?,
        recordedAt: String
    ): MonitoringDto = unwrapEnvelope(
        safeCall { api.createMonitoring(gardenId, CreateMonitoringRequest(treeCountAlive, treeCountDead, healthScore, notes, recordedAt)) }
    )

    override suspend fun getBreadcrumbChain(unitId: String): List<UnitListItem> {
        val chain = mutableListOf<UnitListItem>()
        var cursorId: String? = unitId
        val seen = mutableSetOf<String>()
        while (cursorId != null && seen.add(cursorId)) {
            val detail = getUnitDetail(cursorId)
            chain.add(
                UnitListItem(
                    id = detail.id,
                    code = detail.code,
                    name = detail.name,
                    path = detail.path,
                    parentId = detail.parent?.id,
                    unitType = detail.unitType,
                    childType = detail.childType,
                    hasChildren = detail.childrenCount > 0,
                    childrenCount = detail.childrenCount,
                    gardensCount = detail.gardensCount,
                    createdAt = detail.createdAt
                )
            )
            cursorId = detail.parent?.id
        }
        return chain.reversed()
    }

    // --- JSON / Multipart builders & tolerant unit detail parser ---

    private fun buildUnitJsonBody(req: SaveUnitRequest, includeTypeAndParent: Boolean): RequestBody {
        val root = JSONObject()
        if (includeTypeAndParent) {
            req.unitTypeId?.let { root.put("unit_type_id", it) }
            req.parentId?.let { root.put("parent_id", it) }
        }
        root.put("name", req.name)
        root.put("code", req.code ?: JSONObject.NULL)
        val profile = JSONObject()
        req.profile.forEach { (k, v) -> profile.put(k, v) }
        root.put("profile", profile)
        val locations = JSONObject()
        req.locations.forEach { (k, loc) ->
            locations.put(k, JSONObject().put("lat", loc.lat).put("lng", loc.lng))
        }
        root.put("locations", locations)
        return root.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
    }

    private fun buildMultipartPayload(
        req: SaveUnitRequest,
        includeTypeAndParent: Boolean,
        isPatchMethod: Boolean
    ): Pair<Map<String, RequestBody>, List<MultipartBody.Part>> {
        val text = "text/plain".toMediaType()
        val fields = linkedMapOf<String, RequestBody>()
        if (isPatchMethod) fields["_method"] = "PATCH".toRequestBody(text)
        if (includeTypeAndParent) {
            req.unitTypeId?.let { fields["unit_type_id"] = it.toRequestBody(text) }
            req.parentId?.let { fields["parent_id"] = it.toRequestBody(text) }
        }
        fields["name"] = req.name.toRequestBody(text)
        req.code?.let { fields["code"] = it.toRequestBody(text) }
        req.profile.forEach { (k, v) -> fields["profile[$k]"] = v.toRequestBody(text) }
        req.locations.forEach { (k, loc) ->
            fields["locations[$k][lat]"] = loc.lat.toString().toRequestBody(text)
            fields["locations[$k][lng]"] = loc.lng.toString().toRequestBody(text)
        }
        val parts = mutableListOf<MultipartBody.Part>()
        req.uploadUris.forEach { (fieldId, uriStr) ->
            if (!uriStr.startsWith("content://")) return@forEach
            val uri = Uri.parse(uriStr)
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return@forEach
            val mime = context.contentResolver.getType(uri) ?: "application/octet-stream"
            val name = req.uploadLabels[fieldId] ?: "upload_${fieldId.take(6)}"
            parts.add(
                MultipartBody.Part.createFormData(
                    "uploads[$fieldId]",
                    name,
                    bytes.toRequestBody(mime.toMediaType())
                )
            )
        }
        return fields to parts
    }

    private fun parseUnitDetailJson(rawJson: String): UnitDetail {
        val data = JSONObject(rawJson).getJSONObject("data")
        val parentObj = data.optJSONObject("parent")
        val typeObj = data.getJSONObject("unit_type")
        val childTypeObj = data.optJSONObject("child_type")
        val templatesArr = data.optJSONArray("templates") ?: JSONArray()
        val templates = buildList {
            for (i in 0 until templatesArr.length()) {
                val tObj = templatesArr.getJSONObject(i)
                val fArr = tObj.optJSONArray("fields") ?: JSONArray()
                val fields = buildList {
                    for (j in 0 until fArr.length()) {
                        val f = fArr.getJSONObject(j)
                        val fType = f.optString("field_type", "text")
                        val loc = if (fType == "location") {
                            f.optJSONObject("value")?.let {
                                LocationValue(it.optDouble("lat"), it.optDouble("lng"))
                            }
                        } else null
                        val textVal = if (fType == "location" || f.isNull("value")) null else f.opt("value")?.toString()
                        val rawUrl = if (f.isNull("url")) null else f.optString("url").takeIf { it.isNotBlank() }
                        val resolvedUrl = rawUrl?.let {
                            if (it.startsWith("/")) "${AppConfig.getServerOrigin(context)}$it" else it
                        }
                        add(
                            UnitFieldValue(
                                id = f.getString("id"),
                                fieldName = f.optString("field_name"),
                                fieldType = fType,
                                textValue = textVal,
                                locationValue = loc,
                                url = resolvedUrl,
                                isIdentifier = f.optBoolean("is_identifier", false)
                            )
                        )
                    }
                }
                add(UnitDetailTemplate(tObj.getString("id"), tObj.optString("name"), fields))
            }
        }
        val identifiersArr = data.optJSONArray("identifiers")
        val identifiers = if (identifiersArr != null) {
            buildList {
                for (i in 0 until identifiersArr.length()) {
                    val obj = identifiersArr.optJSONObject(i) ?: continue
                    val fn = obj.optString("field_name")
                    val v = obj.optString("value")
                    if (fn.isNotBlank() && v.isNotBlank()) add(UnitIdentifier(fn, v))
                }
            }
        } else {
            templates.flatMap { it.fields }
                .filter { it.isIdentifier && !it.textValue.isNullOrBlank() }
                .map { UnitIdentifier(it.fieldName, it.textValue.orEmpty()) }
        }
        return UnitDetail(
            id = data.getString("id"),
            code = data.optString("code"),
            name = data.optString("name"),
            path = data.optString("path"),
            parent = parentObj?.let { UnitParentRef(it.getString("id"), it.optString("code"), it.optString("name")) },
            unitType = parseUnitTypeRef(typeObj),
            childType = childTypeObj?.let { parseUnitTypeRef(it) },
            childrenCount = data.optInt("children_count", 0),
            gardensCount = data.optInt("gardens_count", 0),
            createdAt = data.optString("created_at"),
            templates = templates,
            identifiers = identifiers
        )
    }

    private fun parseUnitTypeRef(obj: JSONObject) = UnitTypeRef(
        id = obj.getString("id"),
        name = obj.optString("name"),
        pluralName = obj.optString("plural_name"),
        icon = obj.optString("icon", "hexagon"),
        levelOrder = obj.optInt("level_order", 1)
    )

    private fun currentApiUrl(path: String): String =
        "${AppConfig.getServerOrigin(context)}/api/app/${path.trimStart('/')}"

    private fun extractVersionSummary(body: String): String {
        if (body.isBlank()) return "Connected (empty body)"
        return runCatching {
            val json = JSONObject(body)
            val target = json.optJSONObject("data") ?: json
            val version = listOf("version", "api_version", "app_version")
                .firstNotNullOfOrNull { key -> target.optString(key).takeIf { it.isNotBlank() && it != "null" } }
            val name = listOf("name", "app", "service")
                .firstNotNullOfOrNull { key -> target.optString(key).takeIf { it.isNotBlank() && it != "null" } }
            when {
                name != null && version != null -> "$name v$version"
                version != null -> "API v$version"
                else -> body.take(80)
            }
        }.getOrElse { body.take(80) }
    }

    private fun parseSessionPayload(rawJson: String, requestLabel: String, httpCode: Int): SessionPayload {
        return try {
            val root = JSONObject(rawJson)
            val data = root.optJSONObject("data") ?: root
            // Support assignments as either a JSON array OR a Laravel paginator object { "data": [...] }
            val assignmentsArray: JSONArray = when (val rawAssignments = data.opt("assignments")) {
                is JSONArray -> rawAssignments
                is JSONObject -> rawAssignments.optJSONArray("data") ?: JSONArray()
                else -> JSONArray()
            }
            val normalised = JSONObject(data.toString()).apply {
                put("assignments", assignmentsArray)
                if (!has("unit_types") || isNull("unit_types")) put("unit_types", JSONArray())
                if (!has("can_collect") || isNull("can_collect")) {
                    put("can_collect", optString("role", "field-officer") != "analyst")
                }
            }
            moshi.adapter(SessionPayload::class.java).fromJson(normalised.toString())
                ?: throw TerraveApiException(
                    httpCode,
                    "Unexpected session response format.",
                    technicalDetails = "$requestLabel\nHTTP $httpCode\nBody: ${rawJson.take(500)}"
                )
        } catch (e: TerraveApiException) {
            throw e
        } catch (e: Exception) {
            throw TerraveApiException(
                httpCode,
                "Could not parse server response (${e::class.java.simpleName}: ${e.message ?: "unknown"}).",
                technicalDetails = buildString {
                    appendLine(requestLabel)
                    appendLine("HTTP $httpCode")
                    appendLine("Parse error: ${e::class.java.name}: ${e.message}")
                    append("Body: ${rawJson.take(500)}")
                }.trim()
            )
        }
    }

    private suspend fun <T> safeCall(
        method: String = "REQUEST",
        path: String = "",
        block: suspend () -> T
    ): T {
        val startedAt = System.currentTimeMillis()
        val url = if (path.isNotBlank()) currentApiUrl(path) else "${AppConfig.getServerOrigin(context)}/api/app/"
        return try {
            block()
        } catch (e: TerraveApiException) {
            throw e
        } catch (e: IOException) {
            val elapsed = System.currentTimeMillis() - startedAt
            val origin = AppConfig.getServerOrigin(context)
            val title = shortFailureTitle(e)
            val hint = buildTroubleshootingHint(origin, e)
            val details = buildString {
                appendLine("$method $url")
                appendLine("Failed after ${elapsed}ms")
                appendLine("Exception: ${e::class.java.name}")
                appendLine("Message: ${buildExceptionChain(e)}")
                append("Hint: $hint")
            }.trim()
            throw TerraveApiException(
                statusCode = 0,
                message = "$title — $url (${e.message?.takeIf { it.isNotBlank() } ?: e::class.java.simpleName})",
                technicalDetails = details
            )
        } catch (e: JsonDataException) {
            val elapsed = System.currentTimeMillis() - startedAt
            throw TerraveApiException(
                statusCode = 0,
                message = "Invalid JSON from server: ${e.message ?: e::class.java.simpleName}",
                technicalDetails = "$method $url\nFailed after ${elapsed}ms\n${e::class.java.name}: ${e.message}"
            )
        } catch (e: JSONException) {
            val elapsed = System.currentTimeMillis() - startedAt
            throw TerraveApiException(
                statusCode = 0,
                message = "Invalid JSON from server: ${e.message ?: e::class.java.simpleName}",
                technicalDetails = "$method $url\nFailed after ${elapsed}ms\n${e::class.java.name}: ${e.message}"
            )
        }
    }

    private fun shortFailureTitle(e: Throwable): String = when (e) {
        is SocketTimeoutException -> "Connection timed out"
        is ConnectException -> "Connection refused"
        is UnknownHostException -> "Host not found"
        else -> e::class.java.simpleName.ifBlank { "Network error" }
    }

    private fun buildExceptionChain(e: Throwable): String {
        val parts = mutableListOf<String>()
        var cursor: Throwable? = e
        var depth = 0
        while (cursor != null && depth < 4) {
            val msg = cursor.message?.takeIf { it.isNotBlank() } ?: cursor::class.java.simpleName
            if (parts.isEmpty() || parts.last() != msg) {
                parts.add(if (depth == 0) msg else "caused by ${cursor::class.java.simpleName}: $msg")
            }
            cursor = cursor.cause
            depth += 1
        }
        return parts.joinToString(" | ")
    }

    private fun buildTroubleshootingHint(origin: String, e: Throwable): String {
        val isEmulatorAlias = origin.contains("10.0.2.2")
        val isLoopback = origin.contains("127.0.0.1") || origin.contains("localhost")
        return when {
            e is SocketTimeoutException && isEmulatorAlias ->
                "On a physical phone, 10.0.2.2 cannot reach your PC — use your PC's LAN IP (e.g. http://192.168.1.x:8000) or adb reverse with 127.0.0.1. On an emulator, confirm the server is running on port 8000 and not blocked by a firewall."
            e is SocketTimeoutException ->
                "The host did not reply before timeout. Confirm the server is running, bound to 0.0.0.0 (not only 127.0.0.1), and allowed through your firewall."
            e is ConnectException && isLoopback ->
                "On Android, localhost/127.0.0.1 points to the device itself unless `adb reverse tcp:8000 tcp:8000` is active."
            e is ConnectException ->
                "No process accepted the connection on that host/port. Confirm the backend is running and listening on the port in the URL."
            e is UnknownHostException ->
                "DNS could not resolve the host. Check the URL spelling or device network connection."
            e.message?.contains("CLEARTEXT", ignoreCase = true) == true ->
                "Android blocked plain http:// traffic. Use the debug build or https://."
            else ->
                "Check the URL, port, server logs, and try opening $origin/api/version in the device browser."
        }
    }

    private fun <T> unwrapEnvelope(response: Response<com.example.data.model.DataEnvelope<T>>): T {
        if (!response.isSuccessful) throw parseError(response)
        return response.body()?.data ?: throw TerraveApiException(response.code(), "Empty response body.")
    }

    private fun <T> unwrapBody(response: Response<T>): T {
        if (!response.isSuccessful) throw parseError(response)
        return response.body() ?: throw TerraveApiException(response.code(), "Empty response body.")
    }

    private fun parseError(response: Response<*>, requestLabel: String? = null): TerraveApiException {
        val raw = runCatching { response.errorBody()?.string() }.getOrNull()?.trim()
        val reqLine = requestLabel ?: "${response.raw().request.method} ${response.raw().request.url}"
        val tech = buildString {
            appendLine(reqLine)
            appendLine("HTTP ${response.code()} ${response.message()}")
            if (!raw.isNullOrBlank()) append("Body: ${raw.take(600)}")
        }.trim()
        if (!raw.isNullOrBlank()) {
            val parsed = runCatching { moshi.adapter(ApiErrorResponse::class.java).fromJson(raw) }.getOrNull()
            if (parsed != null) {
                return TerraveApiException(
                    statusCode = response.code(),
                    message = parsed.message,
                    fieldErrors = parsed.errors,
                    technicalDetails = tech,
                    organisations = parsed.organisations
                )
            }
        }
        val fallback = when (response.code()) {
            401 -> "Session expired. Please sign in again."
            403 -> "You do not have access to this organisation."
            404 -> "Record not found in your assigned area."
            422 -> "Please review the highlighted fields."
            429 -> "Too many login attempts. Please wait a moment and try again."
            else -> "Request failed (HTTP ${response.code()} ${response.message()})."
        }
        return TerraveApiException(response.code(), fallback, technicalDetails = tech)
    }
}
