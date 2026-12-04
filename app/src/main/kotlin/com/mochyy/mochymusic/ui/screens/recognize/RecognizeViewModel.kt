// RecognizeViewModel.kt

package com.mochyy.mochymusic.ui.screens.recognize

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.db.entities.RecognitionHistory
import com.mochyy.mochymusic.recognition.RecognitionController
import com.mochyy.mochymusic.recognition.RecognizeUi
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

// the recognize screens' link to the one shared controller and the history table
@HiltViewModel
class RecognizeViewModel @Inject constructor(
    private val controller: RecognitionController,
    private val database: MusicDatabase,
) : ViewModel() {
    val state: StateFlow<RecognizeUi> = controller.state

    // the newest ten, for the row on the search page
    val recent: StateFlow<List<RecognitionHistory>> = database.recognitionHistory()
        .map { it.take(RecentCount) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val hasHistory: StateFlow<Boolean> = database.recognitionHistory()
        .map { it.isNotEmpty() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    fun history(query: String): Flow<List<RecognitionHistory>> =
        if (query.isBlank()) database.recognitionHistory() else database.searchRecognitionHistory(query.trim())

    fun item(id: Long): Flow<RecognitionHistory?> = database.recognitionHistoryById(id)

    fun lyricsFor(id: Long): List<String>? = controller.lyricsFor(id)

    fun start() {
        controller.start()
    }

    // leaving the screen stops a listen still going; a finished result is left alone
    fun leave() {
        if (controller.isBusy) controller.cancel()
    }

    fun cancel() = controller.cancel()

    fun dismiss() = controller.dismiss()

    fun setLiked(id: Long, liked: Boolean) {
        viewModelScope.launch(Dispatchers.IO) { database.updateRecognitionHistoryLiked(id, liked) }
    }

    fun delete(id: Long) {
        viewModelScope.launch(Dispatchers.IO) { database.deleteRecognitionHistoryById(id) }
    }

    fun clearAll() {
        viewModelScope.launch(Dispatchers.IO) { database.clearRecognitionHistory() }
    }

    private companion object {
        const val RecentCount = 10
    }
}
