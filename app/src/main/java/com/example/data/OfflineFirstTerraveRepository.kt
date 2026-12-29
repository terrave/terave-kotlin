package com.example.data

import com.example.core.DateUtils
import com.example.core.GeoMath
import com.example.core.LatLngPoint
import com.example.core.NetworkMonitor
import com.example.data.local.CachedBlobEntity
import com.example.data.local.CachedGardenEntity
import com.example.data.local.CachedUnitEntity
import com.example.data.local.OutboxEntity
import com.example.data.local.OutboxOpType
import com.example.data.local.SyncState
import com.example.data.local.TerraveDao
import com.example.data.model.CountUpdateResponse
import com.example.data.model.CreatorRef
import com.example.data.model.GardenDetailDto
import com.example.data.model.GardenDto
import com.example.data.model.GardenStatsDto
import com.example.data.model.GardenUnitRef
import com.example.data.model.GeoPointDto
import com.example.data.model.GeoPolygonDto
import com.example.data.model.MonitoringDto
import com.example.data.model.PaginatedResponse
import com.example.data.model.PlantingDto
import com.example.data.model.PolygonDto
import com.example.data.model.ProfileTemplateDef
import com.example.data.model.SaveUnitRequest
import com.example.data.model.SessionPayload
import com.example.data.model.SpeciesDto
import com.example.data.model.SpeciesRef
import com.example.data.model.UnitDetail
import com.example.data.model.UnitDetailTemplate
import com.example.data.model.UnitFieldValue
import com.example.data.model.UnitIdentifier
import com.example.data.model.UnitListItem
import com.example.data.model.UnitParentRef
import com.example.data.model.UnitTypeDto
import com.example.data.model.UnitTypeRef
import com.example.data.model.VisitDto
import com.example.data.network.TerraveApiException
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID

data class SyncStatus(
    val isSyncing: Boolean = false,
    val lastSyncedAt: Long? = null,
    val lastSyncError: String? = null
)

private data class PolygonOutboxPayload(val gardenId: String, val points: List<LatLngPoint>)
private data class CreateGardenPayload(val localId: String, val unitId: String, val gardenCode: String?, val plantedAt: String?)
private data class UpdateGardenPayload(val gardenId: String, val gardenCode: String, val plantedAt: String?)
private data class CreatePlantingPayload(val gardenId: String, val speciesId: String, val plantedAt: String, val ageYears: Int, val plantedCount: Int)
private data class CountUpdatePayload(val gardenId: String, val plantingId: String, val updateType: String, val treeCount: Int, val recordedAt: String)
private data class CreateVisitPayload(val gardenId: String, val visitedAt: String, val notes: String?)
private data class CreateMonitoringPayload(val gardenId: String, val alive: Int, val dead: Int, val healthScore: Int?, val notes: String?, val recordedAt: String)
private data class SaveUnitPayload(val localOrRealId: String, val request: SaveUnitRequest)

/**
 * Offline-first repository backed by Room SQLite + durable FIFO sync_outbox.
 * - Reads return cached Room data immediately when offline (and refresh when online).
 * - Writes commit optimistically to Room FIRST, enqueue into sync_outbox, and flush
 *   automatically once connectivity returns (or manually via syncNow()).
 */
