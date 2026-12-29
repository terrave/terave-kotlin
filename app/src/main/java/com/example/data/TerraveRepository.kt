package com.example.data

import com.example.data.model.CountUpdateResponse
import com.example.data.model.GardenDetailDto
import com.example.data.model.GardenDto
import com.example.data.model.MonitoringDto
import com.example.data.model.PaginatedResponse
import com.example.data.model.PlantingDto
import com.example.data.model.ProfileTemplateDef
import com.example.data.model.SaveUnitRequest
import com.example.data.model.ServerCheckResult
import com.example.data.model.SessionPayload
import com.example.data.model.SpeciesDto
import com.example.data.model.UnitDetail
import com.example.data.model.UnitListItem
import com.example.data.model.UnitTypeDto
import com.example.data.model.VisitDto
import com.example.core.LatLngPoint

interface TerraveRepository {
    fun getStoredToken(): String?
    fun getStoredEmail(): String?
    suspend fun checkServerVersion(): ServerCheckResult
    suspend fun login(
        email: String,
        password: String,
        deviceName: String,
        organisationId: String? = null
    ): SessionPayload
    suspend fun logout()
    suspend fun me(): SessionPayload
    suspend fun getUnitTypes(): List<UnitTypeDto>
    suspend fun getAssignments(page: Int = 1, perPage: Int = 20): PaginatedResponse<UnitListItem>
    suspend fun getUnitDetail(unitId: String): UnitDetail
    suspend fun getUnitChildren(unitId: String, page: Int = 1, perPage: Int = 20): PaginatedResponse<UnitListItem>
    suspend fun getUnitGardens(unitId: String, page: Int = 1, perPage: Int = 20): PaginatedResponse<GardenDto>
    suspend fun searchUnits(unitTypeId: String?, query: String, page: Int = 1, perPage: Int = 20): PaginatedResponse<UnitListItem>
    suspend fun getUnitTemplates(unitTypeId: String): List<ProfileTemplateDef>
    suspend fun createUnit(request: SaveUnitRequest): UnitDetail
    suspend fun updateUnit(unitId: String, request: SaveUnitRequest): UnitDetail
    suspend fun getGardenDetail(gardenId: String): GardenDetailDto
    suspend fun createGarden(unitId: String, gardenCode: String?, plantedAt: String?): GardenDto
    suspend fun updateGarden(gardenId: String, gardenCode: String, plantedAt: String?): GardenDto
    suspend fun submitPolygon(gardenId: String, points: List<LatLngPoint>): GardenDto
    suspend fun resubmitPolygon(gardenId: String, points: List<LatLngPoint>): GardenDto
    suspend fun getSpecies(query: String?, page: Int = 1, perPage: Int = 50): PaginatedResponse<SpeciesDto>
    suspend fun createPlanting(gardenId: String, speciesId: String, plantedAt: String, ageYears: Int, plantedCount: Int): PlantingDto
    suspend fun recordCountUpdate(gardenId: String, plantingId: String, updateType: String, treeCount: Int, recordedAt: String): CountUpdateResponse
    suspend fun createVisit(gardenId: String, visitedAt: String, notes: String?): VisitDto
    suspend fun createMonitoring(
        gardenId: String,
        treeCountAlive: Int,
        treeCountDead: Int,
        healthScore: Int?,
        notes: String?,
        recordedAt: String
    ): MonitoringDto
    suspend fun getBreadcrumbChain(unitId: String): List<UnitListItem>
}
