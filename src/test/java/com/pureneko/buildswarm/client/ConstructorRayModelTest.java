package com.pureneko.buildswarm.client;

import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import javax.imageio.ImageIO;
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

    private static com.google.gson.JsonObject json(String path) throws IOException {
        return JsonParser.parseString(text(path)).getAsJsonObject();
    }

    @Test void demolitionOverrideKeepsTheBuildPoseAndBody() throws IOException {
        var selector=json("items/constructor_ray.json").getAsJsonObject("model");
        assertEquals("minecraft:condition",selector.get("type").getAsString());
        assertEquals("buildswarm:demolish",selector.get("property").getAsString());
        assertEquals("buildswarm:item/constructor_ray",selector.getAsJsonObject("on_false").get("model").getAsString());
        assertEquals("buildswarm:item/constructor_ray_demolish",selector.getAsJsonObject("on_true").get("model").getAsString());
        var base=json("models/item/constructor_ray.json");
        var variant=json("models/item/constructor_ray_demolish.json");
        assertEquals(base.getAsJsonObject("textures").get("1"),variant.getAsJsonObject("textures").get("1"));
        assertEquals(8,base.getAsJsonObject("display").size());
        assertEquals(base.get("display"),variant.get("display"));
    }

    @Test void frontAndThreeIndicatorFacesShareTheThreeSecondPulse() throws IOException {
        var variant=json("models/item/constructor_ray_demolish.json");
        String pulse=variant.getAsJsonObject("textures").get("0").getAsString();
        assertEquals("buildswarm:item/constructor_ray_demolish_pulse",pulse);
        int faces=0;
        for(var element:variant.getAsJsonArray("elements"))
            for(var face:element.getAsJsonObject().getAsJsonObject("faces").entrySet())
                if("#0".equals(face.getValue().getAsJsonObject().get("texture").getAsString())) faces++;
        assertEquals(4,faces);
        String path="textures/"+pulse.substring(pulse.indexOf(':')+1)+".png";
        var meta=json(path+".mcmeta").getAsJsonObject("animation");
        assertTrue(meta.get("interpolate").getAsBoolean());
        var image=ImageIO.read(getClass().getResource(ROOT+path));
        assertEquals(60,image.getHeight()/image.getWidth()*meta.get("frametime").getAsInt());
    }
}
