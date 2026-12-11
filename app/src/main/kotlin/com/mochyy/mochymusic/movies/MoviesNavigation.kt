package com.mochyy.mochymusic.movies

import android.content.Context
import android.content.Intent
import com.lagradost.cloudstream3.MainActivity as CloudStreamActivity

internal fun openMovies(context: Context) {
    context.startActivity(Intent(context, CloudStreamActivity::class.java))
}
