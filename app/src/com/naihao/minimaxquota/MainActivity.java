package com.naihao.minimaxquota;

import android.Manifest;
import android.app.Activity;
import android.app.NotificationManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** 主页只做仪表盘和常用操作；可编辑配置迁移到 SettingsActivity。 */
public class MainActivity extends Activity {
    private static final int REQ_NOTIFICATIONS = 100;

    private SharedPreferences prefs;
    private Button btnStart;
    private Button btnStop;
    private Button btnModeAll;
    private Button btnModeDaily;
    private Button btnSettings;
    private View btnHistory;
    private View cardRikkaEntry;
    private TextView tvRikkaSummary;
    private TextView tvStatusTitle;
    private TextView tvModeNote;
    private TextView tvPercent;
    private TextView tvDailyOver;
    private TextView tvUpdated;
    private TextView tvReset;
    private TextView tvResetLabel;
    private TextView tvTodayReset;
    private TextView tvError;
    private TextView tvRunState;
    private TextView tvDetailApi;
    private TextView tvDetail5h;
    private TextView tvDetailWeekly;
    private TextView tvDetailLocal;
    private TextView tvDetailRawJson;
    private ProgressBar progress;
    private ProgressBar progressTodayReset;

    private ExecutorService executor;
    private Handler mainHandler;
    private boolean pendingStart = false;

    private final Runnable uiRefresh = new Runnable() {
        @Override
        public void run() {
            refreshUi();
        }
    };

    private final Runnable countdownTick = new Runnable() {
        @Override
        public void run() {
            updateResetCountdownUi();
            mainHandler.postDelayed(this, 1000L);
        }
    };

    private final SharedPreferences.OnSharedPreferenceChangeListener prefListener =
            new SharedPreferences.OnSharedPreferenceChangeListener() {
                @Override
                public void onSharedPreferenceChanged(SharedPreferences sharedPreferences,
                                                      String key) {
                    mainHandler.removeCallbacks(uiRefresh);
                    mainHandler.post(uiRefresh);
                }
            };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        prefs = getSharedPreferences(QuotaService.PREFS, MODE_PRIVATE);
        mainHandler = new Handler(Looper.getMainLooper());
        executor = Executors.newSingleThreadExecutor();
        if (AppEdition.isBeta(this)) {
            final long exportNow = System.currentTimeMillis();
            executor.execute(new Runnable() {
                @Override
                public void run() {
                    RikkaHubUsageHistoryExporter.exportIfDue(
                            getApplicationContext(), prefs, exportNow);
                }
            });
        }

        btnSettings = findViewById(R.id.btnSettings);
        cardRikkaEntry = findViewById(R.id.cardRikkaEntry);
        tvRikkaSummary = findViewById(R.id.tvRikkaSummary);
        btnHistory = findViewById(R.id.btnHistory);
        btnModeAll = findViewById(R.id.btnModeAll);
        btnModeDaily = findViewById(R.id.btnModeDaily);
        btnStart = findViewById(R.id.btnStart);
        btnStop = findViewById(R.id.btnStop);
        progress = findViewById(R.id.progress);
        progressTodayReset = findViewById(R.id.progressTodayReset);
        tvStatusTitle = findViewById(R.id.tvStatusTitle);
        tvModeNote = findViewById(R.id.tvModeNote);
        tvPercent = findViewById(R.id.tvPercent);
        tvDailyOver = findViewById(R.id.tvDailyOver);
        tvUpdated = findViewById(R.id.tvUpdated);
        tvReset = findViewById(R.id.tvReset);
        tvResetLabel = findViewById(R.id.tvResetLabel);
        tvTodayReset = findViewById(R.id.tvTodayReset);
        tvError = findViewById(R.id.tvError);
        tvRunState = findViewById(R.id.tvRunState);
        tvDetailApi = findViewById(R.id.tvDetailApi);
        tvDetail5h = findViewById(R.id.tvDetail5h);
        tvDetailWeekly = findViewById(R.id.tvDetailWeekly);
        tvDetailLocal = findViewById(R.id.tvDetailLocal);
        tvDetailRawJson = findViewById(R.id.tvDetailRawJson);

