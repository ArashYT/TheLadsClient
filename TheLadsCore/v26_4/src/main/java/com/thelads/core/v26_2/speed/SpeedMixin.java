package com.thelads.core.v26_2.speed;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** On every Lads Speed mixin class: what it belongs to. {@link SpeedMixinPlugin} applies no mixin without it. */
@Retention(RetentionPolicy.CLASS)
@Target(ElementType.TYPE)
public @interface SpeedMixin {
    /** The id of its {@link com.thelads.core.perf.speed.SpeedFeature}, like "ui.snappy". */
    String feature();

    /** Ids of mods that do the same or change the same code: with any of them installed this one mixin is left out. */
    String[] rivals() default {};
}
