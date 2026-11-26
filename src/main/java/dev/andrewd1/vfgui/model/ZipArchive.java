package dev.andrewd1.vfgui.model;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Jar, zip, war, ear and jmod files. */
public final class ZipArchive extends Archive {
    private final ZipFile zip;
    private final boolean jmod;

    public ZipArchive(File file) throws IOException {
        super(file);
        // ZipFile tolerates the 4-byte jmod header since it locates entries via the central directory.
        this.zip = new ZipFile(file);
        this.jmod = file.getName().toLowerCase().endsWith(".jmod");
    }

    @Override
    protected boolean isJmod() {
        return jmod;
    }

    @Override
    protected List<String> listEntries() {
        List<String> out = new ArrayList<>();
        Enumeration<? extends ZipEntry> en = zip.entries();
        while (en.hasMoreElements()) {
            ZipEntry e = en.nextElement();
            if (!e.isDirectory()) out.add(e.getName());
        }
        return out;
    }

    @Override
    public byte[] read(String path) throws IOException {
        ZipEntry e = zip.getEntry(path);
        if (e == null) throw new IOException("No such entry: " + path);
        try (InputStream in = zip.getInputStream(e)) {
            return in.readAllBytes();
        }
    }

    @Override
    public void close() throws IOException {
        zip.close();
    }
}
