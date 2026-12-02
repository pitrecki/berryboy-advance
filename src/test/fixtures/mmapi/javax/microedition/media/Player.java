package javax.microedition.media;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** Host double that sends a terminal event only when requested by the test. */
public final class Player {
    private final CountDownLatch closed = new CountDownLatch(1);
    private PlayerListener listener;

    public void addPlayerListener(PlayerListener value) { listener = value; }
    public void start() {
        Manager.started.add(this);
        if (Manager.failOnStart) throw new IllegalStateException("injected start failure");
    }
    public void close() { closed.countDown(); }
    public boolean awaitClose() throws InterruptedException { return closed.await(5, TimeUnit.SECONDS); }
    public void fail() { listener.playerUpdate(this, PlayerListener.ERROR, "injected player error"); }
    public void finish() { listener.playerUpdate(this, PlayerListener.END_OF_MEDIA, null); }
}
