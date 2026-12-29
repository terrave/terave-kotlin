package com.example.data.model

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class DataEnvelope<T>(
    @Json(name = "data") val data: T
)

@JsonClass(generateAdapter = true)
data class PaginatedResponse<T>(
    @Json(name = "data") val data: List<T>,
    @Json(name = "current_page") val currentPage: Int,
    @Json(name = "last_page") val lastPage: Int,
    @Json(name = "per_page") val perPage: Int,
    @Json(name = "total") val total: Int,
    @Json(name = "next_page_url") val nextPageUrl: String? = null,
    @Json(name = "prev_page_url") val prevPageUrl: String? = null
)

@JsonClass(generateAdapter = true)
data class OrganisationOption(
    @Json(name = "id") val id: String,
    @Json(name = "name") val name: String,
    @Json(name = "slug") val slug: String,
    @Json(name = "role") val role: String = ""
)

@JsonClass(generateAdapter = true)
data class ApiErrorResponse(
    @Json(name = "message") val message: String,
    @Json(name = "errors") val errors: Map<String, List<String>> = emptyMap(),
    @Json(name = "organisations") val organisations: List<OrganisationOption> = emptyList()
)

sealed interface ServerCheckResult {
    data object Idle : ServerCheckResult
    data class Checking(val url: String) : ServerCheckResult
    data class Reachable(
        val url: String,
        val statusCode: Int,
        val elapsedMs: Long,
        val versionSummary: String,
        val rawBody: String? = null
    ) : ServerCheckResult
    data class Unreachable(
        val url: String,
        val statusCode: Int?,
        val elapsedMs: Long,
        val title: String,
        val hint: String,
        val technicalDetails: String
    ) : ServerCheckResult
}

@JsonClass(generateAdapter = true)
data class OkPayload(
    @Json(name = "ok") val ok: Boolean
)

@JsonClass(generateAdapter = true)
data class UserDto(
    @Json(name = "id") val id: Int,
    @Json(name = "name") val name: String,
    @Json(name = "email") val email: String
)

@JsonClass(generateAdapter = true)
data class OrganisationDto(
    @Json(name = "id") val id: String,
    @Json(name = "name") val name: String,
    @Json(name = "slug") val slug: String
)

@JsonClass(generateAdapter = true)
data class LoginRequest(
    @Json(name = "email") val email: String,
    @Json(name = "password") val password: String,
    @Json(name = "device_name") val deviceName: String,
    @Json(name = "organisation_id") val organisationId: String? = null
)

