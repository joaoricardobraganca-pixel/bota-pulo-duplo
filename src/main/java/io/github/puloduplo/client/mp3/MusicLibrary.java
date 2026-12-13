package io.github.puloduplo.client.mp3;

import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;
import java.util.stream.Stream;
import net.minecraft.Util;
import net.minecraftforge.fml.loading.FMLPaths;
import org.slf4j.Logger;

/** As músicas da pasta Music, que fica na pasta do jogo. */
public final class MusicLibrary {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Set<String> EXTENSIONS = Set.of("mp3", "ogg", "wav");
    private static final int GENIUS_SIZE = 25;
    private static final AtomicBoolean SCANNING = new AtomicBoolean();

    private record CachedTrack(long size, long modified, Track track) {
    }

    private record Snapshot(List<Track> tracks, Map<String, List<Track>> playlists) {
    }

    /** Evita reler arquivos que não mudaram. Só a leitura em segundo plano usa. */
    private static Map<Path, CachedTrack> cache = new HashMap<>();
    private static volatile Snapshot snapshot = new Snapshot(List.of(), Map.of());
    private static volatile int version;

    private MusicLibrary() {
    }

    static Path folder() {
        return FMLPaths.GAMEDIR.get().resolve("Music");
    }

    /** Muda sempre que uma leitura da pasta termina. */
    static int version() {
        return version;
    }

    static boolean isScanning() {
        return SCANNING.get();
    }

    static List<Track> tracks() {
        return snapshot.tracks();
    }

    /** Cria a pasta, se faltar, e lê as músicas em segundo plano. */
    public static void rescan() {
        if (!SCANNING.compareAndSet(false, true)) {
            return;
        }
        Util.ioPool().execute(() -> {
            try {
                Files.createDirectories(folder());
                snapshot = scan();
            } catch (Exception e) {
                LOGGER.error("Não foi possível ler a pasta {}", folder(), e);
            } finally {
                SCANNING.set(false);
                version++;
            }
        });
    }

    private static Snapshot scan() throws IOException {
        List<Path> files;
        try (Stream<Path> walk = Files.walk(folder())) {
            files = walk.filter(Files::isRegularFile).toList();
        }
        Map<Path, CachedTrack> newCache = new HashMap<>();
        List<Track> tracks = new ArrayList<>();
        for (Path file : files) {
            if (!EXTENSIONS.contains(TagReader.extension(file))) {
                continue;
            }
            try {
                long size = Files.size(file);
                long modified = Files.getLastModifiedTime(file).toMillis();
                CachedTrack cached = cache.get(file);
                if (cached == null || cached.size() != size || cached.modified() != modified) {
                    cached = new CachedTrack(size, modified, readTrack(file));
                }
                newCache.put(file, cached);
                tracks.add(cached.track());
            } catch (IOException | RuntimeException e) {
                LOGGER.warn("Não foi possível ler {}", file, e);
            }
        }
        cache = newCache;
        tracks.sort(Comparator.comparing(Track::title, String.CASE_INSENSITIVE_ORDER));
        return new Snapshot(List.copyOf(tracks), findPlaylists(files, tracks));
    }

    private static Track readTrack(Path file) throws IOException {
        Map<String, String> tags = TagReader.readTags(file);
        String name = withoutExtension(file);
        String title = tags.get(TagReader.TITLE);
        String artist = tags.getOrDefault(TagReader.ARTIST, "");
        if (title == null) {
            title = name;
            // Sem informações no arquivo, aproveita nomes como "Artista - Título".
            int dash = name.indexOf(" - ");
            if (artist.isEmpty() && dash > 0 && !name.substring(0, dash).matches("\\d+")) {
                artist = name.substring(0, dash).trim();
                title = name.substring(dash + 3).trim();
            }
        }
        return new Track(file, title, artist, tags.getOrDefault(TagReader.ALBUM, ""),
                tags.getOrDefault(TagReader.GENRE, ""), tags.getOrDefault(TagReader.COMPOSER, ""),
                trackNumber(tags.getOrDefault(TagReader.NUMBER, "")), readSeconds(file));
    }

