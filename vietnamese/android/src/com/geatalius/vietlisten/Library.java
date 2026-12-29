package com.geatalius.vietlisten;

import android.content.Context;
import android.content.res.AssetFileDescriptor;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;

/** 문장 목록과 음성 파일(앱 내장 → 저장된 파일 → 인터넷 순서)을 찾아 준다. */
final class Library {
    static final String[] LANG = {"vi", "ko"};
    static String[] bases = {
            "https://geatalius.github.io/vietnamese/voice/",
            "https://raw.githubusercontent.com/geatalius/geatalius.github.io/main/vietnamese/voice/",
            "https://raw.githubusercontent.com/geatalius/geatalius.github.io/claude/gallant-euler-zk61d9/vietnamese/voice/"
    };
    private static List<Sentence> all;

    static synchronized List<Sentence> sentences(Context c) {
        if (all != null) return all;
        List<Sentence> list = new ArrayList<>(11000);
        try {
            BufferedReader r = new BufferedReader(new InputStreamReader(c.getAssets().open("sentences.tsv"), "UTF-8"), 1 << 16);
            String line;
            while ((line = r.readLine()) != null) {
                String[] f = line.split("\t");
                if (f.length == 5) list.add(new Sentence(f[0], f[1], f[2], f[3], f[4]));
            }
            r.close();
        } catch (IOException e) {
            throw new IllegalStateException("문장 목록을 읽을 수 없습니다", e);
        }
        all = list;
        return all;
    }

    /** 예: vi/001/00123.ogg */
    static String path(Sentence s, int lang) {
        return LANG[lang] + "/" + s.id.substring(0, 3) + "/" + s.id + ".ogg";
    }

    static AssetFileDescriptor bundled(Context c, Sentence s, int lang) {
        try {
            return c.getAssets().openFd("voice/" + path(s, lang));
        } catch (IOException e) {
            return null;
        }
    }

    static File file(Context c, Sentence s, int lang) {
        return new File(c.getFilesDir(), "voice/" + path(s, lang));
    }

    static boolean ready(Context c, Sentence s, int lang) {
        if (file(c, s, lang).length() > 0) return true;
        AssetFileDescriptor fd = bundled(c, s, lang);
        if (fd == null) return false;
        close(fd);
        return true;
    }

    /** 없으면 내려받는다. 성공하면 true. */
    static boolean fetch(Context c, Sentence s, int lang) {
        if (ready(c, s, lang)) return true;
        File out = file(c, s, lang);
        out.getParentFile().mkdirs();
        for (String base : bases) {
            HttpURLConnection h = null;
            File tmp = new File(out.getPath() + "." + Thread.currentThread().getId() + ".tmp");
            try {
                h = (HttpURLConnection) new URL(base + path(s, lang)).openConnection();
                h.setConnectTimeout(8000);
                h.setReadTimeout(12000);
                if (h.getResponseCode() != 200) continue;
                int want = h.getContentLength(), got = 0, n;
                InputStream in = h.getInputStream();
                FileOutputStream o = new FileOutputStream(tmp);
                try {
                    byte[] b = new byte[16384];
                    while ((n = in.read(b)) > 0) {
                        o.write(b, 0, n);
                        got += n;
                    }
                } finally {
                    o.close();
                    in.close();
                }
                if (got > 0 && (want < 0 || want == got) && tmp.renameTo(out)) return true;
            } catch (IOException e) {
                // 다음 주소를 시도한다
            } finally {
                if (h != null) h.disconnect();
                tmp.delete();
            }
        }
        return false;
    }

    /** 1.0 판에서 저장한 음성은 문장 번호가 달라 쓸 수 없으므로 지운다. */
    static void removeOld(final Context c) {
        final File old = new File(c.getFilesDir(), "audio");
        if (!old.exists()) return;
        new Thread(new Runnable() {
            @Override
            public void run() {
                remove(old);
            }
        }).start();
    }

    private static void remove(File f) {
        File[] in = f.listFiles();
        if (in != null) for (File x : in) remove(x);
        f.delete();
    }

    static void close(AssetFileDescriptor fd) {
        try {
            fd.close();
        } catch (IOException ignored) {
        }
    }
}
