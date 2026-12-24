package com.naihao.minimaxquota;

import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Computes a one-hour RikkaHub token rate from local samples.
 */
public final class RikkaHubTokenRate {
    public static final class Result {
        public final String samplesJson;
        public final boolean valid;
        public final double tokensPerHour;

        Result(String samplesJson, boolean valid, double tokensPerHour) {
            this.samplesJson = samplesJson;
            this.valid = valid;
            this.tokensPerHour = tokensPerHour;
        }
    }

    private static final class Sample {
        final long ts;
        final long tokens;

        Sample(long ts, long tokens) {
            this.ts = ts;
            this.tokens = tokens;
        }
    }

    private static final long WINDOW_MS = 60L * 60L * 1000L;
    private static final long MIN_SPAN_MS = 60L * 1000L;
    private static final int MAX_SAMPLES = 600;

    private RikkaHubTokenRate() {
    }

    public static Result evaluate(SharedPreferences prefs, long now, long weekReset,
                                  String assistantId, long totalTokens) {
        List<Sample> samples = new ArrayList<>();
        String oldAssistant = "";
        long oldWeekReset = Long.MIN_VALUE;
        String raw = prefs.getString(QuotaService.KEY_RH_TOKEN_SAMPLES, "");
        if (raw != null && !raw.isEmpty()) {
            try {
                JSONObject root = new JSONObject(raw);
                oldWeekReset = root.optLong("weekReset", Long.MIN_VALUE);
                oldAssistant = root.optString("assistantId", "");
                JSONArray items = root.optJSONArray("items");
                if (items != null) {
                    for (int i = 0; i < items.length(); i++) {
                        JSONObject item = items.optJSONObject(i);
                        if (item == null) {
                            continue;
                        }
                        long ts = item.optLong("t", 0L);
                        long value = item.optLong("v", 0L);
                        if (ts > 0L && ts <= now && now - ts <= WINDOW_MS) {
                            samples.add(new Sample(ts, Math.max(0L, value)));
                        }
                    }
                }
            } catch (JSONException ignored) {
                samples.clear();
            }
        }

        boolean assistantChanged = !assistantId.isEmpty()
                && !oldAssistant.isEmpty()
                && !oldAssistant.equals(assistantId);
        if (oldWeekReset != weekReset || assistantChanged) {
            samples.clear();
        }

        if (!samples.isEmpty()) {
            long previousTokens = samples.get(samples.size() - 1).tokens;
            if (totalTokens < previousTokens) {
                samples.clear();
            }
        }

        Sample last = samples.isEmpty() ? null : samples.get(samples.size() - 1);
        if (last == null || last.ts != now || last.tokens != totalTokens) {
            samples.add(new Sample(now, Math.max(0L, totalTokens)));
        }
        while (samples.size() > MAX_SAMPLES) {
            samples.remove(0);
        }
        while (!samples.isEmpty() && samples.get(0).ts < now - WINDOW_MS) {
            samples.remove(0);
        }

        boolean valid = false;
        double tokensPerHour = Double.NaN;
        if (samples.size() >= 2) {
            Sample first = samples.get(0);
            Sample newest = samples.get(samples.size() - 1);
            long span = newest.ts - first.ts;
            long delta = newest.tokens - first.tokens;
            if (span >= MIN_SPAN_MS && delta >= 0L) {
                tokensPerHour = delta / (span / 3600000.0);
                valid = Double.isFinite(tokensPerHour);
            }
        }

        JSONObject root = new JSONObject();
        JSONArray items = new JSONArray();
        for (Sample sample : samples) {
            JSONObject item = new JSONObject();
            try {
                item.put("t", sample.ts);
                item.put("v", sample.tokens);
                items.put(item);
            } catch (JSONException ignored) {
                // Primitive values only.
            }
        }
        try {
            root.put("weekReset", weekReset);
            root.put("assistantId", assistantId);
            root.put("items", items);
        } catch (JSONException ignored) {
            // Primitive values only.
        }
        return new Result(root.toString(), valid, tokensPerHour);
    }
}
