package com.geatalius.vietlisten;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.content.res.AssetFileDescriptor;
import android.graphics.drawable.Icon;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.MediaPlayer;
import android.media.PlaybackParams;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Binder;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/** 베트남어 → 한국어 순서로 끝까지 이어 읽는다. 화면이 꺼져도 계속된다. */
public class PlayerService extends Service {
    static final String TOGGLE = "toggle", NEXT = "next", PREV = "prev", PLAY = "play";
    static final int VI = 0, KO = 1;
    static final float[] SPEEDS = {0.7f, 0.85f, 1f, 1.2f};
    private static final int GAP_LANG = 450, GAP_NEXT = 900, AHEAD = 25, NOTE = 1;

    interface Listener {
        void onChanged();
    }

    final class LocalBinder extends Binder {
        PlayerService get() {
            return PlayerService.this;
        }
    }

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final ExecutorService prefetch = Executors.newSingleThreadExecutor();
    private List<Sentence> list;
    private SharedPreferences prefs;
    private MediaPlayer mp;
    private MediaSession session;
    private AudioManager audio;
    private AudioFocusRequest focus;
    private PowerManager.WakeLock wake;
    private Listener listener;
    private int index, lang = VI, token;
    private boolean playing, sounding, finished, resumeOnFocus, receiver;
    private float speed;
    private String message = "";

    // 전체 내려받기
    private ExecutorService bulk;
    private final AtomicInteger bulkDone = new AtomicInteger(), bulkFail = new AtomicInteger();
    private volatile boolean bulkOn;

