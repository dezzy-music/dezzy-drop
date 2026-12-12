package com.mochyy.mochymusic.modules.web

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.di.ModulesEntryPoint
import com.mochyy.mochymusic.module.ModuleFeature
import com.mochyy.mochymusic.modules.ModuleRegistry
import com.mochyy.mochymusic.modules.graph.AppGraph
import com.mochyy.mochymusic.modules.graph.AppRoutes
import com.mochyy.mochymusic.modules.graph.Slot
import com.mochyy.mochymusic.modules.graph.SlotItems
import com.mochyy.mochymusic.modules.security.ModuleUrlGuard
import com.mochyy.mochymusic.utils.OfflineMode
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import okhttp3.OkHttpClient
import java.io.IOException
import java.util.concurrent.TimeUnit

internal data class SectionSource(val id: String, val name: String, val module: WebModule? = null)

internal fun sectionRegistry(context: Context): ModuleRegistry =
    EntryPointAccessors.fromApplication(context.applicationContext, ModulesEntryPoint::class.java).moduleRegistry()

private fun sectionFeature(slot: Slot) = when (slot) {
    Slot.Radio -> ModuleFeature.Radio
    Slot.Podcasts -> ModuleFeature.Podcasts
    Slot.Audiobooks -> ModuleFeature.Audiobooks
    else -> error("Unsupported section")
}

internal fun configuredSectionSources(
    registry: ModuleRegistry,
    slot: Slot,
    graph: AppGraph? = registry.sectionGraph.value,
): List<SectionSource> {
    val builtin = SectionSource(SlotItems.Local, when (slot) {
        Slot.Radio -> "radio-browser.info"
        Slot.Podcasts -> "Apple Podcasts · fyyd · gpodder.net"
        Slot.Audiobooks -> "Internet Archive"
        else -> error("Unsupported section")
    })
    val installed = registry.entries.value.mapNotNull { entry ->
        val module = entry.module as? WebModule ?: return@mapNotNull null
        if (entry.enabled && entry.adds(sectionFeature(slot))) SectionSource(entry.id, module.info.name, module) else null
    }
    val candidates = (listOf(builtin) + installed).associateBy { it.id }
    val stack = graph?.stack(slot).orEmpty()
    return (stack + candidates.keys).distinct().mapNotNull(candidates::get)
}

internal suspend fun <T> sectionResults(
    sources: List<SectionSource>,
    builtin: suspend () -> List<T>,
    module: suspend (WebModule) -> List<T>,
): List<T> = coroutineScope {
    if (OfflineMode.isOn) throw IOException("Offline mode")
    val found = sources.map { source ->
        async {
            try {
                Result.success(source.module?.let { module(it) } ?: builtin())
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Result.failure(error)
            }
        }
    }.awaitAll()
    if (found.isNotEmpty() && found.all { it.isFailure }) throw IOException("Sources unavailable", found.first().exceptionOrNull())
    found.flatMap { it.getOrNull().orEmpty() }
}

internal val sectionMediaHttp: OkHttpClient by lazy {
    ModuleUrlGuard.buildSandboxedClient(OkHttpClient()).newBuilder()
        .followRedirects(true)
        .followSslRedirects(false)
        .callTimeout(0, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            if (sectionMedia(chain.request().url.toString()) == null) throw IOException("Unsafe media URL")
            chain.proceed(chain.request())
        }
        .addNetworkInterceptor { chain ->
            if (sectionMedia(chain.request().url.toString()) == null) throw IOException("Unsafe media redirect")
            chain.proceed(chain.request())
        }.build()
}

@Composable
internal fun rememberSectionSources(slot: Slot): List<SectionSource> {
    val context = LocalContext.current
    val registry = remember(context) { sectionRegistry(context) }
    val entries by registry.entries.collectAsState()
    val graph by registry.sectionGraph.collectAsState()
    val routes by AppRoutes.plan.collectAsState()
    return remember(registry, slot, entries, graph, routes) {
        configuredSectionSources(registry, slot, graph).filter {
            it.id !in graph?.paused(slot).orEmpty() && (it.module == null || routes.isLive(slot))
        }
    }
}

@Composable
internal fun SectionSourcesButton(slot: Slot) {
    val context = LocalContext.current
    val registry = remember(context) { sectionRegistry(context) }
    val graph by registry.sectionGraph.collectAsState()
    val entries by registry.entries.collectAsState()
    val rows = remember(slot, graph, entries) { configuredSectionSources(registry, slot, graph) }
    var open by remember { mutableStateOf(false) }
    TextButton(onClick = { open = true }, enabled = graph != null) {
        Text(stringResource(R.string.module_section_sources))
    }
    if (open) {
        val paused = graph?.paused(slot).orEmpty()
        val order = rows.map { it.id }
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(stringResource(R.string.module_section_sources)) },
            text = {
                Column {
                    rows.forEachIndexed { index, source ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = source.id !in paused,
                                onCheckedChange = { enabled ->
                                    registry.orderSection(slot, order, if (enabled) paused - source.id else paused + source.id)
                                },
                            )
                            Text(source.name, modifier = Modifier.weight(1f))
                            TextButton(enabled = index > 0, onClick = {
                                val moved = order.toMutableList()
                                moved.add(index - 1, moved.removeAt(index))
                                registry.orderSection(slot, moved, paused)
                            }, contentPadding = PaddingValues(6.dp)) { Text("↑") }
                            TextButton(enabled = index < rows.lastIndex, onClick = {
                                val moved = order.toMutableList()
                                moved.add(index + 1, moved.removeAt(index))
                                registry.orderSection(slot, moved, paused)
                            }, contentPadding = PaddingValues(6.dp)) { Text("↓") }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { open = false }) { Text(stringResource(android.R.string.ok)) } },
        )
    }
}

