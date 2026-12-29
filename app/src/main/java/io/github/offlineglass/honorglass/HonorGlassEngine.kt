/*
 * Vendored and adapted from LXgssy/honor-glass-sdk
 * (glass-sdk/src/main/java/com/themekit/honorglass/HonorGlassEngine.kt).
 *
 * Adapted for LSPosed host-process execution in LiquidTab:
 * - Reads module DEX assets from XposedBridge.framework().moduleApplicationInfo.sourceDir
 *   with fallback to createPackageContext("io.github.offlineglass", CONTEXT_IGNORE_SECURITY).
 * - Extracts DEX files into a module-dedicated subdirectory inside the host's codeCacheDir
 *   using content-addressed SHA-256 filenames, atomic temp-file + setReadOnly() + rename,
 *   and size/hash verification to satisfy Android 14+ read-only DEX checks and avoid races.
 * - Uses LiquidTab's module ClassLoader as DexClassLoader parent so DEX classes resolve both
 *   bootclasspath Honor framework classes and module-bundled androidx stubs/dynamicanimation.
 * - Guards all reflection and DEX loading with catch (Throwable), logs failures once per
 *   process, and permanently falls back to LiquidTab's existing material on failure.
 */
package io.github.offlineglass.honorglass

import android.content.Context
import android.os.Build
import android.os.Looper
import android.os.Process
import android.util.Log
import android.view.View
import android.view.ViewGroup
import dalvik.system.DexClassLoader
import io.github.offlineglass.hook.compat.XposedBridge
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.lang.reflect.Constructor
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Proxy
import java.security.MessageDigest
import java.util.WeakHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.ZipFile
import kotlin.math.abs

/**
 * Process-local engine that loads the Honor MagicOS 11 transparency SDK DEX assets
 * and applies HnGlassEffect to runtime-created HnVisualEffectLayout instances.
 */
internal class HonorGlassEngine private constructor(private val appContext: Context) {
    companion object {
        const val TAG = "LiquidTabHonorGlass"
        private const val MODULE_PACKAGE = "io.github.offlineglass"
        private const val DEX_SUBDIR = "liquidtab_honor_glass"
        private const val ASSET_MAIN_DEX = "honor_transparency.dex"
        private const val ASSET_FOLLOW_DEX = "honor_follow_repo.dex"
        private const val ASSET_SELECTED_DEX = "honor_selected_repo.dex"
        private const val STALE_TMP_AGE_MS = 60_000L

        const val MODE_LIQUID = 0
        const val MODE_FROSTED = 1
        const val MODE_OFF = 2

        @Volatile
        private var instance: HonorGlassEngine? = null

        @Volatile
        private var candidateDevice: Boolean? = null

        private val unsupportedDeviceLogged = AtomicBoolean(false)
        private val failureLogged = AtomicBoolean(false)

        /**
         * Fast O(1) check before touching disk or DEX loading.
         * Returns true on Honor devices or when Honor's material framework class exists.
         */
        fun isCandidateDevice(): Boolean {
            candidateDevice?.let { return it }
            val result = try {
                Build.MANUFACTURER.equals("HONOR", ignoreCase = true) ||
                    Build.BRAND.equals("HONOR", ignoreCase = true) ||
                    run {
                        Class.forName(
                            "com.hihonor.android.graphics.material.HnMaterialManager",
                            false,
                            ClassLoader.getSystemClassLoader(),
                        )
                        true
                    }
            } catch (_: Throwable) {
                false
            }
            candidateDevice = result
            return result
        }

        fun logUnsupportedDeviceOnce() {
            if (unsupportedDeviceLogged.compareAndSet(false, true)) {
                val msg = "Non-Honor device (${Build.MANUFACTURER}/${Build.BRAND}); using original material"
                Log.i(TAG, msg)
                try {
                    XposedBridge.log("[$TAG] $msg")
                } catch (_: Throwable) {
                }
            }
        }

        fun logFailureOnce(message: String, error: Throwable? = null) {
            if (failureLogged.compareAndSet(false, true)) {
                if (error != null) {
                    Log.w(TAG, message, error)
                } else {
                    Log.w(TAG, message)
                }
                try {
                    val detail = if (error != null) "$message (${error.javaClass.simpleName}: ${error.message})" else message
                    XposedBridge.log("[$TAG] $detail")
                } catch (_: Throwable) {
                }
            }
        }

        /** Returns the already-created process singleton without triggering DEX loading. */
        fun peek(): HonorGlassEngine? = instance

        /** Returns or initializes the process-local singleton (never retries after failure). */
        fun get(context: Context): HonorGlassEngine =
            instance ?: synchronized(this) {
                instance ?: HonorGlassEngine(context.applicationContext ?: context).also { instance = it }
            }
    }

