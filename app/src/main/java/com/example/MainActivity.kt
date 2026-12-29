package com.example

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ObjectAnimator
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.view.View
import android.view.animation.AccelerateInterpolator
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.core.AppConfig
import com.example.core.NetworkMonitor
import com.example.data.OfflineFirstTerraveRepository
import com.example.data.local.SecureTokenStore
import com.example.data.local.TerraveDatabase
import com.example.data.mock.MockTerraveRepository
import com.example.data.network.RealTerraveRepository
import com.example.ui.TerraveRoute
import com.example.ui.TerraveViewModel
import com.example.ui.components.TerraveMapConfig
import com.example.ui.screens.AccountScreen
import com.example.ui.screens.AssignmentsScreen
import com.example.ui.screens.BoundaryMapScreen
import com.example.ui.screens.GardenDetailScreen
import com.example.ui.screens.LoginScreen
import com.example.ui.screens.SearchScreen
import com.example.ui.screens.UnitDetailScreen
import com.example.ui.screens.UnitFormScreen
import com.example.ui.theme.TerraveTheme

class MainActivity : ComponentActivity() {

    private var terraveViewModel: TerraveViewModel? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        TerraveMapConfig.ensureInitialized(applicationContext)

        val animatorScale = runCatching {
            Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        }.getOrDefault(1f)
        // avd_tree_green takes 3337ms; wait 3650ms (scaled) so every leaf finishes settling before exit.
        val minSplashMs = if (animatorScale <= 0f) {
            350L
        } else {
            (3650f * animatorScale).toLong().coerceAtLeast(1000L)
        }
        val splashStart = SystemClock.uptimeMillis()
        splashScreen.setKeepOnScreenCondition {
            val elapsed = SystemClock.uptimeMillis() - splashStart
            elapsed < minSplashMs || (terraveViewModel?.uiState?.value?.isBootstrapping == true && elapsed < minSplashMs + 800L)
        }
        splashScreen.setOnExitAnimationListener { splashProvider ->
            val splashView = splashProvider.view
            val iconView = splashProvider.iconView
            ObjectAnimator.ofFloat(iconView, View.SCALE_X, 1f, 1.12f).apply {
                duration = 260L
                interpolator = AccelerateInterpolator()
                start()
            }
            ObjectAnimator.ofFloat(iconView, View.SCALE_Y, 1f, 1.12f).apply {
                duration = 260L
                interpolator = AccelerateInterpolator()
                start()
            }
            ObjectAnimator.ofFloat(splashView, View.ALPHA, 1f, 0f).apply {
                duration = 280L
                interpolator = AccelerateInterpolator()
                addListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        splashProvider.remove()
                    }
                })
                start()
            }
        }

        val tokenStore = SecureTokenStore(applicationContext)
        val remoteRepo = if (AppConfig.USE_MOCK_API) {
            MockTerraveRepository(applicationContext, tokenStore)
        } else {
            RealTerraveRepository(applicationContext, tokenStore, AppConfig.getBaseUrl(applicationContext))
        }
        val db = TerraveDatabase.getInstance(applicationContext)
        val networkMonitor = NetworkMonitor(applicationContext)
        val repository = OfflineFirstTerraveRepository(remoteRepo, db.terraveDao(), networkMonitor)

        setContent {
            TerraveTheme {
                val vm: TerraveViewModel = viewModel(factory = TerraveViewModel.factory(repository))
                terraveViewModel = vm
                TerraveApp(viewModel = vm)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        terraveViewModel?.onAppForegroundChanged(true)
        // Contract: "Refresh /me on app resume."
        terraveViewModel?.refreshOnResume()
    }

    override fun onPause() {
        terraveViewModel?.onAppForegroundChanged(false)
        super.onPause()
    }
}