    private final BroadcastReceiver noisy = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            pause();
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        list = Library.sentences(this);
        Library.removeOld(this);
        prefs = getSharedPreferences("position", MODE_PRIVATE);
        index = Math.max(0, Math.min(list.size() - 1, prefs.getInt("index2", 0)));
        speed = prefs.getFloat("speed", 1f);
        audio = (AudioManager) getSystemService(AUDIO_SERVICE);
        wake = ((PowerManager) getSystemService(POWER_SERVICE)).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "vietlisten:play");
        wake.setReferenceCounted(false);
        getSystemService(NotificationManager.class).createNotificationChannel(
                new NotificationChannel("play", "재생", NotificationManager.IMPORTANCE_LOW));
        session = new MediaSession(this, "vietlisten");
        session.setCallback(new MediaSession.Callback() {
            @Override
            public void onPlay() {
                requestPlay();
            }

            @Override
            public void onPause() {
                pause();
            }

            @Override
            public void onSkipToNext() {
                move(1);
            }

            @Override
            public void onSkipToPrevious() {
                move(-1);
            }

            @Override
            public void onStop() {
                pause();
            }
        });
        session.setActive(true);
    }

    @Override
    public IBinder onBind(Intent i) {
        return new LocalBinder();
    }

    @Override
    public int onStartCommand(Intent i, int flags, int id) {
        // startForegroundService 규칙: 어떤 명령이든 먼저 알림을 띄운다
        foreground();
        String a = i == null ? null : i.getAction();
        if (PLAY.equals(a)) play();
        else if (TOGGLE.equals(a)) {
            if (playing) pause();
            else play();
        } else if (NEXT.equals(a)) move(1);
        else if (PREV.equals(a)) move(-1);
        if (!playing) stopForeground(STOP_FOREGROUND_DETACH);
        return START_NOT_STICKY;
    }

    // ---- 상태 조회 ----
    void setListener(Listener l) {
        listener = l;
    }

    int index() {
        return index;
    }

    int lang() {
        return lang;
    }

    boolean playing() {
        return playing;
    }

    boolean finished() {
        return finished;
    }

    float speed() {
        return speed;
    }

    String message() {
        return message;
    }

    /** 현재 음성의 진행률 0~1, 소리가 나지 않으면 -1 */
    float progress() {
        if (!sounding || mp == null) return -1;
        try {
            int d = mp.getDuration();
            return d <= 0 ? -1 : Math.min(1f, mp.getCurrentPosition() / (float) d);
        } catch (IllegalStateException e) {
            return -1;
        }
    }

    // ---- 조작 ----
    void requestPlay() {
        Intent i = new Intent(this, PlayerService.class).setAction(PLAY);
        startForegroundService(i);
    }

    private void play() {
        if (playing) return;
        if (finished) {
            index = 0;
            lang = VI;
            finished = false;
        }
        if (!takeFocus()) {
            message = "다른 앱이 소리를 사용 중입니다";
            changed();
            return;
        }
        playing = true;
        wake.acquire();
        if (!receiver) {
            registerReceiver(noisy, new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY));
            receiver = true;
        }
        lang = VI;
        read();
        foreground();
    }

    void pause() {
        resumeOnFocus = false;
        halt();
        if (focus != null) audio.abandonAudioFocusRequest(focus);
    }

    private void halt() {
        playing = false;
        silence();
        if (wake.isHeld()) wake.release();
        if (receiver) {
            unregisterReceiver(noisy);
            receiver = false;
        }
        changed();
        getSystemService(NotificationManager.class).notify(NOTE, notification());
        stopForeground(STOP_FOREGROUND_DETACH);
    }

    void move(int by) {
        jump(index + by);
    }

    void jump(int to) {
        index = Math.max(0, Math.min(list.size() - 1, to));
        lang = VI;
        finished = false;
        silence();
        save();
        if (playing) read();
        else changed();
    }

    void setSpeed(float s) {
        speed = s;
        prefs.edit().putFloat("speed", s).apply();
        if (sounding && mp != null) tempo(mp);
        changed();
    }

    private void tempo(MediaPlayer m) {
        try {
            m.setPlaybackParams(new PlaybackParams().setSpeed(speed));
        } catch (RuntimeException ignored) {
            // 속도 조절을 지원하지 않는 기기는 보통 속도로 읽는다
        }
    }

    private void silence() {
        token++;
        ui.removeCallbacks(next);
        sounding = false;
        if (mp != null) {
            mp.release();
            mp = null;
        }
    }

    private void save() {
        prefs.edit().putInt("index2", index).apply();
    }

    private void read() {
        silence();
        save();
        final int t = token, l = lang;
        final Sentence s = list.get(index);
        message = Library.ready(this, s, l) ? "" : "음성을 내려받는 중…";
        changed();
        if (message.isEmpty()) open(t, s, l);
        else io.execute(new Runnable() {
            @Override
            public void run() {
                if (t != token) return;
                boolean got = false;
                for (int k = 0; k < 3 && !got && t == token; k++) got = Library.fetch(PlayerService.this, s, l);
                final boolean ok = got;
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        if (t != token) return;
                        if (ok) {
                            message = "";
                            open(t, s, l);
                        } else {
                            message = "음성을 받지 못했습니다. 인터넷 연결을 확인하고 ▶를 눌러 주세요.";
                            pause();
                        }
                    }
                });
            }
        });
        if (l == VI) lookAhead(t, index);
    }

    private void open(final int t, Sentence s, int l) {
        final MediaPlayer p = new MediaPlayer();
        mp = p;
        try {
            p.setAudioAttributes(attributes());
            p.setWakeMode(this, PowerManager.PARTIAL_WAKE_LOCK);
            java.io.File f = Library.file(this, s, l);
            if (f.length() > 0) p.setDataSource(f.getPath());
            else {
                AssetFileDescriptor fd = Library.bundled(this, s, l);
                p.setDataSource(fd.getFileDescriptor(), fd.getStartOffset(), fd.getLength());
                Library.close(fd);
            }
            p.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                @Override
                public void onPrepared(MediaPlayer m) {
                    if (t != token) return;
                    tempo(m);
                    m.start();
                    sounding = true;
                    changed();
                }
            });
            p.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                @Override
                public void onCompletion(MediaPlayer m) {
                    if (t == token) ended();
                }
            });
            p.setOnErrorListener(new MediaPlayer.OnErrorListener() {
                @Override
                public boolean onError(MediaPlayer m, int what, int extra) {
                    if (t == token) ended(); // 깨진 파일 하나 때문에 멈추지 않는다
                    return true;
                }
            });
            p.prepareAsync();
        } catch (Exception e) {
            ended();
        }
    }

    private void ended() {
        sounding = false;
        ui.removeCallbacks(next);
        ui.postDelayed(next, lang == VI ? GAP_LANG : GAP_NEXT);
    }

    private final Runnable next = new Runnable() {
        @Override
        public void run() {
            if (!playing) return;
            if (lang == VI) lang = KO;
            else if (index + 1 < list.size()) {
                index++;
                lang = VI;
            } else {
                finished = true;
                message = "마지막 문장까지 모두 들었습니다. ▶를 누르면 처음부터 다시 시작합니다.";
                pause();
                return;
            }
            read();
        }
    };

    private void lookAhead(final int t, final int from) {
        prefetch.execute(new Runnable() {
            @Override
            public void run() {
                for (int k = from; k < Math.min(list.size(), from + AHEAD); k++)
                    for (int l = 0; l < 2; l++) {
                        if (k == from && l == VI) continue;
                        if (index != from && Math.abs(index - from) > 2) return;
                        if (!Library.fetch(PlayerService.this, list.get(k), l)) return;
                    }
            }
        });
    }

    // ---- 전체 내려받기 ----
    boolean bulkOn() {
        return bulkOn;
    }

    int bulkDone() {
        return bulkDone.get();
    }

    int bulkFail() {
        return bulkFail.get();
    }

    void toggleBulk() {
        if (bulkOn) {
            bulkOn = false;
            bulk.shutdownNow();
            return;
        }
        bulkOn = true;
        bulkDone.set(0);
        bulkFail.set(0);
        bulk = Executors.newFixedThreadPool(4);
        final AtomicInteger cursor = new AtomicInteger(), alive = new AtomicInteger(4);
        for (int w = 0; w < 4; w++)
            bulk.execute(new Runnable() {
                @Override
                public void run() {
                    int k;
                    while (bulkOn && (k = cursor.getAndIncrement()) < list.size() * 2) {
                        if (Library.fetch(PlayerService.this, list.get(k / 2), k % 2)) bulkDone.incrementAndGet();
                        else if (bulkFail.incrementAndGet() >= 40) bulkOn = false; // 연결이 끊긴 경우
                    }
                    if (alive.decrementAndGet() == 0) bulkOn = false;
                }
            });
        bulk.shutdown();
    }

    // ---- 오디오 포커스 / 알림 ----
    private AudioAttributes attributes() {
        return new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build();
    }

    private boolean takeFocus() {
        if (focus == null)
            focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(attributes())
                    .setWillPauseWhenDucked(true)
                    .setOnAudioFocusChangeListener(new AudioManager.OnAudioFocusChangeListener() {
                        @Override
                        public void onAudioFocusChange(int c) {
                            if (c == AudioManager.AUDIOFOCUS_GAIN) {
                                if (resumeOnFocus && !playing) requestPlay();
                                resumeOnFocus = false;
                            } else if (c == AudioManager.AUDIOFOCUS_LOSS) pause();
                            else if (playing) {
                                halt();
                                resumeOnFocus = true;
                            }
                        }
                    }, ui).build();
        return audio.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
    }

    private void changed() {
        Sentence s = list.get(index);
        session.setMetadata(new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, s.vi)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, s.ko)
                .putString(MediaMetadata.METADATA_KEY_ALBUM, s.level + " " + (index + 1) + "/" + list.size()).build());
        session.setPlaybackState(new PlaybackState.Builder()
                .setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE
                        | PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS | PlaybackState.ACTION_STOP)
                .setState(playing ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED, PlaybackState.PLAYBACK_POSITION_UNKNOWN, 1f).build());
        if (playing) getSystemService(NotificationManager.class).notify(NOTE, notification());
        if (listener != null) listener.onChanged();
    }

    private void foreground() {
        if (Build.VERSION.SDK_INT >= 29) startForeground(NOTE, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
        else startForeground(NOTE, notification());
    }

    private Notification.Action action(int icon, String title, String act) {
        PendingIntent p = PendingIntent.getForegroundService(this, act.hashCode(),
                new Intent(this, PlayerService.class).setAction(act), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Action.Builder(Icon.createWithResource(this, icon), title, p).build();
    }

    private Notification notification() {
        Sentence s = list.get(index);
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, "play").setSmallIcon(android.R.drawable.ic_media_play)
                .setContentTitle(s.vi).setContentText(s.ko).setContentIntent(open).setOngoing(playing).setOnlyAlertOnce(true)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .addAction(action(android.R.drawable.ic_media_previous, "이전", PREV))
                .addAction(action(playing ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play, playing ? "멈춤" : "재생", TOGGLE))
                .addAction(action(android.R.drawable.ic_media_next, "다음", NEXT))
                .setStyle(new Notification.MediaStyle().setMediaSession(session.getSessionToken()).setShowActionsInCompactView(0, 1, 2)).build();
    }

    @Override
    public void onTaskRemoved(Intent i) {
        pause();
        getSystemService(NotificationManager.class).cancel(NOTE);
        stopSelf();
    }

    @Override
    public void onDestroy() {
        if (playing) pause();
        silence();
        bulkOn = false;
        if (bulk != null) bulk.shutdownNow();
        io.shutdownNow();
        prefetch.shutdownNow();
        session.release();
        super.onDestroy();
    }
}
