package tr.barlas.tektus;

import android.media.*;
import java.util.concurrent.*;

/** 5 ms'lik ham ses paketlerini en kısa tamponla çalar; birikirse eskiyi atar. */
final class Ses {
    private final ArrayBlockingQueue<byte[]> k = new ArrayBlockingQueue<>(8); private volatile boolean dur; volatile boolean sustur; private final Thread is;
    Ses() { is = new Thread(this::cal, "ses"); is.start(); }
    void ver(byte[] d, int o, int n) { if (sustur || n % 4 != 0) return; byte[] b = new byte[n]; System.arraycopy(d, o, b, 0, n); while (!k.offer(b)) k.poll(); }
    void bitir() { dur = true; is.interrupt(); }
    private void cal() {
        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_URGENT_AUDIO); AudioFormat f = new AudioFormat.Builder().setSampleRate(48000).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build();
        AudioTrack t = new AudioTrack.Builder().setAudioFormat(f).setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()).setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY).setBufferSizeInBytes(Math.max(1920 * 2, AudioTrack.getMinBufferSize(48000, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT))).setTransferMode(AudioTrack.MODE_STREAM).build();
        t.play(); try { while (!dur) { byte[] b = k.take(); t.write(b, 0, b.length); } } catch (InterruptedException e) { /* bitti */ } finally { t.release(); }
    }
}
