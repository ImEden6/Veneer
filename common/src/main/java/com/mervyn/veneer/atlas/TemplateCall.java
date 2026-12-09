package com.mervyn.veneer.atlas;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.mojang.datafixers.util.Either;
import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.ExtraCodecs;

import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public record TemplateCall(ResourceLocation template, Map<String, JsonElement> args, Optional<Condition> when) {
    public static final FileToIdConverter FILES = FileToIdConverter.json("veneer/templates");
    private static final Pattern PLACEHOLDER = Pattern.compile("\\$([a-z0-9_]+)");
    private static final String SELF = "self";
    private static final int MAX_DEPTH = 8;

    public static final Codec<TemplateCall> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            ResourceLocation.CODEC.fieldOf("template").forGetter(TemplateCall::template),
            Codec.unboundedMap(Codec.STRING, ExtraCodecs.JSON).optionalFieldOf("args", Map.of()).forGetter(TemplateCall::args),
            Condition.CODEC.optionalFieldOf("when").forGetter(TemplateCall::when)
    ).apply(instance, TemplateCall::new));

    public static Codec<Either<LayerDefinition, TemplateCall>> entry(Codec<LayerDefinition> layer) {
        return new Codec<>() {
            @Override
            public <T> DataResult<Pair<Either<LayerDefinition, TemplateCall>, T>> decode(DynamicOps<T> ops, T input) {
                boolean call = ops.getMap(input).result().map(map -> map.get("template") != null).orElse(false);
                return call
                        ? CODEC.decode(ops, input).map(pair -> pair.mapFirst(Either::right))
                        : layer.decode(ops, input).map(pair -> pair.mapFirst(Either::left));
            }

            @Override
            public <T> DataResult<T> encode(Either<LayerDefinition, TemplateCall> input, DynamicOps<T> ops, T prefix) {
                return input.map(definition -> layer.encode(definition, ops, prefix), call -> CODEC.encode(call, ops, prefix));
            }
        };
    }

    public static DataResult<List<LayerDefinition>> expand(List<Either<LayerDefinition, TemplateCall>> entries,
                                                           ResourceManager resourceManager) {
        return expand(entries, resourceManager, 0);
    }

    private static DataResult<List<LayerDefinition>> expand(List<Either<LayerDefinition, TemplateCall>> entries,
                                                            ResourceManager resourceManager, int depth) {
        List<LayerDefinition> layers = new ArrayList<>();
        for (Either<LayerDefinition, TemplateCall> entry : entries) {
            if (entry.left().isPresent()) {
                layers.add(entry.left().get());
                continue;
            }
            TemplateCall call = entry.right().orElseThrow();
            if (!Condition.holds(call.when, resourceManager)) {
                continue;
            }
            DataResult<List<LayerDefinition>> expanded = call.load(resourceManager, depth);
            if (expanded.isError()) {
                return expanded;
            }
            layers.addAll(expanded.getOrThrow());
        }
        return DataResult.success(layers);
    }

    public TemplateCall withSelf(ResourceLocation sprite) {
        Map<String, JsonElement> resolved = new LinkedHashMap<>();
        args.forEach((key, value) -> resolved.put(key, value.isJsonPrimitive() && value.getAsString().equals("$self")
                ? new JsonPrimitive(sprite.toString()) : value));
        resolved.putIfAbsent(SELF, new JsonPrimitive(sprite.toString()));
        return new TemplateCall(template, resolved, when);
    }

    private DataResult<List<LayerDefinition>> load(ResourceManager resourceManager, int depth) {
        if (depth >= MAX_DEPTH) {
            return DataResult.error(() -> "templates nest more than " + MAX_DEPTH + " deep at " + template + ", does one call itself?");
        }
        Optional<Resource> resource = resourceManager.getResource(FILES.idToFile(template));
        if (resource.isEmpty()) {
            return DataResult.error(() -> "missing template " + template);
        }
        JsonObject json;
        try (Reader reader = resource.get().openAsReader()) {
            json = JsonParser.parseReader(reader).getAsJsonObject();
        } catch (IOException | RuntimeException e) {
            return DataResult.error(() -> "cannot read template " + template + ": " + e.getMessage());
        }
        if (!json.has("layers") || !json.get("layers").isJsonArray()) {
            return DataResult.error(() -> "template " + template + " has no layers list");
        }

        Map<String, JsonElement> values = new HashMap<>();
        if (json.has("defaults") && json.get("defaults").isJsonObject()) {
            json.getAsJsonObject("defaults").entrySet().forEach(entry -> values.put(entry.getKey(), entry.getValue()));
        }
        values.putAll(args);
        Set<String> used = new TreeSet<>();
        JsonElement layers;
        try {
            layers = substitute(json.get("layers"), values, used);
        } catch (IllegalArgumentException e) {
            return DataResult.error(() -> "template " + template + ": " + e.getMessage());
        }

        Set<String> unknown = new TreeSet<>(args.keySet());
        unknown.removeAll(used);
        unknown.remove(SELF);
        if (!unknown.isEmpty()) {
            return DataResult.error(() -> "template " + template + " doesn't take " + String.join(", ", unknown));
        }

        DataResult<List<Either<LayerDefinition, TemplateCall>>> parsed = entry(LayerDefinition.CODEC).listOf()
                .parse(JsonOps.INSTANCE, layers);
        if (parsed.isError()) {
            return DataResult.error(() -> "template " + template + ": " + parsed.error().orElseThrow().message());
        }
        Optional<ResourceLocation> self = Optional.empty();
        if (args.containsKey(SELF)) {
            JsonElement arg = args.get(SELF);
            DataResult<ResourceLocation> id = arg.isJsonPrimitive() ? ResourceLocation.read(arg.getAsString())
                    : DataResult.error(() -> "self has to be a texture id, got " + arg);
            if (id.isError()) {
                return DataResult.error(() -> "template " + template + ": " + id.error().orElseThrow().message());
            }
            self = id.result();
        }
        Optional<ResourceLocation> caller = self;
        List<Either<LayerDefinition, TemplateCall>> entries = parsed.getOrThrow().stream()
                .map(entry -> entry.mapRight(call -> caller.map(call::withSelf).orElse(call)))
                .toList();
        return expand(entries, resourceManager, depth + 1);
    }

    private static JsonElement substitute(JsonElement element, Map<String, JsonElement> values, Set<String> used) {
        if (element.isJsonArray()) {
            JsonArray array = new JsonArray();
            element.getAsJsonArray().forEach(item -> array.add(substitute(item, values, used)));
            return array;
        }
        if (element.isJsonObject()) {
            JsonObject object = new JsonObject();
            element.getAsJsonObject().entrySet().forEach(entry -> object.add(entry.getKey(), substitute(entry.getValue(), values, used)));
            return object;
        }
        if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString()) {
            return element;
        }
        String text = element.getAsString();
        Matcher whole = PLACEHOLDER.matcher(text);
        if (whole.matches()) {
            return value(whole.group(1), values, used).deepCopy();
        }
        Matcher matcher = PLACEHOLDER.matcher(text);
        StringBuilder out = new StringBuilder();
        while (matcher.find()) {
            JsonElement value = value(matcher.group(1), values, used);
            if (!value.isJsonPrimitive()) {
                throw new IllegalArgumentException("$" + matcher.group(1) + " is used inside \"" + text + "\", so it has to be a plain value");
            }
            matcher.appendReplacement(out, Matcher.quoteReplacement(value.getAsString()));
        }
        matcher.appendTail(out);
        return new JsonPrimitive(out.toString());
    }

    private static JsonElement value(String name, Map<String, JsonElement> values, Set<String> used) {
        JsonElement value = values.get(name);
        if (value == null) {
            throw new IllegalArgumentException("missing arg $" + name);
        }
        used.add(name);
        return value;
    }
}
