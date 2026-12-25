package com.geata.claudeusage;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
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

    /** 알려진 항목이 하나도 없으면 형식이 바뀐 것으로 보고 예외를 던진다. 값이 모두 null이면 windows가 비어 있다. */
    static Usage parse(String json) throws JSONException {
        JSONObject o = new JSONObject(json);
        JSONArray limits = o.optJSONArray("limits");
        if (!o.has("five_hour") && !o.has("seven_day") && limits == null) throw new JSONException("unknown format");
        Usage u = new Usage();
        Iterator<?> keys = o.keys();
        while (keys.hasNext()) {
            String key = String.valueOf(keys.next());
            if (key.equals("five_hour") || key.startsWith("seven_day")) u.add(key, o.optJSONObject(key), "utilization");
        }
        // 새 형식: 기존 항목에 값이 없을 때만 보충한다. 모델별 한도(scope 있음)는 전체 한도로 오인하지 않도록 뺀다.
        for (int i = 0; limits != null && i < limits.length(); i++) {
            JSONObject w = limits.optJSONObject(i);
            if (w == null || !w.isNull("scope")) continue;
            String kind = w.optString("kind");
            String key = kind.equals("session") || kind.equals("five_hour") ? "five_hour"
                    : kind.equals("weekly") || kind.equals("weekly_all") || kind.equals("seven_day") ? "seven_day" : null;
            if (key != null && !u.windows.containsKey(key)) u.add(key, w, "percent");
        }
        return u;
    }

    private void add(String key, JSONObject w, String field) {
        double used = w == null ? Double.NaN : w.optDouble(field, Double.NaN);
        if (Double.isNaN(used)) return;
        // 조금이라도 썼으면 100%로 보이지 않도록 내림
        int left = (int) Math.floor(100 - used);
        windows.put(key, new Window(Math.max(0, Math.min(100, left)),
                parseTime(w.isNull("resets_at") ? "" : w.optString("resets_at"))));
    }

    /** 문제 확인용 요약. 항목 이름과 한도 종류만 담고 값은 넣지 않는다. */
    static String describe(String json) throws JSONException {
        JSONObject o = new JSONObject(json);
        StringBuilder b = new StringBuilder();
        Iterator<?> keys = o.keys();
        while (keys.hasNext()) {
            String key = String.valueOf(keys.next());
            b.append(b.length() > 0 ? ", " : "").append(key).append(o.isNull(key) ? "=없음" : "");
        }
        JSONArray limits = o.optJSONArray("limits");
        for (int i = 0; limits != null && i < limits.length(); i++) {
            JSONObject w = limits.optJSONObject(i);
            if (w != null) b.append(", 한도:").append(w.optString("kind"));
        }
        return b.toString();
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

    /** 조회할 조직 순서: 최근 사용한 조직, 채팅이 가능한 조직, 나머지 */
    static List<String> orgs(String json, String lastActive) throws JSONException {
        JSONArray a = new JSONArray(json);
        List<String> chat = new ArrayList<String>(), other = new ArrayList<String>();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.getJSONObject(i);
            String id = o.getString("uuid");
            JSONArray caps = o.optJSONArray("capabilities");
            boolean canChat = caps == null;
            for (int j = 0; caps != null && j < caps.length(); j++) canChat |= "chat".equals(caps.optString(j));
            if (!canChat) other.add(id);
            else if (id.equals(lastActive)) chat.add(0, id);
            else chat.add(id);
        }
        chat.addAll(other);
        if (chat.isEmpty()) throw new JSONException("no organization");
        return chat;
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
