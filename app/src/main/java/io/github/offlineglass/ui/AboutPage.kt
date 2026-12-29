package io.github.offlineglass.ui

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.offlineglass.BuildConfig
import io.github.offlineglass.rendering.NativeBackdropBlur
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import top.yukonga.miuix.kmp.blur.drawBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.net.HttpURLConnection
import java.net.URL

internal const val OWN_REPO_URL = "https://github.com/Yuxiximyxx/LiquidTab"
private const val OWN_RELEASES_API = "https://api.github.com/repos/Yuxiximyxx/LiquidTab/releases/latest"
private const val OWN_RELEASES_URL = "https://github.com/Yuxiximyxx/LiquidTab/releases"

private sealed interface UpdateCheckState {
    data object Idle : UpdateCheckState
    data object Checking : UpdateCheckState
    data class UpToDate(val latestTag: String) : UpdateCheckState
    data class UpdateAvailable(val latestTag: String, val htmlUrl: String) : UpdateCheckState
    data class Failed(val reason: String) : UpdateCheckState
}

private suspend fun checkOwnReleasesUpdate(): UpdateCheckState = withContext(Dispatchers.IO) {
    var conn: HttpURLConnection? = null
    try {
        conn = (URL(OWN_RELEASES_API).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 8_000
            readTimeout = 8_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "LiquidTab/${BuildConfig.VERSION_NAME}")
        }
        val code = conn.responseCode
        if (code != HttpURLConnection.HTTP_OK) {
            return@withContext UpdateCheckState.Failed("HTTP $code")
        }
        val body = conn.inputStream.bufferedReader().use { it.readText() }
        val json = JSONObject(body)
        val tag = json.optString("tag_name").trim()
        val htmlUrl = json.optString("html_url").trim().ifEmpty { OWN_RELEASES_URL }
        if (tag.isEmpty()) {
            return@withContext UpdateCheckState.Failed("未读取到版本信息")
        }
        val currentNorm = BuildConfig.VERSION_NAME.removePrefix("v").trim()
        val latestNorm = tag.removePrefix("v").trim()
        if (latestNorm.equals(currentNorm, ignoreCase = true)) {
            UpdateCheckState.UpToDate(tag)
        } else {
            UpdateCheckState.UpdateAvailable(tag, htmlUrl)
        }
    } catch (t: Throwable) {
        UpdateCheckState.Failed(t.message?.take(60) ?: t.javaClass.simpleName)
    } finally {
        conn?.disconnect()
    }
}

