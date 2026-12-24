package com.naihao.minimaxquota;

import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;

/** One-time data transfer from the old application id to the new one. */
public final class MigrationPrefs {
    public static final String EXTRA_PREFS_JSON = "migration_prefs_json";
    public static final String IMPORT_ACTIVITY_CLASS =
            "com.naihao.minimaxquota.MigrationImportActivity";
    public static final int MAX_JSON_CHARS = 200000;

    private MigrationPrefs() {
    }

    public static String encode(SharedPreferences prefs) throws JSONException {
        return encodeMap(prefs.getAll());
    }

    public static String encodeMap(Map<String, ?> all) throws JSONException {
        JSONObject root = new JSONObject();
        for (Map.Entry<String, ?> entry : all.entrySet()) {
            String key = entry.getKey();
            if (isExcluded(key)) {
                continue;
            }
            Object value = entry.getValue();
            JSONObject item = new JSONObject();
            if (value instanceof Boolean) {
                item.put("t", "b");
                item.put("v", value);
            } else if (value instanceof Integer) {
                item.put("t", "i");
                item.put("v", value);
            } else if (value instanceof Long) {
                item.put("t", "l");
                item.put("v", value);
            } else if (value instanceof Float) {
                item.put("t", "f");
                item.put("v", ((Float) value).doubleValue());
            } else if (value instanceof String) {
                item.put("t", "s");
                item.put("v", value);
            } else if (value instanceof Set) {
                Set<?> raw = (Set<?>) value;
                JSONArray values = new JSONArray();
                boolean stringSet = true;
                for (Object element : raw) {
                    if (!(element instanceof String)) {
                        stringSet = false;
                        break;
                    }
                    values.put((String) element);
                }
                if (!stringSet) {
                    continue;
                }
                item.put("t", "set");
                item.put("v", values);
            } else {
                continue;
            }
            root.put(key, item);
        }
        return root.toString();
    }

    public static Map<String, Object> decodeMap(String json) throws JSONException {
        JSONObject root = new JSONObject(json);
        Map<String, Object> result = new HashMap<>();
        Iterator<String> keys = root.keys();
        while (keys.hasNext()) {
            String key = keys.next();
            if (isExcluded(key)) {
                continue;
            }
            JSONObject item = root.getJSONObject(key);
            String type = item.getString("t");
            Object value;
            if ("b".equals(type)) {
                value = item.getBoolean("v");
            } else if ("i".equals(type)) {
                value = item.getInt("v");
            } else if ("l".equals(type)) {
                value = item.getLong("v");
            } else if ("f".equals(type)) {
                value = (float) item.getDouble("v");
            } else if ("s".equals(type)) {
                value = item.getString("v");
            } else if ("set".equals(type)) {
                JSONArray array = item.getJSONArray("v");
                Set<String> set = new HashSet<>();
                for (int i = 0; i < array.length(); i++) {
                    set.add(array.getString(i));
                }
                value = set;
            } else {
                throw new JSONException("unknown preference type: " + type);
            }
            result.put(key, value);
        }
        return result;
    }

    public static boolean importJson(SharedPreferences prefs, String json) {
        try {
            Map<String, Object> values = decodeMap(json);
            SharedPreferences.Editor editor = prefs.edit();
            editor.clear();
            for (Map.Entry<String, Object> entry : values.entrySet()) {
                putValue(editor, entry.getKey(), entry.getValue());
            }
            return editor.commit();
        } catch (Exception e) {
            return false;
        }
    }

    private static void putValue(SharedPreferences.Editor editor, String key, Object value) {
        if (value instanceof Boolean) {
            editor.putBoolean(key, (Boolean) value);
        } else if (value instanceof Integer) {
            editor.putInt(key, (Integer) value);
        } else if (value instanceof Long) {
            editor.putLong(key, (Long) value);
        } else if (value instanceof Float) {
            editor.putFloat(key, (Float) value);
        } else if (value instanceof String) {
            editor.putString(key, (String) value);
        } else if (value instanceof Set) {
            editor.putStringSet(key, (Set<String>) value);
        }
    }

    private static boolean isExcluded(String key) {
        return QuotaService.KEY_RH_HISTORY_EXPORT_URI.equals(key)
                || QuotaService.KEY_RH_HISTORY_LAST_EXPORT.equals(key);
    }
}
