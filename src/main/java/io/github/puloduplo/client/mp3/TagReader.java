package io.github.puloduplo.client.mp3;

import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** Lê título, artista, capa etc. de dentro dos arquivos de música (ID3 e comentários Vorbis). */
final class TagReader {
    static final String TITLE = "title";
    static final String ARTIST = "artist";
    static final String ALBUM = "album";
    static final String GENRE = "genre";
    static final String COMPOSER = "composer";
    static final String NUMBER = "tracknumber";

    private static final int MAX_TAG_BYTES = 32 * 1024 * 1024;
    private static final int OGG_HEADER_BYTES = 512 * 1024;

    private static final Map<String, String> ID3_FRAMES = Map.ofEntries(
            Map.entry("TIT2", TITLE), Map.entry("TT2", TITLE),
            Map.entry("TPE1", ARTIST), Map.entry("TP1", ARTIST),
            Map.entry("TALB", ALBUM), Map.entry("TAL", ALBUM),
            Map.entry("TCON", GENRE), Map.entry("TCO", GENRE),
            Map.entry("TCOM", COMPOSER), Map.entry("TCM", COMPOSER),
            Map.entry("TRCK", NUMBER), Map.entry("TRK", NUMBER));

    private static final String[] ID3_GENRES = ("Blues,Classic Rock,Country,Dance,Disco,Funk,Grunge,Hip-Hop,Jazz,"
            + "Metal,New Age,Oldies,Other,Pop,R&B,Rap,Reggae,Rock,Techno,Industrial,Alternative,Ska,Death Metal,"
            + "Pranks,Soundtrack,Euro-Techno,Ambient,Trip-Hop,Vocal,Jazz+Funk,Fusion,Trance,Classical,Instrumental,"
            + "Acid,House,Game,Sound Clip,Gospel,Noise,Alternative Rock,Bass,Soul,Punk,Space,Meditative,"
            + "Instrumental Pop,Instrumental Rock,Ethnic,Gothic,Darkwave,Techno-Industrial,Electronic,Pop-Folk,"
            + "Eurodance,Dream,Southern Rock,Comedy,Cult,Gangsta,Top 40,Christian Rap,Pop/Funk,Jungle,"
            + "Native American,Cabaret,New Wave,Psychedelic,Rave,Showtunes,Trailer,Lo-Fi,Tribal,Acid Punk,Acid Jazz,"
            + "Polka,Retro,Musical,Rock & Roll,Hard Rock").split(",");

    private interface FrameVisitor {
        void visit(String id, byte[] data);
    }

    private TagReader() {
    }

    static String extension(Path path) {
        String name = path.getFileName().toString();
        return name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
    }

    static Map<String, String> readTags(Path path) throws IOException {
        Map<String, String> tags = new HashMap<>();
        if (extension(path).equals("mp3")) {
            readId3v2(path, tags);
            readId3v1(path, tags);
        } else if (extension(path).equals("ogg")) {
            readVorbisComments(path, tags);
        }
        return tags;
    }

    // ---- ID3 (MP3)

    /** Tamanho do bloco ID3v2 no início do arquivo, ou 0 se não houver. */
    static long id3v2Size(Path path) throws IOException {
        try (RandomAccessFile file = new RandomAccessFile(path.toFile(), "r")) {
            if (file.length() < 10) {
                return 0;
            }
            byte[] header = new byte[10];
            file.readFully(header);
            return isId3v2(header) ? 10L + syncSafe(header, 6) : 0;
        }
    }

    private static boolean isId3v2(byte[] header) {
        return header[0] == 'I' && header[1] == 'D' && header[2] == '3';
    }

    private static int syncSafe(byte[] b, int at) {
        return (b[at] & 0x7F) << 21 | (b[at + 1] & 0x7F) << 14 | (b[at + 2] & 0x7F) << 7 | (b[at + 3] & 0x7F);
    }

    private static int bigEndian(byte[] b, int at, int length) {
        int value = 0;
        for (int i = 0; i < length; i++) {
            value = value << 8 | (b[at + i] & 0xFF);
        }
        return value;
    }