    private data class AppliedState(
        val mode: Int,
        val radiusPx: Float,
        val interactive: Boolean,
        val followMaterial: Boolean,
        val selectedMaterial: Boolean,
    )

    @Volatile
    var lastError: String = ""
        private set

    @Volatile
    var isPermanentlyDisabled: Boolean = false
        private set

    private var loader: DexClassLoader? = null
    private var layoutClass: Class<*>? = null
    private var layoutCtor: Constructor<*>? = null
    private var setCornerRadiusWithClipMethod: Method? = null
    private var setRadiusMethod: Method? = null
    private var setVisualEffectMethod: Method? = null

    private var effectClass: Class<*>? = null
    private var effectCtor: Constructor<*>? = null
    private var setInteractiveMethod: Method? = null
    private var setFollowSystemSettingsMethod: Method? = null
    private var setSkipRenderLayerMethod: Method? = null
    private var setTransparencyLevelMethod: Method? = null
    private var setWidgetSizeMethod: Method? = null

    private var visualEffectClass: Class<*>? = null
    private var materialTypeClass: Class<*>? = null
    private var sceneTypeClass: Class<*>? = null
    private var widgetSizeClass: Class<*>? = null
    private var blurHelperClass: Class<*>? = null
    private var blurHelperMethod: Method? = null
    private var followRepoClass: Class<*>? = null
    private var selectedRepoClass: Class<*>? = null
    private var baseRepoClass: Class<*>? = null
    private var animatorRepoClass: Class<*>? = null
    private var repoCreatorInterface: Class<*>? = null

    private var effectLayoutField: Field? = null
    private var effectInitMediatorMethod: Method? = null
    private var effectMediatorField: Field? = null

    private val appliedStates = WeakHashMap<View, AppliedState>()

    val isLoaded: Boolean
        get() = !isPermanentlyDisabled && layoutClass != null

    init {
        if (!isCandidateDevice()) {
            lastError = "unsupported device: ${Build.MANUFACTURER}/${Build.BRAND}"
            isPermanentlyDisabled = true
            logUnsupportedDeviceOnce()
        } else {
            loadSdk()
        }
    }

