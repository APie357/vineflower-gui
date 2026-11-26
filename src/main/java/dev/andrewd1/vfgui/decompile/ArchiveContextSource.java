package dev.andrewd1.vfgui.decompile;

import dev.andrewd1.vfgui.model.Archive;
import org.jetbrains.java.decompiler.main.extern.IContextSource;
import org.jetbrains.java.decompiler.main.extern.IResultSaver;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Exposes an {@link Archive} to Vineflower.
 * <ul>
 *   <li>As a <b>source</b>: only the given class entry paths are decompiled.</li>
 *   <li>As a <b>library</b>: lazy, answering class lookups on demand so type information resolves.</li>
 * </ul>
 */
final class ArchiveContextSource implements IContextSource {
    private final Archive archive;
    private final boolean library;
    /** internal name -> entry path, for the classes this source owns (source mode only). */
    private final Map<String, String> owned = new HashMap<>();
    private final Function<IResultSaver, IOutputSink> sinkFactory;

    private ArchiveContextSource(Archive archive, boolean library, Function<IResultSaver, IOutputSink> sinkFactory) {
        this.archive = archive;
        this.library = library;
        this.sinkFactory = sinkFactory;
    }

    static ArchiveContextSource library(Archive archive) {
        return new ArchiveContextSource(archive, true, null);
    }

    static ArchiveContextSource source(Archive archive, Collection<String> classPaths, Function<IResultSaver, IOutputSink> sinkFactory) {
        ArchiveContextSource s = new ArchiveContextSource(archive, false, sinkFactory);
        for (String p : classPaths) {
            String cn = archive.classOfPath(p);
            if (cn != null) s.owned.putIfAbsent(cn, p);
        }
        return s;
    }

    @Override
    public String getName() {
        return (library ? "library " : "source ") + archive.name();
    }

    @Override
    public boolean isLazy() {
        return library;
    }

    @Override
    public Entries getEntries() {
        if (library) return Entries.EMPTY;
        List<Entry> classes = new ArrayList<>(owned.size());
        for (String cn : owned.keySet()) classes.add(Entry.atBase(cn));
        return new Entries(classes, List.of(), List.of());
    }

    private String pathFor(String className) {
        String p = library ? null : owned.get(className);
        return p != null ? p : (library ? archive.pathOfClass(className) : null);
    }

    @Override
    public boolean hasClass(String className) {
        return pathFor(className) != null;
    }

    @Override
    public byte[] getClassBytes(String className) throws IOException {
        String p = pathFor(className);
        return p == null ? null : archive.read(p);
    }

    @Override
    public InputStream getInputStream(String resource) throws IOException {
        if (resource.endsWith(CLASS_SUFFIX)) {
            byte[] b = getClassBytes(resource.substring(0, resource.length() - CLASS_SUFFIX.length()));
            if (b != null) return new ByteArrayInputStream(b);
        }
        return null;
    }

    @Override
    public IOutputSink createOutputSink(IResultSaver saver) {
        return sinkFactory == null ? null : sinkFactory.apply(saver);
    }
}
