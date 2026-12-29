package com.example.data.mock

import android.content.Context
import com.example.core.DateUtils
import com.example.core.GeoMath
import com.example.core.LatLngPoint
import com.example.data.TerraveRepository
import com.example.data.local.SecureTokenStore
import com.example.data.model.CountUpdateResponse
import com.example.data.model.CreatorRef
import com.example.data.model.DataEnvelope
import com.example.data.model.GardenDetailDto
import com.example.data.model.GardenDto
import com.example.data.model.GardenStatsDto
import com.example.data.model.GardenUnitRef
import com.example.data.model.GeoPointDto
import com.example.data.model.GeoPolygonDto
import com.example.data.model.LocationValue
import com.example.data.model.MonitoringDto
import com.example.data.model.OrganisationDto
import com.example.data.model.PaginatedResponse
import com.example.data.model.PlantingDto
import com.example.data.model.PolygonDto
import com.example.data.model.ProfileTemplateDef
import com.example.data.model.SaveUnitRequest
import com.example.data.model.SessionPayload
import com.example.data.model.SpeciesDto
import com.example.data.model.SpeciesRef
import com.example.data.model.TemplateFieldDef
import com.example.data.model.UnitDetail
import com.example.data.model.UnitDetailTemplate
import com.example.data.model.UnitFieldValue
import com.example.data.model.UnitIdentifier
import com.example.data.model.UnitListItem
import com.example.data.model.UnitParentRef
import com.example.data.model.UnitTypeDto
import com.example.data.model.UnitTypeRef
import com.example.data.model.UserDto
import com.example.data.model.VisitDto
import com.example.data.network.TerraveApiException
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.delay
import java.util.UUID

/**
 * Contract-faithful mock backend backed by `assets/fixtures/app/`.
 * Enforces Authorization token checks (401), subtree scoping (404),
 * validation maps (422), sequential code allocation, manual leaf IDs,
 * conditional template fields, and flagged-only polygon resubmission.
 */
