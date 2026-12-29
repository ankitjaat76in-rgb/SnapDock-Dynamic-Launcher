package com.snapdock.dynamic.launcher

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.widget.Toast
import androidx.appcompat.widget.AppCompatButton
import androidx.core.app.NotificationCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class FloatingDockService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private lateinit var windowManager: WindowManager
    private var overlayView: View? = null
    private lateinit var dockAdapter: DynamicDockAdapter
    private val dockSlots = mutableListOf<DockSlotItem>()
    private var installedAppsByPkg: Map<String, AppModel> = emptyMap()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        startAsForeground()
        loadDockSlots()
        attachOverlay()
        loadInstalledApps()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_REFRESH) {
            loadDockSlots()
            if (::dockAdapter.isInitialized) {
                dockAdapter.notifyDataSetChanged()
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
        overlayView?.let { view ->
            try {
                windowManager.removeView(view)
            } catch (_: Exception) {
                // View may already be detached
            }
        }
        overlayView = null
    }

    private fun startAsForeground() {
        createNotificationChannel()
        val openMainIntent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            openMainIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.sym_def_app_icon)
            .setContentTitle("SnapDock active")
            .setContentText("Floating bottom app dock is running")
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .setContentIntent(pendingIntent)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "SnapDock Floating Dock",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Keeps the SnapDock floating bottom dock active over other apps"
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(channel)
        }
    }

    private fun attachOverlay() {
        if (overlayView != null) return

        val themedContext = ContextThemeWrapper(this, R.style.Theme_SnapDockLauncher)
        val view = LayoutInflater.from(themedContext)
            .inflate(R.layout.floating_dock_overlay, null, false)

        val rvFloatingDock: RecyclerView = view.findViewById(R.id.rvFloatingDock)
        val btnFloatingAdd: AppCompatButton = view.findViewById(R.id.btnFloatingAdd)

        dockAdapter = DynamicDockAdapter(
            slots = dockSlots,
            resolveApp = { pkg -> pkg?.let { installedAppsByPkg[it] } },
            onSlotClick = { _, slot ->
                val pkg = slot.assignedPackage
                if (pkg.isNullOrBlank()) {
                    openMainActivity()
                } else {
                    launchAppFullScreen(pkg)
                }
            },
            onSlotLongClick = { _, _ -> openMainActivity() }
        )

        rvFloatingDock.layoutManager =
            LinearLayoutManager(themedContext, LinearLayoutManager.HORIZONTAL, false)
        rvFloatingDock.adapter = dockAdapter

        btnFloatingAdd.setOnClickListener {
            openMainActivity()
        }

        val layoutParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM
        }

        windowManager.addView(view, layoutParams)
        overlayView = view
    }

    private fun loadInstalledApps() {
        serviceScope.launch {
            val apps = AppRegistryEngine.fetchLaunchableApps(this@FloatingDockService)
            installedAppsByPkg = apps.associateBy { it.packageName }
            if (::dockAdapter.isInitialized) {
                dockAdapter.notifyDataSetChanged()
            }
        }
    }

    private fun loadDockSlots() {
        val prefs = getSharedPreferences(MainActivity.PREFS_NAME, Context.MODE_PRIVATE)
        val count = prefs.getInt(MainActivity.KEY_SLOT_COUNT, MainActivity.DEFAULT_SLOT_COUNT)
            .coerceAtLeast(MainActivity.DEFAULT_SLOT_COUNT)

        dockSlots.clear()
        for (i in 1..count) {
            val savedPkg = prefs.getString("${MainActivity.KEY_SLOT_PREFIX}$i", null)
            dockSlots.add(DockSlotItem(slotNumber = i, assignedPackage = savedPkg))
        }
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

    private fun openMainActivity() {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        startActivity(intent)
    }

    companion object {
        const val ACTION_REFRESH = "com.snapdock.dynamic.launcher.ACTION_REFRESH"
        private const val CHANNEL_ID = "snapdock_floating_dock_channel"
        private const val NOTIFICATION_ID = 1001
    }
}
