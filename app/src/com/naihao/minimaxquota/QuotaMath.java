package com.naihao.minimaxquota;

public final class QuotaMath {
    public static final String MODE_ALL = "all";
    public static final String MODE_DAILY = "daily";
    public static final int WINDOW_DAYS = 7;

    private static final long DAY_MS = 24L * 60L * 60L * 1000L;

    private QuotaMath() {
    }

    public static int daysLeft(long remainingMs) {
        return daysLeft(remainingMs, WINDOW_DAYS);
    }

    public static int daysLeft(long remainingMs, int windowDays) {
        int totalDays = Math.max(1, windowDays);
        if (remainingMs <= 0) {
            return 1;
        }
        int days = (int) Math.ceil(remainingMs / (double) DAY_MS);
        if (days < 1) {
            return 1;
        }
        return Math.min(days, totalDays);
    }

    public static int currentDayIndex(long remainingMs) {
        return currentDayIndex(remainingMs, WINDOW_DAYS);
    }

    public static int currentDayIndex(long remainingMs, int windowDays) {
        int totalDays = Math.max(1, windowDays);
        if (remainingMs <= 0) {
            return 1;
        }
        int left = daysLeft(remainingMs, totalDays);
        return Math.max(1, Math.min(totalDays, totalDays - left + 1));
    }

    public static double dailyQuota(double totalPercent) {
        return dailyQuota(totalPercent, WINDOW_DAYS);
    }

    public static double dailyQuota(double totalPercent, int windowDays) {
        if (!Double.isFinite(totalPercent) || totalPercent <= 0) {
            return 0;
        }
        int totalDays = Math.max(1, windowDays);
        return Math.max(0, Math.min(100, totalPercent)) / (double) totalDays;
    }

    public static double dailyRemaining(double totalPercent, double usedPercent,
                                        long remainingMs) {
        return dailyRemaining(totalPercent, usedPercent, remainingMs, WINDOW_DAYS);
    }

    public static double dailyRemaining(double totalPercent, double usedPercent,
                                        long remainingMs, int windowDays) {
        if (!Double.isFinite(totalPercent) || totalPercent <= 0) {
            totalPercent = 100;
        }
        if (!Double.isFinite(usedPercent)) {
            usedPercent = 0;
        }
        double total = Math.max(0, Math.min(100, totalPercent));
        double used = Math.max(0, Math.min(total, usedPercent));
        int dayIndex = currentDayIndex(remainingMs, windowDays);
        double allowance = dayIndex * dailyQuota(total, windowDays);
        return Math.max(0, Math.min(total, allowance - used));
    }

    public static double dailyRemainPercentOfDay(double totalPercent,
                                                 double dailyRemain) {
        if (!Double.isFinite(dailyRemain)) {
            return Double.NaN;
        }
        double daily = dailyQuota(totalPercent);
        if (daily <= 0.0001) {
            return 0;
        }
        return Math.max(0, Math.min(100, dailyRemain / daily * 100.0));
    }

    public static double dailyAllowanceToDate(double totalPercent, long remainingMs) {
        if (!Double.isFinite(totalPercent) || totalPercent <= 0) {
            totalPercent = 100;
        }
        double total = Math.max(0, Math.min(100, totalPercent));
        return currentDayIndex(remainingMs) * dailyQuota(total);
    }

    public static int dailyOverPercent(double totalPercent, double usedPercent,
                                       long remainingMs) {
        if (!Double.isFinite(totalPercent) || totalPercent <= 0) {
            totalPercent = 100;
        }
        if (!Double.isFinite(usedPercent)) {
            usedPercent = 0;
        }
        double total = Math.max(0, Math.min(100, totalPercent));
        double used = Math.max(0, Math.min(total, usedPercent));
        double allowance = dailyAllowanceToDate(total, remainingMs);
        if (allowance <= 0.0001 || used <= allowance + 0.0001) {
            return 0;
        }
        double ratio = used / allowance * 100.0;
        int shown = Math.max(101, (int) Math.round(ratio));
        return shown - 100;
    }

    public static double startBaseline(double usedPercent, int dayIndex, int previousDayIndex,
                                       double previousBaseline, double previousLastUsed) {
        double used = Math.max(0, usedPercent);
        double baseline;
        if (dayIndex == 1 && previousDayIndex != 1) {
            baseline = 0;
        } else if (dayIndex == previousDayIndex) {
            baseline = used + 0.001 < previousBaseline ? 0 : previousBaseline;
        } else if (dayIndex > previousDayIndex && previousDayIndex > 0) {
            baseline = previousLastUsed;
        } else if (dayIndex < previousDayIndex) {
            baseline = 0;
        } else {
            baseline = used;
        }
        return Math.max(0, Math.min(used, baseline));
    }

    public static double todayUsed(double usedPercent, double baselineUsed) {
        return Math.max(0, usedPercent - baselineUsed);
    }

    public static double todayUsedRatio(double todayUsed, double dailyQuota) {
        if (dailyQuota > 0.0001) {
            return todayUsed / dailyQuota * 100.0;
        }
        return 0;
    }

    public static long todayRemainingMs(long weeklyRemainingMs) {
        if (weeklyRemainingMs <= 0) {
            return 0;
        }
        int left = daysLeft(weeklyRemainingMs);
        long fullDaysBeforeReset = (long) (left - 1) * DAY_MS;
        return Math.max(0, weeklyRemainingMs - fullDaysBeforeReset);
    }

    public static int todayRemainingPercent(long weeklyRemainingMs) {
        long todayRemaining = todayRemainingMs(weeklyRemainingMs);
        double fraction = todayRemaining / (double) DAY_MS;
        return (int) Math.round(Math.max(0, Math.min(1, fraction)) * 100.0);
    }

    public static int todayElapsedPercent(long weeklyRemainingMs) {
        return 100 - todayRemainingPercent(weeklyRemainingMs);
    }

    public static int weekElapsedPercent(long weeklyRemainingMs) {
        long window = (long) WINDOW_DAYS * DAY_MS;
        double remaining = Math.max(0, Math.min(window, weeklyRemainingMs));
        double fraction = 1.0 - remaining / (double) window;
        return (int) Math.round(fraction * 100.0);
    }

    public static int todayOverPercent(double todayUsedRatio) {
        if (!Double.isFinite(todayUsedRatio) || todayUsedRatio <= 100.0001) {
            return 0;
        }
        int shown = Math.max(101, (int) Math.round(todayUsedRatio));
        return shown - 100;
    }
}
