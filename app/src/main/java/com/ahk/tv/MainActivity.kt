package com.ahk.tv

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.pm.ActivityInfo
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Rational
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.bumptech.glide.Glide
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

private data class Channel(
    val name: String, val logo: String, val country: String, val category: String,
    val url: String, val format: String, val resolutions: List<String>,
    val officialSource: String, val lastCheckDate: String
)

@UnstableApi
class MainActivity : Activity() {
    private val bg = Color.rgb(8, 11, 18)
    private val panel = Color.rgb(17, 24, 38)
    private val accent = Color.rgb(22, 214, 197)
    private val muted = Color.rgb(151, 163, 184)
    private val white = Color.WHITE
    private val handler = Handler(Looper.getMainLooper())
    private var player: ExoPlayer? = null
    private lateinit var playerView: PlayerView
    private lateinit var root: LinearLayout
    private lateinit var catalogArea: LinearLayout
    private lateinit var statusText: TextView
    private lateinit var channelTitle: TextView
    private lateinit var qualityButton: TextView
    private lateinit var favoriteButton: TextView
    private var channels: List<Channel> = emptyList()
    private var selected: Channel? = null
    private var searchTerm = ""
    private var retryCount = 0
    private var isFullscreen = false
    private val favorites = mutableSetOf<String>()
    private val catalogUrl = "https://raw.githubusercontent.com/adamhajkhlil/ahk-tv-app/main/channels.json"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = bg
        window.navigationBarColor = bg
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING)
        favorites.addAll(getPreferences(MODE_PRIVATE).getStringSet("favorites", emptySet()) ?: emptySet())
        buildScreen()
        loadCatalog()
    }

    private fun buildScreen() {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg)
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(18), dp(12), dp(18), dp(10))
        }
        val brand = TextView(this).apply {
            text = "AHK TV"
            textSize = 25f
            setTextColor(white)
            typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
        }
        val tagline = TextView(this).apply {
            text = "  LIVE"
            textSize = 10f
            setTextColor(accent)
            typeface = Typeface.DEFAULT_BOLD
        }
        val brandWrap = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(brand)
            addView(tagline)
        }
        header.addView(brandWrap, LinearLayout.LayoutParams(0, dp(42), 1f))
        val search = EditText(this).apply {
            hint = "Search channels"
            setHintTextColor(muted)
            setTextColor(white)
            textSize = 13f
            isSingleLine = true
            background = rounded(panel, 18)
            setPadding(dp(12), 0, dp(12), 0)
            addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    searchTerm = s?.toString()?.trim().orEmpty()
                    renderCatalog()
                }
                override fun afterTextChanged(s: android.text.Editable?) {}
            })
        }
        header.addView(search, LinearLayout.LayoutParams(dp(150), dp(40)))
        root.addView(header)

        playerView = PlayerView(this).apply {
            useController = true
            setShowBuffering(PlayerView.SHOW_BUFFERING_ALWAYS)
            setBackgroundColor(Color.BLACK)
        }
        root.addView(playerView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(218)))

        val info = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(12), dp(18), dp(6))
        }
        channelTitle = TextView(this).apply {
            text = "Choose a live channel"
            textSize = 18f
            setTextColor(white)
            typeface = Typeface.DEFAULT_BOLD
        }
        statusText = TextView(this).apply {
            text = "Loading official free-to-air channels…"
            textSize = 12f
            setTextColor(muted)
            setPadding(0, dp(4), 0, 0)
        }
        info.addView(channelTitle)
        info.addView(statusText)
        root.addView(info)

        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(4), dp(14), dp(8))
        }
        qualityButton = actionText("Quality: Auto") { showQualityOptions() }
        favoriteButton = actionText("☆ Favorite") { toggleFavorite() }
        val pip = actionText("PiP") { enterPip() }
        val fullscreen = actionText("⛶ Full screen") { toggleFullscreen() }
        actions.addView(qualityButton, LinearLayout.LayoutParams(0, dp(42), 1f))
        actions.addView(favoriteButton, LinearLayout.LayoutParams(0, dp(42), 1f))
        actions.addView(pip, LinearLayout.LayoutParams(0, dp(42), .65f))
        actions.addView(fullscreen, LinearLayout.LayoutParams(0, dp(42), 1f))
        root.addView(actions)

        val catalogScroll = ScrollView(this).apply { isFillViewport = true }
        catalogArea = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(6), 0, dp(24))
        }
        catalogScroll.addView(catalogArea)
        root.addView(catalogScroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)

        player = ExoPlayer.Builder(this).build().also { exo ->
            playerView.player = exo
            exo.addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(playbackState: Int) {
                    statusText.text = when (playbackState) {
                        Player.STATE_BUFFERING -> "Buffering live stream…"
                        Player.STATE_READY -> "LIVE  •  ${selected?.country.orEmpty()}  •  ${selected?.format?.uppercase().orEmpty()}"
                        Player.STATE_ENDED -> "Stream ended. Select another channel."
                        else -> if (selected == null) "Select a channel to start watching." else "Connecting…"
                    }
                    if (playbackState == Player.STATE_READY) retryCount = 0
                }

                override fun onPlayerError(error: PlaybackException) {
                    statusText.text = "Stream unavailable. Reconnecting… (${error.errorCodeName})"
                    if (retryCount < 3) {
                        retryCount++
                        val target = selected
                        handler.postDelayed({ if (target != null && selected == target) playChannel(target, false) }, retryCount * 1800L)
                    } else {
                        statusText.text = "Unable to play this stream. Try another channel."
                    }
                }

                override fun onTracksChanged(tracks: androidx.media3.common.Tracks) {
                    updateQualityLabel()
                }
            })
        }
    }

    private fun loadCatalog() {
        statusText.text = "Loading channel list…"
        thread {
            try {
                val connection = (URL(catalogUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 10000
                    readTimeout = 10000
                    requestMethod = "GET"
                }
                val body = connection.inputStream.bufferedReader().use { it.readText() }
                connection.disconnect()
                val json = JSONObject(body)
                val array = json.optJSONArray("channels")
                val parsed = mutableListOf<Channel>()
                if (array != null) for (i in 0 until array.length()) {
                    val item = array.optJSONObject(i) ?: continue
                    val streamUrl = item.optString("url").trim()
                    val source = item.optString("officialSource").trim()
                    if (streamUrl.isBlank() || source.isBlank()) continue
                    val resolutionsJson = item.optJSONArray("resolutions")
                    val resolutions = mutableListOf<String>()
                    if (resolutionsJson != null) for (j in 0 until resolutionsJson.length()) resolutions.add(resolutionsJson.optString(j))
                    parsed.add(Channel(
                        item.optString("name"), item.optString("logo"), item.optString("country"),
                        item.optString("category"), streamUrl, item.optString("format", "hls"),
                        resolutions, source, item.optString("lastCheckDate")
                    ))
                }
                runOnUiThread {
                    channels = parsed
                    statusText.text = if (channels.isEmpty())
                        "No verified live channels have been published yet. The channel list updates remotely."
                    else "${channels.size} verified live channels"
                    renderCatalog()
                    if (selected == null && channels.isNotEmpty()) playChannel(channels.first())
                }
            } catch (_: Exception) {
                runOnUiThread {
                    statusText.text = "Could not refresh channels. Check your connection and retry."
                    renderCatalog()
                }
            }
        }
    }

    private fun renderCatalog() {
        if (!::catalogArea.isInitialized) return
        catalogArea.removeAllViews()
        val visible = channels.filter {
            searchTerm.isBlank() || it.name.contains(searchTerm, true) ||
                it.country.contains(searchTerm, true) || it.category.contains(searchTerm, true)
        }
        if (favorites.isNotEmpty() && searchTerm.isBlank()) {
            val favs = visible.filter { favorites.contains(it.name) }
            if (favs.isNotEmpty()) addChannelRow("YOUR FAVORITES", favs)
        }
        val categories = visible.map { it.category.ifBlank { "Other" } }.distinct().sorted()
        categories.forEach { category ->
            addChannelRow(category.uppercase(), visible.filter { it.category.equals(category, true) })
        }
        if (visible.isEmpty()) {
            val message = if (channels.isEmpty())
                "Your live TV guide is ready. Verified official streams will appear here as they are tested."
            else "No channels match “$searchTerm”."
            val empty = TextView(this).apply {
                text = message
                textSize = 14f
                setTextColor(muted)
                gravity = Gravity.CENTER
                setPadding(dp(28), dp(38), dp(28), dp(38))
            }
            catalogArea.addView(empty)
        }
    }

    private fun addChannelRow(title: String, items: List<Channel>) {
        val heading = TextView(this).apply {
            text = title
            textSize = 13f
            setTextColor(white)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(18), dp(12), dp(18), dp(8))
        }
        catalogArea.addView(heading)
        val strip = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(14), 0, dp(14), dp(4))
        }
        items.forEach { channel ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                background = rounded(panel, 14)
                setPadding(dp(8), dp(8), dp(8), dp(8))
                isClickable = true
                isFocusable = true
                setOnClickListener { playChannel(channel) }
            }
            val logo = ImageView(this).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                contentDescription = "${channel.name} logo"
            }
            if (channel.logo.startsWith("https://")) Glide.with(this@MainActivity).load(channel.logo).centerInside().into(logo)
            card.addView(logo, LinearLayout.LayoutParams(dp(92), dp(48)))
            val name = TextView(this).apply {
                text = channel.name
                textSize = 12f
                setTextColor(white)
                gravity = Gravity.CENTER
                maxLines = 1
            }
            card.addView(name, LinearLayout.LayoutParams(dp(112), dp(28)))
            val country = TextView(this).apply {
                text = channel.country
                textSize = 10f
                setTextColor(muted)
                gravity = Gravity.CENTER
            }
            card.addView(country)
            row.addView(card, LinearLayout.LayoutParams(dp(132), dp(112)).apply { marginEnd = dp(9) })
        }
        strip.addView(row)
        catalogArea.addView(strip)
    }

    private fun playChannel(channel: Channel, resetRetries: Boolean = true) {
        selected = channel
        if (resetRetries) retryCount = 0
        channelTitle.text = channel.name
        favoriteButton.text = if (favorites.contains(channel.name)) "★ Saved" else "☆ Favorite"
        statusText.text = "Connecting to official stream…"
        val mime = when (channel.format.lowercase()) {
            "dash", "mpd" -> androidx.media3.common.MimeTypes.APPLICATION_MPD
            "hls", "m3u8" -> androidx.media3.common.MimeTypes.APPLICATION_M3U8
            else -> null
        }
        val item = MediaItem.Builder().setUri(channel.url).apply { if (mime != null) setMimeType(mime) }.build()
        player?.setMediaItem(item)
        player?.prepare()
        player?.playWhenReady = true
        updateQualityLabel()
    }

    private fun toggleFavorite() {
        val channel = selected ?: return
        if (!favorites.add(channel.name)) favorites.remove(channel.name)
        getPreferences(MODE_PRIVATE).edit().putStringSet("favorites", favorites.toSet()).apply()
        favoriteButton.text = if (favorites.contains(channel.name)) "★ Saved" else "☆ Favorite"
        renderCatalog()
    }

    private fun showQualityOptions() {
        val exo = player ?: return
        val options = linkedMapOf<String, Pair<androidx.media3.common.TrackGroup, Int>>()
        exo.currentTracks.groups.forEach { group ->
            if (group.type == C.TRACK_TYPE_VIDEO) {
                for (i in 0 until group.length) {
                    if (!group.isTrackSupported(i)) continue
                    val height = group.getTrackFormat(i).height
                    if (height > 0) options["$height p"] = group.mediaTrackGroup to i
                }
            }
        }
        val labels = listOf("Auto (recommended)") + options.keys.sortedByDescending { it.substringBefore(" ").toIntOrNull() ?: 0 }
        android.app.AlertDialog.Builder(this).setTitle("Stream quality")
            .setItems(labels.toTypedArray()) { _, which ->
                if (which == 0) {
                    exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon().clearOverridesOfType(C.TRACK_TYPE_VIDEO).build()
                    qualityButton.text = "Quality: Auto"
                } else {
                    val pair = options[labels[which]] ?: return@setItems
                    val override = TrackSelectionOverride(pair.first, listOf(pair.second))
                    exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
                        .clearOverridesOfType(C.TRACK_TYPE_VIDEO).addOverride(override).build()
                    qualityButton.text = "Quality: ${labels[which]}"
                }
            }.show()
    }

    private fun updateQualityLabel() {
        if (!::qualityButton.isInitialized) return
        val hasOverride = player?.trackSelectionParameters?.overrides?.isNotEmpty() == true
        if (!hasOverride) qualityButton.text = "Quality: Auto"
    }

    private fun enterPip() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                enterPictureInPictureMode(PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).build())
            } catch (_: Exception) {
                statusText.text = "Picture-in-picture is not available on this device."
            }
        } else statusText.text = "Picture-in-picture requires Android 8.0 or later."
    }

    private fun toggleFullscreen() {
        isFullscreen = !isFullscreen
        if (isFullscreen) {
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            root.getChildAt(0).visibility = View.GONE
            root.getChildAt(2).visibility = View.GONE
            root.getChildAt(3).visibility = View.GONE
            root.getChildAt(4).visibility = View.GONE
            (playerView.layoutParams as LinearLayout.LayoutParams).height = ViewGroup.LayoutParams.MATCH_PARENT
        } else {
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_VISIBLE
            root.getChildAt(0).visibility = View.VISIBLE
            root.getChildAt(2).visibility = View.VISIBLE
            root.getChildAt(3).visibility = View.VISIBLE
            root.getChildAt(4).visibility = View.VISIBLE
            (playerView.layoutParams as LinearLayout.LayoutParams).height = dp(218)
        }
        playerView.requestLayout()
    }

    private fun actionText(label: String, action: () -> Unit) = TextView(this).apply {
        text = label
        textSize = 11f
        setTextColor(if (label.startsWith("Quality")) accent else white)
        gravity = Gravity.CENTER
        background = rounded(panel, 12)
        isClickable = true
        isFocusable = true
        setOnClickListener { action() }
    }

    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        playerView.player = null
        player?.release()
        player = null
        super.onDestroy()
    }
}
