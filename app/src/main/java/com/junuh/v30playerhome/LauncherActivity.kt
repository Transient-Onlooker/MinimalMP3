package com.junuh.v30playerhome

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.app.role.RoleManager
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.media.session.PlaybackState.CustomAction
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowInsets
import android.view.WindowManager
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.inputmethod.InputMethodManager
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.LinearLayout.LayoutParams
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Space
import android.widget.TextView
import android.widget.Toast
import java.io.InputStream
import java.net.URL
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.roundToInt
import kotlin.math.roundToLong

class LauncherActivity : Activity() {
    private companion object {
        const val SAMSUNG_MUSIC = "com.sec.android.app.music"
        const val SPOTIFY = "com.spotify.music"
        const val YOUTUBE_MUSIC = "com.google.android.apps.youtube.music"
        val musicApps = setOf(
            SPOTIFY, SAMSUNG_MUSIC, YOUTUBE_MUSIC,
            "com.iloen.melon", "com.ktmusic.geniemusic", "com.neowiz.android.bugs"
        )
        const val PREF_MUSIC_APPS = "music_app_packages"
        const val PREF_SHORTCUT_LEFT = "shortcut_left"
        const val PREF_SHORTCUT_RIGHT = "shortcut_right"
    }

    private var textColor = 0
    private var mutedColor = 0
    private var backgroundColor = 0
    private lateinit var preferences: SharedPreferences
    private lateinit var sessionManager: MediaSessionManager
    private lateinit var homeView: View
    private var appsView: View? = null
    private var showingApps = false
    private lateinit var titleView: TextView
    private lateinit var artistView: TextView
    private lateinit var elapsedView: TextView
    private lateinit var durationView: TextView
    private lateinit var playButton: MorphingPlayPauseButton
    private lateinit var previousButton: ImageButton
    private lateinit var nextButton: ImageButton
    private lateinit var rewindButton: ImageButton
    private lateinit var forwardButton: ImageButton
    private lateinit var coverView: SquareAlbumArtView
    private lateinit var leftShortcut: View
    private lateinit var rightShortcut: View
    private lateinit var customActions: View
    private lateinit var firstCustomAction: ImageButton
    private lateinit var secondCustomAction: ImageButton
    private lateinit var seekBar: SeekBar

    private var currentController: MediaController? = null
    private var scrubbing = false
    private var lastPosition = 0L
    private var lastUpdate = 0L
    private var durationMs = 0L
    private var playbackSpeed = 1f
    private var positionKnown = false
    private var playing = false
    private var needsNotificationAccess = false
    private val shuffleEnabledByPackage = mutableMapOf<String, Boolean>()
    private val repeatEnabledByPackage = mutableMapOf<String, Boolean>()
    private var spotifyLiked = false
    private var spotifyTrackKey: String? = null
    private var youtubeMusicLiked = false
    private var youtubeMusicTrackKey: String? = null
    private var albumArtUri: String? = null
    private val albumArtExecutor = Executors.newSingleThreadExecutor()
    private val handler = Handler(Looper.getMainLooper())

