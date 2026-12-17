package com.example.remote

import android.app.UiModeManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.net.Inet4Address
import kotlin.coroutines.resume

class TvNsdHelper(context: Context) {
    private val appContext = context.applicationContext
    private val nsdManager = appContext.getSystemService(Context.NSD_SERVICE) as? NsdManager
    private val wifiManager = appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val resolveMutex = Mutex()

    private var registrationListener: NsdManager.RegistrationListener? = null
    private var discoveryListener: NsdManager.DiscoveryListener? = null
    private var multicastLock: WifiManager.MulticastLock? = null
    private var advertisedServiceName: String? = null

    private val _discoveredDevices = MutableStateFlow<List<DiscoveredTvDevice>>(emptyList())
    val discoveredDevices: StateFlow<List<DiscoveredTvDevice>> = _discoveredDevices.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    fun startAdvertising(port: Int, serviceName: String = defaultTvName()) {
        val manager = nsdManager ?: return
        stopAdvertising()
        val info = NsdServiceInfo().apply {
            this.serviceName = serviceName
            this.serviceType = SERVICE_TYPE
            this.port = port
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(serviceInfo: NsdServiceInfo) {
                advertisedServiceName = serviceInfo.serviceName
            }

            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                registrationListener = null
            }

            override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) {
                advertisedServiceName = null
            }

            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
        }
        registrationListener = listener
        runCatching {
            manager.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
        }
    }

    fun stopAdvertising() {
        val manager = nsdManager ?: return
        val listener = registrationListener ?: return
        registrationListener = null
        advertisedServiceName = null
        runCatching { manager.unregisterService(listener) }
    }

    fun startDiscovery(selfPort: Int = -1) {
        val manager = nsdManager ?: return
        stopDiscovery()
        _discoveredDevices.value = emptyList()
        _isScanning.value = true

        runCatching {
            multicastLock = wifiManager?.createMulticastLock("kishanfy_nsd_lock")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        }

        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String) {
                _isScanning.value = true
            }

            override fun onServiceFound(service: NsdServiceInfo) {
                if (!service.serviceType.contains("kishanfy")) return
                if (advertisedServiceName != null && service.serviceName == advertisedServiceName) return
                scope.launch {
                    val resolved = resolveMutex.withLock { resolveServiceSuspend(manager, service) }
                    if (resolved != null) {
                        val localIp = TvRemoteServer.getLocalIpv4Address()
                        val isSelf = resolved.port == selfPort && resolved.host == localIp
                        if (!isSelf) {
                            _discoveredDevices.update { current ->
                                val filtered = current.filterNot {
                                    it.host == resolved.host && it.port == resolved.port
                                }
                                filtered + resolved
                            }
                        }
                    }
                }
            }

            override fun onServiceLost(service: NsdServiceInfo) {
                _discoveredDevices.update { list ->
                    list.filterNot { it.serviceName == service.serviceName }
                }
            }

            override fun onDiscoveryStopped(serviceType: String) {
                _isScanning.value = false
            }

            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                _isScanning.value = false
                stopDiscovery()
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
                _isScanning.value = false
            }
        }
        discoveryListener = listener
        runCatching {
            manager.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
        }.onFailure {
            _isScanning.value = false
        }
    }

    fun stopDiscovery() {
        val manager = nsdManager
        val listener = discoveryListener
        discoveryListener = null
        _isScanning.value = false
        if (manager != null && listener != null) {
            runCatching { manager.stopServiceDiscovery(listener) }
        }
        runCatching {
            if (multicastLock?.isHeld == true) {
                multicastLock?.release()
            }
        }
        multicastLock = null
    }

    @Suppress("DEPRECATION")
    private suspend fun resolveServiceSuspend(
        manager: NsdManager,
        service: NsdServiceInfo,
    ): DiscoveredTvDevice? = suspendCancellableCoroutine { cont ->
        runCatching {
            manager.resolveService(
                service,
                object : NsdManager.ResolveListener {
                    override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                        if (cont.isActive) cont.resume(null)
                    }

                    override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                        val hostAddr = (serviceInfo.host as? Inet4Address)?.hostAddress
                            ?: serviceInfo.host?.hostAddress?.substringBefore("%")
                        val device = if (!hostAddr.isNullOrBlank() && serviceInfo.port > 0) {
                            DiscoveredTvDevice(
                                serviceName = serviceInfo.serviceName.ifBlank { "Kishanfy TV" },
                                host = hostAddr,
                                port = serviceInfo.port,
                            )
                        } else {
                            null
                        }
                        if (cont.isActive) cont.resume(device)
                    }
                },
            )
        }.onFailure {
            if (cont.isActive) cont.resume(null)
        }
    }

    fun release() {
        stopDiscovery()
        stopAdvertising()
        scope.cancel()
    }

    companion object {
        const val SERVICE_TYPE = "_kishanfy._tcp."

        fun isAndroidTv(context: Context): Boolean {
            val uiMode = context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
            if (uiMode?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION) return true
            return context.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
        }

        fun defaultTvName(): String {
            val model = Build.MODEL.orEmpty().trim()
            return if (model.isNotBlank()) "Kishanfy ($model)" else "Kishanfy TV"
        }
    }
}
