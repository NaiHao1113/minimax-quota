package com.naihao.minimaxquota;

import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.ConnectException;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.URL;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Reads the current assistant's token usage from RikkaHub's local Web API.
 * RikkaHub's public web API exposes per-message usage, not the internal
 * usage_record totals. This client therefore aggregates conversation messages.
 */
public final class RikkaHubUsageClient {
    public static final String DEFAULT_BASE_URL = "http://127.0.0.1:8080";
    private static final String CACHE_FILTER_VERSION = "split-models-v4";
    private static final int CONNECT_TIMEOUT_MS = 5000;
    private static final int READ_TIMEOUT_MS = 15000;
    private static final int MAX_BYTES = 16 * 1024 * 1024;
    private static final long TOKEN_EXPIRY_MARGIN_MS = 30L * 1000L;

    public static final class ApiException extends Exception {
        public final int status;

        ApiException(String message, int status) {
            super(message);
            this.status = status;
        }

        ApiException(String message) {
            this(message, 0);
        }
    }

    public interface EventListener {
        void onConversationChanged();
    }

    public static final class TokenStats {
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
        public int conversationCount;
        public String assistantId = "";
        public String cacheJson = "{}";
        public final JSONObject daily = new JSONObject();
        public final Set<String> models = new TreeSet<>();
        public final Set<String> otherModels = new TreeSet<>();

        void add(TokenStats other) {
            promptTokens += other.promptTokens;
            completionTokens += other.completionTokens;
            cachedTokens += other.cachedTokens;
            totalTokens += other.totalTokens;
            messageCount += other.messageCount;
            otherPromptTokens += other.otherPromptTokens;
            otherCompletionTokens += other.otherCompletionTokens;
            otherCachedTokens += other.otherCachedTokens;
            otherTotalTokens += other.otherTotalTokens;
            otherMessageCount += other.otherMessageCount;
            unknownPromptTokens += other.unknownPromptTokens;
            unknownCompletionTokens += other.unknownCompletionTokens;
            unknownCachedTokens += other.unknownCachedTokens;
            unknownTotalTokens += other.unknownTotalTokens;
            unknownMessageCount += other.unknownMessageCount;
            mergeDaily(daily, other.daily);
            models.addAll(other.models);
            otherModels.addAll(other.otherModels);
        }
    }

    private static final class ConversationRef {
        final String id;
        final long updateAt;
        final String assistantId;

        ConversationRef(String id, long updateAt, String assistantId) {
            this.id = id;
            this.updateAt = updateAt;
            this.assistantId = assistantId;
        }
    }

    private static final class HttpResult {
        final int code;
        final String body;

        HttpResult(int code, String body) {
            this.code = code;
            this.body = body;
        }
    }

    private RikkaHubUsageClient() {
    }

