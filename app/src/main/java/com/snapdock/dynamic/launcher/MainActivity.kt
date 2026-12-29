package com.snapdock.dynamic.launcher

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.AppCompatButton
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private lateinit var rvDynamicDock: RecyclerView
    private lateinit var btnAddSlot: AppCompatButton

    private lateinit var dockAdapter: DynamicDockAdapter
    private val dockSlots = mutableListOf<DockSlotItem>()
    private var installedApps: List<AppModel> = emptyList()
    private var installedAppsByPkg: Map<String, AppModel> = emptyMap()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        rvDynamicDock = findViewById(R.id.rvDynamicDock)
        btnAddSlot = findViewById(R.id.btnAddSlot)

        loadDockSlots()
        setupDynamicDock()
        loadInstalledApps()
    }

    override fun onDestroy() {
        super.onDestroy()
        uiScope.cancel()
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
    }

    companion object {
        private const val PREFS_NAME = "snapdock_prefs"
        private const val KEY_SLOT_COUNT = "dock_slot_count"
        private const val KEY_SLOT_PREFIX = "dock_slot_pkg_"
        private const val DEFAULT_SLOT_COUNT = 10
    }
}
