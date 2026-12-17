package ua.tvbox;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.TextView;

import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.exoplayer.source.MediaSource;
import androidx.media3.ui.PlayerView;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class MainActivity extends Activity {

    private static final String PREFS = "uatv";
    private static final String KEY_LAST_URL = "last_url";
    private static final String KEY_PLAYLIST = "playlist_url";
    private static final String KEY_CATEGORY = "category";
    private static final String KEY_LAST_REFRESH = "last_refresh";
    private static final String DEFAULT_PLAYLIST = "https://iptv-org.github.io/iptv/countries/ua.m3u";
    private static final String FALLBACK_PLAYLIST =
            "https://raw.githubusercontent.com/iptv-org/iptv/master/streams/ua.m3u";
    private static final String CACHE_FILE = "playlist_cache.m3u";
    private static final String DEFAULT_UA =
            "Mozilla/5.0 (Linux; Android 9; X96 Max+) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Safari/537.36";
    private static final int MAX_RETRIES = 2;

    /** Як часто оновлювати список, поки застосунок відкритий. */
    private static final long REFRESH_INTERVAL_MS = 6L * 60 * 60 * 1000;
    /** Якщо список старший за цей час — оновити при поверненні в застосунок. */
    private static final long STALE_AFTER_MS = 3L * 60 * 60 * 1000;

    private static final String ROW_ALL = "#ALL";
    private static final String ROW_REFRESH = "#REFRESH";
    private static final String ROW_CUSTOM = "#CUSTOM";

    private final Handler handler = new Handler(Looper.getMainLooper());
    /** Усі канали з плейлиста. */
    private final List<Channel> allChannels = new ArrayList<>();
    /** Канали вибраної категорії (по ним працюють ▲▼, цифри та список). */
    private final List<Channel> visible = new ArrayList<>();
    /** Ключі рядків у режимі «Категорії». */
    private final List<String> categoryRows = new ArrayList<>();

    private SharedPreferences prefs;
    private PlayerView playerView;
    private View panel;
    private ListView listView;
    private TextView listTitle;
    private TextView infoView;
    private ArrayAdapter<String> adapter;
    private ExoPlayer player;

    private String activeCategory = null; // null = усі канали
    private boolean categoriesMode = false;
    private int current = -1; // індекс у visible
    private int retries = 0;
    private String numberBuffer = "";

    private final Runnable hideInfo = new Runnable() {
        @Override
        public void run() {
            infoView.setVisibility(View.GONE);
        }
    };

    private final Runnable retryPlayback = new Runnable() {
        @Override
        public void run() {
            if (current >= 0 && current < visible.size()) {
                startPlayback(visible.get(current));
            }
        }
    };

    private final Runnable applyNumber = new Runnable() {
        @Override
        public void run() {
            int n = 0;
            try {
                n = Integer.parseInt(numberBuffer);
            } catch (NumberFormatException ignored) {
            }
            numberBuffer = "";
            if (n >= 1 && n <= visible.size()) {
                play(n - 1);
            } else {
                showInfo("Немає каналу з таким номером", 2000);
            }
        }
    };

    private final Runnable periodicRefresh = new Runnable() {
        @Override
        public void run() {
            refreshPlaylist(false);
            handler.postDelayed(this, REFRESH_INTERVAL_MS);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(R.layout.activity_main);

        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        playerView = findViewById(R.id.player_view);
        panel = findViewById(R.id.panel);
        listView = findViewById(R.id.channel_list);
        listTitle = findViewById(R.id.list_title);
        infoView = findViewById(R.id.info);
android.widget.Button btnPrev = findViewById(R.id.btn_prev);
android.widget.Button btnList = findViewById(R.id.btn_list);
android.widget.Button btnNext = findViewById(R.id.btn_next);

btnPrev.setOnClickListener(v -> play(current - 1));
btnList.setOnClickListener(v -> showList());
btnNext.setOnClickListener(v -> play(current + 1));
        adapter = new ArrayAdapter<>(this, R.layout.item_channel, new ArrayList<String>());
        adapter.setNotifyOnChange(false);
        listView.setAdapter(adapter);
        listView.setOnItemClickListener((parent, view, position, id) -> onRowClicked(position));

        activeCategory = prefs.getString(KEY_CATEGORY, null);
        loadInitialPlaylist();
        refreshPlaylist(false);
    }

    @Override
    protected void onStart() {
        super.onStart();
        createPlayer();
        if (current >= 0 && current < visible.size()) {
            startPlayback(visible.get(current));
        } else {
            playLastOrFirst();
        }
        handler.removeCallbacks(periodicRefresh);
        handler.postDelayed(periodicRefresh, REFRESH_INTERVAL_MS);
        long age = System.currentTimeMillis() - prefs.getLong(KEY_LAST_REFRESH, 0);
        if (age > STALE_AFTER_MS) {
            refreshPlaylist(false);
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        handler.removeCallbacks(retryPlayback);
        handler.removeCallbacks(periodicRefresh);
        releasePlayer();
    }

    // ---------------------------------------------------------------- плеєр

    private void createPlayer() {
        if (player != null) {
            return;
        }
        player = new ExoPlayer.Builder(this).build();
        player.addListener(new Player.Listener() {
            @Override
            public void onPlayerError(PlaybackException error) {
                handlePlayerError();
            }

            @Override
            public void onPlaybackStateChanged(int state) {
                if (state == Player.STATE_READY) {
                    retries = 0;
                    handler.removeCallbacks(retryPlayback);
                    if (current >= 0 && current < visible.size()) {
                        showInfo((current + 1) + "  " + visible.get(current).name, 3000);
                    }
                }
            }
        });
        playerView.setPlayer(player);
    }

    private void releasePlayer() {
        if (player != null) {
            playerView.setPlayer(null);
            player.release();
            player = null;
        }
    }

    private void startPlayback(Channel ch) {
        if (player == null) {
            return;
        }
        DefaultHttpDataSource.Factory dsf = new DefaultHttpDataSource.Factory()
                .setAllowCrossProtocolRedirects(true)
                .setConnectTimeoutMs(15000)
                .setReadTimeoutMs(15000)
                .setUserAgent(ch.userAgent != null ? ch.userAgent : DEFAULT_UA);
        if (ch.referrer != null) {
            Map<String, String> headers = new HashMap<>();
            headers.put("Referer", ch.referrer);
            dsf.setDefaultRequestProperties(headers);
        }
        MediaSource source = new DefaultMediaSourceFactory(dsf).createMediaSource(MediaItem.fromUri(ch.url));
        player.setMediaSource(source);
        player.prepare();
        player.setPlayWhenReady(true);
    }

    private void play(int index) {
        if (visible.isEmpty()) {
            return;
        }
        int size = visible.size();
        index = ((index % size) + size) % size;
        current = index;
        retries = 0;
        handler.removeCallbacks(retryPlayback);
        Channel ch = visible.get(index);
        prefs.edit().putString(KEY_LAST_URL, ch.url).apply();
        showInfo((index + 1) + "  " + ch.name, 4000);
        startPlayback(ch);
    }

    private void playLastOrFirst() {
        if (visible.isEmpty()) {
            showInfo("Список каналів порожній. Відкрийте меню (OK) і оновіть список.", 0);
            return;
        }
        int index = indexOfUrl(prefs.getString(KEY_LAST_URL, null));
        play(index >= 0 ? index : 0);
    }

    private void handlePlayerError() {
        if (current < 0 || current >= visible.size()) {
            return;
        }
        if (retries < MAX_RETRIES) {
            retries++;
            showInfo("Повторне підключення… (" + retries + ")", 0);
            handler.removeCallbacks(retryPlayback);
            handler.postDelayed(retryPlayback, 2000);
        } else {
            showInfo("Канал недоступний: " + visible.get(current).name
                    + "\nОберіть інший (▲/▼ або OK)", 0);
        }
    }

    // ---------------------------------------------------------------- плейлист

    private void loadInitialPlaylist() {
        List<Channel> list = null;
        File cache = new File(getFilesDir(), CACHE_FILE);
        if (cache.exists()) {
            try (InputStream in = new FileInputStream(cache)) {
                list = M3uParser.parse(in);
            } catch (Exception ignored) {
            }
        }
        if (list == null || list.isEmpty()) {
            try (InputStream in = getAssets().open("default_playlist.m3u")) {
                list = M3uParser.parse(in);
            } catch (Exception ignored) {
            }
        }
        setChannels(list == null ? new ArrayList<Channel>() : list);
    }

    private void refreshPlaylist(final boolean manual) {
        if (manual) {
            showInfo("Оновлення списку каналів…", 0);
        }
        new Thread(new Runnable() {
            @Override
            public void run() {
                String custom = prefs.getString(KEY_PLAYLIST, null);
                String[] urls = custom != null
                        ? new String[]{custom}
                        : new String[]{DEFAULT_PLAYLIST, FALLBACK_PLAYLIST};
                List<Channel> result = null;
                byte[] okData = null;
                for (String u : urls) {
                    try {
                        byte[] data = download(u);
                        List<Channel> parsed = M3uParser.parse(new ByteArrayInputStream(data));
                        if (!parsed.isEmpty()) {
                            result = parsed;
                            okData = data;
                            break;
                        }
                    } catch (Exception ignored) {
                    }
                }
                if (okData != null) {
                    try (FileOutputStream out = new FileOutputStream(new File(getFilesDir(), CACHE_FILE))) {
                        out.write(okData);
                    } catch (Exception ignored) {
                    }
                    prefs.edit().putLong(KEY_LAST_REFRESH, System.currentTimeMillis()).apply();
                }
                final List<Channel> fresh = result;
                handler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (isFinishing()) {
                            return;
                        }
                        if (fresh == null) {
                            if (manual) {
                                showInfo("Не вдалося оновити список (перевірте інтернет)", 4000);
                            }
                        } else {
                            setChannels(fresh);
                            if (manual) {
                                showInfo("Список оновлено: " + fresh.size() + " каналів", 3000);
                            }
                        }
                    }
                });
            }
        }).start();
    }

    private byte[] download(String address) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(address).openConnection();
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(20000);
        conn.setRequestProperty("User-Agent", DEFAULT_UA);
        try {
            if (conn.getResponseCode() != 200) {
                throw new Exception("HTTP " + conn.getResponseCode());
            }
            try (InputStream in = conn.getInputStream()) {
                ByteArrayOutputStream buf = new ByteArrayOutputStream();
                byte[] chunk = new byte[16384];
                int n;
                while ((n = in.read(chunk)) > 0) {
                    buf.write(chunk, 0, n);
                }
                return buf.toByteArray();
            }
        } finally {
            conn.disconnect();
        }
    }

    private String currentUrl() {
        return (current >= 0 && current < visible.size()) ? visible.get(current).url : null;
    }

    /** Замінює список каналів, не переривая поточне відтворення. */
    private void setChannels(List<Channel> list) {
        String playingUrl = currentUrl();
        allChannels.clear();
        allChannels.addAll(list);
        applyFilter();
        current = indexOfUrl(playingUrl);
        refreshAdapter();
    }

    private void applyFilter() {
        visible.clear();
        for (Channel ch : allChannels) {
            if (activeCategory == null || activeCategory.equals(ch.category)) {
                visible.add(ch);
            }
        }
        if (visible.isEmpty() && activeCategory != null) {
            activeCategory = null;
            visible.addAll(allChannels);
        }
    }

    private int indexOfUrl(String url) {
        if (url == null) {
            return -1;
        }
        for (int i = 0; i < visible.size(); i++) {
            if (url.equals(visible.get(i).url)) {
                return i;
            }
        }
        return -1;
    }

    private int countCategory(String category) {
        int n = 0;
        for (Channel ch : allChannels) {
            if (category.equals(ch.category)) {
                n++;
            }
        }
        return n;
    }

    private void refreshAdapter() {
        adapter.clear();
        if (categoriesMode) {
            categoryRows.clear();
            listTitle.setText("Категорії");
            categoryRows.add(ROW_ALL);
            adapter.add("Усі канали  (" + allChannels.size() + ")");
            for (String cat : Categorizer.ORDER) {
                int n = countCategory(cat);
                if (n > 0) {
                    categoryRows.add(cat);
                    adapter.add(cat + "  (" + n + ")");
                }
            }
            categoryRows.add(ROW_REFRESH);
            adapter.add("⟳  Оновити список каналів");
            categoryRows.add(ROW_CUSTOM);
            adapter.add("✎  Свій плейлист (M3U-посилання)");
        } else {
            listTitle.setText((activeCategory == null ? "Усі канали" : activeCategory) + "   ◄ категорії");
            for (int i = 0; i < visible.size(); i++) {
                adapter.add((i + 1) + ".  " + visible.get(i).name);
            }
        }
        adapter.notifyDataSetChanged();
    }

    private void onRowClicked(int position) {
        if (categoriesMode) {
            if (position < 0 || position >= categoryRows.size()) {
                return;
            }
            String key = categoryRows.get(position);
            if (ROW_REFRESH.equals(key)) {
                hideList();
                refreshPlaylist(true);
            } else if (ROW_CUSTOM.equals(key)) {
                hideList();
                showCustomPlaylistDialog();
            } else {
                setCategory(ROW_ALL.equals(key) ? null : key);
            }
        } else if (position >= 0 && position < visible.size()) {
            hideList();
            play(position);
        }
    }

    private void setCategory(String category) {
        String playingUrl = currentUrl();
        activeCategory = category;
        if (category == null) {
            prefs.edit().remove(KEY_CATEGORY).apply();
        } else {
            prefs.edit().putString(KEY_CATEGORY, category).apply();
        }
        applyFilter();
        current = indexOfUrl(playingUrl);
        categoriesMode = false;
        refreshAdapter();
        selectRow(current >= 0 ? current : 0);
    }

    private void showCustomPlaylistDialog() {
        final EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setHint("https://example.com/list.m3u (порожньо = стандартний)");
        input.setText(prefs.getString(KEY_PLAYLIST, ""));
        new AlertDialog.Builder(this)
                .setTitle("Власний M3U-плейлист")
                .setView(input)
                .setPositiveButton("Зберегти", (dialog, which) -> {
                    String value = input.getText().toString().trim();
                    if (value.isEmpty()) {
                        prefs.edit().remove(KEY_PLAYLIST).apply();
                    } else {
                        prefs.edit().putString(KEY_PLAYLIST, value).apply();
                    }
                    refreshPlaylist(true);
                })
                .setNegativeButton("Скасувати", null)
                .show();
    }

    // ---------------------------------------------------------------- інтерфейс

    private void showInfo(String text, int hideAfterMs) {
        handler.removeCallbacks(hideInfo);
        infoView.setText(text);
        infoView.setVisibility(View.VISIBLE);
        if (hideAfterMs > 0) {
            handler.postDelayed(hideInfo, hideAfterMs);
        }
    }

    private void selectRow(final int position) {
        listView.requestFocus();
        listView.post(new Runnable() {
            @Override
            public void run() {
                listView.setSelection(position);
            }
        });
    }

    private boolean isListVisible() {
        return panel.getVisibility() == View.VISIBLE;
    }

    private void showList() {
        categoriesMode = false;
        refreshAdapter();
        panel.setVisibility(View.VISIBLE);
        selectRow(current >= 0 ? current : 0);
    }

    private void showCategories() {
        categoriesMode = true;
        refreshAdapter();
        int row = 0;
        if (activeCategory != null) {
            int idx = categoryRows.indexOf(activeCategory);
            row = idx >= 0 ? idx : 0;
        }
        selectRow(row);
    }

    private void hideList() {
        panel.setVisibility(View.GONE);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (event.getAction() != KeyEvent.ACTION_DOWN) {
            return super.dispatchKeyEvent(event);
        }
        int key = event.getKeyCode();

        if (isListVisible()) {
            if (key == KeyEvent.KEYCODE_BACK
                    || key == KeyEvent.KEYCODE_ESCAPE
                    || key == KeyEvent.KEYCODE_MENU
                    || key == KeyEvent.KEYCODE_DPAD_RIGHT) {
                hideList();
                return true;
            }
            if (key == KeyEvent.KEYCODE_DPAD_LEFT && !categoriesMode) {
                showCategories();
                return true;
            }
            return super.dispatchKeyEvent(event);
        }

        if (key >= KeyEvent.KEYCODE_0 && key <= KeyEvent.KEYCODE_9) {
            numberBuffer += (key - KeyEvent.KEYCODE_0);
            if (numberBuffer.length() > 4) {
                numberBuffer = numberBuffer.substring(numberBuffer.length() - 4);
            }
            showInfo("Канал: " + numberBuffer, 0);
            handler.removeCallbacks(applyNumber);
            handler.postDelayed(applyNumber, 1500);
            return true;
        }

        switch (key) {
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_CHANNEL_UP:
            case KeyEvent.KEYCODE_PAGE_UP:
                play(current + 1);
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
            case KeyEvent.KEYCODE_CHANNEL_DOWN:
            case KeyEvent.KEYCODE_PAGE_DOWN:
                play(current - 1);
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_MENU:
                showList();
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT:
                showList();
                showCategories();
                return true;
            default:
                return super.dispatchKeyEvent(event);
        }
    }
}
