package io.github.puloduplo.client.mp3;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import javax.imageio.ImageIO;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import org.slf4j.Logger;

/** Carrega as capas dos álbuns em segundo plano. Use somente na thread do cliente. */
final class CoverCache {
    static final int SIZE = 128;

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int MAX_COVERS = 200;

    /** Optional vazio: ainda carregando ou sem capa. */
    private static final Map<String, Optional<ResourceLocation>> COVERS = new HashMap<>();

    private CoverCache() {
    }

    /** Textura da capa, ou null se ela não existir ou ainda não tiver carregado. */
    static ResourceLocation get(Track track) {
        String key = track.coverKey();
        Optional<ResourceLocation> cover = COVERS.get(key);
        if (cover == null) {
            if (COVERS.size() >= MAX_COVERS) {
                clear();
            }
            COVERS.put(key, Optional.empty());
            load(track, key);
            return null;
        }
        return cover.orElse(null);
    }

    /** Libera as texturas. Deve ser chamado ao fechar o HUD. */
    static void clear() {
        COVERS.values().forEach(cover ->
                cover.ifPresent(id -> Minecraft.getInstance().getTextureManager().release(id)));
        COVERS.clear();
    }

    private static void load(Track track, String key) {
        CompletableFuture.supplyAsync(() -> decode(track), Util.ioPool()).thenAcceptAsync(image -> {
            if (image == null) {
                return;
            }
            Optional<ResourceLocation> waiting = COVERS.get(key);
            if (waiting == null || waiting.isPresent()) { // o HUD fechou, ou a capa já chegou
                image.close();
                return;
            }
            ResourceLocation id = Minecraft.getInstance().getTextureManager()
                    .register("pulo_duplo_cover", new DynamicTexture(image));
            COVERS.put(key, Optional.of(id));
        }, Minecraft.getInstance());
    }

    private static NativeImage decode(Track track) {
        try {
            byte[] bytes = TagReader.readCover(track.path());
            BufferedImage source = bytes == null ? null : ImageIO.read(new ByteArrayInputStream(bytes));
            if (source == null) {
                return null;
            }
            // Corta o centro da imagem, para que capas retangulares não fiquem esticadas.
            int side = Math.min(source.getWidth(), source.getHeight());
            int x = (source.getWidth() - side) / 2;
            int y = (source.getHeight() - side) / 2;
            BufferedImage scaled = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_RGB);
            Graphics2D graphics = scaled.createGraphics();
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                    RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            graphics.drawImage(source, 0, 0, SIZE, SIZE, x, y, x + side, y + side, null);
            graphics.dispose();

            NativeImage image = new NativeImage(SIZE, SIZE, false);
            for (int row = 0; row < SIZE; row++) {
                for (int column = 0; column < SIZE; column++) {
                    int rgb = scaled.getRGB(column, row);
                    // NativeImage guarda as cores na ordem ABGR.
                    int abgr = 0xFF000000 | (rgb & 0xFF) << 16 | (rgb & 0xFF00) | (rgb >> 16 & 0xFF);
                    image.setPixelRGBA(column, row, abgr);
                }
            }
            return image;
        } catch (Exception e) {
            LOGGER.debug("Capa ilegível em {}", track.path(), e);
            return null;
        }
    }
}
