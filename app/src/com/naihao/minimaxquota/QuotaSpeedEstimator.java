package com.naihao.minimaxquota;

import android.content.SharedPreferences;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Estimates quota consumption rate from local samples of the weekly used percent.
 * The API has no speed field; this is derived from successive responses.
 */
public final class QuotaSpeedEstimator {
    private static final String TAG = "QuotaSpeed";
    private static final long SAMPLE_INTERVAL_MS = 2L * 60L * 1000L;
    private static final long RATE_WINDOW_MS = 60L * 60L * 1000L;
    private static final long MIN_RATE_SPAN_MS = 5L * 60L * 1000L;
    private static final long RESET_TOLERANCE_MS = 5L * 60L * 1000L;
    private static final long WEEK_MS = 7L * 24L * 60L * 60L * 1000L;

    public static final class State {
        public final String samplesJson;
        public final boolean speedValid;
        public final double percentPerHour;

        State(String samplesJson, boolean speedValid, double percentPerHour) {
            this.samplesJson = samplesJson;
            this.speedValid = speedValid;
            this.percentPerHour = percentPerHour;
        }
    }

    private static final class Sample {
        final long ts;
        final double used;
        final long weekReset;

        Sample(long ts, double used, long weekReset) {
            this.ts = ts;
            this.used = used;
            this.weekReset = weekReset;
        }
    }

    private QuotaSpeedEstimator() {
    }

    public static State evaluate(SharedPreferences prefs, long now, QuotaApi.Result result) {
        List<Sample> samples = loadSamples(prefs, now, result.resetAtMillis);

        double currentUsed = result.usedPercent;
        boolean canUse = !result.unlimited && Double.isFinite(currentUsed);
        if (canUse) {
            currentUsed = clampPercent(currentUsed);
        }

        double recentRate = Double.NaN;
        if (canUse) {
            for (Sample sample : samples) {
                if (!sameWeek(sample.weekReset, result.resetAtMillis)) {
                    continue;
                }
                if (sample.ts >= now || now - sample.ts > RATE_WINDOW_MS) {
                    continue;
                }
                if (sample.used > currentUsed + 0.0001) {
                    continue;
                }
                if (now - sample.ts >= MIN_RATE_SPAN_MS) {
                    recentRate = ratePerHour(
                            sample.used, sample.ts, currentUsed, now);
                    break;
                }
            }
        }

        boolean addSample = canUse
                && (samples.isEmpty()
                || now - samples.get(samples.size() - 1).ts >= SAMPLE_INTERVAL_MS
                || !sameWeek(samples.get(samples.size() - 1).weekReset,
                        result.resetAtMillis));
        if (addSample) {
            samples.add(new Sample(now, currentUsed, result.resetAtMillis));
        }

        List<Sample> kept = new ArrayList<>();
        for (Sample sample : samples) {
            if (sample.ts >= now - RATE_WINDOW_MS && sample.ts <= now) {
                kept.add(sample);
            }
        }

        double averageRate = weeklyAverage(result);
        double speed = Double.NaN;
        boolean valid = false;
        if (Double.isFinite(recentRate)) {
            speed = recentRate;
            valid = true;
        } else if (Double.isFinite(averageRate)) {
            speed = averageRate;
            valid = true;
        }
        return new State(toJson(kept), valid, speed);
    }

    public static void writeTo(SharedPreferences.Editor editor, State state) {
        editor.putString(QuotaService.KEY_SPEED_SAMPLES, state.samplesJson)
                .putBoolean(QuotaService.KEY_SPEED_VALID, state.speedValid)
                .putString(QuotaService.KEY_SPEED_PER_HOUR,
                        String.valueOf(state.percentPerHour));
    }

    public static double ratePerHour(double fromUsed, long fromTs,
                                     double toUsed, long toTs) {
        if (!Double.isFinite(fromUsed) || !Double.isFinite(toUsed)) {
            return Double.NaN;
        }
        long elapsed = toTs - fromTs;
        if (elapsed <= 0) {
            return Double.NaN;
        }
        double delta = toUsed - fromUsed;
        if (delta < -0.0001) {
            return Double.NaN;
        }
        return Math.max(0, delta) / (elapsed / 3600000.0);
    }

