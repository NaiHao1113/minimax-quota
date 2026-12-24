package com.naihao.minimaxquota;

import android.content.SharedPreferences;

import org.json.JSONException;
import org.json.JSONObject;

/**
 * De-quantizes the weekly used percentage using RikkaHub token counts.
 *
 * The MiniMax endpoint reports whole percentages. This estimator keeps the
 * API value as the anchor and uses token progress from the RikkaHub client to
 * estimate the fractional part. It is explicitly an estimate, not an
 * authoritative quota value.
 */
public final class RikkaHubUsageEstimator {
    public static final class Result {
        public final String stateJson;
        public final double tokensPerPercent;
        public final double estimatedUsedPercent;

        Result(String stateJson, double tokensPerPercent, double estimatedUsedPercent) {
            this.stateJson = stateJson;
            this.tokensPerPercent = tokensPerPercent;
            this.estimatedUsedPercent = estimatedUsedPercent;
        }
    }

    private RikkaHubUsageEstimator() {
    }

    public static Result evaluate(SharedPreferences prefs, long now, double apiUsed,
                                  long weekReset,
                                  RikkaHubUsageClient.TokenStats stats) {
        JSONObject old = parseState(prefs.getString(QuotaService.KEY_RH_CALIBRATION, ""));
        String oldAssistant = old.optString("assistantId", "");
        boolean newWeek = old.optLong("weekReset", Long.MIN_VALUE) != weekReset;
        boolean assistantChanged = !stats.assistantId.isEmpty()
                && !oldAssistant.isEmpty()
                && !oldAssistant.equals(stats.assistantId);

        double tokensPerPercent = old.optDouble("tpp", Double.NaN);
        double lastUsed = old.optDouble("lastUsed", Double.NaN);
        double lastTokens = old.optDouble("lastTokens", Double.NaN);
        double anchorUsed = old.optDouble("anchorUsed", Double.NaN);
        double anchorTokens = old.optDouble("anchorTokens", Double.NaN);

        if (assistantChanged) {
            tokensPerPercent = Double.NaN;
        }
        if (newWeek || assistantChanged) {
            lastUsed = Double.NaN;
            lastTokens = Double.NaN;
            anchorUsed = Double.NaN;
            anchorTokens = Double.NaN;
        }

        double currentTokens = stats.totalTokens;
        double estimated = apiUsed;

        if (Double.isFinite(apiUsed)) {
            if (Double.isFinite(lastUsed) && apiUsed > lastUsed + 0.0001) {
                double usedDelta = apiUsed - lastUsed;
                double tokenDelta = currentTokens - lastTokens;
                if (usedDelta > 0 && tokenDelta > 0) {
                    double ratio = tokenDelta / usedDelta;
                    if (!Double.isFinite(tokensPerPercent) || tokensPerPercent <= 0) {
                        tokensPerPercent = ratio;
                    } else {
                        tokensPerPercent = tokensPerPercent * 0.6 + ratio * 0.4;
                    }
                }
                lastUsed = apiUsed;
                lastTokens = currentTokens;
                anchorUsed = apiUsed;
                anchorTokens = currentTokens;
            } else if (apiUsed + 0.0001 < lastUsed) {
                lastUsed = apiUsed;
                lastTokens = currentTokens;
                anchorUsed = apiUsed;
                anchorTokens = currentTokens;
            } else {
                lastUsed = apiUsed;
                lastTokens = currentTokens;
            }

            if (!Double.isFinite(anchorUsed)
                    || Math.abs(anchorUsed - apiUsed) > 0.0001
                    || !Double.isFinite(anchorTokens)) {
                anchorUsed = apiUsed;
                if (newWeek && apiUsed <= 0.0001
                        && Double.isFinite(tokensPerPercent) && tokensPerPercent > 0) {
                    anchorTokens = 0;
                } else {
                    anchorTokens = currentTokens;
                }
            }

            if (newWeek && apiUsed <= 0.0001
                    && Double.isFinite(tokensPerPercent) && tokensPerPercent > 0) {
                anchorTokens = 0;
            }

            if (!Double.isFinite(tokensPerPercent)
                    && apiUsed > 0.0001 && currentTokens > 0) {
                tokensPerPercent = currentTokens / apiUsed;
            }

            boolean wholePercent = Math.abs(apiUsed - Math.rint(apiUsed)) < 0.0001;
            if (wholePercent && Double.isFinite(tokensPerPercent)
                    && tokensPerPercent > 0
                    && Double.isFinite(anchorTokens)
                    && Double.isFinite(anchorUsed)
                    && Math.abs(anchorUsed - apiUsed) < 0.0001) {
                double fraction = (currentTokens - anchorTokens) / tokensPerPercent;
                if (!Double.isFinite(fraction)) {
                    fraction = 0;
                }
                fraction = Math.max(0, Math.min(0.9, fraction));
                estimated = Math.min(100, Math.max(apiUsed, apiUsed + fraction));
            }
        } else {
            estimated = Double.NaN;
        }

        JSONObject state = new JSONObject();
        try {
            state.put("weekReset", weekReset);
            state.put("assistantId", stats.assistantId);
            state.put("lastUsed", apiUsed);
            state.put("lastTokens", currentTokens);
            state.put("anchorUsed", anchorUsed);
            state.put("anchorTokens", anchorTokens);
            state.put("tpp", tokensPerPercent);
            state.put("updatedAt", now);
        } catch (JSONException ignored) {
            // Primitive values only.
        }
        return new Result(state.toString(), tokensPerPercent, estimated);
    }

    private static JSONObject parseState(String raw) {
        if (raw == null || raw.isEmpty()) {
            return new JSONObject();
        }
        try {
            return new JSONObject(raw);
        } catch (JSONException e) {
            return new JSONObject();
        }
    }
}