    private fun loadSdk() {
        try {
            // Exempt Honor/View hidden APIs for this host process before reflected calls run.
            try {
                org.lsposed.hiddenapibypass.HiddenApiBypass.addHiddenApiExemptions(
                    "Lcom/hihonor/",
                    "Landroid/view/",
                    "Lcom/android/internal/",
                )
            } catch (_: Throwable) {
            }

            val dexDir = resolveDexDir()
            val mainDex = stageDexAsset(dexDir, ASSET_MAIN_DEX)
            val followDex = stageDexAsset(dexDir, ASSET_FOLLOW_DEX)
            val selectedDex = stageDexAsset(dexDir, ASSET_SELECTED_DEX)
            val optDir = File(dexDir, "opt").apply { mkdirs() }

            val dexPath = listOf(mainDex, followDex, selectedDex)
                .joinToString(File.pathSeparator) { it.absolutePath }

            // Use LiquidTab's module ClassLoader as parent:
            // - Its ancestor BootClassLoader resolves Android & MagicOS com.hihonor.* framework classes.
            // - The module loader itself supplies vendored androidx.core.graphics.{d0,f0,g,i,q,s}
            //   stubs and androidx.dynamicanimation.animation.* without touching host app classes.
            val parentLoader = HonorGlassEngine::class.java.classLoader ?: appContext.classLoader
            val dl = DexClassLoader(dexPath, optDir.absolutePath, null, parentLoader)

            val lc = dl.loadClass("com.hihonor.uikit.transparency.api.HnVisualEffectLayout")
            val ec = dl.loadClass("com.hihonor.uikit.transparency.api.HnGlassEffect")
            val vec = dl.loadClass("com.hihonor.uikit.transparency.api.HnVisualEffect")
            val mtc = dl.loadClass("com.hihonor.uikit.transparency.api.HnMaterialType")
            val stc = dl.loadClass("com.hihonor.uikit.transparency.api.HnSceneType")
            val wsc = try {
                dl.loadClass("com.hihonor.uikit.transparency.api.HnWidgetSize")
            } catch (_: Throwable) {
                null
            }
            val bhc = try {
                dl.loadClass("u5.b")
            } catch (_: Throwable) {
                null
            }
            val bhm = try {
                bhc?.getMethod("c", Int::class.javaPrimitiveType, Array<View>::class.java)
            } catch (_: Throwable) {
                null
            }

            val followRepo = dl.loadClass("com.themekit.honorglasstest.FollowGlassRepo")
            val selectedRepo = dl.loadClass("com.themekit.honorglasstest.SelectedGlassRepo")
            val baseRepo = dl.loadClass("com.themekit.honorglasstest.BaseBarGlassRepo")
            val animRepo = try {
                dl.loadClass("com.hihonor.uikit.transparency.data.repo.highgrade.animator.BaseAnimatorParamsRepo")
            } catch (_: Throwable) {
                null
            }
            val repoCreator = dl.loadClass("com.hihonor.uikit.transparency.data.repo.creators.IRepoCreator")

            // Eagerly resolve required constructors, methods, fields, and enum constants
            // so version mismatches fail cleanly once during init instead of crashing at render time.
            val lCtor = lc.getConstructor(Context::class.java)
            val setCornerClip = lc.getMethod(
                "setCornerRadiusWithClipChildren",
                Float::class.javaPrimitiveType,
                Boolean::class.javaPrimitiveType,
            )
            val setRad = lc.getMethod("setRadius", Int::class.javaPrimitiveType)
            val setVisEff = lc.getMethod("setVisualEffect", vec)

            val eCtor = ec.getConstructor(mtc, stc)
            val setInter = ec.getMethod("setInteractive", Boolean::class.javaPrimitiveType)
            val setFollowSys = ec.getMethod("setFollowSystemSettings", Boolean::class.javaPrimitiveType)
            val setSkipRender = ec.getMethod("setSkipRenderLayer", Boolean::class.javaPrimitiveType)
            val setTransLevel = ec.getMethod("setTransparencyLevel", Float::class.javaPrimitiveType)
            val setWidgetSz = try {
                if (wsc != null) ec.getMethod("setWidgetSize", wsc) else null
            } catch (_: Throwable) {
                null
            }

            // Validate required enum values exist.
            enumValue(mtc, "LIQUID_GLASS")
            enumValue(mtc, "FROSTED_GLASS")
            enumValue(stc, "GENERAL")
            enumValue(stc, "IMMERSIVE")

            // Validate base effect reflection fields/methods used by configureMaterial().
            val baseEffectClass = ec.superclass
                ?: throw IllegalStateException("HnGlassEffect has no superclass")
            val layoutField = baseEffectClass.getDeclaredField("e").apply { isAccessible = true }
            val initMediator = baseEffectClass.getDeclaredMethod("o", Context::class.java)
                .apply { isAccessible = true }
            val mediatorField = baseEffectClass.getDeclaredField("f").apply { isAccessible = true }

            loader = dl
            layoutClass = lc
            layoutCtor = lCtor
            setCornerRadiusWithClipMethod = setCornerClip
            setRadiusMethod = setRad
            setVisualEffectMethod = setVisEff

            effectClass = ec
            effectCtor = eCtor
            setInteractiveMethod = setInter
            setFollowSystemSettingsMethod = setFollowSys
            setSkipRenderLayerMethod = setSkipRender
            setTransparencyLevelMethod = setTransLevel
            setWidgetSizeMethod = setWidgetSz

            visualEffectClass = vec
            materialTypeClass = mtc
            sceneTypeClass = stc
            widgetSizeClass = wsc
            blurHelperClass = bhc
            blurHelperMethod = bhm
            followRepoClass = followRepo
            selectedRepoClass = selectedRepo
            baseRepoClass = baseRepo
            animatorRepoClass = animRepo
            repoCreatorInterface = repoCreator
            effectLayoutField = layoutField
            effectInitMediatorMethod = initMediator
            effectMediatorField = mediatorField

            Log.i(TAG, "Honor transparency SDK loaded (pkg=${appContext.packageName})")
            try {
                XposedBridge.log("[$TAG] Honor transparency SDK loaded (pkg=${appContext.packageName})")
            } catch (_: Throwable) {
            }
        } catch (t: Throwable) {
            val cause = rootCause(t)
            lastError = "${cause.javaClass.simpleName}: ${cause.message}"
            isPermanentlyDisabled = true
            layoutClass = null
            loader = null
            logFailureOnce("Honor SDK load failed; permanently falling back: $lastError", t)
        }
    }

