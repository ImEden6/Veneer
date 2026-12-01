package com.mervyn.veneer.atlas;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CtmSpriteSourceTest {
    @Test
    void parsesAthena() {
        CtmSpriteSource source = CtmSpriteSource.CODEC.codec().parse(JsonOps.INSTANCE, JsonParser.parseString("""
                {"format": "athena", "sprite": "mypack:block/glass", "base": "mypack:block/glass_base", "border": "mypack:block/glass_border"}"""))
                .getOrThrow();
        assertEquals(CtmSpriteSource.Format.ATHENA, source.format());
        assertEquals(Optional.empty(), source.corner());
        assertEquals(Optional.empty(), source.borderWidth());
    }

    @Test
    void unknownFormatFails() {
        assertTrue(CtmSpriteSource.CODEC.codec().parse(JsonOps.INSTANCE, JsonParser.parseString("""
                {"format": "optifine", "sprite": "mypack:block/glass", "base": "mypack:block/a", "border": "mypack:block/b"}""")).isError());
    }
}
