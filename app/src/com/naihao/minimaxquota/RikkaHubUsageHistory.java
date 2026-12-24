package com.naihao.minimaxquota;

import android.content.SharedPreferences;

import org.json.JSONObject;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Set;
import java.util.TreeSet;

/**
 * 从每日历史中取出“今日”的 MiniMax 用量。
 * 历史里也会保存其他模型和未识别模型，但这里只把 MiniMax 放进主用量字段。
 */
public final class RikkaHubUsageHistory {
    public static final class TodayStats {
        public long promptTokens;
        public long completionTokens;
        public long cachedTokens;
        public long totalTokens;
        public long messageCount;
        public long otherPromptTokens;
        public long otherCompletionTokens;
        public long otherCachedTokens;
        public long otherTotalTokens;
        public long otherMessageCount;
        public long unknownPromptTokens;
        public long unknownCompletionTokens;
        public long unknownCachedTokens;
        public long unknownTotalTokens;
        public long unknownMessageCount;
        public final Set<String> models = new TreeSet<>();
        public final Set<String> otherModels = new TreeSet<>();
        public final Set<String> conversationIds = new HashSet<>();
    }

    private RikkaHubUsageHistory() {
    }

    public static TodayStats today(SharedPreferences prefs) {
        String raw = prefs.getString(QuotaService.KEY_RH_USAGE_HISTORY, "");
        return parse(raw, LocalDate.now().toString());
    }

    public static TodayStats parse(String raw, String date) {
        TodayStats result = new TodayStats();
        if (raw == null || raw.trim().isEmpty()) {
            return result;
        }
        try {
            JSONObject root = new JSONObject(raw);
            JSONObject assistants = root.optJSONObject("assistants");
            if (assistants == null) {
                return result;
            }
            Iterator<String> assistantIds = assistants.keys();
            while (assistantIds.hasNext()) {
                JSONObject assistant = assistants.optJSONObject(assistantIds.next());
                if (assistant == null) {
                    continue;
                }
                JSONObject days = assistant.optJSONObject("days");
                JSONObject day = days == null ? null : days.optJSONObject(date);
                if (day == null) {
                    continue;
                }
                Iterator<String> modelNames = day.keys();
                while (modelNames.hasNext()) {
                    String modelName = modelNames.next();
                    JSONObject entry = day.optJSONObject(modelName);
                    if (entry == null) {
                        continue;
                    }
                    addEntry(result, modelName, entry);
                }
            }
        } catch (Exception ignored) {
            // 损坏的历史不应让今日统计崩掉。
        }
        return result;
    }

    private static void addEntry(TodayStats result, String modelName, JSONObject entry) {
        JSONObject windows = entry.optJSONObject("windows");
        if (windows == null) {
            addWindow(result, modelName, entry);
            return;
        }
        Iterator<String> names = windows.keys();
        while (names.hasNext()) {
            JSONObject window = windows.optJSONObject(names.next());
            if (window != null) {
                addWindow(result, modelName, window);
            }
        }
    }

    private static void addWindow(TodayStats result, String modelName, JSONObject window) {
        long prompt = window.optLong("prompt", 0L);
        long completion = window.optLong("completion", 0L);
        long cached = window.optLong("cached", 0L);
        long total = window.optLong("total", prompt + completion);
        long messages = window.optLong("messages", 0L);

        if (RikkaHubUsageClient.isMiniMaxModel(modelName)) {
            result.promptTokens += prompt;
            result.completionTokens += completion;
            result.cachedTokens += cached;
            result.totalTokens += total;
            result.messageCount += messages;
            if (!modelName.isEmpty()) {
                result.models.add(modelName);
            }
            JSONObject conversations = window.optJSONObject("conversations");
            if (conversations != null) {
                Iterator<String> ids = conversations.keys();
                while (ids.hasNext()) {
                    result.conversationIds.add(ids.next());
                }
            }
        } else if (isUnknownModel(modelName)) {
            result.unknownPromptTokens += prompt;
            result.unknownCompletionTokens += completion;
            result.unknownCachedTokens += cached;
            result.unknownTotalTokens += total;
            result.unknownMessageCount += messages;
        } else {
            result.otherPromptTokens += prompt;
            result.otherCompletionTokens += completion;
            result.otherCachedTokens += cached;
            result.otherTotalTokens += total;
            result.otherMessageCount += messages;
            if (!modelName.isEmpty()) {
                result.otherModels.add(modelName);
            }
        }
    }

    private static boolean isUnknownModel(String name) {
        return name == null || name.trim().isEmpty() || "未识别".equals(name);
    }
}
