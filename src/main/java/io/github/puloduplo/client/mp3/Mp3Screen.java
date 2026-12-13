package io.github.puloduplo.client.mp3;

import com.mojang.blaze3d.systems.RenderSystem;
import io.github.puloduplo.DoubleJumpMod;
import io.github.puloduplo.client.mp3.MenuPage.Kind;
import io.github.puloduplo.client.mp3.MenuPage.Row;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.Supplier;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.glfw.GLFW;

/** O HUD do MP3. Fechá-lo não interrompe a música. */
public class Mp3Screen extends Screen {
    private enum Button { MENU, PREVIOUS, NEXT, PLAY, CENTER }

    private static final ResourceLocation BODY =
            new ResourceLocation(DoubleJumpMod.MOD_ID, "textures/gui/mp3_player.png");
    private static final ResourceLocation LIT_BUTTONS =
            new ResourceLocation(DoubleJumpMod.MOD_ID, "textures/gui/mp3_player_lit.png");

    // As texturas têm 4 pixels para cada pixel da interface.
    private static final int TEXTURE_SCALE = 4;
    private static final int WIDTH = 124;
    private static final int HEIGHT = 228;

    private static final int SCREEN_X = 12;
    private static final int SCREEN_Y = 12;
    private static final int SCREEN_WIDTH = 100;
    private static final int SCREEN_HEIGHT = 112;
    private static final int HEADER_HEIGHT = 12;
    private static final int ROW_HEIGHT = 11;

    private static final int WHEEL_X = 62;
    private static final int WHEEL_Y = 178;
    private static final int WHEEL_RADIUS = 42;
    private static final int CENTER_RADIUS = 18;
    private static final double DEGREES_PER_STEP = 24.0D;

    private static final int HOLD_TICKS = 10;
    private static final double SEEK_SECONDS_PER_TICK = 1.0D;
    private static final int VOLUME_STEP = 5;
    private static final int VOLUME_VISIBLE_TICKS = 30;

    private static final int TEXT = 0xFF33475B;
    private static final int TEXT_LIGHT = 0xFF6B8296;
    private static final int TEXT_SELECTED = 0xFFFFFFFF;

    private final Deque<MenuPage> pages = new ArrayDeque<>();
    private int left;
    private int top;
    private int libraryVersion;
    private boolean hadTrack;

    private Button pressed;
    private int pressedTicks;
    private boolean wheelTurned;
    private double lastAngle;
    private double turned;
    private double seekPreview = -1;
    private int volumeTicks;
    private int selectionTicks;

    private Mp3Screen() {
        super(Component.translatable("item.pulo_duplo.mp3_player"));
        pages.push(mainMenu());
        remember();
    }

    public static void open() {
        MusicLibrary.rescan();
        Minecraft.getInstance().setScreen(new Mp3Screen());
    }

    private static String text(String key, Object... args) {
        return I18n.get("mp3.pulo_duplo." + key, args);
    }

    // ---- Menus

    private MenuPage mainMenu() {
        return new MenuPage(Kind.LIST, text("music"), () -> {
            List<Row> rows = new ArrayList<>();
            if (Mp3Player.current() != null) {
                rows.add(opening("now_playing", this::nowPlaying));
            }
            rows.add(opening("cover_flow", this::coverFlow));
            rows.add(new Row(() -> text("genius"), null, false, this::startGenius));
            rows.add(opening("playlists", () -> groups("playlists", MusicLibrary::playlists)));
            rows.add(opening("artists", () -> groups("artists", () -> MusicLibrary.groupBy(Track::artist))));
            rows.add(opening("albums", () -> groups("albums", MusicLibrary::albums)));
            rows.add(opening("songs", () -> songs(text("songs"), MusicLibrary::tracks)));
            rows.add(opening("genres", () -> groups("genres", () -> MusicLibrary.groupBy(Track::genre))));
            rows.add(opening("composers", () -> groups("composers", () -> MusicLibrary.groupBy(Track::composer))));
            rows.add(opening("audiobooks", () -> songs(text("audiobooks"), MusicLibrary::audiobooks)));
            rows.add(new Row(() -> text(Mp3Player.shuffle() ? "shuffle_on" : "shuffle_off"), null, false,
                    Mp3Player::toggleShuffle));
            rows.add(new Row(() -> text("repeat_" + switch (Mp3Player.repeat()) {
                case OFF -> "off";
                case ALL -> "all";
                case ONE -> "one";
            }), null, false, Mp3Player::cycleRepeat));
            rows.add(new Row(() -> text("open_folder"), null, false, Mp3Screen::openFolder));
            return rows;
        });
    }

