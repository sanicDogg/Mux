package com.example.mux.ui.components

import android.content.Context
import android.content.pm.PackageManager
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import com.example.mux.ui.theme.MuxTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Raster size used for cached launcher icons — 48dp @ xxhdpi is ~144px. */
private const val ICON_PIXEL_SIZE = 144

/** Bounded cache: the log holds at most 100 rows, so 64 resolved packages is plenty. */
private const val APP_INFO_CACHE_SIZE = 64

/**
 * Resolved launcher identity for a package: display label plus icon.
 * Both are null when the package could not be resolved (e.g. it was uninstalled
 * while its log entry is still around).
 */
@Immutable
data class AppInfo(
    val label: String?,
    val icon: ImageBitmap?
)

private object AppInfoCache {
    private val cache = LruCache<String, AppInfo>(APP_INFO_CACHE_SIZE)
    private val missing: MutableSet<String> = java.util.Collections.newSetFromMap(java.util.concurrent.ConcurrentHashMap())

    fun get(packageName: String): AppInfo? = cache.get(packageName)

    fun isResolved(packageName: String): Boolean = cache.get(packageName) != null || missing.contains(packageName)

    fun put(packageName: String, info: AppInfo?) {
        if (info != null) cache.put(packageName, info) else missing.add(packageName)
    }
}

/**
 * Resolves the human-readable launcher label and icon for [packageName] off the main
 * thread, caching the result process-wide.
 *
 * Returns null while the first lookup is in flight so callers can render a stable
 * placeholder (rows never re-measure mid-scroll). Failures are remembered as well, so
 * an uninstalled package is not retried on every recomposition.
 */
@Composable
fun rememberAppInfo(packageName: String): AppInfo? {
    val context = LocalContext.current
    var info by remember(packageName) { mutableStateOf(AppInfoCache.get(packageName)) }

    LaunchedEffect(packageName) {
        if (info != null || AppInfoCache.isResolved(packageName)) return@LaunchedEffect
        val resolved = withContext(Dispatchers.IO) { loadAppInfo(context, packageName) }
        AppInfoCache.put(packageName, resolved)
        info = resolved
    }
    return info
}

private fun loadAppInfo(context: Context, packageName: String): AppInfo? = try {
    val pm = context.packageManager
    val applicationInfo = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
        pm.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(0))
    } else {
        @Suppress("DEPRECATION")
        pm.getApplicationInfo(packageName, 0)
    }

    val label = runCatching { pm.getApplicationLabel(applicationInfo).toString() }
        .getOrNull()
        ?.takeIf { it.isNotBlank() && it != packageName }
    val icon = runCatching {
        pm.getApplicationIcon(applicationInfo)
            .toBitmap(width = ICON_PIXEL_SIZE, height = ICON_PIXEL_SIZE)
            .asImageBitmap()
    }.getOrNull()

    if (label == null && icon == null) null else AppInfo(label = label, icon = icon)
} catch (_: Exception) {
    // Uninstalled package, or still hidden by package visibility on Android 11+:
    // the caller falls back to the initial tile / payload appName.
    null
}

/**
 * Square launcher icon tile. Purely decorative — the surrounding row already announces
 * the app name — so the node is cleared for accessibility.
 *
 * Pass a null [icon] to render the neutral initial tile, which is also what shows while
 * the icon is still being resolved.
 */
@Composable
fun AppIcon(
    icon: ImageBitmap?,
    fallbackLabel: String,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp
) {
    val shape = RoundedCornerShape(size / 4)
    if (icon != null) {
        Image(
            bitmap = icon,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier.size(size).clip(shape).clearAndSetSemantics {}
        )
    } else {
        Box(
            modifier = modifier
                .size(size)
                .clip(shape)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                .clearAndSetSemantics {},
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = fallbackLabel.trim().take(1).uppercase(),
                style = MaterialTheme.typography.titleSmall,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Clip,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Preview(name = "App icon fallback", showBackground = true, widthDp = 120, heightDp = 120)
@Composable
private fun AppIconPreview() {
    MuxTheme(dynamicColor = false) {
        Box(Modifier.background(MaterialTheme.colorScheme.surface).size(88.dp), contentAlignment = Alignment.Center) {
            AppIcon(icon = null, fallbackLabel = "WhatsApp")
        }
    }
}
