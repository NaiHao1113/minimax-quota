package com.naihao.minimaxquota;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

public class QuotaService extends Service {
    public static final String ACTION_REFRESH = "com.naihao.minimaxquota.action.REFRESH";
    public static final String ACTION_STOP = "com.naihao.minimaxquota.action.STOP";
    public static final String ACTION_RESCHEDULE = "com.naihao.minimaxquota.action.RESCHEDULE";
    public static final String ACTION_DISPLAY_CHANGED =
            "com.naihao.minimaxquota.action.DISPLAY_CHANGED";
    public static final String ACTION_RH_REFRESH =
            "com.naihao.minimaxquota.action.RH_REFRESH";
    public static final String ACTION_RH_RESCHEDULE =
            "com.naihao.minimaxquota.action.RH_RESCHEDULE";
    public static final String ACTION_RH_NOTIFY =
            "com.naihao.minimaxquota.action.RH_NOTIFY";

    public static final String PREFS = "quota_prefs";
    public static final String KEY_ENABLED = "enabled";
    public static final String KEY_API = "api_key";
    public static final String KEY_INTERVAL = "interval_sec";
    public static final String KEY_DISPLAY_MODE = "display_mode";
    public static final String KEY_LAST_VALUE = "last_value";
    public static final String KEY_LAST_DAILY = "last_daily_cumulative";
    public static final String KEY_LAST_DAILY_OVER = "last_daily_over";
    public static final String KEY_LAST_DAYS_LEFT = "last_days_left";
    public static final String KEY_WEEK_REMAINS = "week_remains";
    public static final String KEY_TRACK_DAY_INDEX = "track_day_index";
    public static final String KEY_DAY_START_USED = "day_start_used";
    public static final String KEY_TODAY_USED = "today_used";
    public static final String KEY_TODAY_START_AVAILABLE = "today_start_available";
    public static final String KEY_TODAY_USED_RATIO = "today_used_ratio";
    public static final String KEY_LAST_USED = "last_used";
    public static final String KEY_LAST_TOTAL = "last_total";
    public static final String KEY_LAST_SUCCESS = "last_success";
    public static final String KEY_LAST_ERROR = "last_error";
    public static final String KEY_WEEK_RESET = "week_reset";
    public static final String KEY_LAST_UNLIMITED = "last_unlimited";
    public static final String KEY_LAST_STATUS = "last_status";
    public static final String KEY_LAST_RAW = "last_raw";
    public static final String KEY_CUSTOM_MESSAGE = "custom_message";
    public static final String KEY_MODEL_NAME = "model_name";
    public static final String KEY_BASE_CODE = "base_code";
    public static final String KEY_BASE_MSG = "base_msg";
    public static final String KEY_5H_USED = "5h_used";
    public static final String KEY_5H_TOTAL = "5h_total";
    public static final String KEY_5H_REMAIN = "5h_remain";
    public static final String KEY_5H_STATUS = "5h_status";
    public static final String KEY_5H_RESET = "5h_reset";
    public static final String KEY_5H_REMAIN_MS = "5h_remain_ms";
    public static final String KEY_RAW_JSON = "raw_json";
    public static final String KEY_SPEED_SAMPLES = "speed_samples";
    public static final String KEY_SPEED_VALID = "speed_valid";
    public static final String KEY_SPEED_PER_HOUR = "speed_per_hour";
    public static final String KEY_RH_ENABLED = "rh_enabled";
    public static final String KEY_RH_INTERVAL = "rh_interval_sec";
    public static final String KEY_RH_BASE_URL = "rh_base_url";
    public static final String KEY_RH_PASSWORD = "rh_password";
    public static final String KEY_RH_TOKEN = "rh_token";
    public static final String KEY_RH_TOKEN_EXP = "rh_token_exp";
    public static final String KEY_RH_TOKEN_BASE = "rh_token_base";
    public static final String KEY_RH_PROMPT_TOTAL = "rh_prompt_total";
    public static final String KEY_RH_COMPLETION_TOTAL = "rh_completion_total";
    public static final String KEY_RH_CACHED_TOTAL = "rh_cached_total";
    public static final String KEY_RH_TOTAL_TOKENS = "rh_total_tokens";
    public static final String KEY_RH_MESSAGE_COUNT = "rh_message_count";
    public static final String KEY_RH_CONVERSATION_COUNT = "rh_conversation_count";
    public static final String KEY_RH_EST_USED = "rh_est_used";
    public static final String KEY_RH_API_USED = "rh_api_used";
    public static final String KEY_RH_TOKENS_PER_PERCENT = "rh_tokens_per_percent";
    public static final String KEY_RH_LAST_SUCCESS = "rh_last_success";
    public static final String KEY_RH_LAST_ERROR = "rh_last_error";
    public static final String KEY_RH_CONV_CACHE = "rh_conv_cache";
    public static final String KEY_RH_CALIBRATION = "rh_calibration";
    public static final String KEY_RH_ASSISTANT_ID = "rh_assistant_id";
    public static final String KEY_RH_TOKEN_SAMPLES = "rh_token_samples";
    public static final String KEY_RH_TOKEN_RATE = "rh_token_rate";
    public static final String KEY_RH_TODAY_ETA = "rh_today_eta";
    public static final String KEY_RH_WEEK_ETA = "rh_week_eta";
    public static final String KEY_RH_WEEK_RESET = "rh_week_reset";
    public static final String KEY_RH_MODELS = "rh_models";
    public static final String KEY_RH_ANALYSIS_VERSION = "rh_analysis_version";
    public static final String KEY_RH_OTHER_PROMPT_TOTAL = "rh_other_prompt_total";
    public static final String KEY_RH_OTHER_COMPLETION_TOTAL = "rh_other_completion_total";
    public static final String KEY_RH_OTHER_CACHED_TOTAL = "rh_other_cached_total";
    public static final String KEY_RH_OTHER_TOTAL_TOKENS = "rh_other_total_tokens";
    public static final String KEY_RH_OTHER_MESSAGE_COUNT = "rh_other_message_count";
    public static final String KEY_RH_OTHER_MODELS = "rh_other_models";
    public static final String KEY_RH_UNKNOWN_PROMPT_TOTAL = "rh_unknown_prompt_total";
    public static final String KEY_RH_UNKNOWN_COMPLETION_TOTAL = "rh_unknown_completion_total";
    public static final String KEY_RH_UNKNOWN_CACHED_TOTAL = "rh_unknown_cached_total";
    public static final String KEY_RH_UNKNOWN_TOTAL_TOKENS = "rh_unknown_total_tokens";
    public static final String KEY_RH_UNKNOWN_MESSAGE_COUNT = "rh_unknown_message_count";
    public static final String KEY_RH_USAGE_HISTORY = "rh_usage_history";
    public static final String KEY_RH_HISTORY_EXPORT_URI = "rh_usage_history_uri";
    public static final String KEY_RH_HISTORY_LAST_EXPORT = "rh_usage_history_last_export";

