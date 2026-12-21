/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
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
package io.github.carlos_emr.carlos.form.structured.service;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

/**
 * Discover installed native form packages in an administrator-owned, read-only directory.
 * Each child holds one complete release. Stage replacements outside the tree before publishing.
 * Digests verify consistency with the local manifest. The installer establishes provenance.
 */
public final class InstalledFormService {
    private static final String EDITION = "edition";
    private static final String MANIFEST_LICENSE = "license";
    private static final String DEFINITION_FILE = "form.json";
    private static final String JSON_SUFFIX = ".json";

    private static final String PRE_PROFILE_MANIFESTS = "/native-forms/pre-profile-manifests.sha256";
    private static final String PRE_PROFILE_SHA256 =
            "e03f3622b8fa7e038c1351a95aa4ea7bece52818a5419dea72a7bb2c475a98c7";
    private static final int MAX_FORMS = 512;
    private static final int MAX_FILES = 128;
    private static final int MAX_PACKAGE_BYTES = 64 * 1024 * 1024;
    private static final int MAX_ASSET_BYTES = 16 * 1024 * 1024;
    private static final int MAX_MANIFEST_BYTES = 64 * 1024;
    private static final Set<String> MANIFEST_KEYS = Set.of("format", "id", EDITION, "language",
            "region", "release", MANIFEST_LICENSE, "sha256");
    private static final Pattern TOKEN = Pattern.compile("[A-Za-z0-9][A-Za-z0-9_.-]{0,127}");
    private static final Pattern ASSET = Pattern.compile("assets/[A-Za-z0-9][A-Za-z0-9_.-]{0,110}[.](png|pdf|json)");
    private static final Pattern SHA256 = Pattern.compile("[0-9a-f]{64}");

    private final FormBindingParser loader = new FormBindingParser();

    public record InstalledForm(String id, String edition, String release, String language,
                                String region, FormBindings bindings, String license,
                                Map<String, String> sha256) {
        public InstalledForm {
            sha256 = Map.copyOf(sha256);
        }
    }

    /** A bad edition stays unavailable, and its failure is separate from a missing installation. */
    public record Discovery(Map<String, InstalledForm> forms, Map<String, String> failures) {
        public Discovery {
            forms = Map.copyOf(forms);
            failures = Map.copyOf(failures);
        }
    }

    /** Strict verification for a complete delivery before installation. */
    public Map<String, InstalledForm> discover(Path root) throws IOException {
        var result = inspect(root);
        if (!result.failures().isEmpty()) {
            throw new IOException("Invalid installed form(s): " + result.failures());
        }
        return result.forms();
    }

    /**
     * Existing references are supplied by the trusted deployment or history inventory.
     * These are availability checks only. They do not control whether a new form is installed.
     * Historical release identity and digest checks still belong to the history resolver.
     */
    public Discovery inspect(Path root, Set<String> expectedIds) throws IOException {
        var expected = Set.copyOf(expectedIds);
        require(expected.size() <= MAX_FORMS && expected.stream().allMatch(TOKEN.asMatchPredicate()),
                "Invalid expected form IDs");
        var result = inspect(root);
        var failures = new HashMap<>(result.failures());
        for (String id : expected) {
            if (!result.forms().containsKey(id)) {
                failures.putIfAbsent(id, "Required package missing");
            }
        }
        return new Discovery(result.forms(), failures);
    }

    /**
     * A new site may have no installed packages. Pass known dependencies to the overload
     * above when inspecting an existing site. Surface failures before routing any requests.
     */
    public Discovery inspect(Path root) throws IOException {
        BasicFileAttributes attributes;
        try {
            attributes = attributes(root);
        } catch (NoSuchFileException _) {
            return new Discovery(Map.of(), Map.of());
        }
        require(attributes.isDirectory(), "Expected an installed forms directory");
        var forms = new HashMap<String, InstalledForm>();
        var failures = new HashMap<String, String>();
        int invalidNames = 0;
        try (var children = Files.newDirectoryStream(root)) {
            for (var dir : children) {
                String id = dir.getFileName().toString();
                require(forms.size() + failures.size() < MAX_FORMS, "Too many installed forms");
                if (!TOKEN.matcher(id).matches()) {
                    // Report invalid entries without copying unsafe names or masking a valid package ID.
                    failures.put("invalid entry #" + ++invalidNames, "Invalid name in forms directory");
                    continue;
                }
                require(!forms.containsKey(id) && !failures.containsKey(id), "Duplicate package");
                discoverPackage(dir, id, forms, failures);
            }
        } catch (DirectoryIteratorException failure) {
            throw failure.getCause();
        }
        return new Discovery(forms, failures);
    }