    public static TokenStats fetch(SharedPreferences prefs, long weekStart,
                                   long weekReset) throws ApiException {
        String base = normalizeBase(prefs.getString(
                QuotaService.KEY_RH_BASE_URL, DEFAULT_BASE_URL));
        String password = prefs.getString(QuotaService.KEY_RH_PASSWORD, "");
        if (password == null) {
            password = "";
        }

        String listBody = getJson(base + "/api/conversations", base, password, prefs);
        JSONArray list;
        try {
            list = new JSONArray(listBody);
        } catch (JSONException e) {
            throw new ApiException("RikkaHub 会话列表格式不正确", 0);
        }

        List<ConversationRef> refs = new ArrayList<>();
        String assistantId = "";
        for (int i = 0; i < list.length(); i++) {
            JSONObject item = list.optJSONObject(i);
            if (item == null) {
                continue;
            }
            String id = item.optString("id", "");
            if (id.isEmpty()) {
                continue;
            }
            String conversationAssistant = item.optString("assistantId", "");
            if (assistantId.isEmpty() && !conversationAssistant.isEmpty()) {
                assistantId = conversationAssistant;
            }
            refs.add(new ConversationRef(
                    id, item.optLong("updateAt", 0L), conversationAssistant));
        }

        JSONObject oldItems = loadCache(prefs, base, weekReset, assistantId);
        JSONObject newItems = new JSONObject();
        TokenStats total = new TokenStats();
        total.conversationCount = refs.size();
        total.assistantId = assistantId;

        for (ConversationRef ref : refs) {
            if (ref.updateAt < weekStart) {
                continue;
            }
            JSONObject cached = oldItems.optJSONObject(ref.id);
            if (cached != null && cached.optLong("u", -1L) == ref.updateAt) {
                addCached(total, cached);
                try {
                    newItems.put(ref.id, cached);
                } catch (JSONException ignored) {
                    // IDs are strings from JSON, so this is unreachable.
                }
                continue;
            }

            String detailBody;
            try {
                detailBody = getJson(
                        base + "/api/conversations/" + ref.id,
                        base, password, prefs);
            } catch (ApiException e) {
                if (e.status == 404) {
                    continue;
                }
                throw e;
            }
            JSONObject detail;
            try {
                detail = new JSONObject(detailBody);
            } catch (JSONException e) {
                throw new ApiException("RikkaHub 会话详情格式不正确", 0);
            }
            TokenStats part = parseConversationUsage(detail, weekStart);
            total.add(part);
            JSONObject item = new JSONObject();
            try {
                item.put("u", ref.updateAt);
                item.put("p", part.promptTokens);
                item.put("c", part.completionTokens);
                item.put("k", part.cachedTokens);
                item.put("t", part.totalTokens);
                item.put("m", part.messageCount);
                item.put("d", part.daily);
                JSONArray modelArray = new JSONArray();
                for (String model : part.models) {
                    modelArray.put(model);
                }
                item.put("mo", modelArray);
                item.put("op", part.otherPromptTokens);
                item.put("oc", part.otherCompletionTokens);
                item.put("ok", part.otherCachedTokens);
                item.put("ot", part.otherTotalTokens);
                item.put("om", part.otherMessageCount);
                JSONArray otherModelArray = new JSONArray();
                for (String model : part.otherModels) {
                    otherModelArray.put(model);
                }
                item.put("omo", otherModelArray);
                item.put("up", part.unknownPromptTokens);
                item.put("uc", part.unknownCompletionTokens);
                item.put("uk", part.unknownCachedTokens);
                item.put("ut", part.unknownTotalTokens);
                item.put("um", part.unknownMessageCount);
                newItems.put(ref.id, item);
            } catch (JSONException ignored) {
                // Only primitive values are written.
            }
        }

        JSONObject cache = new JSONObject();
        try {
            cache.put("base", base);
            cache.put("weekReset", weekReset);
            cache.put("assistantId", assistantId);
            cache.put("filter", CACHE_FILTER_VERSION);
            cache.put("items", newItems);
        } catch (JSONException ignored) {
            // Only primitive values are written.
        }
        total.cacheJson = cache.toString();
        return total;
    }

    public static void watchEvents(SharedPreferences prefs, EventListener listener,
                                   AtomicBoolean running) throws ApiException {
        String base = normalizeBase(prefs.getString(
                QuotaService.KEY_RH_BASE_URL, DEFAULT_BASE_URL));
        String password = prefs.getString(QuotaService.KEY_RH_PASSWORD, "");
        if (password == null) {
            password = "";
        }
        while (running != null && running.get()) {
            if (!prefs.getBoolean(QuotaService.KEY_RH_ENABLED, false)) {
                return;
            }
            HttpURLConnection connection = null;
            try {
                connection = openEventConnection(
                        base + "/api/events", validToken(prefs, base));
                int code = connection.getResponseCode();
                if (code == 401) {
                    if (password.isEmpty()) {
                        throw new ApiException(
                                "RikkaHub 开启了访问验证，请填写访问密码", 401);
                    }
                    clearToken(prefs);
                    authenticate(base, password, prefs);
                    continue;
                }
                if (code != 200) {
                    throw errorFor(new HttpResult(code, readAll(
                            connection.getErrorStream())));
                }
                try (BufferedReader reader = new BufferedReader(
                        new InputStreamReader(connection.getInputStream(),
                                StandardCharsets.UTF_8))) {
                    String event = "";
                    String line;
                    while (running.get() && (line = reader.readLine()) != null) {
                        if (!prefs.getBoolean(
                                QuotaService.KEY_RH_ENABLED, false)) {
                            return;
                        }
                        if (line.startsWith("event:")) {
                            event = line.substring(6).trim();
                        } else if (line.isEmpty()) {
                            if ("conversation_list_invalidate".equals(event)
                                    || "settings".equals(event)) {
                                listener.onConversationChanged();
                            }
                            event = "";
                        }
                    }
                }
                if (running.get()) {
                    sleepQuietly(1000L);
                }
            } catch (ApiException e) {
                throw e;
            } catch (IOException e) {
                if (!running.get()) {
                    return;
                }
                sleepQuietly(3000L);
            } finally {
                if (connection != null) {
                    connection.disconnect();
                }
            }
        }
    }