    private fun resolveDexDir(): File {
        val base = try {
            appContext.codeCacheDir
        } catch (_: Throwable) {
            null
        } ?: try {
            appContext.cacheDir
        } catch (_: Throwable) {
            null
        } ?: throw IOException("No writable host cache directory available")

        val dir = File(base, DEX_SUBDIR)
        if (!dir.exists() && !dir.mkdirs() && !dir.isDirectory) {
            throw IOException("Unable to create DEX directory: ${dir.absolutePath}")
        }
        return dir
    }

    private fun readModuleAssetBytes(assetName: String): ByteArray {
        var firstFailure: Throwable? = null

        // Primary: read directly from module APK via LSPosed moduleApplicationInfo.sourceDir
        // (bypasses Android 11+ package-visibility <queries> restrictions in hooked host apps).
        try {
            val apkPath = XposedBridge.framework().moduleApplicationInfo.sourceDir
            if (!apkPath.isNullOrEmpty()) {
                ZipFile(apkPath).use { zip ->
                    val entry = zip.getEntry("assets/$assetName")
                    if (entry != null) {
                        return zip.getInputStream(entry).use { it.readBytes() }
                    }
                }
            }
        } catch (t: Throwable) {
            firstFailure = t
        }

        // Fallback 1: module package context assets (for non-hooked or late-framework cases).
        try {
            val moduleCtx = appContext.createPackageContext(
                MODULE_PACKAGE,
                Context.CONTEXT_IGNORE_SECURITY,
            )
            return moduleCtx.assets.open(assetName).use { it.readBytes() }
        } catch (t: Throwable) {
            if (firstFailure == null) firstFailure = t
        }

        // Fallback 2: direct assets when running inside the module's own process.
        if (appContext.packageName == MODULE_PACKAGE) {
            try {
                return appContext.assets.open(assetName).use { it.readBytes() }
            } catch (_: Throwable) {
            }
        }

        throw IOException(
            "Unable to read module asset $assetName",
            firstFailure,
        )
    }