@Composable
internal fun ManagerAboutPage(
    padding: PaddingValues,
    miuix: Boolean,
) {
    val dark = LocalIosDark.current
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    var updateState by remember { mutableStateOf<UpdateCheckState>(UpdateCheckState.Idle) }

    val pageSurface = if (miuix) MiuixTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceContainer
    val primary = if (miuix) MiuixTheme.colorScheme.primary else MaterialTheme.colorScheme.primary
    val onSurface = if (miuix) MiuixTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface
    val secondary = if (miuix) MiuixTheme.colorScheme.onSurfaceVariantSummary else MaterialTheme.colorScheme.onSurfaceVariant
    val cardColor = if (dark) Color(0xFF242424) else Color.White

    // Full-bleed background layer (sampled exclusively by the 92dp header glass panel).
    val bgBackdrop = rememberLayerBackdrop {
        drawRect(pageSurface)
        drawContent()
    }

    Box(Modifier.fillMaxSize()) {
        // Background layer with subtle top primary glow extending behind top bar.
        Box(
            Modifier
                .fillMaxSize()
                .layerBackdrop(bgBackdrop)
                .background(pageSurface)
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0f to primary.copy(alpha = if (dark) 0.22f else 0.14f),
                            0.38f to primary.copy(alpha = if (dark) 0.06f else 0.04f),
                            0.70f to Color.Transparent,
                        ),
                    ),
                ),
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = padding.calculateTopPadding() + 16.dp,
                bottom = padding.calculateBottomPadding() + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Section 8 Header: 92dp square glass panel + app name (30sp Bold) + version + 200dp check-update button
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    val panelShape = RoundedCornerShape(22.dp)
                    Box(
                        modifier = Modifier
                            .size(92.dp)
                            .drawBackdrop(
                                backdrop = bgBackdrop,
                                shape = { panelShape },
                                effects = {
                                    val blurPx = 14.dp.toPx()
                                    renderEffect = NativeBackdropBlur.effect(blurPx).asComposeRenderEffect()
                                    downscaleFactor = 1
                                    padding = NativeBackdropBlur.padding(blurPx, padding)
                                    managerLens(14.dp.toPx(), 20.dp.toPx(), depthEffect = true)
                                },
                                onDrawSurface = {
                                    drawRect(
                                        if (dark) Color.White.copy(alpha = 0.08f)
                                        else Color.White.copy(alpha = 0.42f),
                                    )
                                },
                            )
                            .clip(panelShape)
                            .border(
                                width = 1.dp,
                                color = if (dark) Color.White.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.65f),
                                shape = panelShape,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        AppIcon(
                            packageName = "io.github.offlineglass",
                            displayName = "LiquidTab",
                            modifier = Modifier.size(58.dp),
                        )
                    }

                    Spacer(Modifier.height(16.dp))
                    ManagerMiuixText(
                        text = "LiquidTab",
                        fontSize = 30.sp,
                        fontWeight = FontWeight.Bold,
                        color = onSurface,
                    )
                    Spacer(Modifier.height(4.dp))
                    ManagerMiuixText(
                        text = "版本 ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                        fontSize = 14.sp,
                        color = secondary,
                    )
                    Spacer(Modifier.height(16.dp))

                    val buttonShape = RoundedCornerShape(24.dp)
                    Box(
                        modifier = Modifier
                            .width(200.dp)
                            .height(48.dp)
                            .clip(buttonShape)
                            .background(primary)
                            .clickable(enabled = updateState !is UpdateCheckState.Checking) {
                                scope.launch {
                                    updateState = UpdateCheckState.Checking
                                    updateState = checkOwnReleasesUpdate()
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        ManagerMiuixText(
                            text = if (updateState is UpdateCheckState.Checking) "正在检查…" else "检查更新",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color.White,
                        )
                    }

                    when (val st = updateState) {
                        UpdateCheckState.Idle, UpdateCheckState.Checking -> Unit
                        is UpdateCheckState.UpToDate -> {
                            Spacer(Modifier.height(10.dp))
                            ManagerMiuixText(
                                text = "已是最新版本（${st.latestTag}）",
                                fontSize = 13.sp,
                                color = secondary,
                                textAlign = TextAlign.Center,
                            )
                        }
                        is UpdateCheckState.UpdateAvailable -> {
                            Spacer(Modifier.height(10.dp))
                            ManagerMiuixText(
                                text = "发现新版本 ${st.latestTag}，点此前往 GitHub Releases 下载",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                color = primary,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { uriHandler.openUri(st.htmlUrl) }
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                        is UpdateCheckState.Failed -> {
                            Spacer(Modifier.height(10.dp))
                            ManagerMiuixText(
                                text = "检查更新失败：${st.reason}",
                                fontSize = 13.sp,
                                color = VersionRed,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            }

            // Version Card
            item {
                val shape = RoundedCornerShape(16.dp)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(shape)
                        .background(cardColor)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ManagerMiuixText(
                        text = "版本与环境",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = secondary,
                    )
                    ManagerMiuixText(
                        text = "LiquidTab ${BuildConfig.VERSION_NAME} (Code ${BuildConfig.VERSION_CODE})",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                        color = onSurface,
                    )
                    ManagerMiuixText(
                        text = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) · ${Build.MANUFACTURER} ${Build.MODEL}",
                        fontSize = 13.sp,
                        color = secondary,
                    )
                }
            }

            // Project Card
            item {
                val shape = RoundedCornerShape(16.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clip(shape)
                        .background(cardColor)
                        .clickable { uriHandler.openUri(OWN_REPO_URL) }
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        ManagerMiuixText(
                            text = "项目地址",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Medium,
                            color = onSurface,
                        )
                        ManagerMiuixText(
                            text = OWN_REPO_URL,
                            fontSize = 13.sp,
                            color = primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Icon(
                        imageVector = Icons.Filled.ChevronRight,
                        contentDescription = null,
                        tint = secondary,
                    )
                }
            }

            // Footer
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(top = 8.dp, bottom = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    ManagerMiuixText(
                        text = "液态玻璃底栏与荣耀流光通透适配模块",
                        fontSize = 12.sp,
                        color = secondary,
                        textAlign = TextAlign.Center,
                    )
                    ManagerMiuixText(
                        text = "Copyright © 2026 Yuxiximyxx",
                        fontSize = 12.sp,
                        color = secondary,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}
