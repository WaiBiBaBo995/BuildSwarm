package com.pureneko.buildswarm.external;

import com.pureneko.buildswarm.BuildSwarm;
import com.pureneko.buildswarm.util.UserMessageException;
import java.io.IOException;
import java.nio.file.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.FMLPaths;

/** Read only Create's server-side copy. The packet supplies no owner, slot, path or NBT. */
public final class CreateBlueprintSource {
    private CreateBlueprintSource() {}

    public static CompoundTag read(ServerPlayer player) {
        var stack=player.getOffhandItem();
        if(!ModList.get().isLoaded("create")||!player.getMainHandItem().is(BuildSwarm.RAY.get())
            ||!BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(new ResourceLocation("create","schematic")))
            throw new UserMessageException("external.offhand");
        var tag=stack.getTag();
        if(tag==null) throw new UserMessageException("external.offhand");
        String owner=tag.getString("Owner");
        String file=tag.getString("File");
        try {
            Path path=resolve(FMLPaths.GAMEDIR.get(),owner,file);
            var data=ExternalBlueprint.compressed(ExternalBlueprint.readFile(path));
            var clean=ExternalBlueprint.structure(data,file.substring(0,file.length()-4));
            clean.putString("mirror",tag.contains("Mirror")?Mirror.valueOf(tag.getString("Mirror")).name():Mirror.NONE.name());
            clean.putString("rotation",tag.contains("Rotation")?Rotation.valueOf(tag.getString("Rotation")).name():Rotation.NONE.name());
            return clean;
        } catch(UserMessageException e) { throw e; }
        catch(IOException|RuntimeException e) { throw new UserMessageException("external.unavailable"); }
    }

    static Path resolve(Path game,String owner,String file) throws IOException {
        // The item may have changed hands. Its original upload directory is keyed by profile name.
        if(!owner.matches("[A-Za-z0-9_]{1,16}")||file.length()<=4||file.length()>255||!file.endsWith(".nbt")
            ||file.contains("/")||file.contains("\\")||file.contains(":")||file.codePoints().anyMatch(Character::isISOControl))
            throw new IOException("Invalid schematic reference");
        var root=game.toRealPath();
        var target=root.resolve("schematics").resolve("uploaded").resolve(owner).resolve(file);
        if(!target.toRealPath().equals(target)||!Files.isRegularFile(target,LinkOption.NOFOLLOW_LINKS))
            throw new IOException("Unavailable schematic");
        return target;
    }
}
