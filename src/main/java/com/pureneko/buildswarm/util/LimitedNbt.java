package com.pureneko.buildswarm.util;

import java.io.*;
import java.util.zip.GZIPInputStream;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;

/** The 1.20.1 readCompressed overload doesn't accept an allocation limit. */
public final class LimitedNbt {
    private LimitedNbt() {}

    public static CompoundTag read(InputStream compressed, long budget) throws IOException {
        try (var in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(compressed)))) {
            return NbtIo.read(in, new NbtAccounter(budget));
        }
    }
}
