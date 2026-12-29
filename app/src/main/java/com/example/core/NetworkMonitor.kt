package com.example.core

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * Automatically streams whether the Terrave backend base URL is actually reachable.
 * Combines:
 *  1. ConnectivityManager callbacks for instant interface changes (Wi-Fi / cellular).
 *  2. A lightweight foreground-only GET {origin}/api/version probe with adaptive backoff
 *     so the app detects mobile data coming back (or dropping with zero balance) without
 *     restarting the app or requiring a manual "Work offline" switch.
 *  3. Opportunistic updates from real API requests via [reportServerReachable].
 */
class NetworkMonitor(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    private val probeClient = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .callTimeout(6, TimeUnit.SECONDS)
        .build()

    private val _systemHasNetwork = MutableStateFlow(checkHasNetworkInterface())
    val systemHasNetwork: StateFlow<Boolean> = _systemHasNetwork.asStateFlow()

    private val _isServerReachable = MutableStateFlow(_systemHasNetwork.value)
    val isEffectivelyOnline: StateFlow<Boolean> = _isServerReachable.asStateFlow()

    private val _isChecking = MutableStateFlow(false)
    val isChecking: StateFlow<Boolean> = _isChecking.asStateFlow()

    @Volatile
    private var inForeground = false
    private var pollJob: Job? = null
    private var backoffMs = OFFLINE_INITIAL_RETRY_MS

    init {
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                val hasNet = checkHasNetworkInterface()
                _systemHasNetwork.value = hasNet
                if (hasNet && inForeground) {
                    backoffMs = OFFLINE_INITIAL_RETRY_MS
                    triggerImmediateCheck()
                }
            }

            override fun onLost(network: Network) {
                val hasNet = checkHasNetworkInterface()
                _systemHasNetwork.value = hasNet
                if (!hasNet) {
                    _isServerReachable.value = false
                } else if (inForeground) {
                    triggerImmediateCheck()
                }
            }

            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                val hasNet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                val changed = hasNet != _systemHasNetwork.value
                _systemHasNetwork.value = hasNet
                if (!hasNet) {
                    _isServerReachable.value = false
                } else if (changed && inForeground) {
                    backoffMs = OFFLINE_INITIAL_RETRY_MS
                    triggerImmediateCheck()
                }
            }
        }
        runCatching {
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            cm?.registerNetworkCallback(request, callback)
        }
    }

    fun setAppInForeground(foreground: Boolean) {
        if (inForeground == foreground) return
        inForeground = foreground
        if (foreground) {
            backoffMs = OFFLINE_INITIAL_RETRY_MS
            startPollingLoop()
        } else {
            pollJob?.cancel()
            pollJob = null
        }
    }

    /** Called by real API requests so status flips instantly without waiting for the next poll. */
    fun reportServerReachable(reachable: Boolean) {
        _isServerReachable.value = reachable
        backoffMs = if (reachable) ONLINE_POLL_INTERVAL_MS else OFFLINE_INITIAL_RETRY_MS
    }

    fun triggerImmediateCheck() {
        scope.launch { probeServerOnce() }
    }

    private fun startPollingLoop() {
        pollJob?.cancel()
        pollJob = scope.launch {
            while (isActive && inForeground) {
                val reachable = probeServerOnce()
                val nextDelay = if (reachable) {
                    backoffMs = OFFLINE_INITIAL_RETRY_MS
                    ONLINE_POLL_INTERVAL_MS
                } else {
                    val wait = backoffMs
                    backoffMs = (backoffMs * 1.5).toLong().coerceAtMost(OFFLINE_MAX_RETRY_MS)
                    wait
                }
                delay(nextDelay)
            }
        }
    }

    suspend fun probeServerOnce(): Boolean {
        if (AppConfig.USE_MOCK_API) {
            _isServerReachable.value = true
            return true
        }
        if (!checkHasNetworkInterface()) {
            _systemHasNetwork.value = false
            _isServerReachable.value = false
            return false
        }
        _systemHasNetwork.value = true
        _isChecking.value = true
        val url = "${AppConfig.getServerOrigin(context)}/api/version"
        val reachable = try {
            val req = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .get()
                .build()
            probeClient.newCall(req).execute().use { resp ->
                // Any 2xx–4xx means the Terrave server itself answered over the network
                resp.code in 200..499
            }
        } catch (_: Exception) {
            false
        } finally {
            _isChecking.value = false
        }
        _isServerReachable.value = reachable
        return reachable
    }

    private fun checkHasNetworkInterface(): Boolean {
        val manager = cm ?: return false
        val active = manager.activeNetwork ?: return false
        val caps = manager.getNetworkCapabilities(active) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    companion object {
        private const val ONLINE_POLL_INTERVAL_MS = 40_000L
        private const val OFFLINE_INITIAL_RETRY_MS = 8_000L
        private const val OFFLINE_MAX_RETRY_MS = 30_000L
    }
}