    private static String withoutExtension(Path file) {
        String name = file.getFileName().toString();
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    /** Aceita "3" e "3/12". */
    private static int trackNumber(String text) {
        String digits = text.split("/", 2)[0].trim();
        return digits.matches("\\d{1,4}") ? Integer.parseInt(digits) : 0;
    }

    private static double readSeconds(Path file) {
        try {
            return switch (TagReader.extension(file)) {
                case "mp3" -> PcmSource.Mp3.seconds(file);
                case "ogg" -> TagReader.oggSeconds(file);
                default -> PcmSource.Wav.seconds(file);
            };
        } catch (IOException | RuntimeException e) {
            return 0;
        }
    }

    /** Cada subpasta de Music e cada arquivo .m3u vira uma playlist. */
    private static Map<String, List<Track>> findPlaylists(List<Path> files, List<Track> tracks) {
        Map<String, List<Track>> playlists = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        Map<Path, Track> byPath = new HashMap<>();
        for (Track track : tracks) {
            byPath.put(track.path().normalize(), track);
            Path parent = folder().relativize(track.path()).getParent();
            if (parent != null) {
                String name = parent.toString().replace('\\', '/');
                playlists.computeIfAbsent(name, key -> new ArrayList<>()).add(track);
            }
        }
        for (Path file : files) {
            String extension = TagReader.extension(file);
            if (extension.equals("m3u") || extension.equals("m3u8")) {
                List<Track> listed = readM3u(file, byPath);
                if (!listed.isEmpty()) {
                    playlists.put(withoutExtension(file), listed);
                }
            }
        }
        return playlists;
    }

    private static List<Track> readM3u(Path file, Map<Path, Track> byPath) {
        List<Track> listed = new ArrayList<>();
        try {
            String text = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
            for (String line : text.split("\\R")) {
                if (line.isBlank() || line.startsWith("#")) {
                    continue;
                }
                try {
                    Track track = byPath.get(file.resolveSibling(line.trim()).normalize());
                    if (track != null) {
                        listed.add(track);
                    }
                } catch (InvalidPathException ignored) {
                    // linha que não é um caminho, como um endereço de internet
                }
            }
        } catch (IOException e) {
            LOGGER.warn("Não foi possível ler a playlist {}", file, e);
        }
        return listed;
    }

    static Map<String, List<Track>> playlists() {
        return snapshot.playlists();
    }

    /** Agrupa por artista, gênero etc. O grupo "" reúne as músicas sem essa informação. */
    static Map<String, List<Track>> groupBy(Function<Track, String> field) {
        Map<String, List<Track>> groups = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (Track track : tracks()) {
            groups.computeIfAbsent(field.apply(track), key -> new ArrayList<>()).add(track);
        }
        return groups;
    }

    static Map<String, List<Track>> albums() {
        Map<String, List<Track>> albums = groupBy(Track::album);
        albums.values().forEach(album -> album.sort(Comparator.comparingInt(Track::number)));
        return albums;
    }

    static List<Track> audiobooks() {
        return tracks().stream().filter(MusicLibrary::isAudiobook).toList();
    }

    /** Pelo gênero do arquivo ou por estar em uma pasta Audiolivros/Audiobooks. */
    private static boolean isAudiobook(Track track) {
        Path parent = folder().relativize(track.path()).getParent();
        String text = (track.genre() + "/" + parent).toLowerCase(Locale.ROOT);
        return text.contains("audiobook") || text.contains("audiolivro") || text.contains("audio book");
    }

    /** Genius: começa na música escolhida e continua com as mais parecidas. */
    static List<Track> genius(Track seed) {
        Random random = new Random();
        Map<Track, Double> scores = new HashMap<>();
        for (Track track : tracks()) {
            if (!track.equals(seed)) {
                double score = random.nextDouble();
                score += same(track.artist(), seed.artist()) ? 2 : 0;
                score += same(track.genre(), seed.genre()) ? 2 : 0;
                score += same(track.composer(), seed.composer()) ? 1 : 0;
                scores.put(track, score);
            }
        }
        List<Track> similar = new ArrayList<>(scores.keySet());
        similar.sort(Comparator.comparingDouble((Track track) -> scores.get(track)).reversed());
        List<Track> result = new ArrayList<>();
        result.add(seed);
        result.addAll(similar.subList(0, Math.min(similar.size(), GENIUS_SIZE - 1)));
        return result;
    }

    private static boolean same(String a, String b) {
        return !a.isEmpty() && a.equalsIgnoreCase(b);
    }
}
