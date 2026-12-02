package berryboy.build.phone;

import static org.assertj.core.api.Assertions.assertThat;

import berryboy.mobile.audio.PcmWave;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import javax.tools.ToolProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

@Tag("build")
class PhoneAudioFailureTest {
    @TempDir Path compiled;

    @BeforeEach
    void compileAdapter() throws Exception {
        var root = Path.of(System.getProperty("berryboy.projectRoot", ".")).toAbsolutePath();
        var args = new ArrayList<>(List.of("--release", "21", "-cp", root.resolve("target/classes").toString(),
                "-d", compiled.toString(), root.resolve("platform/midp/berryboy/phone/PhoneAudio.java").toString()));
        try (var sources = Files.walk(root.resolve("src/test/fixtures/mmapi"))) {
            sources.filter(p -> p.toString().endsWith(".java")).forEach(p -> args.add(p.toString()));
        }
        assertThat(ToolProvider.getSystemJavaCompiler().run(null, null, null, args.toArray(String[]::new))).isZero();
    }

    @Test
    void playerErrorDiscardsQueuedPacketsAndResetCanPlayNewAudio() throws Exception {
        try (var audio = new AudioAdapter(compiled)) {
            audio.append(1);
            var first = audio.nextPlayer();
            audio.append(1);
            playerEvent(first, "fail");
            awaitClosed(first);
            assertThat(audio.failure()).isEqualTo("Audio: injected player error");
            assertThat(audio.started.poll(250, TimeUnit.MILLISECONDS)).as("queued packet after terminal error").isNull();

            audio.call("reset");
            assertThat(audio.failure()).isNull();
            assertThat(audio.summary().lines()).contains("MMAPI packets queued: 2", "MMAPI packets finished: 0",
                    "MMAPI packets cleared: 1", "MMAPI packets failed: 1", "Last MMAPI error: Audio: injected player error");
            audio.call("beginInterval");
            audio.append(1);
            var recovered = audio.nextPlayer();
            assertThat(recovered).isNotSameAs(first);
            playerEvent(first, "fail");
            assertThat(audio.failure()).as("late callback from the previous player").isNull();
            playerEvent(recovered, "finish");
            awaitClosed(recovered);
            assertThat(audio.summary()).contains("MMAPI packets finished: 1", "MMAPI packets failed: 0")
                    .doesNotContain("Last MMAPI error");
        }
    }

    @Test
    void reportsWhenStartingThePlayerFails() throws Exception {
        try (var audio = new AudioAdapter(compiled)) {
            audio.manager.getField("failOnStart").setBoolean(null, true);
            audio.append(1);
            awaitClosed(audio.nextPlayer());
            audio.call("reset");
            assertThat(audio.summary()).contains("MMAPI packets queued: 1", "MMAPI packets failed: 1",
                    "MMAPI packets finished: 0", "injected start failure");
        }
    }

    @Test
    void reportsWhenThePlayerNeverDeliversATerminalEvent() throws Exception {
        try (var audio = new AudioAdapter(compiled)) {
            audio.append(1);
            awaitClosed(audio.nextPlayer());
            audio.call("reset");
            assertThat(audio.summary()).contains("MMAPI packets queued: 1", "MMAPI packets failed: 1",
                    "MMAPI packets finished: 0", "Last MMAPI error: Audio playback timed out");
        }
    }

    @Test
    void accountsForProducerWaitAndPendingPacketsClearedOnPause() throws Exception {
        try (var producer = Executors.newSingleThreadExecutor(); var audio = new AudioAdapter(compiled)) {
            audio.append(1);
            var first = audio.nextPlayer();
            audio.append(2);
            var blocked = producer.submit(() -> { audio.append(1); return null; });
            var deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
            while (!audio.summary().contains("Waits for MMAPI queue: 1") && System.nanoTime() < deadline) Thread.sleep(5);
            assertThat(audio.summary()).contains("Waits for MMAPI queue: 1", "Peak MMAPI queue: 2 / 2");
            assertThat(blocked.isDone()).isFalse();
            Thread.sleep(20); // Hold the queue full across a wall-clock tick.
            playerEvent(first, "finish");
            var second = audio.nextPlayer();
            blocked.get(2, TimeUnit.SECONDS);
            audio.call("reset");
            awaitClosed(second);
            assertThat(audio.summary()).contains("MMAPI packets queued: 4", "MMAPI packets finished: 1",
                    "MMAPI packets cleared: 3", "MMAPI packets failed: 0")
                    .containsPattern("Waits for MMAPI queue: 1 \\([1-9][0-9]* ms\\)");
            audio.call("beginInterval");
            assertThat(audio.summary()).contains("MMAPI packets queued: 0", "Peak MMAPI queue: 0 / 2",
                    "Waits for MMAPI queue: 0 (0 ms)");
        }
    }

    private static void playerEvent(Object player, String event) throws Exception {
        player.getClass().getMethod(event).invoke(player);
    }

    private static void awaitClosed(Object player) throws Exception {
        assertThat(player.getClass().getMethod("awaitClose").invoke(player)).isEqualTo(true);
    }

    private static final class AudioAdapter implements AutoCloseable {
        private final URLClassLoader loader;
        private final Object audio;
        private final Class<?> manager;
        private final BlockingQueue<?> started;

        AudioAdapter(Path compiled) throws Exception {
            loader = new URLClassLoader(new URL[]{compiled.toUri().toURL()}, getClass().getClassLoader());
            manager = loader.loadClass("javax.microedition.media.Manager");
            started = (BlockingQueue<?>) manager.getField("started").get(null);
            var constructor = loader.loadClass("berryboy.phone.PhoneAudio").getDeclaredConstructor();
            constructor.setAccessible(true);
            audio = constructor.newInstance();
        }

        void append(int packets) throws Exception {
            int frames = packets * PcmWave.MAX_FRAMES;
            invoke("append", new Class<?>[]{short[].class, int.class}, new short[frames * 2], frames);
        }

        Object nextPlayer() throws InterruptedException {
            var player = started.poll(2, TimeUnit.SECONDS);
            assertThat(player).as("MMAPI player reached start").isNotNull();
            return player;
        }

        String summary() throws Exception { return (String) call("summary"); }
        String failure() throws Exception { return (String) call("failure"); }
        Object call(String name) throws Exception { return invoke(name, new Class<?>[0]); }

        private Object invoke(String name, Class<?>[] args, Object... values) throws Exception {
            var method = audio.getClass().getDeclaredMethod(name, args);
            method.setAccessible(true);
            return method.invoke(audio, values);
        }

        public void close() throws Exception {
            try { call("close"); } finally { loader.close(); }
        }
    }
}
