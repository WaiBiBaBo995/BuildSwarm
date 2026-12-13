package com.pureneko.buildswarm.util;

import net.minecraft.network.chat.Component;

public class UserMessageException extends IllegalArgumentException {
    private final Component component;

    public UserMessageException(String key, Object... arguments) {
        this(Component.translatable("buildswarm." + key, arguments));
    }

    protected UserMessageException(Component component) {
        super(component.getString());
        this.component = component;
    }

    public Component component() {
        return component;
    }
}
