package io.github.puloduplo.client.mp3;

import com.mojang.logging.LogUtils;
import java.nio.file.Path;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.SourceDataLine;
import org.slf4j.Logger;

/**
 * Toca uma única música em uma thread própria. Não usa o motor de som do jogo, que pausaria a música
 * no menu Esc e a cortaria ao trocar de dimensão.
 */
final class Playback extends Thread {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final double BUFFER_SECONDS = 0.25D;

    private final Path path;
    private volatile float gain;
    private volatile boolean paused;
    private volatile boolean stopped;
    private volatile boolean finished;
    private volatile boolean failed;
    private volatile double seekTarget = -1;
    private volatile double position;

    Playback(Path path, float gain) {
        super("Pulo Duplo MP3");
        this.path = path;
        this.gain = gain;
        this.setDaemon(true);
    }

    void setGain(float gain) {
        this.gain = gain;
    }

    boolean isPaused() {
        return paused;
    }

    synchronized void setPaused(boolean paused) {
        this.paused = paused;
        this.notifyAll();
    }

    synchronized void seek(double seconds) {
        seekTarget = Math.max(0, seconds);
        position = seekTarget;
        this.notifyAll();
    }

    synchronized void end() {
        stopped = true;
        this.notifyAll();
    }

    double position() {
        return position;
    }

    boolean hasFinished() {
        return finished;
    }

    boolean hasFailed() {
        return failed;
    }

    @Override
    public void run() {
        PcmSource source = null;
        SourceDataLine line = null;
        try {
            source = PcmSource.open(path);
            while (!stopped) {
                double target = takeSeekTarget();
                if (target >= 0) {
                    if (target < source.position()) {
                        source.close();
                        source = PcmSource.open(path);
                    }
                    source.skipTo(target);
                    if (line != null) {
                        line.flush();
                    }
                }
                if (paused) {
                    if (line != null) {
                        line.stop();
                    }
                    waitWhilePaused();
                    if (line != null && !paused) {
                        line.start();
                    }
                    continue;
                }
                byte[] chunk = source.read();
                if (chunk == null) {
                    if (line != null) {
                        line.drain();
                    }
                    break;
                }
                if (line == null) {
                    line = openLine(source.format());
                }
                applyGain(chunk, gain);
                line.write(chunk, 0, chunk.length);
                if (seekTarget < 0) {
                    position = source.position();
                }
            }
        } catch (Throwable e) {
            LOGGER.warn("Não foi possível tocar {}", path, e);
            failed = true;
        } finally {
            if (line != null) {
                line.stop();
                line.close();
            }
            if (source != null) {
                try {
                    source.close();
                } catch (Exception e) {
                    LOGGER.debug("Erro ao fechar {}", path, e);
                }
            }
            finished = true;
        }
    }

    private synchronized double takeSeekTarget() {
        double target = seekTarget;
        seekTarget = -1;
        return target;
    }

    private synchronized void waitWhilePaused() throws InterruptedException {
        while (paused && !stopped && seekTarget < 0) {
            this.wait();
        }
    }

    private static SourceDataLine openLine(AudioFormat format) throws Exception {
        SourceDataLine line = AudioSystem.getSourceDataLine(format);
        int frames = (int) (format.getSampleRate() * BUFFER_SECONDS);
        line.open(format, frames * format.getFrameSize());
        line.start();
        return line;
    }

    private static void applyGain(byte[] chunk, float gain) {
        for (int i = 0; i + 1 < chunk.length; i += 2) {
            int sample = (chunk[i] & 0xFF) | chunk[i + 1] << 8;
            int scaled = Math.round(sample * gain);
            chunk[i] = (byte) scaled;
            chunk[i + 1] = (byte) (scaled >> 8);
        }
    }
}
