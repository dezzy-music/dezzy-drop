package com.mochyy.mochymusic.audiobook

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test

class ArchiveLiveMetadataTest {
    private fun fixture(name: String): String =
        requireNotNull(javaClass.getResourceAsStream("/audiobooks/$name"))
            .bufferedReader(Charsets.UTF_8).use { it.readText() }

    @Test
    fun quijoteUsesOne64KbpsVersionPerChapterInReadingOrder() {
        val id = "don_quijote_vol1_0706_librivox"
        val metadata = Json.parseToJsonElement(fixture("quijote-archive-live.json")).jsonObject
        val reversed = metadata.getValue("files").jsonArray.reversed()
        val book = readArchiveMetadata(JsonObject(metadata + ("files" to JsonArray(reversed))).toString(), id)
        assertEquals("Don Quijote, Volume 1", book.title)
        assertEquals("spa", book.language)
        assertEquals("https://archive.org/services/img/$id", book.coverUrl)
        assertEquals(listOf(0, 1, 2), book.chapters.map { it.index })
        assertEquals(
            listOf(
                "quijote_vol1_01_cervantes_64kb.mp3",
                "quijote_vol1_02_cervantes_64kb.mp3",
                "quijote_vol1_03_cervantes_64kb.mp3",
            ).map { "https://archive.org/download/$id/$it" },
            book.chapters.map { it.audioUrl },
        )
        assertEquals(listOf(420_000L, 1_670_000L, 2_621_000L), book.chapters.map { it.durationMs })
    }

    @Test
    fun singleChapterUsesVbrWhenThe64KbpsVariantDoesNotExist() {
        val id = "EmilyDickinsonRhapsodyRosemaryOrlando"
        val book = readArchiveMetadata(fixture("dickinson-archive-live.json"), id)
        val chapter = book.chapters.single()
        assertEquals("https://archive.org/download/$id/EmilyDickinsonRhapsody_RosemaryOrlando.mp3", chapter.audioUrl)
        assertEquals(0, chapter.index)
        assertEquals(929_880L, chapter.durationMs)
    }

    @Test
    fun usesOggWhenItIsTheOnlyAvailableVariant() {
        val id = "EmilyDickinsonRhapsodyRosemaryOrlando"
        val metadata = Json.parseToJsonElement(fixture("dickinson-archive-live.json")).jsonObject
        val ogg = metadata.getValue("files").jsonArray.filter {
            it.jsonObject.getValue("format").jsonPrimitive.content == "Ogg Vorbis"
        }
        val book = readArchiveMetadata(JsonObject(metadata + ("files" to JsonArray(ogg))).toString(), id)
        assertEquals("https://archive.org/download/$id/EmilyDickinsonRhapsody_RosemaryOrlando.ogg",
            book.chapters.single().audioUrl)
    }
}