    static TokenStats parseConversationUsage(JSONObject conversation, long weekStart) {
        TokenStats stats = new TokenStats();
        JSONArray nodes = conversation.optJSONArray("messages");
        if (nodes == null) {
            return stats;
        }
        String conversationId = conversation.optString("id", "");
        String title = conversation.optString("title", "").trim();
        if (title.isEmpty()) {
            title = "未命名会话";
        }
        if (conversationId.isEmpty()) {
            conversationId = title;
        }
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < nodes.length(); i++) {
            JSONObject node = nodes.optJSONObject(i);
            if (node == null) {
                continue;
            }
            JSONArray messages = node.optJSONArray("messages");
            if (messages == null) {
                continue;
            }
            for (int j = 0; j < messages.length(); j++) {
                JSONObject message = messages.optJSONObject(j);
                if (message == null) {
                    continue;
                }
                String id = message.optString("id", "");
                if (!id.isEmpty() && !seen.add(id)) {
                    continue;
                }
                long createdAt = parseTime(message.optString("createdAt", ""));
                if (createdAt <= 0L
                        || (weekStart > 0L && createdAt < weekStart)) {
                    continue;
                }
                JSONObject usage = message.optJSONObject("usage");
                if (usage == null) {
                    continue;
                }
                long prompt = Math.max(0L, usage.optLong("promptTokens", 0L));
                long completion = Math.max(0L, usage.optLong("completionTokens", 0L));
                long cached = Math.max(0L, usage.optLong("cachedTokens", 0L));
                if (prompt == 0L && completion == 0L && cached == 0L) {
                    continue;
                }
                String day = Instant.ofEpochMilli(createdAt)
                        .atZone(ZoneId.systemDefault())
                        .toLocalDate()
                        .toString();
                ModelIdentity identity = identifyModel(message);
                addDaily(stats.daily, day,
                        identity.name.isEmpty() ? "未识别" : identity.name,
                        prompt, completion, cached, prompt + completion,
                        conversationId, title, createdAt);
                if (identity.kind == MODEL_MINIMAX) {
                    stats.promptTokens += prompt;
                    stats.completionTokens += completion;
                    stats.cachedTokens += cached;
                    stats.totalTokens += prompt + completion;
                    stats.messageCount++;
                    stats.models.add(identity.name);
                } else if (identity.kind == MODEL_OTHER) {
                    stats.otherPromptTokens += prompt;
                    stats.otherCompletionTokens += completion;
                    stats.otherCachedTokens += cached;
                    stats.otherTotalTokens += prompt + completion;
                    stats.otherMessageCount++;
                    stats.otherModels.add(identity.name);
                } else {
                    stats.unknownPromptTokens += prompt;
                    stats.unknownCompletionTokens += completion;
                    stats.unknownCachedTokens += cached;
                    stats.unknownTotalTokens += prompt + completion;
                    stats.unknownMessageCount++;
                }
            }
        }
        return stats;
    }

    private static void addDaily(JSONObject daily, String day, String model,
                                 long prompt, long completion, long cached,
                                 long total, String conversationId,
                                 String title, long createdAt) {
        if (daily == null || day == null || day.isEmpty() || model.isEmpty()) {
            return;
        }
        try {
            JSONObject byModel = daily.optJSONObject(day);
            if (byModel == null) {
                byModel = new JSONObject();
                daily.put(day, byModel);
            }
            JSONObject item = byModel.optJSONObject(model);
            if (item == null) {
                item = new JSONObject();
                byModel.put(model, item);
            }
            item.put("prompt", item.optLong("prompt", 0L) + prompt);
            item.put("completion", item.optLong("completion", 0L) + completion);
            item.put("cached", item.optLong("cached", 0L) + cached);
            item.put("total", item.optLong("total", 0L) + total);
            item.put("messages", item.optLong("messages", 0L) + 1L);
            putRange(item, createdAt);
            JSONObject conversations = item.optJSONObject("conversations");
            if (conversations == null) {
                conversations = new JSONObject();
                item.put("conversations", conversations);
            }
            JSONObject conversation = conversations.optJSONObject(conversationId);
            if (conversation == null) {
                conversation = new JSONObject();
                conversations.put(conversationId, conversation);
            }
            conversation.put("title", title);
            conversation.put("messages",
                    conversation.optLong("messages", 0L) + 1L);
            conversation.put("prompt",
                    conversation.optLong("prompt", 0L) + prompt);
            conversation.put("completion",
                    conversation.optLong("completion", 0L) + completion);
            conversation.put("cached",
                    conversation.optLong("cached", 0L) + cached);
            conversation.put("total",
                    conversation.optLong("total", 0L) + total);
            putRange(conversation, createdAt);
        } catch (JSONException ignored) {
            // Daily records are best-effort history.
        }
    }

    private static void putRange(JSONObject target, long createdAt)
            throws JSONException {
        long first = target.optLong("firstAt", 0L);
        if (first <= 0L || createdAt < first) {
            target.put("firstAt", createdAt);
        }
        if (createdAt > target.optLong("lastAt", 0L)) {
            target.put("lastAt", createdAt);
        }
    }

    static void mergeDaily(JSONObject target, JSONObject source) {
        if (target == null || source == null) {
            return;
        }
        Iterator<String> days = source.keys();
        while (days.hasNext()) {
            String day = days.next();
            JSONObject sourceModels = source.optJSONObject(day);
            if (sourceModels == null) {
                continue;
            }
            Iterator<String> models = sourceModels.keys();
            while (models.hasNext()) {
                String model = models.next();
                JSONObject sourceItem = sourceModels.optJSONObject(model);
                if (sourceItem == null) {
                    continue;
                }
                try {
                    JSONObject targetModels = target.optJSONObject(day);
                    if (targetModels == null) {
                        targetModels = new JSONObject();
                        target.put(day, targetModels);
                    }
                    JSONObject targetItem = targetModels.optJSONObject(model);
                    if (targetItem == null) {
                        targetItem = new JSONObject();
                        targetModels.put(model, targetItem);
                    }
                    addItem(targetItem, sourceItem, false);
                    mergeRange(targetItem, sourceItem);
                    JSONObject sourceConversations =
                            sourceItem.optJSONObject("conversations");
                    if (sourceConversations != null) {
                        JSONObject targetConversations =
                                targetItem.optJSONObject("conversations");
                        if (targetConversations == null) {
                            targetConversations = new JSONObject();
                            targetItem.put("conversations", targetConversations);
                        }
                        Iterator<String> conversationIds =
                                sourceConversations.keys();
                        while (conversationIds.hasNext()) {
                            String conversationId = conversationIds.next();
                            JSONObject sourceConversation =
                                    sourceConversations.optJSONObject(
                                            conversationId);
                            if (sourceConversation == null) {
                                continue;
                            }
                            JSONObject targetConversation =
                                    targetConversations.optJSONObject(
                                            conversationId);
                            if (targetConversation == null) {
                                targetConversation = new JSONObject();
                                targetConversations.put(conversationId,
                                        targetConversation);
                            }
                            String title = sourceConversation.optString(
                                    "title", "");
                            if (!title.isEmpty()) {
                                targetConversation.put("title", title);
                            }
                            addItem(targetConversation, sourceConversation,
                                    false);
                            mergeRange(targetConversation, sourceConversation);
                        }
                    }
                } catch (JSONException ignored) {
                    // Daily records are best-effort history.
                }
            }
        }
    }

    private static void addItem(JSONObject target, JSONObject source,
                                boolean countMessage) throws JSONException {
        target.put("prompt", target.optLong("prompt", 0L)
                + Math.max(0L, source.optLong("prompt", 0L)));
        target.put("completion", target.optLong("completion", 0L)
                + Math.max(0L, source.optLong("completion", 0L)));
        target.put("cached", target.optLong("cached", 0L)
                + Math.max(0L, source.optLong("cached", 0L)));
        target.put("total", target.optLong("total", 0L)
                + Math.max(0L, source.optLong("total", 0L)));
        target.put("messages", target.optLong("messages", 0L)
                + (countMessage ? 1L
                : Math.max(0L, source.optLong("messages", 0L))));
    }

    private static void mergeRange(JSONObject target, JSONObject source)
            throws JSONException {
        long sourceFirst = source.optLong("firstAt", 0L);
        if (sourceFirst > 0L) {
            long targetFirst = target.optLong("firstAt", 0L);
            if (targetFirst <= 0L || sourceFirst < targetFirst) {
                target.put("firstAt", sourceFirst);
            }
        }
        long sourceLast = source.optLong("lastAt", 0L);
        if (sourceLast > target.optLong("lastAt", 0L)) {
            target.put("lastAt", sourceLast);
        }
    }

    private static final int MODEL_MINIMAX = 1;
    private static final int MODEL_OTHER = 2;
    private static final int MODEL_UNKNOWN = 0;

    public static boolean isMiniMaxModel(String name) {
        if (name == null) {
            return false;
        }
        String value = name.toLowerCase(Locale.US);
        return value.contains("minimax") && !value.contains("deepseek");
    }

    private static final class ModelIdentity {
        final int kind;
        final String name;

        ModelIdentity(int kind, String name) {
            this.kind = kind;
            this.name = name;
        }
    }

    private static ModelIdentity identifyModel(JSONObject message) {
        JSONObject snapshot = message.optJSONObject("modelSnapshot");
        if (snapshot == null) {
            return new ModelIdentity(MODEL_UNKNOWN, "");
        }
        String modelId = snapshot.optString("modelId", "").trim();
        String displayName = snapshot.optString("displayName", "").trim();
        String combined = (modelId + " " + displayName).toLowerCase(Locale.US);
        String name = !displayName.isEmpty() ? displayName
                : (!modelId.isEmpty() ? modelId : "");
        if (combined.contains("minimax") && !combined.contains("deepseek")) {
            return new ModelIdentity(MODEL_MINIMAX,
                    name.isEmpty() ? "MiniMax" : name);
        }
        return new ModelIdentity(MODEL_OTHER,
                name.isEmpty() ? "其他模型" : name);
    }

    private static void addCached(TokenStats target, JSONObject cached) {
        target.promptTokens += Math.max(0L, cached.optLong("p", 0L));
        target.completionTokens += Math.max(0L, cached.optLong("c", 0L));
        target.cachedTokens += Math.max(0L, cached.optLong("k", 0L));
        target.totalTokens += Math.max(0L, cached.optLong("t", 0L));
        target.messageCount += Math.max(0L, cached.optLong("m", 0L));
        target.otherPromptTokens += Math.max(0L, cached.optLong("op", 0L));
        target.otherCompletionTokens += Math.max(0L, cached.optLong("oc", 0L));
        target.otherCachedTokens += Math.max(0L, cached.optLong("ok", 0L));
        target.otherTotalTokens += Math.max(0L, cached.optLong("ot", 0L));
        target.otherMessageCount += Math.max(0L, cached.optLong("om", 0L));
        target.unknownPromptTokens += Math.max(0L, cached.optLong("up", 0L));
        target.unknownCompletionTokens += Math.max(0L, cached.optLong("uc", 0L));
        target.unknownCachedTokens += Math.max(0L, cached.optLong("uk", 0L));
        target.unknownTotalTokens += Math.max(0L, cached.optLong("ut", 0L));
        target.unknownMessageCount += Math.max(0L, cached.optLong("um", 0L));
        JSONObject daily = cached.optJSONObject("d");
        if (daily != null) {
            mergeDaily(target.daily, daily);
        }
        JSONArray models = cached.optJSONArray("mo");
        if (models != null) {
            for (int i = 0; i < models.length(); i++) {
                String model = models.optString(i, "");
                if (!model.isEmpty()) {
                    target.models.add(model);
                }
            }
        }
        JSONArray otherModels = cached.optJSONArray("omo");
        if (otherModels != null) {
            for (int i = 0; i < otherModels.length(); i++) {
                String model = otherModels.optString(i, "");
                if (!model.isEmpty()) {
                    target.otherModels.add(model);
                }
            }
        }
    }

    private static JSONObject loadCache(SharedPreferences prefs, String base,
                                        long weekReset, String assistantId) {
        JSONObject empty = new JSONObject();
        String raw = prefs.getString(QuotaService.KEY_RH_CONV_CACHE, "");
        if (raw == null || raw.isEmpty()) {
            return empty;
        }
        try {
            JSONObject root = new JSONObject(raw);
            if (!base.equals(root.optString("base", ""))
                    || root.optLong("weekReset", -1L) != weekReset
                    || !CACHE_FILTER_VERSION.equals(root.optString("filter", ""))
                    || !assistantId.equals(root.optString("assistantId", ""))) {
                return empty;
            }
            JSONObject items = root.optJSONObject("items");
            return items == null ? empty : items;
        } catch (JSONException e) {
            return empty;
        }
    }

    private static String getJson(String url, String base, String password,
                                  SharedPreferences prefs) throws ApiException {
        HttpResult result = httpGet(url, validToken(prefs, base));
        if (result.code == 401) {
            if (password.isEmpty()) {
                throw new ApiException("RikkaHub 开启了访问验证，请填写访问密码", 401);
            }
            clearToken(prefs);
            String token = authenticate(base, password, prefs);
            result = httpGet(url, token);
        }
        if (result.code != 200) {
            throw errorFor(result);
        }
        return result.body;
    }

    private static String authenticate(String base, String password,
                                       SharedPreferences prefs) throws ApiException {
        JSONObject body = new JSONObject();
        try {
            body.put("password", password);
        } catch (JSONException ignored) {
            // Password is a string.
        }
        HttpResult result = http("POST", base + "/api/auth/token",
                body.toString(), "");
        if (result.code != 200) {
            if (result.code == 400) {
                throw new ApiException("RikkaHub 未开启 JWT 验证或密码配置不正确", 400);
            }
            if (result.code == 401) {
                throw new ApiException("RikkaHub 访问密码不正确", 401);
            }
            throw errorFor(result);
        }
        try {
            JSONObject root = new JSONObject(result.body);
            String token = root.optString("token", "");
            long expiresAt = root.optLong("expiresAt", 0L);
            if (token.isEmpty()) {
                throw new ApiException("RikkaHub 未返回访问令牌", 0);
            }
            prefs.edit()
                    .putString(QuotaService.KEY_RH_TOKEN, token)
                    .putLong(QuotaService.KEY_RH_TOKEN_EXP, expiresAt)
                    .putString(QuotaService.KEY_RH_TOKEN_BASE, base)
                    .apply();
            return token;
        } catch (JSONException e) {
            throw new ApiException("RikkaHub 认证响应格式不正确", 0);
        }
    }

    private static String validToken(SharedPreferences prefs, String base) {
        String token = prefs.getString(QuotaService.KEY_RH_TOKEN, "");
        String tokenBase = prefs.getString(QuotaService.KEY_RH_TOKEN_BASE, "");
        long expiresAt = prefs.getLong(QuotaService.KEY_RH_TOKEN_EXP, 0L);
        if (token == null || token.isEmpty() || !base.equals(tokenBase)) {
            return "";
        }
        if (expiresAt > 0L
                && expiresAt <= System.currentTimeMillis() + TOKEN_EXPIRY_MARGIN_MS) {
            return "";
        }
        return token;
    }

    private static void clearToken(SharedPreferences prefs) {
        prefs.edit()
                .remove(QuotaService.KEY_RH_TOKEN)
                .remove(QuotaService.KEY_RH_TOKEN_EXP)
                .remove(QuotaService.KEY_RH_TOKEN_BASE)
                .apply();
    }

    private static HttpResult httpGet(String url, String token) throws ApiException {
        return http("GET", url, null, token);
    }

    private static HttpURLConnection openEventConnection(String urlString,
                                                         String token)
            throws IOException {
        URL url = new URL(urlString);
        HttpURLConnection connection = (HttpURLConnection) url.openConnection();
        connection.setRequestMethod("GET");
        connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
        connection.setReadTimeout(30000);
        connection.setUseCaches(false);
        connection.setInstanceFollowRedirects(false);
        connection.setRequestProperty("Accept", "text/event-stream");
        connection.setRequestProperty("Cache-Control", "no-cache");
        connection.setRequestProperty("User-Agent", "MiniMaxQuota/1.21");
        if (token != null && !token.isEmpty()) {
            connection.setRequestProperty("Authorization", "Bearer " + token);
        }
        return connection;
    }

    private static HttpResult http(String method, String urlString, String body,
                                   String token) throws ApiException {
        HttpURLConnection connection = null;
        try {
            URL url = new URL(urlString);
            connection = (HttpURLConnection) url.openConnection();
            connection.setRequestMethod(method);
            connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
            connection.setReadTimeout(READ_TIMEOUT_MS);
            connection.setUseCaches(false);
            connection.setInstanceFollowRedirects(false);
            connection.setRequestProperty("Accept", "application/json");
            connection.setRequestProperty("User-Agent", "MiniMaxQuota/1.21");
            if (token != null && !token.isEmpty()) {
                connection.setRequestProperty("Authorization", "Bearer " + token);
            }
            if (body != null) {
                byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                connection.setFixedLengthStreamingMode(bytes.length);
                try (OutputStream out = connection.getOutputStream()) {
                    out.write(bytes);
                }
            }
            int code = connection.getResponseCode();
            InputStream stream = code >= 400
                    ? connection.getErrorStream() : connection.getInputStream();
            return new HttpResult(code, readAll(stream));
        } catch (SocketTimeoutException e) {
            throw new ApiException("RikkaHub 请求超时", 0);
        } catch (ConnectException e) {
            throw new ApiException("无法连接 RikkaHub，请确认 Web 访问已启动", 0);
        } catch (UnknownHostException e) {
            throw new ApiException("无法解析 RikkaHub 地址", 0);
        } catch (IOException e) {
            throw new ApiException("连接 RikkaHub 失败：" + safeMessage(e), 0);
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    private static ApiException errorFor(HttpResult result) {
        String message = "";
        try {
            JSONObject root = new JSONObject(result.body);
            message = root.optString("error", "");
        } catch (Exception ignored) {
            // Not the usual RikkaHub error body.
        }
        if (message.isEmpty()) {
            if (result.code == 401) {
                message = "需要访问密码或令牌已失效";
            } else if (result.code == 403) {
                message = "RikkaHub 拒绝访问（403）";
            } else if (result.code == 404) {
                message = "RikkaHub 接口不存在（404）";
            } else {
                message = "RikkaHub 返回 HTTP " + result.code;
            }
        }
        return new ApiException(message, result.code);
    }

    private static String normalizeBase(String value) throws ApiException {
        String base = value == null ? "" : value.trim();
        if (base.isEmpty()) {
            base = DEFAULT_BASE_URL;
        }
        if (!base.contains("://")) {
            base = "http://" + base;
        }
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        try {
            URI uri = new URI(base);
            String scheme = uri.getScheme();
            String host = uri.getHost();
            if (!"http".equalsIgnoreCase(scheme)) {
                throw new ApiException("RikkaHub 地址必须是 http://127.0.0.1:端口", 0);
            }
            if (host == null || !("127.0.0.1".equals(host)
                    || "localhost".equalsIgnoreCase(host))) {
                throw new ApiException("只支持本机 RikkaHub（127.0.0.1 或 localhost）", 0);
            }
            String path = uri.getRawPath();
            if (path != null && !path.isEmpty() && !"/".equals(path)) {
                throw new ApiException("RikkaHub 地址不要带路径", 0);
            }
            if (uri.getRawQuery() != null || uri.getRawFragment() != null) {
                throw new ApiException("RikkaHub 地址不能带参数", 0);
            }
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            throw new ApiException("RikkaHub 地址格式不正确", 0);
        }
        return base;
    }

    private static long parseTime(String value) {
        if (value == null || value.isEmpty()) {
            return 0L;
        }
        try {
            return Instant.parse(value).toEpochMilli();
        } catch (Exception ignored) {
            // RikkaHub serializes UIMessage.createdAt as a local date-time string.
        }
        try {
            return LocalDateTime.parse(value)
                    .atZone(ZoneId.systemDefault())
                    .toInstant()
                    .toEpochMilli();
        } catch (Exception ignored) {
            // Try an explicit offset as a final fallback.
        }
        try {
            return OffsetDateTime.parse(value).toInstant().toEpochMilli();
        } catch (Exception ignored) {
            return 0L;
        }
    }

    private static String readAll(InputStream stream) throws IOException, ApiException {
        if (stream == null) {
            return "";
        }
        try (InputStream input = stream;
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int n;
            int total = 0;
            while ((n = input.read(buffer)) != -1) {
                total += n;
                if (total > MAX_BYTES) {
                    throw new ApiException("RikkaHub 会话数据过大", 0);
                }
                out.write(buffer, 0, n);
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private static String safeMessage(Exception e) {
        String message = e.getMessage();
        if (message == null || message.trim().isEmpty()) {
            message = e.getClass().getSimpleName();
        }
        message = message.replace('\n', ' ').replace('\r', ' ').trim();
        if (message.length() > 80) {
            message = message.substring(0, 80) + "…";
        }
        return message;
    }

    private static void sleepQuietly(long milliseconds) {
        try {
            Thread.sleep(milliseconds);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