    private Row opening(String key, Supplier<MenuPage> page) {
        return new Row(() -> text(key), null, true, () -> push(page.get()));
    }

    private MenuPage groups(String key, Supplier<Map<String, List<Track>>> groups) {
        return new MenuPage(Kind.LIST, text(key), () -> {
            List<Row> rows = new ArrayList<>();
            groups.get().forEach((name, tracks) -> {
                String label = name.isEmpty() ? text("unknown") : name;
                rows.add(new Row(() -> label, null, true, () -> push(songs(label, () -> tracks))));
            });
            return rows;
        });
    }

    private MenuPage songs(String title, Supplier<List<Track>> source) {
        return new MenuPage(Kind.LIST, title, () -> {
            List<Track> tracks = source.get();
            List<Row> rows = new ArrayList<>();
            for (int i = 0; i < tracks.size(); i++) {
                int index = i;
                rows.add(new Row(tracks.get(i)::title, null, false, () -> playAndShow(tracks, index)));
            }
            return rows;
        });
    }

    private MenuPage coverFlow() {
        return new MenuPage(Kind.COVER_FLOW, text("cover_flow"), () -> {
            List<Row> rows = new ArrayList<>();
            MusicLibrary.albums().forEach((name, tracks) -> {
                if (name.isEmpty()) {
                    // Sem álbum, cada música aparece sozinha.
                    for (Track track : tracks) {
                        rows.add(new Row(track::title, track, false, () -> playAndShow(List.of(track), 0)));
                    }
                } else {
                    rows.add(new Row(() -> name, tracks.get(0), true, () -> push(songs(name, () -> tracks))));
                }
            });
            return rows;
        });
    }

    private MenuPage nowPlaying() {
        return new MenuPage(Kind.NOW_PLAYING, text("now_playing"), List::of);
    }

    private void playAndShow(List<Track> tracks, int index) {
        Mp3Player.play(tracks, index);
        push(nowPlaying());
    }

    /** Monta uma lista parecida com a música atual ou, sem nenhuma tocando, com uma sorteada. */
    private void startGenius() {
        List<Track> tracks = MusicLibrary.tracks();
        if (tracks.isEmpty()) {
            push(songs(text("genius"), MusicLibrary::tracks)); // mostra o aviso de pasta vazia
            return;
        }
        Track seed = Mp3Player.current();
        if (seed == null) {
            seed = tracks.get(new Random().nextInt(tracks.size()));
        }
        playAndShow(MusicLibrary.genius(seed), 0);
    }

    private static void openFolder() {
        Util.getPlatform().openFile(MusicLibrary.folder().toFile());
    }

    private MenuPage page() {
        return pages.peek();
    }

    private void push(MenuPage page) {
        pages.push(page);
        selectionTicks = 0;
    }

    /** O botão MENU volta uma tela; no menu principal, fecha o HUD. */
    private void back() {
        if (pages.size() > 1) {
            pages.pop();
            selectionTicks = 0;
        } else {
            onClose();
        }
    }

    private void remember() {
        libraryVersion = MusicLibrary.version();
        hadTrack = Mp3Player.current() != null;
    }

    // ---- Ciclo da tela

