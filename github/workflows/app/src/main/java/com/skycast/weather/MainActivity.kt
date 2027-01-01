package com.skycast.weather

import android.Manifest
import android.app.Application
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.*
import androidx.lifecycle.*
import kotlinx.coroutines.*

class Model(app: Application) : AndroidViewModel(app) {
    private val store = Store(app)
    var places by mutableStateOf(store.all); private set
    var place by mutableStateOf(places.find { it.key == store.selected } ?: places.firstOrNull()); private set
    var weather by mutableStateOf(place?.let { store.cache(it.key) }); private set
    var busy by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null)
    var results by mutableStateOf(emptyList<Place>()); private set
    var searchNote by mutableStateOf(""); private set
    var fahrenheit by mutableStateOf(store.fahrenheit); private set
    var theme by mutableStateOf(store.theme); private set
    private var searching: Job? = null
    private var locating: Job? = null

    fun unit(f: Boolean) { fahrenheit = f; store.fahrenheit = f }
    fun mode(t: Int) { theme = t; store.theme = t }
    fun foreground() { if (place?.gps != false && hasLocation(getApplication())) useGps() else load() }

    fun select(p: Place) {
        locating?.cancel()
        show(p)
    }
    private fun show(p: Place) {
        place = p; store.selected = p.key; weather = store.cache(p.key); error = null
        load()
    }
    fun load() {
        val p = place ?: return
        viewModelScope.launch {
            busy = true
            try {
                val w = refresh(store, p)
                if (place == p) { weather = w; error = null }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                if (place == p) error = if (weather != null) "Offline. Showing your saved forecast."
                    else "Couldn't load the forecast. Check your connection and tap refresh."
            }
            busy = false
        }
    }
    fun useGps() {
        if (locating?.isActive == true) return
        locating = viewModelScope.launch {
            busy = true
            val g = locate(getApplication())
            busy = false
            if (g == null) {
                error = "Location unavailable. Turn it on, or search for a place."
                if (place != null) weather = store.cache(place!!.key)
            } else {
                try { refresh(store, g); store.gps = g }
                catch (e: CancellationException) { throw e }
                catch (e: Exception) { if (store.gps == null) store.gps = g }
                places = store.all
                show(store.gps!!)
            }
        }
    }
    fun add(p: Place) {
        if (store.places.none { it.key == p.key }) store.places = store.places + p
        places = store.all
        select(p)
    }
    fun remove(p: Place) {
        store.places = store.places.filter { it.key != p.key }
        places = store.all
        if (place?.key == p.key) places.firstOrNull()?.let { select(it) } ?: run { place = null; weather = null }
    }
    fun search(q: String) {
        searching?.cancel()
        results = emptyList(); searchNote = ""
        if (q.trim().length < 2) return
        searching = viewModelScope.launch {
            delay(350)
            searchNote = "Searching…"
            try {
                results = Api.search(q.trim())
                searchNote = if (results.isEmpty()) "No places found" else ""
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { searchNote = "Search needs an internet connection" }
        }
    }
}

class MainActivity : ComponentActivity() {
    private val vm: Model by viewModels()
    private val permissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (hasLocation(this)) vm.useGps() else vm.error = "Location is off. Search for a place, or allow it in Settings."
    }
    private fun ask() {
        val list = mutableListOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION)
        if (Build.VERSION.SDK_INT >= 33) list += Manifest.permission.POST_NOTIFICATIONS
        permissions.launch(list.toTypedArray())
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT))
        schedule(this)
        setContent { App(vm, ::ask) }
        if (savedInstanceState == null && !hasLocation(this)) ask()
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (true) { vm.foreground(); delay(3_600_000) }
            }
        }
    }
}
