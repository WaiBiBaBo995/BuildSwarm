package com.pureneko.buildswarm.util;

import java.io.*;
import java.util.zip.GZIPInputStream;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTSizeTracker;
import net.minecraft.nbt.CompressedStreamTools;

/** The 1.12.2 readCompressed overload doesn't accept an allocation limit. */
public final class LimitedNbt {
    private LimitedNbt() {}

    public static NBTTagCompound read(InputStream compressed, long budget) throws IOException {
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(compressed)))) {
            return CompressedStreamTools.read(in, new NBTSizeTracker(budget));
        }
    }
}
