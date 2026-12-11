package com.mochyy.mochymusic.audiobook

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.Locale
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
private data class CatalogCacheEntry(
    val fetchedAtMs: Long,
    val books: List<Audiobook>,
)

@Singleton
class AudiobookRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val client: LibriVoxAndGutenbergClient,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = false
        encodeDefaults = true
    }

    private val cacheTtlMs = 24L * 60L * 60L * 1000L

    private val rootDir: File by lazy { File(context.filesDir, "audiobooks").apply { mkdirs() } }
    private val libraryFile: File by lazy { File(rootDir, "library.json") }
    private val progressFile: File by lazy { File(rootDir, "progress.json") }
    private val prefsFile: File by lazy { File(rootDir, "prefs.json") }

    private val _userShelf = MutableStateFlow<List<Audiobook>>(emptyList())
    val userShelf: StateFlow<List<Audiobook>> = _userShelf.asStateFlow()

    private val _librivoxCatalog = MutableStateFlow<List<Audiobook>>(emptyList())
    val librivoxCatalog: StateFlow<List<Audiobook>> = _librivoxCatalog.asStateFlow()

    private val _englishCatalog = MutableStateFlow<List<Audiobook>>(emptyList())
    val englishCatalog: StateFlow<List<Audiobook>> = _englishCatalog.asStateFlow()

    private val _isLoadingCatalog = MutableStateFlow(false)
    val isLoadingCatalog: StateFlow<Boolean> = _isLoadingCatalog.asStateFlow()

    private val _catalogError = MutableStateFlow<String?>(null)
    val catalogError: StateFlow<String?> = _catalogError.asStateFlow()

    private val _progressMap = MutableStateFlow<Map<String, AudiobookProgress>>(emptyMap())
    val progressMap: StateFlow<Map<String, AudiobookProgress>> = _progressMap.asStateFlow()

    private val _prefs = MutableStateFlow(AudiobookPrefs())
    val prefs: StateFlow<AudiobookPrefs> = _prefs.asStateFlow()

    private val _sleepTimer = MutableStateFlow<SleepTimerMode?>(null)
    val sleepTimer: StateFlow<SleepTimerMode?> = _sleepTimer.asStateFlow()

    init {
        scope.launch {
            loadFromDisk()
            refreshCatalog()
        }
    }

    private fun loadFromDisk() {
        runCatching {
            if (libraryFile.exists()) {
                _userShelf.value = json.decodeFromString<List<Audiobook>>(libraryFile.readText())
            }
        }
        runCatching {
            if (progressFile.exists()) {
                _progressMap.value = json.decodeFromString<Map<String, AudiobookProgress>>(progressFile.readText())
            }
        }
        runCatching {
            if (prefsFile.exists()) {
                _prefs.value = json.decodeFromString<AudiobookPrefs>(prefsFile.readText())
            }
        }
        val lang = Locale.getDefault().language
        loadCatalogCache(lang)?.let { _librivoxCatalog.value = it.books }
        if (lang != "en") {
            loadCatalogCache("en")?.let { _englishCatalog.value = it.books }
        }
    }

    private fun catalogCacheFile(lang: String): File = File(rootDir, "catalog_cache_${lang.lowercase()}.json")

    private fun loadCatalogCache(lang: String): CatalogCacheEntry? = runCatching {
        val f = catalogCacheFile(lang)
        if (!f.exists()) return null
        json.decodeFromString<CatalogCacheEntry>(f.readText())
    }.getOrNull()

    private fun saveCatalogCache(lang: String, books: List<Audiobook>) {
        runCatching {
            val entry = CatalogCacheEntry(fetchedAtMs = System.currentTimeMillis(), books = books)
            catalogCacheFile(lang).writeText(json.encodeToString(entry))
        }
    }

    private fun persistShelf() {
        runCatching { libraryFile.writeText(json.encodeToString(_userShelf.value)) }
    }

    private fun persistProgress() {
        runCatching { progressFile.writeText(json.encodeToString(_progressMap.value)) }
    }

    private fun persistPrefs() {
        runCatching { prefsFile.writeText(json.encodeToString(_prefs.value)) }
    }

    fun setSelectedTab(index: Int) {
        _prefs.update { it.copy(selectedTabIndex = index) }
        scope.launch { persistPrefs() }
    }

    fun setReadingLightMode(mode: ReadingLightMode) {
        _prefs.update { it.copy(readingLightMode = mode) }
        scope.launch { persistPrefs() }
    }

    fun setSleepTimer(mode: SleepTimerMode?) {
        _sleepTimer.value = mode
    }

    suspend fun refreshCatalog(query: String? = null, force: Boolean = false) {
        val lang = Locale.getDefault().language
        val now = System.currentTimeMillis()
        if (query.isNullOrBlank() && !force) {
            val cachedMain = loadCatalogCache(lang)
            val mainFresh = cachedMain != null && (now - cachedMain.fetchedAtMs) < cacheTtlMs && cachedMain.books.isNotEmpty()
            val cachedEn = if (lang != "en") loadCatalogCache("en") else null
            val enFresh = lang == "en" || (cachedEn != null && (now - cachedEn.fetchedAtMs) < cacheTtlMs && cachedEn.books.isNotEmpty())
            if (mainFresh && enFresh) {
                _librivoxCatalog.value = cachedMain!!.books
                if (cachedEn != null) _englishCatalog.value = cachedEn.books
                return
            }
        }

        _isLoadingCatalog.value = true
        _catalogError.value = null
        val res = client.fetchCatalog(query = query, languageCode = lang)
        res.onSuccess { books ->
            _librivoxCatalog.value = books
            if (query.isNullOrBlank() && books.isNotEmpty()) {
                saveCatalogCache(lang, books)
            }
        }.onFailure { err ->
            if (_librivoxCatalog.value.isEmpty()) {
                _catalogError.value = err.message ?: "Network error"
            }
        }

        if (query.isNullOrBlank() && lang != "en") {
            client.fetchCatalog(query = null, languageCode = "en").onSuccess { enBooks ->
                _englishCatalog.value = enBooks
                if (enBooks.isNotEmpty()) saveCatalogCache("en", enBooks)
            }
        }
        _isLoadingCatalog.value = false
    }

    fun findBook(bookId: String): Audiobook? {
        return _userShelf.value.firstOrNull { it.id == bookId }
            ?: _librivoxCatalog.value.firstOrNull { it.id == bookId }
            ?: _englishCatalog.value.firstOrNull { it.id == bookId }
    }

    fun addToShelf(book: Audiobook) {
        _userShelf.update { list ->
            val existing = list.indexOfFirst { it.id == book.id }
            if (existing >= 0) {
                list.toMutableList().apply { set(existing, book) }
            } else {
                listOf(book) + list
            }
        }
        scope.launch { persistShelf() }
    }

    /**
     * Ensures a catalog book has its full chapter list from LibriVox/IA and, if available,
     * attaches Project Gutenberg text (approximate sync).
     */
    suspend fun ensureBookDetailsAndText(bookId: String): Audiobook? {
        val current = findBook(bookId) ?: return null
        if (current.source != AudiobookSource.LIBRIVOX) return current

        val detailed = if (current.chapters.isEmpty()) {
            client.fetchBookDetails(current)
        } else {
            current
        }
        val enriched = if (detailed.syncType == SyncType.AUDIO_ONLY && detailed.chapters.isNotEmpty()) {
            client.tryAttachGutenbergText(detailed)
        } else {
            detailed
        }

        if (_userShelf.value.any { it.id == bookId }) {
            addToShelf(enriched)
        } else {
            _librivoxCatalog.update { list -> list.map { if (it.id == bookId) enriched else it } }
            _englishCatalog.update { list -> list.map { if (it.id == bookId) enriched else it } }
        }
        return enriched
    }

    fun saveProgress(
        bookId: String,
        chapterIndex: Int,
        positionMs: Long,
        speed: Float? = null,
    ) {
        val prev = _progressMap.value[bookId]
        val updated = (prev ?: AudiobookProgress(bookId = bookId)).copy(
            chapterIndex = chapterIndex.coerceAtLeast(0),
            positionMs = positionMs.coerceAtLeast(0L),
            speed = speed ?: prev?.speed ?: 1.0f,
            updatedAtMs = System.currentTimeMillis(),
        )
        _progressMap.update { it + (bookId to updated) }
        scope.launch { persistProgress() }

        if (_userShelf.value.none { it.id == bookId }) {
            findBook(bookId)?.let { addToShelf(it) }
        }
    }

    fun markApproxBannerShown(bookId: String) {
        val prev = _progressMap.value[bookId] ?: AudiobookProgress(bookId = bookId)
        if (prev.approxBannerShown) return
        _progressMap.update { it + (bookId to prev.copy(approxBannerShown = true)) }
        scope.launch { persistProgress() }
    }

    fun reanchorSentence(
        bookId: String,
        chapterIndex: Int,
        sentenceIndex: Int,
        positionMs: Long,
    ) {
        val book = findBook(bookId) ?: return
        val chapter = book.chapters.getOrNull(chapterIndex) ?: return
        if (book.syncType != SyncType.APPROXIMATE_GUTENBERG || chapter.sentences.isEmpty()) return

        val raw = chapter.sentences.map { it.text to it.paragraphIndex }
        val duration = chapter.durationMs.coerceAtLeast(positionMs + 10_000L)
        val reanchored = AudiobookSyncEngine.distributeApproximateTimings(
            rawSentences = raw,
            chapterDurationMs = duration,
            anchorSentenceIndex = sentenceIndex,
            anchorPositionMs = positionMs,
        )
        val updatedChapters = book.chapters.toMutableList().apply {
            set(chapterIndex, chapter.copy(sentences = reanchored))
        }
        val updatedBook = book.copy(chapters = updatedChapters)
        addToShelf(updatedBook)

        val prev = _progressMap.value[bookId] ?: AudiobookProgress(bookId = bookId)
        _progressMap.update {
            it + (bookId to prev.copy(
                anchorSentenceIndex = sentenceIndex,
                anchorPositionMs = positionMs,
            ))
        }
        scope.launch { persistProgress() }
    }

    suspend fun importLocalUris(uris: List<Uri>): Result<Audiobook> = withContext(Dispatchers.IO) {
        runCatching {
            if (uris.isEmpty()) error("No files selected")
            if (uris.size == 1) {
                val uri = uris.first()
                val fileName = queryFileName(uri) ?: "audiobook_${System.currentTimeMillis()}"
                val ext = fileName.substringAfterLast('.', "").lowercase()
                val bookId = "local_${UUID.randomUUID().toString().take(8)}"
                val importDir = File(rootDir, "imported/$bookId").apply { mkdirs() }
                val destFile = File(importDir, fileName)

                context.contentResolver.openInputStream(uri)?.use { input ->
                    destFile.outputStream().use { out -> input.copyTo(out) }
                } ?: error("Cannot read selected file")

                val book = if (ext == "epub") {
                    val mediaDir = File(rootDir, "media/$bookId")
                    EpubSmilParser.parseEpubFile(
                        epubFile = destFile,
                        bookId = bookId,
                        bookMediaDir = mediaDir,
                        fallbackTitle = fileName.substringBeforeLast('.'),
                    )
                } else {
                    parseLocalAudioFiles(listOf(destFile), bookId, fileName.substringBeforeLast('.'))
                }
                addToShelf(book)
                book
            } else {
                // Multiple audio files imported together as chapters
                val bookId = "local_${UUID.randomUUID().toString().take(8)}"
                val importDir = File(rootDir, "imported/$bookId").apply { mkdirs() }
                val files = uris.mapIndexed { idx, uri ->
                    val name = queryFileName(uri) ?: "chapter_${idx + 1}.mp3"
                    val dest = File(importDir, "${idx.toString().padStart(3, '0')}_$name")
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        dest.outputStream().use { out -> input.copyTo(out) }
                    } ?: error("Cannot read $name")
                    dest
                }
                val fallback = files.first().nameWithoutExtension.substringAfter('_')
                val book = parseLocalAudioFiles(files, bookId, fallback)
                addToShelf(book)
                book
            }
        }
    }

    private fun parseLocalAudioFiles(files: List<File>, bookId: String, fallbackTitle: String): Audiobook {
        var bookTitle = fallbackTitle
        var bookAuthor = "Unknown"
        var coverPath: String? = null
        val chapters = mutableListOf<AudiobookChapter>()

        files.forEachIndexed { idx, file ->
            val retriever = MediaMetadataRetriever()
            var chTitle = file.nameWithoutExtension
            var durationMs = 0L

            runCatching {
                retriever.setDataSource(file.absolutePath)
                val metaTitle = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.takeIf { it.isNotBlank() }
                val metaAlbum = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)?.takeIf { it.isNotBlank() }
                val metaArtist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)?.takeIf { it.isNotBlank() }
                if (idx == 0) {
                    bookTitle = metaAlbum ?: metaTitle ?: fallbackTitle
                    if (metaArtist != null) bookAuthor = metaArtist
                }
                if (metaTitle != null) chTitle = metaTitle
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.let {
                    durationMs = it
                }
                if (coverPath == null) {
                    retriever.embeddedPicture?.let { bytes ->
                        val outCover = File(file.parentFile, "cover.jpg")
                        outCover.writeBytes(bytes)
                        coverPath = outCover.toURI().toString()
                    }
                }
            }
            runCatching { retriever.release() }

            chapters.add(
                AudiobookChapter(
                    id = "${bookId}_ch_$idx",
                    index = idx,
                    title = chTitle,
                    audioUrl = file.toURI().toString(),
                    durationMs = durationMs,
                )
            )
        }

        return Audiobook(
            id = bookId,
            title = bookTitle,
            author = bookAuthor,
            narrator = bookAuthor,
            coverUrl = coverPath,
            chapters = chapters,
            syncType = SyncType.AUDIO_ONLY,
            totalDurationMs = chapters.sumOf { it.durationMs },
            totalPages = 0,
            source = AudiobookSource.LOCAL_AUDIO,
            localPath = files.firstOrNull()?.absolutePath,
        )
    }

    private fun queryFileName(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull()
    }

    fun progressFraction(book: Audiobook): Float? {
        val prog = _progressMap.value[book.id] ?: return null
        if (book.chapters.isEmpty()) return null
        val totalMs = book.totalDurationMs.takeIf { it > 0L }
            ?: book.chapters.sumOf { it.durationMs }.takeIf { it > 0L }
            ?: return (prog.chapterIndex.toFloat() / book.chapters.size.toFloat()).coerceIn(0.02f, 1f)
        val completedBefore = book.chapters.take(prog.chapterIndex).sumOf { it.durationMs }
        return ((completedBefore + prog.positionMs).toFloat() / totalMs.toFloat()).coerceIn(0.02f, 1f)
    }
}
