package com.mervyn.veneer.texture;

import com.mervyn.veneer.TestPack;
import com.mervyn.veneer.composite.PixelMath;
import com.mervyn.veneer.pbr.VeneerPbrRegistry;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.resources.metadata.animation.AnimationFrame;
import net.minecraft.client.resources.metadata.animation.AnimationMetadataSection;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TextureAnimationTest {
    private static final ResourceLocation THING = ResourceLocation.parse("mypack:textures/entity/thing.png");

    @BeforeEach
    void reset() {
        StandaloneTextures.clear();
        VeneerPbrRegistry.clear();
    }

    private static NativeImage strip(int... colors) {
        NativeImage image = new NativeImage(1, colors.length, false);
        for (int i = 0; i < colors.length; i++) {
            PixelMath.setArgb(image, 0, i, colors[i]);
        }
        return image;
    }

    private static AnimationMetadataSection metadata(List<AnimationFrame> frames, int time, boolean interpolate) {
        return new AnimationMetadataSection(frames, AnimationMetadataSection.UNKNOWN_SIZE, AnimationMetadataSection.UNKNOWN_SIZE, time, interpolate);
    }

    @Test
    void stepsThroughEveryFrameByDefault() {
        try (TextureAnimation animation = new TextureAnimation(strip(1, 2, 3), 1, 1, metadata(List.of(), 2, false))) {
            assertEquals(0, animation.frame());
            assertFalse(animation.step());
            assertTrue(animation.step());
            assertEquals(1, animation.frame());
            animation.step();
            animation.step();
            animation.step();
            animation.step();
            assertEquals(0, animation.frame());
        }
    }

    @Test
    void followsTheFrameListAndItsTimes() {
        List<AnimationFrame> frames = List.of(new AnimationFrame(2, 1), new AnimationFrame(0),
                new AnimationFrame(9, 1));
        try (TextureAnimation animation = new TextureAnimation(strip(1, 2, 3), 1, 1, metadata(frames, 3, false))) {
            assertEquals(2, animation.frame());
            assertTrue(animation.step());
            assertEquals(0, animation.frame());
            assertFalse(animation.step());
            assertFalse(animation.step());
            assertTrue(animation.step());
            assertEquals(2, animation.frame());
        }
    }

    @Test
    void interpolationBlendsTowardTheNextFrame() {
        try (TextureAnimation animation = new TextureAnimation(strip(0xFF000000, 0xFF0000FF), 1, 1, metadata(List.of(), 4, true))) {
            animation.step();
            animation.step();
            assertEquals(0xFF000080, PixelMath.argb(animation.blended(), 0, 0));
        }
    }

    @Test
    void animatedStandaloneTexturesAreRecorded() throws IOException {
        TestPack pack = new TestPack()
                .png(ResourceLocation.parse("minecraft:textures/block/stone.png"), 0xFF808080)
                .json(ResourceLocation.parse("mypack:veneer/textures/entity/thing.json"), """
                        {"layers": [{"texture": "minecraft:block/stone", "animate": {"type": "pulse", "frames": 4}}]}""");
        assertTrue(pack.getResource(THING).isPresent());
        StandaloneTextures.Animation animation = StandaloneTextures.animation(THING);
        assertNotNull(animation);
        assertEquals(animation.frameWidth(), animation.frameHeight());
        try (TextureAnimation loaded = TextureAnimation.load(animation)) {
            assertEquals(0, loaded.frame());
        }
    }

    @Test
    void stillTexturesAreNotRecorded() {
        TestPack pack = new TestPack()
                .png(ResourceLocation.parse("minecraft:textures/block/stone.png"), 0xFF808080)
                .json(ResourceLocation.parse("mypack:veneer/textures/entity/thing.json"), """
                        {"layers": [{"texture": "minecraft:block/stone"}]}""");
        assertTrue(pack.getResource(THING).isPresent());
        assertNull(StandaloneTextures.animation(THING));
    }
}