    @Override
    protected void init() {
        left = (width - WIDTH) / 2;
        top = (height - HEIGHT) / 2;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void removed() {
        CoverCache.clear();
    }

    @Override
    public void tick() {
        if (minecraft.player == null || !Mp3Events.hasMp3(minecraft.player)) {
            onClose();
            return;
        }
        boolean hasTrack = Mp3Player.current() != null;
        if (!hasTrack && page().kind == Kind.NOW_PLAYING) {
            back();
        }
        if (libraryVersion != MusicLibrary.version() || hadTrack != hasTrack) {
            pages.forEach(MenuPage::refresh);
            remember();
        }
        selectionTicks++;
        volumeTicks = Math.max(0, volumeTicks - 1);
        if (pressed != null) {
            pressedTicks++;
            holdToSeek();
        }
    }

    /** Segurar ⏮ ou ⏭ percorre a música; o salto acontece ao soltar. */
    private void holdToSeek() {
        Track track = Mp3Player.current();
        boolean seekButton = pressed == Button.PREVIOUS || pressed == Button.NEXT;
        if (!seekButton || wheelTurned || pressedTicks < HOLD_TICKS || track == null) {
            return;
        }
        if (seekPreview < 0) {
            seekPreview = Mp3Player.position();
        }
        double step = pressed == Button.NEXT ? SEEK_SECONDS_PER_TICK : -SEEK_SECONDS_PER_TICK;
        double end = track.seconds() > 0 ? track.seconds() - 1 : Double.MAX_VALUE;
        seekPreview = Math.max(0, Math.min(end, seekPreview + step));
    }

    // ---- Controles

    private void press(Button button) {
        switch (button) {
            case MENU -> back();
            case PREVIOUS -> Mp3Player.previous();
            case NEXT -> Mp3Player.next();
            case PLAY -> playPause();
            case CENTER -> {
                if (page().kind == Kind.NOW_PLAYING) {
                    Mp3Player.togglePause();
                } else if (page().rows().isEmpty()) {
                    openFolder();
                } else {
                    page().activate();
                }
            }
        }
    }

    /** Sem nenhuma música carregada, o play começa a tocar tudo. */
    private void playPause() {
        List<Track> tracks = MusicLibrary.tracks();
        if (Mp3Player.current() != null) {
            Mp3Player.togglePause();
        } else if (!tracks.isEmpty()) {
            int start = Mp3Player.shuffle() ? new Random().nextInt(tracks.size()) : 0;
            Mp3Player.play(tracks, start);
        }
    }

    /** Girar a roda move a seleção ou, na tela da música, muda o volume. */
    private void turnWheel(int steps) {
        if (page().kind == Kind.NOW_PLAYING) {
            Mp3Player.changeVolume(steps * VOLUME_STEP);
            volumeTicks = VOLUME_VISIBLE_TICKS;
        } else {
            page().select(page().selected() + steps);
            selectionTicks = 0;
        }
    }

    private Button buttonAt(double mouseX, double mouseY) {
        double x = mouseX - left - WHEEL_X;
        double y = mouseY - top - WHEEL_Y;
        double distance = Math.sqrt(x * x + y * y);
        if (distance <= CENTER_RADIUS) {
            return Button.CENTER;
        }
        if (distance > WHEEL_RADIUS) {
            return null;
        }
        if (Math.abs(x) > Math.abs(y)) {
            return x < 0 ? Button.PREVIOUS : Button.NEXT;
        }
        return y < 0 ? Button.MENU : Button.PLAY;
    }

    private double angleAt(double mouseX, double mouseY) {
        return Math.toDegrees(Math.atan2(mouseY - top - WHEEL_Y, mouseX - left - WHEEL_X));
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            return super.mouseClicked(mouseX, mouseY, button);
        }
        Button target = buttonAt(mouseX, mouseY);
        if (target != null) {
            pressed = target;
            pressedTicks = 0;
            wheelTurned = false;
            turned = 0;
            lastAngle = angleAt(mouseX, mouseY);
            return true;
        }
        return clickScreen(mouseX - left - SCREEN_X, mouseY - top - SCREEN_Y);
    }

