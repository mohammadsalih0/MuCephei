package com.mucephei.app.sync

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentLinkedQueue

/** A MuCephei host found on the same Wi-Fi. */
data class DiscoveredHost(val name: String, val host: String, val port: Int)

/**
 * Finds hosts on the local network (mDNS / Android NSD), so joining is "tap the device, type the code"
 * instead of typing an IP address. Everything is best-effort: if the network blocks multicast the manual
 * address field still works.
 */
class P2pDiscovery(context: Context) {
    private val nsd = context.applicationContext.getSystemService(Context.NSD_SERVICE) as? NsdManager
    private val _hosts = MutableStateFlow<List<DiscoveredHost>>(emptyList())
    val hosts: StateFlow<List<DiscoveredHost>> = _hosts.asStateFlow()

    private var registration: NsdManager.RegistrationListener? = null
    private var discovery: NsdManager.DiscoveryListener? = null
    private val resolveQueue = ConcurrentLinkedQueue<NsdServiceInfo>()
    @Volatile private var resolving = false
    private var ownServiceName: String? = null

    companion object {
        const val SERVICE_TYPE = "_mucephei._tcp."
    }

    fun deviceName(context: Context): String =
        android.provider.Settings.Global.getString(context.contentResolver, "device_name")?.takeIf { it.isNotBlank() } ?: Build.MODEL

    fun advertise(name: String, port: Int) {
        val manager = nsd ?: return
        stopAdvertising()
        val info = NsdServiceInfo().apply {
            serviceName = "MuCephei $name"
            serviceType = SERVICE_TYPE
            setPort(port)
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) { ownServiceName = info.serviceName }
            override fun onRegistrationFailed(info: NsdServiceInfo, errorCode: Int) {}
            override fun onServiceUnregistered(info: NsdServiceInfo) {}
            override fun onUnregistrationFailed(info: NsdServiceInfo, errorCode: Int) {}
        }
        registration = listener
        try { manager.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener) } catch (e: Exception) { registration = null }
    }

    fun stopAdvertising() {
        val l = registration ?: return
        registration = null
        try { nsd?.unregisterService(l) } catch (_: Exception) {}
    }

    fun startDiscovery() {
        val manager = nsd ?: return
        if (discovery != null) return
        _hosts.value = emptyList()
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) {}
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) { discovery = null }
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
            override fun onDiscoveryStopped(serviceType: String) {}
            override fun onServiceFound(info: NsdServiceInfo) {
                if (info.serviceName == ownServiceName) return
                resolveQueue.add(info)
                resolveNext()
            }
            override fun onServiceLost(info: NsdServiceInfo) {
                _hosts.value = _hosts.value.filterNot { it.name == info.serviceName.removePrefix("MuCephei ") }
            }
        }
        discovery = listener
        try { manager.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener) } catch (e: Exception) { discovery = null }
    }

    fun stopDiscovery() {
        val l = discovery ?: return
        discovery = null
        resolveQueue.clear()
        try { nsd?.stopServiceDiscovery(l) } catch (_: Exception) {}
    }

    @Synchronized
    private fun resolveNext() {
        val manager = nsd ?: return
        if (resolving) return
        val next = resolveQueue.poll() ?: return
        resolving = true
        try {
            @Suppress("DEPRECATION")
            manager.resolveService(next, object : NsdManager.ResolveListener {
                override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) { done() }
                override fun onServiceResolved(info: NsdServiceInfo) {
                    @Suppress("DEPRECATION")
                    val address = info.host?.hostAddress
                    if (address != null && info.port > 0) {
                        val found = DiscoveredHost(info.serviceName.removePrefix("MuCephei "), address, info.port)
                        _hosts.value = (_hosts.value.filterNot { it.name == found.name } + found)
                    }
                    done()
                }
                private fun done() { resolving = false; resolveNext() }
            })
        } catch (e: Exception) {
            resolving = false
        }
    }
}
