package io.github.puloduplo.client.mp3;

import java.nio.file.Path;

/** Uma música da pasta Music. Textos desconhecidos ficam vazios; a duração desconhecida é 0. */
public record Track(Path path, String title, String artist, String album, String genre, String composer,
                    int number, double seconds) {
    /** Faixas do mesmo álbum compartilham a capa. */
    public String coverKey() {
        return album.isEmpty() ? path.toString() : artist + "\n" + album;
    }
}
