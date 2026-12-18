package com.pureneko.buildswarm.util;

import net.minecraft.util.text.*;

public class UserMessageException extends IllegalArgumentException {
    private final ITextComponent component;

    public UserMessageException(String key, Object... arguments) {
        this(new TextComponentTranslation("buildswarm." + key, arguments));
    }

    protected UserMessageException(ITextComponent component) {
        super(component.getUnformattedText());
        this.component = component;
    }

    public ITextComponent component() {
        return component;
    }
}