    /** Também dá para clicar direto nas linhas e na barra de progresso. */
    private boolean clickScreen(double x, double y) {
        if (x < 0 || x >= SCREEN_WIDTH || y < HEADER_HEIGHT || y >= SCREEN_HEIGHT) {
            return false;
        }
        MenuPage page = page();
        if (page.kind == Kind.NOW_PLAYING) {
            Track track = Mp3Player.current();
            if (track != null && track.seconds() > 0 && y >= 84 && y < 98) {
                double progress = Math.max(0, Math.min(1, (x - 8) / (SCREEN_WIDTH - 16)));
                Mp3Player.seek(progress * track.seconds());
            }
            return true;
        }
        if (page.kind == Kind.LIST && !page.rows().isEmpty()) {
            int row = page.scroll() + (int) ((y - HEADER_HEIGHT) / ROW_HEIGHT);
            if (row < page.rows().size()) {
                page.select(row);
                page.activate();
            }
            return true;
        }
        press(Button.CENTER);
        return true;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (pressed == null || pressed == Button.CENTER || seekPreview >= 0) {
            return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
        }
        double angle = angleAt(mouseX, mouseY);
        double change = angle - lastAngle;
        // Corrige a passagem de 180 para -180 graus.
        if (change > 180) {
            change -= 360;
        } else if (change < -180) {
            change += 360;
        }
        lastAngle = angle;
        turned += change;
        int steps = (int) (turned / DEGREES_PER_STEP);
        if (steps != 0) {
            turned -= steps * DEGREES_PER_STEP;
            wheelTurned = true;
            turnWheel(steps);
        }
        return true;
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (pressed == null || button != GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            return super.mouseReleased(mouseX, mouseY, button);
        }
        Button released = pressed;
        pressed = null;
        if (seekPreview >= 0) {
            Mp3Player.seek(seekPreview);
            seekPreview = -1;
        } else if (!wheelTurned && buttonAt(mouseX, mouseY) == released) {
            press(released);
        }
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        int steps = (int) Math.signum(delta);
        // Rolar para cima sobe na lista, mas aumenta o volume.
        turnWheel(page().kind == Kind.NOW_PLAYING ? steps : -steps);
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        switch (key) {
            case GLFW.GLFW_KEY_UP -> turnWheel(page().kind == Kind.NOW_PLAYING ? 1 : -1);
            case GLFW.GLFW_KEY_DOWN -> turnWheel(page().kind == Kind.NOW_PLAYING ? -1 : 1);
            case GLFW.GLFW_KEY_LEFT -> press(Button.PREVIOUS);
            case GLFW.GLFW_KEY_RIGHT -> press(Button.NEXT);
            case GLFW.GLFW_KEY_SPACE -> press(Button.PLAY);
            case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> press(Button.CENTER);
            case GLFW.GLFW_KEY_BACKSPACE -> press(Button.MENU);
            default -> {
                if (minecraft.options.keyInventory.matches(key, scanCode)) {
                    onClose();
                    return true;
                }
                return super.keyPressed(key, scanCode, modifiers);
            }
        }
        return true;
    }

    // ---- Desenho

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        RenderSystem.enableBlend();
        graphics.blit(BODY, left, top, WIDTH, HEIGHT, 0.0F, 0.0F,
                WIDTH * TEXTURE_SCALE, HEIGHT * TEXTURE_SCALE, WIDTH * TEXTURE_SCALE, HEIGHT * TEXTURE_SCALE);
        renderLitButton(graphics, pressed != null ? pressed : buttonAt(mouseX, mouseY));

