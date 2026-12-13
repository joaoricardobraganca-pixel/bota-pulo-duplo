package io.github.puloduplo.client.mp3;

import java.util.List;
import java.util.function.Supplier;

/** Uma tela do MP3: uma lista, o Cover Flow ou a música que está tocando. */
final class MenuPage {
    enum Kind { LIST, COVER_FLOW, NOW_PLAYING }

    /**
     * @param label  texto atual da linha; é um Supplier porque alguns mudam, como o modo aleatório
     * @param cover  música que fornece a capa no Cover Flow; null nas listas
     * @param opens  se a linha leva a outra tela e mostra a seta
     */
    record Row(Supplier<String> label, Track cover, boolean opens, Runnable action) {
    }

    static final int VISIBLE_ROWS = 9;

    final Kind kind;
    final String title;
    private final Supplier<List<Row>> source;
    private List<Row> rows;
    private int selected;
    private int scroll;

    MenuPage(Kind kind, String title, Supplier<List<Row>> source) {
        this.kind = kind;
        this.title = title;
        this.source = source;
        this.rows = source.get();
    }

    /** Refaz as linhas, por exemplo quando a pasta Music termina de ser lida, sem perder a seleção. */
    void refresh() {
        String label = selected < rows.size() ? rows.get(selected).label().get() : null;
        rows = source.get();
        int row = selected;
        for (int i = 0; i < rows.size(); i++) {
            if (rows.get(i).label().get().equals(label)) {
                row = i;
                break;
            }
        }
        select(row);
    }

    List<Row> rows() {
        return rows;
    }

    int selected() {
        return selected;
    }

    int scroll() {
        return scroll;
    }

    void select(int row) {
        selected = Math.max(0, Math.min(rows.size() - 1, row));
        scroll = Math.max(selected - VISIBLE_ROWS + 1, Math.min(selected, scroll));
        scroll = Math.max(0, Math.min(scroll, rows.size() - VISIBLE_ROWS));
    }

    void activate() {
        if (selected < rows.size()) {
            rows.get(selected).action().run();
        }
    }
}
