package com.naihao.minimaxquota;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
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

/** RikkaHub 的独立页面：查看本周/今日用量，并检查非 MiniMax 模型识别情况。 */
public class RikkaHubActivity extends Activity {
    private static final String PREF_VIEW_MODE = "rh_view_mode";
    private static final String VIEW_WEEK = "week";
    private static final String VIEW_TODAY = "today";

    private SharedPreferences prefs;
    private Button btnRhWeek;
    private Button btnRhToday;
    private Button btnRhRead;
    private TextView tvRhQuotaLabel;
    private TextView tvRhQuotaPercent;
    private TextView tvRhQuotaOver;
    private TextView tvRhQuotaNote;
    private TextView tvRhQuotaReset;
    private TextView tvRhEtaLabel;
    private TextView tvRhEtaValue;
    private TextView tvRhEstimateLine;
    private TextView tvRhTokenSummary;
    private TextView tvRhTokensDetail;
    private TextView tvRhModelStatus;
    private TextView tvRhMiniMaxModels;
    private TextView tvRhOtherModels;
    private TextView tvRhCheckStatus;
    private ProgressBar progressRhQuota;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private ExecutorService executor;
    private boolean readInFlight;

    private final SharedPreferences.OnSharedPreferenceChangeListener prefListener =
            new SharedPreferences.OnSharedPreferenceChangeListener() {
                @Override
                public void onSharedPreferenceChanged(SharedPreferences sharedPreferences,
                        String key) {
                    refreshUi();
                }
            };

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            updateQuotaCountdown();
            mainHandler.postDelayed(this, 1000L);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (!AppEdition.isBeta(this)) {
            finish();
            return;
        }
        setContentView(R.layout.activity_rikkahub);
        prefs = getSharedPreferences(QuotaService.PREFS, MODE_PRIVATE);
        executor = Executors.newSingleThreadExecutor();