    private val mediaControllerCallback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) {
            handler.post(::refreshMedia)
        }

        override fun onMetadataChanged(metadata: MediaMetadata?) {
            handler.post(::refreshMedia)
        }

        override fun onSessionDestroyed() {
            handler.post(::refreshMedia)
        }
    }

    private val ticker = object : Runnable {
        override fun run() {
            if (playing && currentController != null) updateProgress()
            handler.postDelayed(this, 1000)
        }
    }

    private val mediaReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = refreshMedia()
    }

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        backgroundColor = getColor(R.color.mono_background)
        textColor = getColor(R.color.mono_text_primary)
        mutedColor = getColor(R.color.mono_text_secondary)
        window.statusBarColor = backgroundColor
        window.navigationBarColor = backgroundColor
        window.decorView.systemUiVisibility = 0
        preferences = getSharedPreferences("player_home", MODE_PRIVATE)
        applyScreenAwakePreference()
        sessionManager = getSystemService(MEDIA_SESSION_SERVICE) as MediaSessionManager
        homeView = buildHome()
        setContentView(homeView)
        val filter = IntentFilter(MediaNotificationListener.ACTION_MEDIA_CHANGED)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(mediaReceiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(mediaReceiver, filter)
        }
        handler.post(ticker)
        refreshMedia()
    }

    override fun onResume() {
        super.onResume()
        refreshMedia()
    }

    override fun onBackPressed() {
        if (showingApps) showHome() else super.onBackPressed()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        currentController?.unregisterCallback(mediaControllerCallback)
        currentController = null
        albumArtExecutor.shutdownNow()
        unregisterReceiver(mediaReceiver)
        super.onDestroy()
    }

    private fun buildHome(): View {
        scrubbing = false
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
            setBackgroundColor(backgroundColor)
        }
        applySystemBarInsets(root, 16, 16, 16, 16)
        coverView = SquareAlbumArtView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            setCornerRadiusDp(preferences.getFloat("cover_corner", 0f))
            setImageResource(R.drawable.cover_placeholder)
            contentDescription = "Album cover"
            setOnClickListener { launchCurrentMusicApp() }
        }
        val config = resources.configuration
        val coverSize = minOf(config.screenWidthDp - 32, maxOf(120, config.screenHeightDp - 350), 432)
            .coerceAtLeast(1)
        root.addView(coverView, LayoutParams(dp(coverSize), WRAP_CONTENT).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        })
        root.addView(Space(this), LayoutParams(1, dp(16), 1f))
        val player = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.player_surface)
            setPadding(dp(12), dp(10), dp(12), dp(2))
            addView(buildTrackRow())
            addView(buildTimeline())
            addView(buildControls())
        }
        root.addView(player, LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        val bottom = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, 0)
        }
        leftShortcut = shortcutNavButton(PREF_SHORTCUT_LEFT)
        rightShortcut = shortcutNavButton(PREF_SHORTCUT_RIGHT)
        bottom.addView(leftShortcut, navParams())
        bottom.addView(rightShortcut, navParams())
        bottom.addView(navIconButton(getDrawable(R.drawable.apps_24), "Apps") { showApps() }, navParams())
        bottom.addView(navIconButton(getDrawable(R.drawable.ic_settings), "Settings") { showSettings() }, navParams())
        root.addView(bottom)
        return ScrollView(this).apply {
            isFillViewport = true
            setBackgroundColor(backgroundColor)
            addView(root)
        }
    }

    private fun buildTrackRow(): View {
        titleView = SmoothMarqueeTextView(this).apply {
            text = "Ready to play"
            textSize = 25f
            setTypeface(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(textColor)
            gravity = Gravity.START or Gravity.BOTTOM
            fontFeatureSettings = "tnum"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) tooltipText = "현재 음악 앱 열기"
            setOnClickListener {
                if (needsNotificationAccess) openNotificationAccessSettings() else launchCurrentMusicApp()
            }
        }
        artistView = label("", 15f, mutedColor).apply {
            gravity = Gravity.START or Gravity.TOP
            setSingleLine(true)
            ellipsize = TextUtils.TruncateAt.END
        }
        val trackText = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            addView(titleView, LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            addView(artistView, LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }
        firstCustomAction = actionIconButton()
        secondCustomAction = actionIconButton()
        customActions = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(firstCustomAction, LayoutParams(dp(48), dp(48)))
            addView(secondCustomAction, LayoutParams(dp(48), dp(48)))
            visibility = View.GONE
        }
        return LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(56)
            addView(trackText, LayoutParams(0, WRAP_CONTENT, 1f))
            addView(customActions, LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        }
    }

    private fun buildTimeline(): View {
        elapsedView = label("0:00", 12f, mutedColor)
        durationView = label("—", 12f, mutedColor).apply {
            gravity = Gravity.CENTER_VERTICAL or Gravity.END
        }
        seekBar = SeekBar(this).apply {
            progressDrawable = getDrawable(R.drawable.seek_track)
            thumb = getDrawable(R.drawable.seek_thumb)
            thumbOffset = dp(7)
            setPadding(dp(7), 0, dp(7), 0)
            contentDescription = "재생 위치"
            isEnabled = false
            setOnTouchListener { _, event ->
                if (event.actionMasked == MotionEvent.ACTION_CANCEL && scrubbing) {
                    scrubbing = false
                    updateProgress()
                }
                false
            }
        }
        seekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, position: Int, fromUser: Boolean) {
                if (!fromUser || !bar.isEnabled) return
                if (scrubbing) elapsedView.text = time(position.toLong())
                else if (!bar.isPressed) seekTo(position.toLong())
            }

            override fun onStartTrackingTouch(bar: SeekBar) {
                scrubbing = true
            }

            override fun onStopTrackingTouch(bar: SeekBar) {
                if (!scrubbing) return
                scrubbing = false
                if (bar.isEnabled) seekTo(bar.progress.toLong())
            }
        })
        val timestamps = LinearLayout(this).apply {
            addView(elapsedView, LayoutParams(0, WRAP_CONTENT, 1f))
            addView(durationView, LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        }
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(seekBar, LayoutParams(MATCH_PARENT, dp(48)))
            addView(timestamps)
        }
    }

    private fun buildControls(): View {
        playButton = MorphingPlayPauseButton(this).apply {
            setBackgroundResource(R.drawable.play_control_background)
            setPadding(0, 0, 0, 0)
            contentDescription = "음악 앱 열기"
            setOnClickListener { controlPlayPause() }
        }
        val controls = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(2), 0, dp(10))
        }
        fun addControl(icon: Int, description: String, onClick: () -> Unit): ImageButton {
            val button = ImageButton(this).apply {
                setImageResource(icon)
                contentDescription = description
                scaleType = ImageView.ScaleType.CENTER_INSIDE
                setBackgroundResource(R.drawable.transport_button_background)
                setOnClickListener { onClick() }
                isEnabled = false
                alpha = .38f
            }
            controls.addView(button, LayoutParams(0, dp(52), 1f))
            return button
        }
        previousButton = addControl(R.drawable.skip_previous_24, "이전 곡") { sendMediaButton(KeyEvent.KEYCODE_MEDIA_PREVIOUS) }
        rewindButton = addControl(R.drawable.replay_10_24, "10초 뒤로") { seekBy(-10_000) }
        controls.addView(playButton, LayoutParams(dp(56), dp(52)))
        forwardButton = addControl(R.drawable.forward_10_24, "10초 앞으로") { seekBy(10_000) }
        nextButton = addControl(R.drawable.skip_next_24, "다음 곡") { sendMediaButton(KeyEvent.KEYCODE_MEDIA_NEXT) }
        return controls
    }

    private fun navParams() =
        LayoutParams(0, dp(56), 1f).apply { setMargins(dp(3), 0, dp(3), 0) }

    private fun label(value: String, size: Float, color: Int) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        gravity = Gravity.CENTER_VERTICAL
        fontFeatureSettings = "tnum"
    }

    private fun actionIconButton() = ImageButton(this).apply {
        setBackgroundResource(R.drawable.transport_button_background)
        scaleType = ImageView.ScaleType.CENTER_INSIDE
        setOnClickListener(::sendCurrentCustomAction)
    }

    private fun navIconButton(icon: Drawable?, title: String, click: View.OnClickListener): View {
        val utilityIcon = title == "Apps" || title == "Settings"
        val iconSize = if (utilityIcon) dp(38) else dp(30)
        val image = ImageView(this).apply {
            setImageDrawable(icon)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            if (utilityIcon) setImageTintList(android.content.res.ColorStateList.valueOf(textColor))
        }
        return FrameLayout(this).apply {
            foregroundGravity = Gravity.CENTER
            setBackgroundResource(R.drawable.button_background)
            contentDescription = title
            isFocusable = true
            setOnClickListener(click)
            addView(image, FrameLayout.LayoutParams(iconSize, iconSize, Gravity.CENTER))
        }
    }

    private fun shortcutNavButton(key: String): View {
        val pkg = preferences.getString(key, null)
        if (pkg.isNullOrEmpty()) {
            return navIconButton(getDrawable(R.drawable.add_circle_24), if (key == PREF_SHORTCUT_LEFT) "왼쪽 바로가기 선택" else "오른쪽 바로가기 선택") {
                showShortcutAppPicker(key)
            }
        }
        val icon = try {
            packageManager.getApplicationIcon(pkg)
        } catch (_: PackageManager.NameNotFoundException) {
            getDrawable(android.R.drawable.ic_media_play)
        }
        return navIconButton(icon, appLabel(pkg)) { launchPackage(pkg) }
    }

    private fun appLabel(pkg: String?): String {
        if (pkg.isNullOrEmpty()) return "비어 있음"
        return try {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
        } catch (_: PackageManager.NameNotFoundException) {
            pkg
        }
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()

    private fun applySystemBarInsets(root: View, left: Int, top: Int, right: Int, bottom: Int) {
        root.setPadding(dp(left), dp(top), dp(right), dp(bottom))
        if (Build.VERSION.SDK_INT < 35) return
        root.setOnApplyWindowInsetsListener { view, insets ->
            val contentInsets = insets.getInsets(
                WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime()
            )
            view.setPadding(
                dp(left) + contentInsets.left,
                dp(top) + contentInsets.top,
                dp(right) + contentInsets.right,
                dp(bottom) + contentInsets.bottom
            )
            insets
        }
        root.requestApplyInsets()
    }

    private fun refreshMedia() {
        needsNotificationAccess = false
        val listener = ComponentName(this, MediaNotificationListener::class.java)
        val sessions = try {
            sessionManager.getActiveSessions(listener)
        } catch (_: SecurityException) {
            needsNotificationAccess = true
            showIdle()
            return
        }
        val selected = selectSession(sessions) ?: return showIdle()
        if (selected.sessionToken != currentController?.sessionToken) {
            scrubbing = false
            currentController?.unregisterCallback(mediaControllerCallback)
            selected.registerCallback(mediaControllerCallback, handler)
            currentController = selected
        }
        val metadata = selected.metadata
        val state = selected.playbackState
        val title = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)
        val artist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST)
        val mediaId = metadata?.getString(MediaMetadata.METADATA_KEY_MEDIA_ID)
        val trackKey = mediaId?.takeIf { it.isNotEmpty() } ?: "$title\u0000$artist"
        updateCustomActions(selected.packageName, state?.customActions.orEmpty(), trackKey)
        titleView.setTextColor(textColor)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) titleView.tooltipText = "현재 음악 앱 열기"
        updateTitle(title.orEmpty().ifEmpty { "Playing audio" })
        artistView.text = artist.orEmpty().ifEmpty { selected.packageName }
        updateNavigationHighlight(selected.packageName)
        val art = metadata?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_ART)
        if (art != null) coverView.setImageBitmap(art)
        else coverView.setImageResource(R.drawable.cover_placeholder)
        loadFullResolutionAlbumArt(metadata)

        durationMs = (metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L).coerceAtLeast(0L)
        if (durationMs == 0L) scrubbing = false
        seekBar.isEnabled = durationMs > 0
        seekBar.max = durationMs.coerceIn(1L, Int.MAX_VALUE.toLong()).toInt()
        durationView.text = if (durationMs > 0) time(durationMs) else "—"
        positionKnown = state != null && state.position >= 0
        updateTransportButtons(hasSession = true)
        lastPosition = state?.position?.coerceAtLeast(0L) ?: 0L
        lastUpdate = state?.lastPositionUpdateTime?.takeIf { it > 0 } ?: SystemClock.elapsedRealtime()
        playbackSpeed = state?.playbackSpeed?.takeIf { it.isFinite() } ?: 1f
        playing = state?.state == PlaybackState.STATE_PLAYING
        applyScreenAwakePreference()
        playButton.setPlaying(playing)
        playButton.contentDescription = if (playing) "일시정지" else "재생"
        updateProgress()
    }

    private fun selectSession(sessions: List<MediaController>): MediaController? {
        val selected = selectedMusicPackages()
        var fallback: MediaController? = null
        for (controller in sessions) {
            if (controller.packageName !in selected) continue
            val state = controller.playbackState?.state ?: PlaybackState.STATE_NONE
            val title = controller.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)
            if (title.isNullOrBlank()) continue
            if (state == PlaybackState.STATE_PLAYING) return controller
            if (state != PlaybackState.STATE_NONE && fallback == null) fallback = controller
        }
        return fallback
    }

    private fun showIdle() {
        scrubbing = false
        seekBar.isEnabled = false
        playButton.setPlaying(false)
        playButton.contentDescription = if (needsNotificationAccess) "알림 접근 설정 열기" else "음악 앱 열기"
        currentController?.unregisterCallback(mediaControllerCallback)
        currentController = null
        albumArtUri = null
        playing = false
        positionKnown = false
        updateTransportButtons(hasSession = false)
        applyScreenAwakePreference()
        updateTitle(if (needsNotificationAccess) "알림 접근 허용" else "No music playing")
        titleView.setTextColor(if (needsNotificationAccess) textColor else mutedColor)
        artistView.text = if (needsNotificationAccess) "곡 정보와 커버를 표시하려면 필요합니다." else ""
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            titleView.tooltipText = if (needsNotificationAccess) "알림 접근 설정 열기" else "현재 음악 앱 열기"
        }
        updateNavigationHighlight(null)
        customActions.visibility = View.GONE
        coverView.setImageResource(R.drawable.cover_placeholder)
        seekBar.progress = 0
        seekBar.max = 1
        elapsedView.text = "0:00"
        durationView.text = "—"
    }

    private fun updateProgress() {
        if (scrubbing) return
        val position = playbackPosition()
        seekBar.progress = position.coerceAtMost(seekBar.max.toLong()).toInt()
        elapsedView.text = time(position)
    }

    private fun playbackPosition(): Long {
        var position = lastPosition
        if (positionKnown && playing) {
            val elapsed = (SystemClock.elapsedRealtime() - lastUpdate).coerceAtLeast(0L)
            position += (elapsed * playbackSpeed.toDouble()).roundToLong()
        }
        return clampPosition(position)
    }

    private fun clampPosition(position: Long): Long {
        val limit = if (durationMs > 0) durationMs else Long.MAX_VALUE
        return position.coerceIn(0L, limit)
    }

    private fun updateTitle(value: String) {
        if (titleView.text.toString() != value) titleView.text = value
    }

    private fun loadFullResolutionAlbumArt(metadata: MediaMetadata?) {
        val uri = metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI)
            ?.takeIf { it.isNotEmpty() } ?: metadata?.getString(MediaMetadata.METADATA_KEY_ART_URI)
        if (uri.isNullOrEmpty() || uri == albumArtUri) return
        albumArtUri = uri
        albumArtExecutor.execute {
            val bitmap = decodeAlbumArt(uri) ?: return@execute
            handler.post {
                if (!isDestroyed && uri == albumArtUri) coverView.setImageBitmap(bitmap)
            }
        }
    }

    private fun decodeAlbumArt(value: String): Bitmap? = try {
        val uri = Uri.parse(value)
        val stream: InputStream? = when (uri.scheme) {
            "http", "https" -> URL(value).openConnection().apply {
                connectTimeout = 6000
                readTimeout = 8000
            }.getInputStream()
            else -> contentResolver.openInputStream(uri)
        }
        stream?.use { BitmapFactory.decodeStream(it) }
    } catch (_: Exception) {
        null
    }

    private fun time(ms: Long): String {
        val seconds = (ms / 1000).coerceAtLeast(0)
        return String.format(Locale.US, "%d:%02d", seconds / 60, seconds % 60)
    }

    private fun controlPlayPause() {
        if (needsNotificationAccess) return openNotificationAccessSettings()
        val controller = currentController ?: return launchPackage(defaultMusicPackage())
        if (playing) controller.transportControls.pause() else controller.transportControls.play()
        handler.postDelayed(::refreshMedia, 250)
    }

    private fun openNotificationAccessSettings() {
        startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
    }

    private fun sendMediaButton(keyCode: Int) {
        val controller = currentController ?: return
        // Samsung Music handles key pairs more reliably than legacy skip commands.
        controller.dispatchMediaButtonEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        controller.dispatchMediaButtonEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
        handler.postDelayed(::refreshMedia, 350)
    }

    private fun String.containsAny(vararg parts: String) = parts.any { contains(it) }

    private fun updateCustomActions(pkg: String, actions: List<CustomAction>, trackKey: String) {
        customActions.visibility = View.GONE
        if (pkg !in selectedMusicPackages() || pkg !in musicApps) return

        fun find(vararg names: String) = actions.firstOrNull {
            it.name.toString().lowercase(Locale.ROOT).containsAny(*names)
        }

        val first: CustomAction?
        val second: CustomAction?
        val firstLabel: String
        val secondLabel: String
        when (pkg) {
            SPOTIFY -> {
                if (trackKey != spotifyTrackKey) {
                    spotifyTrackKey = trackKey
                    spotifyLiked = actions.any {
                        val name = it.name.toString()
                        name.contains("컬렉션") && name.containsAny("삭제", "제거")
                    }
                }
                first = find("컬렉션", "library")
                second = find("라디오", "radio")
                firstLabel = "Add to library"
                secondLabel = "Start radio"
            }
            YOUTUBE_MUSIC -> {
                first = actions.firstOrNull {
                    val name = it.name.toString().lowercase(Locale.ROOT)
                    !name.containsAny("싫어요", "dislike", "thumbs down", "低く評価") &&
                        name.containsAny("좋아요", "like", "thumbs up", "高く評価")
                }
                if (trackKey != youtubeMusicTrackKey) {
                    youtubeMusicTrackKey = trackKey
                    youtubeMusicLiked = first?.name?.toString()?.lowercase(Locale.ROOT)
                        ?.containsAny("취소", "제거", "삭제", "unlike", "remove", "取り消") == true
                }
                second = find("반복", "repeat", "リピート")
                firstLabel = "좋아요"
                secondLabel = "반복"
            }
            else -> {
                first = find("셔플", "shuffle", "순서대로", "랜덤", "무작위")
                second = find("반복", "repeat", "리피트")
                firstLabel = "Shuffle"
                secondLabel = "Repeat"
            }
        }
        if (first == null || second == null) return
        if (pkg != SPOTIFY && pkg != YOUTUBE_MUSIC) {
            shuffleEnabledByPackage[pkg] = resolveToggleState(first, shuffleEnabledByPackage[pkg] == true, true)
        }
        if (pkg != SPOTIFY) {
            repeatEnabledByPackage[pkg] = resolveToggleState(second, repeatEnabledByPackage[pkg] == true, false)
        }
        firstCustomAction.tag = first
        firstCustomAction.contentDescription = firstLabel
        secondCustomAction.tag = second
        secondCustomAction.contentDescription = secondLabel
        updateActionIcons(pkg)
        customActions.visibility = View.VISIBLE
    }

    private fun updateActionIcons(pkg: String) {
        val firstIcon = when (pkg) {
            SPOTIFY -> if (spotifyLiked) R.drawable.check_circle_24 else R.drawable.add_circle_24
            YOUTUBE_MUSIC -> if (youtubeMusicLiked) R.drawable.favorite_24 else R.drawable.favorite_border_24
            else -> if (shuffleEnabledByPackage[pkg] == true) R.drawable.shuffle_on_24 else R.drawable.shuffle_24
        }
        val secondIcon = when {
            pkg == SPOTIFY -> R.drawable.playlist_play_24
            repeatEnabledByPackage[pkg] == true -> R.drawable.repeat_on_24
            else -> R.drawable.repeat_24
        }
        firstCustomAction.setImageResource(firstIcon)
        secondCustomAction.setImageResource(secondIcon)
    }

    private fun sendCurrentCustomAction(button: View) {
        val controller = currentController ?: return
        val action = button.tag as? CustomAction ?: return
        controller.transportControls.sendCustomAction(action.action, action.extras)
        val pkg = controller.packageName
        if (button === firstCustomAction) {
            when (pkg) {
                SPOTIFY -> spotifyLiked = !spotifyLiked
                YOUTUBE_MUSIC -> youtubeMusicLiked = !youtubeMusicLiked
                else -> shuffleEnabledByPackage[pkg] = shuffleEnabledByPackage[pkg] != true
            }
        } else if (pkg != SPOTIFY) {
            repeatEnabledByPackage[pkg] = repeatEnabledByPackage[pkg] != true
        }
        updateActionIcons(pkg)
        handler.postDelayed(::refreshMedia, 300)
    }

    private fun resolveToggleState(action: CustomAction, fallback: Boolean, shuffle: Boolean): Boolean {
        val name = action.name.toString().lowercase(Locale.ROOT)
        return when {
            name.containsAny("off", "해제", "사용 안함", "꺼짐", "끄기", "オフ") -> false
            shuffle && "순서대로" in name -> false
            name.containsAny("on", "켜짐", "켜기", "전체", "모두", "한 곡", "한곡", "one", "all", "オン") -> true
            shuffle && name.containsAny("랜덤", "무작위") -> true
            else -> fallback
        }
    }

    private fun seekBy(deltaMs: Long) {
        if (positionKnown) seekTo(playbackPosition() + deltaMs)
    }

    private fun seekTo(position: Long) {
        val controller = currentController ?: return
        val target = clampPosition(position)
        controller.transportControls.seekTo(target)
        positionKnown = true
        updateTransportButtons(hasSession = true)
        lastPosition = target
        lastUpdate = SystemClock.elapsedRealtime()
        updateProgress()
    }

    private fun updateTransportButtons(hasSession: Boolean) {
        val canSeek = hasSession && positionKnown
        previousButton.isEnabled = hasSession
        nextButton.isEnabled = hasSession
        rewindButton.isEnabled = canSeek
        forwardButton.isEnabled = canSeek
        previousButton.alpha = if (hasSession) 1f else .38f
        nextButton.alpha = previousButton.alpha
        rewindButton.alpha = if (canSeek) 1f else .38f
        forwardButton.alpha = rewindButton.alpha
    }

    private fun updateNavigationHighlight(activePackage: String?) {
        fun update(button: View, key: String) {
            val active = activePackage != null && preferences.getString(key, null) == activePackage
            if (button.isSelected != active) {
                button.isSelected = active
                button.setBackgroundResource(if (active) R.drawable.button_active_background else R.drawable.button_background)
            }
        }
        update(leftShortcut, PREF_SHORTCUT_LEFT)
        update(rightShortcut, PREF_SHORTCUT_RIGHT)
    }

    private fun launchPackage(pkg: String) {
        val intent = packageManager.getLaunchIntentForPackage(pkg)
        if (intent == null) {
            Toast.makeText(this, "앱을 찾을 수 없습니다", Toast.LENGTH_SHORT).show()
        } else {
            startActivity(intent)
        }
    }

    private fun launchCurrentMusicApp() {
        launchPackage(currentController?.packageName ?: defaultMusicPackage())
    }

    private fun selectedMusicPackages(): Set<String> =
        preferences.getStringSet(PREF_MUSIC_APPS, null)?.toHashSet() ?: musicApps

    private fun defaultMusicPackage(): String {
        val selected = selectedMusicPackages()
        return when {
            SAMSUNG_MUSIC in selected -> SAMSUNG_MUSIC
            SPOTIFY in selected -> SPOTIFY
            else -> selected.firstOrNull() ?: SAMSUNG_MUSIC
        }
    }

    private fun launchableApps(hideGboard: Boolean = false): List<ResolveInfo> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return packageManager.queryIntentActivities(intent, 0)
            .filter { app ->
                val pkg = app.activityInfo.packageName
                pkg != packageName && !(hideGboard && pkg == "com.google.android.inputmethod.latin")
            }
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.loadLabel(packageManager).toString() })
    }

    private fun showApps() {
        if (showingApps) return
        val apps = launchableApps(preferences.getBoolean("hide_gboard", true)).map {
            DrawerApp(it, it.loadLabel(packageManager).toString())
        }
        val drawerAdapter = AppDrawerAdapter(apps)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(backgroundColor)
            isFocusableInTouchMode = true
        }
        applySystemBarInsets(root, 16, 12, 16, 16)
        val heading = label("앱", 25f, textColor).apply { setTypeface(Typeface.DEFAULT, Typeface.BOLD) }
        val close = ImageButton(this).apply {
            setImageResource(R.drawable.close_24)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setPadding(dp(13), dp(13), dp(13), dp(13))
            setBackgroundResource(R.drawable.transport_button_background)
            contentDescription = "닫기"
            setOnClickListener { showHome() }
        }
        val header = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(heading, LayoutParams(0, dp(58), 1f))
            addView(close, LayoutParams(dp(58), dp(58)))
        }
        root.addView(header)
        val search = EditText(this).apply {
            hint = "앱 이름 검색"
            setHintTextColor(mutedColor)
            setTextColor(textColor)
            textSize = 16f
            setSingleLine(true)
            minimumHeight = dp(48)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            setBackgroundResource(R.drawable.app_search_background)
        }
        root.addView(search, LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
            topMargin = dp(8)
            bottomMargin = dp(12)
        })
        val empty = label("표시할 앱이 없습니다", 14f, mutedColor).apply {
            gravity = Gravity.CENTER
            visibility = if (apps.isEmpty()) View.VISIBLE else View.GONE
        }
        root.addView(empty, LayoutParams(MATCH_PARENT, dp(56)))
        val metrics = resources.displayMetrics
        val availableWidthDp = resources.configuration.screenWidthDp - 32
        val grid = GridView(this).apply {
            numColumns = (availableWidthDp / 88).coerceIn(2, 6)
            verticalSpacing = dp(8)
            horizontalSpacing = dp(8)
            stretchMode = GridView.STRETCH_COLUMN_WIDTH
            adapter = drawerAdapter
        }
        root.addView(grid, LayoutParams(MATCH_PARENT, 0, 1f))
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(text: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(text: CharSequence?, start: Int, before: Int, count: Int) {
                val query = text?.toString().orEmpty().trim()
                drawerAdapter.filter(query)
                empty.text = if (query.isEmpty()) "표시할 앱이 없습니다" else "검색 결과가 없습니다"
                empty.visibility = if (drawerAdapter.count == 0) View.VISIBLE else View.GONE
                grid.setSelection(0)
            }
            override fun afterTextChanged(text: Editable?) = Unit
        })
        showingApps = true
        appsView = root
        setContentView(root)
        root.requestFocus()
        root.post {
            root.translationY = maxOf(root.height, metrics.heightPixels).toFloat()
            root.animate().translationY(0f).setDuration(280)
                .setInterpolator(DecelerateInterpolator()).start()
        }
    }

    private fun showHome() {
        val closingView = appsView ?: return
        getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(closingView.windowToken, 0)
        val offset = maxOf(closingView.height, resources.displayMetrics.heightPixels)
        closingView.animate().translationY(offset.toFloat()).setDuration(190)
            .setInterpolator(AccelerateInterpolator())
            .withEndAction {
                if (appsView !== closingView) return@withEndAction
                showingApps = false
                appsView = null
                setContentView(homeView)
                refreshMedia()
            }.start()
    }

    private data class DrawerApp(val info: ResolveInfo, val name: String)

    private inner class AppDrawerAdapter(private val apps: List<DrawerApp>) : BaseAdapter() {
        private var visibleApps = apps

        fun filter(query: String) {
            visibleApps = if (query.isEmpty()) apps else apps.filter { it.name.contains(query, ignoreCase = true) }
            notifyDataSetChanged()
        }

        override fun getCount() = visibleApps.size
        override fun getItem(position: Int) = visibleApps[position]
        override fun getItemId(position: Int) = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val tile = convertView as? AppTile ?: AppTile()
            tile.bind(getItem(position))
            return tile
        }
    }

    private inner class AppTile : LinearLayout(this@LauncherActivity) {
        private val icon = ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_INSIDE
        }
        private val caption = label("", 12f, textColor).apply {
            gravity = Gravity.CENTER
            setLines(2)
            ellipsize = TextUtils.TruncateAt.END
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }

        init {
            orientation = VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(4), dp(10), dp(4), dp(8))
            setBackgroundResource(R.drawable.button_background)
            addView(icon, LayoutParams(dp(36), dp(36)).apply { bottomMargin = dp(6) })
            addView(caption, LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }

        fun bind(app: DrawerApp) {
            icon.setImageDrawable(app.info.loadIcon(packageManager))
            caption.text = app.name
            contentDescription = app.name
            setOnClickListener {
                val activity = app.info.activityInfo
                val launch = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                    .setClassName(activity.packageName, activity.name)
                startActivity(launch)
                showHome()
            }
        }
    }

    private fun showSettings() {
        val homeAction = if (isPlayerHome()) "기본 런처로 되돌리기" else "Player Home을 기본 런처로 사용"
        val options = arrayOf(
            homeAction, "하단 바로가기 설정", "음악 앱 선택", "화면 커스터마이징",
            "현재 곡 표시 권한 (알림 접근)", "Android 시스템 설정"
        )
        AlertDialog.Builder(this).setTitle("V30 Player Home")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> changeHomeLauncher()
                    1 -> showShortcutSettings()
                    2 -> showMusicAppPicker()
                    3 -> showCustomization()
                    4 -> startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                    else -> startActivity(Intent(Settings.ACTION_SETTINGS))
                }
            }
            .setNegativeButton("닫기", null)
            .show()
    }

    private fun showShortcutSettings() {
        val options = arrayOf(
            "왼쪽 바로가기 · " + appLabel(preferences.getString(PREF_SHORTCUT_LEFT, null)),
            "오른쪽 바로가기 · " + appLabel(preferences.getString(PREF_SHORTCUT_RIGHT, null))
        )
        AlertDialog.Builder(this).setTitle("하단 바로가기 설정")
            .setItems(options) { _, which ->
                showShortcutAppPicker(if (which == 0) PREF_SHORTCUT_LEFT else PREF_SHORTCUT_RIGHT)
            }
            .setNegativeButton("닫기", null)
            .show()
    }

    private fun showShortcutAppPicker(key: String) {
        val candidates = launchableApps()
        val labels = candidates.map { it.loadLabel(packageManager) }.toTypedArray()
        val current = preferences.getString(key, null)
        val checked = candidates.indexOfLast { it.activityInfo.packageName == current }
        AlertDialog.Builder(this)
            .setTitle(if (key == PREF_SHORTCUT_LEFT) "왼쪽 바로가기 앱" else "오른쪽 바로가기 앱")
            .setSingleChoiceItems(labels, checked) { dialog, which ->
                preferences.edit().putString(key, candidates[which].activityInfo.packageName).apply()
                dialog.dismiss()
                rebuildHome()
            }
            .setNeutralButton("비우기") { _, _ ->
                preferences.edit().remove(key).apply()
                rebuildHome()
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun showMusicAppPicker() {
        val candidates = launchableApps()
        val labels = candidates.map { it.loadLabel(packageManager) }.toTypedArray()
        val selected = selectedMusicPackages()
        val checked = BooleanArray(candidates.size) { candidates[it].activityInfo.packageName in selected }
        AlertDialog.Builder(this).setTitle("음악 앱 선택")
            .setMultiChoiceItems(labels, checked, null)
            .setPositiveButton("저장") { dialog, _ ->
                val list = (dialog as AlertDialog).listView
                val next = candidates.indices.filter { list.isItemChecked(it) }
                    .mapTo(mutableSetOf()) { candidates[it].activityInfo.packageName }
                preferences.edit().putStringSet(PREF_MUSIC_APPS, next).apply()
                refreshMedia()
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun isPlayerHome(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val manager = getSystemService(RoleManager::class.java)
            if (manager != null && manager.isRoleAvailable(RoleManager.ROLE_HOME)) {
                return manager.isRoleHeld(RoleManager.ROLE_HOME)
            }
        }
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val resolved = packageManager.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY)
        return resolved?.activityInfo?.packageName == packageName
    }

    private fun changeHomeLauncher() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val manager = getSystemService(RoleManager::class.java)
            if (manager != null && manager.isRoleAvailable(RoleManager.ROLE_HOME) &&
                !manager.isRoleHeld(RoleManager.ROLE_HOME)
            ) {
                startActivityForResult(manager.createRequestRoleIntent(RoleManager.ROLE_HOME), 6)
                return
            }
        }
        try {
            startActivity(Intent(Settings.ACTION_HOME_SETTINGS))
        } catch (_: ActivityNotFoundException) {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        }
    }

    private fun showCustomization() {
        val radius = preferences.getFloat("cover_corner", 0f)
        val corner = if (radius == 0f) "없음" else "${radius.roundToInt()}dp"
        val keepAwake = preferences.getBoolean("keep_awake", false)
        val hideGboard = preferences.getBoolean("hide_gboard", true)
        val options = arrayOf(
            "앨범 커버 라운딩 · $corner",
            "음악 재생 중 화면 유지 · " + if (keepAwake) "켜짐" else "꺼짐",
            "Apps에서 Gboard · " + if (hideGboard) "숨김" else "표시"
        )
        AlertDialog.Builder(this).setTitle("화면 커스터마이징")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> showCornerPicker()
                    1 -> {
                        preferences.edit().putBoolean("keep_awake", !keepAwake).apply()
                        applyScreenAwakePreference()
                    }
                    else -> preferences.edit().putBoolean("hide_gboard", !hideGboard).apply()
                }
            }
            .setNegativeButton("닫기", null)
            .show()
    }

    private fun showCornerPicker() {
        val labels = arrayOf("없음", "살짝 · 12dp", "부드럽게 · 18dp", "크게 · 28dp")
        val values = floatArrayOf(0f, 12f, 18f, 28f)
        val current = preferences.getFloat("cover_corner", 0f)
        val checked = when {
            current == 0f -> 0
            current <= 12f -> 1
            current <= 18f -> 2
            else -> 3
        }
        AlertDialog.Builder(this).setTitle("앨범 커버 라운딩")
            .setSingleChoiceItems(labels, checked) { dialog, which ->
                preferences.edit().putFloat("cover_corner", values[which]).apply()
                rebuildHome()
                dialog.dismiss()
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun applyScreenAwakePreference() {
        if (playing && preferences.getBoolean("keep_awake", false)) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    private fun rebuildHome() {
        homeView = buildHome()
        setContentView(homeView)
        refreshMedia()
    }
}
