package com.mervyn.veneer.composite;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import java.util.List;
import java.util.Optional;

public record Geometry(Optional<Region> region, Optional<Offset> offset, boolean tile) {
    public static final Geometry NONE = new Geometry(Optional.empty(), Optional.empty(), false);

    public static final MapCodec<Geometry> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Region.CODEC.optionalFieldOf("region").forGetter(Geometry::region),
            Offset.CODEC.optionalFieldOf("offset").forGetter(Geometry::offset),
            Codec.BOOL.optionalFieldOf("tile", false).forGetter(Geometry::tile)
    ).apply(instance, Geometry::new));

    public boolean fills() {
        return offset.isEmpty() && !tile;
    }

    public int width(int frameWidth) {
        return region.map(Region::width).orElse(frameWidth);
    }

    public int height(int frameHeight) {
        return region.map(Region::height).orElse(frameHeight);
    }

    void validate(int frameWidth, int frameHeight, int targetWidth, int targetHeight, Transform transform) {
        region.ifPresent(r -> {
            if (r.x + r.width > frameWidth || r.y + r.height > frameHeight) {
                throw new IllegalArgumentException("Region " + r + " does not fit in a " + frameWidth + "x" + frameHeight + " frame");
            }
        });
        int w = width(frameWidth);
        int h = height(frameHeight);
        if (fills()) {
            ImageScaler.validate(w, h, targetWidth, targetHeight);
        }
        transform.validate(w, h);
    }

    // region and offset are in albedo pixels, the result lands in the sampled image's frame, which can be a bigger or smaller _n/_s
    boolean locate(int x, int y, int targetWidth, int targetHeight, int frameWidth, int frameHeight,
                   int sampleWidth, int sampleHeight, Transform transform, int[] out) {
        int rx = region.map(Region::x).orElse(0);
        int ry = region.map(Region::y).orElse(0);
        int w = width(frameWidth);
        int h = height(frameHeight);
        if (fills()) {
            int u = transform.sourceX(x, y, targetWidth, targetHeight);
            int v = transform.sourceY(x, y, targetWidth, targetHeight);
            out[0] = (int) (((long) rx * targetWidth + (long) u * w) * sampleWidth / ((long) targetWidth * frameWidth));
            out[1] = (int) (((long) ry * targetHeight + (long) v * h) * sampleHeight / ((long) targetHeight * frameHeight));
            return true;
        }
        int lx = x - offset.map(Offset::x).orElse(0);
        int ly = y - offset.map(Offset::y).orElse(0);
        if (tile) {
            lx = Math.floorMod(lx, w);
            ly = Math.floorMod(ly, h);
        } else if (lx < 0 || ly < 0 || lx >= w || ly >= h) {
            return false;
        }
        out[0] = (rx + transform.sourceX(lx, ly, w, h)) * sampleWidth / frameWidth;
        out[1] = (ry + transform.sourceY(lx, ly, w, h)) * sampleHeight / frameHeight;
        return true;
    }

    public record Region(int x, int y, int width, int height) {
        static final Codec<Region> CODEC = Codec.INT.listOf().comapFlatMap(Region::parse,
                region -> List.of(region.x, region.y, region.width, region.height));

        private static DataResult<Region> parse(List<Integer> values) {
            if (values.size() != 4) {
                return DataResult.error(() -> "region needs [x, y, w, h], got " + values);
            }
            if (values.get(0) < 0 || values.get(1) < 0 || values.get(2) <= 0 || values.get(3) <= 0) {
                return DataResult.error(() -> "region " + values + " needs x, y >= 0 and w, h > 0");
            }
            return DataResult.success(new Region(values.get(0), values.get(1), values.get(2), values.get(3)));
        }
    }

    public record Offset(int x, int y) {
        public static final Codec<Offset> CODEC = Codec.INT.listOf().comapFlatMap(values -> values.size() == 2
                        ? DataResult.success(new Offset(values.get(0), values.get(1)))
                        : DataResult.error(() -> "offset needs [x, y], got " + values),
                offset -> List.of(offset.x, offset.y));
    }
}