        findViewById(R.id.tvRhBack).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        findViewById(R.id.btnRhSettings).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(RikkaHubActivity.this, SettingsActivity.class));
            }
        });
        btnRhWeek = findViewById(R.id.btnRhWeek);
        btnRhToday = findViewById(R.id.btnRhToday);
        btnRhRead = findViewById(R.id.btnRhRead);
        tvRhQuotaLabel = findViewById(R.id.tvRhQuotaLabel);
        tvRhQuotaPercent = findViewById(R.id.tvRhQuotaPercent);
        tvRhQuotaOver = findViewById(R.id.tvRhQuotaOver);
        tvRhQuotaNote = findViewById(R.id.tvRhQuotaNote);
        tvRhQuotaReset = findViewById(R.id.tvRhQuotaReset);
        tvRhEtaLabel = findViewById(R.id.tvRhEtaLabel);
        tvRhEtaValue = findViewById(R.id.tvRhEtaValue);
        tvRhEstimateLine = findViewById(R.id.tvRhEstimateLine);
        tvRhTokenSummary = findViewById(R.id.tvRhTokenSummary);
        tvRhTokensDetail = findViewById(R.id.tvRhTokensDetail);
        tvRhModelStatus = findViewById(R.id.tvRhModelStatus);
        tvRhMiniMaxModels = findViewById(R.id.tvRhMiniMaxModels);
        tvRhOtherModels = findViewById(R.id.tvRhOtherModels);
        tvRhCheckStatus = findViewById(R.id.tvRhCheckStatus);
        progressRhQuota = findViewById(R.id.progressRhQuota);

        btnRhWeek.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                setViewMode(VIEW_WEEK);
            }
        });
        btnRhToday.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                setViewMode(VIEW_TODAY);
            }
        });
        btnRhRead.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onReadClicked();
            }
        });
        refreshUi();
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (prefs != null) {
            prefs.registerOnSharedPreferenceChangeListener(prefListener);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (prefs != null) {
            refreshUi();
            mainHandler.removeCallbacks(tick);
            mainHandler.post(tick);
        }
    }

    @Override
    protected void onPause() {
        mainHandler.removeCallbacks(tick);
        super.onPause();
    }

    @Override
    protected void onStop() {
        if (prefs != null) {
            prefs.unregisterOnSharedPreferenceChangeListener(prefListener);
        }
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        if (executor != null) {
            executor.shutdownNow();
        }
        mainHandler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    private boolean isWeekView() {
        return !VIEW_TODAY.equals(prefs.getString(PREF_VIEW_MODE, VIEW_WEEK));
    }

    private void setViewMode(String mode) {
        prefs.edit().putString(PREF_VIEW_MODE, mode).apply();
        refreshUi();
    }

    private void refreshUi() {
        if (prefs == null || isFinishing()) {
            return;
        }
        boolean week = isWeekView();
        boolean enabled = prefs.getBoolean(QuotaService.KEY_RH_ENABLED, false);
        styleSegment(btnRhWeek, week);
        styleSegment(btnRhToday, !week);
        updateQuotaCard(week);
        updateUsageCard(week, enabled);
        updateDiagnostics(week, enabled);
        updateReadButton(enabled);
        updateQuotaCountdown();
    }

    private void styleSegment(Button button, boolean selected) {
        button.setBackgroundResource(selected
                ? R.drawable.bg_segment_selected : R.drawable.bg_segment_unselected);
        button.setTextColor(getColor(selected ? R.color.white : R.color.muted));
    }

    private void updateReadButton(boolean enabled) {
        btnRhRead.setEnabled(!readInFlight);
        btnRhRead.setAlpha(readInFlight ? 0.65f : 1f);
        if (readInFlight) {
            btnRhRead.setText(R.string.rh_reading);
        } else if (!enabled) {
            btnRhRead.setText(R.string.rh_enable_first);
        } else {
            btnRhRead.setText(R.string.rh_read);
        }
    }

    private void onReadClicked() {
        if (!prefs.getBoolean(QuotaService.KEY_RH_ENABLED, false)) {
            startActivity(new Intent(this, SettingsActivity.class));
            return;
        }
        if (readInFlight) {
            return;
        }
        readInFlight = true;
        refreshUi();
        final long now = System.currentTimeMillis();
        final double apiUsed = readDouble(QuotaService.KEY_LAST_USED, Double.NaN);
        final long weekReset = prefs.getLong(QuotaService.KEY_WEEK_RESET, 0L);
        final boolean unlimited = prefs.getBoolean(
                QuotaService.KEY_LAST_UNLIMITED, false);
        final double weeklyRaw = unlimited
                ? Double.NaN : readDouble(QuotaService.KEY_LAST_VALUE, Double.NaN);
        final double dailyRaw = unlimited
                ? Double.NaN : readDouble(QuotaService.KEY_LAST_DAILY, Double.NaN);
        executor.execute(new Runnable() {
            @Override
            public void run() {
                final boolean ok = RikkaHubUsageManager.refresh(
                        prefs, now, apiUsed, weekReset, weeklyRaw, dailyRaw);
                if (ok) {
                    RikkaHubUsageHistoryExporter.exportIfDue(
                            getApplicationContext(), prefs, System.currentTimeMillis());
                }
                final String error = prefs.getString(QuotaService.KEY_RH_LAST_ERROR, "");
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        readInFlight = false;
                        if (isFinishing()) {
                            return;
                        }
                        refreshUi();
                        if (ok && QuotaService.isRunning()) {
                            startService(new Intent(RikkaHubActivity.this,
                                    QuotaService.class).setAction(
                                    QuotaService.ACTION_RH_NOTIFY));
                        }
                        if (!ok) {
                            String message = error == null || error.trim().isEmpty()
                                    ? "RikkaHub 读取失败" : error.trim();
                            Toast.makeText(RikkaHubActivity.this,
                                    message, Toast.LENGTH_LONG).show();
                        }
                    }
                });
            }
        });
    }

    private void updateQuotaCard(boolean week) {
        boolean unlimited = prefs.getBoolean(QuotaService.KEY_LAST_UNLIMITED, false);
        boolean hasValue = prefs.contains(week
                ? QuotaService.KEY_LAST_VALUE : QuotaService.KEY_LAST_DAILY);
        tvRhQuotaLabel.setText(week ? R.string.rh_quota_week : R.string.rh_quota_today);
        tvRhQuotaNote.setText(week ? R.string.mode_note_all : R.string.mode_note_daily);
        progressRhQuota.setProgressTintList(
                ColorStateList.valueOf(getColor(R.color.purple)));
        tvRhQuotaPercent.setTextColor(getColor(R.color.purple));
        tvRhQuotaOver.setVisibility(View.GONE);

        double remaining;
        boolean over = false;
        if (unlimited) {
            tvRhQuotaPercent.setText(R.string.unlimited);
            progressRhQuota.setProgress(100);
            tvRhQuotaNote.setText("周额度不限");
            tvRhQuotaOver.setVisibility(View.GONE);
            return;
        }
        if (!hasValue) {
            tvRhQuotaPercent.setText(R.string.value_placeholder);
            progressRhQuota.setProgress(0);
            tvRhQuotaOver.setVisibility(View.GONE);
            return;
        }
        if (week) {
            remaining = readDouble(QuotaService.KEY_LAST_VALUE, Double.NaN);
        } else {
            double total = readDouble(QuotaService.KEY_LAST_TOTAL, 100);
            double used = readDouble(QuotaService.KEY_LAST_USED, Double.NaN);
            long weekRemaining = remainingMsForDisplay();
            double dailyRemain = QuotaMath.dailyRemaining(total, used, weekRemaining);
            remaining = QuotaMath.dailyRemainPercentOfDay(total, dailyRemain);
            double dailyOver = QuotaMath.dailyOverPercent(total, used, weekRemaining);
            if (Double.isFinite(dailyOver) && dailyOver > 0.0001) {
                over = true;
                tvRhQuotaOver.setText("今日已超 " + QuotaApi.formatPercent(dailyOver) + "%");
                tvRhQuotaOver.setVisibility(View.VISIBLE);
            }
        }
        if (!Double.isFinite(remaining)) {
            tvRhQuotaPercent.setText(R.string.value_placeholder);
            progressRhQuota.setProgress(0);
            return;
        }
        double value = Math.max(0, Math.min(100, remaining));
        if (over) {
            value = 0;
            tvRhQuotaPercent.setTextColor(getColor(R.color.error));
            progressRhQuota.setProgressTintList(
                    ColorStateList.valueOf(getColor(R.color.error)));
        }
        tvRhQuotaPercent.setText(QuotaApi.formatPercent(value) + "%");
        progressRhQuota.setProgress((int) Math.round(value));
    }

    private void updateUsageCard(boolean week, boolean enabled) {
        boolean unlimited = prefs.getBoolean(QuotaService.KEY_LAST_UNLIMITED, false);
        long lastSuccess = prefs.getLong(QuotaService.KEY_RH_LAST_SUCCESS, 0L);
        double tokenRate = readDouble(QuotaService.KEY_RH_TOKEN_RATE, Double.NaN);
        double tokensPerPercent = readDouble(
                QuotaService.KEY_RH_TOKENS_PER_PERCENT, Double.NaN);
        double apiUsed = readDouble(QuotaService.KEY_RH_API_USED, Double.NaN);
        double estimated = readDouble(QuotaService.KEY_RH_EST_USED, Double.NaN);
        double eta = readDouble(week
                ? QuotaService.KEY_RH_WEEK_ETA : QuotaService.KEY_RH_TODAY_ETA,
                Double.NaN);
        long etaWeekReset = prefs.getLong(QuotaService.KEY_RH_WEEK_RESET, 0L);
        long currentWeekReset = prefs.getLong(QuotaService.KEY_WEEK_RESET, 0L);
        if (etaWeekReset <= 0L || currentWeekReset <= 0L
                || etaWeekReset != currentWeekReset) {
            eta = Double.NaN;
        }

        tvRhEtaLabel.setText(week ? R.string.rh_eta_week : R.string.rh_eta_today);
        tvRhEtaValue.setTextColor(getColor(R.color.purple));
        if (!enabled) {
            tvRhEtaValue.setText(R.string.value_placeholder);
            tvRhEtaValue.setTextColor(getColor(R.color.muted));
            tvRhEstimateLine.setText(R.string.rh_not_enabled_body);
        } else if (unlimited) {
            tvRhEtaValue.setText("额度不限");
            tvRhEtaValue.setTextColor(getColor(R.color.purple));
            tvRhEstimateLine.setText("周额度不限，不需要预计用完时间");
        } else if (lastSuccess <= 0L) {
            tvRhEtaValue.setText(R.string.value_placeholder);
            tvRhEtaValue.setTextColor(getColor(R.color.muted));
            String apiLine = Double.isFinite(apiUsed)
                    ? "周额度：接口 " + percentText(apiUsed)
                    + " · 估算 " + percentText(estimated)
                    : "周额度：等待主额度数据";
            tvRhEstimateLine.setText("尚未读取 RikkaHub\n" + apiLine);
        } else {
            double dailyOver = readDouble(QuotaService.KEY_LAST_DAILY_OVER, Double.NaN);
            String apiLine = Double.isFinite(apiUsed)
                    ? "周额度：接口 " + percentText(apiUsed)
                    + " · 估算 " + percentText(estimated)
                    : "周额度：等待主额度数据";
            tvRhEstimateLine.setText(apiLine);
            if (!week && Double.isFinite(dailyOver) && dailyOver > 0.0001) {
                tvRhEtaValue.setText("已超");
                tvRhEtaValue.setTextColor(getColor(R.color.error));
            } else if (!Double.isFinite(eta)) {
                if (!Double.isFinite(apiUsed)) {
                    tvRhEtaValue.setText("等待主额度数据");
                } else if (!Double.isFinite(tokensPerPercent)) {
                    tvRhEtaValue.setText("等待额度校准");
                } else if (!Double.isFinite(tokenRate)) {
                    tvRhEtaValue.setText("等待 token 速度");
                } else {
                    tvRhEtaValue.setText(R.string.value_placeholder);
                }
                tvRhEtaValue.setTextColor(getColor(R.color.muted));
            } else if (eta < 0) {
                tvRhEtaValue.setText("按当前速度不会用完");
            } else if (eta <= 0) {
                tvRhEtaValue.setText("已用完");
                tvRhEtaValue.setTextColor(getColor(R.color.error));
            } else {
                long boundary = week
                        ? remainingMsForDisplay()
                        : QuotaMath.todayRemainingMs(remainingMsForDisplay());
                if (boundary > 0L && eta >= boundary) {
                    tvRhEtaValue.setText(week
                            ? "本周重置前不会用完" : "今天结束前不会用完");
                } else {
                    tvRhEtaValue.setText(
                            QuotaSpeedEstimator.formatEstimateDuration((long) eta));
                }
            }
        }

        long prompt;
        long completion;
        long cached;
        long messages;
        long conversations;
        String models;
        long otherMessages;
        long otherTotal;
        long unknownMessages;
        long unknownTotal;
        if (week) {
            prompt = prefs.getLong(QuotaService.KEY_RH_PROMPT_TOTAL, 0L);
            completion = prefs.getLong(QuotaService.KEY_RH_COMPLETION_TOTAL, 0L);
            cached = prefs.getLong(QuotaService.KEY_RH_CACHED_TOTAL, 0L);
            messages = prefs.getLong(QuotaService.KEY_RH_MESSAGE_COUNT, 0L);
            // RikkaHubUsageManager stores this particular count as an int.
            conversations = prefs.getInt(QuotaService.KEY_RH_CONVERSATION_COUNT, 0);
            models = prefs.getString(QuotaService.KEY_RH_MODELS, "");
            otherMessages = prefs.getLong(
                    QuotaService.KEY_RH_OTHER_MESSAGE_COUNT, 0L);
            otherTotal = prefs.getLong(
                    QuotaService.KEY_RH_OTHER_TOTAL_TOKENS, 0L);
            unknownMessages = prefs.getLong(
                    QuotaService.KEY_RH_UNKNOWN_MESSAGE_COUNT, 0L);
            unknownTotal = prefs.getLong(
                    QuotaService.KEY_RH_UNKNOWN_TOTAL_TOKENS, 0L);
        } else {
            RikkaHubUsageHistory.TodayStats today = RikkaHubUsageHistory.today(prefs);
            prompt = today.promptTokens;
            completion = today.completionTokens;
            cached = today.cachedTokens;
            messages = today.messageCount;
            conversations = today.conversationIds.size();
            models = join(today.models);
            otherMessages = today.otherMessageCount;
            otherTotal = today.otherTotalTokens;
            unknownMessages = today.unknownMessageCount;
            unknownTotal = today.unknownTotalTokens;
        }

        long total = prompt + completion;
        tvRhTokenSummary.setText((week ? "当前助手本周" : "今日历史") + " MiniMax "
                + RikkaHubUsageManager.formatTokenCount(total) + " tokens");
        StringBuilder detail = new StringBuilder();
        detail.append("输入：").append(RikkaHubUsageManager.formatTokenCount(prompt))
                .append(" · 输出：")
                .append(RikkaHubUsageManager.formatTokenCount(completion))
                .append("\n缓存：")
                .append(RikkaHubUsageManager.formatTokenCount(cached));
        if (cached > 0L && prompt > 0L) {
            double share = Math.max(0, Math.min(100, cached * 100.0 / prompt));
            detail.append("（占输入 ")
                    .append(String.format(Locale.US, "%.1f", share)).append("%）");
        }
        detail.append("\n消息：").append(messages)
                .append(" · 会话：").append(conversations)
                .append("\n计入模型：")
                .append(models == null || models.trim().isEmpty() ? "—" : models.trim())
                .append("\n最近 1 小时速度：");
        if (Double.isFinite(tokenRate)) {
            detail.append(RikkaHubUsageManager.formatTokenCount((long) tokenRate))
                    .append(" token/小时");
        } else {
            detail.append("等待第二次读取");
        }
        detail.append("\n每 1% 额度约 ");
        if (Double.isFinite(tokensPerPercent) && tokensPerPercent > 0) {
            detail.append(RikkaHubUsageManager.formatTokenCount(
                    Math.round(tokensPerPercent))).append(" tokens");
        } else {
            detail.append("—");
        }
        tvRhTokensDetail.setText(detail.toString());
    }

    private void updateDiagnostics(boolean week, boolean enabled) {
        long lastSuccess = prefs.getLong(QuotaService.KEY_RH_LAST_SUCCESS, 0L);
        long minimaxMessages;
        long otherMessages;
        long unknownMessages;
        long otherTotal;
        long unknownTotal;
        String minimaxModels;
        String otherModels;
        boolean hasData;
        if (week) {
            minimaxMessages = prefs.getLong(QuotaService.KEY_RH_MESSAGE_COUNT, 0L);
            otherMessages = prefs.getLong(
                    QuotaService.KEY_RH_OTHER_MESSAGE_COUNT, 0L);
            unknownMessages = prefs.getLong(
                    QuotaService.KEY_RH_UNKNOWN_MESSAGE_COUNT, 0L);
            otherTotal = prefs.getLong(
                    QuotaService.KEY_RH_OTHER_TOTAL_TOKENS, 0L);
            unknownTotal = prefs.getLong(
                    QuotaService.KEY_RH_UNKNOWN_TOTAL_TOKENS, 0L);
            minimaxModels = prefs.getString(QuotaService.KEY_RH_MODELS, "");
            otherModels = prefs.getString(QuotaService.KEY_RH_OTHER_MODELS, "");
            hasData = lastSuccess > 0L;
        } else {
            RikkaHubUsageHistory.TodayStats today = RikkaHubUsageHistory.today(prefs);
            minimaxMessages = today.messageCount;
            otherMessages = today.otherMessageCount;
            unknownMessages = today.unknownMessageCount;
            otherTotal = today.otherTotalTokens;
            unknownTotal = today.unknownTotalTokens;
            minimaxModels = join(today.models);
            otherModels = join(today.otherModels);
            hasData = minimaxMessages + otherMessages + unknownMessages > 0;
        }
        long totalMessages = minimaxMessages + otherMessages + unknownMessages;

        tvRhModelStatus.setTextColor(getColor(R.color.muted));
        if (!enabled) {
            tvRhModelStatus.setText(R.string.rh_check_not_enabled);
        } else if (week && lastSuccess <= 0L) {
            tvRhModelStatus.setText(R.string.rh_check_wait);
        } else if (!hasData || totalMessages <= 0L) {
            tvRhModelStatus.setText(week
                    ? R.string.rh_check_no_data : R.string.rh_check_no_data);
        } else if (unknownMessages > 0L) {
            tvRhModelStatus.setText(getString(
                    R.string.rh_check_unknown_fmt, unknownMessages));
            tvRhModelStatus.setTextColor(getColor(R.color.error));
        } else if (minimaxMessages <= 0L) {
            tvRhModelStatus.setText(R.string.rh_check_minimax_missing);
            tvRhModelStatus.setTextColor(getColor(R.color.error));
        } else {
            tvRhModelStatus.setText(R.string.rh_check_normal);
            tvRhModelStatus.setTextColor(getColor(R.color.green));
        }

        tvRhMiniMaxModels.setText("已计入 MiniMax："
                + (minimaxModels == null || minimaxModels.trim().isEmpty()
                ? "无" : minimaxModels.trim()));

        StringBuilder other = new StringBuilder();
        other.append(getString(R.string.rh_check_other_models));
        if (otherMessages <= 0L) {
            other.append("无");
        } else {
            other.append(otherModels == null || otherModels.trim().isEmpty()
                    ? "其他" : otherModels.trim());
            other.append(" · ").append(otherMessages).append(" 条 · ")
                    .append(RikkaHubUsageManager.formatTokenCount(otherTotal))
                    .append(" tokens");
        }
        if (unknownMessages > 0L) {
            other.append("\n未识别模型：").append(unknownMessages)
                    .append(" 条 · ")
                    .append(RikkaHubUsageManager.formatTokenCount(unknownTotal))
                    .append(" tokens");
        }
        tvRhOtherModels.setText(other.toString());

        if (!enabled) {
            tvRhCheckStatus.setText("未启用。请在设置中打开 RikkaHub 用量读取。");
            tvRhCheckStatus.setTextColor(getColor(R.color.muted));
            return;
        }
        String error = prefs.getString(QuotaService.KEY_RH_LAST_ERROR, "");
        error = error == null ? "" : error.trim();
        if (readInFlight) {
            tvRhCheckStatus.setText(R.string.rh_reading);
            tvRhCheckStatus.setTextColor(getColor(R.color.purple));
        } else if (!error.isEmpty()) {
            String text = getString(R.string.rh_read_error, error);
            if (lastSuccess > 0L) {
                text += " · 上次成功 "
                        + formatTime(lastSuccess, "HH:mm:ss");
            }
            tvRhCheckStatus.setText(text);
            tvRhCheckStatus.setTextColor(getColor(R.color.error));
        } else if (lastSuccess > 0L) {
            tvRhCheckStatus.setText(getString(R.string.rh_read_status,
                    formatTime(lastSuccess, "HH:mm:ss")));
            tvRhCheckStatus.setTextColor(getColor(R.color.muted));
        } else {
            tvRhCheckStatus.setText("尚未读取。点击上方「读取 RikkaHub」。");
            tvRhCheckStatus.setTextColor(getColor(R.color.muted));
        }
    }

    private void updateQuotaCountdown() {
        if (prefs == null || tvRhQuotaReset == null) {
            return;
        }
        long lastSuccess = prefs.getLong(QuotaService.KEY_LAST_SUCCESS, 0L);
        long resetAt = prefs.getLong(QuotaService.KEY_WEEK_RESET, 0L);
        if (lastSuccess <= 0L && resetAt <= 0L) {
            tvRhQuotaReset.setText("重置时间：—");
            return;
        }
        if (prefs.getBoolean(QuotaService.KEY_LAST_UNLIMITED, false)) {
            tvRhQuotaReset.setText("额度不限，无重置时间");
            return;
        }
        long weeklyRemaining = remainingMsForDisplay();
        if (weeklyRemaining <= 0L) {
            tvRhQuotaReset.setText("即将重置");
            return;
        }
        if (isWeekView()) {
            String absolute = resetAt > 0L
                    ? "（" + formatTime(resetAt, "M月d日 HH:mm") + "）" : "";
            tvRhQuotaReset.setText("周额度重置：还有 "
                    + formatDuration(weeklyRemaining) + absolute);
        } else {
            tvRhQuotaReset.setText("今日重置：还有 "
                    + formatDuration(QuotaMath.todayRemainingMs(weeklyRemaining)));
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

    private double readDouble(String key, double fallback) {
        try {
            return Double.parseDouble(prefs.getString(key, ""));
        } catch (Exception e) {
            return fallback;
        }
    }

    private String percentText(double value) {
        return Double.isFinite(value) ? QuotaApi.formatPercent(value) + "%" : "—";
    }

    private String join(java.util.Set<String> values) {
        if (values == null || values.isEmpty()) {
            return "";
        }
        StringBuilder builder = new StringBuilder();
        for (String value : values) {
            if (value == null || value.trim().isEmpty()) {
                continue;
            }
            if (builder.length() > 0) {
                builder.append(", ");
            }
            builder.append(value.trim());
        }
        return builder.toString();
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

    private String formatTime(long millis, String pattern) {
        return new SimpleDateFormat(pattern, Locale.getDefault()).format(new Date(millis));
    }
}
