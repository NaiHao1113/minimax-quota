package com.naihao.minimaxquota;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

public final class QuotaApi {
    private static final String ENDPOINT =
            "https://api.minimax.cn/backend/account/token_plan/remains_percent";
    private static final int CONNECT_TIMEOUT_MS = 10000;
    private static final int READ_TIMEOUT_MS = 15000;
    private static final int MAX_BYTES = 1024 * 1024;

    private QuotaApi() {
    }

    public static final class ApiException extends Exception {
        public ApiException(String message) {
            super(message);
        }
    }

    public static final class Result {
        public final double remainingPercent;
        public final double usedPercent;
        public final double totalPercent;
        public final long resetAtMillis;
        public final long remainingMsAtFetch;
        public final int status;
        public final boolean unlimited;
        public final String rawSummary;
        public final String modelName;
        public final String rawJson;
        public final int baseStatusCode;
        public final String baseStatusMsg;
        public final double used5hPercent;
        public final double total5hPercent;
        public final double remaining5hPercent;
        public final int status5h;
        public final long reset5hAtMillis;
        public final long remaining5hMsAtFetch;

        Result(double remainingPercent, double usedPercent, double totalPercent,
               long resetAtMillis, long remainingMsAtFetch, int status,
               boolean unlimited, String rawSummary, String modelName, String rawJson,
               int baseStatusCode, String baseStatusMsg, double used5hPercent,
               double total5hPercent, double remaining5hPercent, int status5h,
               long reset5hAtMillis, long remaining5hMsAtFetch) {
            this.remainingPercent = remainingPercent;
            this.usedPercent = usedPercent;
            this.totalPercent = totalPercent;
            this.resetAtMillis = resetAtMillis;
            this.remainingMsAtFetch = remainingMsAtFetch;
            this.status = status;
            this.unlimited = unlimited;
            this.rawSummary = rawSummary;
            this.modelName = modelName;
            this.rawJson = rawJson;
            this.baseStatusCode = baseStatusCode;
            this.baseStatusMsg = baseStatusMsg;
            this.used5hPercent = used5hPercent;
            this.total5hPercent = total5hPercent;
            this.remaining5hPercent = remaining5hPercent;
            this.status5h = status5h;
            this.reset5hAtMillis = reset5hAtMillis;
            this.remaining5hMsAtFetch = remaining5hMsAtFetch;
        }
    }

    public static Result fetch(String key) throws ApiException {
        String trimmed = key == null ? "" : key.trim();
        if (trimmed.regionMatches(true, 0, "Bearer ", 0, 7)) {
            trimmed = trimmed.substring(7).trim();
        }
        if (trimmed.isEmpty()) {
            throw new ApiException("未填写订阅 Key");
        }
        return parse(get(trimmed));
    }

