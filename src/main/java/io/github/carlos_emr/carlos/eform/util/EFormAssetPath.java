/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.eform.util;

import java.io.IOException;
import java.nio.channels.Channels;
import java.nio.channels.SeekableByteChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.NotDirectoryException;
import java.nio.file.Path;
import java.nio.file.SecureDirectoryStream;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributeView;
import java.util.Set;

import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.utility.FileValidationException;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;

/**
 * Resolves OSCAR 19 assets restored below eform/images. The full relative name is the asset
 * identity in both the editor and the PDF grant. Never search other folders for a namesake.
 */
public final class EFormAssetPath {

    // Each directory walk holds one descriptor per level until the stream closes.
    private static final int MAX_COMPONENTS = 32;

    private EFormAssetPath() {
    }

    /**
     * Validates the once-decoded imagefile value. Preserve every character, including spaces,
     * and use the same component checks as flat PDF assets. Only '/' separates components.
     */
    static String validate(String name) {
        if (name == null || !name.contains("/")) {
            return PathValidationUtils.validatePathComponent(name, "imagefile");
        }
        checkedParts(name);
        return name;
    }

    private static String[] checkedParts(String name) {
        // A positive limit retains empty trailing components and bounds the number allocated.
        String[] parts = name.split("/", MAX_COMPONENTS + 1);
        if (parts.length > MAX_COMPONENTS) {
            throw new FileValidationException("Too many eForm asset path components");
        }
        for (String part : parts) {
            PathValidationUtils.validatePathComponent(part, "imagefile");
        }
        assetType(parts[parts.length - 1]);
        return parts;
    }

    private static String assetType(String leaf) {
        // Editor documents have their own routes and origin policy. Keep those flat.
        return EFormAssetContentType.forFilename(leaf)
                .filter(type -> !"text/html".equals(type))
                .orElseThrow(() -> new IllegalArgumentException("Unsupported eform asset type"));
    }

    /**
     * Streams a subfolder asset after the caller's normal eForm or render authorization.
     * The configured root is trusted. All descendants are opened relative to held directory
     * handles, without following links or reopening a checked string path.
     */
    public static void serveNested(String name, HttpServletResponse response) throws IOException {
        final String[] parts;
        try {
            parts = checkedParts(name);
        } catch (IllegalArgumentException unsupported) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Unsupported eform asset type");
            return;
        }
        if (parts.length < 2) {
            throw new FileValidationException("Expected a nested eForm asset");
        }
        String type = assetType(parts[parts.length - 1]);
        try {
            withFile(parts, file -> {
                response.setContentType(type);
                response.setHeader("X-Content-Type-Options", "nosniff");
                response.setHeader("Content-Disposition", "inline");
                if ("image/svg+xml".equals(type)) {
                    response.setHeader("Content-Security-Policy", "sandbox");
                }
                return Channels.newInputStream(file).transferTo(response.getOutputStream());
            });
        } catch (NoSuchFileException | NotDirectoryException missing) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
        }
    }

    /** Test a runtime stamp by opening the exact file that the browser would request. */
    static boolean isPresent(String name) throws IOException {
        try {
            return withFile(checkedParts(name), file -> true);
        } catch (NoSuchFileException | NotDirectoryException missing) {
            return false;
        }
    }

    /** Inspect the same clinic script the PDF browser will receive, within the AP lookup limit. */
    static String readClinicScript(String name, int maxBytes) throws IOException {
        String[] parts = checkedParts(name);
        if (!"text/javascript".equals(assetType(parts[parts.length - 1]))) {
            return "";
        }
        return withFile(parts, file -> {
            byte[] bytes = Channels.newInputStream(file).readNBytes(maxBytes + 1);
            return bytes.length > maxBytes ? "" : new String(bytes, StandardCharsets.UTF_8);
        });
    }

    @FunctionalInterface
    private interface AssetReader<T> {
        T read(SeekableByteChannel file) throws IOException;
    }

    private static <T> T withFile(String[] parts, AssetReader<T> reader) throws IOException {
        Path root = Path.of(CarlosProperties.getInstance().getEformImageDirectory());
        try (DirectoryStream<Path> directory = Files.newDirectoryStream(root)) {
            if (!(directory instanceof SecureDirectoryStream<Path> secure)) {
                throw new FileValidationException("Cannot securely open nested eForm assets");
            }
            return withFile(secure, parts, 0, reader);
        }
    }

    private static <T> T withFile(SecureDirectoryStream<Path> directory, String[] parts, int index,
                                  AssetReader<T> reader) throws IOException {
        Path component = Path.of(parts[index]);
        var attrs = directory.getFileAttributeView(component, BasicFileAttributeView.class,
                LinkOption.NOFOLLOW_LINKS).readAttributes();
        if (index < parts.length - 1) {
            if (!attrs.isDirectory()) {
                throw new NoSuchFileException("Expected an asset directory");
            }
            try (var child = directory.newDirectoryStream(component, LinkOption.NOFOLLOW_LINKS)) {
                return withFile(child, parts, index + 1, reader);
            }
        }
        if (!attrs.isRegularFile()) {
            throw new NoSuchFileException("Expected a regular asset file");
        }
        try (var file = directory.newByteChannel(component, Set.of(StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS))) {
            if (file.size() == 0) {
                throw new NoSuchFileException("Empty asset");
            }
            return reader.read(file);
        }
    }
}
