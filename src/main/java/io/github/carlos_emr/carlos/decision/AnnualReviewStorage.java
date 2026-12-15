/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.decision;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import jakarta.servlet.ServletContext;

import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.List;

/** Keeps annual-review configuration separate from uploaded documents and the deployed application. */
final class AnnualReviewStorage {
    private static final String SETTING = "ANNUAL_REVIEW_CONFIG_DIR";
    private static final List<String> UPLOADS = List.of("DOCUMENT_DIR", "INCOMINGDOCUMENT_DIR", "EFORM_IMAGES_DIR",
            "DOCUMENT_CACHE_DIR", "FAX_INCOMING_DIR", "INVOICE_DIR", "HOME_DIR", "UPLOAD_DIR");

    private AnnualReviewStorage() { }

    static Path override(ServletContext context, String filename) throws IOException {
        Path root = directory(context);
        if (root == null) return null;
        Path file = root.resolve(PathValidationUtils.validateStrictFileName(filename));
        if (Files.notExists(file, LinkOption.NOFOLLOW_LINKS)) return null;
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) || !Files.isReadable(file)) {
            throw new IOException("Annual review configuration is unreadable");
        }
        return file;
    }

    static Path destination(ServletContext context, String filename) throws IOException {
        Path root = directory(context);
        if (root == null) throw new IOException("Set ANNUAL_REVIEW_CONFIG_DIR before editing");
        if (Files.notExists(root, LinkOption.NOFOLLOW_LINKS)) {
            try {
                Files.createDirectory(root);
            } catch (FileAlreadyExistsException concurrentCreation) {
                // Another clinic node can initialize the directory at the same time.
            }
        }
        if (!Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS)) throw invalidDirectory();
        return root.resolve(PathValidationUtils.validateStrictFileName(filename));
    }

    private static Path directory(ServletContext context) throws IOException {
        CarlosProperties properties = CarlosProperties.getInstance();
        String configured = properties.getProperty(SETTING);
        String documents = properties.getProperty("DOCUMENT_DIR");
        try {
            Path root;
            if (configured != null && !configured.isBlank()) {
                root = Path.of(configured);
            } else if (documents != null && !documents.isBlank()) {
                // Debian and devcontainer both provision a private, writable parent of document/.
                Path storage = Path.of(documents).normalize();
                if (!storage.isAbsolute() || storage.getNameCount() < 2 || !storage.endsWith("document")) return null;
                root = storage.resolveSibling("annual-review-config");
            } else {
                return null;
            }
            if (!root.isAbsolute() || root.getParent() == null || Files.isSymbolicLink(root)) throw invalidDirectory();
            root = PathValidationUtils.resolveConfiguredDirectory(root.toString(), SETTING).toPath();
            if (root.getParent() == null) throw invalidDirectory();
            rejectOverlap(root, context.getRealPath("/"));
            for (String setting : UPLOADS) {
                rejectOverlap(root, properties.getProperty(setting));
            }
            if (documents == null || documents.isBlank()) {
                String base = properties.getProperty("BASE_DOCUMENT_DIR");
                if (base != null && !base.isBlank()) rejectOverlap(root, Path.of(base, "document").toString());
            }
            return root;
        } catch (InvalidPathException | SecurityException invalid) {
            throw new IOException("Invalid annual review configuration directory", invalid);
        }
    }

    private static void rejectOverlap(Path root, String excluded) throws IOException {
        if (excluded == null || excluded.isBlank()) return;
        Path other = PathValidationUtils.resolveConfiguredDirectory(excluded, "application or upload directory").toPath();
        if (root.startsWith(other) || other.startsWith(root)) throw invalidDirectory();
    }

    private static IOException invalidDirectory() {
        return new IOException("Invalid annual review configuration directory");
    }
}
