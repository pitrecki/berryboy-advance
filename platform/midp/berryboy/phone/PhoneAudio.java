package berryboy.phone;

import berryboy.mobile.audio.PcmWave;
import java.io.ByteArrayInputStream;
import javax.microedition.media.Manager;
import javax.microedition.media.Player;
import javax.microedition.media.PlayerListener;

/** Bounded MMAPI packet backend. Gapless output and latency require device qualification. */
final class PhoneAudio implements Runnable, PlayerListener {
    private final byte[][] queue = new byte[2][];
    private final short[] pending = new short[PcmWave.MAX_FRAMES * 2];
    private int frames;
    private int head;
    private int size;
    private boolean alive = true;
    private boolean inFlight;
    private int generation;
    private Player current;
    private String failure;
    private String intervalFailure;
    private long queued;
    private long completed;
    private long discarded;
    private long failed;
    private int peakQueued;
    private long queueWaits;
    private long queueWaitMillis;

    PhoneAudio() { new Thread(this).start(); }
    synchronized String failure() { return failure; }
    synchronized void beginInterval() {
        if (size != 0 || inFlight) throw new IllegalStateException("Reset audio before starting an interval");
        queued = completed = discarded = failed = queueWaits = queueWaitMillis = 0;
        peakQueued = 0;
        intervalFailure = null;
    }

    synchronized String summary() {
        String report = "MMAPI packets queued: " + queued
                + "\nMMAPI packets finished: " + completed
                + "\nMMAPI packets cleared: " + discarded
                + "\nMMAPI packets failed: " + failed
                + "\nPeak MMAPI queue: " + peakQueued + " / " + queue.length
                + "\nWaits for MMAPI queue: " + queueWaits + " (" + queueWaitMillis + " ms)";
        return intervalFailure == null ? report : report + "\nLast MMAPI error: " + intervalFailure;
    }

    void append(short[] pcm, int count) throws InterruptedException {
        for (int i = 0; i < count; i++) {
            pending[frames * 2] = pcm[i * 2]; pending[frames * 2 + 1] = pcm[i * 2 + 1];
            if (++frames == PcmWave.MAX_FRAMES) {
                byte[] packet = PcmWave.encode(pending, frames); frames = 0;
                synchronized (this) {
                    int epoch = generation;
                    if (size == queue.length && alive && failure == null) {
                        long waitStart = System.currentTimeMillis();
                        queueWaits++;
                        try {
                            while (size == queue.length && alive && failure == null && epoch == generation) wait();
                        } finally {
                            long waited = System.currentTimeMillis() - waitStart;
                            if (waited > 0) queueWaitMillis += waited;
                        }
                    }
                    if (!alive || failure != null || epoch != generation) return;
                    queue[(head + size) % queue.length] = packet;
                    size++;
                    queued++;
                    if (size > peakQueued) peakQueued = size;
                    notifyAll();
                }
            }
        }
    }
    void reset() {
        Player player;
        synchronized (this) {
            generation++; frames = 0;
            failure = null;
            clearQueue();
            if (inFlight) discarded++;
            inFlight = false;
            player = current; current = null; notifyAll();
        }
        if (player != null) player.close();
    }
    void close() { synchronized (this) { alive = false; notifyAll(); } reset(); }
    public void playerUpdate(Player player, String event, Object data) {
        synchronized (this) {
            if (player != current || !inFlight) return;
            if (PlayerListener.ERROR.equals(event)) {
                fail("Audio: " + data);
            } else if (PlayerListener.END_OF_MEDIA.equals(event)) {
                completed++;
                inFlight = false;
                notifyAll();
            }
        }
    }
    public void run() {
        while (true) {
            byte[] packet; int epoch;
            synchronized (this) {
                try { while (alive && size == 0) wait(); } catch (InterruptedException ignored) { }
                if (!alive) return;
                packet = queue[head]; queue[head] = null; head = (head + 1) % queue.length; size--;
                inFlight = true;
                epoch = generation; notifyAll();
            }
            Player player = null;
            try {
                player = Manager.createPlayer(new ByteArrayInputStream(packet), "audio/x-wav");
                player.addPlayerListener(this);
                synchronized (this) {
                    if (!alive || epoch != generation) continue;
                    current = player;
                }
                player.start();
                long deadline = System.currentTimeMillis() + 3000;
                synchronized (this) {
                    while (alive && epoch == generation && inFlight && System.currentTimeMillis() < deadline) wait(100);
                    if (alive && epoch == generation && inFlight) fail("Audio playback timed out");
                }
            } catch (Exception error) {
                synchronized (this) {
                    if (alive && epoch == generation && inFlight) fail("Audio unavailable: " + error.toString());
                }
            } finally {
                if (player != null) player.close();
                synchronized (this) { if (current == player) current = null; }
            }
        }
    }

    private void fail(String message) {
        failure = intervalFailure = message;
        failed++;
        inFlight = false;
        clearQueue();
        notifyAll();
    }

    // Called with the audio monitor held, before waking the producer.
    private void clearQueue() {
        discarded += size;
        head = 0;
        size = 0;
        queue[0] = null;
        queue[1] = null;
    }
}
