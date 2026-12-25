package com.mochyy.mochymusic.audiobook

import android.content.Context
import android.util.AtomicFile
import com.mochyy.mochymusic.podcast.podcastId
import com.mochyy.mochymusic.modules.graph.Slot
import com.mochyy.mochymusic.modules.web.SectionBook
import com.mochyy.mochymusic.modules.web.SectionSource
import com.mochyy.mochymusic.modules.web.configuredSectionSources
import com.mochyy.mochymusic.modules.web.readSectionBook
import com.mochyy.mochymusic.modules.web.readSectionBooks
import com.mochyy.mochymusic.modules.web.sectionRegistry
import com.mochyy.mochymusic.modules.web.sectionResults
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import timber.log.Timber
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

import com.mochyy.mochymusic.ui.component.pageSources
import com.mochyy.mochymusic.ui.component.sectionPagedResults

internal fun eligibleSourcesForPage(sources: List<SectionSource>, page: Int): List<SectionSource> =
    pageSources(sources, isFirstPage = page == 1) { it.module != null }

@Singleton
class AudiobookRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val archive: InternetArchiveAudiobooks,
) {
    private val disk = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private val json = Json { ignoreUnknownKeys = true }
    private val root = File(context.filesDir, "audiobooks")
    private val libraryFile = AtomicFile(File(root, "library.json"))
    private val progressFile = AtomicFile(File(root, "progress.json"))
    private val favoritesFile = AtomicFile(File(root, "favorites.json"))
    private val bookmarksFile = AtomicFile(File(root, "bookmarks.json"))

    private val shelfState = MutableStateFlow<List<Audiobook>>(emptyList())
    private val progressState = MutableStateFlow<Map<String, AudiobookProgress>>(emptyMap())
    private val favoritesState = MutableStateFlow<Set<String>>(emptySet())
    private val bookmarkState = MutableStateFlow<List<AudiobookBookmark>>(emptyList())
    private val details = MutableStateFlow<Map<String, Audiobook>>(emptyMap())

    val userShelf = shelfState.asStateFlow()
    val progressMap = progressState.asStateFlow()
    internal val favorites = favoritesState.asStateFlow()
    internal val bookmarks = bookmarkState.asStateFlow()

    private val ready = disk.async {
        val saved = read<List<Audiobook>>(libraryFile).orEmpty()
        val progress = read<Map<String, AudiobookProgress>>(progressFile).orEmpty()
        val recovered = progress.keys.filter { id ->
            id.startsWith("ia_") && validArchiveId(id.removePrefix("ia_")) && saved.none { it.id == id }
        }.map { id ->
            Audiobook(id, id.removePrefix("ia_"), "", archiveId = id.removePrefix("ia_"),
                source = AudiobookSource.INTERNET_ARCHIVE)
        }
        shelfState.value = saved + recovered
        progressState.value = progress
        favoritesState.value = read<Set<String>>(favoritesFile) ?: saved.mapTo(mutableSetOf()) { it.id }
        bookmarkState.value = read<List<AudiobookBookmark>>(bookmarksFile).orEmpty()
    }

    internal suspend fun load() { ready.await() }

    internal fun knownBook(id: String): Audiobook? {
        val saved = shelfState.value
        return saved.firstOrNull { it.id == id }
            ?: saved.firstOrNull { it.archiveIdentifier?.let { archiveId -> "ia_$archiveId" } == id }
            ?: details.value[id]
    }

    internal suspend fun search(
        text: String, language: ArchiveLanguage, genre: ArchiveGenre?, alphabetical: Boolean, page: Int,
        sources: List<SectionSource>,
    ): ArchivePage {
        val eligible = eligibleSourcesForPage(sources, page)
        val outcome = sectionPagedResults(
            sources = eligible,
            builtin = { listOf(archive.search(text, language, genre, alphabetical, page)) },
            module = { module ->
                val params = mapOf(
                    "q" to text,
                    "language" to language.name.lowercase(),
                    "genre" to genre?.name.orEmpty(),
                    "sort" to if (alphabetical) "title" else "popular",
                )
                val rows = readSectionBooks(module.section("audiobooks", "search", params) ?: return@sectionPagedResults emptyList())
                    .map { it.asBook(module.info.id) }
                details.update { old -> (old + rows.associateBy { it.id }).entries.takeLastEntries(160) }
                listOf(ArchivePage(rows, rows.size, rawSize = rows.size))
            },
        )
        val results = outcome.items
        val totalCount = results.sumOf { it.count }
        val rawSize = results.maxOfOrNull { it.rawSize } ?: 0
        val depthLimit = results.any { it.reachedDepthLimit }
        return ArchivePage(
            books = results.flatMap { it.books }.distinctBy { it.id },
            count = totalCount,
            rawSize = rawSize,
            reachedDepthLimit = depthLimit,
            builtinError = outcome.builtinError,
        )
    }

    internal suspend fun openBook(id: String): Audiobook {
        load()
        val old = knownBook(id)
        if (id.startsWith("module_")) return openModuleBook(id, old)
        val identifier = old?.archiveIdentifier ?: id.removePrefix("ia_")
            .takeIf { old == null && id.startsWith("ia_") && validArchiveId(it) }
        if (identifier == null) return old ?: error("Unknown audiobook")
        return try {
            val fresh = archive.book(identifier)
            if (fresh.chapters.isEmpty() && old != null && old.chapters.isNotEmpty()) return old
            val combined = if (old != null) mergeArchiveAudiobook(old, fresh, progressState.value[old.id]) else fresh
            details.update { existing -> (existing + (id to combined) + (combined.id to combined)).entries
                .takeLastEntries(64) }
            if (old != null && shelfState.value.any { it.id == old.id } && old != combined) keepBook(combined)
            combined
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (old?.chapters?.isNotEmpty() == true) old else throw e
        }
    }

    private suspend fun openModuleBook(id: String, saved: Audiobook?): Audiobook {
        if (com.mochyy.mochymusic.utils.OfflineMode.isOn && saved?.chapters?.isNotEmpty() == true) return saved
        val key = id.removePrefix("module_")
        val moduleId = key.substringBefore('~')
        val bookId = key.substringAfter('~', "")
        val registry = sectionRegistry(context)
        val module = configuredSectionSources(registry, Slot.Audiobooks).firstOrNull {
            it.id == moduleId && it.id !in registry.sectionGraph.value?.paused(Slot.Audiobooks).orEmpty()
        }?.module
        val downloaded = try {
            if (com.mochyy.mochymusic.utils.OfflineMode.isOn) null
            else module?.section("audiobooks", bookId, emptyMap())?.let { readSectionBook(it, bookId) }
                ?.asBook(moduleId)?.takeIf { it.chapters.isNotEmpty() }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        val book = downloaded ?: saved?.takeIf { it.chapters.isNotEmpty() } ?: error("Audiobook source unavailable")
        if (shelfState.value.any { it.id == id }) keepBook(book)
        details.update { old -> (old + (id to book)).entries.takeLastEntries(160) }
        return book
    }

    private fun SectionBook.asBook(moduleId: String): Audiobook {
        val parts = chapters.mapIndexed { index, it ->
            AudiobookChapter(podcastId(it.url), index, it.title.ifBlank { (index + 1).toString() }, it.url, it.durationMs)
        }
        return Audiobook(
            id = "module_${moduleId}~${id}",
            title = title,
            author = author,
            coverUrl = com.mochyy.mochymusic.modules.web.sectionArtwork(cover),
            description = description,
            language = language,
            chapters = parts,
            totalDurationMs = if (durationMs > 0) durationMs else parts.sumOf { it.durationMs },
            source = AudiobookSource.MODULE,
        )
    }

    internal suspend fun keepBook(book: Audiobook) {
        load()
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val previous = shelfState.value
                val next = if (previous.any { it.id == book.id }) previous.map { if (it.id == book.id) book else it }
                    else listOf(book) + previous
                if (next != previous) {
                    // Freeze favorites inherited from the old shelf before adding a book via playback or a download.
                    if (!favoritesFile.baseFile.exists()) write(favoritesFile, favoritesState.value)
                    write(libraryFile, next)
                    shelfState.value = next
                }
            }
        }
    }

    internal suspend fun toggleFavorite(book: Audiobook) {
        keepBook(book)
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val previous = favoritesState.value
                val next = if (book.id in previous) previous - book.id else previous + book.id
                write(favoritesFile, next)
                favoritesState.value = next
            }
        }
    }

    fun saveProgress(
        bookId: String, chapterIndex: Int, positionMs: Long, speed: Float? = null,
        chapterId: String? = null, finished: Boolean = false,
    ) {
        if (!ready.isCompleted) return
        progressState.update { all ->
            val previous = all[bookId] ?: AudiobookProgress(bookId)
            val next = previous.copy(
                chapterIndex = chapterIndex.coerceAtLeast(0), positionMs = positionMs.coerceAtLeast(0L),
                speed = speed ?: previous.speed, updatedAtMs = System.currentTimeMillis(),
                chapterId = chapterId ?: previous.chapterId?.takeIf { chapterIndex == previous.chapterIndex },
                finished = finished,
            )
            all + (bookId to next)
        }
        disk.launch {
            mutex.withLock {
                runCatching { write(progressFile, progressState.value) }
                    .onFailure { Timber.w(it, "Could not save audiobook position") }
            }
        }
    }

    internal suspend fun addBookmark(book: Audiobook, chapter: AudiobookChapter, position: Long, name: String) {
        val trimmed = name.trim().take(100)
        if (trimmed.isBlank()) return
        keepBook(book)
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val item = AudiobookBookmark(UUID.randomUUID().toString(), book.id, trimmed, chapter.index,
                    position.coerceAtLeast(0L), chapter.id)
                val next = bookmarkState.value + item
                write(bookmarksFile, next)
                bookmarkState.value = next
            }
        }
    }

    internal suspend fun removeBookmark(id: String) {
        load()
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val next = bookmarkState.value.filterNot { it.id == id }
                write(bookmarksFile, next)
                bookmarkState.value = next
            }
        }
    }

    private inline fun <reified T> read(file: AtomicFile): T? = try {
        json.decodeFromString<T>(file.readFully().decodeToString())
    } catch (_: java.io.FileNotFoundException) {
        null
    } catch (e: Exception) {
        Timber.w(e, "Could not read audiobook data")
        null
    }

    private inline fun <reified T> write(file: AtomicFile, value: T) {
        val stream = file.startWrite()
        try {
            stream.write(json.encodeToString(value).encodeToByteArray())
            file.finishWrite(stream)
        } catch (e: Exception) {
            file.failWrite(stream)
            throw e
        }
    }
}

