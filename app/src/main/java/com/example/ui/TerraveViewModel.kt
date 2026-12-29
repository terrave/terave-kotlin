package com.example.ui

import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.core.LatLngPoint
import com.example.data.OfflineFirstTerraveRepository
import com.example.data.TerraveRepository
import com.example.data.local.OutboxEntity
import com.example.data.model.GardenDetailDto
import com.example.data.model.GardenDto
import com.example.data.model.OrganisationOption
import com.example.data.model.ProfileTemplateDef
import com.example.data.model.SaveUnitRequest
import com.example.data.model.ServerCheckResult
import com.example.data.model.SessionPayload
import com.example.data.model.SpeciesDto
import com.example.data.model.UnitDetail
import com.example.data.model.UnitListItem
import com.example.data.model.UnitTypeDto
import com.example.data.network.TerraveApiException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Stack-based navigation routes aligned to the Terrave contract hierarchy:
 * Login -> Assignments -> Unit(stack) -> UnitForm -> Garden -> Boundary -> Search -> Account
 */
sealed interface TerraveRoute {
    data object Login : TerraveRoute
    data object Assignments : TerraveRoute
    data object Search : TerraveRoute
    data object Account : TerraveRoute
    data class UnitScreen(val unitId: String) : TerraveRoute
    data class UnitForm(
        val parentId: String?,
        val unitTypeId: String,
        val editingUnitId: String? = null
    ) : TerraveRoute
    data class GardenScreen(val gardenId: String) : TerraveRoute
    data class BoundaryScreen(val gardenId: String) : TerraveRoute
}

data class UnitScreenState(
    val isLoading: Boolean = false,
    val detail: UnitDetail? = null,
    val children: List<UnitListItem> = emptyList(),
    val gardens: List<GardenDto> = emptyList(),
    val error: String? = null,
    val activeTab: Int = 1 // 0 = Profile, 1 = Children/Gardens (collection-first!)
)

data class UnitFormState(
    val isLoading: Boolean = false,
    val isSaving: Boolean = false,
    val unitType: UnitTypeDto? = null,
    val parentName: String? = null,
    val templates: List<ProfileTemplateDef> = emptyList(),
    val initialDetail: UnitDetail? = null,
    val error: String? = null,
    val fieldErrors: Map<String, String> = emptyMap()
)

data class TerraveUiState(
    val isBootstrapping: Boolean = true,
    val session: SessionPayload? = null,
    val assignments: List<UnitListItem> = emptyList(),
    val unitTypes: List<UnitTypeDto> = emptyList(),
    val assignmentsLoading: Boolean = false,
    val assignmentsError: String? = null,

    // Navigation & per-assignment drill-down stack
    val route: TerraveRoute = TerraveRoute.Login,
    val unitStack: List<UnitListItem> = emptyList(),
    val backStack: List<TerraveRoute> = emptyList(),

    // Login & pre-login server check
    val loginLoading: Boolean = false,
    val loginError: String? = null,
    val loginTechnicalDetails: String? = null,
    val loginFieldErrors: Map<String, String> = emptyMap(),
    val pendingOrganisations: List<OrganisationOption> = emptyList(),
    val serverCheck: ServerCheckResult = ServerCheckResult.Idle,

    // Unit screen cache (retains session state)
    val unitState: UnitScreenState = UnitScreenState(),

    // Unit form
    val unitFormState: UnitFormState = UnitFormState(),

    // Search
    val searchQuery: String = "",
    val searchTypeFilterId: String? = null,
    val searchResults: List<UnitListItem> = emptyList(),
    val searchLoading: Boolean = false,
    val searchError: String? = null,

    // Garden
    val gardenLoading: Boolean = false,
    val gardenDetail: GardenDetailDto? = null,
    val gardenError: String? = null,
    val pendingGardenToMap: GardenDto? = null,
    val gardenActionBusy: Boolean = false,
    val gardenActionError: String? = null,

    // Species cache
    val species: List<SpeciesDto> = emptyList(),

    // Offline-first & automatic reachability state
    val isOnline: Boolean = true,
    val pendingSyncCount: Int = 0,
    val cachedUnitsCount: Int = 0,
    val cachedGardensCount: Int = 0,
    val isSyncing: Boolean = false,
    val outboxItems: List<OutboxEntity> = emptyList(),

    // Transient UI events
    val snackMessage: String? = null,
    val hapticPulse: Int = 0
)

