/**
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.eform;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;

import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

/** Publishes the editor's blank page images with a library-authorized template save. */
public final class EFormPdfPages {
    private static final Pattern PAGE = Pattern.compile("pdf-(?:(\\d{8})-)?[0-9a-f]{32}\\.png");
    private static final DateTimeFormatter PAGE_DATE = DateTimeFormatter.ofPattern("uuuuMMdd")
            .withResolverStyle(ResolverStyle.STRICT);
    private static final LocalDate MIN_PAGE_DATE = LocalDate.of(2026, 1, 1);
    private static final int MAX_PAGES = 20;
    private static final int MAX_ENCODED = 12 * 1024 * 1024;
    private static final int MAX_EDGE = 2000;

    private EFormPdfPages() { }

    /** Recognizes names reserved for generated pages, including case-insensitive filesystem matches. */
    public static boolean isPageName(String filename) {
        return canonicalPageName(filename) != null;
    }

    /** Return the server UTC date stamp used in newly generated PDF page filenames. */
    public static String currentPageDate() {
        return LocalDate.now(ZoneOffset.UTC).format(PAGE_DATE);
    }

    /** Return the exact ASCII name used in template HTML, or null for an ordinary library image. */
    public static String canonicalPageName(String filename) {
        if (filename == null) {
            return null;
        }
        String canonical = filename.toLowerCase(java.util.Locale.ROOT);
        var match = PAGE.matcher(canonical);
        if (!match.matches()) {
            return null;
        }
        if (match.group(1) != null && parseDate(match.group(1)) == null) {
            return null;
        }
        return canonical;
    }

    /** Return the UTC date embedded in a generated page filename, or null for undated or ordinary names. */
    public static LocalDate pageDate(String filename) {
        if (filename == null) {
            return null;
        }
        var match = PAGE.matcher(filename.toLowerCase(java.util.Locale.ROOT));
        if (!match.matches() || match.group(1) == null) {
            return null;
        }
        return parseDate(match.group(1));
    }

    private static LocalDate parseDate(String digits) {
        try {
            return LocalDate.parse(digits, PAGE_DATE);
        } catch (DateTimeParseException _) {
            return null;
        }
    }

    private static boolean isValidPublishName(String name, LocalDate todayUtc) {
        if (name == null) {
            return false;
        }
        var match = PAGE.matcher(name);
        if (!match.matches()) {
            return false;
        }
        if (match.group(1) == null) {
            return true;
        }
        LocalDate date = parseDate(match.group(1));
        return date != null && !date.isBefore(MIN_PAGE_DATE) && !date.isAfter(todayUtc);
    }

    /** Whether the visual editor may import PDFs. The eform.pdf_import.enabled property defaults to true. */
    public static boolean enabled() {
        return Boolean.parseBoolean(CarlosProperties.getInstance().getProperty("eform.pdf_import.enabled", "true"));
    }

    /** Existing HTML-only requests never require an image directory or the feature flag. */
    public static void save(JsonNode pages, String html, Runnable persist) throws IOException {
        if (pages == null) {
            persist.run();
            return;
        }
        if (!enabled()) {
            throw new IOException("PDF import disabled");
        }
        File directory = PathValidationUtils.resolveConfiguredDirectory(
                CarlosProperties.getInstance().getEformImageDirectory(), "EFORM_IMAGES_DIR");
        publish(directory, pages, html, persist);
    }