@Composable
private fun TerraveApp(viewModel: TerraveViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val haptics = LocalHapticFeedback.current
    val context = LocalContext.current

    val reduceMotion = remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) == 0f
        }.getOrDefault(false)
    }

    LaunchedEffect(viewModel) {
        viewModel.onAppForegroundChanged(true)
    }

    LaunchedEffect(state.snackMessage) {
        val msg = state.snackMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.consumeSnack()
    }

    LaunchedEffect(state.hapticPulse) {
        if (state.hapticPulse > 0) {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (state.isBootstrapping) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else {
                AnimatedContent(
                    targetState = state.route,
                    transitionSpec = {
                        val dur = if (reduceMotion) 80 else 180
                        fadeIn(tween(dur)) togetherWith fadeOut(tween(dur))
                    },
                    label = "terrave_route"
                ) { route ->
                    when (route) {
                        is TerraveRoute.Login -> LoginScreen(
                            isLoading = state.loginLoading,
                            errorMessage = state.loginError,
                            fieldErrors = state.loginFieldErrors,
                            pendingOrganisations = state.pendingOrganisations,
                            onDismissOrganisations = viewModel::dismissOrganisationPicker,
                            onLogin = viewModel::login
                        )

                        is TerraveRoute.Assignments -> AssignmentsScreen(
                            session = state.session,
                            assignments = state.assignments,
                            isLoading = state.assignmentsLoading,
                            error = state.assignmentsError,
                            isOnline = state.isOnline,
                            isSyncing = state.isSyncing,
                            pendingSyncCount = state.pendingSyncCount,
                            cachedUnitsCount = state.cachedUnitsCount,
                            cachedGardensCount = state.cachedGardensCount,
                            outboxItems = state.outboxItems,
                            onSyncNow = viewModel::syncNow,
                            onOpenAssignment = viewModel::openRootAssignment,
                            onOpenSearch = viewModel::openSearch,
                            onOpenAccount = viewModel::openAccount,
                            onRefresh = viewModel::reloadAssignments
                        )

                        is TerraveRoute.UnitScreen -> UnitDetailScreen(
                            unitId = route.unitId,
                            unitState = state.unitState,
                            breadcrumb = state.unitStack,
                            pendingGardenToMap = state.pendingGardenToMap,
                            actionBusy = state.gardenActionBusy,
                            actionError = state.gardenActionError,
                            onBack = viewModel::navigateBack,
                            onSelectBreadcrumb = viewModel::openBreadcrumbIndex,
                            onSelectTab = viewModel::setUnitTab,
                            onOpenChild = viewModel::openChildUnit,
                            onAddChild = viewModel::openCreateUnitForm,
                            onEditProfile = viewModel::openEditUnitForm,
                            onOpenGarden = viewModel::openGarden,
                            onCreateGarden = viewModel::createGarden,
                            onMapPendingGarden = viewModel::openBoundary,
                            onDismissMapPrompt = viewModel::dismissMapPrompt,
                            onOpenSearch = viewModel::openSearch,
                            onRetry = { viewModel.loadUnit(route.unitId) }
                        )

                        is TerraveRoute.UnitForm -> UnitFormScreen(
                            parentId = route.parentId,
                            unitTypeId = route.unitTypeId,
                            editingUnitId = route.editingUnitId,
                            formState = state.unitFormState,
                            onBack = viewModel::navigateBack,
                            onSubmit = { req -> viewModel.submitUnitForm(req, route.editingUnitId) }
                        )

                        is TerraveRoute.Search -> SearchScreen(
                            query = state.searchQuery,
                            selectedTypeId = state.searchTypeFilterId,
                            unitTypes = state.unitTypes,
                            results = state.searchResults,
                            isLoading = state.searchLoading,
                            error = state.searchError,
                            onQueryChange = viewModel::updateSearchQuery,
                            onTypeFilterChange = viewModel::updateSearchTypeFilter,
                            onOpenResult = viewModel::openSearchResult,
                            onBack = viewModel::navigateBack
                        )

                        is TerraveRoute.Account -> AccountScreen(
                            session = state.session,
                            isOnline = state.isOnline,
                            pendingSyncCount = state.pendingSyncCount,
                            isSyncing = state.isSyncing,
                            onSyncNow = viewModel::syncNow,
                            onBack = viewModel::navigateBack,
                            onLogout = viewModel::logout
                        )

                        is TerraveRoute.GardenScreen -> GardenDetailScreen(
                            gardenDetail = state.gardenDetail,
                            isLoading = state.gardenLoading,
                            error = state.gardenError,
                            actionBusy = state.gardenActionBusy,
                            actionError = state.gardenActionError,
                            speciesList = state.species,
                            onBack = viewModel::navigateBack,
                            onRetry = { viewModel.loadGarden(route.gardenId) },
                            onOpenBoundary = viewModel::openBoundary,
                            onEditGarden = viewModel::updateGarden,
                            onSearchSpecies = viewModel::searchSpecies,
                            onCreatePlanting = viewModel::createPlanting,
                            onCountUpdate = viewModel::recordCountUpdate,
                            onCreateVisit = viewModel::createVisit,
                            onCreateMonitoring = viewModel::createMonitoring
                        )

                        is TerraveRoute.BoundaryScreen -> BoundaryMapScreen(
                            gardenDetail = state.gardenDetail,
                            isOnline = state.isOnline,
                            actionBusy = state.gardenActionBusy,
                            actionError = state.gardenActionError,
                            onBack = viewModel::navigateBack,
                            onSubmitPolygon = viewModel::submitBoundary
                        )
                    }
                }
            }

            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 84.dp, start = 16.dp, end = 16.dp)
            )
        }
    }
}