    private static void visitId3v2(Path path, FrameVisitor visitor) throws IOException {
        byte[] header = new byte[10];
        byte[] body;
        try (RandomAccessFile file = new RandomAccessFile(path.toFile(), "r")) {
            if (file.length() < 10) {
                return;
            }
            file.readFully(header);
            long size = Math.min(syncSafe(header, 6), file.length() - 10);
            if (!isId3v2(header) || size <= 0 || size > MAX_TAG_BYTES) {
                return;
            }
            body = new byte[(int) size];
            file.readFully(body);
        }
        int version = header[3];
        if ((header[5] & 0x80) != 0 && version < 4) {
            body = removeUnsynchronisation(body);
        }
        int at = 0;
        if ((header[5] & 0x40) != 0 && version >= 3 && body.length >= 4) { // cabeçalho estendido
            at = version == 4 ? syncSafe(body, 0) : 4 + bigEndian(body, 0, 4);
        }
        int idLength = version == 2 ? 3 : 4;
        int headerLength = version == 2 ? 6 : 10;
        while (at >= 0 && at <= body.length - headerLength && body[at] != 0) {
            String id = new String(body, at, idLength, StandardCharsets.ISO_8859_1);
            int size;
            if (version == 2) {
                size = bigEndian(body, at + 3, 3);
            } else {
                size = version == 4 ? syncSafe(body, at + 4) : bigEndian(body, at + 4, 4);
            }
            int start = at + headerLength;
            if (size < 0 || size > body.length - start) {
                return;
            }
            byte[] data = Arrays.copyOfRange(body, start, start + size);
            if (version == 4) {
                int flags = body[at + 9];
                if ((flags & 0x01) != 0 && data.length >= 4) { // indicador de tamanho antes dos dados
                    data = Arrays.copyOfRange(data, 4, data.length);
                }
                if ((flags & 0x02) != 0) {
                    data = removeUnsynchronisation(data);
                }
            }
            visitor.visit(id, data);
            at = start + size;
        }
    }

    private static byte[] removeUnsynchronisation(byte[] in) {
        byte[] out = new byte[in.length];
        int length = 0;
        for (int i = 0; i < in.length; i++) {
            out[length++] = in[i];
            if (in[i] == (byte) 0xFF && i + 1 < in.length && in[i + 1] == 0) {
                i++;
            }
        }
        return Arrays.copyOf(out, length);
    }

    private static void readId3v2(Path path, Map<String, String> tags) throws IOException {
        visitId3v2(path, (id, data) -> {
            String key = ID3_FRAMES.get(id);
            if (key != null && data.length > 1) {
                String text = new String(data, 1, data.length - 1, id3Charset(data[0]));
                int end = text.indexOf('\0'); // só o primeiro valor, quando há vários
                put(tags, key, end >= 0 ? text.substring(0, end) : text);
            }
        });
    }

    private static Charset id3Charset(int encoding) {
        return switch (encoding) {
            case 1 -> StandardCharsets.UTF_16;
            case 2 -> StandardCharsets.UTF_16BE;
            case 3 -> StandardCharsets.UTF_8;
            default -> StandardCharsets.ISO_8859_1;
        };
    }

    private static void put(Map<String, String> tags, String key, String value) {
        String text = value.trim();
        if (key.equals(GENRE)) {
            text = genreName(text);
        }
        if (!text.isEmpty()) {
            tags.putIfAbsent(key, text);
        }
    }

    /** Alguns arquivos guardam o gênero como número: "17" ou "(17)". */
    private static String genreName(String text) {
        String digits = text.replaceFirst("^\\((\\d+)\\).*$", "$1");
        if (digits.matches("\\d{1,3}")) {
            int index = Integer.parseInt(digits);
            return index < ID3_GENRES.length ? ID3_GENRES[index] : "";
        }
        return text;
    }

    private static void readId3v1(Path path, Map<String, String> tags) throws IOException {
        byte[] tag = new byte[128];
        try (RandomAccessFile file = new RandomAccessFile(path.toFile(), "r")) {
            if (file.length() < 128) {
                return;
            }
            file.seek(file.length() - 128);
            file.readFully(tag);
        }
        if (tag[0] != 'T' || tag[1] != 'A' || tag[2] != 'G') {
            return;
        }
        put(tags, TITLE, id3v1Text(tag, 3));
        put(tags, ARTIST, id3v1Text(tag, 33));
        put(tags, ALBUM, id3v1Text(tag, 63));
        put(tags, GENRE, Integer.toString(tag[127] & 0xFF));
        if (tag[125] == 0 && tag[126] != 0) {
            put(tags, NUMBER, Integer.toString(tag[126] & 0xFF));
        }
    }

    private static String id3v1Text(byte[] tag, int from) {
        int to = from;
        while (to < from + 30 && tag[to] != 0) {
            to++;
        }
        return new String(tag, from, to - from, StandardCharsets.ISO_8859_1);
    }

    // ---- Ogg Vorbis

