package com.thelads.core.config;

import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import java.util.function.Supplier;

/** A heading or a note between the options of a settings page. Holds no value. */
public final class LabelOption extends Option {
    private final Supplier<String> text;
    private final boolean heading;

    public LabelOption(String name, Supplier<String> text, boolean heading) {
        super(name);
        this.text = text;
        this.heading = heading;
    }

    public String getText() { return text.get(); }
    public boolean isHeading() { return heading; }
    @Override public JsonElement save() { return JsonNull.INSTANCE; }
    @Override public void load(JsonElement ignored) {}
}