class TerraveViewModel(
    private val repository: TerraveRepository
) : ViewModel() {

    private val offlineRepo: OfflineFirstTerraveRepository? = repository as? OfflineFirstTerraveRepository

    private val _uiState = MutableStateFlow(TerraveUiState())
    val uiState: StateFlow<TerraveUiState> = _uiState.asStateFlow()

    // In-memory session cache of tab selection per unit
    private val unitTabMemory = mutableMapOf<String, Int>()

    init {
        observeOfflineState()
        bootstrapSession()
    }

    private fun observeOfflineState() {
        val repo = offlineRepo ?: return
        viewModelScope.launch {
            repo.networkMonitor.isEffectivelyOnline.collect { online ->
                _uiState.update { it.copy(isOnline = online) }
            }
        }
        viewModelScope.launch {
            repo.pendingCountFlow.collect { count ->
                _uiState.update { it.copy(pendingSyncCount = count) }
            }
        }
        viewModelScope.launch {
            repo.cachedUnitsCountFlow.collect { count ->
                _uiState.update { it.copy(cachedUnitsCount = count) }
            }
        }
        viewModelScope.launch {
            repo.cachedGardensCountFlow.collect { count ->
                _uiState.update { it.copy(cachedGardensCount = count) }
            }
        }
        viewModelScope.launch {
            repo.outboxFlow.collect { items ->
                _uiState.update { it.copy(outboxItems = items) }
            }
        }
        viewModelScope.launch {
            repo.syncStatus.collect { status ->
                _uiState.update { it.copy(isSyncing = status.isSyncing) }
            }
        }
    }

    fun onAppForegroundChanged(inForeground: Boolean) {
        offlineRepo?.networkMonitor?.setAppInForeground(inForeground)
    }

    fun syncNow() {
        val repo = offlineRepo ?: return
        viewModelScope.launch {
            val reachable = repo.networkMonitor.probeServerOnce()
            if (!reachable) {
                _uiState.update { it.copy(snackMessage = "Server unreachable right now — will sync automatically when back online") }
                return@launch
            }
            repo.retryFailedAndSync()
            _uiState.update { it.copy(snackMessage = "Sync complete") }
        }
    }

    fun checkServerVersion() {
        viewModelScope.launch {
            _uiState.update { it.copy(serverCheck = ServerCheckResult.Checking("...")) }
            val result = repository.checkServerVersion()
            _uiState.update { it.copy(serverCheck = result) }
        }
    }

    fun dismissOrganisationPicker() {
        _uiState.update { it.copy(pendingOrganisations = emptyList()) }
    }

    fun bootstrapSession() {
        viewModelScope.launch {
            if (repository.getStoredToken().isNullOrBlank()) {
                _uiState.update { it.copy(isBootstrapping = false, route = TerraveRoute.Login) }
                return@launch
            }
            // Open Home immediately using cached Room session if available,
            // otherwise render skeleton loading placeholders while /me fetches.
            val cached = offlineRepo?.getCachedSession()
            _uiState.update {
                it.copy(
                    isBootstrapping = false,
                    session = cached,
                    assignments = cached?.assignments.orEmpty(),
                    unitTypes = cached?.unitTypes.orEmpty(),
                    assignmentsLoading = true,
                    assignmentsError = null,
                    route = TerraveRoute.Assignments
                )
            }
            try {
                val me = repository.me()
                _uiState.update {
                    it.copy(
                        session = me,
                        assignments = me.assignments,
                        unitTypes = me.unitTypes,
                        assignmentsLoading = false,
                        assignmentsError = null
                    )
                }
                preloadSpecies()
            } catch (e: TerraveApiException) {
                if (e.isUnauthorized) {
                    handleAuthError(e)
                } else {
                    _uiState.update {
                        it.copy(
                            assignmentsLoading = false,
                            assignmentsError = if (cached == null) e.message else null
                        )
                    }
                }
            }
        }
    }

    fun refreshOnResume() {
        if (_uiState.value.session == null) return
        viewModelScope.launch {
            try {
                val me = repository.me()
                _uiState.update {
                    it.copy(
                        session = me,
                        assignments = me.assignments,
                        unitTypes = me.unitTypes
                    )
                }
            } catch (e: TerraveApiException) {
                handleAuthError(e)
            }
        }
    }

    fun login(email: String, password: String, organisationId: String? = null) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    loginLoading = true,
                    loginError = null,
                    loginTechnicalDetails = null,
                    loginFieldErrors = emptyMap(),
                    pendingOrganisations = if (organisationId != null) emptyList() else it.pendingOrganisations
                )
            }
            try {
                val deviceName = "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}"
                val payload = repository.login(email, password, deviceName, organisationId)
                _uiState.update {
                    it.copy(
                        loginLoading = false,
                        pendingOrganisations = emptyList(),
                        session = payload,
                        assignments = payload.assignments,
                        unitTypes = payload.unitTypes,
                        route = TerraveRoute.Assignments,
                        unitStack = emptyList(),
                        backStack = emptyList(),
                        hapticPulse = it.hapticPulse + 1
                    )
                }
                preloadSpecies()
            } catch (e: TerraveApiException) {
                _uiState.update {
                    it.copy(
                        loginLoading = false,
                        loginError = e.message,
                        loginTechnicalDetails = e.technicalDetails,
                        pendingOrganisations = e.organisations,
                        loginFieldErrors = if (e.organisations.isNotEmpty()) emptyMap() else e.fieldErrors.mapValues { entry -> entry.value.firstOrNull().orEmpty() }
                    )
                }
            }
        }
    }

    fun logout() {
        viewModelScope.launch {
            runCatching { repository.logout() }
            unitTabMemory.clear()
            _uiState.value = TerraveUiState(isBootstrapping = false, route = TerraveRoute.Login)
        }
    }

    fun reloadAssignments() {
        viewModelScope.launch {
            _uiState.update { it.copy(assignmentsLoading = true, assignmentsError = null) }
            try {
                val page = repository.getAssignments()
                _uiState.update { it.copy(assignmentsLoading = false, assignments = page.data) }
            } catch (e: TerraveApiException) {
                handleAuthError(e)
                _uiState.update { it.copy(assignmentsLoading = false, assignmentsError = e.message) }
            }
        }
    }

    private fun preloadSpecies() {
        viewModelScope.launch {
            runCatching {
                val resp = repository.getSpecies(query = null, perPage = 50)
                _uiState.update { it.copy(species = resp.data) }
            }
        }
    }

    fun searchSpecies(query: String) {
        viewModelScope.launch {
            runCatching {
                val resp = repository.getSpecies(query = query, perPage = 50)
                _uiState.update { it.copy(species = resp.data) }
            }
        }
    }

    // --- Navigation ---

    fun openRootAssignment(item: UnitListItem) {
        _uiState.update {
            it.copy(
                unitStack = listOf(item),
                backStack = listOf(TerraveRoute.Assignments),
                route = TerraveRoute.UnitScreen(item.id)
            )
        }
        loadUnit(item.id)
    }

    fun openChildUnit(item: UnitListItem) {
        val current = _uiState.value.route
        _uiState.update {
            it.copy(
                unitStack = it.unitStack + item,
                backStack = it.backStack + current,
                route = TerraveRoute.UnitScreen(item.id)
            )
        }
        loadUnit(item.id)
    }

    fun openBreadcrumbIndex(index: Int) {
        val stack = _uiState.value.unitStack
        if (index !in stack.indices) return
        val target = stack[index]
        val trimmed = stack.take(index + 1)
        val backRoutes = listOf(TerraveRoute.Assignments) + trimmed.dropLast(1).map { TerraveRoute.UnitScreen(it.id) }
        _uiState.update {
            it.copy(
                unitStack = trimmed,
                backStack = backRoutes,
                route = TerraveRoute.UnitScreen(target.id)
            )
        }
        loadUnit(target.id)
    }

    fun openSearchResult(item: UnitListItem) {
        viewModelScope.launch {
            try {
                val chain = repository.getBreadcrumbChain(item.id)
                val backRoutes = listOf(TerraveRoute.Assignments) + chain.dropLast(1).map { TerraveRoute.UnitScreen(it.id) }
                _uiState.update {
                    it.copy(
                        unitStack = chain,
                        backStack = backRoutes,
                        route = TerraveRoute.UnitScreen(item.id)
                    )
                }
                loadUnit(item.id)
            } catch (e: TerraveApiException) {
                handleAuthError(e)
                _uiState.update { it.copy(snackMessage = e.message) }
            }
        }
    }

    fun openSearch() {
        val current = _uiState.value.route
        _uiState.update {
            it.copy(
                backStack = it.backStack + current,
                route = TerraveRoute.Search
            )
        }
    }

    fun openAccount() {
        val current = _uiState.value.route
        _uiState.update {
            it.copy(
                backStack = it.backStack + current,
                route = TerraveRoute.Account
            )
        }
    }

    fun openCreateUnitForm(parentId: String, childTypeId: String) {
        val current = _uiState.value.route
        val parentName = _uiState.value.unitState.detail?.name
        val typeDto = _uiState.value.unitTypes.firstOrNull { it.id == childTypeId }
        _uiState.update {
            it.copy(
                backStack = it.backStack + current,
                route = TerraveRoute.UnitForm(parentId, childTypeId, null),
                unitFormState = UnitFormState(
                    isLoading = true,
                    unitType = typeDto,
                    parentName = parentName
                )
            )
        }
        viewModelScope.launch {
            try {
                val templates = repository.getUnitTemplates(childTypeId)
                _uiState.update {
                    it.copy(unitFormState = it.unitFormState.copy(isLoading = false, templates = templates))
                }
            } catch (e: TerraveApiException) {
                handleAuthError(e)
                _uiState.update {
                    it.copy(unitFormState = it.unitFormState.copy(isLoading = false, error = e.message))
                }
            }
        }
    }

    fun openEditUnitForm(detail: UnitDetail) {
        val current = _uiState.value.route
        val typeDto = _uiState.value.unitTypes.firstOrNull { it.id == detail.unitType.id }
        _uiState.update {
            it.copy(
                backStack = it.backStack + current,
                route = TerraveRoute.UnitForm(detail.parent?.id, detail.unitType.id, detail.id),
                unitFormState = UnitFormState(
                    isLoading = true,
                    unitType = typeDto,
                    parentName = detail.parent?.name,
                    initialDetail = detail
                )
            )
        }
        viewModelScope.launch {
            try {
                val templates = repository.getUnitTemplates(detail.unitType.id)
                _uiState.update {
                    it.copy(unitFormState = it.unitFormState.copy(isLoading = false, templates = templates))
                }
            } catch (e: TerraveApiException) {
                handleAuthError(e)
                _uiState.update {
                    it.copy(unitFormState = it.unitFormState.copy(isLoading = false, error = e.message))
                }
            }
        }
    }

    fun openGarden(gardenId: String) {
        val current = _uiState.value.route
        _uiState.update {
            it.copy(
                backStack = it.backStack + current,
                route = TerraveRoute.GardenScreen(gardenId),
                pendingGardenToMap = null,
                gardenActionError = null
            )
        }
        loadGarden(gardenId)
    }

    fun openBoundary(gardenId: String) {
        val current = _uiState.value.route
        _uiState.update {
            it.copy(
                backStack = it.backStack + current,
                route = TerraveRoute.BoundaryScreen(gardenId),
                pendingGardenToMap = null
            )
        }
        if (_uiState.value.gardenDetail?.garden?.id != gardenId) {
            loadGarden(gardenId)
        }
    }

    fun navigateBack() {
        val current = _uiState.value.route
        val stack = _uiState.value.backStack
        if (stack.isEmpty()) {
            _uiState.update { it.copy(route = TerraveRoute.Assignments, unitStack = emptyList()) }
            return
        }
        val prev = stack.last()
        val remaining = stack.dropLast(1)
        val updatedUnitStack = if (current is TerraveRoute.UnitScreen && prev is TerraveRoute.UnitScreen) {
            _uiState.value.unitStack.dropLast(1)
        } else if (prev is TerraveRoute.Assignments) {
            emptyList()
        } else {
            _uiState.value.unitStack
        }
        _uiState.update {
            it.copy(
                route = prev,
                backStack = remaining,
                unitStack = updatedUnitStack
            )
        }
        when (prev) {
            is TerraveRoute.UnitScreen -> loadUnit(prev.unitId)
            is TerraveRoute.Assignments -> reloadAssignments()
            is TerraveRoute.GardenScreen -> loadGarden(prev.gardenId)
            else -> Unit
        }
    }

    // --- Unit operations ---

    fun setUnitTab(tab: Int) {
        val id = _uiState.value.unitState.detail?.id ?: return
        unitTabMemory[id] = tab
        _uiState.update { it.copy(unitState = it.unitState.copy(activeTab = tab)) }
    }

    fun loadUnit(unitId: String) {
        viewModelScope.launch {
            val savedTab = unitTabMemory[unitId] ?: 1
            _uiState.update {
                it.copy(unitState = it.unitState.copy(isLoading = true, error = null, activeTab = savedTab))
            }
            try {
                val detail = repository.getUnitDetail(unitId)
                val isLeaf = detail.childType == null
                val children = if (!isLeaf) repository.getUnitChildren(unitId, perPage = 50).data else emptyList()
                val gardens = if (isLeaf) repository.getUnitGardens(unitId, perPage = 50).data else emptyList()
                _uiState.update { state ->
                    val refreshedTypes = runCatching { repository.getUnitTypes() }.getOrNull() ?: state.unitTypes
                    state.copy(
                        unitTypes = refreshedTypes,
                        unitState = UnitScreenState(
                            isLoading = false,
                            detail = detail,
                            children = children,
                            gardens = gardens,
                            error = null,
                            activeTab = savedTab
                        )
                    )
                }
            } catch (e: TerraveApiException) {
                handleAuthError(e)
                _uiState.update {
                    it.copy(unitState = it.unitState.copy(isLoading = false, error = e.message))
                }
            }
        }
    }

    fun submitUnitForm(request: SaveUnitRequest, editingUnitId: String?) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(unitFormState = it.unitFormState.copy(isSaving = true, error = null, fieldErrors = emptyMap()))
            }
            try {
                val saved = if (editingUnitId == null) {
                    repository.createUnit(request)
                } else {
                    repository.updateUnit(editingUnitId, request)
                }
                val refreshedTypes = repository.getUnitTypes()
                _uiState.update {
                    it.copy(
                        unitTypes = refreshedTypes,
                        unitFormState = it.unitFormState.copy(isSaving = false),
                        hapticPulse = it.hapticPulse + 1,
                        snackMessage = if (editingUnitId == null) "${saved.unitType.name} saved" else "Profile updated"
                    )
                }
                navigateBack()
            } catch (e: TerraveApiException) {
                handleAuthError(e)
                _uiState.update {
                    it.copy(
                        unitFormState = it.unitFormState.copy(
                            isSaving = false,
                            error = e.message,
                            fieldErrors = e.fieldErrors.mapValues { entry -> entry.value.firstOrNull().orEmpty() }
                        )
                    )
                }
            }
        }
    }

    // --- Search ---

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query, searchError = null) }
        if (query.trim().length >= 2) {
            runSearch(query, _uiState.value.searchTypeFilterId)
        } else {
            _uiState.update { it.copy(searchResults = emptyList(), searchLoading = false) }
        }
    }

    fun updateSearchTypeFilter(typeId: String?) {
        _uiState.update { it.copy(searchTypeFilterId = typeId) }
        val q = _uiState.value.searchQuery
        if (q.trim().length >= 2) runSearch(q, typeId)
    }

    private fun runSearch(query: String, typeId: String?) {
        viewModelScope.launch {
            _uiState.update { it.copy(searchLoading = true, searchError = null) }
            try {
                val page = repository.searchUnits(typeId, query, perPage = 50)
                _uiState.update { it.copy(searchLoading = false, searchResults = page.data) }
            } catch (e: TerraveApiException) {
                handleAuthError(e)
                _uiState.update { it.copy(searchLoading = false, searchError = e.message) }
            }
        }
    }

    // --- Garden & Boundary ---

    fun loadGarden(gardenId: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(gardenLoading = true, gardenError = null) }
            try {
                val detail = repository.getGardenDetail(gardenId)
                _uiState.update { it.copy(gardenLoading = false, gardenDetail = detail) }
            } catch (e: TerraveApiException) {
                handleAuthError(e)
                _uiState.update { it.copy(gardenLoading = false, gardenError = e.message) }
            }
        }
    }

    fun createGarden(unitId: String, code: String?, plantedAt: String?) {
        viewModelScope.launch {
            _uiState.update { it.copy(gardenActionBusy = true, gardenActionError = null) }
            try {
                val created = repository.createGarden(unitId, code, plantedAt)
                val gardens = repository.getUnitGardens(unitId, perPage = 50).data
                _uiState.update {
                    it.copy(
                        gardenActionBusy = false,
                        unitState = it.unitState.copy(gardens = gardens),
                        pendingGardenToMap = created,
                        hapticPulse = it.hapticPulse + 1,
                        snackMessage = "Garden ${created.gardenCode} created"
                    )
                }
            } catch (e: TerraveApiException) {
                handleAuthError(e)
                _uiState.update { it.copy(gardenActionBusy = false, gardenActionError = e.message) }
            }
        }
    }

    fun dismissMapPrompt() {
        _uiState.update { it.copy(pendingGardenToMap = null) }
    }

    fun updateGarden(gardenId: String, code: String, plantedAt: String?) {
        viewModelScope.launch {
            _uiState.update { it.copy(gardenActionBusy = true, gardenActionError = null) }
            try {
                repository.updateGarden(gardenId, code, plantedAt)
                val detail = repository.getGardenDetail(gardenId)
                _uiState.update {
                    it.copy(
                        gardenActionBusy = false,
                        gardenDetail = detail,
                        hapticPulse = it.hapticPulse + 1,
                        snackMessage = "Garden updated"
                    )
                }
            } catch (e: TerraveApiException) {
                handleAuthError(e)
                _uiState.update { it.copy(gardenActionBusy = false, gardenActionError = e.message) }
            }
        }
    }

    fun submitBoundary(gardenId: String, points: List<LatLngPoint>, isResubmit: Boolean, onSuccess: () -> Unit) {
        viewModelScope.launch {
            _uiState.update { it.copy(gardenActionBusy = true, gardenActionError = null) }
            try {
                if (isResubmit) {
                    repository.resubmitPolygon(gardenId, points)
                } else {
                    repository.submitPolygon(gardenId, points)
                }
                val detail = repository.getGardenDetail(gardenId)
                _uiState.update {
                    it.copy(
                        gardenActionBusy = false,
                        gardenDetail = detail,
                        hapticPulse = it.hapticPulse + 1,
                        snackMessage = if (isResubmit) "Boundary resubmitted" else "Boundary submitted"
                    )
                }
                onSuccess()
            } catch (e: TerraveApiException) {
                handleAuthError(e)
                _uiState.update { it.copy(gardenActionBusy = false, gardenActionError = e.message) }
            }
        }
    }

    fun createPlanting(
        gardenId: String,
        speciesId: String,
        plantedAt: String,
        ageYears: Int,
        plantedCount: Int,
        onCreated: () -> Unit
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(gardenActionBusy = true, gardenActionError = null) }
            try {
                repository.createPlanting(gardenId, speciesId, plantedAt, ageYears, plantedCount)
                val detail = repository.getGardenDetail(gardenId)
                _uiState.update {
                    it.copy(
                        gardenActionBusy = false,
                        gardenDetail = detail,
                        hapticPulse = it.hapticPulse + 1,
                        snackMessage = "Planting recorded"
                    )
                }
                onCreated()
            } catch (e: TerraveApiException) {
                handleAuthError(e)
                _uiState.update { it.copy(gardenActionBusy = false, gardenActionError = e.message) }
            }
        }
    }

    fun recordCountUpdate(
        gardenId: String,
        plantingId: String,
        updateType: String,
        treeCount: Int,
        recordedAt: String,
        onSuccess: () -> Unit
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(gardenActionBusy = true, gardenActionError = null) }
            try {
                repository.recordCountUpdate(gardenId, plantingId, updateType, treeCount, recordedAt)
                val detail = repository.getGardenDetail(gardenId)
                _uiState.update {
                    it.copy(
                        gardenActionBusy = false,
                        gardenDetail = detail,
                        hapticPulse = it.hapticPulse + 1,
                        snackMessage = "Count updated"
                    )
                }
                onSuccess()
            } catch (e: TerraveApiException) {
                handleAuthError(e)
                _uiState.update { it.copy(gardenActionBusy = false, gardenActionError = e.message) }
            }
        }
    }

    fun createVisit(gardenId: String, visitedAt: String, notes: String?, onSuccess: () -> Unit) {
        viewModelScope.launch {
            _uiState.update { it.copy(gardenActionBusy = true, gardenActionError = null) }
            try {
                repository.createVisit(gardenId, visitedAt, notes)
                val detail = repository.getGardenDetail(gardenId)
                _uiState.update {
                    it.copy(
                        gardenActionBusy = false,
                        gardenDetail = detail,
                        hapticPulse = it.hapticPulse + 1,
                        snackMessage = "Visit recorded"
                    )
                }
                onSuccess()
            } catch (e: TerraveApiException) {
                handleAuthError(e)
                _uiState.update { it.copy(gardenActionBusy = false, gardenActionError = e.message) }
            }
        }
    }

    fun createMonitoring(
        gardenId: String,
        alive: Int,
        dead: Int,
        healthScore: Int?,
        notes: String?,
        recordedAt: String,
        onSuccess: () -> Unit
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(gardenActionBusy = true, gardenActionError = null) }
            try {
                repository.createMonitoring(gardenId, alive, dead, healthScore, notes, recordedAt)
                val detail = repository.getGardenDetail(gardenId)
                _uiState.update {
                    it.copy(
                        gardenActionBusy = false,
                        gardenDetail = detail,
                        hapticPulse = it.hapticPulse + 1,
                        snackMessage = "Monitoring recorded"
                    )
                }
                onSuccess()
            } catch (e: TerraveApiException) {
                handleAuthError(e)
                _uiState.update { it.copy(gardenActionBusy = false, gardenActionError = e.message) }
            }
        }
    }

    fun consumeSnack() {
        _uiState.update { it.copy(snackMessage = null) }
    }

    private fun handleAuthError(e: TerraveApiException) {
        if (e.isUnauthorized) {
            _uiState.value = TerraveUiState(
                isBootstrapping = false,
                route = TerraveRoute.Login,
                loginError = "Your session expired. Sign in again."
            )
        }
    }

    companion object {
        fun factory(repository: TerraveRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return TerraveViewModel(repository) as T
                }
            }
    }
}
