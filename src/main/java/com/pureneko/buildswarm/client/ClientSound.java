package com.pureneko.buildswarm.client;

import com.pureneko.buildswarm.ClientConfig;
import lombok.var;
import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.PositionedSoundRecord;
import net.minecraft.init.SoundEvents;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.*;

final class ClientSound {
    private ClientSound() {}
    static void receive(NBTTagCompound tag) {
        if(!ClientConfig.SOUNDS.get()) return;
        var id=Legacy.id(tag.getString("sound"));
        if(id==null) return;
        var sound=SoundEvent.REGISTRY.getObject(id);
        if(sound==null) return;
        var instance=new PositionedSoundRecord(sound,SoundCategory.BLOCKS,volume()*tag.getFloat("volume"),
            tag.getFloat("pitch"),(float)tag.getDouble("AtX"),(float)tag.getDouble("AtY"),(float)tag.getDouble("AtZ"));
        Minecraft.getMinecraft().getSoundHandler().playSound(instance);
    }
    static void click() {
        if(ClientConfig.SOUNDS.get()) Minecraft.getMinecraft().getSoundHandler()
            .playSound(PositionedSoundRecord.getRecord(SoundEvents.UI_BUTTON_CLICK,1.12f,volume()*0.55f));
    }
    static void switchMode(boolean demolition) {
        if(ClientConfig.SOUNDS.get()) Minecraft.getMinecraft().getSoundHandler().playSound(PositionedSoundRecord.getRecord(
            demolition?SoundEvents.BLOCK_TRIPWIRE_CLICK_ON:SoundEvents.BLOCK_TRIPWIRE_CLICK_OFF,demolition?0.86f:1.15f,volume()*0.45f));
    }
    private static float volume() { return ClientConfig.VOLUME.get().floatValue(); }
}