    private fun stageDexAsset(dexDir: File, assetName: String): File {
        val bytes = readModuleAssetBytes(assetName)
        if (bytes.isEmpty()) throw IOException("Empty DEX asset: $assetName")

        val expectedDigest = sha256(bytes)
        val hashTag = expectedDigest.take(6).joinToString("") { "%02x".format(it) }
        val baseName = assetName.removeSuffix(".dex")
        val target = File(dexDir, "${baseName}_${hashTag}.dex")

        if (verifyReadOnlyDex(target, bytes.size.toLong(), expectedDigest)) {
            cleanupStaleFiles(dexDir, baseName, target.name)
            return target
        }

        // Write to a process/thread-unique temp file, mark read-only, then atomically rename.
        val tmp = File(
            dexDir,
            "${baseName}_${hashTag}.tmp.${Process.myPid()}.${Process.myTid()}.${System.nanoTime()}",
        )
        try {
            FileOutputStream(tmp).use { fos ->
                fos.write(bytes)
                fos.flush()
                try {
                    fos.fd.sync()
                } catch (_: Throwable) {
                }
            }
            tmp.setReadable(true, true)
            // Android 14+ rejects DexClassLoader on writable DEX files with SecurityException.
            if (!tmp.setReadOnly() || tmp.canWrite()) {
                throw IOException("Unable to set read-only permission on staged DEX: ${tmp.name}")
            }
            if (!tmp.renameTo(target)) {
                // Another process in the same host UID may have won the race for this exact hash.
                if (!verifyReadOnlyDex(target, bytes.size.toLong(), expectedDigest)) {
                    try {
                        target.setWritable(true)
                        target.delete()
                    } catch (_: Throwable) {
                    }
                    if (!tmp.renameTo(target)) {
                        throw IOException("Atomic rename failed for ${target.name}")
                    }
                }
            }
        } finally {
            if (tmp.exists()) {
                try {
                    tmp.setWritable(true)
                    tmp.delete()
                } catch (_: Throwable) {
                }
            }
        }

        if (!verifyReadOnlyDex(target, bytes.size.toLong(), expectedDigest)) {
            throw IOException("Staged DEX integrity/read-only check failed: ${target.name}")
        }
        cleanupStaleFiles(dexDir, baseName, target.name)
        return target
    }

    private fun verifyReadOnlyDex(file: File, expectedLength: Long, expectedDigest: ByteArray): Boolean {
        if (!file.isFile || file.length() != expectedLength) return false
        val actualDigest = try {
            sha256File(file)
        } catch (_: Throwable) {
            return false
        }
        if (!actualDigest.contentEquals(expectedDigest)) return false
        if (file.canWrite()) {
            file.setReadOnly()
        }
        return !file.canWrite()
    }

    private fun cleanupStaleFiles(dexDir: File, baseName: String, keepName: String) {
        try {
            val now = System.currentTimeMillis()
            dexDir.listFiles()?.forEach { file ->
                val name = file.name
                val staleDex = name.startsWith("${baseName}_") && name.endsWith(".dex") && name != keepName
                val staleTmp = name.startsWith("${baseName}_") && name.contains(".tmp.") &&
                    (now - file.lastModified() > STALE_TMP_AGE_MS)
                if (staleDex || staleTmp) {
                    try {
                        file.setWritable(true)
                        file.delete()
                    } catch (_: Throwable) {
                    }
                }
            }
        } catch (_: Throwable) {
        }
    }

