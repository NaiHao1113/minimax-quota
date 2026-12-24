package com.naihao.minimaxquota;

import android.content.SharedPreferences;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.Iterator;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Orchestrates a RikkaHub fetch and stores the resulting local estimate.
 */
public final class RikkaHubUsageManager {
    private static final Object LOCK = new Object();
    private static final long WEEK_MS = 7L * 24L * 60L * 60L * 1000L;
    private static final String ANALYSIS_VERSION = "split-models-v2";

    private RikkaHubUsageManager() {
    }

    public static boolean refresh(SharedPreferences prefs, long now,
                                  double apiUsed, long weekReset,
                                  double weeklyRemainRaw, double dailyRemainRaw) {
        if (!prefs.getBoolean(QuotaService.KEY_RH_ENABLED, false)) {
            return false;
        }
        synchronized (LOCK) {
            try {
                ensureAnalysisVersion(prefs);
                long weekStart = weekReset > 0L
                        ? weekReset - WEEK_MS : now - WEEK_MS;
                RikkaHubUsageClient.TokenStats stats =
                        RikkaHubUsageClient.fetch(prefs, weekStart, weekReset);
                double tokensPerPercent = readDouble(
                        prefs, QuotaService.KEY_RH_TOKENS_PER_PERCENT, Double.NaN);
                RikkaHubUsageEstimator.Result estimate = null;
                if (Double.isFinite(apiUsed)) {
                    estimate = RikkaHubUsageEstimator.evaluate(
                            prefs, now, apiUsed, weekReset, stats);
                    tokensPerPercent = estimate.tokensPerPercent;
                }
                RikkaHubTokenRate.Result tokenRate = RikkaHubTokenRate.evaluate(
                        prefs, now, weekReset, stats.assistantId, stats.totalTokens);
                double todayEta = etaMillis(
                        dailyRemainRaw, tokensPerPercent, tokenRate);
                double weekEta = etaMillis(
                        weeklyRemainRaw, tokensPerPercent, tokenRate);
                String history = mergeHistory(
                        prefs.getString(QuotaService.KEY_RH_USAGE_HISTORY, ""),
                        stats, now, weekStart, apiUsed);
                SharedPreferences.Editor editor = prefs.edit()
                        .putLong(QuotaService.KEY_RH_PROMPT_TOTAL, stats.promptTokens)
                        .putLong(QuotaService.KEY_RH_COMPLETION_TOTAL,
                                stats.completionTokens)
                        .putLong(QuotaService.KEY_RH_CACHED_TOTAL, stats.cachedTokens)
                        .putLong(QuotaService.KEY_RH_TOTAL_TOKENS, stats.totalTokens)
                        .putLong(QuotaService.KEY_RH_MESSAGE_COUNT, stats.messageCount)
                        .putLong(QuotaService.KEY_RH_OTHER_PROMPT_TOTAL,
                                stats.otherPromptTokens)
                        .putLong(QuotaService.KEY_RH_OTHER_COMPLETION_TOTAL,
                                stats.otherCompletionTokens)
                        .putLong(QuotaService.KEY_RH_OTHER_CACHED_TOTAL,
                                stats.otherCachedTokens)
                        .putLong(QuotaService.KEY_RH_OTHER_TOTAL_TOKENS,
                                stats.otherTotalTokens)
                        .putLong(QuotaService.KEY_RH_OTHER_MESSAGE_COUNT,
                                stats.otherMessageCount)
                        .putString(QuotaService.KEY_RH_OTHER_MODELS,
                                String.join(", ", stats.otherModels))
                        .putLong(QuotaService.KEY_RH_UNKNOWN_PROMPT_TOTAL,
                                stats.unknownPromptTokens)
                        .putLong(QuotaService.KEY_RH_UNKNOWN_COMPLETION_TOTAL,
                                stats.unknownCompletionTokens)
                        .putLong(QuotaService.KEY_RH_UNKNOWN_CACHED_TOTAL,
                                stats.unknownCachedTokens)
                        .putLong(QuotaService.KEY_RH_UNKNOWN_TOTAL_TOKENS,
                                stats.unknownTotalTokens)
                        .putLong(QuotaService.KEY_RH_UNKNOWN_MESSAGE_COUNT,
                                stats.unknownMessageCount)
                        .putInt(QuotaService.KEY_RH_CONVERSATION_COUNT,
                                stats.conversationCount)
                        .putString(QuotaService.KEY_RH_ASSISTANT_ID, stats.assistantId)
                        .putString(QuotaService.KEY_RH_MODELS,
                                String.join(", ", stats.models))
                        .putString(QuotaService.KEY_RH_CONV_CACHE, stats.cacheJson)
                        .putString(QuotaService.KEY_RH_TOKEN_SAMPLES,
                                tokenRate.samplesJson)
                        .putString(QuotaService.KEY_RH_TOKEN_RATE,
                                String.valueOf(tokenRate.tokensPerHour))
                        .putString(QuotaService.KEY_RH_TODAY_ETA,
                                String.valueOf(todayEta))
                        .putString(QuotaService.KEY_RH_WEEK_ETA,
                                String.valueOf(weekEta))
                        .putLong(QuotaService.KEY_RH_WEEK_RESET, weekReset)
                        .putLong(QuotaService.KEY_RH_LAST_SUCCESS, now)
                        .remove(QuotaService.KEY_RH_LAST_ERROR);
                if (history != null) {
                    editor.putString(QuotaService.KEY_RH_USAGE_HISTORY, history);
                }

                if (estimate != null) {
                    editor.putString(QuotaService.KEY_RH_CALIBRATION,
                                    estimate.stateJson)
                            .putString(QuotaService.KEY_RH_TOKENS_PER_PERCENT,
                                    String.valueOf(estimate.tokensPerPercent))
                            .putString(QuotaService.KEY_RH_EST_USED,
                                    String.valueOf(estimate.estimatedUsedPercent))
                            .putString(QuotaService.KEY_RH_API_USED,
                                    String.valueOf(apiUsed));
                } else {
                    editor.putString(QuotaService.KEY_RH_EST_USED, "NaN")
                            .remove(QuotaService.KEY_RH_API_USED);
                }
                editor.commit();
                return true;
            } catch (Exception e) {
                String message = e instanceof RikkaHubUsageClient.ApiException
                        ? e.getMessage()
                        : "读取失败：" + e.getClass().getSimpleName();
                saveError(prefs, message);
                return false;
            }
        }
    }

