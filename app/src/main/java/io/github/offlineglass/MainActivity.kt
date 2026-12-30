package io.github.offlineglass

import io.github.offlineglass.config.GlasmioFace
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import io.github.offlineglass.config.GlassConfig
import io.github.offlineglass.config.LocalSettings
import io.github.offlineglass.config.ManagerSettings
import io.github.offlineglass.config.UiMode
import io.github.offlineglass.ui.ManagerRoot
import io.github.offlineglass.ui.OfflineGlassTheme
import io.github.offlineglass.ui.UiActions
import io.github.offlineglass.hook.AppMasterSwitchReceiver
import java.util.concurrent.Executors

class MainActivity : ComponentActivity() {
    private lateinit var settingsState: MutableState<ManagerSettings>
    private val previewHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private var pendingGlassFace: GlasmioFace? = null
    private val sendGlassFace = Runnable {
        pendingGlassFace?.let { sendFacePreview(it) }
        pendingGlassFace = null
    }

    // One small, targeted preview per frame. Never persist intermediate values.
    private fun sendFacePreview(face: GlasmioFace) {
        val keys = io.github.offlineglass.config.ConfigContract
        sendBroadcast(android.content.Intent(keys.ACTION_GLASMIO_PREVIEW)
            .addFlags(android.content.Intent.FLAG_RECEIVER_REGISTERED_ONLY)
            .addFlags(android.content.Intent.FLAG_RECEIVER_FOREGROUND)
            .putExtra(keys.KEY_PREVIEW_TIME, android.os.SystemClock.elapsedRealtimeNanos())
            .putExtra(keys.KEY_GLASMIO_TRANSPARENCY, face.transparency)
            .putExtra(keys.KEY_GLASMIO_DIFFUSION_FILL, face.diffusionFill)
            .putExtra(keys.KEY_GLASMIO_BLEND_WEIGHT, face.blendWeight)
            .putExtra(keys.KEY_GLASMIO_DARK_ROLL_OFF, face.darkRollOff)
            .putExtra(keys.KEY_GLASMIO_BLUR_RADIUS, face.blurRadius))
    }

    private fun cancelFaceFrame() {
        previewHandler.removeCallbacks(sendGlassFace)
        pendingGlassFace = null
    }

    override fun onStop() {
        cancelFaceFrame()
        super.onStop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        LocalSettings.applyFormalDefaultsOnce(this)
        settingsState = mutableStateOf(LocalSettings.snapshot(this))

        setContent {
            val settings = settingsState.value
            OfflineGlassTheme(settings) {
                ManagerRoot(settings, actions())
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (BuildConfig.DEBUG) diagnosticActivity = java.lang.ref.WeakReference(this)
        if (::settingsState.isInitialized) refresh(refreshInstalledPackages = true)
        io.github.offlineglass.config.InstalledDouyinChannels.refresh(this) {
            if (!isFinishing && !isDestroyed && ::settingsState.isInitialized) refresh()
        }
        io.github.offlineglass.hook.adapters.tiktok.TikTokInstalledTopChannels.refresh(this) {
            if (!isFinishing && !isDestroyed && ::settingsState.isInitialized) refresh()
        }
    }

    private fun actions() = UiActions(
        setLanguage = { LocalSettings.setLanguage(this, it); refresh() },
        setUiMode = { LocalSettings.setUiMode(this, it); refresh() },
        setDynamicColor = { LocalSettings.setDynamicColor(this, it); refresh() },
        selectGlassmio = { LocalSettings.setLiquidGlassEnabled(this, true, glassmio = true); refresh() },
        setLiquidGlassEnabled = { LocalSettings.setLiquidGlassEnabled(this, it); refresh() },
        setHonorGlassEnabled = { LocalSettings.setHonorGlassEnabled(this, it); refresh() },
        applyHonorStandard = { LocalSettings.applyHonorStandard(this); refresh() },
        setFrostedGlassEnabled = { LocalSettings.setFrostedGlassEnabled(this, it); refresh() },

        setSolidBarEnabled = { LocalSettings.setSolidBarEnabled(this, it); refresh() },
        setOutlineEnabled = { LocalSettings.setOutlineEnabled(this, it); refresh() },
        setAppEnabled = { packageName, enabled ->
            LocalSettings.setAppEnabled(this, packageName, enabled)
            refresh()
            stopTargetAfterSwitch(packageName)
        },
        setGlassConfig = { config ->
            cancelFaceFrame()
            val changed = config.glassmioEnabled && config.glasmioFace != settingsState.value.glass.glasmioFace
            LocalSettings.setGlassConfig(this, config)
            if (changed) sendFacePreview(config.glasmioFace)
            refresh()
        },
        // Manager UIs forward only Glasmio face changes here.
        previewGlassConfig = { config ->
            if (pendingGlassFace == null) previewHandler.postDelayed(sendGlassFace, 16)
            pendingGlassFace = config.glasmioFace
        },
        setAppConfig = { packageName, config ->
            LocalSettings.setAppConfig(this, packageName, config)
            refresh()
        },
        clearAppConfig = { packageName -> LocalSettings.clearAppConfig(this, packageName); refresh() },
        applyChanges = {
            LocalSettings.applyChanges(this)
            refresh()
            // Recreate only the manager UI. Target applications already poll
            // the shared revision and receive the new parameters live.
            recreate()
        },
    )

    private fun refresh(refreshInstalledPackages: Boolean = false) {
        // Package visibility changes at resume, not at every slider commit.
        // Reuse only installation metadata; always reload every setting and
        // revision so target applications retain live configuration updates.
        val installed = if (!refreshInstalledPackages && ::settingsState.isInitialized)
            settingsState.value.installedPackages else null
        settingsState.value = LocalSettings.snapshot(this, installed, installed?.let { settingsState.value.installedVersions })
    }

    /**
     * Existing target processes may already have irreversible app-specific
     * layout hooks installed. Restarting at the master-switch boundary is the
     * only deterministic way to return to a pristine native hierarchy (and is
     * equally important when enabling again). The package name is accepted
     * only when it comes from our fixed catalog.
     */
    private fun stopTargetAfterSwitch(packageName: String) {
        if (io.github.offlineglass.targets.AppCatalog.forPackage(packageName) == null) return
        sendBroadcast(
            android.content.Intent(AppMasterSwitchReceiver.ACTION_DISABLE_APP)
                .setPackage(packageName)
                .putExtra(AppMasterSwitchReceiver.EXTRA_PACKAGE, packageName)
                .addFlags(android.content.Intent.FLAG_INCLUDE_STOPPED_PACKAGES),
        )
        targetRestartExecutor.execute {
            // Compatibility fallback for a target process started before the
            // self-stop receiver was introduced or registered.
            Thread.sleep(350L)
            val stoppedByRoot = runCatching {
                ProcessBuilder(
                    "su",
                    "-c",
                    "cmd activity force-stop --user current $packageName",
                ).start().waitFor() == 0
            }.getOrDefault(false)
            if (!stoppedByRoot) {
                runCatching {
                    getSystemService(android.app.ActivityManager::class.java)
                        ?.killBackgroundProcesses(packageName)
                }
            }
        }
    }

    companion object {
        internal var diagnosticActivity = java.lang.ref.WeakReference<MainActivity>(null)
        private val targetRestartExecutor = Executors.newSingleThreadExecutor { task ->
            Thread(task, "LiquidTab-AppSwitch").apply { isDaemon = true }
        }
    }
}
