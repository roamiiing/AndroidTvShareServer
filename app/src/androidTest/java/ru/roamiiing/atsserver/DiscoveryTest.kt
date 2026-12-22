package ru.roamiiing.atsserver

import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import java.net.Socket
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

class DiscoveryTest {
    @Suppress("DEPRECATION")
    @Test fun discoversTvAndReadsItsHttpInfo() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val nsd = context.getSystemService(NsdManager::class.java)
        val found = LinkedBlockingQueue<NsdServiceInfo>()
        val idFile = context.noBackupFilesDir.resolve("device-id")
        val discovery = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(type: String) {}
            override fun onDiscoveryStopped(type: String) {}
            override fun onStartDiscoveryFailed(type: String, code: Int) {}
            override fun onStopDiscoveryFailed(type: String, code: Int) {}
            override fun onServiceLost(service: NsdServiceInfo) {}
            override fun onServiceFound(service: NsdServiceInfo) {
                if (idFile.exists() && service.serviceName.startsWith("Android TV ${idFile.readText().take(6)}")) {
                    found.offer(service)
                }
            }
        }
        ActivityScenario.launch(MainActivity::class.java).use {
            nsd.discoverServices("_atsserver._tcp.", NsdManager.PROTOCOL_DNS_SD, discovery)
            try {
                val service = checkNotNull(found.poll(15, TimeUnit.SECONDS)) { "No mDNS announcement" }
                val results = LinkedBlockingQueue<NsdServiceInfo>()
                nsd.resolveService(service, object : NsdManager.ResolveListener {
                    override fun onResolveFailed(info: NsdServiceInfo, code: Int) {}
                    override fun onServiceResolved(info: NsdServiceInfo) {
                        results.offer(info)
                    }
                })
                val tv = checkNotNull(results.poll(10, TimeUnit.SECONDS)) { "No SRV/TXT record" }
                assertEquals(8888, tv.port)
                val id = idFile.readText()
                assertEquals(id, tv.attributes.getValue("id").decodeToString())
                assertEquals("1", tv.attributes.getValue("apiVersion").decodeToString())
                Socket(tv.host, tv.port).use { socket ->
                    socket.soTimeout = 3000
                    socket.getOutputStream().write("GET /info HTTP/1.1\r\nHost: tv\r\n\r\n".toByteArray())
                    val response = socket.getInputStream().bufferedReader().readText()
                    assertTrue(response.startsWith("HTTP/1.1 200"))
                    assertTrue(response.contains(id))
                }
            } finally {
                nsd.stopServiceDiscovery(discovery)
            }
        }
    }
}
