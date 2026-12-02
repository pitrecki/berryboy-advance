package javax.microedition.media;

import java.io.InputStream;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;

/** Creates controlled players for the real phone audio adapter on the host. */
public final class Manager {
    public static final BlockingQueue<Player> started = new LinkedBlockingQueue<>();
    public static volatile boolean failOnStart;

    public static Player createPlayer(InputStream bytes, String type) { return new Player(); }
}