        int x = left + SCREEN_X;
        int y = top + SCREEN_Y;
        graphics.enableScissor(x, y, x + SCREEN_WIDTH, y + SCREEN_HEIGHT);
        graphics.fillGradient(x, y, x + SCREEN_WIDTH, y + SCREEN_HEIGHT, 0xFFD9F6FA, 0xFFB4E6F0);
        switch (page().kind) {
            case LIST -> renderList(graphics, x, y);
            case COVER_FLOW -> renderCoverFlow(graphics, x, y);
            case NOW_PLAYING -> renderNowPlaying(graphics, x, y);
        }
        renderHeader(graphics, x, y);
        graphics.disableScissor();
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    /** Acende o botão sob o mouse; mais forte quando apertado. */
    private void renderLitButton(GuiGraphics graphics, Button button) {
        if (button == null) {
            return;
        }
        RenderSystem.enableBlend();
        graphics.setColor(1.0F, 1.0F, 1.0F, pressed != null ? 1.0F : 0.5F);
        switch (button) {
            case MENU -> blitLit(graphics, 42, 138, 40, 18);
            case PREVIOUS -> blitLit(graphics, 22, 169, 20, 18);
            case NEXT -> blitLit(graphics, 82, 169, 20, 18);
            case PLAY -> blitLit(graphics, 50, 201, 24, 18);
            case CENTER -> blitLit(graphics, 43, 159, 38, 38);
        }
        graphics.setColor(1.0F, 1.0F, 1.0F, 1.0F);
    }

    private void blitLit(GuiGraphics graphics, int x, int y, int w, int h) {
        graphics.blit(LIT_BUTTONS, left + x, top + y, w, h, x * TEXTURE_SCALE, y * TEXTURE_SCALE,
                w * TEXTURE_SCALE, h * TEXTURE_SCALE, WIDTH * TEXTURE_SCALE, HEIGHT * TEXTURE_SCALE);
    }

    private void renderHeader(GuiGraphics graphics, int x, int y) {
        graphics.fillGradient(x, y, x + SCREEN_WIDTH, y + HEADER_HEIGHT, 0xFFC9E6F5, 0xFF86B9DC);
        graphics.fill(x, y + HEADER_HEIGHT - 1, x + SCREEN_WIDTH, y + HEADER_HEIGHT, 0xFF6FA3C8);
        drawFitted(graphics, page().title, x + 3, y + 2, 70, TEXT, false);

        int iconX = x + SCREEN_WIDTH - 25;
        if (Mp3Player.isPlaying()) {
            for (int i = 0; i < 4; i++) { // triângulo de "tocando"
                graphics.fill(iconX + i, y + 2 + i, iconX + i + 1, y + 9 - i, 0xFF1565C0);
            }
        } else if (Mp3Player.current() != null) {
            graphics.fill(iconX, y + 2, iconX + 2, y + 9, 0xFF1565C0);
            graphics.fill(iconX + 3, y + 2, iconX + 5, y + 9, 0xFF1565C0);
        }
        int batteryX = x + SCREEN_WIDTH - 17;
        graphics.fill(batteryX, y + 2, batteryX + 13, y + 9, 0xFF4B7593);
        graphics.fill(batteryX + 13, y + 4, batteryX + 14, y + 7, 0xFF4B7593);
        graphics.fillGradient(batteryX + 1, y + 3, batteryX + 12, y + 8, 0xFF9BE88F, 0xFF3DAA3A);
    }

