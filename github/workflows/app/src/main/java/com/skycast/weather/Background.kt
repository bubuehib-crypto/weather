package com.skycast.weather

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.work.*
import kotlinx.coroutines.*
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

fun hasLocation(c: Context) = listOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION)
    .any { ContextCompat.checkSelfPermission(c, it) == PackageManager.PERMISSION_GRANTED }

@SuppressLint("MissingPermission")
private suspend fun current(c: Context, lm: LocationManager, provider: String): Location? =
    suspendCancellableCoroutine { cont ->
        val signal = CancellationSignal()
        cont.invokeOnCancellation { signal.cancel() }
        try {
            LocationManagerCompat.getCurrentLocation(lm, provider, signal, ContextCompat.getMainExecutor(c)) { l: Location? ->
                if (cont.isActive) cont.resume(l)
            }
        } catch (e: Exception) { cont.resume(null) }
    }

@SuppressLint("MissingPermission")
@Suppress("DEPRECATION")
suspend fun locate(c: Context): Place? {
    if (!hasLocation(c)) return null
    val lm = c.getSystemService(LocationManager::class.java)
    val providers = buildList {
        if (Build.VERSION.SDK_INT >= 31) add("fused")
        add(LocationManager.GPS_PROVIDER)
        add(LocationManager.NETWORK_PROVIDER)
    }.filter { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) }
    var loc: Location? = null
    for (p in providers) {
        loc = withTimeoutOrNull(8000) { current(c, lm, p) }
        if (loc != null) break
    }
    val found = loc ?: providers.firstNotNullOfOrNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() } ?: return null
    val name = withContext(Dispatchers.IO) {
        runCatching {
            Geocoder(c).getFromLocation(found.latitude, found.longitude, 1)?.firstOrNull()?.let { it.locality ?: it.subAdminArea }
        }.getOrNull()
    }
    return Place(name ?: "My location", found.latitude, found.longitude, true)
}

private fun notify(c: Context, place: String, a: Alert) {
    val nm = c.getSystemService(NotificationManager::class.java)
    nm.createNotificationChannel(NotificationChannel("alerts", "Severe weather", NotificationManager.IMPORTANCE_HIGH))
    if (nm.areNotificationsEnabled()) nm.notify((place + a.id).hashCode(),
        Notification.Builder(c, "alerts").setSmallIcon(R.drawable.ic_sun)
            .setContentTitle("Weather warning: $place").setContentText(a.text).setAutoCancel(true).build())
}

class RefreshWorker(c: Context, params: WorkerParameters) : CoroutineWorker(c, params) {
    override suspend fun doWork(): Result {
        val s = Store(applicationContext)
        var failed = false
        for (place in s.all) {
            try {
                alerts(refresh(s, place)).filter { s.once("${place.key}|${it.id}") }
                    .forEach { notify(applicationContext, place.name, it) }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { failed = true }
        }
        return if (failed) Result.retry() else Result.success()
    }
}

fun schedule(c: Context) {
    WorkManager.getInstance(c).enqueueUniquePeriodicWork("refresh", ExistingPeriodicWorkPolicy.KEEP,
        PeriodicWorkRequestBuilder<RefreshWorker>(1, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build())
}
