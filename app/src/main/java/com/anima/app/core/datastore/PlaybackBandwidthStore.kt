package com.anima.app.core.datastore

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import java.io.IOException

private val Context.animaBandwidthDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "anima_bandwidth",
)

interface NetworkTransportMonitor {
    fun isCurrentlyUnmeteredWifi(): Boolean
    fun hasValidatedInternet(): Boolean
}

class AndroidNetworkTransportMonitor(context: Context) : NetworkTransportMonitor {
    private val appContext = context.applicationContext

    override fun isCurrentlyUnmeteredWifi(): Boolean {
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }

    override fun hasValidatedInternet(): Boolean {
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }
}

/**
 * DataStore-backed bandwidth estimator replacing SharedPreferences completely.
 * Maintains volatile in-memory snapshots hydrated asynchronously so Media3 DataSource
 * initial-bitrate reads are non-blocking O(1).
 */
class PlaybackBandwidthStore(
    private val dataStore: DataStore<Preferences>,
    private val transportMonitor: NetworkTransportMonitor,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {
    constructor(
        context: Context,
        scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    ) : this(
        dataStore = context.applicationContext.animaBandwidthDataStore,
        transportMonitor = AndroidNetworkTransportMonitor(context),
        scope = scope,
    )

    @Volatile
    private var cachedWifiBps: Long = DEFAULT_WIFI_BPS

    @Volatile
    private var cachedCellularBps: Long = DEFAULT_CELLULAR_BPS

    init {
        scope.launch {
            dataStore.data
                .catch { cause ->
                    if (cause is IOException) emit(emptyPreferences()) else throw cause
                }
                .collect { prefs ->
                    cachedWifiBps = (prefs[KEY_WIFI_BITRATE] ?: DEFAULT_WIFI_BPS)
                        .coerceIn(MIN_ESTIMATE_BPS, MAX_ESTIMATE_BPS)
                    cachedCellularBps = (prefs[KEY_CELLULAR_BITRATE] ?: DEFAULT_CELLULAR_BPS)
                        .coerceIn(MIN_ESTIMATE_BPS, MAX_ESTIMATE_BPS)
                }
        }
    }

    fun isCurrentlyUnmeteredWifi(): Boolean = transportMonitor.isCurrentlyUnmeteredWifi()

    fun hasValidatedInternet(): Boolean = transportMonitor.hasValidatedInternet()

    fun readInitialBitrateEstimate(): Long =
        if (isCurrentlyUnmeteredWifi()) cachedWifiBps else cachedCellularBps

    fun saveBitrateEstimate(bitrateEstimate: Long) {
        if (bitrateEstimate <= 0L) return
        val clamped = bitrateEstimate.coerceIn(MIN_ESTIMATE_BPS, MAX_ESTIMATE_BPS)
        val unmeteredWifi = isCurrentlyUnmeteredWifi()
        if (unmeteredWifi) {
            cachedWifiBps = clamped
        } else {
            cachedCellularBps = clamped
        }
        scope.launch {
            val key = if (unmeteredWifi) KEY_WIFI_BITRATE else KEY_CELLULAR_BITRATE
            dataStore.edit { prefs -> prefs[key] = clamped }
        }
    }

    companion object {
        private val KEY_WIFI_BITRATE = longPreferencesKey("bitrate_wifi_bps")
        private val KEY_CELLULAR_BITRATE = longPreferencesKey("bitrate_cellular_bps")
        private const val DEFAULT_WIFI_BPS = 8_500_000L
        private const val DEFAULT_CELLULAR_BPS = 4_000_000L
        private const val MIN_ESTIMATE_BPS = 600_000L
        private const val MAX_ESTIMATE_BPS = 40_000_000L
    }
}
