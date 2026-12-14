package com.pureneko.buildswarm.server;

import com.mojang.authlib.GameProfile;
import com.pureneko.buildswarm.BuildSwarm;
import com.pureneko.buildswarm.data.*;
import com.pureneko.buildswarm.item.GunData;
import com.pureneko.buildswarm.network.BlueprintShare;
import com.pureneko.buildswarm.util.UserMessageException;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.*;

@GameTestHolder(BuildSwarm.ID)
@PrefixGameTestTemplate(false)
public final class CrossVersionGameTests {
    // Clipboard exports from the 1.21.1 reference implementation (90d6505).
    // Compare decoded NBT, not compressed bytes. Compound field order may vary by version.
    private static final List<String> CODES = List.of(
        "BuildSwarm:1:H4sIAAAAAAAA/0WOTW7CQAyFH4XAEJC66QE4AmsOgbhBZVInGTEZR7ZFz9NFt931SpyD4aeqpSfbsp++VwM1gvMwJnJeojqQutUAJivMj0mak5UlFK3xqMmzr5/zXUssRkrszjfvS8BsTwPjdYiZG6XWd+aSucDqg8rI6pGtfPWU2sIRdxkCVp8lhCbpOv5A1VIyDqisp5ERzJVi13vAvKUm5g5VFvUef7C3f5jQ6d2coj7Cz/LtHi5f35ef3812isWZ1aLke/wrPJDK9gQBAAA=",
        "BuildSwarm:1:H4sIAAAAAAAA/+NiYOBi4ChJzS3ISSxJ5WRgDUgsKinmYmBgYORmYM7NzAOymIGYEyQCYrMzsBZnJBakAtkKxVp3KsX3276tleZa1OyUUXxaalXH+sDNz+aeqLj4MSD2LwcDU2YKg1hSaWZOSnF5YlGuVUlqcUl8UlFmSnoqMwNrSWlRXjHEYA4GlrzE3FQGjmcLlz5bt1XBkJmBvSy1qDgzPw+sAAB/m6JYqAAAAA==",
        "BuildSwarm:1:H4sIAAAAAAAA/2WQvUsDMRjG335cm16LLlVBl86OTlJwcXARpEIXB6m5XnoXencpyVtbQRc/wH/BQURBhw4KirOr4GRnO7jUQR3cFcydLVYMPOQJCfk9z2sCmECQ+Q2PIsuAUaISlQkAiSwkfB6EDkZWGgzl0gbTttD7XLood8oHtPV2NH/dzW+8vHYntsd2e92T9vL+2jOBOLdh0mpyz1YtKv1iS0NkxaKKBwkwsCkDFf36h5XRioV+lKVmn7am7hbed2bMs71FVz1Mdw6vVm/6x/ftx4/S+td/FjKFFUty22EjrJhmpSxPVOvhiWjlBs1igz038JEykG5QjyGycCZxAskV6jMY12lZVdIaFhWKgOkhmiUpGkwiZ0q/cqlX0xyBKHwC2ai3JxyH2WDUqKcYGXYjCiXljosEUjVa5YEDRiAkujCE5X9hgtYrCimXP+GTQXhP+qfn/cvbwlwC0ptMKi6CKP43qC1yZNwBAAA="
    );

    private static BlueprintShare read(String text) {
        var upload = new BlueprintShare.Upload();
        Optional<BlueprintShare> decoded = Optional.empty();
        for (var part : BlueprintShare.fragments(text, UUID.randomUUID())) decoded = upload.accept(part, 1);
        return decoded.orElseThrow();
    }

    private static BlueprintShare capture(ServerPlayer player, String name, List<Definition> parts) {
        var entries = new ListTag();
        for (var part : parts) entries.add(part.save(player.level().registryAccess()));
        var blueprint = new CompoundTag();
        blueprint.put("Parts", entries);
        GunData.blueprint(player.getMainHandItem(), blueprint);
        return new BlueprintShare(name, PersonalTemplate.capture(player));
    }

    @GameTest(template="empty")
    public static void blueprintExchange(GameTestHelper h) {
        var player = FakePlayerFactory.get(h.getLevel(), new GameProfile(UUID.randomUUID(), "code-exchange"));
        var original = StructureCatalog.ALL;
        try {
            player.setItemSlot(EquipmentSlot.MAINHAND, BuildSwarm.RAY.get().getDefaultInstance());
            var id = BuildSwarm.id("test_bridge");
            var stairs = Blocks.OAK_STAIRS.defaultBlockState();
            var source = new Definition(id, "", List.of(new Cell(BlockPos.ZERO, stairs, null),
                new Cell(BlockPos.ZERO.east(), Blocks.GLASS.defaultBlockState(), null)),
                List.of(Material.exact(new ItemStack(Items.IRON_INGOT, 3))), true, false);
            var catalog = new HashMap<>(original);
            catalog.put(id, source);
            StructureCatalog.ALL = catalog;
            var rotated = new Definition(id, "", Placement.transform(source, BlockPos.ZERO,
                new BlockPos(9, 1, 3), 1), source.materials(), true, false);
            var ordinary = new Definition(BlueprintService.ORDINARY, "", List.of(
                new Cell(new BlockPos(12, 0, 1), Blocks.STONE.defaultBlockState(), null),
                new Cell(new BlockPos(12, 1, 1), stairs, null)), List.of(), true, false);
            var basin = original.get(BuildSwarm.id("water_basin"));
            var examples = List.of(List.of(ordinary), List.of(rotated), List.of(basin, rotated, ordinary));
            for (int i = 0; i < examples.size(); i++) {
                var expected = examples.get(i);
                var local = capture(player, "桥段 " + i, expected);
                var text = BlueprintShare.text(local.encode());
                var incoming = read(CODES.get(i));
                h.assertTrue(incoming.equals(read(text)), "Export and reference code differ for example " + i);
                var result = PersonalTemplate.resolve(player, PersonalTemplate.normalize(player, incoming.template()));
                h.assertTrue(result.size() == expected.size(), "Changing version merged separately refundable parts");
                for (int j = 0; j < result.size(); j++) {
                    var actual = result.get(j);
                    var part = expected.get(j);
                    h.assertTrue(actual.id().equals(part.id()) && new HashSet<>(actual.cells()).equals(new HashSet<>(part.cells())),
                        "Offsets, rotations and states must survive import for " + part.id());
                    var price = part == ordinary ? StructureMaterials.fromTemplate(part.cells()) : part.materials();
                    h.assertTrue(actual.materials().equals(price), "Import must use local prices for " + part.id());
                }
                if (i == 0) {
                    var unknown = incoming.template().copy();
                    unknown.getList("Parts", Tag.TAG_COMPOUND).getCompound(0)
                        .getList("palette", Tag.TAG_COMPOUND).getCompound(0).putString("Name", "missing:stone");
                    var invalid = read(BlueprintShare.text(new BlueprintShare(local.name(), unknown).encode()));
                    try {
                        PersonalTemplate.normalize(player, invalid.template());
                        h.fail("Missing blocks must not silently map to air");
                    } catch (UserMessageException error) {
                        h.assertTrue(error.component().getContents() instanceof TranslatableContents message
                            && message.getKey().equals("buildswarm.personal.block"), "Report the missing block");
                    }
                }
            }
        } finally {
            StructureCatalog.ALL = original;
            player.discard();
        }
        h.succeed();
    }
}
