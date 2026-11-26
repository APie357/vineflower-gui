package dev.andrewd1.vfgui.model;

import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Helpers for mapping archive entry paths to class names. */
public final class ClassPaths {
    private static final Pattern MULTI_RELEASE = Pattern.compile("^META-INF/versions/\\d+/(.*)$");
    private static final String[] CLASS_ROOTS = {"BOOT-INF/classes/", "WEB-INF/classes/"};

    private ClassPaths() {}

    /** Returns the internal class name for a class entry path, or null if the path is not a class. */
    public static String internalName(String path, boolean jmod) {
        if (!path.endsWith(".class")) return null;
        String p = path;
        if (jmod) {
            if (!p.startsWith("classes/")) return null;
            p = p.substring("classes/".length());
        }
        for (String root : CLASS_ROOTS) {
            if (p.startsWith(root)) {
                p = p.substring(root.length());
                break;
            }
        }
        Matcher m = MULTI_RELEASE.matcher(p);
        if (m.matches()) p = m.group(1);
        return p.substring(0, p.length() - ".class".length());
    }

    /** True when the path is a nested class (contains '$') whose outer class file exists. */
    public static boolean isInnerWithOuter(String path, Predicate<String> exists) {
        int slash = path.lastIndexOf('/');
        String file = path.substring(slash + 1);
        int dollar = file.indexOf('$');
        if (dollar <= 0) return false;
        String outer = path.substring(0, slash + 1) + file.substring(0, dollar) + ".class";
        return exists.test(outer);
    }

    /** "com/foo/Bar" -> "Bar" */
    public static String simpleName(String internalName) {
        String s = internalName.substring(internalName.lastIndexOf('/') + 1);
        return s;
    }

    /** "com/foo/Bar" -> "com.foo.Bar" */
    public static String dotted(String internalName) {
        return internalName.replace('/', '.');
    }

    public static String fileName(String path) {
        return path.substring(path.lastIndexOf('/') + 1);
    }
}