    public static void saveError(SharedPreferences prefs, String message) {
        if (message == null) {
            message = "读取失败";
        }
        message = message.replace('\n', ' ').replace('\r', ' ').trim();
        if (message.length() > 160) {
            message = message.substring(0, 160) + "…";
        }
        prefs.edit().putString(QuotaService.KEY_RH_LAST_ERROR, message).commit();
    }

    public static void clearUsage(SharedPreferences.Editor editor) {
        editor.remove(QuotaService.KEY_RH_PROMPT_TOTAL)
                .remove(QuotaService.KEY_RH_COMPLETION_TOTAL)
                .remove(QuotaService.KEY_RH_CACHED_TOTAL)
                .remove(QuotaService.KEY_RH_TOTAL_TOKENS)
                .remove(QuotaService.KEY_RH_MESSAGE_COUNT)
                .remove(QuotaService.KEY_RH_CONVERSATION_COUNT)
                .remove(QuotaService.KEY_RH_EST_USED)
                .remove(QuotaService.KEY_RH_API_USED)
                .remove(QuotaService.KEY_RH_TOKENS_PER_PERCENT)
                .remove(QuotaService.KEY_RH_LAST_SUCCESS)
                .remove(QuotaService.KEY_RH_LAST_ERROR)
                .remove(QuotaService.KEY_RH_CONV_CACHE)
                .remove(QuotaService.KEY_RH_CALIBRATION)
                .remove(QuotaService.KEY_RH_ASSISTANT_ID)
                .remove(QuotaService.KEY_RH_TOKEN_SAMPLES)
                .remove(QuotaService.KEY_RH_TOKEN_RATE)
                .remove(QuotaService.KEY_RH_TODAY_ETA)
                .remove(QuotaService.KEY_RH_WEEK_ETA)
                .remove(QuotaService.KEY_RH_WEEK_RESET)
                .remove(QuotaService.KEY_RH_MODELS)
                .remove(QuotaService.KEY_RH_OTHER_PROMPT_TOTAL)
                .remove(QuotaService.KEY_RH_OTHER_COMPLETION_TOTAL)
                .remove(QuotaService.KEY_RH_OTHER_CACHED_TOTAL)
                .remove(QuotaService.KEY_RH_OTHER_TOTAL_TOKENS)
                .remove(QuotaService.KEY_RH_OTHER_MESSAGE_COUNT)
                .remove(QuotaService.KEY_RH_OTHER_MODELS)
                .remove(QuotaService.KEY_RH_UNKNOWN_PROMPT_TOTAL)
                .remove(QuotaService.KEY_RH_UNKNOWN_COMPLETION_TOTAL)
                .remove(QuotaService.KEY_RH_UNKNOWN_CACHED_TOTAL)
                .remove(QuotaService.KEY_RH_UNKNOWN_TOTAL_TOKENS)
                .remove(QuotaService.KEY_RH_UNKNOWN_MESSAGE_COUNT)
                .remove(QuotaService.KEY_RH_TOKEN)
                .remove(QuotaService.KEY_RH_TOKEN_EXP)
                .remove(QuotaService.KEY_RH_TOKEN_BASE);
    }

