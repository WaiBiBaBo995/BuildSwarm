package com.pureneko.buildswarm.server;

import com.pureneko.buildswarm.util.TagIO;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.pureneko.buildswarm.BuildSwarm;
import com.pureneko.buildswarm.data.*;
import com.pureneko.buildswarm.network.Network;
import com.pureneko.buildswarm.util.UserMessageException;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.*;
import net.minecraft.util.FileUtil;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.PackType;
import net.minecraft.world.level.storage.LevelResource;

/** The editor owns one override pack in the current world. Source packs are never modified. */
final class WorldStructurePack {
    private static final String NAME = "buildswarm_editor";
    private static final String PACK_ID = "file/" + NAME;
    private static boolean saving;

    private record Export(Identifier id, Identifier recipeId, boolean create, List<Cell> cells, List<Assembly> assemblies,
                          String category, List<Material> manual, boolean auto, boolean hidden, boolean allowSpecial) {}
    private record Output(Path path, byte[] content, boolean replace) {}

    static void save(ServerPlayer player, ServerActions.Session session, CompoundTag request) throws IOException {
        if (saving) throw new UserMessageException("editor.busy");
        if (request.getLongOr("revision", 0) != StructureCatalog.revision) throw new UserMessageException("editor.stale");

        var server = player.level().getServer();
        var export = prepare(player, session, request);
        var root = server.getWorldPath(LevelResource.DATAPACK_DIR).toAbsolutePath().normalize().resolve(NAME);
        var outputs = files(server, root, export);
        // The server pumps tasks while waiting for reloadResources, so another save can arrive mid-reload.
        saving = true;
        try {
            install(server, root, outputs, export);
        } finally {
            saving = false;
        }
        var result = Network.message("editor_result");
        result.putBoolean("ok", true);
        Network.send(player, result);
        ServerActions.notice(player, "editor.saved", export.id().toString());
    }

    private static Export prepare(ServerPlayer player, ServerActions.Session session, CompoundTag request) {
        boolean create = request.getBooleanOr("create", false);
        var id = checkedId(request.getStringOr("id", ""), "editor.invalid_id");
        if (id.equals(BlueprintService.ORDINARY)) throw new UserMessageException("editor.invalid_id");
        var existing = StructureCatalog.ALL.get(id);
        if (create && StructureCatalog.templateIds.contains(id)) throw new UserMessageException("editor.duplicate");
        if (!create && existing == null) throw new UserMessageException("editor.missing");
        var recipeId = recipeId(player.level().getServer(), id, create);

        List<Cell> cells;
        List<Assembly> assemblies;
        boolean allowSpecial;
        String category;
        if (create) {
            // Export only the preview resolved from the held item. The client cannot supply block data.
            var preview = BlueprintService.resolve(player);
            if (preview.parts().isEmpty() || !preview.equals(session.preview)) throw new UserMessageException("editor.preview_changed");
            cells = preview.parts().stream().flatMap(part -> part.cells().stream()).toList();
            assemblies = preview.parts().stream().flatMap(part -> part.assemblies().stream()).toList();
            allowSpecial = preview.parts().stream().anyMatch(Definition::allowSpecial);
            category = request.getStringOr("category", "").strip();
            if (!category.isEmpty()) {
                if (!category.contains(":")) category = id.getNamespace() + ":" + category;
                category = checkedId(category, "editor.invalid_category").toString();
            }
        } else {
            var original = StructureCatalog.recipesByStructure.get(id);
            cells = existing.cells();
            assemblies = existing.assemblies();
            allowSpecial = original != null && original.allowSpecial();
            category = existing.category();
        }
        com.pureneko.buildswarm.compat.Assemblies.validate(player.level(), cells, assemblies);
        List<Material> manual;
        try {
            manual = Material.readList(request, "manual", player.registryAccess());
        } catch (RuntimeException error) {
            BuildSwarm.LOG.debug("Invalid structure editor materials", error);
            throw new UserMessageException("editor.invalid_material");
        }
        boolean auto = request.getBooleanOr("auto", false);
        if (auto) {
            try {
                StructureMaterials.fromTemplate(cells);
            } catch (IllegalArgumentException error) {
                throw new UserMessageException("editor.unsupported");
            }
        } else if (manual.isEmpty() && !request.getBooleanOr("confirmFree", false)) {
            throw new UserMessageException("editor.confirm_free");
        }
        return new Export(id, recipeId, create, cells, assemblies, category, manual, auto, request.getBooleanOr("hidden", false), allowSpecial);
    }

