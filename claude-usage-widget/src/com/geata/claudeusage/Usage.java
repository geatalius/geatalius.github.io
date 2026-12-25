package com.geata.claudeusage;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** claude.ai 응답 해석. 안드로이드 API에 의존하지 않는다. */
final class Usage {
    static final class Window {
        /** 남은 비율(0~100) */
        final int remaining;
        /** 초기화 시각(ms). 모르면 0 */
        final long resetsAt;

        Window(int remaining, long resetsAt) {
            this.remaining = remaining;
            this.resetsAt = resetsAt;
        }

        /** 마지막 조회 뒤에 한도가 초기화되어 저장된 값이 더는 맞지 않는 상태 */
        boolean expired(long now) {
            return resetsAt > 0 && now >= resetsAt;
        }
    }

    final Map<String, Window> windows = new LinkedHashMap<String, Window>();

    Window fiveHour() { return windows.get("five_hour"); }

    Window weekly() { return windows.get("seven_day"); }

    /** 알려진 항목이 하나도 없으면 형식이 바뀐 것으로 보고 예외를 던진다. */
    static Usage parse(String json) throws JSONException {
        JSONObject o = new JSONObject(json);
        if (!o.has("five_hour") && !o.has("seven_day")) throw new JSONException("unknown format");
        Usage u = new Usage();
        Iterator<?> keys = o.keys();
        while (keys.hasNext()) {
            String key = String.valueOf(keys.next());
            if (!key.equals("five_hour") && !key.startsWith("seven_day")) continue;
            JSONObject w = o.optJSONObject(key);
            if (w == null) continue;
            double used = w.optDouble("utilization", Double.NaN);
            if (Double.isNaN(used)) continue;
            // 조금이라도 썼으면 100%로 보이지 않도록 내림
            int left = (int) Math.floor(100 - used);
            u.windows.put(key, new Window(Math.max(0, Math.min(100, left)),
                    parseTime(w.isNull("resets_at") ? "" : w.optString("resets_at"))));
        }
        return u;
    }

    static long parseTime(String s) {
        if (s == null || s.isEmpty()) return 0;
        try {
            return new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US)
                    .parse(s.replaceFirst("\\.\\d+", "")).getTime();
        } catch (ParseException e) {
            return 0;
        }
    }

    /** 최근 사용한 조직을 우선하고, 없으면 채팅이 가능한 첫 조직을 고른다. */
    static String pickOrg(String json, String lastActive) throws JSONException {
        JSONArray a = new JSONArray(json);
        String first = null;
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.getJSONObject(i);
            JSONArray caps = o.optJSONArray("capabilities");
            boolean chat = caps == null;
            for (int j = 0; caps != null && j < caps.length(); j++) chat |= "chat".equals(caps.optString(j));
            if (!chat) continue;
            String id = o.getString("uuid");
            if (id.equals(lastActive)) return id;
            if (first == null) first = id;
        }
        if (first == null) throw new JSONException("no organization");
        return first;
    }

    /** 입력값에서 세션 키를 꺼낸다. "sessionKey=값" 형태도 받으며, 형식이 다르면 null */
    static String sessionKey(String input) {
        String s = input.trim().replaceFirst("^sessionKey\\s*[=:]\\s*", "").replaceAll("^\"|\"$|;$", "");
        return s.matches("sk-ant-[A-Za-z0-9_-]{20,}") ? s : null;
    }

    static String cookie(String cookies, String name) {
        if (cookies == null) return null;
        for (String part : cookies.split(";")) {
            String p = part.trim();
            if (p.startsWith(name + "=") && p.length() > name.length() + 1) return p.substring(name.length() + 1);
        }
        return null;
    }
}