private fun <K, V> Set<Map.Entry<K, V>>.takeLastEntries(limit: Int): Map<K, V> =
    toList().takeLast(limit).associate { it.key to it.value }

internal fun mergeArchiveAudiobook(old: Audiobook, fresh: Audiobook, progress: AudiobookProgress?): Audiobook {
    val aliases = old.chapters.mapNotNull { chapter ->
        legacyChapterName(chapter.audioUrl)?.let { it to chapter }
    }.groupBy({ it.first }, { it.second })
    val candidates = fresh.chapters.map { chapter ->
        val matches = chapter.archiveNames.flatMap { name -> aliases[name.substringAfterLast('/')].orEmpty() }.distinct()
        matches.singleOrNull()
    }
    val occurrences = candidates.filterNotNull().groupingBy { it.id }.eachCount()
    val found = fresh.chapters.zip(candidates).map { (chapter, candidate) ->
        val previous = candidate?.takeIf { occurrences[it.id] == 1 }
        chapter.copy(
            id = previous?.id ?: chapter.id,
            legacyIndex = previous?.legacyIndex ?: previous?.index?.takeIf { old.source == AudiobookSource.LIBRIVOX },
        )
    }

    val previousChapter = progress?.let { old.chapters.getOrNull(it.chapterIn(old)) }
    // An older edition can have differently split or ordered audio. Keep its timeline when the saved chapter cannot be identified.
    val keepOldTimeline = previousChapter != null && found.count { it.id == previousChapter.id } != 1 &&
        old.chapters.any { it.audioUrl.toHttpUrlOrNull() != null }
    return fresh.copy(
        id = old.id,
        narrator = fresh.narrator.ifBlank { old.narrator },
        description = fresh.description ?: old.description,
        language = fresh.language ?: old.language,
        chapters = if (keepOldTimeline) old.chapters.map {
            it.copy(legacyIndex = it.legacyIndex ?: it.index.takeIf { _ -> old.source == AudiobookSource.LIBRIVOX })
        } else found,
        totalDurationMs = if (keepOldTimeline) old.totalDurationMs else fresh.totalDurationMs,
    )
}
