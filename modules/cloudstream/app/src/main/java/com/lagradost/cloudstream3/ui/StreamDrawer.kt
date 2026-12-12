package com.lagradost.cloudstream3.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.net.Uri
import android.content.res.ColorStateList
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavController
import androidx.navigation.ui.NavigationUI
import com.lagradost.cloudstream3.APIHolder
import com.lagradost.cloudstream3.MainActivity
import com.lagradost.cloudstream3.R
import com.lagradost.cloudstream3.databinding.ActivityMainBinding
import com.lagradost.cloudstream3.plugins.PluginManager
import com.lagradost.cloudstream3.ui.home.HomeViewModel
import com.lagradost.cloudstream3.ui.account.AccountHelper.showAccountSelectLinear
import com.lagradost.cloudstream3.utils.ImageLoader.loadImage
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal class StreamDrawer(
    private val activity: MainActivity,
    private val binding: ActivityMainBinding,
    private val nav: NavController,
) {
    private val root = binding.homeRoot
    private val contentPane = binding.navView.parent as View
    private val header = LinearLayout(activity)
    private val search = ImageView(activity)
    private val avatar = ImageView(activity)
    private val layer = FrameLayout(activity)
    private val scrim = View(activity)
    private val panel = FrameLayout(activity)
    private val backdrop = ImageView(activity)
    private val tint = View(activity)
    private val items = LinearLayout(activity)
    private val back = object : OnBackPressedCallback(true) {
        override fun handleOnBackPressed() = close()
    }
    private val foregroundColor get() = StreamSkin.foreground(activity)
    private val selectedFill get() = StreamSkin.pillBg(activity)
    private val label get() = activity.getString(R.string.cloudstream_dezzy_name)

    init {
        header.orientation = LinearLayout.HORIZONTAL
        header.gravity = Gravity.CENTER_VERTICAL
        val menuButton = TextView(activity).apply {
            text = "\u2630"
            textSize = 23f
            gravity = Gravity.CENTER
            contentDescription = activity.getString(R.string.dezzy_stream_menu)
            background = ripple()
            setOnClickListener { open() }
        }
        header.addView(menuButton, LinearLayout.LayoutParams(dp(52), dp(52)))
        header.addView(brand(), LinearLayout.LayoutParams(0, dp(52), 1f))
        search.apply {
            setImageResource(R.drawable.search_icon)
            contentDescription = activity.getString(R.string.search_hint)
            scaleType = ImageView.ScaleType.CENTER
            background = ripple()
            setOnClickListener {
                if (nav.currentDestination?.id != R.id.navigation_search) {
                    binding.navView.menu.findItem(R.id.navigation_search)?.let { item ->
                        NavigationUI.onNavDestinationSelected(item, nav)
                    }
                }
            }
        }
        header.addView(search, LinearLayout.LayoutParams(dp(48), dp(52)))
        val profileButton = FrameLayout(activity).apply {
            contentDescription = activity.getString(R.string.account)
            background = ripple()
            setOnClickListener { activity.showAccountSelectLinear() }
            avatar.scaleType = ImageView.ScaleType.CENTER_CROP
            avatar.background = GradientDrawable().apply { shape = GradientDrawable.OVAL }
            avatar.clipToOutline = true
            addView(avatar, FrameLayout.LayoutParams(dp(30), dp(30), Gravity.CENTER))
        }
        header.addView(profileButton, LinearLayout.LayoutParams(dp(48), dp(52)))
        activity.lifecycleScope.launch {
            activity.repeatOnLifecycle(Lifecycle.State.STARTED) {
                showProfile(StreamSkin.profile?.invoke(activity))
                StreamSkin.profileUpdates?.invoke(activity)?.collect(::showProfile)
            }
        }
        root.addView(header, FrameLayout.LayoutParams(-1, dp(52), Gravity.TOP))

        scrim.setBackgroundColor(0x52000000)
        scrim.setOnClickListener { close() }
        layer.addView(scrim, FrameLayout.LayoutParams(-1, -1))
        panel.isClickable = true
        layer.addView(panel, FrameLayout.LayoutParams(dp(296), -1, Gravity.START))
        panel.clipToOutline = true
        panel.addView(backdrop, FrameLayout.LayoutParams(-1, -1))
        backdrop.scaleType = ImageView.ScaleType.FIT_XY
        panel.addView(tint, FrameLayout.LayoutParams(-1, -1))
        items.orientation = LinearLayout.VERTICAL
        val scroll = ScrollView(activity).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            addView(items, ViewGroup.LayoutParams(-1, -2))
        }
        panel.addView(scroll, FrameLayout.LayoutParams(-1, -1))
        layer.isVisible = false
        root.addView(layer, FrameLayout.LayoutParams(-1, -1))
        ViewCompat.setOnApplyWindowInsetsListener(header) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            header.setPadding(bars.left, bars.top, bars.right, 0)
            header.layoutParams.height = bars.top + dp(52)
            header.requestLayout()
            items.setPadding(dp(14), bars.top + dp(12), dp(14), bars.bottom + dp(16))
            insets
        }
        header.isVisible = false
        ViewCompat.requestApplyInsets(header)
        refreshColors()
    }

    fun setVisible(visible: Boolean) {
        if (!visible) close()
        header.isVisible = visible
        val params = contentPane.layoutParams as? FrameLayout.LayoutParams ?: return
        val wanted = if (visible) dp(52) else 0
        if (params.topMargin != wanted) {
            params.topMargin = wanted
            contentPane.layoutParams = params
        }
        if (visible) ViewCompat.requestApplyInsets(header)
    }

    fun refreshColors() {
        (header.getChildAt(0) as TextView).setTextColor(foregroundColor)
        search.setColorFilter(foregroundColor)
        val headerBrand = header.getChildAt(1) as LinearLayout
        (headerBrand.getChildAt(0) as ImageView).setColorFilter(foregroundColor)
        val radii = if (root.layoutDirection == View.LAYOUT_DIRECTION_RTL) {
            floatArrayOf(dp(30).toFloat(), dp(30).toFloat(), 0f, 0f, 0f, 0f, dp(30).toFloat(), dp(30).toFloat())
        } else {
            floatArrayOf(0f, 0f, dp(30).toFloat(), dp(30).toFloat(), dp(30).toFloat(), dp(30).toFloat(), 0f, 0f)
        }
        panel.background = GradientDrawable().apply {
            setColor(0x01000000)
            cornerRadii = radii
        }
        tint.setBackgroundColor(StreamSkin.glass(activity))
        if (layer.isVisible) populate()
    }

    private fun showProfile(profile: StreamSkin.Profile?) {
        val uri = profile?.image?.takeIf(String::isNotBlank)?.let(Uri::parse)
        if (uri == null) avatar.loadImage(R.drawable.cloudstream_dezzy_mark)
        else avatar.loadImage(uri)
    }

    private fun open() {
        if (layer.isVisible || root.width == 0 || root.height == 0) return
        val w = minOf(dp(296), (root.width - dp(40)).coerceAtLeast(dp(100)))
        panel.layoutParams.width = w
        // Downsample just the covered area. Filtering the small snapshot makes the
        // surface readable without changing the live screen or blurring its text.
        val bitmap = Bitmap.createBitmap(maxOf(1, w / 14), maxOf(1, root.height / 14), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.scale(bitmap.width.toFloat() / w, bitmap.height.toFloat() / root.height)
        if (root.layoutDirection == View.LAYOUT_DIRECTION_RTL) canvas.translate((w - root.width).toFloat(), 0f)
        if (runCatching { root.draw(canvas) }.isSuccess) backdrop.setImageBitmap(bitmap)
        else bitmap.recycle()
        populate()
        layer.isVisible = true
        activity.onBackPressedDispatcher.addCallback(activity, back)
        scrim.alpha = 0f
        panel.translationX = if (root.layoutDirection == View.LAYOUT_DIRECTION_RTL) w.toFloat() else -w.toFloat()
        scrim.animate().alpha(1f).setDuration(220).start()
        panel.animate().translationX(0f).setDuration(260).start()
        items.getChildAt(1)?.requestFocus()
    }

    private fun close() {
        if (!layer.isVisible) return
        back.remove()
        scrim.animate().cancel()
        panel.animate().cancel()
        layer.isVisible = false
        backdrop.setImageDrawable(null)
    }

    private fun populate() {
        items.removeAllViews()
        items.addView(brand(), LinearLayout.LayoutParams(-1, dp(52)))
        val menu = binding.navView.menu
        for (index in 0 until menu.size()) {
            val item = menu.getItem(index)
            val selected = nav.currentDestination?.id == item.itemId || item.isChecked
            items.addView(row(item.title ?: "", item.icon, selected) {
                NavigationUI.onNavDestinationSelected(item, nav)
                close()
            })
        }

        items.addView(TextView(activity).apply {
            text = activity.getString(R.string.dezzy_stream_drawer_extensions)
            textSize = 12f
            setTextColor(foregroundColor)
            alpha = 0.72f
            gravity = Gravity.CENTER_VERTICAL or Gravity.START
            setPadding(dp(12), dp(12), 0, 0)
            background = ripple()
            setOnClickListener {
                nav.navigate(R.id.navigation_settings_extensions)
                close()
            }
        }, LinearLayout.LayoutParams(-1, dp(40)))
        val sources = APIHolder.apis.filter { it.sourcePlugin != null }.distinctBy { it.name }
        for (source in sources.sortedBy { it.name }) {
            items.addView(row(source.name, dot(true)) {
                ViewModelProvider(activity)[HomeViewModel::class.java].loadAndCancel(source.name, fromUI = true)
                menu.findItem(R.id.navigation_home)?.let { NavigationUI.onNavDestinationSelected(it, nav) }
                close()
            })
        }
        val loadedPaths = sources.mapNotNull { it.sourcePlugin }.toSet()
        (PluginManager.getPluginsLocal().asList() + PluginManager.getPluginsOnline().asList())
            .filter { it.filePath !in loadedPaths }
            .distinctBy { it.internalName }
            .sortedBy { it.internalName }
            .forEach { plugin -> items.addView(row(plugin.internalName, dot(false))) }
    }

    private fun brand() = LinearLayout(activity).apply {
        gravity = Gravity.CENTER_VERTICAL
        addView(ImageView(activity).apply {
            contentDescription = label
            setImageResource(R.drawable.cloudstream_dezzy_mark)
            setColorFilter(foregroundColor)
            var markJob: Job? = null
            addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(view: View) {
                    val marks = StreamSkin.appearance?.invoke(activity)?.mark ?: return
                    markJob = activity.lifecycleScope.launch {
                        marks.collect { icon ->
                            if (icon == null) setImageResource(R.drawable.cloudstream_dezzy_mark)
                            else setImageDrawable(icon)
                        }
                    }
                }

                override fun onViewDetachedFromWindow(view: View) {
                    markJob?.cancel()
                    markJob = null
                }
            })
        }, LinearLayout.LayoutParams(dp(30), dp(30)))
    }

    private fun row(
        label: CharSequence,
        icon: android.graphics.drawable.Drawable?,
        selected: Boolean = false,
        action: (() -> Unit)? = null,
    ) = LinearLayout(activity).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(12), 0, dp(12), 0)
        layoutParams = LinearLayout.LayoutParams(-1, dp(49))
        val fg = if (!selected) foregroundColor else StreamSkin.pillText(activity)
        if (selected) background = pill(selectedFill)
        else if (action != null) background = ripple()
        addView(ImageView(activity).apply {
            setImageDrawable(icon?.constantState?.newDrawable()?.mutate() ?: icon)
            if (icon !is GradientDrawable) setColorFilter(fg)
            if (icon is GradientDrawable) setPadding(dp(7), dp(7), dp(7), dp(7))
        }, LinearLayout.LayoutParams(dp(22), dp(22)))
        addView(TextView(activity).apply {
            text = label
            textSize = 15f
            setTextColor(fg)
            setTypeface(typeface, Typeface.BOLD)
            setPadding(dp(12), 0, 0, 0)
        })
        if (action != null) setOnClickListener { action() }
    }

    private fun dot(active: Boolean) = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(if (active) 0xFF31CF86.toInt() else 0xFF818181.toInt())
    }

    private fun ripple() = RippleDrawable(ColorStateList.valueOf(0x33808080), null, pill(Color.WHITE))
    private fun pill(color: Int) = GradientDrawable().apply { setColor(color); cornerRadius = dp(32).toFloat() }
    private fun dp(value: Int) = (activity.resources.displayMetrics.density * value).roundToInt()
}
