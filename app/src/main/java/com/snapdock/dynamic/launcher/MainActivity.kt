package com.snapdock.dynamic.launcher

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.AppCompatButton
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private lateinit var tvOverlayStatus: TextView
    private lateinit var btnToggleFloatingDock: AppCompatButton
    private lateinit var rvDynamicDock: RecyclerView
    private lateinit var btnAddSlot: AppCompatButton

    private lateinit var dockAdapter: DynamicDockAdapter
    private val dockSlots = mutableListOf<DockSlotItem>()
    private var installedApps: List<AppModel> = emptyList()
    private var installedAppsByPkg: Map<String, AppModel> = emptyMap()

    private var hasShownPermissionDialog = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tvOverlayStatus = findViewById(R.id.tvOverlayStatus)
        btnToggleFloatingDock = findViewById(R.id.btnToggleFloatingDock)
        rvDynamicDock = findViewById(R.id.rvDynamicDock)
        btnAddSlot = findViewById(R.id.btnAddSlot)

        loadDockSlots()
        setupDynamicDock()
        setupOverlayControls()
        loadInstalledApps()
    }

    override fun onResume() {
        super.onResume()
        updateOverlayStateAndService(promptIfMissing = !hasShownPermissionDialog)
    }

    override fun onDestroy() {
        super.onDestroy()
        uiScope.cancel()
    }

    private fun setupOverlayControls() {
        btnToggleFloatingDock.setOnClickListener {
            if (!Settings.canDrawOverlays(this)) {
                requestOverlayPermission()
                return@setOnClickListener
            }

            val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val currentlyEnabled = prefs.getBoolean(KEY_FLOATING_ENABLED, true)
            val newEnabled = !currentlyEnabled
            prefs.edit().putBoolean(KEY_FLOATING_ENABLED, newEnabled).apply()

            if (newEnabled) {
                startFloatingDockService()
            } else {
                stopFloatingDockService()
            }
            updateOverlayUi(hasPermission = true, enabled = newEnabled)
        }
    }

    private fun updateOverlayStateAndService(promptIfMissing: Boolean) {
        val hasPermission = Settings.canDrawOverlays(this)
        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val enabled = prefs.getBoolean(KEY_FLOATING_ENABLED, true)

        if (!hasPermission) {
            updateOverlayUi(hasPermission = false, enabled = false)
            if (promptIfMissing) {
                hasShownPermissionDialog = true
                showOverlayPermissionDialog()
            }
            return
        }

        if (enabled) {
            startFloatingDockService()
        } else {
            stopFloatingDockService()
        }
        updateOverlayUi(hasPermission = true, enabled = enabled)
    }

    private fun updateOverlayUi(hasPermission: Boolean, enabled: Boolean) {
        when {
            !hasPermission -> {
                tvOverlayStatus.text = "Overlay permission required for floating dock"
                btnToggleFloatingDock.text = "Enable Overlay Permission"
            }
            enabled -> {
                tvOverlayStatus.text = "Floating dock is active over other apps"
                btnToggleFloatingDock.text = "Turn Off Floating Dock"
            }
            else -> {
                tvOverlayStatus.text = "Floating dock is paused"
                btnToggleFloatingDock.text = "Turn On Floating Dock"
            }
        }
    }

    private fun showOverlayPermissionDialog() {
        AlertDialog.Builder(this)
            .setTitle("Allow Floating Dock")
            .setMessage("SnapDock needs \"Display over other apps\" permission to keep your scrollable app dock pinned at the bottom of the screen while you use other apps.")
            .setPositiveButton("Open Settings") { _, _ -> requestOverlayPermission() }
            .setNegativeButton("Later", null)
            .show()
    }

    private fun requestOverlayPermission() {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:$packageName")
        )
        startActivity(intent)
    }

    private fun startFloatingDockService() {
        val intent = Intent(this, FloatingDockService::class.java)
        ContextCompat.startForegroundService(this, intent)
    }

    private fun stopFloatingDockService() {
        val intent = Intent(this, FloatingDockService::class.java)
        stopService(intent)
    }

    private fun refreshFloatingDockService() {
        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (Settings.canDrawOverlays(this) && prefs.getBoolean(KEY_FLOATING_ENABLED, true)) {
            val intent = Intent(this, FloatingDockService::class.java).apply {
                action = FloatingDockService.ACTION_REFRESH
            }
            ContextCompat.startForegroundService(this, intent)
        }
    }

    private fun setupDynamicDock() {
        dockAdapter = DynamicDockAdapter(
            slots = dockSlots,
            resolveApp = { pkg -> pkg?.let { installedAppsByPkg[it] } },
            onSlotClick = { position, slot -> handleDockSlotClick(position, slot) },
            onSlotLongClick = { position, slot -> showAppPickerDialog(position, slot) }
        )

        rvDynamicDock.layoutManager =
            LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        rvDynamicDock.adapter = dockAdapter

        btnAddSlot.setOnClickListener {
            val nextSlotNumber = dockSlots.size + 1
            val newSlot = DockSlotItem(slotNumber = nextSlotNumber, assignedPackage = null)
            dockAdapter.addSlot(newSlot)
            saveDockSlots()
            rvDynamicDock.smoothScrollToPosition(dockSlots.lastIndex)
        }
    }

    private fun loadInstalledApps() {
        uiScope.launch {
            val apps = AppRegistryEngine.fetchLaunchableApps(this@MainActivity)
            installedApps = apps
            installedAppsByPkg = apps.associateBy { it.packageName }
            dockAdapter.notifyDataSetChanged()
        }
    }

    private fun handleDockSlotClick(position: Int, slot: DockSlotItem) {
        val pkg = slot.assignedPackage
        if (pkg.isNullOrBlank()) {
            showAppPickerDialog(position, slot)
            return
        }

        launchAppFullScreen(pkg)
    }

    private fun launchAppFullScreen(packageName: String) {
        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)
        if (launchIntent == null) {
            Toast.makeText(this, "App not available: $packageName", Toast.LENGTH_SHORT).show()
            return
        }

        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivity(launchIntent)
    }

    private fun showAppPickerDialog(position: Int, slot: DockSlotItem) {
        if (installedApps.isEmpty()) {
            Toast.makeText(this, "Loading installed apps...", Toast.LENGTH_SHORT).show()
            return
        }

        val labels = installedApps.map { it.appName }.toTypedArray()

        AlertDialog.Builder(this)
            .setTitle("Assign App to Slot ${slot.slotNumber}")
            .setItems(labels) { _, which ->
                val selectedApp = installedApps[which]
                slot.assignedPackage = selectedApp.packageName
                dockAdapter.notifyItemChanged(position)
                saveDockSlots()
            }
            .setNeutralButton("Clear") { _, _ ->
                slot.assignedPackage = null
                dockAdapter.notifyItemChanged(position)
                saveDockSlots()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun loadDockSlots() {
        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val count = prefs.getInt(KEY_SLOT_COUNT, DEFAULT_SLOT_COUNT)
            .coerceAtLeast(DEFAULT_SLOT_COUNT)

        dockSlots.clear()
        for (i in 1..count) {
            val savedPkg = prefs.getString("$KEY_SLOT_PREFIX$i", null)
            dockSlots.add(DockSlotItem(slotNumber = i, assignedPackage = savedPkg))
        }
    }

    private fun saveDockSlots() {
        val editor = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
        editor.putInt(KEY_SLOT_COUNT, dockSlots.size)
        dockSlots.forEach { slot ->
            val key = "$KEY_SLOT_PREFIX${slot.slotNumber}"
            if (slot.assignedPackage.isNullOrBlank()) {
                editor.remove(key)
            } else {
                editor.putString(key, slot.assignedPackage)
            }
        }
        editor.apply()
        refreshFloatingDockService()
    }

    companion object {
        internal const val PREFS_NAME = "snapdock_prefs"
        internal const val KEY_SLOT_COUNT = "dock_slot_count"
        internal const val KEY_SLOT_PREFIX = "dock_slot_pkg_"
        internal const val KEY_FLOATING_ENABLED = "floating_dock_enabled"
        internal const val DEFAULT_SLOT_COUNT = 10
    }
}
