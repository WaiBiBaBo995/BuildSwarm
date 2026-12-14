package com.pureneko.buildswarm.client;

import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import javax.imageio.ImageIO;
import net.minecraft.client.renderer.block.model.BlockModel;
import net.minecraft.client.resources.metadata.animation.AnimationMetadataSection;
import net.minecraft.world.item.ItemDisplayContext;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ConstructorRayModelTest {
    private static final String ROOT = "/assets/buildswarm/";

    private static String text(String path) throws IOException {
        try (var stream = ConstructorRayModelTest.class.getResourceAsStream(ROOT + path)) {
            assertNotNull(stream, path);
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test void scanShaderBlendsItsTranslucentFanAndLens() throws IOException {
        var shader = JsonParser.parseString(text("shaders/core/scan_beam.json")).getAsJsonObject();
        var blend = shader.getAsJsonObject("blend");
        assertNotNull(blend, "1.20.1 defaults to opaque rendering without an explicit blend state");
        assertEquals("add", blend.get("func").getAsString());
        assertEquals("srcalpha", blend.get("srcrgb").getAsString());
        assertEquals("1-srcalpha", blend.get("dstrgb").getAsString());
    }

    @Test void demolitionOverrideKeepsTheBuildPoseAndBody() throws IOException {
        var base = BlockModel.fromString(text("models/item/constructor_ray.json"));
        var override = base.getOverrides().stream()
            .filter(o -> o.getModel().toString().equals("buildswarm:item/constructor_ray_demolish"))
            .findFirst().orElseThrow();
        var predicates = override.getPredicates().toList();
        assertEquals(1, predicates.size());
        assertEquals("buildswarm:demolish", predicates.get(0).getProperty().toString());
        assertEquals(1f, predicates.get(0).getValue());
        var variant = BlockModel.fromString(text("models/" + override.getModel().getPath() + ".json"));
        assertTrue(variant.getOverrides().isEmpty());
        assertEquals(base.getMaterial("#1"), variant.getMaterial("#1"));
        for (var slot : ItemDisplayContext.values()) {
            if (slot == ItemDisplayContext.NONE || slot.isModded()) continue;
            assertTrue(variant.getTransforms().hasTransform(slot));
            assertEquals(base.getTransforms().getTransform(slot), variant.getTransforms().getTransform(slot));
        }
    }

    @Test void frontAndThreeIndicatorFacesShareTheThreeSecondPulse() throws IOException {
        var variant = BlockModel.fromString(text("models/item/constructor_ray_demolish.json"));
        var pulse = variant.getMaterial("#0").texture();
        assertEquals("buildswarm:item/constructor_ray_demolish_pulse", pulse.toString());
        long faces = variant.getElements().stream().flatMap(e -> e.faces.values().stream())
            .filter(f -> variant.getMaterial(f.texture).texture().equals(pulse)).count();
        assertEquals(4, faces);
        String path = "textures/" + pulse.getPath() + ".png";
        var meta = AnimationMetadataSection.SERIALIZER.fromJson(
            JsonParser.parseString(text(path + ".mcmeta")).getAsJsonObject().getAsJsonObject("animation"));
        assertTrue(meta.isInterpolatedFrames());
        var image = ImageIO.read(getClass().getResource(ROOT + path));
        var frame = meta.calculateFrameSize(image.getWidth(), image.getHeight());
        assertEquals(60, image.getHeight() / frame.height() * meta.getDefaultFrameTime());
    }
}
