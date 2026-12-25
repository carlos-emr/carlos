/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.patientportal;

import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.FileAttribute;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.regex.Pattern;

/**
 * The quarantine for files patients send through myCarlos (issue #282; the contract's "Virus
 * scanning"): where each opened file waits for the scanner and the remaining checks, before anything
 * reaches a chart, an inbox or the document store.
 *
 * <p>It is one directory, configured by {@value #DIRECTORY_KEY}, that must lie outside
 * {@code DOCUMENT_DIR} (and not contain it), so no document screen can reach a file here. Each file
 * is named by a generated token (a random UUID, which is what {@code mycarlos_inbound_send_file}
 * records), never the patient's file name; every name is checked as a single generated component of
 * the directory with {@link PathValidationUtils}. Files are created new (an existing name or link is
 * an error), owner-only where the file system has POSIX permissions, and read without following a
 * link. Nothing here logs.
 *
 * @since 2026-12-15
 */
final class PortalMyCarlosSendQuarantine {
    /** The quarantine directory setting. */
    static final String DIRECTORY_KEY = "patient_portal.mycarlos.send.quarantine_dir";

    private static final Pattern TOKEN =
            Pattern.compile("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");
    private static final boolean POSIX = FileSystems.getDefault().supportedFileAttributeViews().contains("posix");

    /** A file came in longer than the size it was declared with; nothing of it is kept. */
    static final class LargerThanDeclaredException extends IOException {
        private static final long serialVersionUID = 1L;

        LargerThanDeclaredException() {
            super("file larger than declared");
        }
    }

    private final File root;

    /**
     * @param root the quarantine directory; created owner-only if it does not exist
     * @param documentDirectory {@code DOCUMENT_DIR}, which the quarantine must not be in or contain
     * @throws IOException if the directory cannot be created
     * @throws SecurityException if the quarantine and the document store overlap
     */
    PortalMyCarlosSendQuarantine(File root, File documentDirectory) throws IOException {
        File canonicalRoot = Objects.requireNonNull(root, "root").getCanonicalFile();
        File documents = Objects.requireNonNull(documentDirectory, "documentDirectory").getCanonicalFile();
        if (within(canonicalRoot, documents) || within(documents, canonicalRoot)) {
            throw new SecurityException("the myCarlos quarantine must be outside the document store");
        }
        if (!canonicalRoot.isDirectory()) {
            if (POSIX) {
                Files.createDirectories(canonicalRoot.toPath(),
                        PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")));
            } else {
                Files.createDirectories(canonicalRoot.toPath());
            }
        }
        this.root = PathValidationUtils.validateConfiguredDirectory(canonicalRoot.getPath(), "quarantine");
    }

    /**
     * The quarantine named by CARLOS's settings.
     *
     * @param lookup the settings, key to value
     * @throws PatientPortalConfigurationException if {@value #DIRECTORY_KEY} is not set
     * @throws IOException if {@code DOCUMENT_DIR} is not usable or the directory cannot be created
     */
    static PortalMyCarlosSendQuarantine fromSettings(Function<String, String> lookup) throws IOException {
        String configured = lookup.apply(DIRECTORY_KEY);
        if (configured == null || configured.isBlank()) {
            throw new PatientPortalConfigurationException(DIRECTORY_KEY + " is not set");
        }
        File directory = PathValidationUtils.resolveConfiguredDirectory(configured.strip(), "quarantine");
        return new PortalMyCarlosSendQuarantine(directory, PathValidationUtils.getRequiredDocumentDirectory());
    }

    private static boolean within(File candidate, File directory) {
        Path path = candidate.toPath();
        Path base = directory.toPath();
        return path.equals(base) || path.startsWith(base);
    }

    /**
     * Stores one opened file under a new token.
     *
     * @param plain the file's plain bytes
     * @param declaredBytes the size the sender declared; more than that is refused
     * @return the token that names the file from now on
     * @throws LargerThanDeclaredException if the stream is longer than declared (nothing is kept)
     * @throws IOException if the file cannot be written (nothing is kept)
     */
    String store(InputStream plain, long declaredBytes) throws IOException {
        Objects.requireNonNull(plain, "plain");
        if (declaredBytes < 0) {
            throw new IllegalArgumentException("declared size is negative");
        }
        String token = UUID.randomUUID().toString();
        Path path = fileFor(token).toPath();
        if (POSIX) {
            FileAttribute<?> ownerOnly =
                    PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------"));
            Files.createFile(path, ownerOnly);
        } else {
            Files.createFile(path);
        }
        boolean kept = false;
        try (OutputStream out = Files.newOutputStream(path, LinkOption.NOFOLLOW_LINKS,
                StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING)) {
            byte[] buffer = new byte[64 * 1024];
            long written = 0;
            int read;
            while ((read = plain.read(buffer)) != -1) {
                written += read;
                if (written > declaredBytes) {
                    throw new LargerThanDeclaredException();
                }
                out.write(buffer, 0, read);
            }
            kept = true;
        } finally {
            if (!kept) {
                Files.deleteIfExists(path);
            }
        }
        return token;
    }

    /**
     * Opens a stored file for reading (to scan it, hash it or file it).
     *
     * @throws IOException if there is no such file
     * @throws IllegalArgumentException if the token is not one this store makes
     */
    InputStream open(String token) throws IOException {
        return Files.newInputStream(fileFor(token).toPath(), LinkOption.NOFOLLOW_LINKS, StandardOpenOption.READ);
    }

    /**
     * The stored file itself, for a reader that needs random access (the PDF check). Refuses
     * anything that is not a regular file here, a link included.
     *
     * @throws NoSuchFileException if the token names no stored regular file
     * @throws IllegalArgumentException if the token is not one this store makes
     */
    File file(String token) throws IOException {
        File file = fileFor(token);
        if (!Files.isRegularFile(file.toPath(), LinkOption.NOFOLLOW_LINKS)) {
            throw new NoSuchFileException("no such quarantine file");
        }
        return file;
    }

    /** Whether the token names a stored file. */
    boolean holds(String token) {
        return Files.isRegularFile(fileFor(token).toPath(), LinkOption.NOFOLLOW_LINKS);
    }

    /**
     * Deletes a stored file (after a finding, a refusal, an expiry, or once it is filed).
     *
     * @return whether there was a file to delete
     */
    boolean delete(String token) throws IOException {
        return Files.deleteIfExists(fileFor(token).toPath());
    }

    private File fileFor(String token) {
        if (token == null || !TOKEN.matcher(token).matches()) {
            throw new IllegalArgumentException("not a quarantine token");
        }
        return PathValidationUtils.validateGeneratedChildPath(token, root);
    }
}