    /** Both projections originate from the same bytes verified against the manifest. */
    record Verified(InstalledForm form, JsonNode definition, String manifestDigest, Map<String, String> assets) {}

    /** Only a distinct historical pin in a format-2 catalogue identifies a verified archive. */
    Verified load(Path root, NativeFormCatalog.Route route, String requestedDigest) throws IOException {
        if (requestedDigest != null && route.active() != null && !route.active().equals(requestedDigest)) {
            require(route.manifests().contains(requestedDigest), "Unreviewed historical release");
            return loadPackage(root, route.id(), requestedDigest);
        }
        return load(root, route.id());
    }

    /** Resolve one installed package using the standard Questionnaire contract. */
    Verified load(Path root, String id) throws IOException {
        return loadPackage(root, id, null);
    }

    private Verified loadPackage(Path root, String id, String archiveDigest) throws IOException {
        require(root.isAbsolute() && attributes(root).isDirectory(), "Invalid forms root");
        require(TOKEN.matcher(id).matches(), "Invalid package ID");
        Path dir = root.resolve(id);
        BasicFileAttributes entry;
        try {
            entry = attributes(dir);
        } catch (NoSuchFileException _) {
            return null;
        }
        require(entry.isDirectory(), "Invalid package directory");
        return readPackage(dir, id, archiveDigest);
    }

    private Verified readPackage(Path dir, String id, String archiveDigest) throws IOException {
        byte[] raw = read(dir.resolve("manifest.json"), MAX_MANIFEST_BYTES);
        String manifestDigest = HexFormat.of().formatHex(sha256().digest(raw));
        require(archiveDigest == null || archiveDigest.equals(manifestDigest),
                "Native form release does not match the expected digest");
        var manifest = FormBindingParser.parse(raw);
        var assets = new HashMap<String, String>();
        var resources = new HashMap<String, byte[]>();
        require(manifest.isObject() && manifest.size() == MANIFEST_KEYS.size()
                && manifest.propertyStream().allMatch(e -> MANIFEST_KEYS.contains(e.getKey())),
                "Unexpected manifest schema");
        var format = manifest.path("format");
        require(format.isInt() && format.intValue() == 1, "Unsupported manifest format");
        require(id.equals(token(manifest, "id")), "Directory and manifest IDs differ");
        String edition = token(manifest, EDITION);
        String language = token(manifest, "language");
        String region = token(manifest, "region");
        String release = token(manifest, "release");
        String license = token(manifest, MANIFEST_LICENSE);

        var hashes = manifest.path("sha256");
        require(hashes.isObject() && hashes.size() <= MAX_FILES
                && hashes.has(DEFINITION_FILE) && hashes.has("LICENSE.md"), "Incomplete package inventory");
        // Resolve only paths enumerated on disk. The manifest never supplies a filesystem path.
        var files = inventory(dir);
        require(hashes.size() == files.size(), "Missing or unexpected package files");
        var digest = sha256();
        var verified = new HashMap<String, String>();
        var images = new HashSet<String>();
        var definition = readAssets(files, hashes, digest, verified, assets, images, resources);
        require(definition != null && id.equals(definition.path("id").textValue())
                && edition.equals(definition.path(EDITION).textValue())
                && language.equals(definition.path("locale").textValue())
                && license.equals(definition.path(MANIFEST_LICENSE).textValue()), "Manifest and form metadata differ");
        var source = questionnaireSource(id, release, manifestDigest, archiveDigest != null);
        definition = NativeQuestionnaire.project(id, release, definition, assets, resources, source);
        var bindings = loader.project(definition);
        verifyGeometry(assets, resources, definition, images);
        if (assets.containsKey(NativeFormRequirements.ASSET)) {
            NativeFormRequirements.read(FormBindingParser.parse(
                    assets.get(NativeFormRequirements.ASSET).getBytes(StandardCharsets.UTF_8)), bindings);
        }
        require(images.containsAll(bindings.imageKeys()), "Missing or invalid form image");
        return new Verified(new InstalledForm(id, edition, release, language, region, bindings,
                license, verified), definition, manifestDigest, Map.copyOf(assets));
    }