    private void renderList(GuiGraphics graphics, int x, int y) {
        MenuPage page = page();
        if (page.rows().isEmpty()) {
            renderEmpty(graphics, x, y);
            return;
        }
        int last = Math.min(page.rows().size(), page.scroll() + MenuPage.VISIBLE_ROWS);
        boolean scrollable = page.rows().size() > MenuPage.VISIBLE_ROWS;
        int right = x + SCREEN_WIDTH - (scrollable ? 3 : 0);
        for (int i = page.scroll(); i < last; i++) {
            Row row = page.rows().get(i);
            int rowY = y + HEADER_HEIGHT + (i - page.scroll()) * ROW_HEIGHT;
            boolean selected = i == page.selected();
            if (selected) {
                graphics.fillGradient(x, rowY, right, rowY + ROW_HEIGHT, 0xFF2F95EA, 0xFF0B5CC8);
            }
            int color = selected ? TEXT_SELECTED : TEXT;
            boolean arrow = selected && row.opens();
            drawFitted(graphics, row.label().get(), x + 3, rowY + 2, right - x - (arrow ? 13 : 6), color, selected);
            if (arrow) {
                graphics.drawString(font, ">", right - 8, rowY + 2, color, false);
            }
        }
        if (scrollable) {
            int area = MenuPage.VISIBLE_ROWS * ROW_HEIGHT;
            int size = Math.max(8, area * MenuPage.VISIBLE_ROWS / page.rows().size());
            int offset = (area - size) * page.scroll() / (page.rows().size() - MenuPage.VISIBLE_ROWS);
            int barY = y + HEADER_HEIGHT;
            graphics.fill(right, barY, right + 3, barY + area, 0xFF9CCBDD);
            graphics.fill(right + 1, barY + offset, right + 3, barY + offset + size, 0xFF2F7FC4);
        }
    }

    private void renderEmpty(GuiGraphics graphics, int x, int y) {
        Component message = Component.translatable("mp3.pulo_duplo."
                + (MusicLibrary.isScanning() ? "loading" : MusicLibrary.tracks().isEmpty() ? "no_music" : "empty"));
        int lineY = y + HEADER_HEIGHT + 8;
        for (var line : font.split(message, SCREEN_WIDTH - 10)) {
            graphics.drawString(font, line, x + (SCREEN_WIDTH - font.width(line)) / 2, lineY, TEXT, false);
            lineY += 10;
        }
    }

    private void renderCoverFlow(GuiGraphics graphics, int x, int y) {
        MenuPage page = page();
        if (page.rows().isEmpty()) {
            renderEmpty(graphics, x, y);
            return;
        }
        graphics.fillGradient(x, y + HEADER_HEIGHT, x + SCREEN_WIDTH, y + SCREEN_HEIGHT, 0xFF10151C, 0xFF2B3644);
        int center = x + SCREEN_WIDTH / 2;
        // De fora para dentro, para a capa selecionada ficar por cima.
        for (int distance = 3; distance >= 1; distance--) {
            int offset = 24 + distance * 10;
            renderCoverAt(graphics, page.selected() - distance, center - offset - 7, y + 26, 14, 40);
            renderCoverAt(graphics, page.selected() + distance, center + offset - 7, y + 26, 14, 40);
        }
        renderCoverAt(graphics, page.selected(), center - 26, y + 20, 52, 52);

        Row row = page.rows().get(page.selected());
        drawCentered(graphics, row.label().get(), x, y + 80, TEXT_SELECTED);
        drawCentered(graphics, row.cover().artist(), x, y + 92, 0xFFA9B8C6);
    }

    private void renderCoverAt(GuiGraphics graphics, int index, int x, int y, int w, int h) {
        List<Row> rows = page().rows();
        if (index >= 0 && index < rows.size()) {
            graphics.fill(x - 1, y - 1, x + w + 1, y + h + 1, 0xFF000000);
            renderCover(graphics, rows.get(index).cover(), x, y, w, h);
        }
    }

    private void renderCover(GuiGraphics graphics, Track track, int x, int y, int w, int h) {
        ResourceLocation cover = CoverCache.get(track);
        if (cover != null) {
            graphics.blit(cover, x, y, w, h, 0.0F, 0.0F,
                    CoverCache.SIZE, CoverCache.SIZE, CoverCache.SIZE, CoverCache.SIZE);
            return;
        }
        graphics.fillGradient(x, y, x + w, y + h, 0xFFE4E9EE, 0xFF9FB0BF);
        // Nota musical no lugar da capa.
        int noteX = x + w / 2;
        int noteY = y + h / 2;
        graphics.fill(noteX + 1, noteY - 7, noteX + 2, noteY + 5, 0xFF5E7385);
        graphics.fill(noteX + 1, noteY - 7, noteX + 5, noteY - 5, 0xFF5E7385);
        graphics.fill(noteX - 3, noteY + 3, noteX + 2, noteY + 7, 0xFF5E7385);
    }