    private static Identifier recipeId(MinecraftServer server, Identifier id, boolean create) {
        // A recipe can target a structure whose ID differs from the recipe's own path.
        var manager = server.getRecipeManager();
        var matches = manager.getRecipes().stream()
            .filter(holder -> holder.value() instanceof StructureRecipe recipe && recipe.structure().orElse(holder.id().identifier()).equals(id)).toList();
        if (matches.size() > 1 || create && !matches.isEmpty()) throw new UserMessageException("editor.duplicate");
        if (!matches.isEmpty()) return checkedId(matches.getFirst().id().identifier().toString(), "editor.invalid_id");
        if (manager.byKey(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.RECIPE,id)).isPresent()) throw new UserMessageException("editor.duplicate");
        return id;
    }

    private static Identifier checkedId(String value, String error) {
        var id = Identifier.tryParse(value);
        if (id == null) throw new UserMessageException(error);
        var path = id.getNamespace() + "/" + id.getPath();
        for (String part : path.split("/", -1)) {
            if (part.isEmpty() || part.equals(".") || part.equals("..") || !FileUtil.isValidPathSegment(part) || part.endsWith(".")) throw new UserMessageException(error);
        }
        if (!FileUtil.isPathPortable(Path.of(path))) throw new UserMessageException(error);
        return id;
    }

    private static Path file(Path root, Identifier id, String directory, String suffix) {
        var data = root.resolve("data");
        var target = data.resolve(id.getNamespace()).resolve(directory).resolve(id.getPath() + suffix).normalize();
        if (!target.startsWith(data)) throw new UserMessageException("editor.invalid_id");
        return target;
    }

    private static List<Output> files(MinecraftServer server, Path root, Export export) throws IOException {
        var files = new ArrayList<Output>();
        var meta = root.resolve("pack.mcmeta");
        checkPath(root, meta);
        if (!Files.exists(meta)) {
            var format = SharedConstants.getCurrentVersion().packVersion(PackType.SERVER_DATA);
            var version = "[" + format.major() + "," + format.minor() + "]";
            var json = "{\"pack\":{\"min_format\":" + version + ",\"max_format\":" + version + ",\"description\":\"BuildSwarm world structures\"}}";
            files.add(new Output(meta, json.getBytes(StandardCharsets.UTF_8), false));
        }
        if (export.create()) {
            var data = new ByteArrayOutputStream();
            var structure = Voxels.write(export.cells());
            Assembly.write(structure, export.assemblies());
            NbtIo.writeCompressed(structure, data);
            files.add(new Output(file(root, export.id(), "buildswarm/structures", ".nbt"), data.toByteArray(), false));
            if (!export.category().isEmpty()) {
                var group = Identifier.parse(export.category());
                var path = file(root, group, "buildswarm/categories", ".json");
                checkPath(root, path);
                files.add(new Output(path, categoryJson(server, path, group, export.id()), true));
            }
        }
        var recipe = new JsonObject();
        recipe.addProperty("type", "buildswarm:structure");
        recipe.addProperty("structure", export.id().toString());
        recipe.addProperty("allow_special_blocks", export.allowSpecial());
        recipe.addProperty("auto_materials", export.auto());
        recipe.addProperty("hidden", export.hidden());
        if (!export.category().isEmpty()) recipe.addProperty("category", export.category());
        var materials = new JsonArray();
        for (var material : export.manual()) materials.add(material.json(server.registryAccess()));
        recipe.add("materials", materials);
        var target = file(root, export.recipeId(), "recipe", ".json");
        files.add(new Output(target, recipe.toString().getBytes(StandardCharsets.UTF_8), !export.create()));
        return files;
    }

    private static byte[] categoryJson(MinecraftServer server, Path path, Identifier group, Identifier id) throws IOException {
        var resource = server.getResourceManager().getResource(group.withPath("buildswarm/categories/" + group.getPath() + ".json"));
        var category = new JsonObject();
        // A previously exported pack may have been disabled since the last edit.
        boolean local = Files.exists(path);
        if (local || resource.isPresent()) {
            try (var reader = local ? Files.newBufferedReader(path) : resource.orElseThrow().openAsReader()) {
                category = JsonParser.parseReader(reader).getAsJsonObject();
            }
        }
        var members = category.has("structures") ? category.getAsJsonArray("structures") : new JsonArray();
        if (!members.contains(new JsonPrimitive(id.toString()))) members.add(id.toString());
        category.add("structures", members);
        return category.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static void install(MinecraftServer server, Path root, List<Output> files, Export export) throws IOException {
        var repo = server.getPackRepository();
        var previous = List.copyOf(repo.getSelectedIds());
        var backups = new LinkedHashMap<Path, byte[]>();
        boolean reloading = false;
        try {
            for (var output : files) {
                var path = output.path();
                checkPath(root, path);
                boolean exists = Files.exists(path);
                if (exists && !output.replace()) throw new UserMessageException("editor.duplicate");
                var before = exists ? Files.readAllBytes(path) : null;
                write(path, output.content(), exists);
                backups.put(path, before);
            }
            reloading = true;
            repo.reload();
            if (!repo.isAvailable(PACK_ID)) throw new IOException("Pack unavailable: " + PACK_ID);
            var selected = new ArrayList<>(previous);
            selected.remove(PACK_ID);
            selected.add(PACK_ID);
            server.reloadResources(selected).join();
            verify(export);
        } catch (Exception error) {
            for (var backup : backups.entrySet()) {
                try {
                    checkPath(root, backup.getKey());
                    if (backup.getValue() == null) Files.deleteIfExists(backup.getKey());
                    else write(backup.getKey(), backup.getValue(), true);
                } catch (Exception restoreFailure) {
                    error.addSuppressed(restoreFailure);
                }
            }
            if (reloading) {
                try {
                    repo.reload();
                    server.reloadResources(previous).join();
                } catch (Exception reloadFailure) {
                    error.addSuppressed(reloadFailure);
                }
            }
            throw error;
        }
    }

    private static void verify(Export export) throws IOException {
        var loaded = StructureCatalog.ALL.get(export.id());
        var recipe = StructureCatalog.recipesByStructure.get(export.id());
        boolean grouped = !export.create() || export.category().isEmpty() || StructureCatalog.CATEGORIES.stream()
            .anyMatch(c -> c.id().toString().equals(export.category()) && c.structures().contains(export.id()));
        if (loaded == null || !loaded.buildable() || recipe == null || !grouped || !loaded.cells().equals(export.cells())
            || !loaded.assemblies().equals(export.assemblies())
            || recipe.hidden() != export.hidden() || recipe.autoMaterials() != export.auto() || recipe.allowSpecial() != export.allowSpecial()
            || !loaded.category().equals(export.category()) || !recipe.materials().orElse(List.of()).equals(export.manual())) {
            throw new IOException("Exported structure did not reload: " + export.id());
        }
    }

    private static void checkPath(Path root, Path target) throws IOException {
        if (!target.startsWith(root)) throw new IOException("Destination outside the editor pack");
        var path = root.getParent();
        for (var part : root.getParent().relativize(target)) {
            if (Files.exists(path, LinkOption.NOFOLLOW_LINKS)) {
                var attrs = Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
                if (!attrs.isDirectory() || attrs.isOther()) throw new IOException("Unsafe editor pack directory");
            }
            path = path.resolve(part);
        }
        if (Files.exists(target, LinkOption.NOFOLLOW_LINKS) && !Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Unsafe editor pack file");
        }
    }

    private static void write(Path path, byte[] bytes, boolean replace) throws IOException {
        Files.createDirectories(path.getParent());
        var temp = Files.createTempFile(path.getParent(), ".buildswarm-", ".tmp");
        try {
            Files.write(temp, bytes);
            if (replace) {
                try {
                    Files.move(temp, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                } catch (AtomicMoveNotSupportedException unsupported) {
                    Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING);
                }
            } else {
                // ATOMIC_MOVE can replace an existing destination even without REPLACE_EXISTING.
                Files.move(temp, path);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    static void failure(ServerPlayer player, Exception error) {
        if (!(error instanceof UserMessageException) || error.getSuppressed().length > 0) {
            BuildSwarm.LOG.warn("Structure export failed", error);
        }
        var message = error instanceof UserMessageException known ? known.component() : Component.translatable("buildswarm.editor.failed");
        var result = Network.message("editor_result");
        result.putLong("revision", StructureCatalog.revision);
        result.putString("error", TagIO.toJson(message, player.registryAccess()));
        Network.send(player, result);
    }
}