    /**
     * Only a distinct archive request for an exact, frozen manifest can use pre-profile layouts.
     * A catalog entry, release number or archive directory alone never grants the exception.
     */
    static NativeQuestionnaire.Source questionnaireSource(String id, String release, String digest,
                                                         boolean verifiedArchive) throws IOException {
        try (var input = InstalledFormService.class.getResourceAsStream(PRE_PROFILE_MANIFESTS)) {
            if (input == null) throw new NativeQuestionnaire.ProfileException("Missing historical form inventory");
            var inventory = input.readNBytes(MAX_MANIFEST_BYTES);
            if (!PRE_PROFILE_SHA256.equals(HexFormat.of().formatHex(sha256().digest(inventory)))) {
                throw new NativeQuestionnaire.ProfileException("Invalid historical form inventory");
            }
            String entry = digest + "  " + id + "/" + release;
            if (new String(inventory, StandardCharsets.US_ASCII).lines().noneMatch(entry::equals)) {
                return NativeQuestionnaire.Source.V1;
            }
            if (!verifiedArchive) {
                throw new NativeQuestionnaire.ProfileException(
                        "Historical package cannot be active. Install a v1 Questionnaire and archive the old release.");
            }
            return NativeQuestionnaire.Source.VERIFIED_ARCHIVE;
        }
    }

    private void discoverPackage(Path dir, String id, Map<String, InstalledForm> forms, Map<String, String> failures) {
        try {
            require(attributes(dir).isDirectory(), "Invalid package directory");
            forms.put(id, readPackage(dir, id, null).form());
        } catch (NativeQuestionnaire.ProfileException failure) {
            // Fixed diagnostics only. Never surface filenames or untrusted profile text.
            failures.put(id, failure.getMessage());
        } catch (IllegalArgumentException | IOException | DirectoryIteratorException _) {
            failures.put(id, "Invalid or unreadable package");
        }
    }

    private static void verifyGeometry(Map<String, String> assets, Map<String, byte[]> resources,
                                       JsonNode definition, Set<String> images) throws IOException {
        if (assets.containsKey(NativeGeometry.ASSET)) {
            require(resources.containsKey(NativeQuestionnaire.PRIMARY) && assets.containsKey("assets/workflow.json"),
                    "Page geometry requires a verified Questionnaire and workflow");
            var workflow = FormBindingParser.parse(assets.get("assets/workflow.json").getBytes(StandardCharsets.UTF_8));
            require(!workflow.has("referenceNotes") || ("assets/notes.pdf".equals(workflow.get("referenceNotes").textValue())
                    && assets.containsKey("assets/notes.pdf")), "Missing approved reference notes");
            var geometry = FormBindingParser.parse(assets.get(NativeGeometry.ASSET).getBytes(StandardCharsets.UTF_8));
            NativeGeometry.verify(geometry, definition, workflow, images);
            NativeQuestionnaire.verifyGeometry(assets, workflow, images);
        }
    }

    private static boolean decodePng(byte[] bytes, int width, int height) throws IOException {
        try (var input = new javax.imageio.stream.MemoryCacheImageInputStream(
                new java.io.ByteArrayInputStream(bytes))) {
            var readers = javax.imageio.ImageIO.getImageReadersByFormatName("PNG");
            if (!readers.hasNext()) throw new IOException("PNG reader unavailable");
            var reader = readers.next();
            try {
                reader.setInput(input, true, true);
                var decoded = reader.read(0);
                return decoded.getWidth() == width && decoded.getHeight() == height;
            } finally {
                reader.dispose();
            }
        }
    }

    private static String expectedDigest(JsonNode hashes, String name) throws IOException {
        String expected = hashes.path(name).textValue();
        require(expected != null && SHA256.matcher(expected).matches(), "Missing or invalid digest for " + name);
        return expected;
    }

    private static int byteLimit(String name) {
        return name.endsWith(JSON_SUFFIX) ? FormBindingParser.BYTE_LIMIT : MAX_ASSET_BYTES;
    }

