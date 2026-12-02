package berryboy.build.phone;

import static org.assertj.core.api.Assertions.assertThat;

import berryboy.mobile.audio.PcmWave;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;
import javax.tools.ToolProvider;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

@Tag("build")
class PhoneAudioFailureTest {
    @TempDir Path compiled;

    @Test
    void playerErrorDiscardsQueuedPacketsAndResetCanPlayNewAudio() throws Exception {
        var root = Path.of(System.getProperty("berryboy.projectRoot", ".")).toAbsolutePath();
        var args = new ArrayList<>(List.of("--release", "21", "-cp", root.resolve("target/classes").toString(),
                "-d", compiled.toString(), root.resolve("platform/midp/berryboy/phone/PhoneAudio.java").toString()));
        try (var sources = Files.walk(root.resolve("src/test/fixtures/mmapi"))) {
            sources.filter(p -> p.toString().endsWith(".java")).forEach(p -> args.add(p.toString()));
        }
        assertThat(ToolProvider.getSystemJavaCompiler().run(null, null, null, args.toArray(String[]::new))).isZero();
        try (var loader = new URLClassLoader(new URL[]{compiled.toUri().toURL()}, getClass().getClassLoader())) {
            var type = loader.loadClass("berryboy.phone.PhoneAudio");
            var constructor = type.getDeclaredConstructor();
            constructor.setAccessible(true);
            var audio = constructor.newInstance();
            var append = method(type, "append", short[].class, int.class);
            var failure = method(type, "failure");
            var started = (BlockingQueue<?>) loader.loadClass("javax.microedition.media.Manager").getField("started").get(null);
            var packet = new short[PcmWave.MAX_FRAMES * 2];
            try {
                append.invoke(audio, packet, PcmWave.MAX_FRAMES);
                var first = started.poll(2, TimeUnit.SECONDS);
                assertThat(first).isNotNull();
                append.invoke(audio, packet, PcmWave.MAX_FRAMES);
                first.getClass().getMethod("fail").invoke(first);
                assertThat(first.getClass().getMethod("awaitClose").invoke(first)).isEqualTo(true);
                assertThat(failure.invoke(audio)).isEqualTo("Audio: injected player error");
                assertThat(started.poll(250, TimeUnit.MILLISECONDS)).as("queued packet after terminal error").isNull();

                method(type, "reset").invoke(audio);
                assertThat(failure.invoke(audio)).isNull();
                append.invoke(audio, packet, PcmWave.MAX_FRAMES);
                var recovered = started.poll(2, TimeUnit.SECONDS);
                assertThat(recovered).isNotNull().isNotSameAs(first);
                first.getClass().getMethod("fail").invoke(first);
                assertThat(failure.invoke(audio)).as("late callback from the previous player").isNull();
                recovered.getClass().getMethod("finish").invoke(recovered);
                assertThat(recovered.getClass().getMethod("awaitClose").invoke(recovered)).isEqualTo(true);
            } finally {
                method(type, "close").invoke(audio);
            }
        }
    }

    private static Method method(Class<?> type, String name, Class<?>... parameters) throws NoSuchMethodException {
        var method = type.getDeclaredMethod(name, parameters);
        method.setAccessible(true);
        return method;
    }
}
