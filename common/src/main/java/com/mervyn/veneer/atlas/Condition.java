package com.mervyn.veneer.atlas;

import com.mervyn.veneer.pbr.VeneerPbrRegistry;
import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.client.renderer.texture.atlas.SpriteSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.MonthDay;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.function.Supplier;

public record Condition(List<String> modLoaded, List<ResourceLocation> textureExists, Optional<Condition> not, List<Condition> anyOf,
                        Optional<DateRange> date) {
    private static Predicate<String> modList = id -> false;
    private static Supplier<LocalDate> today = LocalDate::now;

    private static final Codec<MonthDay> MONTH_DAY = Codec.STRING.comapFlatMap(string -> {
        if (!string.matches("\\d\\d-\\d\\d")) {
            return DataResult.error(() -> "Invalid date " + string + ": expected MM-DD");
        }
        try {
            return DataResult.success(MonthDay.of(Integer.parseInt(string.substring(0, 2)), Integer.parseInt(string.substring(3))));
        } catch (DateTimeException e) {
            return DataResult.error(() -> "Invalid date " + string + ": " + e.getMessage());
        }
    }, monthDay -> String.format("%02d-%02d", monthDay.getMonthValue(), monthDay.getDayOfMonth()));

    private static final Codec<DateRange> DATE_RANGE = RecordCodecBuilder.create(instance -> instance.group(
            MONTH_DAY.fieldOf("from").forGetter(DateRange::from),
            MONTH_DAY.fieldOf("to").forGetter(DateRange::to)
    ).apply(instance, DateRange::new));

    public static final Codec<Condition> CODEC = Codec.recursive("condition", self -> RecordCodecBuilder.<Condition>create(instance -> instance.group(
            compact(Codec.STRING).optionalFieldOf("mod_loaded", List.of()).forGetter(Condition::modLoaded),
            compact(ResourceLocation.CODEC).optionalFieldOf("texture_exists", List.of()).forGetter(Condition::textureExists),
            self.optionalFieldOf("not").forGetter(Condition::not),
            self.listOf().optionalFieldOf("any_of", List.of()).forGetter(Condition::anyOf),
            DATE_RANGE.optionalFieldOf("date").forGetter(Condition::date)
    ).apply(instance, Condition::new)).validate(condition -> condition.modLoaded.isEmpty() && condition.textureExists.isEmpty()
            && condition.not.isEmpty() && condition.anyOf.isEmpty() && condition.date.isEmpty()
            ? DataResult.error(() -> "empty condition, needs mod_loaded, texture_exists, not, any_of or date")
            : DataResult.success(condition)));

    public static void setModList(Predicate<String> loaded) {
        modList = loaded;
    }

    public static void setToday(Supplier<LocalDate> clock) {
        today = clock;
    }

    public static boolean holds(Optional<Condition> condition, ResourceManager resourceManager) {
        return condition.map(c -> c.test(resourceManager)).orElse(true);
    }

    public boolean test(ResourceManager resourceManager) {
        return modLoaded.stream().allMatch(modList)
                && textureExists.stream().allMatch(texture -> VeneerPbrRegistry.resolve(() ->
                        resourceManager.getResource(SpriteSource.TEXTURE_ID_CONVERTER.idToFile(texture)).isPresent()))
                && not.map(inner -> !inner.test(resourceManager)).orElse(true)
                && (anyOf.isEmpty() || anyOf.stream().anyMatch(inner -> inner.test(resourceManager)))
                && date.map(range -> range.contains(MonthDay.from(today.get()))).orElse(true);
    }

    public record DateRange(MonthDay from, MonthDay to) {
        boolean contains(MonthDay day) {
            return from.isAfter(to)
                    ? !day.isBefore(from) || !day.isAfter(to)
                    : !day.isBefore(from) && !day.isAfter(to);
        }
    }

    private static <T> Codec<List<T>> compact(Codec<T> codec) {
        return Codec.either(codec.listOf(), codec).xmap(either -> either.map(list -> list, List::of),
                list -> list.size() == 1 ? Either.right(list.get(0)) : Either.left(list));
    }
}