    private fun sha256(bytes: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(bytes)

    private fun sha256File(file: File): ByteArray {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(8192)
        FileInputStream(file).use { fis ->
            while (true) {
                val read = fis.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest()
    }

    /** Creates an HnVisualEffectLayout on the main thread, or returns null on any failure. */
    fun createLayout(viewContext: Context, cornerRadiusPx: Float): View? {
        if (!isLoaded) return null
        if (Looper.myLooper() != Looper.getMainLooper()) {
            lastError = "createLayout called off main thread"
            logFailureOnce("createLayout failed: $lastError")
            return null
        }
        val ctor = layoutCtor ?: return null
        return try {
            val v = ctor.newInstance(viewContext) as? View ?: return null
            if (v is ViewGroup) {
                v.clipChildren = false
                v.clipToOutline = false
            }
            setCornerRadius(v, cornerRadiusPx, true)
            v
        } catch (t: Throwable) {
            handleRuntimeFailure("createLayout", t)
            null
        }
    }

    fun setCornerRadius(view: View, radiusPx: Float, clip: Boolean = true) {
        if (!isLoaded) return
        val clamped = radiusPx.coerceAtLeast(0f)
        val cached = appliedStates[view]
        if (cached != null && abs(cached.radiusPx - clamped) < 0.5f) return
        try {
            setCornerRadiusWithClipMethod?.invoke(view, clamped, clip)
            setRadiusMethod?.invoke(view, clamped.toInt())
            if (cached != null) {
                appliedStates[view] = cached.copy(radiusPx = clamped)
            }
        } catch (t: Throwable) {
            logFailureOnce("setCornerRadius failed: ${rootCause(t).message}", t)
        }
    }

    /**
     * Applies native Honor glass effect to an attached HnVisualEffectLayout on the main thread.
     * mode: MODE_LIQUID (0), MODE_FROSTED (1), MODE_OFF (2).
     * Returns false on any error so the caller immediately falls back to LiquidTab's original material.
     */
    fun apply(
        view: View,
        mode: Int,
        cornerRadiusPx: Float,
        interactive: Boolean = true,
        followMaterial: Boolean = false,
        selectedMaterial: Boolean = false,
        clickable: Boolean = false,
    ): Boolean {
        if (!isLoaded) return false
        if (Looper.myLooper() != Looper.getMainLooper()) {
            lastError = "apply called off main thread"
            return false
        }
        if (!view.isAttachedToWindow) {
            return false
        }
        val vec = visualEffectClass ?: return false
        val mtc = materialTypeClass ?: return false
        val stc = sceneTypeClass ?: return false
        val eCtor = effectCtor ?: return false
        val setVisEff = setVisualEffectMethod ?: return false
        val clampedRadius = cornerRadiusPx.coerceAtLeast(0f)

        val cached = appliedStates[view]
        if (lastError.isEmpty() && cached != null && cached.mode == mode &&
            abs(cached.radiusPx - clampedRadius) < 0.5f &&
            cached.interactive == interactive &&
            cached.followMaterial == followMaterial &&
            cached.selectedMaterial == selectedMaterial
        ) {
            return true
        }
        try {
            if (mode == MODE_OFF) {
                setVisEff.invoke(view, null)
                view.background = null
                appliedStates.remove(view)
                return true
            }
            view.background = null
            setCornerRadiusWithClipMethod?.invoke(view, clampedRadius, true)
            setRadiusMethod?.invoke(view, clampedRadius.toInt())

            val matName = if (mode == MODE_LIQUID) "LIQUID_GLASS" else "FROSTED_GLASS"
            val material = enumValue(mtc, matName)
            val sceneName = if (followMaterial || selectedMaterial) "IMMERSIVE" else "GENERAL"
            val scene = enumValue(stc, sceneName)

            val effect = eCtor.newInstance(material, scene)
            setInteractiveMethod?.invoke(effect, interactive)
            setFollowSystemSettingsMethod?.invoke(effect, false)
            setSkipRenderLayerMethod?.invoke(effect, true)
            setTransparencyLevelMethod?.invoke(effect, -1f)

            try {
                val wsc = widgetSizeClass
                val setWidget = setWidgetSizeMethod
                if (wsc != null && setWidget != null) {
                    val widgetName = if (followMaterial || selectedMaterial) "BIG" else "SMALL"
                    setWidget.invoke(effect, enumValue(wsc, widgetName))
                }
            } catch (_: Throwable) {
            }

            val repoClass = when {
                followMaterial -> followRepoClass
                selectedMaterial -> selectedRepoClass
                else -> baseRepoClass
            } ?: throw IllegalStateException("Glass repo class unavailable")
            configureMaterial(effect, view, repoClass)

            setVisEff.invoke(view, effect)
            if (followMaterial) {
                restrictEffects(vec, effect, listOf("FLOATING", "LIQUID", "HIGH_LIGHT", "OUTER_SHADOW"))
            } else if (selectedMaterial) {
                restrictEffects(vec, effect, listOf("BLUR", "FILL"))
            }
            setRadiusMethod?.invoke(view, clampedRadius.toInt())
            view.isClickable = clickable

            try {
                blurHelperMethod?.invoke(null, 0, arrayOf(view))
            } catch (_: Throwable) {
            }

            appliedStates[view] = AppliedState(
                mode = mode,
                radiusPx = clampedRadius,
                interactive = interactive,
                followMaterial = followMaterial,
                selectedMaterial = selectedMaterial,
            )
            lastError = ""
            return true
        } catch (t: Throwable) {
            handleRuntimeFailure("apply", t)
            return false
        }
    }

    /** Detaches visual effect and forgets cached state for a view being hidden/removed. */
    fun clearEffect(view: View) {
        appliedStates.remove(view)
        if (!isLoaded) return
        try {
            setVisualEffectMethod?.invoke(view, null)
            view.background = null
        } catch (_: Throwable) {
        }
    }

    private fun configureMaterial(effect: Any, view: View, repoClass: Class<*>) {
        val layoutField = effectLayoutField ?: return
        val initMediator = effectInitMediatorMethod ?: return
        val mediatorField = effectMediatorField ?: return
        val repoInterface = repoCreatorInterface ?: return

        layoutField.set(effect, view)
        initMediator.invoke(effect, view.context ?: appContext)
        val mediator = mediatorField.get(effect) ?: return
        val styleConfig = mediator.javaClass.getMethod("a").invoke(mediator) ?: return
        val repoCtor = repoClass.getConstructor(Int::class.javaPrimitiveType)
        val animCtor = try {
            animatorRepoClass?.getConstructor(Int::class.javaPrimitiveType)
        } catch (_: Throwable) {
            null
        }
        val proxy = Proxy.newProxyInstance(
            repoInterface.classLoader,
            arrayOf(repoInterface),
        ) { _, method, args ->
            try {
                when (method.name) {
                    "f" -> {
                        val scenes = (args?.getOrNull(0) as? Int) ?: 0
                        repoCtor.newInstance(scenes)
                    }
                    "c" -> {
                        val scenes = (args?.getOrNull(0) as? Int) ?: 0
                        animCtor?.newInstance(scenes)
                    }
                    else -> null
                }
            } catch (t: Throwable) {
                logFailureOnce("Honor repo proxy ${method.name} failed: ${rootCause(t).message}", t)
                null
            }
        }
        val withRepo = styleConfig.javaClass.methods.firstOrNull { it.name == "withRepoCreator" }
            ?: throw NoSuchMethodException("withRepoCreator not found on ${styleConfig.javaClass.name}")
        withRepo.invoke(styleConfig, proxy)
        styleConfig.javaClass.getMethod("build").invoke(styleConfig)
    }

    private fun restrictEffects(visualEffectClass: Class<*>, effect: Any, names: List<String>) {
        val dl = loader ?: return
        val style = visualEffectClass.getMethod("getViewStyle").invoke(effect) ?: return
        val effectTypeClass = dl.loadClass("com.hihonor.uikit.transparency.effect.ViewEffectType")
        val constants = effectTypeClass.enumConstants?.associateBy { (it as Enum<*>).name } ?: return
        val list = ArrayList<Any>(names.size)
        for (n in names) constants[n]?.let { list.add(it) }
        style.javaClass.getMethod("initMaterialEffects", ArrayList::class.java).invoke(style, list)
    }

    @Suppress("UNCHECKED_CAST")
    private fun enumValue(enumClass: Class<*>, name: String): Any =
        java.lang.Enum.valueOf(enumClass as Class<out Enum<*>>, name)

    private fun handleRuntimeFailure(stage: String, t: Throwable) {
        val cause = rootCause(t)
        lastError = "$stage: ${cause.javaClass.simpleName}: ${cause.message}"
        if (cause is LinkageError ||
            cause is ClassNotFoundException ||
            cause is NoSuchMethodException ||
            cause is NoSuchFieldException ||
            cause is IllegalAccessException ||
            cause is SecurityException
        ) {
            isPermanentlyDisabled = true
        }
        logFailureOnce("Honor glass $stage failed; falling back to original material: $lastError", t)
    }

    private fun rootCause(t: Throwable): Throwable {
        var c = t
        while (c.cause != null && c.cause !== c) c = c.cause!!
        return c
    }
}