    public static final String CHANNEL_ID = "quota_monitor";
    public static final String CHANNEL_ID_RH = "rikka_usage";
    public static final int NOTIF_ID = 1001;
    public static final int RH_NOTIF_ID = 1002;
    private static final int OVER_TEXT_COLOR = 0xFFFF5252;

    private static volatile boolean sRunning = false;

    private SharedPreferences prefs;
    private NotificationManager notificationManager;
    private HandlerThread timerThread;
    private Handler timer;
    private ExecutorService executor;
    private volatile boolean destroyed = false;
    private volatile long nextFetchAt = 0L;
    private HandlerThread rikkaThread;
    private Handler rikkaHandler;
    private ExecutorService rikkaExecutor;
    private ExecutorService rikkaEventExecutor;

    private final AtomicBoolean inFlight = new AtomicBoolean(false);
    private final AtomicBoolean pendingImmediate = new AtomicBoolean(false);
    private final AtomicBoolean rikkaInFlight = new AtomicBoolean(false);
    private final AtomicBoolean rikkaPendingImmediate = new AtomicBoolean(false);
    private final AtomicBoolean rikkaEventRunning = new AtomicBoolean(false);
    private final AtomicBoolean rikkaEventStarted = new AtomicBoolean(false);

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            fetchNow();
        }
    };

    private final Runnable rikkaTick = new Runnable() {
        @Override
        public void run() {
            fetchRikkaNow();
        }
    };

    private final Runnable countdownTick = new Runnable() {
        @Override
        public void run() {
            updateNotification();
            if (timer != null) {
                timer.postDelayed(this, 1000L);
            }
        }
    };

    public static boolean isRunning() {
        return sRunning;
    }

    /** RikkaHub 用量读取只在 beta 版启用。 */
    private boolean rikkaEnabled() {
        return prefs != null && AppEdition.isBeta(this)
                && prefs.getBoolean(KEY_RH_ENABLED, false);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        notificationManager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        createChannel();

        timerThread = new HandlerThread("quota-timer");
        timerThread.start();
        timer = new Handler(timerThread.getLooper());
        executor = Executors.newSingleThreadExecutor();
        if (AppEdition.isBeta(this)) {
            rikkaThread = new HandlerThread("rikka-timer");
            rikkaThread.start();
            rikkaHandler = new Handler(rikkaThread.getLooper());
            rikkaExecutor = Executors.newSingleThreadExecutor();
            rikkaEventExecutor = Executors.newSingleThreadExecutor();
        }

        sRunning = true;
        startForegroundCompat(buildNotification());
        fetchNow();
        if (rikkaEnabled()) {
            ensureRikkaEventWatcher();
            fetchRikkaNow();
        } else {
            notificationManager.cancel(RH_NOTIF_ID);
        }
        timer.postDelayed(countdownTick, 1000L);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();
        if (ACTION_STOP.equals(action)) {
            prefs.edit().putBoolean(KEY_ENABLED, false).apply();
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();
            return START_NOT_STICKY;
        }
        if (!prefs.getBoolean(KEY_ENABLED, false)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (ACTION_REFRESH.equals(action)) {
            triggerImmediate();
        } else if (ACTION_RESCHEDULE.equals(action)) {
            reschedule();
        } else if (ACTION_DISPLAY_CHANGED.equals(action)) {
            updateNotification();
        } else if (ACTION_RH_REFRESH.equals(action)) {
            triggerRikkaImmediate();
        } else if (ACTION_RH_RESCHEDULE.equals(action)) {
            rescheduleRikka();
        } else if (ACTION_RH_NOTIFY.equals(action)) {
            syncRikkaNotification();
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        destroyed = true;
        sRunning = false;
        if (timer != null) {
            timer.removeCallbacksAndMessages(null);
        }
        if (timerThread != null) {
            timerThread.quitSafely();
        }
        if (executor != null) {
            executor.shutdownNow();
        }
        if (rikkaHandler != null) {
            rikkaHandler.removeCallbacksAndMessages(null);
        }
        if (rikkaThread != null) {
            rikkaThread.quitSafely();
        }
        if (rikkaExecutor != null) {
            rikkaExecutor.shutdownNow();
        }
        rikkaEventRunning.set(false);
        if (rikkaEventExecutor != null) {
            rikkaEventExecutor.shutdownNow();
        }
        if (notificationManager != null) {
            notificationManager.cancel(RH_NOTIF_ID);
        }
        try {
            stopForeground(STOP_FOREGROUND_REMOVE);
        } catch (Exception ignored) {
            // already stopped
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void startForegroundCompat(Notification notification) {
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(NOTIF_ID, notification);
        }
    }

    private void createChannel() {
        NotificationChannel channel = new NotificationChannel(
                CHANNEL_ID,
                getString(R.string.channel_name),
                NotificationManager.IMPORTANCE_LOW);
        channel.setDescription(getString(R.string.channel_desc));
        channel.setShowBadge(false);
        channel.setSound(null, null);
        channel.enableVibration(false);
        channel.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        notificationManager.createNotificationChannel(channel);

        if (AppEdition.isBeta(this)) {
            NotificationChannel rikkaChannel = new NotificationChannel(
                    CHANNEL_ID_RH,
                    getString(R.string.rh_channel_name),
                    NotificationManager.IMPORTANCE_LOW);
            rikkaChannel.setDescription(getString(R.string.rh_channel_desc));
            rikkaChannel.setShowBadge(false);
            rikkaChannel.setSound(null, null);
            rikkaChannel.enableVibration(false);
            rikkaChannel.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
            notificationManager.createNotificationChannel(rikkaChannel);
        }
    }

    private long intervalMs() {
        int sec = prefs.getInt(KEY_INTERVAL, 60);
        if (sec < 5) {
            sec = 5;
        }
        if (sec > 86400) {
            sec = 86400;
        }
        return sec * 1000L;
    }

    private long rikkaIntervalMs() {
        int sec = prefs.getInt(KEY_RH_INTERVAL, 60);
        if (sec < 5) {
            sec = 5;
        }
        if (sec > 86400) {
            sec = 86400;
        }
        return sec * 1000L;
    }

    private void triggerRikkaImmediate() {
        if (rikkaHandler == null) {
            syncRikkaNotification();
            return;
        }
        rikkaHandler.removeCallbacks(rikkaTick);
        if (!rikkaEnabled()) {
            syncRikkaNotification();
            return;
        }
        ensureRikkaEventWatcher();
        if (rikkaInFlight.get()) {
            rikkaPendingImmediate.set(true);
        } else {
            fetchRikkaNow();
        }
    }

    private void rescheduleRikka() {
        if (rikkaHandler == null) {
            syncRikkaNotification();
            return;
        }
        rikkaHandler.removeCallbacks(rikkaTick);
        if (!rikkaEnabled()) {
            syncRikkaNotification();
            return;
        }
        ensureRikkaEventWatcher();
        if (!rikkaInFlight.get()) {
            long delay = rikkaIntervalMs();
            rikkaHandler.postDelayed(rikkaTick, delay);
        }
        updateRikkaNotification();
    }

    private void fetchRikkaNow() {
        if (destroyed) {
            return;
        }
        if (rikkaHandler != null) {
            rikkaHandler.removeCallbacks(rikkaTick);
        }
        if (!rikkaEnabled()) {
            syncRikkaNotification();
            return;
        }
        if (rikkaExecutor == null || rikkaExecutor.isShutdown()) {
            return;
        }
        if (!rikkaInFlight.compareAndSet(false, true)) {
            rikkaPendingImmediate.set(true);
            return;
        }
        rikkaExecutor.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    long now = System.currentTimeMillis();
                    double apiUsed = storedDouble(KEY_LAST_USED, Double.NaN);
                    long weekReset = prefs.getLong(KEY_WEEK_RESET, 0L);
                    boolean unlimited = prefs.getBoolean(KEY_LAST_UNLIMITED, false);
                    double weeklyRaw = unlimited ? Double.NaN
                            : storedDouble(KEY_LAST_VALUE, Double.NaN);
                    double dailyRaw = unlimited ? Double.NaN
                            : storedDouble(KEY_LAST_DAILY, Double.NaN);
                    if (rikkaEnabled()) {
                        boolean refreshed = RikkaHubUsageManager.refresh(
                                prefs, now, apiUsed, weekReset, weeklyRaw, dailyRaw);
                        if (refreshed) {
                            RikkaHubUsageHistoryExporter.exportIfDue(
                                    getApplicationContext(), prefs, now);
                        }
                    }
                } finally {
                    rikkaInFlight.set(false);
                    boolean immediate = rikkaPendingImmediate.getAndSet(false);
                    if (!destroyed && rikkaHandler != null
                            && rikkaEnabled()) {
                        long delay = immediate ? 400L : rikkaIntervalMs();
                        rikkaHandler.postDelayed(rikkaTick, delay);
                    }
                    updateRikkaNotification();
                }
            }
        });
    }

    private void ensureRikkaEventWatcher() {
        if (destroyed || rikkaEventExecutor == null
                || !rikkaEnabled()) {
            return;
        }
        if (!rikkaEventStarted.compareAndSet(false, true)) {
            return;
        }
        rikkaEventRunning.set(true);
        rikkaEventExecutor.execute(new Runnable() {
            @Override
            public void run() {
                while (!destroyed && rikkaEventRunning.get()) {
                    if (!rikkaEnabled()) {
                        sleepQuietly(2000L);
                        continue;
                    }
                    try {
                        RikkaHubUsageClient.watchEvents(
                                prefs,
                                new RikkaHubUsageClient.EventListener() {
                                    @Override
                                    public void onConversationChanged() {
                                        if (!destroyed && rikkaEnabled()) {
                                            triggerRikkaImmediate();
                                        }
                                    }
                                },
                                rikkaEventRunning);
                    } catch (Exception e) {
                        if (!rikkaEventRunning.get() || destroyed) {
                            break;
                        }
                        sleepQuietly(5000L);
                    }
                }
            }
        });
    }

    private void sleepQuietly(long milliseconds) {
        try {
            Thread.sleep(milliseconds);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void syncRikkaNotification() {
        if (rikkaHandler != null
                && !rikkaEnabled()) {
            rikkaHandler.removeCallbacks(rikkaTick);
        }
        updateRikkaNotification();
    }

    private void updateRikkaNotification() {
        if (destroyed || notificationManager == null) {
            return;
        }
        if (!rikkaEnabled()) {
            notificationManager.cancel(RH_NOTIF_ID);
            return;
        }
        notificationManager.notify(RH_NOTIF_ID, buildRikkaNotification());
    }

    private String countdownText() {
        if (inFlight.get() || nextFetchAt <= 0L) {
            return "更新中…";
        }
        long remaining = nextFetchAt - System.currentTimeMillis();
        if (remaining < 0L) {
            remaining = 0L;
        }
        long totalSeconds = (remaining + 999L) / 1000L;
        long minutes = totalSeconds / 60L;
        long seconds = totalSeconds % 60L;
        if (minutes > 0L) {
            return "更新倒计时 " + minutes + " 分 " + seconds + " 秒";
        }
        return "更新倒计时 " + seconds + " 秒";
    }

    private void triggerImmediate() {
        if (timer == null) {
            return;
        }
        timer.removeCallbacks(tick);
        if (inFlight.get()) {
            pendingImmediate.set(true);
        } else {
            fetchNow();
        }
    }

    private void reschedule() {
        if (timer == null) {
            return;
        }
        timer.removeCallbacks(tick);
        if (!inFlight.get()) {
            long delay = intervalMs();
            nextFetchAt = System.currentTimeMillis() + delay;
            timer.postDelayed(tick, delay);
            updateNotification();
        }
    }

    private void fetchNow() {
        if (destroyed) {
            return;
        }
        if (timer != null) {
            timer.removeCallbacks(tick);
        }
        if (executor == null || executor.isShutdown()) {
            return;
        }
        if (!inFlight.compareAndSet(false, true)) {
            pendingImmediate.set(true);
            return;
        }
        nextFetchAt = 0L;
        updateNotification();
        executor.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    doFetch();
                } finally {
                    inFlight.set(false);
                    boolean immediate = pendingImmediate.getAndSet(false);
                    long delay = immediate ? 400L : intervalMs();
                    nextFetchAt = System.currentTimeMillis() + delay;
                    if (timer != null && executor != null && !executor.isShutdown()) {
                        timer.postDelayed(tick, delay);
                    }
                    updateNotification();
                }
            }
        });
    }

    private void doFetch() {
        String key = prefs.getString(KEY_API, "").trim();
        if (key.isEmpty()) {
            if (!destroyed && prefs.getBoolean(KEY_ENABLED, false)) {
                saveError("未填写订阅 Key");
                updateNotification();
            }
            return;
        }
        long now = System.currentTimeMillis();
        try {
            QuotaApi.Result result = QuotaApi.fetch(key);
            if (destroyed || !prefs.getBoolean(KEY_ENABLED, false)) {
                return;
            }
            double daily = QuotaMath.dailyRemaining(
                    result.totalPercent, result.usedPercent, result.remainingMsAtFetch);
            double dailyOver = QuotaMath.dailyOverPercent(
                    result.totalPercent, result.usedPercent, result.remainingMsAtFetch);
            QuotaDayTracker.State dayState = QuotaDayTracker.evaluate(prefs, result);
            QuotaSpeedEstimator.State speedState =
                    QuotaSpeedEstimator.evaluate(prefs, now, result);
            SharedPreferences.Editor editor = prefs.edit()
                    .putString(KEY_LAST_VALUE, String.valueOf(result.remainingPercent))
                    .putString(KEY_LAST_DAILY, String.valueOf(daily))
                    .putString(KEY_LAST_DAILY_OVER, String.valueOf(dailyOver))
                    .putLong(KEY_WEEK_REMAINS, result.remainingMsAtFetch)
                    .putString(KEY_LAST_USED, String.valueOf(result.usedPercent))
                    .putString(KEY_LAST_TOTAL, String.valueOf(result.totalPercent))
                    .putLong(KEY_LAST_SUCCESS, now)
                    .putLong(KEY_WEEK_RESET, result.resetAtMillis)
                    .putBoolean(KEY_LAST_UNLIMITED, result.unlimited)
                    .putInt(KEY_LAST_STATUS, result.status)
                    .putString(KEY_LAST_RAW, result.rawSummary)
                    .putString(KEY_MODEL_NAME, result.modelName)
                    .putInt(KEY_BASE_CODE, result.baseStatusCode)
                    .putString(KEY_BASE_MSG, result.baseStatusMsg)
                    .putString(KEY_5H_USED, String.valueOf(result.used5hPercent))
                    .putString(KEY_5H_TOTAL, String.valueOf(result.total5hPercent))
                    .putString(KEY_5H_REMAIN, String.valueOf(result.remaining5hPercent))
                    .putInt(KEY_5H_STATUS, result.status5h)
                    .putLong(KEY_5H_RESET, result.reset5hAtMillis)
                    .putLong(KEY_5H_REMAIN_MS, result.remaining5hMsAtFetch)
                    .putString(KEY_RAW_JSON, result.rawJson)
                    .remove(KEY_LAST_ERROR);
            QuotaDayTracker.writeTo(editor, dayState);
            QuotaSpeedEstimator.writeTo(editor, speedState);
            editor.commit();
        } catch (Exception e) {
            if (destroyed || !prefs.getBoolean(KEY_ENABLED, false)) {
                return;
            }
            String message = e instanceof QuotaApi.ApiException
                    ? e.getMessage()
                    : "请求失败：" + e.getClass().getSimpleName();
            saveError(message);
        }
        updateNotification();
    }

    private void saveError(String message) {
        if (message == null) {
            message = "请求失败";
        }
        message = message.replace('\n', ' ').replace('\r', ' ').trim();
        if (message.length() > 160) {
            message = message.substring(0, 160) + "…";
        }
        prefs.edit().putString(KEY_LAST_ERROR, message).commit();
    }

    private void updateNotification() {
        if (!destroyed && notificationManager != null) {
            notificationManager.notify(NOTIF_ID, buildNotification());
        }
    }

    private double storedDouble(String key, double fallback) {
        try {
            return Double.parseDouble(prefs.getString(key, ""));
        } catch (Exception e) {
            return fallback;
        }
    }

    private long remainingMsNow() {
        long lastSuccess = prefs.getLong(KEY_LAST_SUCCESS, 0L);
        long weekRemains = prefs.getLong(KEY_WEEK_REMAINS, 0L);
        if (weekRemains > 0) {
            long elapsed = lastSuccess > 0
                    ? Math.max(0L, System.currentTimeMillis() - lastSuccess)
                    : 0L;
            return Math.max(0L, weekRemains - elapsed);
        }
        long resetAt = prefs.getLong(KEY_WEEK_RESET, 0L);
        if (resetAt > 0) {
            return Math.max(0L, resetAt - System.currentTimeMillis());
        }
        return 0L;
    }

    private Notification buildNotification() {
        boolean hasValue = prefs.contains(KEY_LAST_VALUE);
        double weeklyValue = 0d;
        if (hasValue) {
            weeklyValue = storedDouble(KEY_LAST_VALUE, Double.NaN);
            if (!Double.isFinite(weeklyValue)) {
                hasValue = false;
                weeklyValue = 0d;
            }
        }
        double totalValue = storedDouble(KEY_LAST_TOTAL, 100d);
        if (!Double.isFinite(totalValue) || totalValue <= 0) {
            totalValue = 100d;
        }
        boolean unlimited = prefs.getBoolean(KEY_LAST_UNLIMITED, false);
        boolean dailyMode = QuotaMath.MODE_DAILY.equals(
                prefs.getString(KEY_DISPLAY_MODE, QuotaMath.MODE_ALL));
        double dailyRemain = weeklyValue;
        if (hasValue && !unlimited && dailyMode) {
            double storedDaily = storedDouble(KEY_LAST_DAILY, Double.NaN);
            if (Double.isFinite(storedDaily)) {
                dailyRemain = storedDaily;
            } else {
                double used = storedDouble(KEY_LAST_USED, totalValue - weeklyValue);
                dailyRemain = QuotaMath.dailyRemaining(
                        totalValue, used, remainingMsNow());
            }
        }
        double dailyDisplay = dailyMode
                ? QuotaMath.dailyRemainPercentOfDay(totalValue, dailyRemain)
                : weeklyValue;
        double mainValue = dailyMode ? dailyDisplay : weeklyValue;
        String error = prefs.getString(KEY_LAST_ERROR, "");
        if (error == null) {
            error = "";
        }
        error = error.trim();
        long lastSuccess = prefs.getLong(KEY_LAST_SUCCESS, 0L);

        String customMessage = prefs.getString(KEY_CUSTOM_MESSAGE, "生活愉快");
        if (customMessage == null) {
            customMessage = "";
        }
        customMessage = customMessage.trim();

        String overText = null;
        if (hasValue && !unlimited) {
            double dailyOver = storedDouble(KEY_LAST_DAILY_OVER, Double.NaN);
            if (Double.isFinite(dailyOver) && dailyOver > 0.0001) {
                overText = "今日已超 " + QuotaApi.formatPercent(dailyOver) + "%";
            }
        }
        String slotText = overText != null ? overText : customMessage;
        String updateText = countdownText();
        String estimateText = null;
        if (hasValue && !unlimited
                && !rikkaEnabled()) {
            estimateText = buildEstimateText(
                    dailyMode, weeklyValue, dailyRemain, overText != null);
        }

        String title;
        String contentText;
        StringBuilder bigText = new StringBuilder();
        String label = dailyMode ? "今日剩余" : "周额度剩余";

        if (unlimited) {
            title = dailyMode ? "今日剩余 不限" : "周额度剩余 不限";
            bigText.append(title);
            contentText = slotText;
            if (!slotText.isEmpty()) {
                bigText.append("\n").append(slotText);
            }
            if (!contentText.isEmpty()) {
                contentText = contentText + " · ";
            }
            contentText = contentText + updateText;
            bigText.append("\n").append(updateText);
        } else if (hasValue) {
            title = label + " " + QuotaApi.formatPercent(mainValue) + "%";
            bigText.append(title);
            contentText = slotText;
            if (!slotText.isEmpty()) {
                bigText.append("\n").append(slotText);
            }
            if (estimateText != null) {
                if (!contentText.isEmpty()) {
                    contentText = contentText + " · ";
                }
                contentText = contentText + estimateText;
                bigText.append("\n").append(estimateText);
            }
            if (!contentText.isEmpty()) {
                contentText = contentText + " · ";
            }
            contentText = contentText + updateText;
            bigText.append("\n").append(updateText);
        } else if (error.isEmpty()) {
            title = "正在获取周额度…";
            contentText = updateText;
            bigText.append(title).append("\n").append(updateText);
        } else {
            title = "获取失败";
            contentText = error + " · " + updateText;
            bigText.append("获取失败：").append(error).append("\n").append(updateText);
        }

        if (!error.isEmpty() && (hasValue || unlimited)) {
            contentText = contentText + " · 更新失败";
            bigText.append("\n更新失败：").append(error);
        }

        Intent contentIntent = new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent contentPi = PendingIntent.getActivity(
                this, 1, contentIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Intent refreshIntent = new Intent(this, QuotaService.class).setAction(ACTION_REFRESH);
        PendingIntent refreshPi = PendingIntent.getService(
                this, 2, refreshIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Intent stopIntent = new Intent(this, QuotaService.class).setAction(ACTION_STOP);
        PendingIntent stopPi = PendingIntent.getService(
                this, 3, stopIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification.Action refreshAction = new Notification.Action.Builder(
                Icon.createWithResource(this, R.drawable.ic_refresh),
                getString(R.string.action_refresh),
                refreshPi).build();
        Notification.Action stopAction = new Notification.Action.Builder(
                Icon.createWithResource(this, R.drawable.ic_stop),
                getString(R.string.action_stop),
                stopPi).build();

        CharSequence contentSequence = styleOverText(contentText, overText);
        CharSequence bigSequence = styleOverText(bigText.toString(), overText);
        Notification.Builder builder = new Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_quota)
                .setContentTitle(title)
                .setContentText(contentSequence)
                .setStyle(new Notification.BigTextStyle().bigText(bigSequence))
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(lastSuccess > 0)
                .setWhen(lastSuccess > 0 ? lastSuccess : System.currentTimeMillis())
                .setCategory(Notification.CATEGORY_SERVICE)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setColor(getColor(R.color.purple))
                .setContentIntent(contentPi)
                .addAction(refreshAction)
                .addAction(stopAction);

        if (hasValue && !unlimited) {
            builder.setProgress(100,
                    (int) Math.round(Math.max(0, Math.min(100, mainValue))), false);
        } else if (!hasValue && error.isEmpty()) {
            builder.setProgress(0, 0, true);
        }
        if (Build.VERSION.SDK_INT >= 31) {
            builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        }
        return builder.build();
    }

    private Notification buildRikkaNotification() {
        long lastSuccess = prefs.getLong(KEY_RH_LAST_SUCCESS, 0L);
        boolean hasSuccess = lastSuccess > 0L;
        String error = prefs.getString(KEY_RH_LAST_ERROR, "");
        if (error == null) {
            error = "";
        }
        error = error.trim();
        boolean unlimited = prefs.getBoolean(KEY_LAST_UNLIMITED, false);
        long unknownMessageCount = Math.max(0L,
                prefs.getLong(KEY_RH_UNKNOWN_MESSAGE_COUNT, 0L));

        double dailyOver = storedDouble(KEY_LAST_DAILY_OVER, Double.NaN);
        double eta = storedDouble(KEY_RH_TODAY_ETA, Double.NaN);
        double tokensPerPercent = storedDouble(
                KEY_RH_TOKENS_PER_PERCENT, Double.NaN);
        double tokenRate = storedDouble(KEY_RH_TOKEN_RATE, Double.NaN);
        long currentWeekReset = prefs.getLong(KEY_WEEK_RESET, 0L);
        long rikkaWeekReset = prefs.getLong(KEY_RH_WEEK_RESET, 0L);
        if (currentWeekReset <= 0L || rikkaWeekReset <= 0L
                || currentWeekReset != rikkaWeekReset) {
            eta = Double.NaN;
        }

        String etaText;
        if (unlimited) {
            etaText = "额度不限";
        } else if (dailyOver > 0.0001) {
            etaText = "今日额度已超";
        } else if (!Double.isFinite(eta)) {
            if (!hasSuccess) {
                etaText = "等待读取";
            } else if (!Double.isFinite(tokensPerPercent)) {
                etaText = "等待额度校准";
            } else if (!Double.isFinite(tokenRate)) {
                etaText = "等待 token 速度";
            } else {
                etaText = "等待额度数据";
            }
        } else if (eta < 0) {
            etaText = "按当前速度不会用完";
        } else if (eta <= 0) {
            etaText = "今日额度已用完";
        } else {
            long boundary = QuotaMath.todayRemainingMs(remainingMsNow());
            if (boundary > 0L && eta >= boundary) {
                etaText = "今天结束前不会用完";
            } else {
                etaText = "预计今日用完："
                        + QuotaSpeedEstimator.formatEstimateDuration((long) eta);
            }
        }

        String title = "RikkaHub 用量";
        String content;
        if (hasSuccess) {
            content = etaText;
            if (!error.isEmpty()) {
                content = content + " · 读取失败";
            }
            if (unknownMessageCount > 0L) {
                content = content + " · 未识别 " + unknownMessageCount + " 条";
            }
        } else if (!error.isEmpty()) {
            title = "RikkaHub 读取失败";
            content = error;
        } else {
            content = "等待读取…";
        }

        StringBuilder bigText = new StringBuilder();
        bigText.append(etaText);
        if (hasSuccess) {
            long prompt = Math.max(0L,
                    prefs.getLong(KEY_RH_PROMPT_TOTAL, 0L));
            long completion = Math.max(0L,
                    prefs.getLong(KEY_RH_COMPLETION_TOTAL, 0L));
            long cached = Math.max(0L,
                    prefs.getLong(KEY_RH_CACHED_TOTAL, 0L));
            String models = prefs.getString(KEY_RH_MODELS, "");
            if (models == null) {
                models = "";
            }
            if (!models.trim().isEmpty()) {
                bigText.append("\n计入模型：").append(models.trim());
            }
            bigText.append("\nMiniMax 输入：")
                    .append(RikkaHubUsageManager.formatTokenCount(prompt))
                    .append("\nMiniMax 输出：")
                    .append(RikkaHubUsageManager.formatTokenCount(completion))
                    .append("\nMiniMax 缓存：")
                    .append(RikkaHubUsageManager.formatTokenCount(cached));
            if (prompt > 0L) {
                bigText.append("（占输入 ")
                        .append(String.format(Locale.US, "%.1f%%",
                                Math.max(0, Math.min(100,
                                        cached * 100.0 / prompt))))
                        .append("）");
            }
            long otherMessages = Math.max(0L,
                    prefs.getLong(KEY_RH_OTHER_MESSAGE_COUNT, 0L));
            long otherTokens = Math.max(0L,
                    prefs.getLong(KEY_RH_OTHER_TOTAL_TOKENS, 0L));
            long unknownMessages = Math.max(0L,
                    prefs.getLong(KEY_RH_UNKNOWN_MESSAGE_COUNT, 0L));
            long unknownTokens = Math.max(0L,
                    prefs.getLong(KEY_RH_UNKNOWN_TOTAL_TOKENS, 0L));
            if (otherMessages > 0L || otherTokens > 0L) {
                String otherModels = prefs.getString(KEY_RH_OTHER_MODELS, "");
                bigText.append("\n其他模型：")
                        .append(RikkaHubUsageManager.formatTokenCount(otherTokens))
                        .append(" tokens · ").append(otherMessages)
                        .append(" 条消息");
                if (otherModels != null && !otherModels.trim().isEmpty()) {
                    bigText.append("（").append(otherModels.trim()).append("）");
                }
            }
            if (unknownMessages > 0L || unknownTokens > 0L) {
                bigText.append("\n未识别模型：")
                        .append(RikkaHubUsageManager.formatTokenCount(unknownTokens))
                        .append(" tokens · ").append(unknownMessages)
                        .append(" 条消息");
            }
            double apiUsed = storedDouble(KEY_RH_API_USED, Double.NaN);
            double estimated = storedDouble(KEY_RH_EST_USED, Double.NaN);
            bigText.append("\n接口：")
                    .append(Double.isFinite(apiUsed)
                            ? QuotaApi.formatPercent(apiUsed) + "%" : "—")
                    .append(" · 估算：")
                    .append(Double.isFinite(estimated)
                            ? String.format(Locale.US, "%.1f%%",
                            Math.max(0, Math.min(100, estimated))) : "—");
            if (Double.isFinite(tokenRate)) {
                bigText.append("\n近 1 小时 token 速度：")
                        .append(RikkaHubUsageManager.formatTokenCount(
                                Math.round(tokenRate)))
                        .append(" token/小时");
            }
        }
        if (!error.isEmpty()) {
            bigText.append("\n读取失败：").append(error);
        }
        if (hasSuccess) {
            bigText.append("\n更新于 ")
                    .append(new SimpleDateFormat("HH:mm:ss", Locale.getDefault())
                            .format(new Date(lastSuccess)));
        }

        Intent contentIntent = new Intent(this, RikkaHubActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent contentPi = PendingIntent.getActivity(
                this, 21, contentIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification.Builder builder = new Notification.Builder(this, CHANNEL_ID_RH)
                .setSmallIcon(R.drawable.ic_stat_quota)
                .setContentTitle(title)
                .setContentText(content)
                .setStyle(new Notification.BigTextStyle().bigText(bigText.toString()))
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(hasSuccess)
                .setWhen(hasSuccess ? lastSuccess : System.currentTimeMillis())
                .setCategory(Notification.CATEGORY_SERVICE)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setColor(getColor(R.color.purple))
                .setContentIntent(contentPi);
        return builder.build();
    }

    private CharSequence styleOverText(String text, String overText) {
        if (overText == null || overText.isEmpty()) {
            return text;
        }
        int start = text.indexOf(overText);
        if (start < 0) {
            return text;
        }
        SpannableString styled = new SpannableString(text);
        int end = start + overText.length();
        styled.setSpan(new ForegroundColorSpan(OVER_TEXT_COLOR),
                start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        styled.setSpan(new RelativeSizeSpan(0.85f),
                start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return styled;
    }

    private String buildEstimateText(boolean dailyMode, double weeklyRemain,
                                     double dailyRemain, boolean dailyOver) {
        if (dailyOver) {
            return "预计：已超";
        }
        double target = dailyMode ? dailyRemain : weeklyRemain;
        if (!Double.isFinite(target)) {
            return "预计：—";
        }
        if (target <= 0.0001) {
            return "预计：已用完";
        }
        if (!prefs.getBoolean(KEY_SPEED_VALID, false)) {
            return "预计：—";
        }
        double speed = storedDouble(KEY_SPEED_PER_HOUR, Double.NaN);
        if (!Double.isFinite(speed)) {
            return "预计：—";
        }
        if (speed <= 0.0001) {
            return "预计：不会用完";
        }
        long weeklyRemainingMs = remainingMsNow();
        long boundaryMs = dailyMode
                ? QuotaMath.todayRemainingMs(weeklyRemainingMs)
                : weeklyRemainingMs;
        long estimateMs = QuotaSpeedEstimator.estimateMillis(target, speed);
        if (estimateMs < 0L) {
            return "预计：—";
        }
        if (boundaryMs > 0L && estimateMs >= boundaryMs) {
            return dailyMode
                    ? "预计：今天结束前不会用完"
                    : "预计：本周重置前不会用完";
        }
        if (estimateMs == 0L) {
            return "预计：已用完";
        }
        return "预计：" + QuotaSpeedEstimator.formatEstimateDuration(estimateMs);
    }

}
