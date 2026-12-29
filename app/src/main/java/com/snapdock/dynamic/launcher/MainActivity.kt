package com.snapdock.dynamic.launcher

import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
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

    private lateinit var slotTop: LinearLayout
    private lateinit var slotMiddle: LinearLayout
    private lateinit var slotBottom: LinearLayout

    private lateinit var tvTopBadge: TextView
    private lateinit var tvMiddleBadge: TextView
    private lateinit var tvBottomBadge: TextView

    private lateinit var ivTopIcon: ImageView
    private lateinit var ivMiddleIcon: ImageView
    private lateinit var ivBottomIcon: ImageView

    private lateinit var tvTopTitle: TextView
    private lateinit var tvMiddleTitle: TextView
    private lateinit var tvBottomTitle: TextView

    private lateinit var tvTopSubtitle: TextView
    private lateinit var tvMiddleSubtitle: TextView
    private lateinit var tvBottomSubtitle: TextView

    private lateinit var rvDynamicDock: RecyclerView
    private lateinit var btnAddSlot: AppCompatButton

    private lateinit var dockAdapter: DynamicDockAdapter
    private val dockSlots = mutableListOf<DockSlotItem>()
    private var installedApps: List<AppModel> = emptyList()
    private var installedAppsByPkg: Map<String, AppModel> = emptyMap()

    private var activeSlotIndex: Int = SLOT_TOP

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        bindViews()
        loadDockSlots()
        setupWorkspaceSlots()
        setupDynamicDock()
        loadInstalledApps()
    }

    override fun onDestroy() {
        super.onDestroy()
        uiScope.cancel()
    }

    private fun bindViews() {
        slotTop = findViewById(R.id.slotTop)
        slotMiddle = findViewById(R.id.slotMiddle)
        slotBottom = findViewById(R.id.slotBottom)

        tvTopBadge = findViewById(R.id.tvTopBadge)
        tvMiddleBadge = findViewById(R.id.tvMiddleBadge)
        tvBottomBadge = findViewById(R.id.tvBottomBadge)

        ivTopIcon = findViewById(R.id.ivTopIcon)
        ivMiddleIcon = findViewById(R.id.ivMiddleIcon)
        ivBottomIcon = findViewById(R.id.ivBottomIcon)

        tvTopTitle = findViewById(R.id.tvTopTitle)
        tvMiddleTitle = findViewById(R.id.tvMiddleTitle)
        tvBottomTitle = findViewById(R.id.tvBottomTitle)

        tvTopSubtitle = findViewById(R.id.tvTopSubtitle)
        tvMiddleSubtitle = findViewById(R.id.tvMiddleSubtitle)
        tvBottomSubtitle = findViewById(R.id.tvBottomSubtitle)

        rvDynamicDock = findViewById(R.id.rvDynamicDock)
        btnAddSlot = findViewById(R.id.btnAddSlot)
    }

    private fun setupWorkspaceSlots() {
        slotTop.setOnClickListener { setActiveSlot(SLOT_TOP) }
        slotMiddle.setOnClickListener { setActiveSlot(SLOT_MIDDLE) }
        slotBottom.setOnClickListener { setActiveSlot(SLOT_BOTTOM) }
        setActiveSlot(activeSlotIndex)
    }

    private fun setActiveSlot(index: Int) {
        activeSlotIndex = index

        slotTop.setBackgroundResource(
            if (index == SLOT_TOP) R.drawable.bg_slot_active else R.drawable.bg_slot_inactive
        )
        slotMiddle.setBackgroundResource(
            if (index == SLOT_MIDDLE) R.drawable.bg_slot_active else R.drawable.bg_slot_inactive
        )
        slotBottom.setBackgroundResource(
            if (index == SLOT_BOTTOM) R.drawable.bg_slot_active else R.drawable.bg_slot_inactive
        )

        tvTopBadge.visibility = if (index == SLOT_TOP) View.VISIBLE else View.GONE
        tvMiddleBadge.visibility = if (index == SLOT_MIDDLE) View.VISIBLE else View.GONE
        tvBottomBadge.visibility = if (index == SLOT_BOTTOM) View.VISIBLE else View.GONE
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

        val app = installedAppsByPkg[pkg]
        if (app != null) {
            updateActiveSlotDisplay(app)
        }

        launchAppInActiveSlot(pkg)
    }

    private fun updateActiveSlotDisplay(app: AppModel) {
        when (activeSlotIndex) {
            SLOT_TOP -> {
                ivTopIcon.setImageDrawable(app.appIcon)
                ivTopIcon.visibility = View.VISIBLE
                tvTopTitle.text = app.appName
                tvTopSubtitle.text = app.packageName
            }
            SLOT_MIDDLE -> {
                ivMiddleIcon.setImageDrawable(app.appIcon)
                ivMiddleIcon.visibility = View.VISIBLE
                tvMiddleTitle.text = app.appName
                tvMiddleSubtitle.text = app.packageName
            }
            SLOT_BOTTOM -> {
                ivBottomIcon.setImageDrawable(app.appIcon)
                ivBottomIcon.visibility = View.VISIBLE
                tvBottomTitle.text = app.appName
                tvBottomSubtitle.text = app.packageName
            }
        }
    }

    private fun launchAppInActiveSlot(packageName: String) {
        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)
        if (launchIntent == null) {
            Toast.makeText(this, "App not available: $packageName", Toast.LENGTH_SHORT).show()
            return
        }

        launchIntent.addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_MULTIPLE_TASK or
                Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT
        )

        try {
            val targetView = when (activeSlotIndex) {
                SLOT_TOP -> slotTop
                SLOT_MIDDLE -> slotMiddle
                else -> slotBottom
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && targetView.width > 0 && targetView.height > 0) {
                val loc = IntArray(2)
                targetView.getLocationOnScreen(loc)
                val bounds = Rect(
                    loc[0],
                    loc[1],
                    loc[0] + targetView.width,
                    loc[1] + targetView.height
                )
                val options = ActivityOptions.makeBasic().setLaunchBounds(bounds)
                startActivity(launchIntent, options.toBundle())
            } else {
                startActivity(launchIntent)
            }
        } catch (_: Exception) {
            // Fallback to normal launch intent if multi-window bounds are not supported
            val fallbackIntent = packageManager.getLaunchIntentForPackage(packageName)
            if (fallbackIntent != null) {
                fallbackIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                startActivity(fallbackIntent)
            }
        }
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

        private const val SLOT_TOP = 0
        private const val SLOT_MIDDLE = 1
        private const val SLOT_BOTTOM = 2
    }
}
