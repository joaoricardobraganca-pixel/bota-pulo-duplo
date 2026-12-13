package io.github.puloduplo.client.mp3;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;

/** Estado do tocador: fila, música atual, volume e modos. Use somente na thread do cliente. */
public final class Mp3Player {
    enum Repeat { OFF, ALL, ONE }

    private static final double RESTART_AFTER_SECONDS = 3.0D;

    private static List<Track> original = List.of();
    private static List<Track> queue = List.of();
    private static int index;
    private static Playback playback; // null quando não há música
    private static int volume = 70;
    private static boolean shuffle;
    private static Repeat repeat = Repeat.ALL;
    private static int failuresInARow;

    private Mp3Player() {
    }

    /** A música atual, tocando ou pausada; null se não houver. */
    static Track current() {
        return playback == null ? null : queue.get(index);
    }

    static boolean isPlaying() {
        return playback != null && !playback.isPaused();
    }

    static double position() {
        return playback == null ? 0 : playback.position();
    }

    static int queueIndex() {
        return index;
    }

    static int queueSize() {
        return queue.size();
    }

    static int volume() {
        return volume;
    }

    static boolean shuffle() {
        return shuffle;
    }

    static Repeat repeat() {
        return repeat;
    }

    /** Toca uma lista a partir de uma faixa. Se a faixa já for a atual, ela continua de onde está. */
    static void play(List<Track> tracks, int start) {
        Track chosen = tracks.get(start);
        boolean alreadyPlaying = chosen.equals(current());
        original = List.copyOf(tracks);
        arrangeQueue(chosen, start);
        if (alreadyPlaying) {
            playback.setPaused(false);
        } else {
            failuresInARow = 0;
            startCurrent();
        }
    }

    private static void arrangeQueue(Track first, int indexInOriginal) {
        if (shuffle) {
            List<Track> shuffled = new ArrayList<>(original);
            shuffled.remove(first);
            Collections.shuffle(shuffled);
            shuffled.add(0, first);
            queue = shuffled;
            index = 0;
        } else {
            queue = original;
            index = indexInOriginal;
        }
    }

    private static void startCurrent() {
        if (playback != null) {
            playback.end();
        }
        // A música de fundo do próprio jogo não deve tocar junto.
        Minecraft.getInstance().getMusicManager().stopPlaying();
        playback = new Playback(queue.get(index).path(), gain());
        playback.start();
    }

    static void stop() {
        if (playback != null) {
            playback.end();
            playback = null;
        }
        queue = List.of();
        original = List.of();
        index = 0;
    }

    static void togglePause() {
        if (playback != null) {
            playback.setPaused(!playback.isPaused());
        }
    }

    static void next() {
        if (playback != null) {
            failuresInARow = 0;
            index = (index + 1) % queue.size();
            startCurrent();
        }
    }

    static void previous() {
        if (playback == null) {
            return;
        }
        if (playback.position() > RESTART_AFTER_SECONDS) {
            playback.seek(0);
            return;
        }
        failuresInARow = 0;
        index = (index + queue.size() - 1) % queue.size();
        startCurrent();
    }

    static void seek(double seconds) {
        if (playback != null) {
            playback.seek(seconds);
        }
    }

    static void changeVolume(int change) {
        volume = Math.max(0, Math.min(100, volume + change));
        if (playback != null) {
            playback.setGain(gain());
        }
    }

    static void toggleShuffle() {
        shuffle = !shuffle;
        Track track = current();
        if (track != null) {
            arrangeQueue(track, original.indexOf(track));
        }
    }

    static void cycleRepeat() {
        repeat = Repeat.values()[(repeat.ordinal() + 1) % Repeat.values().length];
    }

    private static float gain() {
        float level = volume / 100.0F;
        float master = Minecraft.getInstance().options.getSoundSourceVolume(SoundSource.MASTER);
        return level * level * master; // a curva deixa o controle mais natural para o ouvido
    }

    /** Chamado a cada tick: acompanha o volume geral do jogo e passa para a próxima música. */
    static void tick() {
        if (playback == null) {
            return;
        }
        playback.setGain(gain());
        if (!playback.hasFinished()) {
            return;
        }
        if (playback.hasFailed()) {
            showFailure(queue.get(index));
            failuresInARow++;
            if (failuresInARow >= queue.size()) {
                stop(); // nenhuma música da fila funciona
                return;
            }
        } else {
            failuresInARow = 0;
            if (repeat == Repeat.ONE) {
                startCurrent();
                return;
            }
        }
        if (index + 1 < queue.size()) {
            index++;
            startCurrent();
        } else if (repeat == Repeat.OFF) {
            stop();
        } else {
            index = 0;
            startCurrent();
        }
    }

    private static void showFailure(Track track) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player != null) {
            minecraft.player.displayClientMessage(
                    Component.translatable("mp3.pulo_duplo.cannot_play", track.title()), true);
        }
    }
}