        boolean beta = AppEdition.isBeta(this);
        cardRikkaEntry.setVisibility(beta ? View.VISIBLE : View.GONE);
        btnHistory.setVisibility(beta ? View.VISIBLE : View.GONE);

        btnSettings.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, SettingsActivity.class));
            }
        });
        btnModeAll.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onModeClicked(QuotaMath.MODE_ALL);
            }
        });
        btnModeDaily.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onModeClicked(QuotaMath.MODE_DAILY);
            }
        });
        btnStart.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onStartClicked();
            }
        });
        btnStop.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onStopClicked();
            }
        });
        btnHistory.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, HistoryActivity.class));
            }
        });
        cardRikkaEntry.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, RikkaHubActivity.class));
            }
        });

        refreshUi();
    }

    @Override
    protected void onStart() {
        super.onStart();
        prefs.registerOnSharedPreferenceChangeListener(prefListener);
        refreshUi();

        if (prefs.getBoolean(QuotaService.KEY_ENABLED, false)
                && !QuotaService.isRunning()) {
            if (prefs.getString(QuotaService.KEY_API, "").trim().isEmpty()) {
                prefs.edit().putBoolean(QuotaService.KEY_ENABLED, false).apply();
            } else if (!hasNotificationPermission()) {
                if (!pendingStart) {
                    pendingStart = true;
                    requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},
                            REQ_NOTIFICATIONS);
                }
            } else {
                startForegroundService(new Intent(this, QuotaService.class));
            }
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshUi();
        mainHandler.removeCallbacks(countdownTick);
        mainHandler.post(countdownTick);
    }

    @Override
    protected void onPause() {
        mainHandler.removeCallbacks(countdownTick);
        super.onPause();
    }

    @Override
    protected void onStop() {
        prefs.unregisterOnSharedPreferenceChangeListener(prefListener);
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        if (executor != null) {
            executor.shutdownNow();
        }
        if (mainHandler != null) {
            mainHandler.removeCallbacksAndMessages(null);
        }
        super.onDestroy();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions,
                                           int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQ_NOTIFICATIONS) {
            return;
        }
        boolean granted = grantResults.length > 0
                && grantResults[0] == PackageManager.PERMISSION_GRANTED;
        boolean shouldStart = pendingStart;
        pendingStart = false;
        if (granted) {
            if (shouldStart) {
                String key = prefs.getString(QuotaService.KEY_API, "").trim();
                if (!key.isEmpty()) {
                    prefs.edit().putBoolean(QuotaService.KEY_ENABLED, true).apply();
                    if (!QuotaService.isRunning()) {
                        startForegroundService(new Intent(this, QuotaService.class));
                    } else {
                        startService(new Intent(this, QuotaService.class)
                                .setAction(QuotaService.ACTION_REFRESH));
                    }
                }
            }
        } else {
            prefs.edit().putBoolean(QuotaService.KEY_ENABLED, false).apply();
            stopService(new Intent(this, QuotaService.class));
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm != null) {
                nm.cancel(QuotaService.NOTIF_ID);
            }
            Toast.makeText(this, "没有通知权限，无法显示常驻通知", Toast.LENGTH_LONG).show();
        }
        refreshUi();
    }

    private void onStartClicked() {
        String key = prefs.getString(QuotaService.KEY_API, "").trim();
        if (key.isEmpty()) {
            Toast.makeText(this, "请先在设置中填写订阅 Key", Toast.LENGTH_SHORT).show();
            startActivity(new Intent(this, SettingsActivity.class));
            return;
        }
        if (!hasNotificationPermission()) {
            pendingStart = true;
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},
                    REQ_NOTIFICATIONS);
            refreshUi();
            return;
        }
        boolean enabled = prefs.getBoolean(QuotaService.KEY_ENABLED, false);
        if (!enabled) {
            prefs.edit().putBoolean(QuotaService.KEY_ENABLED, true).apply();
        }
        boolean running = QuotaService.isRunning();
        if (running) {
            startService(new Intent(this, QuotaService.class)
                    .setAction(QuotaService.ACTION_REFRESH));
            Toast.makeText(this, "已应用，正在刷新", Toast.LENGTH_SHORT).show();
        } else {
            startForegroundService(new Intent(this, QuotaService.class));
            Toast.makeText(this, "常驻通知已启动", Toast.LENGTH_SHORT).show();
        }
        refreshUi();
    }

    private void onStopClicked() {
        pendingStart = false;
        prefs.edit().putBoolean(QuotaService.KEY_ENABLED, false).apply();
        stopService(new Intent(this, QuotaService.class));
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm != null) {
            nm.cancel(QuotaService.NOTIF_ID);
        }
        Toast.makeText(this, "已停止常驻", Toast.LENGTH_SHORT).show();
        refreshUi();
    }

    private void onModeClicked(String mode) {
        if (mode.equals(currentMode())) {
            return;
        }
        prefs.edit().putString(QuotaService.KEY_DISPLAY_MODE, mode).apply();
        if (QuotaService.isRunning()) {
            startService(new Intent(this, QuotaService.class)
                    .setAction(QuotaService.ACTION_DISPLAY_CHANGED));
        }
        refreshUi();
    }

    private void refreshUi() {
        boolean enabled = prefs.getBoolean(QuotaService.KEY_ENABLED, false);
        boolean permission = hasNotificationPermission();

        if (!enabled) {
            tvRunState.setText(R.string.badge_stopped);
            tvRunState.setBackgroundResource(R.drawable.bg_badge_stopped);
            tvRunState.setTextColor(getColor(R.color.muted));
        } else if (!permission) {
            tvRunState.setText(R.string.badge_no_permission);
            tvRunState.setBackgroundResource(R.drawable.bg_badge_stopped);
            tvRunState.setTextColor(getColor(R.color.error));
        } else {
            tvRunState.setText(R.string.badge_running);
            tvRunState.setBackgroundResource(R.drawable.bg_badge_running);
            tvRunState.setTextColor(getColor(R.color.green));
        }

        String key = prefs.getString(QuotaService.KEY_API, "").trim();
        if (key.isEmpty()) {
            btnStart.setText(R.string.btn_config_key);
        } else if (!enabled) {
            btnStart.setText(R.string.btn_start);
        } else {
            btnStart.setText(R.string.action_refresh);
        }
        btnStop.setVisibility(enabled ? View.VISIBLE : View.GONE);

        boolean dailyMode = QuotaMath.MODE_DAILY.equals(currentMode());
        if (dailyMode) {
            btnModeAll.setBackgroundResource(R.drawable.bg_segment_unselected);
            btnModeAll.setTextColor(getColor(R.color.muted));
            btnModeDaily.setBackgroundResource(R.drawable.bg_segment_selected);
            btnModeDaily.setTextColor(getColor(R.color.white));
            tvStatusTitle.setText(R.string.status_daily);
        } else {
            btnModeAll.setBackgroundResource(R.drawable.bg_segment_selected);
            btnModeAll.setTextColor(getColor(R.color.white));
            btnModeDaily.setBackgroundResource(R.drawable.bg_segment_unselected);
            btnModeDaily.setTextColor(getColor(R.color.muted));
            tvStatusTitle.setText(R.string.status_title);
        }

        boolean hasValue = prefs.contains(QuotaService.KEY_LAST_VALUE);
        double weeklyValue = 0;
        if (hasValue) {
            weeklyValue = readDouble(QuotaService.KEY_LAST_VALUE, Double.NaN);
            if (!Double.isFinite(weeklyValue)) {
                hasValue = false;
                weeklyValue = 0;
            }
        }
        boolean unlimited = prefs.getBoolean(QuotaService.KEY_LAST_UNLIMITED, false);
        double totalValue = readDouble(QuotaService.KEY_LAST_TOTAL, 100);
        if (!Double.isFinite(totalValue) || totalValue <= 0) {
            totalValue = 100;
        }
        double dailyRemain = readDouble(QuotaService.KEY_LAST_DAILY, Double.NaN);
        double dailyDisplay = QuotaMath.dailyRemainPercentOfDay(totalValue, dailyRemain);
        double dailyOver = readDouble(QuotaService.KEY_LAST_DAILY_OVER, Double.NaN);
        progress.setVisibility(dailyMode ? View.GONE : View.VISIBLE);
        if (dailyMode) {
            if (unlimited) {
                tvPercent.setText(R.string.unlimited);
                tvPercent.setTextColor(getColor(R.color.purple));
                tvModeNote.setText("周额度无限制");
                tvDailyOver.setVisibility(View.GONE);
            } else if (hasValue) {
                applyDailyRemainingValue(dailyDisplay, dailyOver);
                tvModeNote.setText(R.string.mode_note_daily);
            } else {
                tvPercent.setText(R.string.value_placeholder);
                tvPercent.setTextColor(getColor(R.color.purple));
                tvModeNote.setText(R.string.mode_note_daily);
                tvDailyOver.setVisibility(View.GONE);
            }
        } else {
            tvDailyOver.setVisibility(View.GONE);
            tvPercent.setTextColor(getColor(R.color.purple));
            if (unlimited) {
                tvPercent.setText(R.string.unlimited);
                progress.setProgress(100);
                tvModeNote.setText("周额度无限制");
            } else if (hasValue) {
                tvPercent.setText(QuotaApi.formatPercent(weeklyValue) + "%");
                progress.setProgress((int) Math.round(
                        Math.max(0, Math.min(100, weeklyValue))));
                tvModeNote.setText(R.string.mode_note_all);
            } else {
                tvPercent.setText(R.string.value_placeholder);
                progress.setProgress(0);
                tvModeNote.setText(R.string.mode_note_all);
            }
        }

        long lastSuccess = prefs.getLong(QuotaService.KEY_LAST_SUCCESS, 0);
        if (lastSuccess > 0) {
            tvUpdated.setText("更新于 " + formatTime(lastSuccess, "HH:mm:ss"));
        } else {
            tvUpdated.setText(R.string.updated_placeholder);
        }

        long resetAt = prefs.getLong(QuotaService.KEY_WEEK_RESET, 0);
        if (resetAt > 0) {
            tvReset.setText("周额度重置：" + formatTime(resetAt, "M月d日 HH:mm"));
            tvReset.setVisibility(View.VISIBLE);
        } else {
            tvReset.setVisibility(View.GONE);
        }

        String error = prefs.getString(QuotaService.KEY_LAST_ERROR, "");
        if (error != null && !error.trim().isEmpty()) {
            tvError.setText("更新失败：" + error);
            tvError.setVisibility(View.VISIBLE);
        } else {
            tvError.setVisibility(View.GONE);
        }

        updateResetCountdownUi();
        updateDetailUi();
        updateRikkaEntryUi();
    }

    private void updateRikkaEntryUi() {
        if (cardRikkaEntry == null || tvRikkaSummary == null) {
            return;
        }
        if (!AppEdition.isBeta(this)) {
            cardRikkaEntry.setVisibility(View.GONE);
            return;
        }
        cardRikkaEntry.setVisibility(View.VISIBLE);
        if (!prefs.getBoolean(QuotaService.KEY_RH_ENABLED, false)) {
            tvRikkaSummary.setText(R.string.main_rikka_entry_off);
            return;
        }
        long lastSuccess = prefs.getLong(QuotaService.KEY_RH_LAST_SUCCESS, 0L);
        if (lastSuccess <= 0L) {
            String error = prefs.getString(QuotaService.KEY_RH_LAST_ERROR, "");
            error = error == null ? "" : error.trim();
            tvRikkaSummary.setText(error.isEmpty()
                    ? getString(R.string.main_rikka_entry_not_read)
                    : "读取失败：" + error);
            return;
        }
        long weekTokens = Math.max(0L,
                prefs.getLong(QuotaService.KEY_RH_TOTAL_TOKENS, 0L));
        RikkaHubUsageHistory.TodayStats today = RikkaHubUsageHistory.today(prefs);
        String summary = "当前助手本周 "
                + RikkaHubUsageManager.formatTokenCount(weekTokens) + " tokens"
                + "\n今日历史 "
                + RikkaHubUsageManager.formatTokenCount(
                today.promptTokens + today.completionTokens) + " tokens";
        long unknown = prefs.getLong(QuotaService.KEY_RH_UNKNOWN_MESSAGE_COUNT, 0L);
        if (unknown > 0L) {
            summary += "\n" + getString(R.string.main_rikka_unknown_models);
        }
        tvRikkaSummary.setText(summary);
    }

    private void applyDailyRemainingValue(double remaining, double over) {
        boolean isOver = Double.isFinite(over) && over > 0.0001;
        if (isOver) {
            tvDailyOver.setText("今日已超 " + QuotaApi.formatPercent(over) + "%");
            tvDailyOver.setVisibility(View.VISIBLE);
        } else {
            tvDailyOver.setVisibility(View.GONE);
        }
        if (!Double.isFinite(remaining)) {
            tvPercent.setText(R.string.value_placeholder);
            tvPercent.setTextColor(getColor(R.color.purple));
            return;
        }
        double value = Math.max(0, Math.min(100, remaining));
        tvPercent.setText(QuotaApi.formatPercent(value) + "%");
        tvPercent.setTextColor(getColor(isOver ? R.color.error : R.color.purple));
    }

    private void updateResetCountdownUi() {
        if (tvTodayReset == null || progressTodayReset == null || tvResetLabel == null) {
            return;
        }
        boolean dailyMode = QuotaMath.MODE_DAILY.equals(currentMode());
        tvResetLabel.setText(dailyMode ? "今日重置" : "周重置");
        long lastSuccess = prefs.getLong(QuotaService.KEY_LAST_SUCCESS, 0);
        long weekRemains = prefs.getLong(QuotaService.KEY_WEEK_REMAINS, 0);
        long resetAt = prefs.getLong(QuotaService.KEY_WEEK_RESET, 0);
        if (lastSuccess <= 0 || (weekRemains <= 0 && resetAt <= 0)) {
            tvTodayReset.setText("还有 —");
            progressTodayReset.setProgress(0);
            return;
        }
        long weeklyRemaining = remainingMsForDisplay();
        if (weeklyRemaining <= 0) {
            tvTodayReset.setText("即将重置");
            progressTodayReset.setProgress(100);
            return;
        }
        if (dailyMode) {
            long todayRemaining = QuotaMath.todayRemainingMs(weeklyRemaining);
            progressTodayReset.setProgress(
                    QuotaMath.todayElapsedPercent(weeklyRemaining));
            tvTodayReset.setText("还有 " + formatDuration(todayRemaining));
        } else {
            progressTodayReset.setProgress(
                    QuotaMath.weekElapsedPercent(weeklyRemaining));
            tvTodayReset.setText("还有 " + formatDuration(weeklyRemaining));
        }
    }

    private void updateDetailUi() {
        if (tvDetailApi == null) {
            return;
        }
        boolean hasValue = prefs.contains(QuotaService.KEY_LAST_VALUE);
        long lastSuccess = prefs.getLong(QuotaService.KEY_LAST_SUCCESS, 0);
        if (hasValue) {
            String model = prefs.getString(QuotaService.KEY_MODEL_NAME, "");
            int baseCode = prefs.getInt(QuotaService.KEY_BASE_CODE, -1);
            String baseMsg = prefs.getString(QuotaService.KEY_BASE_MSG, "");
            String apiText = "【接口】\n"
                    + "接口：account/token_plan/remains_percent\n"
                    + "模型池：" + (model.isEmpty() ? "—" : model) + "\n"
                    + "base_resp：" + (baseCode < 0 ? "—"
                    : baseCode + (baseMsg.isEmpty() ? "" : " " + baseMsg)) + "\n"
                    + "最近刷新：" + (lastSuccess > 0
                    ? formatTime(lastSuccess, "yyyy-MM-dd HH:mm:ss") : "—");
            tvDetailApi.setText(apiText);
        } else {
            tvDetailApi.setText("【接口】\n暂无数据");
        }

        tvDetail5h.setText(build5hDetail());
        tvDetailWeekly.setText(buildWeeklyDetail());
        tvDetailLocal.setText(buildLocalDetail());

        String rawJson = prefs.getString(QuotaService.KEY_RAW_JSON, "");
        if (rawJson != null && !rawJson.isEmpty()) {
            tvDetailRawJson.setText("【接口原始返回】\n" + rawJson);
            tvDetailRawJson.setVisibility(View.VISIBLE);
        } else {
            tvDetailRawJson.setVisibility(View.GONE);
        }
    }

    private String build5hDetail() {
        if (!prefs.contains(QuotaService.KEY_5H_USED)
                && !prefs.contains(QuotaService.KEY_5H_REMAIN)
                && prefs.getLong(QuotaService.KEY_5H_RESET, 0) <= 0) {
            return "【5 小时窗口】\n无数据";
        }
        double used = readDouble(QuotaService.KEY_5H_USED, Double.NaN);
        double total = readDouble(QuotaService.KEY_5H_TOTAL, 100);
        if (!Double.isFinite(total) || total <= 0) {
            total = 100;
        }
        double remain = readDouble(QuotaService.KEY_5H_REMAIN, Double.NaN);
        int status = prefs.getInt(QuotaService.KEY_5H_STATUS, -1);
        long resetAt = prefs.getLong(QuotaService.KEY_5H_RESET, 0);
        long storedRemain = prefs.getLong(QuotaService.KEY_5H_REMAIN_MS, 0);
        long lastSuccess = prefs.getLong(QuotaService.KEY_LAST_SUCCESS, 0);
        long remainingMs = 0;
        if (storedRemain > 0) {
            long elapsed = lastSuccess > 0
                    ? Math.max(0, System.currentTimeMillis() - lastSuccess) : 0;
            remainingMs = Math.max(0, storedRemain - elapsed);
        } else if (resetAt > 0) {
            remainingMs = Math.max(0, resetAt - System.currentTimeMillis());
        }
        String remainingText;
        if (status == 3) {
            remainingText = "无此限制";
        } else if (remainingMs > 0) {
            remainingText = formatDuration(remainingMs);
        } else {
            remainingText = "—";
        }
        return "【5 小时窗口】\n"
                + "已用：" + percentText(used)
                + " · 剩余：" + percentText(remain)
                + " · 总额度：" + percentText(total) + "\n"
                + "状态：" + statusText(status) + "\n"
                + "重置：" + resetTimeText(resetAt) + "\n"
                + "剩余：" + remainingText;
    }

    private String buildWeeklyDetail() {
        if (!prefs.contains(QuotaService.KEY_LAST_VALUE)) {
            return "【周窗口】\n无数据";
        }
        double used = readDouble(QuotaService.KEY_LAST_USED, Double.NaN);
        double remain = readDouble(QuotaService.KEY_LAST_VALUE, Double.NaN);
        double total = readDouble(QuotaService.KEY_LAST_TOTAL, 100);
        if (!Double.isFinite(total) || total <= 0) {
            total = 100;
        }
        int status = prefs.getInt(QuotaService.KEY_LAST_STATUS, -1);
        long resetAt = prefs.getLong(QuotaService.KEY_WEEK_RESET, 0);
        long remainingMs = remainingMsForDisplay();
        String remainingText = status == 3 ? "无此限制"
                : (remainingMs > 0 ? formatDuration(remainingMs) : "—");
        return "【周窗口】\n"
                + "已用：" + percentText(used)
                + " · 剩余：" + percentText(remain)
                + " · 总额度：" + percentText(total) + "\n"
                + "状态：" + statusText(status) + "\n"
                + "重置：" + resetTimeText(resetAt) + "\n"
                + "剩余：" + remainingText;
    }

    private String buildLocalDetail() {
        if (!prefs.contains(QuotaService.KEY_LAST_VALUE)) {
            return "【本地计算】\n无数据";
        }
        double total = readDouble(QuotaService.KEY_LAST_TOTAL, 100);
        if (!Double.isFinite(total) || total <= 0) {
            total = 100;
        }
        double dailyQuota = QuotaMath.dailyQuota(total);
        double dailyRemain = readDouble(QuotaService.KEY_LAST_DAILY, Double.NaN);
        double dailyDisplay = QuotaMath.dailyRemainPercentOfDay(total, dailyRemain);
        double dailyOver = readDouble(QuotaService.KEY_LAST_DAILY_OVER, Double.NaN);
        long weeklyRemaining = remainingMsForDisplay();
        double cumulativeAllowance = weeklyRemaining > 0
                ? QuotaMath.dailyAllowanceToDate(total, weeklyRemaining) : Double.NaN;
        String todayReset = "—";
        if (weeklyRemaining > 0) {
            todayReset = formatDuration(QuotaMath.todayRemainingMs(weeklyRemaining));
        }
        String custom = prefs.getString(QuotaService.KEY_CUSTOM_MESSAGE, "生活愉快");
        if (custom == null) {
            custom = "";
        }
        custom = custom.trim();
        return "【本地计算】\n"
                + "每日平摊（今日 100%）：" + percentText(dailyQuota) + "\n"
                + "截至今天累计可用：" + percentText(cumulativeAllowance) + "\n"
                + "今日剩余：" + percentText(dailyDisplay) + "\n"
                + "今日已超：" + ((Double.isFinite(dailyOver) && dailyOver > 0.0001)
                        ? percentText(dailyOver) : "未超") + "\n"
                + "今日重置：还有 " + todayReset + "\n"
                + "未超时通知文字：" + (custom.isEmpty() ? "（空）" : custom);
    }

    private String currentMode() {
        return prefs.getString(QuotaService.KEY_DISPLAY_MODE, QuotaMath.MODE_ALL);
    }

    private double readDouble(String key, double fallback) {
        try {
            return Double.parseDouble(prefs.getString(key, ""));
        } catch (Exception e) {
            return fallback;
        }
    }

    private long remainingMsForDisplay() {
        long lastSuccess = prefs.getLong(QuotaService.KEY_LAST_SUCCESS, 0);
        long weekRemains = prefs.getLong(QuotaService.KEY_WEEK_REMAINS, 0);
        if (weekRemains > 0) {
            long elapsed = lastSuccess > 0
                    ? Math.max(0, System.currentTimeMillis() - lastSuccess)
                    : 0;
            return Math.max(0, weekRemains - elapsed);
        }
        long resetAt = prefs.getLong(QuotaService.KEY_WEEK_RESET, 0);
        if (resetAt > 0) {
            return Math.max(0, resetAt - System.currentTimeMillis());
        }
        return 0;
    }

    private String formatDuration(long ms) {
        long totalSeconds = Math.max(0, ms) / 1000;
        long days = totalSeconds / 86400;
        long hours = (totalSeconds % 86400) / 3600;
        long minutes = (totalSeconds % 3600) / 60;
        long seconds = totalSeconds % 60;
        if (days > 0) {
            return days + " 天 " + hours + " 小时 " + minutes + " 分 " + seconds + " 秒";
        }
        if (hours > 0) {
            return hours + " 小时 " + minutes + " 分 " + seconds + " 秒";
        }
        if (minutes > 0) {
            return minutes + " 分 " + seconds + " 秒";
        }
        return seconds + " 秒";
    }

    private String percentText(double value) {
        return Double.isFinite(value) ? QuotaApi.formatPercent(value) + "%" : "—";
    }

    private String statusText(int status) {
        if (status == 1) {
            return "正常（1）";
        }
        if (status == 2) {
            return "已用尽（2）";
        }
        if (status == 3) {
            return "无此限制（3）";
        }
        return "—";
    }

    private String resetTimeText(long millis) {
        return millis > 0 ? formatTime(millis, "M月d日 HH:mm") : "—";
    }

    private boolean hasNotificationPermission() {
        if (Build.VERSION.SDK_INT < 33) {
            return true;
        }
        return checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED;
    }

    private String formatTime(long millis, String pattern) {
        return new SimpleDateFormat(pattern, Locale.getDefault()).format(new Date(millis));
    }
}