    private static JsonNode readAssets(Map<String, Path> files, JsonNode hashes, MessageDigest digest,
                                       Map<String, String> verified, Map<String, String> assets, Set<String> images,
                                       Map<String, byte[]> resources) throws IOException {
        int remaining = MAX_PACKAGE_BYTES;
        JsonNode definition = null;
        for (var file : files.entrySet()) {
            String name = file.getKey();
            String expected = expectedDigest(hashes, name);
            int limit = byteLimit(name);
            byte[] bytes = read(file.getValue(), Math.min(limit, remaining));
            remaining -= bytes.length;
            String actual = HexFormat.of().formatHex(digest.digest(bytes));
            require(actual.equals(expected), "Digest mismatch for " + name);
            verified.put(name, actual);
            if (name.endsWith(".png")) {
                require(validPng(bytes), "Invalid package image");
                images.add(name);
                assets.put(name, "data:image/png;base64," + java.util.Base64.getEncoder().encodeToString(bytes));
            }
            if (name.matches("assets/(?:notes|all|page[1-9])[.]pdf")) {
                require(bytes.length >= 5 && new String(bytes, 0, 5, StandardCharsets.US_ASCII)
                        .equals("%PDF-"), "Invalid reference document");
                assets.put(name, java.util.Base64.getEncoder().encodeToString(bytes));
            }
            if (name.startsWith("assets/questionnaire") && name.endsWith(JSON_SUFFIX)) {
                resources.put(name, bytes);
            } else if (name.endsWith(JSON_SUFFIX)) {
                var data = FormBindingParser.parse(bytes);
                if (name.equals(DEFINITION_FILE)) definition = data;
                else assets.put(name, data.toString());
            }
        }
        return definition;
    }

    private static boolean validChunks(byte[] bytes, int width, int height, ByteBuffer buffer) throws IOException {
        buffer.position(8);
        while (buffer.remaining() >= 12) {
            int size = buffer.getInt();
            if (size < 0 || size > buffer.remaining() - 8) return false;
            var crc = new java.util.zip.CRC32();
            crc.update(bytes, buffer.position(), size + 4);
            int type = buffer.getInt();
            buffer.position(buffer.position() + size);
            if ((int) crc.getValue() != buffer.getInt()) return false;
            if (type == 0x49454e44) { // IEND
                if (size != 0 || buffer.hasRemaining()) return false;
                return decodePng(bytes, width, height);
            }
        }
        return false;
    }

    // Bound the decoded dimensions of declared PNG images before supplying verified bytes to the browser.
    private static boolean validPng(byte[] bytes) throws IOException {
        if (bytes.length < 45) return false;
        var buffer = ByteBuffer.wrap(bytes);
        if (buffer.getLong() != 0x89504e470d0a1a0aL || buffer.getInt() != 13
                || buffer.getInt() != 0x49484452) return false; // PNG signature and first IHDR chunk
        int width = buffer.getInt();
        int height = buffer.getInt();
        if (width <= 0 || height <= 0 || (long) width * height > 16_777_216) return false;
        // ImageIO tolerates missing trailers. Check the chunk framing and CRCs before decoding.
        return validChunks(bytes, width, height, buffer);
    }

    private static Map<String, Path> inventory(Path dir) throws IOException {
        var files = new HashMap<String, Path>();
        try (var children = Files.newDirectoryStream(dir)) {
            for (var child : children) {
                String name = child.getFileName().toString();
                switch (name) {
                    case "manifest.json" -> { /* Already read. */ }
                    case DEFINITION_FILE, "LICENSE.md" -> files.put(name, child);
                    case "assets" -> {
                        require(attributes(child).isDirectory(), "Invalid assets directory");
                        try (var assets = Files.newDirectoryStream(child)) {
                            for (var asset : assets) {
                                String key = "assets/" + asset.getFileName();
                                require(files.size() < MAX_FILES && ASSET.matcher(key).matches(),
                                        "Too many or unsupported assets");
                                files.put(key, asset);
                            }
                        }
                    }
                    default -> throw new IOException("Unexpected package entry");
                }
            }
        }
        return files;
    }

    private static BasicFileAttributes attributes(Path path) throws IOException {
        return Files.readAttributes(path, BasicFileAttributes.class, NOFOLLOW_LINKS);
    }

    static byte[] read(Path path, int limit) throws IOException {
        var attributes = attributes(path);
        require(attributes.isRegularFile() && attributes.size() > 0 && attributes.size() <= limit,
                "Expected a nonempty regular file within limits: " + path.getFileName());
        try (var input = Files.newInputStream(path, NOFOLLOW_LINKS)) {
            byte[] bytes = input.readNBytes(limit + 1);
            require(bytes.length == attributes.size(), "File changed during verification");
            return bytes;
        }
    }

    private static String token(JsonNode manifest, String key) throws IOException {
        String value = manifest.path(key).textValue();
        require(value != null && TOKEN.matcher(value).matches(), "Invalid metadata: " + key);
        return value;
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException failure) {
            throw new IllegalStateException("Required digest unavailable", failure);
        }
    }

    private static void require(boolean condition, String diagnostic) throws IOException {
        if (!condition) throw new IOException(diagnostic);
    }
}
