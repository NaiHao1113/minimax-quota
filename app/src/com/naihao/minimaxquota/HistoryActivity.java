package com.naihao.minimaxquota;

import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Local-only daily MiniMax usage summary. This screen never calls RikkaHub or
 * MiniMax; it renders the history already saved on the device.
 */
public class HistoryActivity extends Activity {
    private SharedPreferences prefs;
    private LinearLayout container;
    private TextView subtitle;
    private Map<Long, Double> quotaUsed = new HashMap<>();
    private Map<Long, Long> windowTokens = new HashMap<>();
    private double fallbackTokensPerPercent = Double.NaN;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_usage_history);
        prefs = getSharedPreferences(QuotaService.PREFS, MODE_PRIVATE);
        container = findViewById(R.id.historyContainer);
        subtitle = findViewById(R.id.tvHistorySubtitle);
        findViewById(R.id.tvHistoryBack).setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        finish();
                    }
                });
    }

    @Override
    protected void onResume() {
        super.onResume();
        try {
            render(readStringPreference(QuotaService.KEY_RH_USAGE_HISTORY));
        } catch (Throwable error) {
            CrashLogger.write(this, "HistoryActivity.render", error);
            showHistoryError(error);
        }
    }

    private void render(String raw) {
        Map<String, DaySummary> byDate = new HashMap<>();
        quotaUsed = new HashMap<>();
        windowTokens = new HashMap<>();
        fallbackTokensPerPercent = readDoublePreference(
                QuotaService.KEY_RH_TOKENS_PER_PERCENT, Double.NaN);
        long updatedAt = 0L;
        if (raw != null && !raw.trim().isEmpty()) {
            try {
                JSONObject root = new JSONObject(raw);
                updatedAt = root.optLong("updatedAt", 0L);
                JSONObject quota = root.optJSONObject("quota");
                if (quota != null) {
                    Iterator<String> quotaKeys = quota.keys();
                    while (quotaKeys.hasNext()) {
                        String key = quotaKeys.next();
                        long start = parseLong(key);
                        JSONObject window =
                                quota.optJSONObject(key);
                        double used = window == null
                                ? Double.NaN
                                : window.optDouble(
                                "usedPercent", Double.NaN);
                        if (start > 0L && Double.isFinite(used)) {
                            quotaUsed.put(start, used);
                        }
                    }
                }
                JSONObject assistants = root.optJSONObject("assistants");
                if (assistants != null) {
                    Iterator<String> assistantIds = assistants.keys();
                    while (assistantIds.hasNext()) {
                        JSONObject assistant =
                                assistants.optJSONObject(assistantIds.next());
                        if (assistant == null) {
                            continue;
                        }
                        JSONObject days = assistant.optJSONObject("days");
                        if (days == null) {
                            continue;
                        }
                        Iterator<String> dates = days.keys();
                        while (dates.hasNext()) {
                            String date = dates.next();
                            JSONObject models = days.optJSONObject(date);
                            if (models == null) {
                                continue;
                            }
                            Iterator<String> names = models.keys();
                            while (names.hasNext()) {
                                String modelName = names.next();
                                if (!isMiniMax(modelName)) {
                                    continue;
                                }
                                JSONObject model =
                                        models.optJSONObject(modelName);
                                if (model == null) {
                                    continue;
                                }
                                DaySummary day = byDate.get(date);
                                if (day == null) {
                                    day = new DaySummary(date);
                                    byDate.put(date, day);
                                }
                                collect(day, modelName, model);
                            }
                        }
                    }
                }
            } catch (Exception ignored) {
                // A corrupt cache is rendered as empty; the raw history file
                // remains available for recovery.
            }
        }
        for (DaySummary day : byDate.values()) {
            for (Map.Entry<Long, WindowSummary> entry
                    : day.windows.entrySet()) {
                Long old = windowTokens.get(entry.getKey());
                windowTokens.put(entry.getKey(),
                        old == null ? entry.getValue().total
                                : old + entry.getValue().total);
            }
        }
        String subtitleText = getString(R.string.history_subtitle);
        long latestQuotaStart = 0L;
        double latestQuotaUsed = Double.NaN;
        for (Map.Entry<Long, Double> entry : quotaUsed.entrySet()) {
            if (entry.getKey() > latestQuotaStart) {
                latestQuotaStart = entry.getKey();
                latestQuotaUsed = entry.getValue();
            }
        }
        if (Double.isFinite(latestQuotaUsed)) {
            subtitleText += " · 当前周接口已用 "
                    + formatPercent(latestQuotaUsed, false);
        }
        if (updatedAt > 0L) {
            subtitleText += " · 更新于 " + formatTime(updatedAt, "HH:mm");
        }
        subtitle.setText(subtitleText);

        container.removeAllViews();
        if (byDate.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText(R.string.history_empty);
            empty.setTextSize(14f);
            empty.setTextColor(getColor(R.color.muted));
            empty.setLineSpacing(dp(3), 1f);
            container.addView(empty);
            return;
        }
        List<DaySummary> days = new ArrayList<>(byDate.values());
        Collections.sort(days, new Comparator<DaySummary>() {
            @Override
            public int compare(DaySummary a, DaySummary b) {
                return b.date.compareTo(a.date);
            }
        });
        for (DaySummary day : days) {
            addCard(day);
        }
    }

    private void collect(DaySummary day, String modelName,
                         JSONObject model) {
        day.modelNames.add(modelName);
        JSONObject windows = model.optJSONObject("windows");
        if (windows != null && windows.length() > 0) {
            Iterator<String> keys = windows.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                long windowStart = parseLong(key);
                JSONObject window = windows.optJSONObject(key);
                if (window == null) {
                    continue;
                }
                day.prompt += window.optLong("prompt", 0L);
                day.completion += window.optLong("completion", 0L);
                day.cached += window.optLong("cached", 0L);
                day.total += window.optLong("total", 0L);
                day.messages += window.optLong("messages", 0L);
                addRange(day, window.optLong("firstAt", 0L),
                        window.optLong("lastAt", 0L));
                WindowSummary summary = new WindowSummary();
                summary.messages = window.optLong("messages", 0L);
                summary.total = window.optLong("total", 0L);
                if (windowStart > 0L) {
                    WindowSummary existing = day.windows.get(windowStart);
                    if (existing != null) {
                        existing.messages += summary.messages;
                        existing.total += summary.total;
                    } else {
                        day.windows.put(windowStart, summary);
                    }
                }
                JSONObject conversations =
                        window.optJSONObject("conversations");
                if (conversations != null) {
                    Iterator<String> ids = conversations.keys();
                    while (ids.hasNext()) {
                        String id = ids.next();
                        JSONObject conversation =
                                conversations.optJSONObject(id);
                        if (conversation == null) {
                            continue;
                        }
                        ConversationSummary item = day.conversations.get(id);
                        if (item == null) {
                            item = new ConversationSummary();
                            item.id = id;
                            day.conversations.put(id, item);
                        }
                        String title = cleanTitle(conversation.optString(
                                "title", ""));
                        if (!title.isEmpty()) {
                            item.title = title;
                        }
                        item.messages += conversation.optLong("messages", 0L);
                    }
                }
            }
            return;
        }

        // v1 history: total only, no conversation or time detail.
        day.prompt += model.optLong("prompt", 0L);
        day.completion += model.optLong("completion", 0L);
        day.cached += model.optLong("cached", 0L);
        day.total += model.optLong("total", 0L);
        day.messages += model.optLong("messages", 0L);
        day.legacy = true;
    }

    private void addCard(DaySummary day) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.bg_card);
        int padding = dp(18);
        card.setPadding(padding, padding, padding, padding);
        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        cardParams.topMargin = dp(14);
        container.addView(card, cardParams);

        addText(card, formatDate(day.date), 18f, R.color.text, true, 0);
        String modelLabel = String.join(" / ", day.modelNames);
        addText(card, modelLabel, 13f, R.color.purple, false, 2);

        String summary = "会话："
                + (day.conversations.isEmpty() ? "—"
                : String.valueOf(day.conversations.size()))
                + " 个 · 回复：" + formatNumber(day.messages) + " 次";
        addText(card, summary, 14f, R.color.text, false, 8);

        if (!day.conversations.isEmpty()) {
            List<ConversationSummary> conversations =
                    new ArrayList<>(day.conversations.values());
            Collections.sort(conversations,
                    new Comparator<ConversationSummary>() {
                        @Override
                        public int compare(ConversationSummary a,
                                           ConversationSummary b) {
                            return Long.compare(b.messages, a.messages);
                        }
                    });
            StringBuilder lines = new StringBuilder();
            int shown = 0;
            for (ConversationSummary conversation : conversations) {
                if (shown >= 8) {
                    lines.append("\n· 另有 ")
                            .append(conversations.size() - shown)
                            .append(" 个会话");
                    break;
                }
                if (lines.length() > 0) {
                    lines.append('\n');
                }
                lines.append("· ")
                        .append(conversation.title)
                        .append("：")
                        .append(formatNumber(conversation.messages))
                        .append(" 次");
                shown++;
            }
            addText(card, lines.toString(), 12f, R.color.muted,
                    false, 4);
        }

        addText(card,
                "输入：" + formatNumber(day.prompt)
                        + "（缓存 " + formatNumber(day.cached)
                        + "，命中 " + formatHit(day.cached, day.prompt) + "）",
                13f, R.color.text, false, 10);
        addText(card, "输出：" + formatNumber(day.completion),
                13f, R.color.text, false, 2);
        addText(card, "总 Token：" + formatNumber(day.total),
                14f, R.color.purple, true, 4);

        if (day.firstAt > 0L) {
            String range = formatTime(day.firstAt, "HH:mm");
            String last = formatTime(day.lastAt, "HH:mm");
            if (!range.equals(last)) {
                range += "–" + last;
            }
            addText(card, "使用时间：" + range, 12f, R.color.muted,
                    false, 8);
        }

        long latestWindow = 0L;
        for (Long start : day.windows.keySet()) {
            if (start > latestWindow) {
                latestWindow = start;
            }
        }
        WindowSummary latest = day.windows.get(latestWindow);
        double estimatedPercent = Double.NaN;
        if (latestWindow > 0L && latest != null) {
            Double used = quotaUsed.get(latestWindow);
            Long allTokens = windowTokens.get(latestWindow);
            if (used != null && allTokens != null && allTokens > 0L) {
                estimatedPercent = used * latest.total
                        / (double) allTokens;
            } else if (Double.isFinite(fallbackTokensPerPercent)
                    && fallbackTokensPerPercent > 0.0) {
                estimatedPercent = latest.total
                        / fallbackTokensPerPercent;
            }
        }
        if (Double.isFinite(estimatedPercent)) {
            String estimateText = "本日估算使用周额度：约 "
                    + formatPercent(estimatedPercent, true);
            if (day.windows.size() > 1) {
                estimateText += "（当前周窗口部分）";
            }
            addText(card, estimateText, 13f, R.color.purple,
                    false, 4);
        }
        if (latestWindow > 0L && latest != null
                && localDate(latestWindow).equals(day.date)) {
            addText(card,
                    "周额度重置后（" + formatTime(latestWindow, "HH:mm")
                            + " 起）：" + formatNumber(latest.messages)
                            + " 次回复，" + formatNumber(latest.total)
                            + " Token",
                    13f, R.color.green, false, 6);
        }

        if (day.legacy && day.conversations.isEmpty()) {
            addText(card, "这条是旧版本地记录，未保存会话明细。",
                    12f, R.color.muted, false, 6);
        }
    }

    private void showHistoryError(Throwable error) {
        try {
            if (container == null) {
                return;
            }
            container.removeAllViews();
            String message = error.getMessage();
            String text = "历史记录加载失败\n"
                    + error.getClass().getName()
                    + (message == null || message.trim().isEmpty()
                    ? "" : "：" + message)
                    + "\n\n错误日志已写入 Download/DSH-Go，"
                    + "文件名以 minimax-crash- 开头。";
            TextView view = new TextView(this);
            view.setText(text);
            view.setTextSize(13f);
            view.setTextColor(getColor(R.color.error));
            view.setLineSpacing(dp(3), 1f);
            container.addView(view);
        } catch (Throwable ignored) {
        }
    }

    private TextView addText(LinearLayout parent, String text, float sizeSp,
                             int colorRes, boolean bold, int topMarginDp) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(sizeSp);
        view.setTextColor(getColor(colorRes));
        view.setLineSpacing(dp(2), 1f);
        if (bold) {
            view.setTypeface(Typeface.create("sans-serif-medium",
                    Typeface.BOLD));
        }
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(topMarginDp);
        parent.addView(view, params);
        return view;
    }

    private boolean isMiniMax(String modelName) {
        String lower = modelName.toLowerCase(Locale.US);
        return lower.contains("minimax") && !lower.contains("deepseek");
    }

    private String formatDate(String date) {
        try {
            LocalDate localDate = LocalDate.parse(date);
            String text = localDate.getYear() + "年"
                    + localDate.getMonthValue() + "月"
                    + localDate.getDayOfMonth() + "日";
            if (localDate.equals(LocalDate.now())) {
                text += " · 今天";
            }
            return text;
        } catch (Exception e) {
            return date;
        }
    }

    private String localDate(long epochMs) {
        return Instant.ofEpochMilli(epochMs)
                .atZone(ZoneId.systemDefault())
                .toLocalDate()
                .toString();
    }

    private String formatTime(long epochMs, String pattern) {
        return new SimpleDateFormat(pattern, Locale.CHINA)
                .format(new Date(epochMs));
    }

    private String formatNumber(long value) {
        return String.format(Locale.US, "%,d", Math.max(0L, value));
    }

    private String formatHit(long cached, long prompt) {
        if (prompt <= 0L) {
            return "—";
        }
        return String.format(Locale.US, "%.1f%%",
                Math.max(0, Math.min(100, cached * 100.0 / prompt)));
    }

    private String formatPercent(double value, boolean oneDecimal) {
        if (!Double.isFinite(value)) {
            return "—";
        }
        if (oneDecimal
                || Math.abs(value - Math.rint(value)) >= 0.05) {
            return String.format(Locale.US, "%.1f%%", value);
        }
        return String.format(Locale.US, "%.0f%%", value);
    }

    private long parseLong(String value) {
        try {
            return Long.parseLong(value);
        } catch (Exception e) {
            return 0L;
        }
    }

    private double parseDouble(String value) {
        try {
            return Double.parseDouble(value);
        } catch (Exception e) {
            return Double.NaN;
        }
    }

    private String readStringPreference(String key) {
        try {
            Object value = prefs.getAll().get(key);
            if (value instanceof String) {
                return (String) value;
            }
        } catch (Throwable ignored) {
        }
        return "";
    }

    private double readDoublePreference(String key, double fallback) {
        try {
            Object value = prefs.getAll().get(key);
            if (value instanceof String) {
                return Double.parseDouble((String) value);
            }
            if (value instanceof Number) {
                return ((Number) value).doubleValue();
            }
        } catch (Throwable ignored) {
        }
        return fallback;
    }

    private String cleanTitle(String title) {
        if (title == null) {
            return "未命名会话";
        }
        String cleaned = title.replace('\n', ' ').replace('\r', ' ')
                .trim();
        return cleaned.isEmpty() ? "未命名会话" : cleaned;
    }

    private void addRange(DaySummary day, long first, long last) {
        if (first > 0L && (day.firstAt <= 0L || first < day.firstAt)) {
            day.firstAt = first;
        }
        if (last > day.lastAt) {
            day.lastAt = last;
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources()
                .getDisplayMetrics().density);
    }

    private static final class DaySummary {
        final String date;
        long prompt;
        long completion;
        long cached;
        long total;
        long messages;
        long firstAt;
        long lastAt;
        boolean legacy;
        final Map<Long, WindowSummary> windows = new HashMap<>();
        final Map<String, ConversationSummary> conversations =
                new HashMap<>();
        final Set<String> modelNames = new TreeSet<>();

        DaySummary(String date) {
            this.date = date;
        }
    }

    private static final class WindowSummary {
        long messages;
        long total;
    }

    private static final class ConversationSummary {
        String id;
        String title = "未命名会话";
        long messages;
    }
}
