package io.github.puloduplo.client.mp3;

import com.mojang.blaze3d.audio.OggAudioStream;
import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.UnsupportedAudioFileException;
import javazoom.jl.decoder.Bitstream;
import javazoom.jl.decoder.BitstreamException;
import javazoom.jl.decoder.Decoder;
import javazoom.jl.decoder.Header;
import javazoom.jl.decoder.SampleBuffer;

/** Converte um arquivo de música em áudio PCM de 16 bits (little-endian), um pedaço por vez. */
abstract class PcmSource {
    /** No MP3, só é conhecido depois do primeiro {@link #read()}. */
    protected AudioFormat format;
    protected double position;

    static PcmSource open(Path path) throws IOException {
        return switch (TagReader.extension(path)) {
            case "mp3" -> new Mp3(path);
            case "ogg" -> new Ogg(path);
            default -> new Wav(path);
        };
    }

    AudioFormat format() {
        return format;
    }

    double position() {
        return position;
    }

    /** Próximo pedaço de áudio, ou null no fim da música. */
    final byte[] read() throws IOException {
        byte[] chunk = readChunk();
        if (chunk != null) {
            position += chunk.length / (double) format.getFrameSize() / format.getSampleRate();
        }
        return chunk;
    }

    /** Avança até o instante pedido. */
    void skipTo(double seconds) throws IOException {
        while (position < seconds && read() != null) {
            // só descarta o áudio
        }
    }

    protected abstract byte[] readChunk() throws IOException;

    abstract void close() throws IOException;

    private static AudioFormat pcm16(float rate, int channels) {
        return new AudioFormat(rate, 16, channels, true, false);
    }

    static final class Mp3 extends PcmSource {
        private static final int MAX_BAD_FRAMES = 100;

        private final Bitstream stream;
        private final Decoder decoder = new Decoder();
        private int badFrames;

        Mp3(Path path) throws IOException {
            this.stream = openStream(path);
        }

        private static Bitstream openStream(Path path) throws IOException {
            long tagSize = Math.min(TagReader.id3v2Size(path), Files.size(path));
            InputStream in = new BufferedInputStream(Files.newInputStream(path), 65536);
            in.skipNBytes(tagSize);
            return new Bitstream(in);
        }

        static double seconds(Path path) throws IOException {
            long audioBytes = Files.size(path) - TagReader.id3v2Size(path);
            Bitstream stream = openStream(path);
            try {
                Header header = stream.readFrame();
                if (header == null) {
                    return 0;
                }
                int frames = declaredFrames(path);
                if (frames > 0) {
                    int samplesPerFrame = header.version() == Header.MPEG1 ? 1152 : 576;
                    return frames * (double) samplesPerFrame / header.frequency();
                }
                return header.total_ms((int) Math.min(audioBytes, Integer.MAX_VALUE)) / 1000.0D;
            } catch (BitstreamException e) {
                return 0;
            } finally {
                closeQuietly(stream);
            }
        }

        /**
         * Total de quadros que os codificadores gravam no primeiro quadro (blocos Xing, Info ou VBRI), ou 0.
         * O JLayer erra a duração de arquivos com taxa variável, por isso a leitura é feita aqui.
         */
        private static int declaredFrames(Path path) throws IOException {
            byte[] start;
            try (InputStream in = new BufferedInputStream(Files.newInputStream(path))) {
                in.skipNBytes(Math.min(TagReader.id3v2Size(path), Files.size(path)));
                start = in.readNBytes(512);
            }
            String text = new String(start, StandardCharsets.ISO_8859_1);
            ByteBuffer data = ByteBuffer.wrap(start);
            int xing = Math.max(text.indexOf("Xing"), text.indexOf("Info"));
            if (xing >= 0 && xing + 12 <= start.length && (data.getInt(xing + 4) & 1) != 0) {
                return data.getInt(xing + 8);
            }
            int vbri = text.indexOf("VBRI");
            return vbri >= 0 && vbri + 18 <= start.length ? data.getInt(vbri + 14) : 0;
        }

        @Override
        protected byte[] readChunk() throws IOException {
            while (true) {
                try {
                    Header header = stream.readFrame();
                    if (header == null) {
                        return null;
                    }
                    SampleBuffer samples = (SampleBuffer) decoder.decodeFrame(header, stream);
                    stream.closeFrame();
                    if (format == null) {
                        format = pcm16(samples.getSampleFrequency(), samples.getChannelCount());
                    }
                    short[] buffer = samples.getBuffer();
                    byte[] chunk = new byte[samples.getBufferLength() * 2];
                    for (int i = 0; i < chunk.length / 2; i++) {
                        chunk[i * 2] = (byte) buffer[i];
                        chunk[i * 2 + 1] = (byte) (buffer[i] >> 8);
                    }
                    return chunk;
                } catch (Exception e) {
                    // Um trecho danificado não deve interromper a música inteira.
                    stream.closeFrame();
                    if (++badFrames > MAX_BAD_FRAMES) {
                        throw new IOException("MP3 danificado", e);
                    }
                }
            }
        }

        /** Pular quadros sem decodificar é bem mais rápido do que decodificar e descartar. */
        @Override
        void skipTo(double seconds) throws IOException {
            try {
                while (position < seconds) {
                    Header header = stream.readFrame();
                    if (header == null) {
                        return;
                    }
                    position += header.ms_per_frame() / 1000.0D;
                    stream.closeFrame();
                }
            } catch (BitstreamException e) {
                throw new IOException(e);
            }
        }

        @Override
        void close() {
            closeQuietly(stream);
        }

        private static void closeQuietly(Bitstream stream) {
            try {
                stream.close();
            } catch (BitstreamException ignored) {
                // nada a fazer ao fechar
            }
        }
    }

    static final class Ogg extends PcmSource {
        private final OggAudioStream stream;

        Ogg(Path path) throws IOException {
            this.stream = new OggAudioStream(Files.newInputStream(path));
            this.format = this.stream.getFormat();
        }

        @Override
        protected byte[] readChunk() throws IOException {
            ByteBuffer buffer = stream.read(8192);
            if (buffer == null || !buffer.hasRemaining()) {
                return null;
            }
            byte[] chunk = new byte[buffer.remaining()];
            buffer.get(chunk);
            return chunk;
        }

        @Override
        void close() throws IOException {
            stream.close();
        }
    }

    static final class Wav extends PcmSource {
        private final AudioInputStream stream;

        Wav(Path path) throws IOException {
            AudioInputStream original = openFile(path);
            AudioFormat from = original.getFormat();
            this.format = pcm16(from.getSampleRate(), from.getChannels());
            this.stream = from.matches(this.format)
                    ? original : AudioSystem.getAudioInputStream(this.format, original);
        }

        private static AudioInputStream openFile(Path path) throws IOException {
            try {
                return AudioSystem.getAudioInputStream(path.toFile());
            } catch (UnsupportedAudioFileException e) {
                throw new IOException(e);
            }
        }

        static double seconds(Path path) throws IOException {
            try (AudioInputStream in = openFile(path)) {
                return Math.max(0, in.getFrameLength() / (double) in.getFormat().getFrameRate());
            }
        }

        @Override
        protected byte[] readChunk() throws IOException {
            byte[] chunk = stream.readNBytes(format.getFrameSize() * 2048);
            return chunk.length == 0 ? null : chunk;
        }

        @Override
        void close() throws IOException {
            stream.close();
        }
    }
}
