package com.naihao.minimaxquota;

import android.content.SharedPreferences;

public final class QuotaDayTracker {
    public static final class State {
        public final int dayIndex;
        public final double baselineUsed;
        public final double todayUsed;
        public final double startAvailable;
        public final double usedRatio;

        State(int dayIndex, double baselineUsed, double todayUsed,
              double startAvailable, double usedRatio) {
            this.dayIndex = dayIndex;
            this.baselineUsed = baselineUsed;
            this.todayUsed = todayUsed;
            this.startAvailable = startAvailable;
            this.usedRatio = usedRatio;
        }
    }

    private QuotaDayTracker() {
    }

    public static State evaluate(SharedPreferences prefs, QuotaApi.Result result) {
        double total = result.totalPercent;
        if (!Double.isFinite(total) || total <= 0) {
            total = 100;
        }
        total = Math.max(0, Math.min(100, total));
        double used = Math.max(0, Math.min(total, result.usedPercent));
        int dayIndex = QuotaMath.currentDayIndex(result.remainingMsAtFetch);

        int previousDay = prefs.getInt(QuotaService.KEY_TRACK_DAY_INDEX, 0);
        double previousBaseline = readDouble(
                prefs, QuotaService.KEY_DAY_START_USED, 0);
        double previousLastUsed = readDouble(
                prefs, QuotaService.KEY_LAST_USED, used);

        long previousWeekReset = prefs.getLong(QuotaService.KEY_WEEK_RESET, 0);
        boolean newWeek = previousWeekReset > 0 && result.resetAtMillis > 0
                && Math.abs(result.resetAtMillis - previousWeekReset)
                > 5L * 60L * 1000L;
        long previousSuccess = prefs.getLong(QuotaService.KEY_LAST_SUCCESS, 0);
        long intervalMs = Math.max(5L,
                prefs.getInt(QuotaService.KEY_INTERVAL, 60)) * 1000L;
        long allowedGap = Math.max(3L * intervalMs, 10L * 60L * 1000L);
        long gapMs = previousSuccess > 0
                ? Math.max(0L, System.currentTimeMillis() - previousSuccess) : 0L;
        boolean staleDayGap = previousDay > 0 && dayIndex != previousDay
                && previousSuccess > 0 && gapMs > allowedGap;

        double baseline;
        if (newWeek) {
            baseline = 0;
        } else if (staleDayGap) {
            baseline = used;
        } else {
            baseline = QuotaMath.startBaseline(
                    used, dayIndex, previousDay, previousBaseline, previousLastUsed);
        }
        double startAvailable = QuotaMath.dailyRemaining(
                total, baseline, result.remainingMsAtFetch);
        double todayUsed = QuotaMath.todayUsed(used, baseline);
        double ratio = QuotaMath.todayUsedRatio(
                todayUsed, QuotaMath.dailyQuota(total));
        return new State(dayIndex, baseline, todayUsed, startAvailable, ratio);
    }

    public static void writeTo(SharedPreferences.Editor editor, State state) {
        editor.putInt(QuotaService.KEY_TRACK_DAY_INDEX, state.dayIndex)
                .putString(QuotaService.KEY_DAY_START_USED, String.valueOf(state.baselineUsed))
                .putString(QuotaService.KEY_TODAY_USED, String.valueOf(state.todayUsed))
                .putString(QuotaService.KEY_TODAY_START_AVAILABLE,
                        String.valueOf(state.startAvailable))
                .putString(QuotaService.KEY_TODAY_USED_RATIO, String.valueOf(state.usedRatio));
    }

    private static double readDouble(SharedPreferences prefs, String key, double fallback) {
        try {
            return Double.parseDouble(prefs.getString(key, ""));
        } catch (Exception e) {
            return fallback;
        }
    }
}
