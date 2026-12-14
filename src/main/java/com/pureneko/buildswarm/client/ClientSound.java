package com.pureneko.buildswarm.client;

import com.pureneko.buildswarm.ClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;

final class ClientSound {
    private ClientSound() {}
    static void receive(CompoundTag tag) {
        if(!ClientConfig.SOUNDS.get()) return;
        var id=Identifier.tryParse(tag.getStringOr("sound",""));
        if(id==null) return;
        var sound=BuiltInRegistries.SOUND_EVENT.getValue(id);
        if(sound==null) return;
        var instance=new SimpleSoundInstance(sound,SoundSource.BLOCKS,volume()*tag.getFloatOr("volume",0f),
            tag.getFloatOr("pitch",0f),RandomSource.create(),tag.getDoubleOr("AtX",0d),tag.getDoubleOr("AtY",0d),tag.getDoubleOr("AtZ",0d));
        Minecraft.getInstance().getSoundManager().play(instance);
    }
    static void click() {
        if(ClientConfig.SOUNDS.get()) Minecraft.getInstance().getSoundManager()
            .play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(),1.12f,volume()*0.55f));
    }
    static void switchMode(boolean demolition) {
        if(ClientConfig.SOUNDS.get()) Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(
            demolition?SoundEvents.TRIPWIRE_CLICK_ON:SoundEvents.TRIPWIRE_CLICK_OFF,demolition?0.86f:1.15f,volume()*0.45f));
    }
    private static float volume() { return ClientConfig.VOLUME.get().floatValue(); }
}