@JsonClass(generateAdapter = true)
data class SessionPayload(
    @Json(name = "token") val token: String? = null,
    @Json(name = "user") val user: UserDto,
    @Json(name = "organisation") val organisation: OrganisationDto,
    @Json(name = "role") val role: String,
    @Json(name = "can_collect") val canCollect: Boolean = true,
    @Json(name = "assignments") val assignments: List<UnitListItem> = emptyList(),
    @Json(name = "unit_types") val unitTypes: List<UnitTypeDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class UnitTypeRef(
    @Json(name = "id") val id: String,
    @Json(name = "name") val name: String,
    @Json(name = "plural_name") val pluralName: String,
    @Json(name = "icon") val icon: String,
    @Json(name = "level_order") val levelOrder: Int
)

@JsonClass(generateAdapter = true)
data class UnitTypeDto(
    @Json(name = "id") val id: String,
    @Json(name = "name") val name: String,
    @Json(name = "plural_name") val pluralName: String,
    @Json(name = "icon") val icon: String,
    @Json(name = "level_order") val levelOrder: Int,
    @Json(name = "code_prefix") val codePrefix: String? = null,
    @Json(name = "code_strategy") val codeStrategy: String = "sequential",
    @Json(name = "code_padding") val codePadding: Int = 2,
    @Json(name = "preview_next_code") val previewNextCode: String? = null,
    @Json(name = "is_leaf") val isLeaf: Boolean = false,
    @Json(name = "child_type_id") val childTypeId: String? = null
)

@JsonClass(generateAdapter = true)
data class UnitIdentifier(
    @Json(name = "field_name") val fieldName: String = "",
    @Json(name = "value") val value: String = ""
)

@JsonClass(generateAdapter = true)
data class UnitParentRef(
    @Json(name = "id") val id: String,
    @Json(name = "code") val code: String,
    @Json(name = "name") val name: String
)

@JsonClass(generateAdapter = true)
data class UnitListItem(
    @Json(name = "id") val id: String,
    @Json(name = "code") val code: String,
    @Json(name = "name") val name: String,
    @Json(name = "path") val path: String,
    @Json(name = "parent_id") val parentId: String? = null,
    @Json(name = "unit_type") val unitType: UnitTypeRef,
    @Json(name = "child_type") val childType: UnitTypeRef? = null,
    @Json(name = "has_children") val hasChildren: Boolean = false,
    @Json(name = "children_count") val childrenCount: Int = 0,
    @Json(name = "gardens_count") val gardensCount: Int = 0,
    @Json(name = "identifiers") val identifiers: List<UnitIdentifier> = emptyList(),
    @Json(name = "created_at") val createdAt: String
) {
    /**
     * Per contract: "Prefer identifier values for the row title when present;
     * fall back to name, then code."
     */
    val displayTitle: String
        get() {
            val nonCodeId = identifiers.firstOrNull {
                !it.fieldName.endsWith("ID", ignoreCase = true) && it.value.isNotBlank()
            }?.value
            return nonCodeId ?: name.ifBlank { code }.ifBlank {
                identifiers.firstOrNull { it.value.isNotBlank() }?.value.orEmpty()
            }
        }
}

@JsonClass(generateAdapter = true)
data class LocationValue(
    @Json(name = "lat") val lat: Double,
    @Json(name = "lng") val lng: Double
)

data class UnitFieldValue(
    val id: String,
    val fieldName: String,
    val fieldType: String,
    val textValue: String? = null,
    val locationValue: LocationValue? = null,
    val url: String? = null,
    val isIdentifier: Boolean = false
)

data class UnitDetailTemplate(
    val id: String,
    val name: String,
    val fields: List<UnitFieldValue>
)

data class UnitDetail(
    val id: String,
    val code: String,
    val name: String,
    val path: String,
    val parent: UnitParentRef?,
    val unitType: UnitTypeRef,
    val childType: UnitTypeRef?,
    val childrenCount: Int,
    val gardensCount: Int,
    val createdAt: String,
    val templates: List<UnitDetailTemplate>,
    val identifiers: List<UnitIdentifier> = emptyList()
)

@JsonClass(generateAdapter = true)
data class TemplateFieldDef(
    @Json(name = "id") val id: String,
    @Json(name = "field_name") val fieldName: String,
    @Json(name = "field_type") val fieldType: String,
    @Json(name = "is_required") val isRequired: Boolean = false,
    @Json(name = "is_unique") val isUnique: Boolean = false,
    @Json(name = "is_identifier") val isIdentifier: Boolean = false,
    @Json(name = "field_options") val fieldOptions: List<String> = emptyList(),
    @Json(name = "sort_order") val sortOrder: Int = 0,
    @Json(name = "depends_on_field_id") val dependsOnFieldId: String? = null,
    @Json(name = "depends_on_value") val dependsOnValue: String? = null
)

@JsonClass(generateAdapter = true)
data class ProfileTemplateDef(
    @Json(name = "id") val id: String,
    @Json(name = "name") val name: String,
    @Json(name = "sort_order") val sortOrder: Int = 0,
    @Json(name = "fields") val fields: List<TemplateFieldDef> = emptyList()
)

data class SaveUnitRequest(
    val unitTypeId: String?,
    val parentId: String?,
    val name: String,
    val code: String?,
    val profile: Map<String, String>,
    val locations: Map<String, LocationValue>,
    val uploadLabels: Map<String, String> = emptyMap(),
    val uploadUris: Map<String, String> = emptyMap()
)

@JsonClass(generateAdapter = true)
data class GeoPointDto(
    @Json(name = "type") val type: String = "Point",
    @Json(name = "coordinates") val coordinates: List<Double>
)

@JsonClass(generateAdapter = true)
data class GeoPolygonDto(
    @Json(name = "type") val type: String = "Polygon",
    @Json(name = "coordinates") val coordinates: List<List<List<Double>>>
)

@JsonClass(generateAdapter = true)
data class GardenUnitRef(
    @Json(name = "id") val id: String,
    @Json(name = "code") val code: String,
    @Json(name = "name") val name: String,
    @Json(name = "type") val type: String
)

@JsonClass(generateAdapter = true)
data class PolygonDto(
    @Json(name = "id") val id: String,
    @Json(name = "geometry") val geometry: GeoPolygonDto,
    @Json(name = "area_hectares") val areaHectares: Double,
    @Json(name = "status") val status: String,
    @Json(name = "created_at") val createdAt: String,
    val flagReason: String? = null
)

@JsonClass(generateAdapter = true)
data class GardenDto(
    @Json(name = "id") val id: String,
    @Json(name = "garden_code") val gardenCode: String,
    @Json(name = "status") val status: String,
    @Json(name = "planted_at") val plantedAt: String? = null,
    @Json(name = "verified_at") val verifiedAt: String? = null,
    @Json(name = "created_at") val createdAt: String,
    @Json(name = "centerpoint") val centerpoint: GeoPointDto? = null,
    @Json(name = "unit") val unit: GardenUnitRef,
    @Json(name = "polygon") val polygon: PolygonDto? = null,
    val plantedCountSummary: Int = 0
)

@JsonClass(generateAdapter = true)
data class GardenStatsDto(
    @Json(name = "planted") val planted: Int,
    @Json(name = "established") val established: Int
)

@JsonClass(generateAdapter = true)
data class SpeciesDto(
    @Json(name = "id") val id: String,
    @Json(name = "scientific_name") val scientificName: String,
    @Json(name = "common_name") val commonName: String,
    @Json(name = "genus") val genus: String,
    @Json(name = "family") val family: String,
    @Json(name = "planting_unit_form") val plantingUnitForm: String
)

@JsonClass(generateAdapter = true)
data class SpeciesRef(
    @Json(name = "id") val id: String,
    @Json(name = "scientific_name") val scientificName: String,
    @Json(name = "common_name") val commonName: String
)

@JsonClass(generateAdapter = true)
data class PlantingDto(
    @Json(name = "id") val id: String,
    @Json(name = "planted_at") val plantedAt: String,
    @Json(name = "age_years") val ageYears: Int,
    @Json(name = "planted_count") val plantedCount: Int,
    @Json(name = "established_count") val establishedCount: Int,
    @Json(name = "species") val species: SpeciesRef
)

@JsonClass(generateAdapter = true)
data class CountUpdateResponse(
    @Json(name = "id") val id: String,
    @Json(name = "update_type") val updateType: String,
    @Json(name = "tree_count") val treeCount: Int,
    @Json(name = "recorded_at") val recordedAt: String
)

@JsonClass(generateAdapter = true)
data class CreatorRef(
    @Json(name = "id") val id: Int,
    @Json(name = "name") val name: String
)

@JsonClass(generateAdapter = true)
data class VisitDto(
    @Json(name = "id") val id: String,
    @Json(name = "visited_at") val visitedAt: String,
    @Json(name = "notes") val notes: String? = null,
    @Json(name = "creator") val creator: CreatorRef
)

@JsonClass(generateAdapter = true)
data class MonitoringDto(
    @Json(name = "id") val id: String,
    @Json(name = "tree_count_alive") val treeCountAlive: Int,
    @Json(name = "tree_count_dead") val treeCountDead: Int,
    @Json(name = "health_score") val healthScore: Int? = null,
    @Json(name = "notes") val notes: String? = null,
    @Json(name = "recorded_at") val recordedAt: String
)

@JsonClass(generateAdapter = true)
data class GardenDetailDto(
    @Json(name = "garden") val garden: GardenDto,
    @Json(name = "plantings") val plantings: List<PlantingDto>,
    @Json(name = "visits") val visits: List<VisitDto>,
    @Json(name = "monitoring") val monitoring: List<MonitoringDto>,
    @Json(name = "stats") val stats: GardenStatsDto
)

@JsonClass(generateAdapter = true)
data class CreateGardenRequest(
    @Json(name = "unit_id") val unitId: String,
    @Json(name = "garden_code") val gardenCode: String? = null,
    @Json(name = "planted_at") val plantedAt: String? = null
)

@JsonClass(generateAdapter = true)
data class UpdateGardenRequest(
    @Json(name = "garden_code") val gardenCode: String,
    @Json(name = "planted_at") val plantedAt: String? = null
)

@JsonClass(generateAdapter = true)
data class PolygonRequest(
    @Json(name = "geometry") val geometry: GeoPolygonDto
)

@JsonClass(generateAdapter = true)
data class CreatePlantingRequest(
    @Json(name = "species_id") val speciesId: String,
    @Json(name = "planted_at") val plantedAt: String,
    @Json(name = "age_years") val ageYears: Int,
    @Json(name = "planted_count") val plantedCount: Int
)

@JsonClass(generateAdapter = true)
data class CountUpdateRequest(
    @Json(name = "update_type") val updateType: String,
    @Json(name = "tree_count") val treeCount: Int,
    @Json(name = "recorded_at") val recordedAt: String
)

@JsonClass(generateAdapter = true)
data class CreateVisitRequest(
    @Json(name = "visited_at") val visitedAt: String,
    @Json(name = "notes") val notes: String? = null
)

@JsonClass(generateAdapter = true)
data class CreateMonitoringRequest(
    @Json(name = "tree_count_alive") val treeCountAlive: Int,
    @Json(name = "tree_count_dead") val treeCountDead: Int,
    @Json(name = "health_score") val healthScore: Int? = null,
    @Json(name = "notes") val notes: String? = null,
    @Json(name = "recorded_at") val recordedAt: String
)
