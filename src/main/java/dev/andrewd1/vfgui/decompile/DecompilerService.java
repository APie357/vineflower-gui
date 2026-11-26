package dev.andrewd1.vfgui.decompile;

import dev.andrewd1.vfgui.model.Archive;
import org.jetbrains.java.decompiler.main.decompiler.BaseDecompiler;
import org.jetbrains.java.decompiler.main.extern.IContextSource;
import org.jetbrains.java.decompiler.main.extern.IFernflowerLogger;
import org.jetbrains.java.decompiler.main.extern.IResultSaver;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.jar.Manifest;

/** Runs Vineflower and caches its output per (archive, outer class path). */
public final class DecompilerService {
    /** Number of outer classes decompiled per Vineflower run in bulk mode. */
    private static final int BATCH_SIZE = 128;

    public interface Progress {
        void update(int done, int total);
    }

    private final ExecutorService interactive = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "vineflower-interactive");
        t.setDaemon(true);
        return t;
    });
    private final Map<String, String> cache = new ConcurrentHashMap<>();
    private final AtomicInteger generation = new AtomicInteger();
    private volatile DecompilerOptions options;
    private volatile Consumer<String> messageListener = m -> {};

    public DecompilerService(DecompilerOptions options) {
        this.options = options.copy();
    }

    public DecompilerOptions options() {
        return options.copy();
    }

    /** Replaces the options and invalidates every cached result. */
    public void setOptions(DecompilerOptions newOptions) {
        this.options = newOptions.copy();
        generation.incrementAndGet();
        cache.clear();
    }

    public void setMessageListener(Consumer<String> listener) {
        this.messageListener = listener == null ? m -> {} : listener;
    }

    public void forget(Archive archive) {
        String prefix = archive.id() + "!";
        cache.keySet().removeIf(k -> k.startsWith(prefix));
    }

    private static String key(Archive a, String path) {
        return a.id() + "!" + path;
    }

    public String cached(Archive archive, String outerPath) {
        return cache.get(key(archive, outerPath));
    }

    /** Decompiles one outer class (with its nested classes) in the background. Cancel the future to skip it if not yet started. */
    public CompletableFuture<String> decompile(Archive archive, String outerPath) {
        String hit = cached(archive, outerPath);
        if (hit != null) return CompletableFuture.completedFuture(hit);
        CompletableFuture<String> f = new CompletableFuture<>();
        interactive.execute(() -> {
            if (f.isDone()) return;
            try {
                f.complete(decompileNow(archive, outerPath));
            } catch (Throwable t) {
                f.completeExceptionally(t);
            }
        });
        return f;
    }

    /** Decompiles one outer class synchronously on the calling thread. */
    public String decompileNow(Archive archive, String outerPath) {
        String hit = cached(archive, outerPath);
        if (hit != null) return hit;
        int gen = generation.get();
        Map<String, String> out = run(archive, archive.classFamily(outerPath), options);
        String src = out.get(outerPath);
        if (src == null) {
            src = "// Vineflower produced no output for " + outerPath + "\n";
        }
        if (gen == generation.get()) cache.put(key(archive, outerPath), src);
        return src;
    }

    /**
     * Decompiles every outer class of the archive, in batches, on the calling thread.
     * Results are cached; the returned map is ordered like the archive.
     */
    public Map<String, String> decompileAll(Archive archive, Progress progress, BooleanSupplier cancelled) {
        List<String> outers = archive.outerClassPaths();
        Map<String, String> result = new LinkedHashMap<>();
        List<String> pending = new ArrayList<>();
        for (String p : outers) {
            String hit = cached(archive, p);
            if (hit != null) result.put(p, hit);
            else pending.add(p);
        }
        int total = outers.size();
        int done = result.size();
        if (progress != null) progress.update(done, total);

        DecompilerOptions opts = options;
        int gen = generation.get();
        for (int i = 0; i < pending.size(); i += BATCH_SIZE) {
            if (cancelled != null && cancelled.getAsBoolean()) break;
            List<String> batch = pending.subList(i, Math.min(pending.size(), i + BATCH_SIZE));
            List<String> family = new ArrayList<>();
            for (String outer : batch) family.addAll(archive.classFamily(outer));
            Map<String, String> out = run(archive, family, opts);
            for (String outer : batch) {
                String src = out.getOrDefault(outer, "// Vineflower produced no output for " + outer + "\n");
                result.put(outer, src);
                if (gen == generation.get()) cache.put(key(archive, outer), src);
            }
            done += batch.size();
            if (progress != null) progress.update(done, total);
        }
        // Restore archive order.
        Map<String, String> ordered = new LinkedHashMap<>();
        for (String p : outers) {
            String s = result.get(p);
            if (s != null) ordered.put(p, s);
        }
        return ordered;
    }

    /** Runs a single Vineflower pass over the given class entries. Returns entry path -> source for each emitted class. */
    private Map<String, String> run(Archive archive, List<String> classPaths, DecompilerOptions opts) {
        Map<String, String> out = new HashMap<>();
        Map<String, String> pathByName = new HashMap<>();
        for (String p : classPaths) {
            String cn = archive.classOfPath(p);
            if (cn != null) pathByName.putIfAbsent(cn, p);
        }
        ArchiveContextSource source = ArchiveContextSource.source(archive, classPaths, saver -> new CaptureSink(out, pathByName));
        Map<String, Object> props = opts.toVineflowerMap();
        props.putAll(archive.decompilerProperties());
        BaseDecompiler decompiler = new BaseDecompiler(NoopSaver.INSTANCE, props, new Logger(messageListener));
        decompiler.addSource(source);
        decompiler.addLibrary(ArchiveContextSource.library(archive));
        decompiler.decompileContext();
        return out;
    }

    private record CaptureSink(Map<String, String> out, Map<String, String> pathByName) implements IContextSource.IOutputSink {
        @Override
        public void begin() {}

        @Override
        public void acceptClass(String qualifiedName, String fileName, String content, int[] mapping) {
            String path = pathByName.get(qualifiedName);
            if (path != null && content != null) out.put(path, content);
        }

        @Override
        public void acceptDirectory(String directory) {}

        @Override
        public void acceptOther(String path) {}

        @Override
        public void close() {}
    }

    private static final class Logger extends IFernflowerLogger {
        private final Consumer<String> listener;

        Logger(Consumer<String> listener) {
            this.listener = listener;
            setSeverity(Severity.WARN);
        }

        @Override
        public void writeMessage(String message, Severity severity) {
            if (accepts(severity)) listener.accept(severity + ": " + message);
        }

        @Override
        public void writeMessage(String message, Severity severity, Throwable t) {
            if (!accepts(severity)) return;
            StringWriter sw = new StringWriter();
            t.printStackTrace(new PrintWriter(sw));
            listener.accept(severity + ": " + message + "\n" + sw);
        }
    }

    /** Output goes through {@link CaptureSink}; the saver only needs to exist. */
    private enum NoopSaver implements IResultSaver {
        INSTANCE;

        @Override public void saveFolder(String path) {}
        @Override public void copyFile(String source, String path, String entryName) {}
        @Override public void saveClassFile(String path, String qualifiedName, String entryName, String content, int[] mapping) {}
        @Override public void createArchive(String path, String archiveName, Manifest manifest) {}
        @Override public void saveDirEntry(String path, String archiveName, String entryName) {}
        @Override public void copyEntry(String source, String path, String archiveName, String entry) {}
        @Override public void saveClassEntry(String path, String archiveName, String qualifiedName, String entryName, String content) {}
        @Override public void closeArchive(String path, String archiveName) {}
    }
}
