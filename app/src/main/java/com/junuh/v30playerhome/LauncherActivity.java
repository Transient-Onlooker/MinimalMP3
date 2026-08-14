package com.junuh.v30playerhome;

import android.annotation.SuppressLint;
import android.app.*;
import android.app.role.RoleManager;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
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
    private static final int ACCENT = Color.rgb(155, 255, 178);
    private static final int TEXT = Color.rgb(238, 244, 239);
    private static final int MUTED = Color.rgb(152, 166, 156);

    private final Handler handler = new Handler(Looper.getMainLooper());
    private TextView titleView, artistView, elapsedView, durationView, playButton;
    private SquareAlbumArtView coverView;
    private View spotifyNav, samsungMusicNav, customActions;
    private ImageButton firstCustomAction, secondCustomAction;
    private SeekBar seekBar;
    private MediaSessionManager sessionManager;
    private MediaController currentController;
    private long lastPosition, lastUpdate;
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
        getWindow().setStatusBarColor(Color.BLACK);
        getWindow().setNavigationBarColor(Color.BLACK);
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
        albumArtExecutor.shutdownNow();
        try { unregisterReceiver(mediaReceiver); } catch (Exception ignored) { }
        super.onDestroy();
    }

    private View buildHome() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(24), dp(12), dp(24), dp(18));
        root.setBackgroundColor(Color.BLACK);
        applySystemBarInsets(root, 24, 12, 24, 18);

        Space gap = new Space(this); root.addView(gap, new LinearLayout.LayoutParams(1, dp(12)));
        coverView = new SquareAlbumArtView(this); coverView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        coverView.setCornerRadiusDp(preferences.getFloat("cover_corner", 18f));
        coverView.setImageResource(com.junuh.v30playerhome.R.drawable.cover_placeholder);
        coverView.setContentDescription("Album cover");
        coverView.setOnClickListener(v -> launchCurrentMusicApp());
        // Let the 1:1 cover use the side gutters while keeping the player content aligned below.
        LinearLayout.LayoutParams coverParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        coverParams.setMargins(-dp(24), dp(18), -dp(24), 0);
        root.addView(coverView, coverParams);

        // Reserve the open space between the cover and the compact player strip at the bottom.
        Space flexibleGap = new Space(this);
        root.addView(flexibleGap, new LinearLayout.LayoutParams(1, 0, 1));

        titleView = new SmoothMarqueeTextView(this); titleView.setText("Ready to play"); titleView.setTextSize(24); titleView.setTextColor(TEXT); titleView.setGravity(Gravity.START | Gravity.BOTTOM); titleView.setFontFeatureSettings("tnum");
        titleView.setContentDescription("현재 음악 앱 열기");
        titleView.setOnClickListener(v -> launchCurrentMusicApp());
        artistView = text("", 15, MUTED); artistView.setGravity(Gravity.START | Gravity.TOP); artistView.setSingleLine(true); artistView.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout trackText = new LinearLayout(this); trackText.setOrientation(LinearLayout.VERTICAL); trackText.setGravity(Gravity.CENTER_VERTICAL);
        trackText.addView(titleView, new LinearLayout.LayoutParams(-1, dp(36)));
        trackText.addView(artistView, new LinearLayout.LayoutParams(-1, dp(24)));

        LinearLayout actionRow = new LinearLayout(this); actionRow.setGravity(Gravity.CENTER_VERTICAL); actionRow.setPadding(0, 0, 0, 0);
        firstCustomAction = actionIconButton(); firstCustomAction.setOnClickListener(v -> sendCurrentCustomAction(firstCustomAction));
        secondCustomAction = actionIconButton(); secondCustomAction.setOnClickListener(v -> sendCurrentCustomAction(secondCustomAction));
        LinearLayout.LayoutParams actionParams = new LinearLayout.LayoutParams(dp(58), dp(60));
        actionRow.addView(firstCustomAction, actionParams);
        actionRow.addView(new Space(this), new LinearLayout.LayoutParams(dp(12), 1));
        LinearLayout.LayoutParams radioParams = new LinearLayout.LayoutParams(dp(58), dp(60));
        actionRow.addView(secondCustomAction, radioParams);
        customActions = actionRow; customActions.setVisibility(View.GONE);

        // Matches the reference: track information left, app-specific actions right, both above progress.
        LinearLayout trackRow = new LinearLayout(this); trackRow.setGravity(Gravity.CENTER_VERTICAL);
        trackRow.addView(trackText, new LinearLayout.LayoutParams(0, dp(64), 1));
        trackRow.addView(customActions, new LinearLayout.LayoutParams(dp(134), dp(64)));
        root.addView(trackRow);

        LinearLayout progress = new LinearLayout(this); progress.setGravity(Gravity.CENTER_VERTICAL);
        elapsedView = text("0:00", 12, MUTED);
        durationView = text("0:00", 12, MUTED);
        durationView.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        seekBar = new SeekBar(this); seekBar.setProgressDrawable(getDrawable(R.drawable.seek_track)); seekBar.setThumb(getDrawable(R.drawable.seek_thumb_transparent)); seekBar.setThumbOffset(0); seekBar.setPadding(0, 0, 0, 0);
        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar bar, int p, boolean fromUser) { if (fromUser) elapsedView.setText(time(p)); }
            public void onStartTrackingTouch(SeekBar bar) { }
            public void onStopTrackingTouch(SeekBar bar) { if (currentController != null) currentController.getTransportControls().seekTo(bar.getProgress()); }
        });
        progress.addView(elapsedView, new LinearLayout.LayoutParams(dp(44), dp(36)));
        progress.addView(seekBar, new LinearLayout.LayoutParams(0, dp(36), 1));
        progress.addView(durationView, new LinearLayout.LayoutParams(dp(44), dp(36)));
        root.addView(progress, new LinearLayout.LayoutParams(-1, dp(36)));

        LinearLayout controls = new LinearLayout(this); controls.setGravity(Gravity.CENTER); controls.setPadding(0, dp(2), 0, dp(14));
        ImageButton previous = iconControl(R.drawable.skip_previous_24, "이전 곡"); previous.setOnClickListener(v -> controlPrevious());
        ImageButton back10 = iconControl(R.drawable.replay_10_24, "10초 뒤로"); back10.setOnClickListener(v -> seekBy(-10000));
        playButton = flatControl("▶", 31); playButton.setContentDescription("재생 또는 일시정지"); playButton.setOnClickListener(v -> controlPlayPause());
        ImageButton forward10 = iconControl(R.drawable.forward_10_24, "10초 앞으로"); forward10.setOnClickListener(v -> seekBy(10000));
        ImageButton next = iconControl(R.drawable.skip_next_24, "다음 곡"); next.setOnClickListener(v -> controlNext());
        // Physical pixels, not dp: a deliberately subtle pull toward the center control.
        back10.setTranslationX(4f); forward10.setTranslationX(-4f);
        // Five equal zones use the full row width, so the transport controls read as one balanced set.
        controls.addView(previous, new LinearLayout.LayoutParams(0, dp(58), 1));
        controls.addView(back10, new LinearLayout.LayoutParams(0, dp(58), 1));
        controls.addView(playButton, new LinearLayout.LayoutParams(0, dp(68), 1));
        controls.addView(forward10, new LinearLayout.LayoutParams(0, dp(58), 1));
        controls.addView(next, new LinearLayout.LayoutParams(0, dp(58), 1));
        root.addView(controls);

        LinearLayout bottom = new LinearLayout(this); bottom.setGravity(Gravity.CENTER); bottom.setWeightSum(4);
        String leftShortcut = leftShortcutPackage();
        String rightShortcut = rightShortcutPackage();
        spotifyNav = shortcutNavButton(leftShortcut, true);
        samsungMusicNav = shortcutNavButton(rightShortcut, false);
        bottom.addView(spotifyNav, navParams());
        bottom.addView(samsungMusicNav, navParams());
        bottom.addView(navIconButton(getDrawable(R.drawable.apps_24), "Apps", v -> showApps()), navParams());
        bottom.addView(navIconButton(getDrawable(R.drawable.ic_settings), "Settings", v -> showSettings()), navParams());
        root.addView(bottom);
        return root;
    }

    private LinearLayout.LayoutParams navParams() {
        // Four square buttons, including their 3dp side gaps, fill the available row width.
        float screenWidthDp = getResources().getDisplayMetrics().widthPixels / getResources().getDisplayMetrics().density;
        int sidePaddingDp = 48;
        int totalGapsDp = 24;
        int size = Math.round((screenWidthDp - sidePaddingDp - totalGapsDp) / 4f);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(size), dp(size));
        p.setMargins(dp(3), 0, dp(3), 0);
        return p;
    }
    private LinearLayout.LayoutParams marginParams(int w, int h, int l, int t, int r, int b) { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w,h); p.setMargins(l,t,r,b); return p; }
    private TextView text(String value, float size, int color) { TextView v = new TextView(this); v.setText(value); v.setTextSize(size); v.setTextColor(color); v.setGravity(Gravity.CENTER_VERTICAL); v.setFontFeatureSettings("tnum"); return v; }
    private Button flatControl(String value, float size) { Button b = size == 31 ? new MorphingPlayPauseButton(this) : new Button(this); b.setText(value); b.setTextColor(TEXT); b.setTextSize(size); b.setAllCaps(false); b.setPadding(0,0,0,0); b.setMinWidth(0); b.setMinHeight(0); b.setBackgroundColor(Color.TRANSPARENT); return b; }
    private ImageButton iconControl(int drawable, String description) {
        ImageButton button = new ImageButton(this);
        button.setImageResource(drawable); button.setContentDescription(description); button.setScaleType(ImageView.ScaleType.FIT_CENTER);
        // Render at ~38dp: 80% of the previous 48dp playback glyph size.
        button.setPadding(dp(7), dp(7), dp(7), dp(7)); button.setBackgroundColor(Color.TRANSPARENT);
        return button;
    }
    private ImageButton actionIconButton() {
        ImageButton button = new ImageButton(this);
        // Render special actions at ~34dp: 90% of their former ~38dp glyph size.
        button.setBackgroundColor(Color.TRANSPARENT); button.setPadding(dp(12), dp(13), dp(12), dp(13));
        // Keeps the rendered glyph at ~48dp (twice the 24dp source), not the full touch target.
        button.setScaleType(ImageView.ScaleType.FIT_CENTER);
        return button;
    }
    private View navIconButton(android.graphics.drawable.Drawable icon, String label, View.OnClickListener click) {
        FrameLayout box = new FrameLayout(this); box.setForegroundGravity(Gravity.CENTER); box.setBackgroundResource(R.drawable.button_background); box.setContentDescription(label); box.setOnClickListener(click);
        ImageView image = new ImageView(this); image.setImageDrawable(icon); image.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        boolean utilityIcon = "Apps".equals(label) || "Settings".equals(label);
        if (utilityIcon) image.setImageTintList(android.content.res.ColorStateList.valueOf(TEXT));
        int iconSize = utilityIcon ? dp(60) : dp(34);
        FrameLayout.LayoutParams imageParams = new FrameLayout.LayoutParams(iconSize, iconSize, Gravity.CENTER);
        box.addView(image, imageParams);
        return box;
    }
    private View shortcutNavButton(String packageName, boolean left) {
        if (packageName == null || packageName.isEmpty()) {
            FrameLayout empty = new FrameLayout(this);
            empty.setBackgroundResource(R.drawable.button_background);
            empty.setContentDescription(left ? "왼쪽 바로가기 앱 선택" : "오른쪽 바로가기 앱 선택");
            empty.setOnClickListener(v -> showShortcutAppPicker(left));
            return empty;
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
            view.setPadding(
                dp(leftDp) + insets.getSystemWindowInsetLeft(),
                dp(topDp) + insets.getSystemWindowInsetTop(),
                dp(rightDp) + insets.getSystemWindowInsetRight(),
                dp(bottomDp) + insets.getSystemWindowInsetBottom()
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
            currentController = selected;
            MediaMetadata meta = selected.getMetadata(); PlaybackState state = selected.getPlaybackState();
            String title = meta == null ? null : meta.getString(MediaMetadata.METADATA_KEY_TITLE);
            String artist = meta == null ? null : meta.getString(MediaMetadata.METADATA_KEY_ARTIST);
            updateSpotifyTrack(selected, meta, title, artist);
            updateYouTubeMusicTrack(selected, meta, title, artist);
            titleView.setTextColor(TEXT);
            updateTitle(title == null || title.isEmpty() ? "Playing audio" : title);
            artistView.setText(artist == null || artist.isEmpty() ? selected.getPackageName() : artist);
            updateNavigationHighlight(selected.getPackageName());
            Bitmap art = meta == null ? null : meta.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
            if (art == null && meta != null) art = meta.getBitmap(MediaMetadata.METADATA_KEY_ART);
            if (art != null) coverView.setImageBitmap(art); else coverView.setImageResource(R.drawable.cover_placeholder);
            loadFullResolutionAlbumArt(meta);
            long duration = meta == null ? 0 : meta.getLong(MediaMetadata.METADATA_KEY_DURATION);
            seekBar.setMax((int)Math.min(Integer.MAX_VALUE, Math.max(duration, 1)));
            durationView.setText(time(duration));
            lastPosition = state == null ? 0 : state.getPosition(); lastUpdate = SystemClock.elapsedRealtime();
            playing = state != null && state.getState() == PlaybackState.STATE_PLAYING;
            applyScreenAwakePreference();
            updateCustomActions(selected, playing);
            playButton.setText(playing ? "Ⅱ" : "▶"); updateProgress();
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
            if (hasTrack && state != PlaybackState.STATE_NONE && state != PlaybackState.STATE_STOPPED && pausedTrack == null) pausedTrack = c;
        }
        // A paused, real track is still useful to display. An idle app session is not.
        return pausedTrack;
    }

    private void showIdle() {
        currentController = null; albumArtUri = null; playing = false; applyScreenAwakePreference(); updateTitle("No music playing"); titleView.setTextColor(MUTED); artistView.setText(""); updateNavigationHighlight(null); if (customActions != null) customActions.setVisibility(View.GONE); coverView.setImageResource(R.drawable.cover_placeholder); seekBar.setProgress(0); seekBar.setMax(1); elapsedView.setText("0:00"); durationView.setText("0:00"); playButton.setText("▶");
    }
    private void updateProgress() { long pos = lastPosition + (playing ? SystemClock.elapsedRealtime() - lastUpdate : 0); seekBar.setProgress((int)Math.min(pos, seekBar.getMax())); elapsedView.setText(time(pos)); }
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
            && resolveToggleState(first, shuffleEnabledByPackage.getOrDefault(packageName, false), true);
        boolean repeatEnabled = !spotify
            && resolveToggleState(second, repeatEnabledByPackage.getOrDefault(packageName, false), false);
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
            boolean enabled = !shuffleEnabledByPackage.getOrDefault(packageName, false);
            shuffleEnabledByPackage.put(packageName, enabled);
            firstCustomAction.setImageResource(enabled ? R.drawable.shuffle_on_24 : R.drawable.shuffle_24);
        }
        if (!SPOTIFY.equals(packageName) && button == secondCustomAction) {
            boolean enabled = !repeatEnabledByPackage.getOrDefault(packageName, false);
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
        if (currentController == null) return;
        long target = Math.max(0, Math.min(seekBar.getMax(), lastPosition + (playing ? SystemClock.elapsedRealtime() - lastUpdate : 0) + deltaMs));
        currentController.getTransportControls().seekTo(target); lastPosition = target; lastUpdate = SystemClock.elapsedRealtime(); updateProgress();
    }

    private void updateNavigationHighlight(String activePackage) {
        updateNavigationButton(spotifyNav, Objects.equals(leftShortcutPackage(), activePackage));
        updateNavigationButton(samsungMusicNav, Objects.equals(rightShortcutPackage(), activePackage));
    }
    private void updateNavigationButton(View button, boolean active) {
        if (button == null) return;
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

        LinearLayout root = new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL); root.setPadding(dp(20), dp(10), dp(20), dp(18)); root.setBackgroundColor(Color.BLACK); applySystemBarInsets(root, 20, 10, 20, 18);
        LinearLayout header = new LinearLayout(this); header.setGravity(Gravity.CENTER_VERTICAL);
        TextView heading = text("Apps", 25, TEXT); heading.setLetterSpacing(.03f);
        ImageButton close = new ImageButton(this); close.setImageResource(R.drawable.close_24); close.setScaleType(ImageView.ScaleType.CENTER_INSIDE); close.setPadding(dp(13), dp(13), dp(13), dp(13)); close.setBackgroundColor(Color.TRANSPARENT); close.setContentDescription("닫기"); close.setOnClickListener(v -> showHome());
        header.addView(heading, new LinearLayout.LayoutParams(0, dp(58), 1)); header.addView(close, new LinearLayout.LayoutParams(dp(58), dp(58)));
        root.addView(header);

        GridView grid = new GridView(this); grid.setNumColumns(4); grid.setVerticalSpacing(dp(10)); grid.setHorizontalSpacing(dp(10)); grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH); grid.setAdapter(new AppDrawerAdapter(usable));
        root.addView(grid, new LinearLayout.LayoutParams(-1, 0, 1));
        showingApps = true;
        appsView = root;
        setContentView(root);
        root.post(() -> {
            int offset = Math.max(root.getHeight(), getResources().getDisplayMetrics().heightPixels);
            root.setTranslationY(offset);
            root.animate().translationY(0).setDuration(280).setInterpolator(new DecelerateInterpolator()).start();
        });
    }

    private void showHome() {
        if (!showingApps || appsView == null) { showingApps = false; setContentView(homeView); refreshMedia(); return; }
        View closingView = appsView;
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
        AppDrawerAdapter(List<ResolveInfo> apps) { this.apps = apps; }
        @Override public int getCount() { return apps.size(); }
        @Override public Object getItem(int position) { return apps.get(position); }
        @Override public long getItemId(int position) { return position; }
        @Override public View getView(int position, View convertView, ViewGroup parent) {
            ResolveInfo info = apps.get(position);
            LinearLayout card = new LinearLayout(LauncherActivity.this); card.setOrientation(LinearLayout.VERTICAL); card.setGravity(Gravity.CENTER); card.setPadding(dp(4), dp(8), dp(4), dp(5)); card.setBackgroundResource(R.drawable.button_background); card.setContentDescription(info.loadLabel(getPackageManager()));
            ImageView icon = new ImageView(LauncherActivity.this); icon.setImageDrawable(info.loadIcon(getPackageManager())); icon.setScaleType(ImageView.ScaleType.CENTER_INSIDE); icon.setPadding(dp(9), 0, dp(9), 0);
            TextView label = text(info.loadLabel(getPackageManager()).toString(), 10, TEXT); label.setGravity(Gravity.CENTER); label.setMaxLines(2); label.setEllipsize(android.text.TextUtils.TruncateAt.END); label.setPadding(dp(2), dp(2), dp(2), 0);
            card.addView(icon, new LinearLayout.LayoutParams(-1, 0, 1)); card.addView(label, new LinearLayout.LayoutParams(-1, dp(29)));
            card.setOnClickListener(v -> { Intent launch = new Intent(Intent.ACTION_MAIN); launch.addCategory(Intent.CATEGORY_LAUNCHER); launch.setClassName(info.activityInfo.packageName, info.activityInfo.name); startActivity(launch); showHome(); });
            return card;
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
        String corner = cornerLabel(preferences.getFloat("cover_corner", 18f));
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
        float current = preferences.getFloat("cover_corner", 18f);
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
