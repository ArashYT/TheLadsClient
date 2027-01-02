package com.thelads.core.v26_2.speed.boot;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Finds the include lines of a shader, and says so when it cannot be sure to have found all of them. */
public final class ShaderIncludes {
    private static final Pattern LINE = Pattern.compile("(?m)^[ \\t]*#[ \\t]*include[ \\t]*[<\"]([^<>\"\\r\\n]+)[>\"]");
    private static final Pattern WORD = Pattern.compile("\\binclude\\b");

    private ShaderIncludes() {}

    /** The names in order, or null if there is a use of "include" (or a split line) this does not understand. */
    public static List<String> of(String source) {
        if (source.contains("\\\n") || source.contains("\\\r")) return null;
        List<String> names = new ArrayList<>();
        for (Matcher m = LINE.matcher(source); m.find(); ) {
            if (WORD.matcher(m.group(1)).find()) return null;
            names.add(m.group(1));
        }
        int words = 0;
        for (Matcher m = WORD.matcher(source); m.find(); ) words++;
        return words == names.size() ? names : null;
    }
}