    private static String get(String key) throws ApiException {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(ENDPOINT).openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.setUseCaches(false);
            conn.setInstanceFollowRedirects(false);
            conn.setRequestProperty("Authorization", "Bearer " + key);
            conn.setRequestProperty("Accept", "application/json");
            conn.setRequestProperty("User-Agent", "MiniMaxQuota/1.0 (Android)");

            int code = conn.getResponseCode();
            InputStream stream = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
            String body = readAll(stream);
            if (code != 200) {
                if (code == 401 || code == 403) {
                    throw new ApiException("Key 无效或无权限（HTTP " + code + "）");
                }
                String detail = parseBaseError(body);
                if (!detail.isEmpty()) {
                    throw new ApiException("接口错误（HTTP " + code + "）：" + detail);
                }
                throw new ApiException("接口返回 HTTP " + code);
            }
            return body;
        } catch (ApiException e) {
            throw e;
        } catch (SocketTimeoutException e) {
            throw new ApiException("请求超时，请检查网络");
        } catch (UnknownHostException e) {
            throw new ApiException("网络不可用或域名解析失败");
        } catch (IOException e) {
            throw new ApiException("网络请求失败：" + safeMessage(e));
        } catch (Exception e) {
            throw new ApiException("请求失败：" + safeMessage(e));
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    private static Result parse(String body) throws ApiException {
        JSONObject root;
        try {
            root = new JSONObject(body);
        } catch (JSONException e) {
            throw new ApiException("返回内容不是有效 JSON");
        }

        int baseCode = 0;
        String baseMsg = "";
        JSONObject base = root.optJSONObject("base_resp");
        if (base != null) {
            baseCode = intValue(base.opt("status_code"), 0);
            baseMsg = base.optString("status_msg", "");
            if (baseCode != 0) {
                if (baseCode == 1016 || baseCode == 2049) {
                    throw new ApiException("Key 无效（" + baseCode + "）");
                }
                if (baseCode == 1003) {
                    throw new ApiException("Key 无权限或 GroupId 不匹配（1003）");
                }
                throw new ApiException("接口错误 " + baseCode + "："
                        + (baseMsg.isEmpty() ? "未知错误" : baseMsg));
            }
        }

        long now = System.currentTimeMillis();
        JSONArray arr = root.optJSONArray("model_remains");
        if (arr == null) {
            throw new ApiException("返回中没有 model_remains");
        }

        JSONObject general = null;
        JSONObject fallback = null;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject entry = arr.optJSONObject(i);
            if (entry == null) {
                continue;
            }
            boolean hasWeekly = entry.has("current_weekly_used_percent")
                    || entry.has("current_weekly_remaining_percent")
                    || entry.has("current_weekly_total_percent")
                    || entry.has("current_weekly_usage_count")
                    || entry.has("current_weekly_total_count");
            if (!hasWeekly) {
                continue;
            }
            if ("general".equalsIgnoreCase(entry.optString("model_name", ""))) {
                general = entry;
                break;
            }
            if (fallback == null) {
                fallback = entry;
            }
        }

        JSONObject entry = general != null ? general : fallback;
        if (entry == null) {
            throw new ApiException("返回中没有周额度数据");
        }
        String modelName = entry.optString("model_name", "");

        int status5h = intValue(entry.opt("current_interval_status"), -1);
        double total5h = numberValue(entry.opt("current_interval_total_percent"), 100.0);
        if (!Double.isFinite(total5h) || total5h <= 0) {
            total5h = 100.0;
        }
        double used5h = numberValue(entry.opt("current_interval_used_percent"), Double.NaN);
        double remaining5h = numberValue(
                entry.opt("current_interval_remaining_percent"), Double.NaN);
        if (!Double.isFinite(remaining5h)) {
            if (Double.isFinite(used5h)) {
                remaining5h = total5h - used5h;
            } else {
                double usedCount5h = numberValue(
                        entry.opt("current_interval_usage_count"), Double.NaN);
                double totalCount5h = numberValue(
                        entry.opt("current_interval_total_count"), Double.NaN);
                if (Double.isFinite(usedCount5h) && Double.isFinite(totalCount5h)
                        && totalCount5h > 0) {
                    used5h = usedCount5h / totalCount5h * 100.0;
                    remaining5h = total5h - used5h;
                } else {
                    remaining5h = Double.NaN;
                }
            }
        } else if (!Double.isFinite(used5h)) {
            used5h = total5h - remaining5h;
        }
        if (status5h == 2) {
            remaining5h = 0;
            used5h = total5h;
        }
        if (Double.isFinite(remaining5h)) {
            remaining5h = clamp(remaining5h, 0, 100);
        }
        if (Double.isFinite(used5h)) {
            used5h = clamp(used5h, 0, 100);
        }
        long reset5h = epochMillis(entry.opt("end_time"));
        double remains5hValue = numberValue(entry.opt("remains_time"), Double.NaN);
        long remaining5hMs = 0;
        if (Double.isFinite(remains5hValue) && remains5hValue > 0) {
            remaining5hMs = (long) remains5hValue;
        }
        if (reset5h <= 0 && remaining5hMs > 0) {
            reset5h = now + remaining5hMs;
        }
        if (remaining5hMs <= 0 && reset5h > 0) {
            remaining5hMs = Math.max(0, reset5h - now);
        }

        int status = intValue(entry.opt("current_weekly_status"), 1);
        boolean unlimited = status == 3;

        double total = numberValue(entry.opt("current_weekly_total_percent"), 100.0);
        if (!Double.isFinite(total) || total <= 0) {
            total = 100.0;
        }
        double used = numberValue(entry.opt("current_weekly_used_percent"), Double.NaN);
        double remaining = numberValue(entry.opt("current_weekly_remaining_percent"), Double.NaN);

        if (!Double.isFinite(remaining)) {
            double usedCount = numberValue(entry.opt("current_weekly_usage_count"), Double.NaN);
            double totalCount = numberValue(entry.opt("current_weekly_total_count"), Double.NaN);
            if (!Double.isFinite(used) && Double.isFinite(usedCount)
                    && Double.isFinite(totalCount) && totalCount > 0) {
                used = usedCount / totalCount * 100.0;
                remaining = total - used;
            } else if (Double.isFinite(used)) {
                remaining = total - used;
            } else {
                throw new ApiException("返回中没有周额度百分比字段");
            }
        } else if (!Double.isFinite(used)) {
            used = total - remaining;
        }

        if (status == 2) {
            remaining = 0;
            used = total;
        }
        remaining = clamp(remaining, 0, 100);
        used = clamp(used, 0, 100);

        long reset = epochMillis(entry.opt("weekly_end_time"));
        double remainsValue = numberValue(entry.opt("weekly_remains_time"), Double.NaN);
        long remainingMs = 0;
        if (Double.isFinite(remainsValue) && remainsValue > 0) {
            remainingMs = (long) remainsValue;
        }
        if (reset <= 0 && remainingMs > 0) {
            reset = now + remainingMs;
        }
        if (remainingMs <= 0 && reset > 0) {
            remainingMs = Math.max(0, reset - now);
        }

        String summary = "已用 " + formatPercent(used) + "% · 总额 " + formatPercent(total) + "%";
        return new Result(remaining, used, total, reset, remainingMs, status, unlimited,
                summary, modelName, body, baseCode, baseMsg, used5h, total5h,
                remaining5h, status5h, reset5h, remaining5hMs);
    }

