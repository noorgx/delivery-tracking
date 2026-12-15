package com.example.delivery.location

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.Looper
import com.example.delivery.data.AppDb
import com.example.delivery.data.PingEntity
import com.example.delivery.sync.SyncWorker
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.time.Instant

/** Foreground location while a shift is on: a fix every 10 s or 25 m, stored in Room first, sent in batches by the sync worker.
 *  Batching (every ~20 fixes) instead of one request per fix keeps the radio asleep most of the time. */
class LocationService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val client by lazy { LocationServices.getFusedLocationProviderClient(this) }
    private var count = 0
    private val callback = object : LocationCallback() {
        override fun onLocationResult(r: LocationResult) {
            scope.launch {
                val dao = AppDb.get(applicationContext).dao()
                for (l in r.locations) dao.addPing(PingEntity(Instant.ofEpochMilli(l.time).toString(), l.latitude, l.longitude,
                    if (l.hasAccuracy()) l.accuracy else null, if (l.hasSpeed()) l.speed else null))
                count += r.locations.size
                if (count >= 20) { count = 0; SyncWorker.now(applicationContext) }
            }
        }
    }

    @SuppressLint("MissingPermission")   // the UI asks for fine + background location before starting the service
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("shift", "Shift tracking", NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(this, "shift").setContentTitle("On shift").setContentText("Sharing your location with dispatch")
            .setSmallIcon(android.R.drawable.ic_menu_mylocation).setOngoing(true).build()
        startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        client.requestLocationUpdates(LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 10_000).setMinUpdateDistanceMeters(25f).build(),
            callback, Looper.getMainLooper())
        return START_STICKY
    }

    override fun onDestroy() {
        client.removeLocationUpdates(callback)
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
