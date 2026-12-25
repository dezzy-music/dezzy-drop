package com.mochyy.mochymusic.cast

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

internal suspend fun reloadFilmOn(
    playerDispatcher: CoroutineDispatcher,
    start: () -> Boolean,
    onFailure: (Exception?) -> Unit,
) = withContext(playerDispatcher) {
    val started = try {
        start()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        onFailure(e)
        return@withContext
    }
    if (!started) onFailure(null)
}