class OfflineFirstTerraveRepository(
    private val remote: TerraveRepository,
    private val dao: TerraveDao,
    val networkMonitor: NetworkMonitor
) : TerraveRepository {

    private val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val syncMutex = Mutex()

    private val _syncStatus = MutableStateFlow(SyncStatus())
    val syncStatus: StateFlow<SyncStatus> = _syncStatus.asStateFlow()

    val outboxFlow: Flow<List<OutboxEntity>> = dao.observeOutbox()
    val pendingCountFlow: Flow<Int> = dao.observePendingCount()
    val cachedUnitsCountFlow: Flow<Int> = dao.observeCachedUnitsCount()
    val cachedGardensCountFlow: Flow<Int> = dao.observeCachedGardensCount()

    // Maps local temporary IDs created offline to server-assigned UUIDs once synced
    private val idAliasMap = mutableMapOf<String, String>()

    init {
        scope.launch {
            networkMonitor.isEffectivelyOnline.collectLatest { online ->
                if (online && !remote.getStoredToken().isNullOrBlank()) {
                    syncNow()
                }
            }
        }
    }

    override fun getStoredToken(): String? = remote.getStoredToken()
    override fun getStoredEmail(): String? = remote.getStoredEmail()

    override suspend fun checkServerVersion() = remote.checkServerVersion()

    override suspend fun login(
        email: String,
        password: String,
        deviceName: String,
        organisationId: String?
    ): SessionPayload {
        val payload = try {
            remote.login(email, password, deviceName, organisationId).also {
                networkMonitor.reportServerReachable(true)
            }
        } catch (e: TerraveApiException) {
            if (e.statusCode == 0) networkMonitor.reportServerReachable(false)
            else networkMonitor.reportServerReachable(true)
            throw e
        }
        cacheSession(payload)
        // Warm offline cache of assigned subtree immediately so field work works with zero signal
        scope.launch { prefetchSubtree(payload) }
        return payload
    }

    override suspend fun logout() {
        runCatching { if (networkMonitor.isEffectivelyOnline.value) remote.logout() }
        dao.clearBlobs()
        dao.clearUnits()
        dao.clearGardens()
        dao.clearOutbox()
        idAliasMap.clear()
        _syncStatus.value = SyncStatus()
    }

    override suspend fun me(): SessionPayload {
        if (networkMonitor.isEffectivelyOnline.value) {
            return try {
                val fresh = remote.me()
                networkMonitor.reportServerReachable(true)
                cacheSession(fresh)
                scope.launch { prefetchSubtree(fresh) }
                fresh
            } catch (e: TerraveApiException) {
                if (e.statusCode == 0) networkMonitor.reportServerReachable(false)
                if (e.isUnauthorized) throw e
                readCachedSession() ?: throw e
            }
        }
        return readCachedSession() ?: throw TerraveApiException(0, "Offline and no cached session found.")
    }

    override suspend fun getUnitTypes(): List<UnitTypeDto> {
        if (networkMonitor.isEffectivelyOnline.value) {
            runCatching { remote.getUnitTypes() }.onSuccess { list ->
                putListBlob(KEY_UNIT_TYPES, list)
                return list
            }
        }
        return getListBlob(KEY_UNIT_TYPES)
    }

    override suspend fun getAssignments(page: Int, perPage: Int): PaginatedResponse<UnitListItem> {
        if (networkMonitor.isEffectivelyOnline.value) {
            runCatching { remote.getAssignments(page, perPage) }.onSuccess { resp ->
                if (page == 1) putListBlob(KEY_ASSIGNMENTS, resp.data)
                return resp
            }
        }
        val cached = getListBlob<UnitListItem>(KEY_ASSIGNMENTS)
        return paginate(cached, page, perPage)
    }

    override suspend fun getUnitDetail(unitId: String): UnitDetail {
        val resolvedId = resolveId(unitId)
        val cached = dao.getUnit(unitId) ?: dao.getUnit(resolvedId)
        val cachedDetail = cached?.detailJson?.takeIf { it.isNotBlank() }?.let { fromJson<UnitDetail>(it) }
        if (networkMonitor.isEffectivelyOnline.value && cached?.syncState != SyncState.PENDING && !unitId.startsWith("local-")) {
            try {
                val fresh = remote.getUnitDetail(resolvedId)
                upsertCachedUnit(fresh, parentId = fresh.parent?.id, syncState = SyncState.SYNCED)
                return fresh
            } catch (e: TerraveApiException) {
                if (e.isUnauthorized) throw e
                if (cachedDetail != null) return cachedDetail
                throw e
            }
        }
        if (cachedDetail != null) return cachedDetail
        return remote.getUnitDetail(resolvedId).also {
            upsertCachedUnit(it, parentId = it.parent?.id, syncState = SyncState.SYNCED)
        }
    }

    override suspend fun getUnitChildren(unitId: String, page: Int, perPage: Int): PaginatedResponse<UnitListItem> {
        val resolvedId = resolveId(unitId)
        if (networkMonitor.isEffectivelyOnline.value && !unitId.startsWith("local-")) {
            try {
                val resp = remote.getUnitChildren(resolvedId, page, perPage)
                resp.data.forEach { item ->
                    val existing = dao.getUnit(item.id)
                    if (existing == null || existing.syncState == SyncState.SYNCED) {
                        dao.upsertUnit(
                            CachedUnitEntity(
                                id = item.id,
                                parentId = item.parentId ?: existing?.parentId ?: unitId,
                                unitTypeId = item.unitType.id,
                                code = item.code,
                                name = item.name,
                                path = item.path,
                                listItemJson = toJson(item),
                                detailJson = existing?.detailJson.orEmpty(),
                                syncState = SyncState.SYNCED
                            )
                        )
                    }
                }
                val localPending = if (page == 1) {
                    dao.getChildUnits(unitId)
                        .filter { it.syncState == SyncState.PENDING }
                        .mapNotNull { fromJson<UnitListItem>(it.listItemJson) }
                        .filter { pending -> resp.data.none { it.id == pending.id } }
                } else {
                    emptyList()
                }
                val merged = localPending + resp.data
                return resp.copy(
                    data = merged,
                    total = resp.total + localPending.size
                )
            } catch (e: TerraveApiException) {
                if (e.isUnauthorized) throw e
            } catch (_: Exception) {
                // Fall back to cached children below when unreachable
            }
        }
        val cached = dao.getChildUnits(unitId).mapNotNull { fromJson<UnitListItem>(it.listItemJson) }
        return paginate(cached, page, perPage)
    }

    override suspend fun getUnitGardens(unitId: String, page: Int, perPage: Int): PaginatedResponse<GardenDto> {
        val resolvedId = resolveId(unitId)
        if (networkMonitor.isEffectivelyOnline.value && !unitId.startsWith("local-")) {
            runCatching { remote.getUnitGardens(resolvedId, page, perPage) }.onSuccess { resp ->
                val localPending = dao.getGardensForUnit(unitId)
                    .filter { it.syncState == SyncState.PENDING }
                    .mapNotNull { fromJson<GardenDto>(it.summaryJson) }
                    .filter { pending -> resp.data.none { it.id == pending.id } }
                return paginate(localPending + resp.data, page, perPage)
            }
        }
        val cached = dao.getGardensForUnit(unitId).mapNotNull { fromJson<GardenDto>(it.summaryJson) }
        return paginate(cached, page, perPage)
    }

    override suspend fun searchUnits(
        unitTypeId: String?,
        query: String,
        page: Int,
        perPage: Int
    ): PaginatedResponse<UnitListItem> {
        if (networkMonitor.isEffectivelyOnline.value) {
            runCatching { remote.searchUnits(unitTypeId, query, page, perPage) }.onSuccess { return it }
        }
        val q = query.trim().lowercase()
        if (q.length < 2) {
            throw TerraveApiException(422, "Search query must be at least 2 characters.")
        }
        val matches = dao.getAllUnits().mapNotNull { fromJson<UnitListItem>(it.listItemJson) }.filter { item ->
            (unitTypeId.isNullOrBlank() || item.unitType.id == unitTypeId) &&
                (item.name.lowercase().contains(q) ||
                    item.code.lowercase().contains(q) ||
                    item.identifiers.any { it.value.lowercase().contains(q) })
        }
        return paginate(matches, page, perPage)
    }

    override suspend fun getUnitTemplates(unitTypeId: String): List<ProfileTemplateDef> {
        val key = "$KEY_TEMPLATE_PREFIX$unitTypeId"
        if (networkMonitor.isEffectivelyOnline.value) {
            runCatching { remote.getUnitTemplates(unitTypeId) }.onSuccess { list ->
                putListBlob(key, list)
                return list
            }
        }
        return getListBlob(key)
    }

    override suspend fun createUnit(request: SaveUnitRequest): UnitDetail {
        val unitTypes = getUnitTypes()
        val typeDto = unitTypes.firstOrNull { it.id == request.unitTypeId }
            ?: throw TerraveApiException(422, "Unknown unit type.")
        val parentEntity = request.parentId?.let { dao.getUnit(it) }
        val parentDetail = parentEntity?.let { fromJson<UnitDetail>(it.detailJson) }
        val localId = "local-${UUID.randomUUID()}"
        val code = request.code?.trim()?.takeIf { it.isNotBlank() }
            ?: typeDto.previewNextCode
            ?: "${typeDto.codePrefix ?: "LOC"}-${(System.currentTimeMillis() % 1000)}"
        val templates = getUnitTemplates(typeDto.id)
        val builtTemplates = buildDetailTemplates(templates, request)
        val childTypeRef = typeDto.childTypeId?.let { cid -> unitTypes.firstOrNull { it.id == cid }?.toRef() }
        val detail = UnitDetail(
            id = localId,
            code = code,
            name = request.name.ifBlank { code },
            path = "${parentDetail?.path.orEmpty()}/${request.name.lowercase().replace(' ', '-')}",
            parent = parentDetail?.let { UnitParentRef(it.id, it.code, it.name) },
            unitType = typeDto.toRef(),
            childType = childTypeRef,
            childrenCount = 0,
            gardensCount = 0,
            createdAt = DateUtils.nowIsoTimestamp(),
            templates = builtTemplates
        )
        upsertCachedUnit(detail, parentId = request.parentId, syncState = SyncState.PENDING)
        bumpParentChildCount(request.parentId)
        enqueue(
            OutboxOpType.CREATE_UNIT,
            localId,
            "Add ${typeDto.name} · ${detail.name}",
            toJson(SaveUnitPayload(localId, request))
        )
        if (networkMonitor.isEffectivelyOnline.value) syncNow()
        return dao.getUnit(idAliasMap[localId] ?: localId)?.let { fromJson(it.detailJson) } ?: detail
    }

    override suspend fun updateUnit(unitId: String, request: SaveUnitRequest): UnitDetail {
        val existing = getUnitDetail(unitId)
        val templates = getUnitTemplates(existing.unitType.id)
        val updated = existing.copy(
            code = request.code?.trim()?.takeIf { it.isNotBlank() } ?: existing.code,
            name = request.name.ifBlank { existing.name },
            templates = buildDetailTemplates(templates, request)
        )
        upsertCachedUnit(updated, parentId = updated.parent?.id, syncState = SyncState.PENDING)
        enqueue(
            OutboxOpType.UPDATE_UNIT,
            unitId,
            "Update ${existing.unitType.name} · ${updated.name}",
            toJson(SaveUnitPayload(unitId, request))
        )
        if (networkMonitor.isEffectivelyOnline.value) syncNow()
        return dao.getUnit(unitId)?.let { fromJson(it.detailJson) } ?: updated
    }

    override suspend fun getGardenDetail(gardenId: String): GardenDetailDto {
        val resolvedId = resolveId(gardenId)
        val cached = dao.getGarden(gardenId) ?: dao.getGarden(resolvedId)
        if (networkMonitor.isEffectivelyOnline.value && cached?.syncState != SyncState.PENDING && !gardenId.startsWith("local-")) {
            try {
                val fresh = remote.getGardenDetail(resolvedId)
                upsertCachedGarden(fresh, SyncState.SYNCED)
                return fresh
            } catch (e: TerraveApiException) {
                if (e.isUnauthorized) throw e
                cached?.let { return fromJson(it.detailJson)!! }
                throw e
            }
        }
        cached?.let { return fromJson(it.detailJson)!! }
        return remote.getGardenDetail(resolvedId).also { upsertCachedGarden(it, SyncState.SYNCED) }
    }

    override suspend fun createGarden(unitId: String, gardenCode: String?, plantedAt: String?): GardenDto {
        val unit = getUnitDetail(unitId)
        val localId = "local-${UUID.randomUUID()}"
        val code = gardenCode?.trim()?.takeIf { it.isNotBlank() }
            ?: "GRD-L${(System.currentTimeMillis() % 10000).toString().padStart(4, '0')}"
        val loc = unit.templates.flatMap { it.fields }.firstOrNull { it.locationValue != null }?.locationValue
        val dto = GardenDto(
            id = localId,
            gardenCode = code,
            status = "draft",
            plantedAt = plantedAt?.takeIf { it.isNotBlank() }?.let { "${it}T00:00:00Z" },
            verifiedAt = null,
            createdAt = DateUtils.nowIsoTimestamp(),
            centerpoint = GeoPointDto(coordinates = listOf(loc?.lng ?: 32.5825, loc?.lat ?: 0.3476)),
            unit = GardenUnitRef(unit.id, unit.code, unit.name, unit.unitType.name),
            polygon = null,
            plantedCountSummary = 0
        )
        upsertCachedGarden(GardenDetailDto(dto, emptyList(), emptyList(), emptyList(), GardenStatsDto(0, 0)), SyncState.PENDING)
        enqueue(
            OutboxOpType.CREATE_GARDEN,
            localId,
            "Add garden · $code",
            toJson(CreateGardenPayload(localId, unitId, gardenCode, plantedAt))
        )
        if (networkMonitor.isEffectivelyOnline.value) syncNow()
        return dao.getGarden(idAliasMap[localId] ?: localId)?.let { fromJson(it.summaryJson) } ?: dto
    }

    override suspend fun updateGarden(gardenId: String, gardenCode: String, plantedAt: String?): GardenDto {
        val detail = getGardenDetail(gardenId)
        val updatedGarden = detail.garden.copy(
            gardenCode = gardenCode.trim(),
            plantedAt = plantedAt?.takeIf { it.isNotBlank() }?.let { "${it}T00:00:00Z" }
        )
        upsertCachedGarden(detail.copy(garden = updatedGarden), SyncState.PENDING)
        enqueue(
            OutboxOpType.UPDATE_GARDEN,
            gardenId,
            "Edit garden · $gardenCode",
            toJson(UpdateGardenPayload(gardenId, gardenCode, plantedAt))
        )
        if (networkMonitor.isEffectivelyOnline.value) syncNow()
        return updatedGarden
    }

    override suspend fun submitPolygon(gardenId: String, points: List<LatLngPoint>): GardenDto {
        return savePolygonLocally(gardenId, points, isResubmit = false)
    }

    override suspend fun resubmitPolygon(gardenId: String, points: List<LatLngPoint>): GardenDto {
        val detail = getGardenDetail(gardenId)
        if (detail.garden.polygon?.status != "flagged") {
            throw TerraveApiException(422, "Polygon can only be resubmitted when flagged.")
        }
        return savePolygonLocally(gardenId, points, isResubmit = true)
    }

    private suspend fun savePolygonLocally(gardenId: String, points: List<LatLngPoint>, isResubmit: Boolean): GardenDto {
        if (points.size < 3) throw TerraveApiException(422, "At least 3 boundary points are required.")
        val detail = getGardenDetail(gardenId)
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
        val updated = detail.garden.copy(
            polygon = polygon,
            centerpoint = centroid?.let { GeoPointDto(coordinates = listOf(it.lng, it.lat)) } ?: detail.garden.centerpoint
        )
        upsertCachedGarden(detail.copy(garden = updated), SyncState.PENDING)
        enqueue(
            if (isResubmit) OutboxOpType.RESUBMIT_POLYGON else OutboxOpType.SUBMIT_POLYGON,
            gardenId,
            "${if (isResubmit) "Resubmit" else "Submit"} boundary · ${updated.gardenCode}",
            toJson(PolygonOutboxPayload(gardenId, points))
        )
        if (networkMonitor.isEffectivelyOnline.value) syncNow()
        return updated
    }

    override suspend fun getSpecies(query: String?, page: Int, perPage: Int): PaginatedResponse<SpeciesDto> {
        if (networkMonitor.isEffectivelyOnline.value) {
            runCatching { remote.getSpecies(query, page, perPage) }.onSuccess { resp ->
                if (query.isNullOrBlank()) putListBlob(KEY_SPECIES, resp.data)
                return resp
            }
        }
        val cached = getListBlob<SpeciesDto>(KEY_SPECIES)
        val q = query?.trim()?.lowercase().orEmpty()
        val filtered = if (q.isBlank()) cached else cached.filter {
            it.commonName.lowercase().contains(q) || it.scientificName.lowercase().contains(q)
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
        val detail = getGardenDetail(gardenId)
        val sp = getSpecies(null, 1, 50).data.firstOrNull { it.id == speciesId }
            ?: throw TerraveApiException(422, "Select a valid species.")
        val planting = PlantingDto(
            id = "local-${UUID.randomUUID()}",
            plantedAt = "${plantedAt}T00:00:00Z",
            ageYears = ageYears,
            plantedCount = plantedCount,
            establishedCount = plantedCount,
            species = SpeciesRef(sp.id, sp.scientificName, sp.commonName)
        )
        val newList = listOf(planting) + detail.plantings
        val updated = detail.copy(
            garden = detail.garden.copy(plantedCountSummary = newList.sumOf { it.plantedCount }),
            plantings = newList,
            stats = GardenStatsDto(newList.sumOf { it.plantedCount }, newList.sumOf { it.establishedCount })
        )
        upsertCachedGarden(updated, SyncState.PENDING)
        enqueue(
            OutboxOpType.CREATE_PLANTING,
            gardenId,
            "Add ${sp.commonName} (${plantedCount}) · ${detail.garden.gardenCode}",
            toJson(CreatePlantingPayload(gardenId, speciesId, plantedAt, ageYears, plantedCount))
        )
        if (networkMonitor.isEffectivelyOnline.value) syncNow()
        return planting
    }

    override suspend fun recordCountUpdate(
        gardenId: String,
        plantingId: String,
        updateType: String,
        treeCount: Int,
        recordedAt: String
    ): CountUpdateResponse {
        val detail = getGardenDetail(gardenId)
        val newList = detail.plantings.map { p ->
            if (p.id != plantingId) p else if (updateType == "planted") p.copy(plantedCount = treeCount) else p.copy(establishedCount = treeCount)
        }
        upsertCachedGarden(
            detail.copy(
                garden = detail.garden.copy(plantedCountSummary = newList.sumOf { it.plantedCount }),
                plantings = newList,
                stats = GardenStatsDto(newList.sumOf { it.plantedCount }, newList.sumOf { it.establishedCount })
            ),
            SyncState.PENDING
        )
        enqueue(
            OutboxOpType.COUNT_UPDATE,
            gardenId,
            "Update $updateType count ($treeCount) · ${detail.garden.gardenCode}",
            toJson(CountUpdatePayload(gardenId, plantingId, updateType, treeCount, recordedAt))
        )
        if (networkMonitor.isEffectivelyOnline.value) syncNow()
        return CountUpdateResponse(UUID.randomUUID().toString(), updateType, treeCount, "${recordedAt}T00:00:00Z")
    }

    override suspend fun createVisit(gardenId: String, visitedAt: String, notes: String?): VisitDto {
        val detail = getGardenDetail(gardenId)
        val session = readCachedSession()
        val visit = VisitDto(
            id = "local-${UUID.randomUUID()}",
            visitedAt = "${visitedAt}T00:00:00Z",
            notes = notes,
            creator = CreatorRef(session?.user?.id ?: 0, session?.user?.name ?: "Collector")
        )
        upsertCachedGarden(detail.copy(visits = listOf(visit) + detail.visits), SyncState.PENDING)
        enqueue(
            OutboxOpType.CREATE_VISIT,
            gardenId,
            "Record visit · ${detail.garden.gardenCode}",
            toJson(CreateVisitPayload(gardenId, visitedAt, notes))
        )
        if (networkMonitor.isEffectivelyOnline.value) syncNow()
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
        val detail = getGardenDetail(gardenId)
        val record = MonitoringDto(
            id = "local-${UUID.randomUUID()}",
            treeCountAlive = treeCountAlive,
            treeCountDead = treeCountDead,
            healthScore = healthScore,
            notes = notes,
            recordedAt = "${recordedAt}T00:00:00Z"
        )
        upsertCachedGarden(detail.copy(monitoring = listOf(record) + detail.monitoring), SyncState.PENDING)
        enqueue(
            OutboxOpType.CREATE_MONITORING,
            gardenId,
            "Record monitoring · ${detail.garden.gardenCode}",
            toJson(CreateMonitoringPayload(gardenId, treeCountAlive, treeCountDead, healthScore, notes, recordedAt))
        )
        if (networkMonitor.isEffectivelyOnline.value) syncNow()
        return record
    }

    override suspend fun getBreadcrumbChain(unitId: String): List<UnitListItem> {
        if (networkMonitor.isEffectivelyOnline.value && !unitId.startsWith("local-")) {
            runCatching { remote.getBreadcrumbChain(unitId) }.onSuccess { return it }
        }
        val chain = mutableListOf<UnitListItem>()
        val roots = readCachedSession()?.assignments?.map { it.id }?.toSet().orEmpty()
        var cursor: CachedUnitEntity? = dao.getUnit(unitId)
        while (cursor != null) {
            fromJson<UnitListItem>(cursor.listItemJson)?.let { chain.add(it) }
            if (cursor.id in roots) break
            cursor = cursor.parentId?.let { dao.getUnit(it) }
        }
        return chain.reversed()
    }

    // --- Background Subtree Prefetch & Outbox Sync ---

    suspend fun prefetchSubtree(session: SessionPayload) {
        if (!networkMonitor.isEffectivelyOnline.value) return
        runCatching {
            putListBlob(KEY_UNIT_TYPES, session.unitTypes)
            putListBlob(KEY_ASSIGNMENTS, session.assignments)
            session.unitTypes.forEach { t ->
                runCatching { remote.getUnitTemplates(t.id) }.onSuccess { putListBlob("$KEY_TEMPLATE_PREFIX${t.id}", it) }
            }
            runCatching { remote.getSpecies(null, 1, 50) }.onSuccess { putListBlob(KEY_SPECIES, it.data) }
            session.assignments.forEach { root -> prefetchUnitRecursive(root.id) }
        }
    }

    private suspend fun prefetchUnitRecursive(unitId: String) {
        val detail = runCatching { remote.getUnitDetail(unitId) }.getOrNull() ?: return
        val existing = dao.getUnit(unitId)
        if (existing == null || existing.syncState == SyncState.SYNCED) {
            upsertCachedUnit(detail, parentId = detail.parent?.id, syncState = SyncState.SYNCED)
        }
        if (detail.childType != null) {
            val children = runCatching { remote.getUnitChildren(unitId, 1, 50).data }.getOrDefault(emptyList())
            children.forEach { child -> prefetchUnitRecursive(child.id) }
        } else {
            val gardens = runCatching { remote.getUnitGardens(unitId, 1, 50).data }.getOrDefault(emptyList())
            gardens.forEach { g ->
                val gExisting = dao.getGarden(g.id)
                if (gExisting == null || gExisting.syncState == SyncState.SYNCED) {
                    runCatching { remote.getGardenDetail(g.id) }.onSuccess { upsertCachedGarden(it, SyncState.SYNCED) }
                }
            }
        }
    }

    suspend fun retryFailedAndSync() {
        dao.resetFailedOutbox()
        syncNow()
    }

    suspend fun syncNow() {
        if (!networkMonitor.isEffectivelyOnline.value) return
        syncMutex.withLock {
            val pending = dao.getPendingOutbox()
            if (pending.isEmpty()) return
            _syncStatus.value = _syncStatus.value.copy(isSyncing = true, lastSyncError = null)
            var lastErr: String? = null
            for (item in pending) {
                try {
                    processOutboxItem(item)
                    dao.deleteOutboxItem(item.id)
                } catch (e: TerraveApiException) {
                    lastErr = e.message
                    dao.markOutboxStatus(item.id, SyncState.FAILED, e.message)
                } catch (e: Exception) {
                    lastErr = e.message ?: "Sync failed"
                    dao.markOutboxStatus(item.id, SyncState.FAILED, lastErr)
                }
            }
            _syncStatus.value = SyncStatus(
                isSyncing = false,
                lastSyncedAt = if (lastErr == null) System.currentTimeMillis() else _syncStatus.value.lastSyncedAt,
                lastSyncError = lastErr
            )
        }
    }

    private suspend fun processOutboxItem(item: OutboxEntity) {
        when (item.opType) {
            OutboxOpType.CREATE_UNIT -> {
                val p = fromJson<SaveUnitPayload>(item.payloadJson)!!
                val req = p.request.copy(parentId = p.request.parentId?.let { resolveId(it) })
                val remoteUnit = remote.createUnit(req)
                idAliasMap[p.localOrRealId] = remoteUnit.id
                dao.deleteUnit(p.localOrRealId)
                upsertCachedUnit(remoteUnit, parentId = remoteUnit.parent?.id, syncState = SyncState.SYNCED)
            }
            OutboxOpType.UPDATE_UNIT -> {
                val p = fromJson<SaveUnitPayload>(item.payloadJson)!!
                val remoteUnit = remote.updateUnit(resolveId(p.localOrRealId), p.request)
                upsertCachedUnit(remoteUnit, parentId = remoteUnit.parent?.id, syncState = SyncState.SYNCED)
            }
            OutboxOpType.CREATE_GARDEN -> {
                val p = fromJson<CreateGardenPayload>(item.payloadJson)!!
                val g = remote.createGarden(resolveId(p.unitId), p.gardenCode, p.plantedAt)
                idAliasMap[p.localId] = g.id
                dao.deleteGarden(p.localId)
                upsertCachedGarden(remote.getGardenDetail(g.id), SyncState.SYNCED)
            }
            OutboxOpType.UPDATE_GARDEN -> {
                val p = fromJson<UpdateGardenPayload>(item.payloadJson)!!
                val gid = resolveId(p.gardenId)
                remote.updateGarden(gid, p.gardenCode, p.plantedAt)
                upsertCachedGarden(remote.getGardenDetail(gid), SyncState.SYNCED)
            }
            OutboxOpType.SUBMIT_POLYGON -> {
                val p = fromJson<PolygonOutboxPayload>(item.payloadJson)!!
                val gid = resolveId(p.gardenId)
                remote.submitPolygon(gid, p.points)
                upsertCachedGarden(remote.getGardenDetail(gid), SyncState.SYNCED)
            }
            OutboxOpType.RESUBMIT_POLYGON -> {
                val p = fromJson<PolygonOutboxPayload>(item.payloadJson)!!
                val gid = resolveId(p.gardenId)
                remote.resubmitPolygon(gid, p.points)
                upsertCachedGarden(remote.getGardenDetail(gid), SyncState.SYNCED)
            }
            OutboxOpType.CREATE_PLANTING -> {
                val p = fromJson<CreatePlantingPayload>(item.payloadJson)!!
                val gid = resolveId(p.gardenId)
                remote.createPlanting(gid, p.speciesId, p.plantedAt, p.ageYears, p.plantedCount)
                upsertCachedGarden(remote.getGardenDetail(gid), SyncState.SYNCED)
            }
            OutboxOpType.COUNT_UPDATE -> {
                val p = fromJson<CountUpdatePayload>(item.payloadJson)!!
                val gid = resolveId(p.gardenId)
                remote.recordCountUpdate(gid, resolveId(p.plantingId), p.updateType, p.treeCount, p.recordedAt)
                upsertCachedGarden(remote.getGardenDetail(gid), SyncState.SYNCED)
            }
            OutboxOpType.CREATE_VISIT -> {
                val p = fromJson<CreateVisitPayload>(item.payloadJson)!!
                val gid = resolveId(p.gardenId)
                remote.createVisit(gid, p.visitedAt, p.notes)
                upsertCachedGarden(remote.getGardenDetail(gid), SyncState.SYNCED)
            }
            OutboxOpType.CREATE_MONITORING -> {
                val p = fromJson<CreateMonitoringPayload>(item.payloadJson)!!
                val gid = resolveId(p.gardenId)
                remote.createMonitoring(gid, p.alive, p.dead, p.healthScore, p.notes, p.recordedAt)
                upsertCachedGarden(remote.getGardenDetail(gid), SyncState.SYNCED)
            }
        }
    }

    // --- Helpers ---

    private fun resolveId(id: String): String = idAliasMap[id] ?: id

    private suspend fun enqueue(opType: String, entityId: String, label: String, payloadJson: String) {
        dao.enqueueOutbox(OutboxEntity(opType = opType, entityId = entityId, label = label, payloadJson = payloadJson))
    }

    private suspend fun cacheSession(payload: SessionPayload) {
        dao.putBlob(CachedBlobEntity(KEY_SESSION, toJson(payload)))
        putListBlob(KEY_UNIT_TYPES, payload.unitTypes)
        putListBlob(KEY_ASSIGNMENTS, payload.assignments)
    }

    suspend fun getCachedSession(): SessionPayload? = readCachedSession()

    private suspend fun readCachedSession(): SessionPayload? =
        dao.getBlob(KEY_SESSION)?.let { fromJson<SessionPayload>(it) }

    private suspend fun upsertCachedUnit(detail: UnitDetail, parentId: String?, syncState: String) {
        val existingEntity = dao.getUnit(detail.id)
        val existingIdentifiers = existingEntity
            ?.let { fromJson<UnitListItem>(it.listItemJson)?.identifiers }
            .orEmpty()
        val templateIdentifiers = detail.templates.flatMap { it.fields }
            .filter { it.isIdentifier && !it.textValue.isNullOrBlank() }
            .map { UnitIdentifier(it.fieldName, it.textValue.orEmpty()) }
        val resolvedIdentifiers = (detail.identifiers + templateIdentifiers + existingIdentifiers)
            .filter { it.value.isNotBlank() }
            .distinctBy { it.value.trim().lowercase() }
            .ifEmpty { listOf(UnitIdentifier("${detail.unitType.name} Name", detail.name)) }

        val effectiveParentId = parentId ?: existingEntity?.parentId
        val listItem = UnitListItem(
            id = detail.id,
            code = detail.code,
            name = detail.name,
            path = detail.path,
            parentId = effectiveParentId,
            unitType = detail.unitType,
            childType = detail.childType,
            hasChildren = detail.childrenCount > 0,
            childrenCount = detail.childrenCount,
            gardensCount = detail.gardensCount,
            identifiers = resolvedIdentifiers,
            createdAt = detail.createdAt
        )
        dao.upsertUnit(
            CachedUnitEntity(
                id = detail.id,
                parentId = effectiveParentId,
                unitTypeId = detail.unitType.id,
                code = detail.code,
                name = detail.name,
                path = detail.path,
                listItemJson = toJson(listItem),
                detailJson = toJson(detail),
                syncState = syncState
            )
        )
    }

    private suspend fun bumpParentChildCount(parentId: String?) {
        if (parentId.isNullOrBlank()) return
        val parent = dao.getUnit(parentId) ?: return
        val detail = fromJson<UnitDetail>(parent.detailJson) ?: return
        upsertCachedUnit(detail.copy(childrenCount = detail.childrenCount + 1), parent.parentId, parent.syncState)
    }

    private suspend fun upsertCachedGarden(detail: GardenDetailDto, syncState: String) {
        dao.upsertGarden(
            CachedGardenEntity(
                id = detail.garden.id,
                unitId = detail.garden.unit.id,
                gardenCode = detail.garden.gardenCode,
                summaryJson = toJson(detail.garden),
                detailJson = toJson(detail),
                syncState = syncState
            )
        )
    }

    private fun buildDetailTemplates(templates: List<ProfileTemplateDef>, req: SaveUnitRequest): List<UnitDetailTemplate> =
        templates.sortedBy { it.sortOrder }.map { tpl ->
            UnitDetailTemplate(
                id = tpl.id,
                name = tpl.name,
                fields = tpl.fields.sortedBy { it.sortOrder }
                    .filter { f -> f.dependsOnFieldId == null || req.profile[f.dependsOnFieldId] == f.dependsOnValue }
                    .map { f ->
                        UnitFieldValue(
                            id = f.id,
                            fieldName = f.fieldName,
                            fieldType = f.fieldType,
                            textValue = if (f.fieldType == "location") null else req.profile[f.id],
                            locationValue = req.locations[f.id],
                            url = req.uploadUris[f.id] ?: req.uploadLabels[f.id],
                            isIdentifier = f.isIdentifier
                        )
                    }
            )
        }

    private fun UnitTypeDto.toRef() = UnitTypeRef(id, name, pluralName, icon, levelOrder)

    private fun <T> paginate(items: List<T>, page: Int, perPage: Int): PaginatedResponse<T> {
        val safePerPage = perPage.coerceIn(1, 50)
        val total = items.size
        val lastPage = if (total == 0) 1 else ((total - 1) / safePerPage) + 1
        val safePage = page.coerceIn(1, lastPage)
        val start = (safePage - 1) * safePerPage
        val slice = if (start >= total) emptyList() else items.subList(start, minOf(start + safePerPage, total))
        return PaginatedResponse(slice, safePage, lastPage, safePerPage, total)
    }

    private inline fun <reified T> toJson(value: T): String = moshi.adapter(T::class.java).toJson(value)
    private inline fun <reified T> fromJson(json: String): T? =
        runCatching { moshi.adapter(T::class.java).fromJson(json) }.getOrNull()

    private suspend inline fun <reified T> putListBlob(key: String, list: List<T>) {
        val type = Types.newParameterizedType(List::class.java, T::class.java)
        val json = moshi.adapter<List<T>>(type).toJson(list)
        dao.putBlob(CachedBlobEntity(key, json))
    }

    private suspend inline fun <reified T> getListBlob(key: String): List<T> {
        val json = dao.getBlob(key) ?: return emptyList()
        val type = Types.newParameterizedType(List::class.java, T::class.java)
        return runCatching { moshi.adapter<List<T>>(type).fromJson(json) }.getOrNull().orEmpty()
    }

    companion object {
        private const val KEY_SESSION = "session_payload"
        private const val KEY_UNIT_TYPES = "unit_types"
        private const val KEY_ASSIGNMENTS = "assignments"
        private const val KEY_SPECIES = "species_catalog"
        private const val KEY_TEMPLATE_PREFIX = "templates_"
    }
}
