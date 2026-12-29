/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.eform.util;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.utility.FileValidationException;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import java.io.IOException;
import java.io.InputStream;
import java.nio.channels.Channels;
import java.nio.file.DirectoryStream;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.OpenOption;
import java.nio.file.Path;
import java.nio.file.SecureDirectoryStream;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributeView;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Optional;
import java.util.Set;

/**
 * Finds the file that an eForm names in a folder of its own below the eForm image folder, for
 * example {@code clinic/visit.png}. A name without a folder stays with
 * {@link io.github.carlos_emr.carlos.eform.actions.DisplayImageController#getImageFile}.
 *
 * <p>Every part of the name is checked by itself. The folders are then opened one inside the other
 * without following links, so that a folder exchanged for a link meanwhile cannot lead outside.</p>
 */
public final class EFormAssetResolver {

    /** Folders and the file name together. */
    static final int MAX_NAME_PARTS = 32;

    private static final Set<OpenOption> READ_NO_LINK = Set.of(StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS);

    /** An open file. Its size was read from the same folder handle, before the file was opened. */
    public record OpenAsset(InputStream content, long size) implements AutoCloseable {
        @Override
        public void close() throws IOException {
            content.close();
        }
    }

    private EFormAssetResolver() {
    }

    /** Whether the name has a folder part. */
    public static boolean isInSubfolder(String name) {
        return name != null && name.indexOf('/') >= 0;
    }

    /** The last part of the name. */
    public static String fileNameOf(String name) {
        return name.substring(name.lastIndexOf('/') + 1);
    }

    /**
     * Checks a file name, with or without folders before it.
     *
     * @return the same name
     * @throws FileValidationException if a part is empty, hidden, {@code ..} or no plain name, or if
     *                                 there are too many parts
     */
    public static String validateName(String name) {
        if (!isInSubfolder(name)) {
            return PathValidationUtils.validatePathComponent(name, "imagefile");
        }
        String[] parts = name.split("/", -1);
        if (parts.length > MAX_NAME_PARTS) {
            throw new FileValidationException(PathValidationUtils.INVALID_FILENAME_MESSAGE);
        }
        for (String part : parts) {
            PathValidationUtils.validatePathComponent(part, "imagefile");
        }
        return name;
    }

    /**
     * The content type of a file in a subfolder: a picture, style sheet, script or JSON file. HTML and
     * letter templates are editor documents, which are read from the image folder itself only.
     */
    public static Optional<String> contentTypeInSubfolder(String name) {
        return EFormAssetContentType.forFilename(fileNameOf(name)).filter(type -> !type.startsWith("text/html"));
    }

    /**
     * Opens a file in a subfolder.
     *
     * @return empty when the exact path has no such file: also for a link, a folder or another special file
     * @throws FileValidationException if the name is not acceptable
     */
    // FindSecBugs PATH_TRAVERSAL_IN: each part is checked by validateName and opened inside its parent without links
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "each part is checked by validateName and opened inside its parent without links")
    public static Optional<OpenAsset> openInSubfolder(String name) throws IOException {
        String[] parts = validateName(name).split("/");
        Deque<DirectoryStream<Path>> folders = new ArrayDeque<>();
        try {
            folders.push(Files.newDirectoryStream(Path.of(CarlosProperties.getInstance().getEformImageDirectory())));
            if (!(folders.peek() instanceof SecureDirectoryStream<Path> folder)) {
                MiscUtils.getLogger().error("eForm files in subfolders cannot be read: "
                        + "the file system of the eForm image folder has no secure directory streams");
                return Optional.empty();
            }
            for (int i = 0; i < parts.length - 1; i++) {
                folder = folder.newDirectoryStream(Path.of(parts[i]), LinkOption.NOFOLLOW_LINKS);
                folders.push(folder);
            }
            Path file = Path.of(parts[parts.length - 1]);
            BasicFileAttributes attributes = folder.getFileAttributeView(
                    file, BasicFileAttributeView.class, LinkOption.NOFOLLOW_LINKS).readAttributes();
            if (!attributes.isRegularFile()) {
                return Optional.empty();
            }
            return Optional.of(new OpenAsset(
                    Channels.newInputStream(folder.newByteChannel(file, READ_NO_LINK)), attributes.size())); // NOSONAR java:S2095 - the OpenAsset closes it, and its caller closes that
        } catch (FileSystemException | InvalidPathException _) {
            // Not there, not a folder, a link or not readable: for the form the file is missing.
            return Optional.empty();
        } finally {
            for (DirectoryStream<Path> open : folders) {
                open.close();
            }
        }
    }

    /** Whether the exact path in a subfolder has a file with content. */
    static boolean hasContentInSubfolder(String name) throws IOException {
        Optional<OpenAsset> found = openInSubfolder(name);
        if (found.isEmpty()) {
            return false;
        }
        try (OpenAsset asset = found.get()) {
            return asset.size() > 0;
        }
    }
}