    private static int intValue(Object value, int fallback) {
        if (value instanceof Number) {
            return ((Number) value).intValue();
        }
        if (value != null) {
            try {
                return Integer.parseInt(String.valueOf(value).trim());
            } catch (NumberFormatException ignored) {
                // ignore malformed value
            }
        }
        return fallback;
    }

    private static double numberValue(Object value, double fallback) {
        if (value instanceof Number) {
            double d = ((Number) value).doubleValue();
            return Double.isFinite(d) ? d : fallback;
        }
        if (value instanceof String) {
            String s = ((String) value).trim();
            if (s.endsWith("%")) {
                s = s.substring(0, s.length() - 1).trim();
            }
            if (!s.isEmpty()) {
                try {
                    double d = Double.parseDouble(s);
                    return Double.isFinite(d) ? d : fallback;
                } catch (NumberFormatException ignored) {
                    // ignore malformed value
                }
            }
        }
        return fallback;
    }

    private static long epochMillis(Object value) {
        double v = numberValue(value, Double.NaN);
        if (!Double.isFinite(v) || v <= 0) {
            return 0;
        }
        if (v < 100000000000.0) {
            v *= 1000.0;
        }
        return (long) v;
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    public static String formatPercent(double value) {
        if (!Double.isFinite(value)) {
            return "--";
        }
        double rounded = Math.round(value * 10.0) / 10.0;
        if (Math.abs(rounded - Math.rint(rounded)) < 0.001) {
            return String.format(Locale.US, "%.0f", rounded);
        }
        return String.format(Locale.US, "%.1f", rounded);
    }

    private static String readAll(InputStream in) throws IOException {
        if (in == null) {
            return "";
        }
        try (InputStream input = in; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int n;
            int total = 0;
            while ((n = input.read(buffer)) != -1) {
                total += n;
                if (total > MAX_BYTES) {
                    throw new IOException("响应过大");
                }
                out.write(buffer, 0, n);
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private static String parseBaseError(String body) {
        try {
            JSONObject root = new JSONObject(body);
            JSONObject base = root.optJSONObject("base_resp");
            if (base != null) {
                int code = intValue(base.opt("status_code"), 0);
                String msg = base.optString("status_msg", "");
                if (!msg.isEmpty()) {
                    return msg + " (" + code + ")";
                }
            }
        } catch (Exception ignored) {
            // not a JSON error body
        }
        return "";
    }

    private static String safeMessage(Exception e) {
        String msg = e.getMessage();
        if (msg == null || msg.trim().isEmpty()) {
            msg = e.getClass().getSimpleName();
        }
        msg = msg.replace('\n', ' ').trim();
        if (msg.length() > 80) {
            msg = msg.substring(0, 80) + "…";
        }
        return msg;
    }
}
