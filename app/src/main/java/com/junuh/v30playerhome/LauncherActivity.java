package com.junuh.v30playerhome;

import android.annotation.SuppressLint;
import android.app.*;
import android.app.role.RoleManager;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Insets;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.*;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import java.io.InputStream;
import java.net.URL;
import java.net.URLConnection;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class LauncherActivity extends Activity {
    private static final String SAMSUNG_MUSIC = "com.sec.android.app.music";
    private static final String SPOTIFY = "com.spotify.music";
    private static final String YOUTUBE_MUSIC = "com.google.android.apps.youtube.music";
    private static final String MELON = "com.iloen.melon";
    private static final String GENIE = "com.ktmusic.geniemusic";
    private static final String BUGS = "com.neowiz.android.bugs";
    private static final String PREF_MUSIC_APPS = "music_app_packages";
    private static final String PREF_SHORTCUT_LEFT = "shortcut_left";
    private static final String PREF_SHORTCUT_RIGHT = "shortcut_right";
    private int backgroundColor, textColor, mutedColor;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private TextView titleView, artistView, elapsedView, durationView;
    private MorphingPlayPauseButton playButton;
    private SquareAlbumArtView coverView;
    private View spotifyNav, samsungMusicNav, customActions;
    private ImageButton firstCustomAction, secondCustomAction;
    private ImageButton previousButton, nextButton, rewindButton, forwardButton;
    private SeekBar seekBar;
    private boolean scrubbing;
    private MediaSessionManager sessionManager;
    private MediaController currentController;
    private MediaController callbackController;
    private android.media.session.MediaSession.Token callbackSessionToken;
    private final MediaController.Callback mediaControllerCallback = new MediaController.Callback() {
        @Override public void onPlaybackStateChanged(PlaybackState state) { handler.post(LauncherActivity.this::refreshMedia); }
        @Override public void onMetadataChanged(MediaMetadata metadata) { handler.post(LauncherActivity.this::refreshMedia); }
        @Override public void onSessionDestroyed() { handler.post(LauncherActivity.this::refreshMedia); }
    };
    private long lastPosition, lastUpdate;
    private long durationMs;
    private float playbackSpeed = 1f;
    private boolean positionKnown;
    private boolean playing;
    private final Map<String, Boolean> shuffleEnabledByPackage = new HashMap<>();
    private final Map<String, Boolean> repeatEnabledByPackage = new HashMap<>();
    private boolean spotifyLiked;
    private String spotifyTrackKey;
    private boolean youtubeMusicLiked;
    private String youtubeMusicTrackKey;
    private String displayedTitle;
    private String albumArtUri;
    private final ExecutorService albumArtExecutor = Executors.newSingleThreadExecutor();
    private View homeView;
    private View appsView;
    private boolean showingApps;
    private SharedPreferences preferences;

    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            if (playing && currentController != null) updateProgress();
            handler.postDelayed(this, 1000);
        }
    };

    private final BroadcastReceiver mediaReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) { refreshMedia(); }
    };
    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    @Override public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        backgroundColor = getColor(R.color.mono_background);
        textColor = getColor(R.color.mono_text_primary);
        mutedColor = getColor(R.color.mono_text_secondary);
        getWindow().setStatusBarColor(backgroundColor);
        getWindow().setNavigationBarColor(backgroundColor);
        getWindow().getDecorView().setSystemUiVisibility(0);
        preferences = getSharedPreferences("player_home", MODE_PRIVATE);
        applyScreenAwakePreference();
        sessionManager = (MediaSessionManager) getSystemService(MEDIA_SESSION_SERVICE);
        homeView = buildHome();
        setContentView(homeView);
        IntentFilter mediaFilter = new IntentFilter(MediaNotificationListener.ACTION_MEDIA_CHANGED);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) registerReceiver(mediaReceiver, mediaFilter, RECEIVER_NOT_EXPORTED);
        else registerReceiver(mediaReceiver, mediaFilter);
        handler.post(ticker);
        refreshMedia();
    }

    @Override public void onResume() { super.onResume(); refreshMedia(); }
    @Override public void onBackPressed() { if (showingApps) { showHome(); } else { super.onBackPressed(); } }
    @Override public void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        if (callbackController != null) callbackController.unregisterCallback(mediaControllerCallback);
        callbackController = null;
        callbackSessionToken = null;
        albumArtExecutor.shutdownNow();
        try { unregisterReceiver(mediaReceiver); } catch (Exception ignored) { }
        super.onDestroy();
    }

    private View buildHome() {
        scrubbing = false;
        displayedTitle = null;
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(16), dp(16), dp(16));
        root.setBackgroundColor(backgroundColor);
        applySystemBarInsets(root, 16, 16, 16, 16);

        coverView = new SquareAlbumArtView(this); coverView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        coverView.setCornerRadiusDp(preferences.getFloat("cover_corner", 0f));
        coverView.setImageResource(com.junuh.v30playerhome.R.drawable.cover_placeholder);
        coverView.setContentDescription("Album cover");
        coverView.setOnClickListener(v -> launchCurrentMusicApp());
        int availableCoverWidth = getResources().getConfiguration().screenWidthDp - 32;
        int availableCoverHeight = getResources().getConfiguration().screenHeightDp - 350;
        int coverSize = Math.max(1, Math.min(432, Math.min(availableCoverWidth, Math.max(120, availableCoverHeight))));
        LinearLayout.LayoutParams coverParams = new LinearLayout.LayoutParams(dp(coverSize), ViewGroup.LayoutParams.WRAP_CONTENT);
        coverParams.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        root.addView(coverView, coverParams);

        // Reserve the open space between the cover and the compact player strip at the bottom.
        Space flexibleGap = new Space(this);
        root.addView(flexibleGap, new LinearLayout.LayoutParams(1, dp(16), 1));

        titleView = new SmoothMarqueeTextView(this); titleView.setText("Ready to play"); titleView.setTextSize(25); titleView.setTypeface(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD); titleView.setTextColor(textColor); titleView.setGravity(Gravity.START | Gravity.BOTTOM); titleView.setFontFeatureSettings("tnum");
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) titleView.setTooltipText("현재 음악 앱 열기");
        titleView.setOnClickListener(v -> launchCurrentMusicApp());
        artistView = text("", 15, mutedColor); artistView.setGravity(Gravity.START | Gravity.TOP); artistView.setSingleLine(true); artistView.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout trackText = new LinearLayout(this); trackText.setOrientation(LinearLayout.VERTICAL); trackText.setGravity(Gravity.CENTER_VERTICAL);
        trackText.addView(titleView, new LinearLayout.LayoutParams(-1, -2));
        trackText.addView(artistView, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout actionRow = new LinearLayout(this); actionRow.setGravity(Gravity.CENTER_VERTICAL); actionRow.setPadding(0, 0, 0, 0);
        firstCustomAction = actionIconButton(); firstCustomAction.setOnClickListener(v -> sendCurrentCustomAction(firstCustomAction));
        secondCustomAction = actionIconButton(); secondCustomAction.setOnClickListener(v -> sendCurrentCustomAction(secondCustomAction));
        LinearLayout.LayoutParams actionParams = new LinearLayout.LayoutParams(dp(48), dp(48));
        actionRow.addView(firstCustomAction, actionParams);
        LinearLayout.LayoutParams radioParams = new LinearLayout.LayoutParams(dp(48), dp(48));
        actionRow.addView(secondCustomAction, radioParams);
        customActions = actionRow; customActions.setVisibility(View.GONE);

        // Matches the reference: track information left, app-specific actions right, both above progress.
        LinearLayout trackRow = new LinearLayout(this); trackRow.setGravity(Gravity.CENTER_VERTICAL);
        trackRow.setMinimumHeight(dp(56));
        trackRow.addView(trackText, new LinearLayout.LayoutParams(0, -2, 1));
        trackRow.addView(customActions, new LinearLayout.LayoutParams(-2, -2));
        LinearLayout player = new LinearLayout(this);
        player.setOrientation(LinearLayout.VERTICAL);
        player.setBackgroundResource(R.drawable.player_surface);
        player.setPadding(dp(12), dp(10), dp(12), dp(2));
        player.addView(trackRow);
        root.addView(player);

        LinearLayout timeline = new LinearLayout(this);
        timeline.setOrientation(LinearLayout.VERTICAL);
        elapsedView = text("0:00", 12, mutedColor);
        durationView = text("—", 12, mutedColor);
        durationView.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        seekBar = new SeekBar(this);
        seekBar.setProgressDrawable(getDrawable(R.drawable.seek_track));
        seekBar.setThumb(getDrawable(R.drawable.seek_thumb));
        seekBar.setThumbOffset(dp(7));
        seekBar.setPadding(dp(7), 0, dp(7), 0);
        seekBar.setContentDescription("재생 위치");
        seekBar.setEnabled(false);
        seekBar.setOnTouchListener((view, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_CANCEL && scrubbing) {
                scrubbing = false;
                updateProgress();
            }
            return false;
        });
        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int position, boolean fromUser) {
                if (!fromUser || !bar.isEnabled()) return;
                if (scrubbing) elapsedView.setText(time(position));
                else if (!bar.isPressed()) seekTo(position);
            }

            @Override public void onStartTrackingTouch(SeekBar bar) {
                scrubbing = true;
            }

            @Override public void onStopTrackingTouch(SeekBar bar) {
                if (!scrubbing) return;
                scrubbing = false;
                if (bar.isEnabled()) seekTo(bar.getProgress());
            }
        });
        timeline.addView(seekBar, new LinearLayout.LayoutParams(-1, dp(48)));
        LinearLayout timestamps = new LinearLayout(this);
        timestamps.addView(elapsedView, new LinearLayout.LayoutParams(0, -2, 1));
        timestamps.addView(durationView, new LinearLayout.LayoutParams(-2, -2));
        timeline.addView(timestamps);
        player.addView(timeline);

        LinearLayout controls = new LinearLayout(this); controls.setGravity(Gravity.CENTER); controls.setPadding(0, dp(2), 0, dp(10));
        previousButton = iconControl(R.drawable.skip_previous_24, "이전 곡");
        previousButton.setOnClickListener(v -> controlPrevious());
        rewindButton = iconControl(R.drawable.replay_10_24, "10초 뒤로");
        rewindButton.setOnClickListener(v -> seekBy(-10000));
        playButton = new MorphingPlayPauseButton(this);
        playButton.setBackgroundResource(R.drawable.play_control_background);
        playButton.setPadding(0, 0, 0, 0);
        playButton.setContentDescription("음악 앱 열기");
        playButton.setOnClickListener(v -> controlPlayPause());
        forwardButton = iconControl(R.drawable.forward_10_24, "10초 앞으로");
        forwardButton.setOnClickListener(v -> seekBy(10000));
        nextButton = iconControl(R.drawable.skip_next_24, "다음 곡");
        nextButton.setOnClickListener(v -> controlNext());
        controls.addView(previousButton, new LinearLayout.LayoutParams(0, dp(52), 1));
        controls.addView(rewindButton, new LinearLayout.LayoutParams(0, dp(52), 1));
        controls.addView(playButton, new LinearLayout.LayoutParams(dp(56), dp(52)));
        controls.addView(forwardButton, new LinearLayout.LayoutParams(0, dp(52), 1));
        controls.addView(nextButton, new LinearLayout.LayoutParams(0, dp(52), 1));
        player.addView(controls);

        LinearLayout bottom = new LinearLayout(this);
        bottom.setGravity(Gravity.CENTER);
        bottom.setPadding(0, dp(12), 0, 0);
        String leftShortcut = leftShortcutPackage();
        String rightShortcut = rightShortcutPackage();
        spotifyNav = shortcutNavButton(leftShortcut, true);
        samsungMusicNav = shortcutNavButton(rightShortcut, false);
        bottom.addView(spotifyNav, navParams());
        bottom.addView(samsungMusicNav, navParams());
        bottom.addView(navIconButton(getDrawable(R.drawable.apps_24), "Apps", v -> showApps()), navParams());
        bottom.addView(navIconButton(getDrawable(R.drawable.ic_settings), "Settings", v -> showSettings()), navParams());
        root.addView(bottom);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(backgroundColor);
        scroll.addView(root);
        return scroll;
    }

    private LinearLayout.LayoutParams navParams() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(56), 1);
        p.setMargins(dp(3), 0, dp(3), 0);
        return p;
    }
    private LinearLayout.LayoutParams marginParams(int w, int h, int l, int t, int r, int b) { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w,h); p.setMargins(l,t,r,b); return p; }
    private TextView text(String value, float size, int color) { TextView v = new TextView(this); v.setText(value); v.setTextSize(size); v.setTextColor(color); v.setGravity(Gravity.CENTER_VERTICAL); v.setFontFeatureSettings("tnum"); return v; }
    private ImageButton iconControl(int drawable, String description) {
        ImageButton button = new ImageButton(this);
        button.setImageResource(drawable);
        button.setContentDescription(description);
        button.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        button.setBackgroundResource(R.drawable.transport_button_background);
        return button;
    }
    private ImageButton actionIconButton() {
        ImageButton button = new ImageButton(this);
        button.setBackgroundResource(R.drawable.transport_button_background);
        button.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        return button;
    }
    private View navIconButton(android.graphics.drawable.Drawable icon, String label, View.OnClickListener click) {
        FrameLayout box = new FrameLayout(this); box.setForegroundGravity(Gravity.CENTER); box.setBackgroundResource(R.drawable.button_background); box.setContentDescription(label); box.setOnClickListener(click);
        box.setFocusable(true);
        ImageView image = new ImageView(this); image.setImageDrawable(icon); image.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        boolean utilityIcon = "Apps".equals(label) || "Settings".equals(label);
        if (utilityIcon) image.setImageTintList(android.content.res.ColorStateList.valueOf(textColor));
        int iconSize = utilityIcon ? dp(38) : dp(30);
        FrameLayout.LayoutParams imageParams = new FrameLayout.LayoutParams(iconSize, iconSize, Gravity.CENTER);
        box.addView(image, imageParams);
        return box;
    }
    private View shortcutNavButton(String packageName, boolean left) {
        if (packageName == null || packageName.isEmpty()) {
            return navIconButton(getDrawable(R.drawable.add_circle_24),
                left ? "왼쪽 바로가기 앱 선택" : "오른쪽 바로가기 앱 선택",
                v -> showShortcutAppPicker(left));
        }
        return navIconButton(appIcon(packageName, android.R.drawable.ic_media_play), appLabel(packageName), v -> launchPackage(packageName));
    }
    private android.graphics.drawable.Drawable appIcon(String packageName, int fallback) {
        try { return getPackageManager().getApplicationIcon(packageName); } catch (PackageManager.NameNotFoundException ignored) { return getDrawable(fallback); }
    }
    private String appLabel(String packageName) {
        if (packageName == null || packageName.isEmpty()) return "비어 있음";
        try { return getPackageManager().getApplicationLabel(getPackageManager().getApplicationInfo(packageName, 0)).toString(); }
        catch (PackageManager.NameNotFoundException ignored) { return packageName; }
    }
    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
    private void applySystemBarInsets(View root, int leftDp, int topDp, int rightDp, int bottomDp) {
        // Android 15 enforces edge-to-edge for targetSdk 35. Keep the player clear
        // of status/navigation bars while preserving the original visual padding.
        if (Build.VERSION.SDK_INT < 35) return;
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            Insets padding = insets.getInsets(WindowInsets.Type.systemBars()
                | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
            view.setPadding(
                dp(leftDp) + padding.left,
                dp(topDp) + padding.top,
                dp(rightDp) + padding.right,
                dp(bottomDp) + padding.bottom
            );
            return insets;
        });
        root.requestApplyInsets();
    }

    private void refreshMedia() {
        try {
            List<MediaController> sessions = sessionManager.getActiveSessions(new ComponentName(this, MediaNotificationListener.class));
            MediaController selected = selectSession(sessions);
            if (selected == null) { showIdle(); return; }
            android.media.session.MediaSession.Token selectedToken = selected.getSessionToken();
            if (!selectedToken.equals(callbackSessionToken)) {
                scrubbing = false;
                if (callbackController != null) callbackController.unregisterCallback(mediaControllerCallback);
                callbackController = selected;
                callbackSessionToken = selectedToken;
                callbackController.registerCallback(mediaControllerCallback, handler);
            }
            currentController = selected;
            MediaMetadata meta = selected.getMetadata(); PlaybackState state = selected.getPlaybackState();
            String title = meta == null ? null : meta.getString(MediaMetadata.METADATA_KEY_TITLE);
            String artist = meta == null ? null : meta.getString(MediaMetadata.METADATA_KEY_ARTIST);
            updateSpotifyTrack(selected, meta, title, artist);
            updateYouTubeMusicTrack(selected, meta, title, artist);
            titleView.setTextColor(textColor);
            updateTitle(title == null || title.isEmpty() ? "Playing audio" : title);
            artistView.setText(artist == null || artist.isEmpty() ? selected.getPackageName() : artist);
            updateNavigationHighlight(selected.getPackageName());
            Bitmap art = meta == null ? null : meta.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
            if (art == null && meta != null) art = meta.getBitmap(MediaMetadata.METADATA_KEY_ART);
            if (art != null) coverView.setImageBitmap(art); else coverView.setImageResource(R.drawable.cover_placeholder);
            loadFullResolutionAlbumArt(meta);
            long duration = meta == null ? 0 : meta.getLong(MediaMetadata.METADATA_KEY_DURATION);
            durationMs = Math.max(0, duration);
            if (durationMs == 0) scrubbing = false;
            seekBar.setEnabled(durationMs > 0);
            seekBar.setMax((int)Math.min(Integer.MAX_VALUE, Math.max(duration, 1)));
            durationView.setText(durationMs > 0 ? time(durationMs) : "—");
            positionKnown = state != null && state.getPosition() >= 0;
            updateTransportButtons(true);
            lastPosition = positionKnown ? state.getPosition() : 0;
            lastUpdate = state == null || state.getLastPositionUpdateTime() <= 0
                ? SystemClock.elapsedRealtime() : state.getLastPositionUpdateTime();
            playbackSpeed = state == null || Float.isNaN(state.getPlaybackSpeed()) || Float.isInfinite(state.getPlaybackSpeed())
                ? 1f : state.getPlaybackSpeed();
            playing = state != null && state.getState() == PlaybackState.STATE_PLAYING;
            applyScreenAwakePreference();
            updateCustomActions(selected, playing);
            playButton.setPlaying(playing);
            playButton.setContentDescription(playing ? "일시정지" : "재생");
            updateProgress();
        } catch (SecurityException e) { showIdle(); }
    }

    private MediaController selectSession(List<MediaController> sessions) {
        if (sessions == null || sessions.isEmpty()) return null;
        MediaController pausedTrack = null;
        Set<String> selectedApps = selectedMusicPackages();
        for (MediaController c : sessions) {
            if (!selectedApps.contains(c.getPackageName())) continue;
            PlaybackState s = c.getPlaybackState();
            int state = s == null ? PlaybackState.STATE_NONE : s.getState();
            MediaMetadata meta = c.getMetadata();
            String title = meta == null ? null : meta.getString(MediaMetadata.METADATA_KEY_TITLE);
            boolean hasTrack = title != null && !title.trim().isEmpty();
            if (hasTrack && state == PlaybackState.STATE_PLAYING) return c;
            if (hasTrack && state != PlaybackState.STATE_NONE && pausedTrack == null) pausedTrack = c;
        }
        // A paused, real track is still useful to display. An idle app session is not.
        return pausedTrack;
    }

    private void showIdle() {
        scrubbing = false;
        seekBar.setEnabled(false);
        playButton.setPlaying(false);
        playButton.setContentDescription("음악 앱 열기");
        if (callbackController != null) callbackController.unregisterCallback(mediaControllerCallback);
        callbackController = null;
        callbackSessionToken = null;
        currentController = null;
        albumArtUri = null;
        playing = false;
        positionKnown = false;
        updateTransportButtons(false);
        applyScreenAwakePreference();
        updateTitle("No music playing");
        titleView.setTextColor(mutedColor);
        artistView.setText("");
        updateNavigationHighlight(null);
        if (customActions != null) customActions.setVisibility(View.GONE);
        coverView.setImageResource(R.drawable.cover_placeholder);
        seekBar.setProgress(0);
        seekBar.setMax(1);
        elapsedView.setText("0:00");
        durationView.setText("—");
    }
    private void updateProgress() {
        if (scrubbing) return;
        long position = playbackPosition();
        seekBar.setProgress((int)Math.min(position, seekBar.getMax()));
        elapsedView.setText(time(position));
    }

    private long playbackPosition() {
        long pos = lastPosition;
        if (positionKnown && playing) pos += Math.round(Math.max(0L, SystemClock.elapsedRealtime() - lastUpdate) * (double) playbackSpeed);
        pos = Math.max(0, pos);
        if (durationMs > 0) pos = Math.min(pos, durationMs);
        return pos;
    }
    private void updateTitle(String value) {
        if (value.equals(displayedTitle)) return;
        displayedTitle = value;
        titleView.setText(value);
    }
    private void loadFullResolutionAlbumArt(MediaMetadata metadata) {
        if (metadata == null) return;
        String uri = metadata.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI);
        if (uri == null || uri.isEmpty()) uri = metadata.getString(MediaMetadata.METADATA_KEY_ART_URI);
        if (uri == null || uri.isEmpty() || uri.equals(albumArtUri)) return;
        albumArtUri = uri;
        final String expectedUri = uri;
        albumArtExecutor.execute(() -> {
            Bitmap bitmap = decodeAlbumArt(expectedUri);
            if (bitmap != null) handler.post(() -> {
                if (expectedUri.equals(albumArtUri) && coverView != null) coverView.setImageBitmap(bitmap);
            });
        });
    }
    private Bitmap decodeAlbumArt(String value) {
        try (InputStream stream = openAlbumArtStream(value)) {
            return stream == null ? null : BitmapFactory.decodeStream(stream);
        } catch (Exception ignored) { return null; }
    }
    private InputStream openAlbumArtStream(String value) throws Exception {
        Uri uri = Uri.parse(value);
        String scheme = uri.getScheme();
        if ("http".equals(scheme) || "https".equals(scheme)) {
            URLConnection connection = new URL(value).openConnection();
            connection.setConnectTimeout(6000); connection.setReadTimeout(8000);
            return connection.getInputStream();
        }
        return getContentResolver().openInputStream(uri);
    }
    private String time(long ms) { long seconds = Math.max(0, ms / 1000); return String.format(Locale.US, "%d:%02d", seconds / 60, seconds % 60); }
    private void controlPlayPause() { if (currentController == null) { launchPackage(defaultMusicPackage()); return; } if (playing) currentController.getTransportControls().pause(); else currentController.getTransportControls().play(); handler.postDelayed(this::refreshMedia, 250); }
    private void controlPrevious() { sendMediaButton(KeyEvent.KEYCODE_MEDIA_PREVIOUS); }
    private void controlNext() { sendMediaButton(KeyEvent.KEYCODE_MEDIA_NEXT); }
    private void sendMediaButton(int keyCode) {
        if (currentController == null) return;
        // Samsung Music reacts to media-button events more reliably than its legacy skip commands.
        currentController.dispatchMediaButtonEvent(new KeyEvent(KeyEvent.ACTION_DOWN, keyCode));
        currentController.dispatchMediaButtonEvent(new KeyEvent(KeyEvent.ACTION_UP, keyCode));
        handler.postDelayed(this::refreshMedia, 350);
    }
    private void updateCustomActions(MediaController controller, boolean isPlaying) {
        if (customActions == null) return;
        String packageName = controller.getPackageName();
        boolean spotify = SPOTIFY.equals(packageName);
        boolean youtubeMusic = YOUTUBE_MUSIC.equals(packageName);
        boolean selectedMusicApp = selectedMusicPackages().contains(packageName);
        // A paused session still owns the current track and its useful custom actions.
        if (!selectedMusicApp || !supportsCustomActions(packageName)) { customActions.setVisibility(View.GONE); return; }

        PlaybackState.CustomAction first;
        PlaybackState.CustomAction second;
        String firstLabel;
        String secondLabel;
        if (spotify) {
            first = findCustomAction(controller, "컬렉션", "library"); second = findCustomAction(controller, "라디오", "radio");
            firstLabel = "Add to library"; secondLabel = "Start radio";
        } else if (youtubeMusic) {
            first = findYouTubeMusicLikeAction(controller);
            second = findCustomAction(controller, "반복", "repeat", "リピート");
            firstLabel = "좋아요"; secondLabel = "반복";
        } else {
            first = findCustomAction(controller, "셔플", "shuffle", "순서대로", "랜덤", "무작위");
            second = findCustomAction(controller, "반복", "repeat", "리피트");
            firstLabel = "Shuffle"; secondLabel = "Repeat";
        }
        // A half-populated pair is confusing: show special controls only if both actions exist.
        if (first == null || second == null) { customActions.setVisibility(View.GONE); return; }
        boolean shuffleEnabled = !spotify && !youtubeMusic
            && resolveToggleState(first, Boolean.TRUE.equals(shuffleEnabledByPackage.get(packageName)), true);
        boolean repeatEnabled = !spotify
            && resolveToggleState(second, Boolean.TRUE.equals(repeatEnabledByPackage.get(packageName)), false);
        if (!spotify && !youtubeMusic) shuffleEnabledByPackage.put(packageName, shuffleEnabled);
        if (!spotify) repeatEnabledByPackage.put(packageName, repeatEnabled);
        int firstIcon = spotify
            ? (spotifyLiked ? R.drawable.check_circle_24 : R.drawable.add_circle_24)
            : youtubeMusic
                ? (youtubeMusicLiked ? R.drawable.favorite_24 : R.drawable.favorite_border_24)
                : (shuffleEnabled ? R.drawable.shuffle_on_24 : R.drawable.shuffle_24);
        setCustomActionButton(firstCustomAction, first, firstIcon, firstLabel);
        int secondIcon = spotify ? R.drawable.playlist_play_24 : (repeatEnabled ? R.drawable.repeat_on_24 : R.drawable.repeat_24);
        setCustomActionButton(secondCustomAction, second, secondIcon, secondLabel);
        customActions.setVisibility(View.VISIBLE);
    }
    private boolean supportsCustomActions(String packageName) {
        return SPOTIFY.equals(packageName)
            || SAMSUNG_MUSIC.equals(packageName)
            || YOUTUBE_MUSIC.equals(packageName)
            || MELON.equals(packageName)
            || GENIE.equals(packageName)
            || BUGS.equals(packageName);
    }
    private PlaybackState.CustomAction findCustomAction(MediaController controller, String... nameParts) {
        PlaybackState state = controller.getPlaybackState();
        if (state == null || state.getCustomActions() == null) return null;
        for (PlaybackState.CustomAction action : state.getCustomActions()) {
            CharSequence name = action.getName();
            if (name == null) continue;
            String displayName = name.toString().toLowerCase(Locale.ROOT);
            for (String part : nameParts) if (displayName.contains(part.toLowerCase(Locale.ROOT))) return action;
        }
        return null;
    }
    private PlaybackState.CustomAction findYouTubeMusicLikeAction(MediaController controller) {
        PlaybackState state = controller.getPlaybackState();
        if (state == null || state.getCustomActions() == null) return null;
        for (PlaybackState.CustomAction action : state.getCustomActions()) {
            CharSequence label = action.getName();
            if (label == null) continue;
            String name = label.toString().toLowerCase(Locale.ROOT);
            if (name.contains("싫어요") || name.contains("dislike") || name.contains("thumbs down") || name.contains("低く評価")) continue;
            if (name.contains("좋아요") || name.contains("like") || name.contains("thumbs up") || name.contains("高く評価")) return action;
        }
        return null;
    }
    private void setCustomActionButton(ImageButton button, PlaybackState.CustomAction action, int icon, String description) {
        button.setImageResource(icon); button.setContentDescription(description); button.setTag(action); button.setEnabled(action != null); button.setAlpha(action == null ? .35f : 1f);
    }
    private void sendCurrentCustomAction(View button) {
        if (currentController == null || !(button.getTag() instanceof PlaybackState.CustomAction)) return;
        PlaybackState.CustomAction action = (PlaybackState.CustomAction) button.getTag();
        currentController.getTransportControls().sendCustomAction(action.getAction(), action.getExtras());
        if (SPOTIFY.equals(currentController.getPackageName()) && button == firstCustomAction) {
            spotifyLiked = !spotifyLiked;
            firstCustomAction.setImageResource(spotifyLiked ? R.drawable.check_circle_24 : R.drawable.add_circle_24);
        }
        String packageName = currentController.getPackageName();
        if (YOUTUBE_MUSIC.equals(packageName) && button == firstCustomAction) {
            youtubeMusicLiked = !youtubeMusicLiked;
            firstCustomAction.setImageResource(youtubeMusicLiked ? R.drawable.favorite_24 : R.drawable.favorite_border_24);
        } else if (!SPOTIFY.equals(packageName) && !YOUTUBE_MUSIC.equals(packageName) && button == firstCustomAction) {
            boolean enabled = !Boolean.TRUE.equals(shuffleEnabledByPackage.get(packageName));
            shuffleEnabledByPackage.put(packageName, enabled);
            firstCustomAction.setImageResource(enabled ? R.drawable.shuffle_on_24 : R.drawable.shuffle_24);
        }
        if (!SPOTIFY.equals(packageName) && button == secondCustomAction) {
            boolean enabled = !Boolean.TRUE.equals(repeatEnabledByPackage.get(packageName));
            repeatEnabledByPackage.put(packageName, enabled);
            secondCustomAction.setImageResource(enabled ? R.drawable.repeat_on_24 : R.drawable.repeat_24);
        }
        handler.postDelayed(this::refreshMedia, 300);
    }
    private void updateSpotifyTrack(MediaController controller, MediaMetadata meta, String title, String artist) {
        if (!SPOTIFY.equals(controller.getPackageName())) return;
        String mediaId = meta == null ? null : meta.getString(MediaMetadata.METADATA_KEY_MEDIA_ID);
        String key = mediaId == null || mediaId.isEmpty() ? String.valueOf(title) + "\u0000" + String.valueOf(artist) : mediaId;
        if (!key.equals(spotifyTrackKey)) {
            spotifyTrackKey = key;
            spotifyLiked = isAlreadySaved(controller);
        }
    }
    private boolean isAlreadySaved(MediaController controller) {
        PlaybackState state = controller.getPlaybackState();
        if (state == null || state.getCustomActions() == null) return false;
        for (PlaybackState.CustomAction action : state.getCustomActions()) {
            CharSequence name = action.getName();
            if (name != null && name.toString().contains("컬렉션") && (name.toString().contains("삭제") || name.toString().contains("제거"))) return true;
        }
        return false;
    }
    private void updateYouTubeMusicTrack(MediaController controller, MediaMetadata meta, String title, String artist) {
        if (!YOUTUBE_MUSIC.equals(controller.getPackageName())) return;
        String mediaId = meta == null ? null : meta.getString(MediaMetadata.METADATA_KEY_MEDIA_ID);
        String key = mediaId == null || mediaId.isEmpty() ? String.valueOf(title) + "\u0000" + String.valueOf(artist) : mediaId;
        if (!key.equals(youtubeMusicTrackKey)) {
            youtubeMusicTrackKey = key;
            PlaybackState.CustomAction like = findYouTubeMusicLikeAction(controller);
            youtubeMusicLiked = actionMeansRemoval(like);
        }
    }
    private boolean actionMeansRemoval(PlaybackState.CustomAction action) {
        if (action == null || action.getName() == null) return false;
        String name = action.getName().toString().toLowerCase(Locale.ROOT);
        return name.contains("취소") || name.contains("제거") || name.contains("삭제")
            || name.contains("unlike") || name.contains("remove") || name.contains("取り消");
    }
    private boolean resolveToggleState(PlaybackState.CustomAction action, boolean fallback, boolean shuffle) {
        if (action == null || action.getName() == null) return fallback;
        String name = action.getName().toString().toLowerCase(Locale.ROOT);
        if (name.contains("off") || name.contains("해제") || name.contains("사용 안함")
            || name.contains("꺼짐") || name.contains("끄기") || name.contains("オフ")
            || (shuffle && name.contains("순서대로"))) return false;
        if (name.contains("on") || name.contains("켜짐") || name.contains("켜기")
            || name.contains("전체") || name.contains("모두") || name.contains("한 곡")
            || name.contains("한곡") || name.contains("one") || name.contains("all")
            || name.contains("オン") || (shuffle && (name.contains("랜덤") || name.contains("무작위")))) return true;
        return fallback;
    }
    private void seekBy(long deltaMs) {
        if (!positionKnown) return;
        seekTo(playbackPosition() + deltaMs);
    }

    private void seekTo(long position) {
        if (currentController == null) return;
        long target = Math.max(0, position);
        if (durationMs > 0) target = Math.min(target, durationMs);
        currentController.getTransportControls().seekTo(target);
        positionKnown = true;
        updateTransportButtons(true);
        lastPosition = target;
        lastUpdate = SystemClock.elapsedRealtime();
        updateProgress();
    }

    private void updateTransportButtons(boolean hasSession) {
        setTransportEnabled(previousButton, hasSession);
        setTransportEnabled(nextButton, hasSession);
        setTransportEnabled(rewindButton, hasSession && positionKnown);
        setTransportEnabled(forwardButton, hasSession && positionKnown);
    }
    private void setTransportEnabled(ImageButton button, boolean enabled) {
        button.setEnabled(enabled);
        button.setAlpha(enabled ? 1f : .38f);
    }

    private void updateNavigationHighlight(String activePackage) {
        updateNavigationButton(spotifyNav, activePackage != null && activePackage.equals(leftShortcutPackage()));
        updateNavigationButton(samsungMusicNav, activePackage != null && activePackage.equals(rightShortcutPackage()));
    }
    private void updateNavigationButton(View button, boolean active) {
        if (button == null || button.isSelected() == active) return;
        button.setSelected(active);
        button.setBackgroundResource(active ? R.drawable.button_active_background : R.drawable.button_background);
    }

    private void launchPackage(String pkg) { Intent i = getPackageManager().getLaunchIntentForPackage(pkg); if (i == null) { Toast.makeText(this, "앱을 찾을 수 없습니다", Toast.LENGTH_SHORT).show(); return; } startActivity(i); }
    private void launchCurrentMusicApp() {
        launchPackage(currentController == null ? defaultMusicPackage() : currentController.getPackageName());
    }
    private Set<String> selectedMusicPackages() {
        Set<String> saved = preferences.getStringSet(PREF_MUSIC_APPS, null);
        if (saved != null) return new HashSet<>(saved);
        Set<String> defaults = new HashSet<>();
        defaults.add(SPOTIFY);
        defaults.add(SAMSUNG_MUSIC);
        defaults.add(YOUTUBE_MUSIC);
        defaults.add(MELON);
        defaults.add(GENIE);
        defaults.add(BUGS);
        return defaults;
    }
    private String defaultMusicPackage() {
        Set<String> selected = selectedMusicPackages();
        if (selected.contains(SAMSUNG_MUSIC)) return SAMSUNG_MUSIC;
        if (selected.contains(SPOTIFY)) return SPOTIFY;
        for (String packageName : selected) return packageName;
        return SAMSUNG_MUSIC;
    }
    private String leftShortcutPackage() { return preferences.getString(PREF_SHORTCUT_LEFT, null); }
    private String rightShortcutPackage() { return preferences.getString(PREF_SHORTCUT_RIGHT, null); }
    private void showApps() {
        if (showingApps) return;
        Intent intent = new Intent(Intent.ACTION_MAIN); intent.addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> apps = getPackageManager().queryIntentActivities(intent, 0);
        ArrayList<ResolveInfo> usable = new ArrayList<>();
        boolean hideGboard = preferences.getBoolean("hide_gboard", true);
        for (ResolveInfo app : apps) {
            String packageName = app.activityInfo.packageName;
            if (!packageName.equals(getPackageName()) && !(hideGboard && "com.google.android.inputmethod.latin".equals(packageName))) usable.add(app);
        }
        Collections.sort(usable, (a, b) -> a.loadLabel(getPackageManager()).toString().compareToIgnoreCase(b.loadLabel(getPackageManager()).toString()));
        AppDrawerAdapter adapter = new AppDrawerAdapter(usable);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setFocusableInTouchMode(true);
        root.setPadding(dp(16), dp(12), dp(16), dp(16));
        root.setBackgroundColor(backgroundColor);
        applySystemBarInsets(root, 16, 12, 16, 16);
        LinearLayout header = new LinearLayout(this); header.setGravity(Gravity.CENTER_VERTICAL);
        TextView heading = text("앱", 25, textColor);
        heading.setTypeface(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD);
        ImageButton close = iconControl(R.drawable.close_24, "닫기");
        close.setOnClickListener(v -> showHome());
        header.addView(heading, new LinearLayout.LayoutParams(0, dp(58), 1)); header.addView(close, new LinearLayout.LayoutParams(dp(58), dp(58)));
        root.addView(header);

        EditText search = new EditText(this);
        search.setHint("앱 이름 검색");
        search.setHintTextColor(mutedColor);
        search.setTextColor(textColor);
        search.setTextSize(16);
        search.setSingleLine(true);
        search.setMinHeight(dp(48));
        search.setPadding(dp(12), dp(8), dp(12), dp(8));
        search.setBackgroundResource(R.drawable.app_search_background);
        root.addView(search, marginParams(-1, -2, 0, dp(8), 0, dp(12)));

        TextView empty = text("표시할 앱이 없습니다", 14, mutedColor);
        empty.setGravity(Gravity.CENTER);
        empty.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        empty.setVisibility(usable.isEmpty() ? View.VISIBLE : View.GONE);
        root.addView(empty, new LinearLayout.LayoutParams(-1, dp(56)));

        GridView grid = new GridView(this);
        int availableWidthDp = getResources().getConfiguration().screenWidthDp - 32;
        grid.setNumColumns(Math.max(2, Math.min(6, availableWidthDp / 88)));
        grid.setVerticalSpacing(dp(8));
        grid.setHorizontalSpacing(dp(8));
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        grid.setAdapter(adapter);
        root.addView(grid, new LinearLayout.LayoutParams(-1, 0, 1));
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence text, int start, int before, int count) {
                String query = text.toString().trim();
                adapter.filter(query);
                empty.setText(query.isEmpty() ? "표시할 앱이 없습니다" : "검색 결과가 없습니다");
                empty.setVisibility(adapter.getCount() == 0 ? View.VISIBLE : View.GONE);
                grid.setSelection(0);
            }
            @Override public void afterTextChanged(Editable text) {}
        });
        showingApps = true;
        appsView = root;
        setContentView(root);
        root.requestFocus();
        root.post(() -> {
            int offset = Math.max(root.getHeight(), getResources().getDisplayMetrics().heightPixels);
            root.setTranslationY(offset);
            root.animate().translationY(0).setDuration(280).setInterpolator(new DecelerateInterpolator()).start();
        });
    }

    private void showHome() {
        if (!showingApps || appsView == null) { showingApps = false; setContentView(homeView); refreshMedia(); return; }
        View closingView = appsView;
        InputMethodManager keyboard = getSystemService(InputMethodManager.class);
        if (keyboard != null) keyboard.hideSoftInputFromWindow(closingView.getWindowToken(), 0);
        int offset = Math.max(closingView.getHeight(), getResources().getDisplayMetrics().heightPixels);
        closingView.animate().translationY(offset).setDuration(190).setInterpolator(new AccelerateInterpolator()).withEndAction(() -> {
            if (appsView != closingView) return;
            showingApps = false;
            appsView = null;
            setContentView(homeView);
            refreshMedia();
        }).start();
    }

    private final class AppDrawerAdapter extends BaseAdapter {
        private final List<ResolveInfo> apps;
        private final Map<ResolveInfo, String> names = new HashMap<>();
        private final List<ResolveInfo> visibleApps;

        AppDrawerAdapter(List<ResolveInfo> apps) {
            this.apps = apps;
            for (ResolveInfo app : apps) names.put(app, app.loadLabel(getPackageManager()).toString());
            visibleApps = new ArrayList<>(apps);
        }
        void filter(String query) {
            String match = query.toLowerCase(Locale.ROOT);
            visibleApps.clear();
            for (ResolveInfo app : apps) {
                if (names.get(app).toLowerCase(Locale.ROOT).contains(match)) visibleApps.add(app);
            }
            notifyDataSetChanged();
        }
        @Override public int getCount() { return visibleApps.size(); }
        @Override public ResolveInfo getItem(int position) { return visibleApps.get(position); }
        @Override public long getItemId(int position) { return position; }
        @Override public View getView(int position, View convertView, ViewGroup parent) {
            AppTile tile = convertView instanceof AppTile ? (AppTile) convertView : new AppTile();
            ResolveInfo info = getItem(position);
            tile.bind(info, names.get(info));
            return tile;
        }
    }

    private final class AppTile extends LinearLayout {
        private final ImageView icon;
        private final TextView caption;

        AppTile() {
            super(LauncherActivity.this);
            setOrientation(VERTICAL);
            setGravity(Gravity.CENTER);
            setPadding(dp(4), dp(10), dp(4), dp(8));
            setBackgroundResource(R.drawable.button_background);
            icon = new ImageView(getContext());
            icon.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            addView(icon, marginParams(dp(36), dp(36), 0, 0, 0, dp(6)));
            caption = text("", 12, textColor);
            caption.setGravity(Gravity.CENTER);
            caption.setLines(2);
            caption.setEllipsize(TextUtils.TruncateAt.END);
            caption.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            addView(caption, new LinearLayout.LayoutParams(-1, -2));
        }

        void bind(ResolveInfo app, String title) {
            icon.setImageDrawable(app.loadIcon(getPackageManager()));
            caption.setText(title);
            setContentDescription(title);
            setOnClickListener(v -> {
                Intent launch = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                    .setClassName(app.activityInfo.packageName, app.activityInfo.name);
                startActivity(launch);
                showHome();
            });
        }
    }
    private void showSettings() {
        String homeAction = isPlayerHome() ? "기본 런처로 되돌리기" : "Player Home을 기본 런처로 사용";
        String[] options = { homeAction, "하단 바로가기 설정", "음악 앱 선택", "화면 커스터마이징", "현재 곡 표시 권한 (알림 접근)", "Android 시스템 설정" };
        new AlertDialog.Builder(this).setTitle("V30 Player Home").setItems(options, (d, which) -> {
            if (which == 0) changeHomeLauncher();
            else if (which == 1) showShortcutSettings();
            else if (which == 2) showMusicAppPicker();
            else if (which == 3) showCustomization();
            else if (which == 4) startActivity(new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"));
            else startActivity(new Intent(Settings.ACTION_SETTINGS));
        }).setNegativeButton("닫기", null).show();
    }
    private void showShortcutSettings() {
        String[] options = {
            "왼쪽 바로가기 · " + appLabel(leftShortcutPackage()),
            "오른쪽 바로가기 · " + appLabel(rightShortcutPackage())
        };
        new AlertDialog.Builder(this).setTitle("하단 바로가기 설정").setItems(options, (d, which) -> showShortcutAppPicker(which == 0)).setNegativeButton("닫기", null).show();
    }
    private void showShortcutAppPicker(boolean left) {
        Intent launcherIntent = new Intent(Intent.ACTION_MAIN); launcherIntent.addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> allApps = getPackageManager().queryIntentActivities(launcherIntent, 0);
        ArrayList<ResolveInfo> candidates = new ArrayList<>();
        for (ResolveInfo app : allApps) if (!getPackageName().equals(app.activityInfo.packageName)) candidates.add(app);
        Collections.sort(candidates, (a, b) -> a.loadLabel(getPackageManager()).toString().compareToIgnoreCase(b.loadLabel(getPackageManager()).toString()));
        String[] labels = new String[candidates.size()];
        String current = left ? leftShortcutPackage() : rightShortcutPackage();
        int checked = -1;
        for (int i = 0; i < candidates.size(); i++) {
            labels[i] = candidates.get(i).loadLabel(getPackageManager()).toString();
            if (Objects.equals(current, candidates.get(i).activityInfo.packageName)) checked = i;
        }
        new AlertDialog.Builder(this).setTitle(left ? "왼쪽 바로가기 앱" : "오른쪽 바로가기 앱")
            .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                String packageName = candidates.get(which).activityInfo.packageName;
                preferences.edit().putString(left ? PREF_SHORTCUT_LEFT : PREF_SHORTCUT_RIGHT, packageName).apply();
                dialog.dismiss();
                rebuildHome();
            })
            .setNeutralButton("비우기", (dialog, which) -> {
                preferences.edit().remove(left ? PREF_SHORTCUT_LEFT : PREF_SHORTCUT_RIGHT).apply();
                rebuildHome();
            })
            .setNegativeButton("취소", null)
            .show();
    }
    private void showMusicAppPicker() {
        Intent launcherIntent = new Intent(Intent.ACTION_MAIN); launcherIntent.addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> allApps = getPackageManager().queryIntentActivities(launcherIntent, 0);
        ArrayList<ResolveInfo> candidates = new ArrayList<>();
        for (ResolveInfo app : allApps) if (!getPackageName().equals(app.activityInfo.packageName)) candidates.add(app);
        Collections.sort(candidates, (a, b) -> a.loadLabel(getPackageManager()).toString().compareToIgnoreCase(b.loadLabel(getPackageManager()).toString()));

        String[] labels = new String[candidates.size()];
        boolean[] checked = new boolean[candidates.size()];
        Set<String> selected = selectedMusicPackages();
        for (int i = 0; i < candidates.size(); i++) {
            ResolveInfo app = candidates.get(i);
            labels[i] = app.loadLabel(getPackageManager()).toString();
            checked[i] = selected.contains(app.activityInfo.packageName);
        }
        new AlertDialog.Builder(this)
            .setTitle("음악 앱 선택")
            .setMultiChoiceItems(labels, checked, null)
            .setPositiveButton("저장", (dialog, which) -> {
                android.content.DialogInterface listDialog = dialog;
                AlertDialog alert = (AlertDialog) listDialog;
                ListView list = alert.getListView();
                Set<String> next = new HashSet<>();
                for (int i = 0; i < candidates.size(); i++) if (list.isItemChecked(i)) next.add(candidates.get(i).activityInfo.packageName);
                preferences.edit().putStringSet(PREF_MUSIC_APPS, next).apply();
                refreshMedia();
            })
            .setNegativeButton("취소", null)
            .show();
    }
    private boolean isPlayerHome() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            RoleManager manager = getSystemService(RoleManager.class);
            if (manager != null && manager.isRoleAvailable(RoleManager.ROLE_HOME)) return manager.isRoleHeld(RoleManager.ROLE_HOME);
        }
        Intent home = new Intent(Intent.ACTION_MAIN); home.addCategory(Intent.CATEGORY_HOME);
        ResolveInfo resolved = getPackageManager().resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY);
        return resolved != null && getPackageName().equals(resolved.activityInfo.packageName);
    }
    private void changeHomeLauncher() {
        if (!isPlayerHome()) { requestHomeRole(); return; }
        // Android does not let an app silently relinquish HOME. This opens the system selector.
        openHomeSettings();
    }
    private void showCustomization() {
        String corner = cornerLabel(preferences.getFloat("cover_corner", 0f));
        String awake = preferences.getBoolean("keep_awake", false) ? "켜짐" : "꺼짐";
        String gboard = preferences.getBoolean("hide_gboard", true) ? "숨김" : "표시";
        String[] options = {
            "앨범 커버 라운딩 · " + corner,
            "음악 재생 중 화면 유지 · " + awake,
            "Apps에서 Gboard · " + gboard
        };
        new AlertDialog.Builder(this).setTitle("화면 커스터마이징").setItems(options, (d, which) -> {
            if (which == 0) showCornerPicker();
            else if (which == 1) {
                preferences.edit().putBoolean("keep_awake", !preferences.getBoolean("keep_awake", false)).apply();
                applyScreenAwakePreference();
            } else {
                preferences.edit().putBoolean("hide_gboard", !preferences.getBoolean("hide_gboard", true)).apply();
            }
        }).setNegativeButton("닫기", null).show();
    }
    private void showCornerPicker() {
        String[] labels = { "없음", "살짝 · 12dp", "부드럽게 · 18dp", "크게 · 28dp" };
        float[] values = { 0f, 12f, 18f, 28f };
        float current = preferences.getFloat("cover_corner", 0f);
        int checked = current == 0f ? 0 : current <= 12f ? 1 : current <= 18f ? 2 : 3;
        new AlertDialog.Builder(this).setTitle("앨범 커버 라운딩").setSingleChoiceItems(labels, checked, (d, which) -> {
            preferences.edit().putFloat("cover_corner", values[which]).apply();
            rebuildHome(); d.dismiss();
        }).setNegativeButton("취소", null).show();
    }
    private String cornerLabel(float corner) {
        if (corner == 0f) return "없음";
        return Math.round(corner) + "dp";
    }
    private void applyScreenAwakePreference() {
        if (preferences != null && playing && preferences.getBoolean("keep_awake", false)) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }
    private void rebuildHome() { homeView = buildHome(); setContentView(homeView); refreshMedia(); }
    private void requestHomeRole() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            RoleManager manager = getSystemService(RoleManager.class);
            if (manager != null && manager.isRoleAvailable(RoleManager.ROLE_HOME) && !manager.isRoleHeld(RoleManager.ROLE_HOME)) {
                startActivityForResult(manager.createRequestRoleIntent(RoleManager.ROLE_HOME), 6);
                return;
            }
        }
        openHomeSettings();
    }
    private void openHomeSettings() {
        try { startActivity(new Intent(Settings.ACTION_HOME_SETTINGS)); }
        catch (ActivityNotFoundException ignored) { startActivity(new Intent(Settings.ACTION_SETTINGS)); }
    }
}