    public static String formatTokenCount(long value) {
        return String.format(Locale.US, "%,d", Math.max(0L, value));
    }

    private static String mergeHistory(String raw,
                                       RikkaHubUsageClient.TokenStats stats,
                                       long now, long weekStart,
                                       double apiUsed) {
        if (stats.daily.length() == 0 || stats.assistantId.isEmpty()) {
            return raw;
        }
        try {
            JSONObject root = raw == null || raw.isEmpty()
                    ? new JSONObject() : new JSONObject(raw);
            root.put("version", 2);
            root.put("updatedAt", now);
            root.put("timezone", TimeZone.getDefault().getID());
            if (Double.isFinite(apiUsed)) {
                JSONObject quota = root.optJSONObject("quota");
                if (quota == null) {
                    quota = new JSONObject();
                }
                JSONObject window = quota.optJSONObject(
                        String.valueOf(weekStart));
                if (window == null) {
                    window = new JSONObject();
                }
                window.put("usedPercent", apiUsed);
                window.put("updatedAt", now);
                quota.put(String.valueOf(weekStart), window);
                root.put("quota", quota);
            }
            JSONObject assistants = root.optJSONObject("assistants");
            if (assistants == null) {
                assistants = new JSONObject();
            }
            JSONObject assistant = assistants.optJSONObject(stats.assistantId);
            if (assistant == null) {
                assistant = new JSONObject();
            }
            JSONObject days = assistant.optJSONObject("days");
            if (days == null) {
                days = new JSONObject();
            }
            String windowKey = String.valueOf(weekStart);
            Iterator<String> newDays = stats.daily.keys();
            while (newDays.hasNext()) {
                String day = newDays.next();
                JSONObject newModels = stats.daily.optJSONObject(day);
                if (newModels == null) {
                    continue;
                }
                JSONObject oldModels = days.optJSONObject(day);
                if (oldModels == null) {
                    oldModels = new JSONObject();
                }
                Iterator<String> newModelNames = newModels.keys();
                while (newModelNames.hasNext()) {
                    String model = newModelNames.next();
                    JSONObject newItem = newModels.optJSONObject(model);
                    if (newItem == null) {
                        continue;
                    }
                    JSONObject modelEntry = oldModels.optJSONObject(model);
                    if (modelEntry == null) {
                        modelEntry = new JSONObject();
                    }
                    JSONObject windows = modelEntry.optJSONObject("windows");
                    if (windows == null) {
                        windows = new JSONObject();
                    }
                    JSONObject window = windows.optJSONObject(windowKey);
                    if (window == null) {
                        window = new JSONObject();
                    }
                    mergeMax(window, newItem);
                    windows.put(windowKey, window);
                    modelEntry.put("windows", windows);
                    oldModels.put(model, modelEntry);
                }
                days.put(day, oldModels);
            }
            assistant.put("days", days);
            assistants.put(stats.assistantId, assistant);
            root.put("assistants", assistants);
            return root.toString();
        } catch (JSONException e) {
            return raw;
        }
    }

