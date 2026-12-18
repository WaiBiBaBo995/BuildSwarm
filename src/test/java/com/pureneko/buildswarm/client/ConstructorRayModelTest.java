package com.pureneko.buildswarm.client;

import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import javax.imageio.ImageIO;
import lombok.var;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ConstructorRayModelTest {
    private static final String ROOT="/assets/buildswarm/";
    private static JsonObject json(String path) throws IOException {
        try(InputStream stream=ConstructorRayModelTest.class.getResourceAsStream(ROOT+path)) {
            assertNotNull(stream,path);
            return new JsonParser().parse(new InputStreamReader(stream,StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }

    @Test void demolitionOverrideKeepsTheBuildPoseAndBody() throws IOException {
        var base=json("models/item/constructor_ray.json");
        var override=base.getAsJsonArray("overrides").get(0).getAsJsonObject();
        assertEquals("buildswarm:item/constructor_ray_demolish",override.get("model").getAsString());
        assertEquals(1,override.getAsJsonObject("predicate").get("buildswarm:demolish").getAsInt());
        var variant=json("models/item/constructor_ray_demolish.json");
        assertFalse(variant.has("overrides"));
        assertEquals(base.getAsJsonObject("textures").get("1"),variant.getAsJsonObject("textures").get("1"));
        assertEquals(base.get("display"),variant.get("display"));
    }
    @Test void frontAndThreeIndicatorFacesShareTheThreeSecondPulse() throws IOException {
        var variant=json("models/item/constructor_ray_demolish.json");
        String pulse=variant.getAsJsonObject("textures").get("0").getAsString();
        assertEquals("buildswarm:item/constructor_ray_demolish_pulse",pulse);
        int faces=0;
        for(JsonElement element:variant.getAsJsonArray("elements"))
            for(var face:element.getAsJsonObject().getAsJsonObject("faces").entrySet())
                if("#0".equals(face.getValue().getAsJsonObject().get("texture").getAsString())) faces++;
        assertEquals(4,faces);
        String path="textures/"+pulse.split(":")[1]+".png";
        var meta=json(path+".mcmeta").getAsJsonObject("animation");
        assertTrue(meta.get("interpolate").getAsBoolean());
        var image=ImageIO.read(getClass().getResource(ROOT+path));
        assertEquals(60,image.getHeight()/image.getWidth()*meta.get("frametime").getAsInt());
    }
}
