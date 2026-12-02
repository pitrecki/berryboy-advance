package berryboy.mobile.playback;

/** Counts one continuous interval on the emulation owner. Only the formatted report leaves it. */
public final class PlaybackStats {
    private long started;
    private long paintOrigin;
    private int speed;
    private int frameSkip;
    private long frames;
    private long submitted;
    private long pcmFrames;
    private long elapsed;
    private long lateFrames;
    private long worstLateness;

    public void begin(long now, long painted, int speed, int frameSkip) {
        clear();
        started = now;
        paintOrigin = painted;
        this.speed = speed;
        this.frameSkip = frameSkip;
    }

    public void clear() {
        frames = submitted = pcmFrames = elapsed = lateFrames = worstLateness = 0;
    }

    public boolean hasFrames() { return frames != 0; }

    /** The frame finished and its PCM was drained; ready is sampled before any pacing wait. */
    public void frame(int samples, boolean offered, long ready, long deadline) {
        frames++;
        if (offered) submitted++;
        pcmFrames += samples;
        long sinceStart = ready - started;
        if (sinceStart > elapsed) elapsed = sinceStart;
        long lateness = ready - deadline;
        if (lateness > 0) {
            lateFrames++;
            if (lateness > worstLateness) worstLateness = lateness;
        }
    }

    public String summary(long painted) {
        if (frames == 0) return "Play the game to collect a report.";
        return "Last play interval (" + elapsed + " ms)\n"
                + "Speed: " + speed + "x\n"
                + "Frame skip: " + (frameSkip == 0 ? "Off" : "1 in " + (frameSkip + 1)) + "\n"
                + "Guest frames: " + frames + "\n"
                + "Presentation requests: " + submitted + "\n"
                + "Skipped by display settings: " + (frames - submitted) + "\n"
                + "Drawn frames: " + (painted - paintOrigin) + "\n"
                + "Late frames: " + lateFrames + "\n"
                + "Worst lateness: " + worstLateness + " ms\n"
                + "Guest PCM frames drained: " + pcmFrames;
    }
}