    private static void readVorbisComments(Path path, Map<String, String> tags) throws IOException {
        byte[] raw;
        try (InputStream in = Files.newInputStream(path)) {
            raw = in.readNBytes(OGG_HEADER_BYTES);
        }
        // Junta o conteúdo das páginas Ogg, porque os comentários podem ocupar mais de uma.
        byte[] data = new byte[raw.length];
        int length = 0;
        int at = 0;
        while (at + 27 <= raw.length && raw[at] == 'O' && raw[at + 1] == 'g' && raw[at + 2] == 'g') {
            int segments = raw[at + 26] & 0xFF;
            int start = at + 27 + segments;
            if (start > raw.length) {
                break;
            }
            int size = 0;
            for (int i = 0; i < segments; i++) {
                size += raw[at + 27 + i] & 0xFF;
            }
            size = Math.min(size, raw.length - start);
            System.arraycopy(raw, start, data, length, size);
            length += size;
            at = start + size;
        }
        int marker = new String(data, 0, length, StandardCharsets.ISO_8859_1).indexOf((char) 3 + "vorbis");
        int pos = marker + 7;
        if (marker < 0 || pos + 4 > length) {
            return;
        }
        int vendor = littleEndian(data, pos);
        if (vendor < 0 || vendor > length - pos - 8) {
            return;
        }
        pos += 4 + vendor;
        int count = littleEndian(data, pos);
        pos += 4;
        for (int i = 0; i < count && pos + 4 <= length; i++) {
            int size = littleEndian(data, pos);
            pos += 4;
            if (size < 0 || size > length - pos) {
                return;
            }
            String comment = new String(data, pos, size, StandardCharsets.UTF_8);
            int equals = comment.indexOf('=');
            if (equals > 0) {
                String key = comment.substring(0, equals).toLowerCase(Locale.ROOT);
                if (ID3_FRAMES.containsValue(key)) {
                    put(tags, key, comment.substring(equals + 1));
                }
            }
            pos += size;
        }
    }

    private static int littleEndian(byte[] b, int at) {
        return (b[at] & 0xFF) | (b[at + 1] & 0xFF) << 8 | (b[at + 2] & 0xFF) << 16 | (b[at + 3] & 0xFF) << 24;
    }

    /** Duração: posição da última página do arquivo dividida pela taxa de amostragem. */
    static double oggSeconds(Path path) throws IOException {
        try (RandomAccessFile file = new RandomAccessFile(path.toFile(), "r")) {
            byte[] head = new byte[(int) Math.min(256, file.length())];
            file.readFully(head);
            int id = new String(head, StandardCharsets.ISO_8859_1).indexOf((char) 1 + "vorbis");
            if (id < 0 || id + 16 > head.length) {
                return 0;
            }
            int rate = littleEndian(head, id + 12);
            byte[] tail = new byte[(int) Math.min(65536, file.length())];
            file.seek(file.length() - tail.length);
            file.readFully(tail);
            int page = new String(tail, StandardCharsets.ISO_8859_1).lastIndexOf("OggS");
            if (page < 0 || page + 14 > tail.length || rate <= 0) {
                return 0;
            }
            long samples = (littleEndian(tail, page + 6) & 0xFFFFFFFFL) | (long) littleEndian(tail, page + 10) << 32;
            return Math.max(0, samples / (double) rate);
        }
    }

    // ---- Capa

    /** Imagem dentro do MP3 ou um cover/folder.jpg ao lado da música; null se não houver. */
    static byte[] readCover(Path path) throws IOException {
        byte[][] found = new byte[1][];
        if (extension(path).equals("mp3")) {
            visitId3v2(path, (id, data) -> {
                if (found[0] == null && (id.equals("APIC") || id.equals("PIC")) && data.length > 6) {
                    found[0] = pictureBytes(data, id.equals("PIC"));
                }
            });
        }
        if (found[0] == null) {
            for (String name : new String[] {"cover.jpg", "cover.png", "folder.jpg", "folder.png"}) {
                Path image = path.resolveSibling(name);
                if (Files.isRegularFile(image)) {
                    return Files.readAllBytes(image);
                }
            }
        }
        return found[0];
    }

    private static byte[] pictureBytes(byte[] data, boolean oldFormat) {
        int at = oldFormat ? 4 : skipText(data, 1, false); // formato da imagem
        at++; // tipo da imagem
        at = skipText(data, at, data[0] == 1 || data[0] == 2); // descrição
        return at < data.length ? Arrays.copyOfRange(data, at, data.length) : null;
    }

    /** Posição logo depois do texto terminado em zero que começa em {@code at}. */
    private static int skipText(byte[] data, int at, boolean wide) {
        int step = wide ? 2 : 1;
        while (at + step <= data.length && (data[at] != 0 || wide && data[at + 1] != 0)) {
            at += step;
        }
        return at + step;
    }
}
