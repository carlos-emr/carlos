/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.engine.compiler;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan.Asset;
import io.github.carlos_emr.carlos.form.engine.spec.JsonSchema;
import io.github.carlos_emr.carlos.form.engine.spec.SpecException;
import io.github.carlos_emr.carlos.form.engine.spec.SpecException.Code;
import io.github.carlos_emr.carlos.form.engine.spec.StrictJson;
import java.awt.Dimension;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.zip.CRC32;
import javax.imageio.ImageIO;
import org.apache.commons.codec.digest.DigestUtils;
import org.openpdf.text.pdf.PdfReader;

/** Every byte of one package directory, read once. Construction proves that the files are exactly those of the manifest. */
final class PackageFiles {
    static final String MANIFEST = "manifest.json";
    private static final long MAX_BYTES = 64L << 20;
    /** The manifest lists 256 files, and a path has at most five parts. */
    private static final int MAX_FILES = 257;
    private static final int MAX_DEPTH = 5;
    private static final Map<String, String> MEDIA = Map.of("png", "image/png", "jpg", "image/jpeg", "jpeg", "image/jpeg",
            "pdf", "application/pdf");
    private static final Map<String, byte[]> SIGNATURES = Map.of("image/png", new byte[] {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1a, '\n'},
            "image/jpeg", new byte[] {(byte) 0xff, (byte) 0xd8, (byte) 0xff}, "application/pdf", "%PDF-".getBytes(StandardCharsets.US_ASCII));

    private final Path directory;
    private final Map<String, byte[]> files = new TreeMap<>();
    private final Map<String, JsonNode> parsed = new HashMap<>();
    private final Set<String> unused;
    private final Map<String, Asset> media = new LinkedHashMap<>();
    private final Cursor manifest;
    private final String digest;
    private long bytes;