    private void renderNowPlaying(GuiGraphics graphics, int x, int y) {
        Track track = Mp3Player.current();
        if (track == null) {
            return;
        }
        graphics.fill(x + 4, y + 17, x + 46, y + 59, 0xFF6B8296);
        renderCover(graphics, track, x + 5, y + 18, 40, 40);
        graphics.drawString(font, text("position", Mp3Player.queueIndex() + 1, Mp3Player.queueSize()),
                x + 50, y + 18, TEXT_LIGHT, false);
        drawFitted(graphics, text("volume", Mp3Player.volume()), x + 50, y + 30, 48, TEXT_LIGHT, false);
        if (Mp3Player.shuffle()) {
            drawFitted(graphics, text("shuffle_short"), x + 50, y + 42, 48, 0xFF1565C0, false);
        }

        drawFitted(graphics, track.title(), x + 5, y + 63, SCREEN_WIDTH - 10, TEXT, true);
        String artist = track.artist().isEmpty() ? text("unknown") : track.artist();
        drawFitted(graphics, artist, x + 5, y + 73, SCREEN_WIDTH - 10, TEXT_LIGHT, true);

        boolean showVolume = volumeTicks > 0;
        double position = seekPreview >= 0 ? seekPreview : Mp3Player.position();
        double progress = showVolume ? Mp3Player.volume() / 100.0D
                : track.seconds() > 0 ? Math.min(1, position / track.seconds()) : 0;
        int barX = x + 8;
        int barWidth = SCREEN_WIDTH - 16;
        graphics.fill(barX - 1, y + 87, barX + barWidth + 1, y + 95, 0xFF5F87A3);
        graphics.fill(barX, y + 88, barX + barWidth, y + 94, 0xFFEAF7FB);
        graphics.fillGradient(barX, y + 88, barX + (int) Math.round(barWidth * progress), y + 94,
                0xFF4FB0F5, 0xFF0B5CC8);
        if (showVolume) {
            drawCentered(graphics, text("volume", Mp3Player.volume()), x, y + 99, TEXT);
        } else {
            graphics.drawString(font, time(position), barX, y + 99, TEXT, false);
            if (track.seconds() > 0) {
                String remaining = "-" + time(Math.max(0, track.seconds() - position));
                graphics.drawString(font, remaining, barX + barWidth - font.width(remaining), y + 99, TEXT, false);
            }
        }
    }

    private static String time(double seconds) {
        int total = (int) seconds;
        return String.format("%d:%02d", total / 60, total % 60);
    }

    private void drawCentered(GuiGraphics graphics, String text, int x, int y, int color) {
        int max = SCREEN_WIDTH - 10;
        int offset = Math.max(0, (max - font.width(text)) / 2);
        drawFitted(graphics, text, x + 5 + offset, y, max, color, true);
    }

    /** Corta o texto que não cabe. Com {@code slide}, ele desliza para poder ser lido inteiro. */
    private void drawFitted(GuiGraphics graphics, String text, int x, int y, int max, int color, boolean slide) {
        int extra = font.width(text) - max;
        if (extra <= 0) {
            graphics.drawString(font, text, x, y, color, false);
        } else if (slide) {
            // Espera um pouco, desliza até o fim, espera e recomeça.
            int wait = 20;
            int offset = Math.max(0, Math.min(extra, selectionTicks % (extra + wait * 2) - wait));
            graphics.enableScissor(x, y - 1, x + max, y + 10);
            graphics.drawString(font, text, x - offset, y, color, false);
            graphics.disableScissor();
        } else {
            String cut = font.plainSubstrByWidth(text, max - font.width("..."));
            graphics.drawString(font, cut + "...", x, y, color, false);
        }
    }
}
