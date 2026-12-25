package com.geata.claudeusage;

public class UsageTest {
    static void eq(Object want, Object got) {
        if (want == null ? got != null : !want.equals(got)) throw new AssertionError("want " + want + " got " + got);
    }

    static void fails(String json) {
        try { Usage.parse(json); } catch (org.json.JSONException e) { return; }
        throw new AssertionError("should fail: " + json);
    }

    public static void main(String[] a) throws Exception {
        Usage u = Usage.parse("{\"five_hour\":{\"utilization\":37.2,\"resets_at\":\"2026-01-22T19:00:00.123456+00:00\"},"
                + "\"seven_day\":{\"utilization\":0,\"resets_at\":null},\"seven_day_opus\":null,"
                + "\"seven_day_sonnet\":{\"utilization\":104,\"resets_at\":\"2026-01-23T04:00:00+09:00\"},\"extra_usage\":{\"utilization\":5}}");
        eq(37, u.fiveHour().used);
        eq(1769108400000L, u.fiveHour().resetsAt);
        eq(0, u.weekly().used);
        eq(0L, u.weekly().resetsAt);
        eq(false, u.weekly().expired(Long.MAX_VALUE));
        eq(true, u.fiveHour().expired(1769108400000L));
        eq(100, u.windows.get("seven_day_sonnet").used);
        eq(1769108400000L, u.windows.get("seven_day_sonnet").resetsAt);
        eq(3, u.windows.size());
        eq(null, Usage.parse("{\"five_hour\":null}").fiveHour());
        eq(1769108400000L, Usage.parseTime("2026-01-22T19:00:00Z"));
        eq(0L, Usage.parseTime("soon"));
        fails("{\"other\":1}");
        fails("[]");
        String orgs = "[{\"uuid\":\"api\",\"capabilities\":[\"api\"]},{\"uuid\":\"a\",\"capabilities\":[\"chat\"]},{\"uuid\":\"b\",\"capabilities\":[\"chat\"]}]";
        eq("[a, b, api]", Usage.orgs(orgs, null).toString());
        eq("[b, a, api]", Usage.orgs(orgs, "b").toString());
        eq("[a, b, api]", Usage.orgs(orgs, "api").toString());
        eq("x=y", Usage.cookie("a=1; sessionKey=x=y", "sessionKey"));
        eq(null, Usage.cookie("sessionKeyLC=1; sessionKey=", "sessionKey"));
        String key = "sk-ant-sid01-abcDEF_123-456789012345";
        eq(key, Usage.sessionKey(" " + key + "\n"));
        eq(key, Usage.sessionKey("sessionKey=" + key + ";"));
        eq(null, Usage.sessionKey(key + "; Domain=evil"));
        eq(null, Usage.sessionKey(""));
        Usage n = Usage.parse("{\"five_hour\":null,\"limits\":[{\"kind\":\"session\",\"percent\":25,\"resets_at\":\"2026-01-22T19:00:00Z\",\"scope\":null},"
                + "{\"kind\":\"weekly\",\"percent\":90,\"scope\":{\"model\":\"x\"}},{\"kind\":\"weekly_all\",\"percent\":40}]}");
        eq(25, n.fiveHour().used);
        eq(1769108400000L, n.fiveHour().resetsAt);
        eq(40, n.weekly().used);
        eq(0, Usage.parse("{\"five_hour\":null,\"seven_day\":null}").windows.size());
        eq("five_hour=없음, limits, 한도:session", Usage.describe("{\"five_hour\":null,\"limits\":[{\"kind\":\"session\",\"percent\":3}]}"));
        Usage.Window r = new Usage.Window(80, 1769108400000L);
        long t = r.resetsAt;
        eq(false, r.shouldNotify(t - 1, 0));
        eq(true, r.shouldNotify(t, 0));
        eq(true, r.shouldNotify(t, t - 5 * 3600000L));
        eq(false, r.shouldNotify(t + 60000, t + 1500));
        eq(false, r.shouldNotify(t + 25 * 3600000L, 0));
        eq(false, new Usage.Window(0, t).shouldNotify(t, 0));
        eq(false, new Usage.Window(50, 0).shouldNotify(t, 0));
        System.out.println("tests ok");
    }
}
