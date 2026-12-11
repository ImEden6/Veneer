package com.mervyn.veneer.dump;

import com.mervyn.veneer.VeneerConstants;
import com.mervyn.veneer.atlas.CompositeSpriteSource;
import com.mervyn.veneer.texture.TextureAnimation;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.resources.metadata.animation.AnimationMetadataSection;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public final class PreviewScreen extends Screen {
    private static final int MARGIN = 20;
    private static final int GAP = 12;
    private static final Identifier FRAME = VeneerConstants.id("preview_frame");

    private final Identifier sprite;
    private final int frameWidth;
    private final int frameHeight;
    private final Layer albedo;
    private final List<Layer> maps = new ArrayList<>();

    public PreviewScreen(Identifier sprite, CompositeSpriteSource.Albedo albedo,
                         @Nullable CompositeSpriteSource.PbrImage normal, @Nullable CompositeSpriteSource.PbrImage specular) {
        super(Component.literal("Veneer preview"));
        this.sprite = sprite;
        frameWidth = albedo.width();
        frameHeight = albedo.height();
        this.albedo = new Layer("albedo", albedo.image(), albedo.animation());
        if (normal != null) {
            maps.add(new Layer("normal", normal.image(), normal.animation()));
        }
        if (specular != null) {
            maps.add(new Layer("specular", specular.image(), specular.animation()));
        }
    }

    @Override
    public void tick() {
        albedo.tick();
        maps.forEach(Layer::tick);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        graphics.centeredText(font, Component.literal(sprite.toString()), width / 2, 8, 0xFFFFFFFF);
        int frames = albedo.frames;
        graphics.centeredText(font, Component.literal(frameWidth + "x" + frameHeight + (frames > 1 ? ", " + frames + " frames" : "")),
                width / 2, 10 + font.lineHeight, 0xFFAAAAAA);

        int top = 12 + font.lineHeight * 2 + MARGIN;
        int availableWidth = width - MARGIN * 2;
        int availableHeight = height - top - MARGIN - font.lineHeight - 3;
        int mainScale = scale(maps.isEmpty() ? availableWidth : availableWidth * 2 / 3 - GAP, availableHeight);
        int sideScale = maps.isEmpty() ? 0 : Math.min(mainScale, scale(availableWidth / 3, (availableHeight - (maps.size() - 1) * (GAP + font.lineHeight + 3)) / maps.size()));
        int total = frameWidth * mainScale + (maps.isEmpty() ? 0 : GAP + frameWidth * sideScale);
        int left = (width - total) / 2;
        draw(graphics, albedo, left, top + (availableHeight - frameHeight * mainScale) / 2, mainScale);

        int x = left + frameWidth * mainScale + GAP;
        int y = top + (availableHeight - (frameHeight * sideScale + font.lineHeight + 3) * maps.size() - GAP * (maps.size() - 1)) / 2;
        for (Layer map : maps) {
            draw(graphics, map, x, y, sideScale);
            y += frameHeight * sideScale + font.lineHeight + 3 + GAP;
        }
    }

    private int scale(int maxWidth, int maxHeight) {
        return Math.max(1, Math.min(maxWidth / frameWidth, maxHeight / frameHeight));
    }

    private void draw(GuiGraphicsExtractor graphics, Layer layer, int x, int y, int scale) {
        int w = frameWidth * scale;
        int h = frameHeight * scale;
        graphics.blitSprite(RenderPipelines.GUI_TEXTURED, FRAME, x - 1, y - 1, w + 2, h + 2);
        graphics.blit(RenderPipelines.GUI_TEXTURED, layer.id, x, y, 0f, 0f, w, h, frameWidth, frameHeight, frameWidth, frameHeight);
        graphics.text(font, layer.name, x, y + h + 3, 0xFFAAAAAA);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void removed() {
        albedo.close();
        maps.forEach(Layer::close);
    }

    private final class Layer {
        private final String name;
        private final Identifier id;
        private final DynamicTexture texture;
        private final TextureAnimation animation;
        private final int frames;

        Layer(String name, NativeImage strip, @Nullable AnimationMetadataSection metadata) {
            this.name = name;
            id = VeneerConstants.id("preview/" + name);
            frames = strip.getHeight() / frameHeight;
            texture = new DynamicTexture(() -> "veneer preview " + name, frameWidth, frameHeight, false);
            animation = new TextureAnimation(strip, frameWidth, frameHeight, metadata != null ? metadata
                    : new AnimationMetadataSection(Optional.empty(), Optional.empty(), Optional.empty(), 1, false));
            minecraft.getTextureManager().register(id, texture);
            animation.show(texture.getTexture());
        }

        void tick() {
            animation.tick(texture.getTexture());
        }

        void close() {
            minecraft.getTextureManager().release(id);
            animation.close();
        }
    }
}