class MockTerraveRepository(
    private val context: Context,
    private val tokenStore: SecureTokenStore
) : TerraveRepository {

    private val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()

    private val organisation = OrganisationDto(
        id = "019c99cf-4666-7244-afd6-6391b5c07166",
        name = "Acacia Forestry",
        slug = "acacia-forestry"
    )

    private data class AccountRecord(
        val user: UserDto,
        val password: String,
        val role: String,
        val assignedRootIds: List<String>,
        val isOrgWideManager: Boolean = false
    )

    private val accounts = mapOf(
        "field@terrave.test" to AccountRecord(
            user = UserDto(12, "Amina N.", "field@terrave.test"),
            password = "password",
            role = "field-officer",
            assignedRootIds = listOf(PAR_KABEMBE_ID, PAR_KIZIBA_ID)
        ),
        "manager@terrave.test" to AccountRecord(
            user = UserDto(3, "David K.", "manager@terrave.test"),
            password = "password",
            role = "manager",
            assignedRootIds = listOf(REG_CENTRAL_ID),
            isOrgWideManager = true
        ),
        "empty@terrave.test" to AccountRecord(
            user = UserDto(19, "Samuel O.", "empty@terrave.test"),
            password = "password",
            role = "field-officer",
            assignedRootIds = emptyList()
        )
    )

    private val activeTokens = mutableMapOf<String, AccountRecord>()

    private data class StoredUnit(
        val id: String,
        var code: String,
        var name: String,
        val path: String,
        val parentId: String?,
        val unitTypeId: String,
        val createdAt: String,
        val profile: MutableMap<String, String> = mutableMapOf(),
        val locations: MutableMap<String, LocationValue> = mutableMapOf(),
        val uploadUrls: MutableMap<String, String> = mutableMapOf()
    )

    private data class StoredGarden(
        var dto: GardenDto,
        val plantings: MutableList<PlantingDto> = mutableListOf(),
        val visits: MutableList<VisitDto> = mutableListOf(),
        val monitoring: MutableList<MonitoringDto> = mutableListOf()
    )

    private val unitTypes: MutableList<UnitTypeDto>
    private val speciesList: List<SpeciesDto>
    private val templatesByType: Map<String, List<ProfileTemplateDef>>
    private val units = linkedMapOf<String, StoredUnit>()
    private val gardens = linkedMapOf<String, StoredGarden>()
    private val codeCounters = mutableMapOf(
        TYPE_REGION_ID to 2,
        TYPE_DISTRICT_ID to 2,
        TYPE_SUBCOUNTY_ID to 3,
        TYPE_PARISH_ID to 7,
        TYPE_GROUP_ID to 15
    )
    private var gardenCounter = 4820

    init {
        unitTypes = loadUnitTypes().toMutableList()
        speciesList = loadSpecies()
        templatesByType = buildTemplates()
        seedUnits()
        seedGardens()

        // Rehydrate mock token mapping if a session token was persisted across app restart
        val storedToken = tokenStore.readToken()
        val storedEmail = tokenStore.readEmail()
        if (!storedToken.isNullOrBlank() && !storedEmail.isNullOrBlank()) {
            accounts[storedEmail]?.let { activeTokens[storedToken] = it }
        }
    }

    override fun getStoredToken(): String? = tokenStore.readToken()
    override fun getStoredEmail(): String? = tokenStore.readEmail()

    override suspend fun checkServerVersion() = com.example.data.model.ServerCheckResult.Reachable(
        url = "mock://fixtures/api/version",
        statusCode = 200,
        elapsedMs = 12L,
        versionSummary = "Mock API (fixtures)",
        rawBody = """{"version":"mock"}"""
    )

    override suspend fun login(
        email: String,
        password: String,
        deviceName: String,
        organisationId: String?
    ): SessionPayload {
        delay(220)
        val cleanEmail = email.trim().lowercase()
        val errors = mutableMapOf<String, MutableList<String>>()
        if (cleanEmail.isBlank()) {
            errors.getOrPut("email") { mutableListOf() }.add("The email field is required.")
        }
        if (password.isBlank()) {
            errors.getOrPut("password") { mutableListOf() }.add("The password field is required.")
        }
        if (errors.isNotEmpty()) {
            throw TerraveApiException(422, errors.values.first().first(), errors)
        }
        val account = accounts[cleanEmail]
        if (account == null || account.password != password) {
            throw TerraveApiException(
                422,
                "The provided credentials do not match our records.",
                mapOf("email" to listOf("Invalid email or password."))
            )
        }
        val token = "1|terrave-mock-${account.user.id}-${UUID.randomUUID().toString().take(8)}"
        activeTokens[token] = account
        tokenStore.saveSession(token, cleanEmail, organisation.id)
        return buildSessionPayload(account, token)
    }

    override suspend fun logout() {
        delay(120)
        tokenStore.readToken()?.let { activeTokens.remove(it) }
        tokenStore.clear()
    }

    override suspend fun me(): SessionPayload {
        delay(140)
        val account = requireAuth()
        return buildSessionPayload(account, token = null)
    }

    override suspend fun getUnitTypes(): List<UnitTypeDto> {
        requireAuth()
        return unitTypes.sortedByDescending { it.levelOrder }
    }

    override suspend fun getAssignments(page: Int, perPage: Int): PaginatedResponse<UnitListItem> {
        delay(160)
        val account = requireAuth()
        val roots = account.assignedRootIds.mapNotNull { units[it]?.toListItem() }
        return paginate(roots, page, perPage)
    }

    override suspend fun getUnitDetail(unitId: String): UnitDetail {
        delay(140)
        val account = requireAuth()
        val stored = requireUnitInScope(account, unitId)
        return stored.toDetail()
    }

    override suspend fun getUnitChildren(unitId: String, page: Int, perPage: Int): PaginatedResponse<UnitListItem> {
        delay(140)
        val account = requireAuth()
        val parent = requireUnitInScope(account, unitId)
        val type = findType(parent.unitTypeId)
        if (type.isLeaf) return paginate(emptyList(), page, perPage)
        val children = units.values
            .filter { it.parentId == unitId }
            .map { it.toListItem() }
        return paginate(children, page, perPage)
    }

    override suspend fun getUnitGardens(unitId: String, page: Int, perPage: Int): PaginatedResponse<GardenDto> {
        delay(140)
        val account = requireAuth()
        val unit = requireUnitInScope(account, unitId)
        val type = findType(unit.unitTypeId)
        if (!type.isLeaf) {
            throw TerraveApiException(404, "Gardens are only available on leaf units.")
        }
        val list = gardens.values
            .filter { it.dto.unit.id == unitId }
            .map { it.withUpdatedSummary() }
        return paginate(list, page, perPage)
    }

    override suspend fun searchUnits(
        unitTypeId: String?,
        query: String,
        page: Int,
        perPage: Int
    ): PaginatedResponse<UnitListItem> {
        delay(180)
        val account = requireAuth()
        val q = query.trim()
        if (q.length < 2) {
            throw TerraveApiException(
                422,
                "Search query must be at least 2 characters.",
                mapOf("q" to listOf("Enter at least 2 characters."))
            )
        }
        val lower = q.lowercase()
        val matches = units.values.filter { unit ->
            isUnitInScope(account, unit.id) &&
                (unitTypeId.isNullOrBlank() || unit.unitTypeId == unitTypeId) &&
                (unit.name.lowercase().contains(lower) ||
                    unit.code.lowercase().contains(lower) ||
                    unit.profile.values.any { it.lowercase().contains(lower) })
        }.map { it.toListItem() }
        return paginate(matches, page, perPage)
    }

    override suspend fun getUnitTemplates(unitTypeId: String): List<ProfileTemplateDef> {
        delay(110)
        requireAuth()
        return templatesByType[unitTypeId] ?: emptyList()
    }

    override suspend fun createUnit(request: SaveUnitRequest): UnitDetail {
        delay(240)
        val account = requireAuth()
        val parentId = request.parentId
            ?: throw TerraveApiException(
                422,
                "A parent unit is required.",
                mapOf("parent_id" to listOf("Creating a root unit is not allowed."))
            )
        val parent = requireUnitInScope(account, parentId)
        val parentType = findType(parent.unitTypeId)
        val childTypeId = parentType.childTypeId
            ?: throw TerraveApiException(422, "This unit cannot have child units.")
        if (request.unitTypeId != childTypeId) {
            throw TerraveApiException(422, "Invalid child unit type for this parent.")
        }

        val childType = findType(childTypeId)
        val templates = templatesByType[childTypeId].orEmpty()
        validateUnitFields(childType, request, templates, existingUnitId = null)

        val allocatedCode = if (!childType.codePrefix.isNullOrBlank() && request.code.isNullOrBlank()) {
            val next = codeCounters.getOrDefault(childTypeId, 1)
            codeCounters[childTypeId] = next + 1
            refreshTypePreview(childTypeId, next + 1)
            "${childType.codePrefix}-${next.toString().padStart(childType.codePadding, '0')}"
        } else {
            request.code?.trim()?.ifBlank { "UNIT-${UUID.randomUUID().toString().take(4).uppercase()}" }
                ?: "UNIT-${UUID.randomUUID().toString().take(4).uppercase()}"
        }

        val newId = UUID.randomUUID().toString()
        val identifierName = templates.flatMap { it.fields }
            .firstOrNull { it.isIdentifier && !it.fieldName.endsWith("ID", ignoreCase = true) }
            ?.let { request.profile[it.id] }
            ?.takeIf { it.isNotBlank() }
        val finalName = request.name.ifBlank { identifierName ?: allocatedCode }
        val slug = finalName.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')

        val stored = StoredUnit(
            id = newId,
            code = allocatedCode,
            name = finalName,
            path = "${parent.path}/$slug",
            parentId = parent.id,
            unitTypeId = childTypeId,
            createdAt = DateUtils.nowIsoTimestamp(),
            profile = request.profile.toMutableMap(),
            locations = request.locations.toMutableMap(),
            uploadUrls = (request.uploadUris + request.uploadLabels.filterKeys { !request.uploadUris.containsKey(it) }).toMutableMap()
        )
        // Ensure code identifier stays aligned if server allocated it
        if (!childType.codePrefix.isNullOrBlank() && request.code.isNullOrBlank()) {
            templates.flatMap { it.fields }
                .firstOrNull { it.isIdentifier && it.fieldName.endsWith("ID", ignoreCase = true) }
                ?.let { stored.profile[it.id] = allocatedCode }
        }
        units[newId] = stored
        return stored.toDetail()
    }

    override suspend fun updateUnit(unitId: String, request: SaveUnitRequest): UnitDetail {
        delay(220)
        val account = requireAuth()
        val stored = requireUnitInScope(account, unitId)
        val type = findType(stored.unitTypeId)
        val templates = templatesByType[stored.unitTypeId].orEmpty()
        validateUnitFields(type, request, templates, existingUnitId = unitId)

        if (!request.code.isNullOrBlank() && type.codePrefix.isNullOrBlank()) {
            stored.code = request.code.trim()
        }
        val identifierName = templates.flatMap { it.fields }
            .firstOrNull { it.isIdentifier && !it.fieldName.endsWith("ID", ignoreCase = true) }
            ?.let { request.profile[it.id] }
            ?.takeIf { it.isNotBlank() }
        stored.name = request.name.ifBlank { identifierName ?: stored.name }
        stored.profile.putAll(request.profile)
        stored.locations.putAll(request.locations)
        request.uploadUris.forEach { (k, v) -> stored.uploadUrls[k] = v }
        request.uploadLabels.forEach { (k, v) ->
            if (!request.uploadUris.containsKey(k) && v.isNotBlank()) {
                stored.uploadUrls[k] = v
            }
        }
        return stored.toDetail()
    }

    override suspend fun getGardenDetail(gardenId: String): GardenDetailDto {
        delay(140)
        val account = requireAuth()
        val stored = gardens[gardenId] ?: throw TerraveApiException(404, "Garden not found.")
        requireUnitInScope(account, stored.dto.unit.id)
        return stored.toDetailDto()
    }

    override suspend fun createGarden(unitId: String, gardenCode: String?, plantedAt: String?): GardenDto {
        delay(200)
        val account = requireAuth()
        val unit = requireUnitInScope(account, unitId)
        val type = findType(unit.unitTypeId)
        if (!type.isLeaf) {
            throw TerraveApiException(404, "Gardens can only be added to leaf units.")
        }
        val code = gardenCode?.trim()?.takeIf { it.isNotBlank() } ?: run {
            gardenCounter += 1
            "GRD-K${gardenCounter}"
        }
        val id = UUID.randomUUID().toString()
        val loc = unit.locations.values.firstOrNull()
        val center = loc?.let { GeoPointDto(coordinates = listOf(it.lng, it.lat)) }
            ?: GeoPointDto(coordinates = listOf(32.5825, 0.3476))
        val dto = GardenDto(
            id = id,
            gardenCode = code,
            status = "draft",
            plantedAt = plantedAt?.takeIf { it.isNotBlank() }?.let { "${it}T00:00:00Z" },
            verifiedAt = null,
            createdAt = DateUtils.nowIsoTimestamp(),
            centerpoint = center,
            unit = GardenUnitRef(unit.id, unit.code, unit.name, type.name),
            polygon = null,
            plantedCountSummary = 0
        )
        gardens[id] = StoredGarden(dto = dto)
        return dto
    }

    override suspend fun updateGarden(gardenId: String, gardenCode: String, plantedAt: String?): GardenDto {
        delay(180)
        val account = requireAuth()
        val stored = gardens[gardenId] ?: throw TerraveApiException(404, "Garden not found.")
        requireUnitInScope(account, stored.dto.unit.id)
        if (gardenCode.isBlank()) {
            throw TerraveApiException(
                422,
                "The garden code field is required.",
                mapOf("garden_code" to listOf("Garden code cannot be empty."))
            )
        }
        stored.dto = stored.dto.copy(
            gardenCode = gardenCode.trim(),
            plantedAt = plantedAt?.takeIf { it.isNotBlank() }?.let { "${it}T00:00:00Z" }
        )
        return stored.withUpdatedSummary()
    }

    override suspend fun submitPolygon(gardenId: String, points: List<LatLngPoint>): GardenDto {
        delay(220)
        val account = requireAuth()
        val stored = gardens[gardenId] ?: throw TerraveApiException(404, "Garden not found.")
        requireUnitInScope(account, stored.dto.unit.id)
        if (points.size < 3) {
            throw TerraveApiException(422, "At least 3 boundary points are required.")
        }
        val ring = GeoMath.toGeoJsonRing(points)
        val area = GeoMath.calculateAreaHectares(points)
        val centroid = GeoMath.centroid(points)
        val polygon = PolygonDto(
            id = UUID.randomUUID().toString(),
            geometry = GeoPolygonDto(coordinates = listOf(ring)),
            areaHectares = area,
            status = "pending",
            createdAt = DateUtils.nowIsoTimestamp(),
            flagReason = null
        )
        stored.dto = stored.dto.copy(
            polygon = polygon,
            centerpoint = centroid?.let { GeoPointDto(coordinates = listOf(it.lng, it.lat)) } ?: stored.dto.centerpoint
        )
        return stored.withUpdatedSummary()
    }

    override suspend fun resubmitPolygon(gardenId: String, points: List<LatLngPoint>): GardenDto {
        delay(220)
        val account = requireAuth()
        val stored = gardens[gardenId] ?: throw TerraveApiException(404, "Garden not found.")
        requireUnitInScope(account, stored.dto.unit.id)
        if (stored.dto.polygon?.status != "flagged") {
            throw TerraveApiException(
                422,
                "Polygon can only be resubmitted when the latest polygon is flagged."
            )
        }
        return submitPolygon(gardenId, points)
    }

    override suspend fun getSpecies(query: String?, page: Int, perPage: Int): PaginatedResponse<SpeciesDto> {
        delay(90)
        requireAuth()
        val q = query?.trim()?.lowercase().orEmpty()
        val filtered = if (q.isBlank()) speciesList else {
            speciesList.filter {
                it.commonName.lowercase().contains(q) ||
                    it.scientificName.lowercase().contains(q) ||
                    it.genus.lowercase().contains(q)
            }
        }
        return paginate(filtered, page, perPage)
    }

    override suspend fun createPlanting(
        gardenId: String,
        speciesId: String,
        plantedAt: String,
        ageYears: Int,
        plantedCount: Int
    ): PlantingDto {
        delay(180)
        val account = requireAuth()
        val stored = gardens[gardenId] ?: throw TerraveApiException(404, "Garden not found.")
        requireUnitInScope(account, stored.dto.unit.id)
        val species = speciesList.find { it.id == speciesId }
            ?: throw TerraveApiException(422, "Select a valid species.", mapOf("species_id" to listOf("Species is required.")))
        if (plantedCount <= 0) {
            throw TerraveApiException(422, "Planted count must be greater than zero.", mapOf("planted_count" to listOf("Enter a count > 0.")))
        }
        val planting = PlantingDto(
            id = UUID.randomUUID().toString(),
            plantedAt = "${plantedAt}T00:00:00Z",
            ageYears = ageYears.coerceAtLeast(0),
            plantedCount = plantedCount,
            establishedCount = plantedCount,
            species = SpeciesRef(species.id, species.scientificName, species.commonName)
        )
        stored.plantings.add(0, planting)
        return planting
    }

    override suspend fun recordCountUpdate(
        gardenId: String,
        plantingId: String,
        updateType: String,
        treeCount: Int,
        recordedAt: String
    ): CountUpdateResponse {
        delay(160)
        val account = requireAuth()
        val stored = gardens[gardenId] ?: throw TerraveApiException(404, "Garden not found.")
        requireUnitInScope(account, stored.dto.unit.id)
        val idx = stored.plantings.indexOfFirst { it.id == plantingId }
        if (idx < 0) throw TerraveApiException(404, "Planting not found.")
        if (treeCount < 0) {
            throw TerraveApiException(422, "Tree count cannot be negative.", mapOf("tree_count" to listOf("Must be 0 or greater.")))
        }
        val existing = stored.plantings[idx]
        stored.plantings[idx] = if (updateType == "planted") {
            existing.copy(plantedCount = treeCount)
        } else {
            existing.copy(establishedCount = treeCount)
        }
        return CountUpdateResponse(
            id = UUID.randomUUID().toString(),
            updateType = updateType,
            treeCount = treeCount,
            recordedAt = "${recordedAt}T00:00:00Z"
        )
    }

    override suspend fun createVisit(gardenId: String, visitedAt: String, notes: String?): VisitDto {
        delay(160)
        val account = requireAuth()
        val stored = gardens[gardenId] ?: throw TerraveApiException(404, "Garden not found.")
        requireUnitInScope(account, stored.dto.unit.id)
        val visit = VisitDto(
            id = UUID.randomUUID().toString(),
            visitedAt = "${visitedAt}T00:00:00Z",
            notes = notes?.trim()?.takeIf { it.isNotBlank() },
            creator = CreatorRef(account.user.id, account.user.name)
        )
        stored.visits.add(0, visit)
        return visit
    }

    override suspend fun createMonitoring(
        gardenId: String,
        treeCountAlive: Int,
        treeCountDead: Int,
        healthScore: Int?,
        notes: String?,
        recordedAt: String
    ): MonitoringDto {
        delay(160)
        val account = requireAuth()
        val stored = gardens[gardenId] ?: throw TerraveApiException(404, "Garden not found.")
        requireUnitInScope(account, stored.dto.unit.id)
        if (healthScore != null && healthScore !in 1..5) {
            throw TerraveApiException(422, "Health score must be 1 to 5.", mapOf("health_score" to listOf("Pick a score from 1 to 5.")))
        }
        val record = MonitoringDto(
            id = UUID.randomUUID().toString(),
            treeCountAlive = treeCountAlive.coerceAtLeast(0),
            treeCountDead = treeCountDead.coerceAtLeast(0),
            healthScore = healthScore,
            notes = notes?.trim()?.takeIf { it.isNotBlank() },
            recordedAt = "${recordedAt}T00:00:00Z"
        )
        stored.monitoring.add(0, record)
        return record
    }

    override suspend fun getBreadcrumbChain(unitId: String): List<UnitListItem> {
        val account = requireAuth()
        val chain = mutableListOf<UnitListItem>()
        var cursor: StoredUnit? = units[unitId]
        val rootIds = account.assignedRootIds.toSet()
        while (cursor != null) {
            chain.add(cursor.toListItem())
            if (cursor.id in rootIds) break
            cursor = cursor.parentId?.let { units[it] }
        }
        return chain.reversed()
    }

    // --- Validation & Scoping helpers ---

    private fun requireAuth(): AccountRecord {
        val token = tokenStore.readToken() ?: throw TerraveApiException(401, "Missing authentication token.")
        return activeTokens[token] ?: throw TerraveApiException(401, "Your session has expired. Sign in again.")
    }

    private fun isUnitInScope(account: AccountRecord, unitId: String): Boolean {
        if (account.isOrgWideManager) return units.containsKey(unitId)
        val roots = account.assignedRootIds.toSet()
        var cursor = units[unitId] ?: return false
        while (true) {
            if (cursor.id in roots) return true
            val nextParent = cursor.parentId ?: return false
            cursor = units[nextParent] ?: return false
        }
    }

    private fun requireUnitInScope(account: AccountRecord, unitId: String): StoredUnit {
        val unit = units[unitId] ?: throw TerraveApiException(404, "Record not found in your assignment.")
        if (!isUnitInScope(account, unitId)) {
            throw TerraveApiException(404, "This unit is outside your assigned area.")
        }
        return unit
    }

    private fun validateUnitFields(
        type: UnitTypeDto,
        request: SaveUnitRequest,
        templates: List<ProfileTemplateDef>,
        existingUnitId: String?
    ) {
        val errors = mutableMapOf<String, MutableList<String>>()
        if (type.codePrefix.isNullOrBlank() && request.code.isNullOrBlank()) {
            errors.getOrPut("code") { mutableListOf() }.add("The ${type.name} ID is required.")
        }
        val fields = templates.flatMap { it.fields }
        for (field in fields) {
            val isVisible = field.dependsOnFieldId == null ||
                request.profile[field.dependsOnFieldId] == field.dependsOnValue
            if (!isVisible) continue

            if (field.isRequired) {
                val missing = when (field.fieldType) {
                    "location" -> !request.locations.containsKey(field.id)
                    "image", "file" -> request.uploadUris[field.id].isNullOrBlank() &&
                        request.uploadLabels[field.id].isNullOrBlank()
                    else -> request.profile[field.id].isNullOrBlank()
                }
                if (missing) {
                    errors.getOrPut(field.id) { mutableListOf() }
                        .add("${field.fieldName} is required.")
                }
            }
            if (field.isUnique && !request.profile[field.id].isNullOrBlank()) {
                val value = request.profile[field.id]!!.trim()
                val conflict = units.values.any { u ->
                    u.id != existingUnitId &&
                        u.unitTypeId == type.id &&
                        u.profile[field.id]?.equals(value, ignoreCase = true) == true
                }
                if (conflict) {
                    errors.getOrPut(field.id) { mutableListOf() }
                        .add("${field.fieldName} \"$value\" is already in use.")
                }
            }
        }
        if (errors.isNotEmpty()) {
            throw TerraveApiException(422, errors.values.first().first(), errors)
        }
    }

    private fun refreshTypePreview(typeId: String, nextNumber: Int) {
        val idx = unitTypes.indexOfFirst { it.id == typeId }
        if (idx >= 0) {
            val t = unitTypes[idx]
            if (!t.codePrefix.isNullOrBlank()) {
                unitTypes[idx] = t.copy(
                    previewNextCode = "${t.codePrefix}-${nextNumber.toString().padStart(t.codePadding, '0')}"
                )
            }
        }
    }

    private fun buildSessionPayload(account: AccountRecord, token: String?): SessionPayload {
        return SessionPayload(
            token = token,
            user = account.user,
            organisation = organisation,
            role = account.role,
            assignments = account.assignedRootIds.mapNotNull { units[it]?.toListItem() },
            unitTypes = unitTypes.sortedByDescending { it.levelOrder }
        )
    }

    private fun findType(id: String): UnitTypeDto =
        unitTypes.firstOrNull { it.id == id } ?: unitTypes.last()

    private fun UnitTypeDto.toRef() = UnitTypeRef(id, name, pluralName, icon, levelOrder)

    private fun StoredUnit.toListItem(): UnitListItem {
        val type = findType(unitTypeId)
        val childType = type.childTypeId?.let { findType(it).toRef() }
        val templates = templatesByType[unitTypeId].orEmpty()
        val idFields = templates.flatMap { it.fields }.filter { it.isIdentifier }
        val identifiers = idFields.mapNotNull { f ->
            val v = profile[f.id]
            if (!v.isNullOrBlank()) UnitIdentifier(f.fieldName, v) else null
        }
        val childCount = units.values.count { it.parentId == id }
        val gardenCount = gardens.values.count { it.dto.unit.id == id }
        return UnitListItem(
            id = id,
            code = code,
            name = name,
            path = path,
            parentId = parentId,
            unitType = type.toRef(),
            childType = childType,
            hasChildren = childCount > 0,
            childrenCount = childCount,
            gardensCount = gardenCount,
            identifiers = identifiers,
            createdAt = createdAt
        )
    }

    private fun StoredUnit.toDetail(): UnitDetail {
        val type = findType(unitTypeId)
        val childType = type.childTypeId?.let { findType(it).toRef() }
        val parentRef = parentId?.let { units[it] }?.let { UnitParentRef(it.id, it.code, it.name) }
        val templates = templatesByType[unitTypeId].orEmpty().sortedBy { it.sortOrder }.map { tpl ->
            val fieldValues = tpl.fields.sortedBy { it.sortOrder }.filter { field ->
                field.dependsOnFieldId == null || profile[field.dependsOnFieldId] == field.dependsOnValue
            }.map { f ->
                UnitFieldValue(
                    id = f.id,
                    fieldName = f.fieldName,
                    fieldType = f.fieldType,
                    textValue = if (f.fieldType == "location") null else profile[f.id],
                    locationValue = locations[f.id],
                    url = uploadUrls[f.id],
                    isIdentifier = f.isIdentifier
                )
            }
            UnitDetailTemplate(id = tpl.id, name = tpl.name, fields = fieldValues)
        }
        val identifiers = templates.flatMap { it.fields }
            .filter { it.isIdentifier && !it.textValue.isNullOrBlank() }
            .map { UnitIdentifier(it.fieldName, it.textValue.orEmpty()) }
        return UnitDetail(
            id = id,
            code = code,
            name = name,
            path = path,
            parent = parentRef,
            unitType = type.toRef(),
            childType = childType,
            childrenCount = units.values.count { it.parentId == id },
            gardensCount = gardens.values.count { it.dto.unit.id == id },
            createdAt = createdAt,
            templates = templates,
            identifiers = identifiers
        )
    }

    private fun StoredGarden.withUpdatedSummary(): GardenDto =
        dto.copy(plantedCountSummary = plantings.sumOf { it.plantedCount })

    private fun StoredGarden.toDetailDto(): GardenDetailDto = GardenDetailDto(
        garden = withUpdatedSummary(),
        plantings = plantings.toList(),
        visits = visits.toList(),
        monitoring = monitoring.toList(),
        stats = GardenStatsDto(
            planted = plantings.sumOf { it.plantedCount },
            established = plantings.sumOf { it.establishedCount }
        )
    )

    private fun <T> paginate(items: List<T>, page: Int, perPage: Int): PaginatedResponse<T> {
        val safePerPage = perPage.coerceIn(1, 50)
        val total = items.size
        val lastPage = if (total == 0) 1 else ((total - 1) / safePerPage) + 1
        val safePage = page.coerceIn(1, lastPage)
        val start = (safePage - 1) * safePerPage
        val slice = if (start >= total) emptyList() else items.subList(start, minOf(start + safePerPage, total))
        return PaginatedResponse(
            data = slice,
            currentPage = safePage,
            lastPage = lastPage,
            perPage = safePerPage,
            total = total,
            nextPageUrl = if (safePage < lastPage) "?page=${safePage + 1}" else null,
            prevPageUrl = if (safePage > 1) "?page=${safePage - 1}" else null
        )
    }

    // --- Fixture asset loaders ---

    private fun readAsset(path: String): String =
        context.assets.open(path).bufferedReader().use { it.readText() }

    private fun loadUnitTypes(): List<UnitTypeDto> {
        val type = Types.newParameterizedType(DataEnvelope::class.java, Types.newParameterizedType(List::class.java, UnitTypeDto::class.java))
        val adapter = moshi.adapter<DataEnvelope<List<UnitTypeDto>>>(type)
        return adapter.fromJson(readAsset("fixtures/app/unit-types.json"))?.data.orEmpty()
    }

    private fun loadSpecies(): List<SpeciesDto> {
        val type = Types.newParameterizedType(PaginatedResponse::class.java, SpeciesDto::class.java)
        val adapter = moshi.adapter<PaginatedResponse<SpeciesDto>>(type)
        return adapter.fromJson(readAsset("fixtures/app/species.json"))?.data.orEmpty()
    }

    private fun buildTemplates(): Map<String, List<ProfileTemplateDef>> = mapOf(
        TYPE_PARISH_ID to listOf(
            ProfileTemplateDef(
                id = "019c9a01-t001-7036-af6d-9bfe2c63b4c8",
                name = "Parish Info",
                sortOrder = 1,
                fields = listOf(
                    TemplateFieldDef(F_PAR_NAME, "Parish Name", "text", isRequired = true, isIdentifier = true, sortOrder = 1),
                    TemplateFieldDef(F_PAR_LEADER, "Chairperson", "text", isRequired = false, sortOrder = 2),
                    TemplateFieldDef(F_PAR_POINT, "Meeting point", "location", isRequired = false, sortOrder = 3),
                    TemplateFieldDef(F_PAR_PHOTO, "Photo", "image", isRequired = false, sortOrder = 4)
                )
            )
        ),
        TYPE_GROUP_ID to listOf(
            ProfileTemplateDef(
                id = "019c9a01-t002-7036-af6d-9bfe2c63b4c8",
                name = "Group Details",
                sortOrder = 1,
                fields = listOf(
                    TemplateFieldDef(F_GRP_NAME, "Group Name", "text", isRequired = true, isIdentifier = true, sortOrder = 1),
                    TemplateFieldDef(F_GRP_FORMED, "Formed date", "date", isRequired = false, sortOrder = 2),
                    TemplateFieldDef(F_GRP_SIZE, "Expected members", "number", isRequired = false, sortOrder = 3),
                    TemplateFieldDef(F_GRP_ACTIVE, "Active savings group", "boolean", isRequired = false, sortOrder = 4),
                    TemplateFieldDef(F_GRP_MEETING, "Meeting point", "location", isRequired = false, sortOrder = 5)
                )
            )
        ),
        TYPE_FARMER_ID to listOf(
            ProfileTemplateDef(
                id = "019c9a01-t010-7036-af6d-9bfe2c63b4c8",
                name = "Farmer Profile",
                sortOrder = 1,
                fields = listOf(
                    TemplateFieldDef(F_FRM_NAME, "Full Name", "text", isRequired = true, isIdentifier = true, sortOrder = 1),
                    TemplateFieldDef(F_FRM_GENDER, "Gender", "select", isRequired = true, fieldOptions = listOf("Female", "Male"), sortOrder = 2),
                    TemplateFieldDef(F_FRM_PHONE, "Phone number", "text", isRequired = false, sortOrder = 3),
                    TemplateFieldDef(F_FRM_HAS_PAY, "Has payment details", "boolean", isRequired = false, sortOrder = 4),
                    TemplateFieldDef(
                        id = F_FRM_MM,
                        fieldName = "Mobile money number",
                        fieldType = "text",
                        isRequired = true,
                        sortOrder = 5,
                        dependsOnFieldId = F_FRM_HAS_PAY,
                        dependsOnValue = "true"
                    ),
                    TemplateFieldDef(F_FRM_DOB, "Registration date", "date", isRequired = false, sortOrder = 6),
                    TemplateFieldDef(F_FRM_LOC, "Homestead GPS", "location", isRequired = false, sortOrder = 7),
                    TemplateFieldDef(F_FRM_PHOTO, "Portrait photo", "image", isRequired = false, sortOrder = 8),
                    TemplateFieldDef(F_FRM_DOC, "Consent form", "file", isRequired = false, sortOrder = 9)
                )
            )
        )
    )

    private fun seedUnits() {
        units[REG_CENTRAL_ID] = StoredUnit(REG_CENTRAL_ID, "REG-01", "Central Highlands", "/central-highlands", null, TYPE_REGION_ID, "2026-09-01T08:00:00Z")
        units[DST_MUKONO_ID] = StoredUnit(DST_MUKONO_ID, "DST-01", "Mukono", "/central-highlands/mukono", REG_CENTRAL_ID, TYPE_DISTRICT_ID, "2026-09-04T08:00:00Z")
        units[SCY_KYAMPISI_ID] = StoredUnit(SCY_KYAMPISI_ID, "SCY-02", "Kyampisi", "/central-highlands/mukono/kyampisi", DST_MUKONO_ID, TYPE_SUBCOUNTY_ID, "2026-10-01T08:00:00Z")

        units[PAR_KABEMBE_ID] = StoredUnit(
            id = PAR_KABEMBE_ID, code = "PAR-04", name = "Kabembe",
            path = "/central-highlands/mukono/kyampisi/kabembe", parentId = SCY_KYAMPISI_ID,
            unitTypeId = TYPE_PARISH_ID, createdAt = "2026-12-01T08:12:00Z",
            profile = mutableMapOf(F_PAR_NAME to "Kabembe", F_PAR_LEADER to "Joseph Ssempijja"),
            locations = mutableMapOf(F_PAR_POINT to LocationValue(0.3476, 32.5825))
        )
        units[PAR_KIZIBA_ID] = StoredUnit(
            id = PAR_KIZIBA_ID, code = "PAR-05", name = "Kiziba",
            path = "/central-highlands/mukono/kyampisi/kiziba", parentId = SCY_KYAMPISI_ID,
            unitTypeId = TYPE_PARISH_ID, createdAt = "2026-12-02T09:05:00Z",
            profile = mutableMapOf(F_PAR_NAME to "Kiziba", F_PAR_LEADER to "Esther Nalwanga"),
            locations = mutableMapOf(F_PAR_POINT to LocationValue(0.3612, 32.6018))
        )
        // Sibling outside Amina's scope (returns 404 for field@terrave.test, visible to manager@terrave.test)
        units[PAR_KASENGE_ID] = StoredUnit(
            id = PAR_KASENGE_ID, code = "PAR-06", name = "Kasenge",
            path = "/central-highlands/mukono/kyampisi/kasenge", parentId = SCY_KYAMPISI_ID,
            unitTypeId = TYPE_PARISH_ID, createdAt = "2026-12-03T10:15:00Z",
            profile = mutableMapOf(F_PAR_NAME to "Kasenge", F_PAR_LEADER to "Martin Lubega")
        )

        units[GRP_NAKATO_ID] = StoredUnit(
            id = GRP_NAKATO_ID, code = "GRP-11", name = "Nakato Group",
            path = "/central-highlands/mukono/kyampisi/kabembe/nakato-group", parentId = PAR_KABEMBE_ID,
            unitTypeId = TYPE_GROUP_ID, createdAt = "2026-12-04T07:30:00Z",
            profile = mutableMapOf(F_GRP_NAME to "Nakato Group", F_GRP_FORMED to "2024-03-15", F_GRP_SIZE to "18", F_GRP_ACTIVE to "true"),
            locations = mutableMapOf(F_GRP_MEETING to LocationValue(0.3484, 32.5837))
        )
        units[GRP_MIREMBE_ID] = StoredUnit(
            id = GRP_MIREMBE_ID, code = "GRP-12", name = "Mirembe Growers",
            path = "/central-highlands/mukono/kyampisi/kabembe/mirembe-growers", parentId = PAR_KABEMBE_ID,
            unitTypeId = TYPE_GROUP_ID, createdAt = "2026-12-05T11:20:00Z",
            profile = mutableMapOf(F_GRP_NAME to "Mirembe Growers", F_GRP_FORMED to "2025-01-20", F_GRP_SIZE to "12", F_GRP_ACTIVE to "false")
        )
        units[GRP_BUKENYA_ID] = StoredUnit(
            id = GRP_BUKENYA_ID, code = "GRP-14", name = "Bukenya Agro Group",
            path = "/central-highlands/mukono/kyampisi/kiziba/bukenya-agro", parentId = PAR_KIZIBA_ID,
            unitTypeId = TYPE_GROUP_ID, createdAt = "2026-12-06T09:10:00Z",
            profile = mutableMapOf(F_GRP_NAME to "Bukenya Agro Group", F_GRP_FORMED to "2023-08-11", F_GRP_SIZE to "22", F_GRP_ACTIVE to "true")
        )

        units[FRM_NAKATO_ID] = StoredUnit(
            id = FRM_NAKATO_ID, code = "FRM-010", name = "Nakato Sarah",
            path = "/central-highlands/mukono/kyampisi/kabembe/nakato-group/nakato-sarah", parentId = GRP_NAKATO_ID,
            unitTypeId = TYPE_FARMER_ID, createdAt = "2026-12-07T08:40:00Z",
            profile = mutableMapOf(
                F_FRM_NAME to "Nakato Sarah",
                F_FRM_GENDER to "Female",
                F_FRM_PHONE to "+256 772 410982",
                F_FRM_HAS_PAY to "true",
                F_FRM_MM to "+256 772 410982",
                F_FRM_DOB to "2026-11-10"
            ),
            locations = mutableMapOf(F_FRM_LOC to LocationValue(0.3476, 32.5825))
        )
        units[FRM_OKELLO_ID] = StoredUnit(
            id = FRM_OKELLO_ID, code = "FRM-011", name = "Okello Peter",
            path = "/central-highlands/mukono/kyampisi/kabembe/nakato-group/okello-peter", parentId = GRP_NAKATO_ID,
            unitTypeId = TYPE_FARMER_ID, createdAt = "2026-12-08T10:00:00Z",
            profile = mutableMapOf(
                F_FRM_NAME to "Okello Peter",
                F_FRM_GENDER to "Male",
                F_FRM_PHONE to "+256 701 884210",
                F_FRM_HAS_PAY to "false",
                F_FRM_DOB to "2026-11-14"
            ),
            locations = mutableMapOf(F_FRM_LOC to LocationValue(0.3490, 32.5851))
        )
        units[FRM_NAMUKASA_ID] = StoredUnit(
            id = FRM_NAMUKASA_ID, code = "FRM-012", name = "Namukasa Grace",
            path = "/central-highlands/mukono/kyampisi/kabembe/nakato-group/namukasa-grace", parentId = GRP_NAKATO_ID,
            unitTypeId = TYPE_FARMER_ID, createdAt = "2026-12-09T12:15:00Z",
            profile = mutableMapOf(
                F_FRM_NAME to "Namukasa Grace",
                F_FRM_GENDER to "Female",
                F_FRM_HAS_PAY to "false",
                F_FRM_DOB to "2026-12-01"
            )
        )
        units[FRM_WASSWA_ID] = StoredUnit(
            id = FRM_WASSWA_ID, code = "FRM-013", name = "Wasswa Moses",
            path = "/central-highlands/mukono/kyampisi/kabembe/mirembe-growers/wasswa-moses", parentId = GRP_MIREMBE_ID,
            unitTypeId = TYPE_FARMER_ID, createdAt = "2026-12-10T09:00:00Z",
            profile = mutableMapOf(F_FRM_NAME to "Wasswa Moses", F_FRM_GENDER to "Male", F_FRM_HAS_PAY to "false")
        )
        units[FRM_BABIRYE_ID] = StoredUnit(
            id = FRM_BABIRYE_ID, code = "FRM-014", name = "Babirye Joy",
            path = "/central-highlands/mukono/kyampisi/kiziba/bukenya-agro/babirye-joy", parentId = GRP_BUKENYA_ID,
            unitTypeId = TYPE_FARMER_ID, createdAt = "2026-12-11T09:00:00Z",
            profile = mutableMapOf(F_FRM_NAME to "Babirye Joy", F_FRM_GENDER to "Female", F_FRM_HAS_PAY to "true", F_FRM_MM to "+256 782 991204")
        )
    }

    private fun seedGardens() {
        val grevillea = speciesList[0]
        val musizi = speciesList[1]
        val avocado = speciesList[4]
        val calliandra = speciesList[3]

        // 1. Draft garden with FLAGGED polygon (allows collector to test redraw & PATCH resubmit!)
        val flaggedPts = listOf(
            LatLngPoint(0.3472, 32.5818),
            LatLngPoint(0.3474, 32.5831),
            LatLngPoint(0.3483, 32.5829),
            LatLngPoint(0.3481, 32.5816)
        )
        gardens[GRD_1_ID] = StoredGarden(
            dto = GardenDto(
                id = GRD_1_ID,
                gardenCode = "GRD-K4812",
                status = "draft",
                plantedAt = "2026-11-12T00:00:00Z",
                verifiedAt = null,
                createdAt = "2026-12-02T09:00:00Z",
                centerpoint = GeoPointDto(coordinates = listOf(32.5824, 0.3477)),
                unit = GardenUnitRef(FRM_NAKATO_ID, "FRM-010", "Nakato Sarah", "Farmer"),
                polygon = PolygonDto(
                    id = "019c9a02-2222-7036-af6d-9bfe2c63b4c8",
                    geometry = GeoPolygonDto(coordinates = listOf(GeoMath.toGeoJsonRing(flaggedPts))),
                    areaHectares = GeoMath.calculateAreaHectares(flaggedPts),
                    status = "flagged",
                    createdAt = "2026-12-02T09:10:00Z",
                    flagReason = "Northern edge overlaps access footpath. Re-walk corner posts near the eucalyptus hedge."
                ),
                plantedCountSummary = 150
            ),
            plantings = mutableListOf(
                PlantingDto("019c9a03-2222-7036-af6d-9bfe2c63b4c8", "2026-11-12T00:00:00Z", 0, 80, 70, SpeciesRef(grevillea.id, grevillea.scientificName, grevillea.commonName)),
                PlantingDto("019c9a03-2223-7036-af6d-9bfe2c63b4c8", "2026-11-14T00:00:00Z", 0, 70, 50, SpeciesRef(musizi.id, musizi.scientificName, musizi.commonName))
            ),
            visits = mutableListOf(
                VisitDto("019c9a04-1111-7036-af6d-9bfe2c63b4c8", "2026-12-20T00:00:00Z", "Farmer present. Boundary pegs visible along west trench; north path needs re-survey.", CreatorRef(12, "Amina N."))
            ),
            monitoring = mutableListOf(
                MonitoringDto("019c9a04-2222-7036-af6d-9bfe2c63b4c8", 118, 6, 4, "Dry spell, mulch holding around Grevillea seedlings.", "2026-12-20T00:00:00Z")
            )
        )

        // 2. Verified garden with VALID polygon (read-only boundary)
        val validPts = listOf(
            LatLngPoint(0.3465, 32.5835),
            LatLngPoint(0.3466, 32.5844),
            LatLngPoint(0.3473, 32.5846),
            LatLngPoint(0.3475, 32.5838),
            LatLngPoint(0.3470, 32.5834)
        )
        gardens[GRD_2_ID] = StoredGarden(
            dto = GardenDto(
                id = GRD_2_ID,
                gardenCode = "GRD-K4709",
                status = "verified",
                plantedAt = "2026-08-19T00:00:00Z",
                verifiedAt = "2026-10-03T14:22:00Z",
                createdAt = "2026-08-20T08:30:00Z",
                centerpoint = GeoPointDto(coordinates = listOf(32.5839, 0.3470)),
                unit = GardenUnitRef(FRM_NAKATO_ID, "FRM-010", "Nakato Sarah", "Farmer"),
                polygon = PolygonDto(
                    id = "019c9a02-2223-7036-af6d-9bfe2c63b4c8",
                    geometry = GeoPolygonDto(coordinates = listOf(GeoMath.toGeoJsonRing(validPts))),
                    areaHectares = GeoMath.calculateAreaHectares(validPts),
                    status = "valid",
                    createdAt = "2026-08-20T08:45:00Z"
                ),
                plantedCountSummary = 110
            ),
            plantings = mutableListOf(
                PlantingDto("019c9a03-2224-7036-af6d-9bfe2c63b4c8", "2026-08-19T00:00:00Z", 1, 60, 56, SpeciesRef(avocado.id, avocado.scientificName, avocado.commonName)),
                PlantingDto("019c9a03-2225-7036-af6d-9bfe2c63b4c8", "2026-08-19T00:00:00Z", 1, 50, 48, SpeciesRef(calliandra.id, calliandra.scientificName, calliandra.commonName))
            ),
            visits = mutableListOf(
                VisitDto("019c9a04-1112-7036-af6d-9bfe2c63b4c8", "2026-12-08T00:00:00Z", "Canopy thriving. Weeding completed between intercropped rows.", CreatorRef(12, "Amina N."))
            ),
            monitoring = mutableListOf(
                MonitoringDto("019c9a04-2223-7036-af6d-9bfe2c63b4c8", 104, 6, 5, "Strong survival rate after rainy season.", "2026-12-08T00:00:00Z")
            )
        )

        // 3. Draft garden without polygon yet (ready to map from scratch!)
        gardens[GRD_3_ID] = StoredGarden(
            dto = GardenDto(
                id = GRD_3_ID,
                gardenCode = "GRD-K4819",
                status = "draft",
                plantedAt = "2026-12-22T00:00:00Z",
                verifiedAt = null,
                createdAt = "2026-12-22T11:00:00Z",
                centerpoint = GeoPointDto(coordinates = listOf(32.5825, 0.3476)),
                unit = GardenUnitRef(FRM_NAKATO_ID, "FRM-010", "Nakato Sarah", "Farmer"),
                polygon = null,
                plantedCountSummary = 0
            )
        )

        // 4. Okello's garden (pending polygon)
        val pendingPts = listOf(
            LatLngPoint(0.3486, 32.5846),
            LatLngPoint(0.3487, 32.5855),
            LatLngPoint(0.3494, 32.5854),
            LatLngPoint(0.3493, 32.5844)
        )
        gardens[GRD_4_ID] = StoredGarden(
            dto = GardenDto(
                id = GRD_4_ID,
                gardenCode = "GRD-K4805",
                status = "draft",
                plantedAt = "2026-11-28T00:00:00Z",
                verifiedAt = null,
                createdAt = "2026-11-28T13:15:00Z",
                centerpoint = GeoPointDto(coordinates = listOf(32.5850, 0.3490)),
                unit = GardenUnitRef(FRM_OKELLO_ID, "FRM-011", "Okello Peter", "Farmer"),
                polygon = PolygonDto(
                    id = "019c9a02-2224-7036-af6d-9bfe2c63b4c8",
                    geometry = GeoPolygonDto(coordinates = listOf(GeoMath.toGeoJsonRing(pendingPts))),
                    areaHectares = GeoMath.calculateAreaHectares(pendingPts),
                    status = "pending",
                    createdAt = "2026-11-28T13:30:00Z"
                ),
                plantedCountSummary = 95
            ),
            plantings = mutableListOf(
                PlantingDto("019c9a03-2226-7036-af6d-9bfe2c63b4c8", "2026-11-28T00:00:00Z", 0, 95, 88, SpeciesRef(grevillea.id, grevillea.scientificName, grevillea.commonName))
            )
        )

        // 5. Babirye's garden in Kiziba
        gardens[GRD_5_ID] = StoredGarden(
            dto = GardenDto(
                id = GRD_5_ID,
                gardenCode = "GRD-K4791",
                status = "rejected",
                plantedAt = "2026-10-15T00:00:00Z",
                verifiedAt = null,
                createdAt = "2026-10-15T09:00:00Z",
                centerpoint = GeoPointDto(coordinates = listOf(32.6018, 0.3612)),
                unit = GardenUnitRef(FRM_BABIRYE_ID, "FRM-014", "Babirye Joy", "Farmer"),
                polygon = PolygonDto(
                    id = "019c9a02-2225-7036-af6d-9bfe2c63b4c8",
                    geometry = GeoPolygonDto(coordinates = listOf(GeoMath.toGeoJsonRing(flaggedPts))),
                    areaHectares = GeoMath.calculateAreaHectares(flaggedPts),
                    status = "flagged",
                    createdAt = "2026-10-15T09:20:00Z",
                    flagReason = "Plot area mismatch with farmer sketch. Confirm south boundary."
                ),
                plantedCountSummary = 40
            ),
            plantings = mutableListOf(
                PlantingDto("019c9a03-2227-7036-af6d-9bfe2c63b4c8", "2026-10-15T00:00:00Z", 0, 40, 29, SpeciesRef(musizi.id, musizi.scientificName, musizi.commonName))
            )
        )
    }

    companion object {
        const val TYPE_REGION_ID = "019c9a01-0001-7036-af6d-9bfe2c63b4c8"
        const val TYPE_DISTRICT_ID = "019c9a01-0002-7036-af6d-9bfe2c63b4c8"
        const val TYPE_SUBCOUNTY_ID = "019c9a01-0003-7036-af6d-9bfe2c63b4c8"
        const val TYPE_PARISH_ID = "019c9a01-1111-7036-af6d-9bfe2c63b4c8"
        const val TYPE_GROUP_ID = "019c9a01-2222-7036-af6d-9bfe2c63b4c8"
        const val TYPE_FARMER_ID = "019c9a01-3333-7036-af6d-9bfe2c63b4c8"

        const val REG_CENTRAL_ID = "019c9a01-r001-7036-af6d-9bfe2c63b4c8"
        const val DST_MUKONO_ID = "019c9a01-d001-7036-af6d-9bfe2c63b4c8"
        const val SCY_KYAMPISI_ID = "019c9a01-bbbb-7036-af6d-9bfe2c63b4c8"
        const val PAR_KABEMBE_ID = "019c9a01-aaaa-7036-af6d-9bfe2c63b4c8"
        const val PAR_KIZIBA_ID = "019c9a01-aaab-7036-af6d-9bfe2c63b4c8"
        const val PAR_KASENGE_ID = "019c9a01-aaac-7036-af6d-9bfe2c63b4c8"

        const val GRP_NAKATO_ID = "019c9a01-g011-7036-af6d-9bfe2c63b4c8"
        const val GRP_MIREMBE_ID = "019c9a01-g012-7036-af6d-9bfe2c63b4c8"
        const val GRP_BUKENYA_ID = "019c9a01-g014-7036-af6d-9bfe2c63b4c8"

        const val FRM_NAKATO_ID = "019c9a01-cccc-7036-af6d-9bfe2c63b4c8"
        const val FRM_OKELLO_ID = "019c9a01-cccd-7036-af6d-9bfe2c63b4c8"
        const val FRM_NAMUKASA_ID = "019c9a01-ccce-7036-af6d-9bfe2c63b4c8"
        const val FRM_WASSWA_ID = "019c9a01-cccf-7036-af6d-9bfe2c63b4c8"
        const val FRM_BABIRYE_ID = "019c9a01-ccd0-7036-af6d-9bfe2c63b4c8"

        const val GRD_1_ID = "019c9a02-1111-7036-af6d-9bfe2c63b4c8"
        const val GRD_2_ID = "019c9a02-1112-7036-af6d-9bfe2c63b4c8"
        const val GRD_3_ID = "019c9a02-1113-7036-af6d-9bfe2c63b4c8"
        const val GRD_4_ID = "019c9a02-1114-7036-af6d-9bfe2c63b4c8"
        const val GRD_5_ID = "019c9a02-1115-7036-af6d-9bfe2c63b4c8"

        private const val F_PAR_NAME = "019c9a01-f001-7036-af6d-9bfe2c63b4c8"
        private const val F_PAR_LEADER = "019c9a01-f002-7036-af6d-9bfe2c63b4c8"
        private const val F_PAR_POINT = "019c9a01-f003-7036-af6d-9bfe2c63b4c8"
        private const val F_PAR_PHOTO = "019c9a01-f004-7036-af6d-9bfe2c63b4c8"

        private const val F_GRP_NAME = "019c9a01-f005-7036-af6d-9bfe2c63b4c8"
        private const val F_GRP_FORMED = "019c9a01-f006-7036-af6d-9bfe2c63b4c8"
        private const val F_GRP_SIZE = "019c9a01-f007-7036-af6d-9bfe2c63b4c8"
        private const val F_GRP_ACTIVE = "019c9a01-f008-7036-af6d-9bfe2c63b4c8"
        private const val F_GRP_MEETING = "019c9a01-f009-7036-af6d-9bfe2c63b4c8"

        private const val F_FRM_NAME = "019c9a01-f010-7036-af6d-9bfe2c63b4c8"
        private const val F_FRM_GENDER = "019c9a01-f011-7036-af6d-9bfe2c63b4c8"
        private const val F_FRM_HAS_PAY = "019c9a01-f012-7036-af6d-9bfe2c63b4c8"
        private const val F_FRM_MM = "019c9a01-f013-7036-af6d-9bfe2c63b4c8"
        private const val F_FRM_PHONE = "019c9a01-f014-7036-af6d-9bfe2c63b4c8"
        private const val F_FRM_DOB = "019c9a01-f015-7036-af6d-9bfe2c63b4c8"
        private const val F_FRM_LOC = "019c9a01-f016-7036-af6d-9bfe2c63b4c8"
        private const val F_FRM_PHOTO = "019c9a01-f017-7036-af6d-9bfe2c63b4c8"
        private const val F_FRM_DOC = "019c9a01-f018-7036-af6d-9bfe2c63b4c8"
    }
}
