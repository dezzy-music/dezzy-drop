// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.ui.screens.settings.region

import dagger.hilt.android.lifecycle.HiltViewModel
import com.mochyy.mochymusic.video.data.local.CONTENT_LANGUAGE_FOLLOW_APP
import com.mochyy.mochymusic.video.data.local.PlayerPreferences
import com.mochyy.mochymusic.video.data.translation.TranslationServer
import com.mochyy.mochymusic.video.data.translation.TranslationServerType
import com.mochyy.mochymusic.video.data.translation.TranslationSettings
import com.mochyy.mochymusic.video.innertube.models.YouTubeContentLanguages
import com.mochyy.mochymusic.video.ui.screens.settings.SettingsViewModel
import java.util.Locale
import javax.inject.Inject

/** A language as a picker lists it: its own name first, then its name in the UI language. */
data class LanguageOption(
    val tag: String,
    val nativeName: String,
    val localizedName: String?,
)

@HiltViewModel
class LanguageRegionViewModel
    @Inject
    constructor(
        private val preferences: PlayerPreferences,
    ) : SettingsViewModel() {
        val contentLanguage = preferences.contentLanguage.asState(CONTENT_LANGUAGE_FOLLOW_APP)
        val contentCountry = preferences.trendingRegion.asState(DEFAULT_COUNTRY)
        val originalTitles = preferences.originalTitles.asState(false)
        val translation = preferences.translationSettings.asState(TranslationSettings())

        /** The languages YouTube localizes content into, i.e. every value its `hl` accepts. */
        val contentLanguages: List<LanguageOption> by lazy {
            val displayLocale = Locale.getDefault()
            YouTubeContentLanguages
                .map { tag ->
                    val locale = Locale.forLanguageTag(tag)
                    val native = locale.getDisplayName(locale)
                    LanguageOption(
                        tag = tag,
                        nativeName = native,
                        localizedName = locale.getDisplayName(displayLocale).takeIf { it != native },
                    )
                }.sortedBy { it.nativeName.lowercase(displayLocale) }
        }

        fun setContentLanguage(tag: String) = write { preferences.setContentLanguage(tag) }

        fun setContentCountry(code: String) = write { preferences.setTrendingRegion(code) }

        fun setOriginalTitles(enabled: Boolean) = write { preferences.setOriginalTitles(enabled) }

        fun setTranslateWithServer(useServer: Boolean) = write { preferences.setTranslationUseServer(useServer) }

        /** Saves the server and switches Translate to it; an address Flow won't send text to is refused. */
        fun saveTranslationServer(
            type: TranslationServerType,
            url: String,
            apiKey: String,
            onResult: (Boolean) -> Unit,
        ) {
            val normalized = TranslationServer.normalizeUrl(url) ?: return onResult(false)
            write { preferences.setTranslationServer(type, normalized, apiKey.takeIf { type == TranslationServerType.LIBRETRANSLATE }) }
            onResult(true)
        }

        fun setTranslationTarget(tag: String) = write { preferences.setTranslationTarget(tag) }

        private companion object {
            const val DEFAULT_COUNTRY = "US"
        }
    }