    public static long estimateMillis(double remainingPercent, double percentPerHour) {
        if (!Double.isFinite(remainingPercent) || !Double.isFinite(percentPerHour)) {
            return -1L;
        }
        if (remainingPercent <= 0) {
            return 0L;
        }
        if (percentPerHour <= 0) {
            return -1L;
        }
        double ms = remainingPercent / percentPerHour * 3600000.0;
        if (!Double.isFinite(ms) || ms >= 9.0e15) {
            return Long.MAX_VALUE / 2;
        }
        return Math.max(1L, (long) Math.ceil(ms));
    }

    public static String formatEstimateDuration(long ms) {
        if (ms <= 0 || ms < 60000L) {
            return "不到 1 分钟";
        }
        long totalMinutes = (ms + 59999L) / 60000L;
        long days = totalMinutes / 1440L;
        long hours = (totalMinutes % 1440L) / 60L;
        long minutes = totalMinutes % 60L;
        if (days > 0) {
            return days + " 天" + (hours > 0 ? " " + hours + " 小时" : "");
        }
        if (hours > 0) {
            return hours + " 小时" + (minutes > 0 ? " " + minutes + " 分" : "");
        }
        return Math.max(1L, minutes) + " 分钟";
    }

    private static List<Sample> loadSamples(SharedPreferences prefs, long now,
                                            long currentWeekReset) {
        List<Sample> samples = new ArrayList<>();
        String json = prefs.getString(QuotaService.KEY_SPEED_SAMPLES, "");
        if (json == null || json.isEmpty()) {
            return samples;
        }
        try {
            JSONArray array = new JSONArray(json);
            for (int i = 0; i < array.length(); i++) {
                JSONObject item = array.optJSONObject(i);
                if (item == null) {
                    continue;
                }
                long ts = item.optLong("t", 0L);
                long weekReset = item.optLong("r", 0L);
                double used = item.optDouble("u", Double.NaN);
                if (ts <= 0L || ts > now || now - ts > RATE_WINDOW_MS
                        || !Double.isFinite(used)) {
                    continue;
                }
                if (currentWeekReset > 0L && !sameWeek(weekReset, currentWeekReset)) {
                    continue;
                }
                samples.add(new Sample(ts, clampPercent(used), weekReset));
            }
        } catch (JSONException e) {
            Log.w(TAG, "discard invalid speed samples", e);
            samples.clear();
        }
        Collections.sort(samples, new Comparator<Sample>() {
            @Override
            public int compare(Sample a, Sample b) {
                return Long.compare(a.ts, b.ts);
            }
        });
        return samples;
    }

    private static String toJson(List<Sample> samples) {
        JSONArray array = new JSONArray();
        for (Sample sample : samples) {
            JSONObject item = new JSONObject();
            try {
                item.put("t", sample.ts);
                item.put("u", sample.used);
                item.put("r", sample.weekReset);
                array.put(item);
            } catch (JSONException ignored) {
                // Only primitive values are written, so this is unreachable.
            }
        }
        return array.toString();
    }

    private static double weeklyAverage(QuotaApi.Result result) {
        if (result.unlimited || !Double.isFinite(result.usedPercent)
                || !Double.isFinite(result.remainingMsAtFetch)) {
            return Double.NaN;
        }
        double remaining = Math.max(0, Math.min(WEEK_MS, result.remainingMsAtFetch));
        long elapsed = (long) (WEEK_MS - remaining);
        if (elapsed < MIN_RATE_SPAN_MS) {
            return Double.NaN;
        }
        return ratePerHour(0, 0, clampPercent(result.usedPercent), elapsed);
    }

    private static boolean sameWeek(long a, long b) {
        if (a <= 0L || b <= 0L) {
            return a == b;
        }
        return Math.abs(a - b) <= RESET_TOLERANCE_MS;
    }

    private static double clampPercent(double value) {
        return Math.max(0, Math.min(100, value));
    }
}
