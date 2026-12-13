package io.github.puloduplo.client.mp3;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.nio.file.Path;
import java.util.Map;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class AudioFilesTest {
    private static Path audio(String name) throws Exception {
        return Path.of(AudioFilesTest.class.getResource("/audio/" + name).toURI());
    }

    @ParameterizedTest
    @CsvSource({"vbr.mp3, 6, 2", "mono.mp3, 6, 1", "teste.ogg, 6, 2", "teste24.wav, 1, 1"})
    void decodesWholeFileWithSound(String name, double seconds, int channels) throws Exception {
        PcmSource source = PcmSource.open(audio(name));
        int loudest = 0;
        byte[] chunk;
        while ((chunk = source.read()) != null) {
            for (int i = 0; i + 1 < chunk.length; i += 2) {
                loudest = Math.max(loudest, Math.abs((chunk[i] & 0xFF) | chunk[i + 1] << 8));
            }
        }
        assertEquals(channels, source.format().getChannels());
        assertEquals(seconds, source.position(), 0.2);
        assertTrue(loudest > 1000, "áudio mudo: " + loudest);
        source.close();
    }

    @ParameterizedTest
    @CsvSource({"vbr.mp3", "mono.mp3", "teste.ogg"})
    void skipsAndKeepsPlaying(String name) throws Exception {
        PcmSource source = PcmSource.open(audio(name));
        source.skipTo(3);
        assertEquals(3, source.position(), 0.2);
        while (source.read() != null) {
            // toca até o fim
        }
        assertEquals(6, source.position(), 0.2);
        source.close();
    }

    @Test
    void readsDurations() throws Exception {
        assertEquals(6, PcmSource.Mp3.seconds(audio("vbr.mp3")), 0.3);
        assertEquals(6, PcmSource.Mp3.seconds(audio("mono.mp3")), 0.3);
        assertEquals(6, TagReader.oggSeconds(audio("teste.ogg")), 0.1);
        assertEquals(1, PcmSource.Wav.seconds(audio("teste24.wav")), 0.1);
    }

    @Test
    void readsTagsWithAccents() throws Exception {
        Map<String, String> mp3 = TagReader.readTags(audio("vbr.mp3"));
        assertEquals("Canção de Teste", mp3.get(TagReader.TITLE));
        assertEquals("João", mp3.get(TagReader.ARTIST));
        assertEquals("Álbum", mp3.get(TagReader.ALBUM));
        assertEquals("Rock", mp3.get(TagReader.GENRE));
        assertEquals("Zé", mp3.get(TagReader.COMPOSER));
        assertEquals("3/12", mp3.get(TagReader.NUMBER));
        assertEquals("Mono", TagReader.readTags(audio("mono.mp3")).get(TagReader.TITLE));

        Map<String, String> ogg = TagReader.readTags(audio("teste.ogg"));
        assertEquals("Canção Ogg", ogg.get(TagReader.TITLE));
        assertEquals("João", ogg.get(TagReader.ARTIST));
    }

    @Test
    void readsEmbeddedCover() throws Exception {
        byte[] cover = TagReader.readCover(audio("vbr.mp3"));
        assertNotNull(cover);
        assertEquals(300, ImageIO.read(new ByteArrayInputStream(cover)).getWidth());
    }
}
