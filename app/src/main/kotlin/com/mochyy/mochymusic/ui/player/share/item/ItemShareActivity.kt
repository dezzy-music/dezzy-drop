// ItemShareActivity.kt: the share card for screens that live outside MainActivity (a TV channel, a film); see-through, closes with the share

package com.mochyy.mochymusic.ui.player.share.item

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import com.mochyy.mochymusic.constants.LightCardBorderKey
import com.mochyy.mochymusic.constants.LightWarmPaperKey
import com.mochyy.mochymusic.constants.PureBlackKey
import com.mochyy.mochymusic.ui.component.TopToastHost
import com.mochyy.mochymusic.ui.theme.MochyTheme
import com.mochyy.mochymusic.ui.theme.rememberUseDarkTheme
import com.mochyy.mochymusic.utils.rememberPreference

/** Same process as the app, so the item is handed over through [ItemShare]; with none there, it just closes. */
class ItemShareActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(com.mochyy.mochymusic.i18n.AppLanguage.wrapActivityContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (ItemShare.item == null) return finish()
        setContent {
            val useDarkTheme = rememberUseDarkTheme()
            val warmPaper by rememberPreference(LightWarmPaperKey, defaultValue = true)
            val cardBorder by rememberPreference(LightCardBorderKey, defaultValue = true)
            val pureBlackEnabled by rememberPreference(PureBlackKey, defaultValue = false)
            MochyTheme(
                darkTheme = useDarkTheme,
                pureBlack = pureBlackEnabled && useDarkTheme,
                warmPaper = warmPaper,
                cardBorder = cardBorder,
            ) {
                // closes once the share was closed (or the process was rebuilt and nothing is left to show)
                val item = ItemShare.item
                LaunchedEffect(item) { if (item == null) finish() }
                ItemShareHost()
                TopToastHost()
            }
        }
    }

    companion object {
        /** Shows the share card over the current screen. */
        fun open(context: Context, item: ShareItem) {
            ItemShare.open(item)
            context.startActivity(Intent(context, ItemShareActivity::class.java))
        }
    }
}
