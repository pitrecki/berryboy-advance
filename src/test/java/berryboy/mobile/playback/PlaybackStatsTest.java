package berryboy.mobile.playback;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("core")
class PlaybackStatsTest {
    @Test
    void reportsWorkAfterTheDeadlineSeparatelyFromPresentationAndStartsANewInterval() {
        var stats = new PlaybackStats();
        stats.begin(1000, 7, 2, 0);
        stats.frame(548, true, 1008, 1008);
        stats.frame(549, false, 1021, 1016);
        stats.frame(548, true, 1026, 1024);
        assertThat(stats.summary(8).lines()).contains(
                "Last play interval (26 ms)", "Speed: 2x", "Frame skip: Off",
                "Guest frames: 3", "Presentation requests: 2", "Skipped by display settings: 1",
                "Drawn frames: 1", "Late frames: 2", "Worst lateness: 5 ms",
                "Guest PCM frames drained: 1645");

        stats.begin(8000, 8, 1, 0);
        stats.frame(548, true, 8010, 8016);
        assertThat(stats.summary(9).lines()).contains(
                "Last play interval (10 ms)", "Speed: 1x", "Guest frames: 1",
                "Drawn frames: 1", "Late frames: 0", "Worst lateness: 0 ms");
    }
}