    PackageFiles(Path directory) throws SpecException {
        this.directory = directory;
        try {
            if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) throw refused(MANIFEST, "The package directory is missing");
            read(directory, "", 1);
        } catch (IOException | SecurityException _) {
            throw refused(MANIFEST, "The package cannot be read");
        }
        if (!files.containsKey(MANIFEST)) throw refused(MANIFEST, "is missing");
        digest = DigestUtils.sha256Hex(files.get(MANIFEST));
        manifest = Cursor.root(MANIFEST, StrictJson.read(files.get(MANIFEST), MANIFEST));
        JsonSchema.of("manifest").check(manifest.node(), MANIFEST);
        var listed = manifest.at("sha256");
        for (var file : files.keySet()) {
            if (!file.equals(MANIFEST) && !listed.at(file).exists()) throw new SpecException(Code.DIGEST, file, "", "is not listed in the manifest");
        }
        for (var file : listed.entries()) {
            var content = files.get(file.key());
            if (content == null) throw new SpecException(Code.DIGEST, file.key(), "", "is listed in the manifest but missing");
            if (!DigestUtils.sha256Hex(content).equals(file.text())) throw new SpecException(Code.DIGEST, file.key(), "", "does not have the digest of the manifest");
        }
        unused = new HashSet<>(files.keySet());
        unused.removeAll(Set.of(MANIFEST, "LICENSE.md", "NOTICE.md"));
        for (var file : unused) {
            if (!file.endsWith(".json")) media.put(file, media(file, listed.at(file).text()));
        }
    }

    Cursor manifest() {
        return manifest;
    }

    /** SHA-256 of the exact manifest bytes. */
    String digest() {
        return digest;
    }

    Map<String, Asset> media() {
        return media;
    }

    /** Parsed file, checked against a schema of the specification unless {@code schema} is null. */
    Cursor json(String path, String schema) throws SpecException {
        if (!path.endsWith(".json") || !files.containsKey(path)) throw refused(path, "is missing");
        var known = parsed.get(path);
        if (known == null) {
            known = StrictJson.read(files.get(path), path);
            if (schema != null) JsonSchema.of(schema).check(known, path);
            parsed.put(path, known);
        }
        use(path);
        return Cursor.root(path, known);
    }

    /** Companion file, which the attachment binds by path and digest. */
    Cursor companion(Cursor link, String schema) throws SpecException {
        String path = link.text("path", "");
        if (!link.at("sha256").node().equals(manifest.at("sha256").at(path).node())) {
            throw link.error(Code.DIGEST, "does not bind a file of the manifest with its digest");
        }
        return json(path, schema);
    }

    void use(String path) {
        unused.remove(path);
    }

    void requireAllUsed() throws SpecException {
        if (!unused.isEmpty()) throw new SpecException(Code.REFERENCE, unused.stream().sorted().findFirst().orElseThrow(), "", "is not used by the package");
    }

    private static SpecException refused(String file, String message) {
        return new SpecException(Code.UNREADABLE, file, "", message);
    }

    private void read(Path parent, String prefix, int depth) throws IOException, SpecException {
        try (var entries = Files.newDirectoryStream(parent)) {
            for (Path entry : entries) {
                String name = prefix + entry.getFileName();
                var attributes = Files.readAttributes(entry, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
                if (attributes.isRegularFile()) {
                    if (files.size() == MAX_FILES) throw new SpecException(Code.LIMIT, name, "", "is more than the 256 files of a package");
                    files.put(name, content(entry, name, attributes.size()));
                } else if (attributes.isDirectory() && depth < MAX_DEPTH) {
                    int before = files.size();
                    read(entry, name + '/', depth + 1);
                    if (files.size() == before) throw refused(name, "is an empty directory");
                } else {
                    throw refused(name, "is not a plain file or directory of a package");
                }
            }
        }
    }

    private byte[] content(Path path, String name, long size) throws IOException, SpecException {
        bytes += size;
        if (size == 0) throw refused(name, "is empty");
        if (size > StrictJson.MAX_BYTES || bytes > MAX_BYTES) throw new SpecException(Code.LIMIT, name, "", "makes a file larger than 16 MiB or the package larger than 64 MiB");
        try (var input = Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS)) {
            var content = input.readNBytes((int) size + 1);
            if (content.length != size) throw refused(name, "changed while it was read");
            return content;
        }
    }

    private Asset media(String path, String sha256) throws SpecException {
        var content = files.get(path);
        String type = MEDIA.get(path.substring(path.lastIndexOf('.') + 1));
        byte[] signature = type == null ? new byte[0] : SIGNATURES.get(type);
        if (type == null || content.length < signature.length || !Arrays.equals(signature, 0, signature.length, content, 0, signature.length)) {
            throw refused(path, "is not a PNG, JPEG or PDF file with the right extension");
        }
        if (type.startsWith("image/")) {
            requireSize(path, content, type);
            if (!isWhole(content, type)) throw refused(path, "is a damaged picture, or has something behind it");
        }
        return new Asset(path, sha256, type, directory.resolve(path));
    }

    /** The digest only proves that the picture is the one of the author. It can have been cut off before. */
    private static boolean isWhole(byte[] content, String type) {
        var bytes = ByteBuffer.wrap(content);
        if (type.equals("image/jpeg")) return bytes.getShort(content.length - 2) == (short) 0xFFD9;
        // A PNG file is a row of chunks: length, name, data, checksum of name and data. The last one is IEND.
        int at = SIGNATURES.get(type).length;
        while (content.length - at >= 12) {
            int length = bytes.getInt(at);
            if (length < 0 || length > content.length - at - 12) return false;
            var checksum = new CRC32();
            checksum.update(content, at + 4, length + 4);
            if (bytes.getInt(at + 8 + length) != (int) checksum.getValue()) return false;
            boolean last = bytes.getInt(at + 4) == 0x49454E44;
            at += length + 12;
            if (last) return at == content.length;
        }
        return false;
    }

    /** A small file can declare an enormous picture. */
    private static void requireSize(String path, byte[] content, String type) throws SpecException {
        var pixels = pixels(path, content, type);
        if ((long) pixels.width * pixels.height > Asset.MAX_PIXELS) throw new SpecException(Code.LIMIT, path, "", "has more than 34 million pixels");
    }

    /**
     * What a chart is measured in: the pixels of a picture or the points of a page as it is shown.
     *
     * @param page of a PDF file, from 1
     */
    Dimension size(Asset asset, int page) throws SpecException {
        String path = asset.path();
        if (asset.contentType().startsWith("image/")) return pixels(path, files.get(path), asset.contentType());
        try (var reader = new PdfReader(files.get(path))) {
            if (page > reader.getNumberOfPages()) throw new SpecException(Code.REFERENCE, path, "", "has no page " + page);
            var shown = reader.getPageSizeWithRotation(page);
            return new Dimension((int) Math.ceil(shown.getWidth()), (int) Math.ceil(shown.getHeight()));
        } catch (IOException | RuntimeException _) {
            throw refused(path, "cannot be read as PDF");
        }
    }

    /** Only the header of the picture is read. */
    private static Dimension pixels(String path, byte[] content, String type) throws SpecException {
        var readers = ImageIO.getImageReadersByMIMEType(type);
        if (!readers.hasNext()) throw refused(path, "cannot be read as a picture");
        var reader = readers.next();
        try (var input = ImageIO.createImageInputStream(new ByteArrayInputStream(content))) {
            reader.setInput(input, true, true);
            return new Dimension(reader.getWidth(0), reader.getHeight(0));
        } catch (IOException | RuntimeException _) {
            throw refused(path, "cannot be read as a picture");
        } finally {
            reader.dispose();
        }
    }
}