    static void publish(File directory, JsonNode pages, String html, Runnable persist) throws IOException {
        JsonNode names = pages.get("names");
        String pngs = pages.path("pngs").textValue();
        if (!pages.isObject() || pages.size() != 2 || names == null || !names.isArray()
                || names.isEmpty() || names.size() > MAX_PAGES
                || pngs == null || pngs.length() > MAX_ENCODED + names.size() - 1) {
            throw new IOException("Invalid PDF page count");
        }
        String[] encodedPages = pngs.split(",", -1);
        if (encodedPages.length != names.size()) {
            throw new IOException("Invalid PDF page count");
        }
        Path parent = PathValidationUtils.validateGeneratedChildPath("extractFolder", directory).toPath();
        Files.createDirectories(parent);
        Path staging = Files.createTempDirectory(parent, "pdf-");
        Map<Path, Path> staged = new LinkedHashMap<>();
        try {
            LocalDate todayUtc = LocalDate.now(ZoneOffset.UTC);
            int remaining = MAX_ENCODED;
            for (int i = 0; i < names.size(); i++) {
                String name = names.get(i).textValue();
                String encoded = encodedPages[i];
                if (!isValidPublishName(name, todayUtc) || !html.contains("${oscar_image_path}" + name)
                        || encoded.isEmpty() || encoded.length() > remaining) {
                    throw new IOException("Invalid PDF page");
                }
                remaining -= encoded.length();
                Path target = PathValidationUtils.validateGeneratedChildPath(name, directory).toPath();
                if (staged.containsKey(target)) {
                    throw new IOException("Duplicate PDF page");
                }
                Path file = PathValidationUtils.validateGeneratedChildPath(name, staging.toFile()).toPath();
                staged.put(target, file);
                writePng(encoded, file);
            }
            commit(directory, staged, persist);
        } finally {
            staged.values().forEach(EFormPdfPages::cleanup);
            cleanup(staging);
        }
    }

    private static void commit(File directory, Map<Path, Path> staged, Runnable persist) throws IOException {
        try (var _ = EFormImagePublicationLock.acquire(directory)) {
            publishAndPersist(staged, persist);
        }
    }

    private static void publishAndPersist(Map<Path, Path> staged, Runnable persist) throws IOException {
        Map<Path, Path> published = new LinkedHashMap<>();
        try {
            for (var entry : staged.entrySet()) {
                if (linkPage(entry.getKey(), entry.getValue())) {
                    published.put(entry.getKey(), entry.getValue());
                }
            }
            persist.run();
        } catch (IOException | RuntimeException | Error failure) {
            // Roll back under the publication lock, then propagate the original failure unchanged.
            EFormExportZip.rollbackPublishedAssets(published, failure);
            throw failure;
        }
    }

    private static boolean linkPage(Path target, Path staged) throws IOException {
        try {
            Files.createLink(target, staged);
            return true;
        } catch (FileAlreadyExistsException conflict) {
            // A retry after a lost response can reuse exactly the same published
            // bytes. Never replace or roll back a file from a previous request.
            if (Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS) && Files.mismatch(target, staged) == -1) {
                return false;
            }
            throw conflict;
        }
    }

    // Decode dimensions before allocating pixels. Re-encoding drops metadata and trailing bytes.
    private static void writePng(String encoded, Path file) throws IOException {
        var reader = ImageIO.getImageReadersByFormatName("png").next();
        try (var in = new MemoryCacheImageInputStream(new ByteArrayInputStream(Base64.getDecoder().decode(encoded)))) {
            reader.setInput(in, true, true);
            if (reader.getWidth(0) > MAX_EDGE || reader.getHeight(0) > MAX_EDGE) {
                throw new IOException("Excessive PDF page dimensions");
            }
            try (var raw = Files.newOutputStream(file, StandardOpenOption.CREATE_NEW);
                 var out = new MemoryCacheImageOutputStream(raw)) {
                if (!ImageIO.write(reader.read(0), "png", out)) {
                    throw new IOException("Missing PNG writer");
                }
            }
        } catch (IllegalArgumentException ex) {
            throw new IOException("Invalid PDF page encoding", ex);
        } finally {
            reader.dispose();
        }
    }

    private static void cleanup(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException ex) {
            MiscUtils.getLogger().warn("Could not clean staged PDF page, causeType={}", ex.getClass().getSimpleName());
        }
    }
}