    static void mergeMax(JSONObject target, JSONObject source)
            throws JSONException {
        for (String field : new String[]{
                "prompt", "completion", "cached", "total", "messages"}) {
            target.put(field, Math.max(target.optLong(field, 0L),
                    source.optLong(field, 0L)));
        }
        putMinTime(target, source, "firstAt");
        putMaxTime(target, source, "lastAt");
        JSONObject sourceConversations =
                source.optJSONObject("conversations");
        if (sourceConversations == null) {
            return;
        }
        JSONObject targetConversations =
                target.optJSONObject("conversations");
        if (targetConversations == null) {
            targetConversations = new JSONObject();
            target.put("conversations", targetConversations);
        }
        Iterator<String> ids = sourceConversations.keys();
        while (ids.hasNext()) {
            String id = ids.next();
            JSONObject sourceConversation =
                    sourceConversations.optJSONObject(id);
            if (sourceConversation == null) {
                continue;
            }
            JSONObject targetConversation =
                    targetConversations.optJSONObject(id);
            if (targetConversation == null) {
                targetConversation = new JSONObject();
            }
            String title = sourceConversation.optString("title", "");
            if (!title.isEmpty()) {
                targetConversation.put("title", title);
            }
            for (String field : new String[]{
                    "prompt", "completion", "cached", "total", "messages"}) {
                targetConversation.put(field, Math.max(
                        targetConversation.optLong(field, 0L),
                        sourceConversation.optLong(field, 0L)));
            }
            putMinTime(targetConversation, sourceConversation, "firstAt");
            putMaxTime(targetConversation, sourceConversation, "lastAt");
            targetConversations.put(id, targetConversation);
        }
    }

    private static void putMinTime(JSONObject target, JSONObject source,
                                   String field) throws JSONException {
        long value = source.optLong(field, 0L);
        if (value <= 0L) {
            return;
        }
        long old = target.optLong(field, 0L);
        if (old <= 0L || value < old) {
            target.put(field, value);
        }
    }

    private static void putMaxTime(JSONObject target, JSONObject source,
                                   String field) throws JSONException {
        long value = source.optLong(field, 0L);
        if (value > target.optLong(field, 0L)) {
            target.put(field, value);
        }
    }

    private static void ensureAnalysisVersion(SharedPreferences prefs) {
        if (ANALYSIS_VERSION.equals(
                prefs.getString(QuotaService.KEY_RH_ANALYSIS_VERSION, ""))) {
            return;
        }
        SharedPreferences.Editor editor = prefs.edit();
        clearUsage(editor);
        editor.putString(QuotaService.KEY_RH_ANALYSIS_VERSION, ANALYSIS_VERSION)
                .commit();
    }

    static double etaMillis(double remainingPercent, double tokensPerPercent,
                            RikkaHubTokenRate.Result tokenRate) {
        if (!Double.isFinite(remainingPercent)) {
            return Double.NaN;
        }
        if (remainingPercent <= 0.0001) {
            return 0;
        }
        if (!tokenRate.valid || !Double.isFinite(tokenRate.tokensPerHour)
                || !Double.isFinite(tokensPerPercent) || tokensPerPercent <= 0) {
            return Double.NaN;
        }
        if (tokenRate.tokensPerHour <= 0) {
            return -1;
        }
        double ms = remainingPercent * tokensPerPercent
                / tokenRate.tokensPerHour * 3600000.0;
        return Double.isFinite(ms) ? ms : Double.NaN;
    }

    private static double readDouble(SharedPreferences prefs, String key,
                                     double fallback) {
        try {
            return Double.parseDouble(prefs.getString(key, ""));
        } catch (Exception e) {
            return fallback;
        }
    }
}
