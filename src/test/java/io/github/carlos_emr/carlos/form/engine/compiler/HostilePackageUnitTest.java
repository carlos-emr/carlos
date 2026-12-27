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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.spec.SpecException;
import io.github.carlos_emr.carlos.form.engine.spec.SpecException.Code;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import javax.imageio.ImageIO;
import org.apache.commons.codec.digest.DigestUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

@Tag("unit")
@DisplayName("Hostile package directories")
class HostilePackageUnitTest {
    @TempDir
    private Path temporary;
    private Path directory;

    @BeforeEach
    void name() {
        directory = temporary.resolve("package");
    }

    private FormPlan compile() throws SpecException {
        return SamplePackage.compiler().compile(directory);
    }

    private SpecException refusal() {
        var refusal = catchThrowableOfType(SpecException.class, this::compile);
        assertThat(refusal).isNotNull();
        // Paths of the server do not belong into a message.
        assertThat(refusal.toString()).doesNotContain(temporary.toString());
        return refusal;
    }

    private static SamplePackage shapes() {
        return SamplePackage.of("shape-map");
    }

    // ---- files and digests

    @Test
    @DisplayName("should compile the unchanged copy")
    void shouldCompile_forSoundCopy() throws SpecException {
        shapes().write(directory);
        assertThat(compile().id()).isEqualTo("shape-map");
    }

    @Test
    @DisplayName("should still compile an original v1 manifest")
    void shouldCompile_withoutFormStandard() throws SpecException {
        shapes().edit("manifest.json", manifest -> manifest.remove("formStandard")).write(directory);
        assertThat(compile().id()).isEqualTo("shape-map");
    }

    @Test
    @DisplayName("should ignore optional publication metadata")
    void shouldCompile_withOpaqueMetadata() throws SpecException {
        shapes().edit("manifest.json", manifest -> manifest.putObject("extensions")
                .put("https://example.org/forms/publication", "v1:example")).write(directory);
        assertThat(compile().id()).isEqualTo("shape-map");
    }

    @ParameterizedTest
    @ValueSource(strings = {"type", "version"})
    @DisplayName("should never guess how to interpret an unsupported standard")
    void shouldRefuse_forUnknownFormStandard(String key) {
        shapes().edit("manifest.json", manifest -> manifest.withObject("/formStandard").put(key, "unknown")).write(directory);
        assertThat(refusal().toString()).contains("manifest.json#/formStandard/" + key);
    }

    @Test
    @DisplayName("should refuse a file whose content is not that of the manifest")
    void shouldRefuse_forWrongDigest() throws IOException {
        shapes().write(directory);
        Path storage = directory.resolve("assets/storage.json");
        Files.writeString(storage, Files.readString(storage).replace("remark", "Remark"));
        assertThat(refusal().toString()).isEqualTo("DIGEST assets/storage.json: does not have the digest of the manifest");
    }

    @Test
    @DisplayName("should refuse a companion that the layout binds with another digest")
    void shouldRefuse_forUnboundCompanion() {
        // The manifest is right, but the Questionnaire was written for another storage file.
        shapes().file("assets/storage.json", "{\"format\": 1, \"backend\": \"generic\"}".getBytes(StandardCharsets.UTF_8))
                .edit("manifest.json", manifest -> ((ObjectNode) manifest.get("sha256")).put("assets/storage.json",
                        DigestUtils.sha256Hex("{\"format\": 1, \"backend\": \"generic\"}"))).writeAsIs(directory);
        assertThat(refusal()).satisfies(refusal -> {
            assertThat(refusal.code()).isEqualTo(Code.DIGEST);
            assertThat(refusal.pointer()).isEqualTo("/companions/storage");
        });
    }

    @Test
    @DisplayName("should refuse files that the manifest does not list and files that are missing")
    void shouldRefuse_forDifferentFiles() throws IOException {
        shapes().write(directory);
        Path extra = Files.writeString(directory.resolve("assets/note.txt"), "x");
        assertThat(refusal().toString()).isEqualTo("DIGEST assets/note.txt: is not listed in the manifest");
        Files.delete(extra);
        Path deeper = Files.createDirectory(directory.resolve("empty"));
        assertThat(refusal().toString()).isEqualTo("UNREADABLE empty: is an empty directory");
        Files.delete(deeper);
        Files.delete(directory.resolve("assets/grid.png"));
        assertThat(refusal().toString()).isEqualTo("DIGEST assets/grid.png: is listed in the manifest but missing");
    }

    /** The manifest is right about the files that are there, and the definition is not one of them. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            questionnaire.json | UNREADABLE assets/questionnaire.json: is missing
            registration.json  | DIGEST assets/questionnaire.json!native-layout#/companions/registration: does not bind a file of the manifest with its digest
            behaviour.json     | DIGEST assets/questionnaire.json!native-layout#/companions/behaviour: does not bind a file of the manifest with its digest
            storage.json       | DIGEST assets/questionnaire.json!native-layout#/companions/storage: does not bind a file of the manifest with its digest
            reports.json       | DIGEST assets/questionnaire.json!native-layout#/companions/reports: does not bind a file of the manifest with its digest
            locale/fr.json     | DIGEST assets/questionnaire.json!native-layout#/companions/locales/fr: does not bind a file of the manifest with its digest
            """)
    @DisplayName("should refuse a package without one of its definitions, also when the manifest does not list it")
    void shouldRefuse_forMissingDefinition(String file, String message) throws IOException {
        SamplePackage.of("visit-check").writeAsIs(directory);
        Files.delete(directory.resolve("assets/" + file));
        assertThat(refusal().toString()).isEqualTo("DIGEST assets/" + file + ": is listed in the manifest but missing");
        SamplePackage.of("visit-check").remove("assets/" + file).writeWithManifest(directory);
        assertThat(refusal().toString()).isEqualTo(message);
    }

    @Test
    @DisplayName("should refuse a listed file that nothing uses")
    void shouldRefuse_forUnusedFile() {
        shapes().file("assets/spare.png", png(4, 4)).write(directory);
        assertThat(refusal().toString()).isEqualTo("REFERENCE assets/spare.png: is not used by the package");
    }

    @Test
    @DisplayName("should refuse links to files and directories")
    void shouldRefuse_forLinks() throws IOException {
        shapes().write(directory);
        Path grid = directory.resolve("assets/grid.png");
        Path outside = Files.move(grid, temporary.resolve("grid.png"));
        Files.createSymbolicLink(grid, outside);
        assertThat(refusal().toString()).isEqualTo("UNREADABLE assets/grid.png: is not a plain file or directory of a package");
        Files.delete(grid);
        Files.move(outside, grid);
        Path assets = Files.move(directory.resolve("assets"), temporary.resolve("assets"));
        Files.createSymbolicLink(directory.resolve("assets"), assets);
        assertThat(refusal().toString()).startsWith("UNREADABLE assets:");
        directory = Files.createSymbolicLink(temporary.resolve("link"), SamplePackage.directory("shape-map"));
        assertThat(refusal().toString()).startsWith("UNREADABLE manifest.json:");
    }

    @ParameterizedTest
    @ValueSource(strings = {"../grid.png", "assets/../grid.png", "/etc/grid.png", "assets//grid.png", "assets/.grid.png", "assets/grid.png/", "assets\\grid.png",
            "assets/grid%2f.png", "assets/a/b/c/d/e/grid.png", "assets/grid.png\u0000.html", "assets/ grid.png", "assets/gr\u0456d.png"})
    @DisplayName("should refuse a listed name that could leave the package or be served as something else")
    void shouldRefuse_forUnsafeName(String path) {
        shapes().edit("manifest.json", manifest -> ((ObjectNode) manifest.get("sha256")).put(path, "0".repeat(64))).writeAsIs(directory);
        assertThat(refusal()).satisfies(refusal -> {
            assertThat(refusal.code()).isEqualTo(Code.SCHEMA);
            assertThat(refusal.file()).isEqualTo("manifest.json");
            assertThat(refusal.pointer()).startsWith("/sha256");
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"assets/grid.svg", "assets/grid.html", "assets/.hidden", "assets/a b.png", "README"})
    @DisplayName("should refuse a stored file with an unsafe name or kind")
    void shouldRefuse_forUnsafeStoredName(String path) {
        shapes().file(path, png(4, 4)).write(directory);
        assertThat(refusal().code()).isIn(Code.SCHEMA, Code.UNREADABLE);
    }

    // ---- limits

    @Test
    @DisplayName("should refuse a file above 16 MiB before it is read")
    void shouldRefuse_forLargeFile() throws IOException {
        shapes().write(directory);
        try (var file = new RandomAccessFile(directory.resolve("assets/large.pdf").toFile(), "rw")) {
            file.setLength(8L << 30);
        }
        assertThat(refusal().toString()).startsWith("LIMIT assets/large.pdf");
    }

    @Test
    @DisplayName("should refuse a package above 64 MiB")
    void shouldRefuse_forLargePackage() throws IOException {
        shapes().write(directory);
        for (int i = 0; i < 5; i++) {
            try (var file = new RandomAccessFile(directory.resolve("assets/large" + i + ".pdf").toFile(), "rw")) {
                file.setLength(14L << 20);
            }
        }
        assertThat(refusal().code()).isEqualTo(Code.LIMIT);
    }

    @Test
    @DisplayName("should refuse more than 256 files and deep directories")
    void shouldRefuse_forManyFiles() throws IOException {
        shapes().write(directory);
        Path deep = Files.createDirectories(directory.resolve("a/b/c/d/e"));
        Files.writeString(deep.resolve("x"), "x");
        assertThat(refusal().toString()).startsWith("UNREADABLE a/b/c/d/e:");
        directory = temporary.resolve("many");
        shapes().write(directory);
        for (int i = 0; i < 300; i++) Files.writeString(directory.resolve("f" + i), "x");
        assertThat(refusal().code()).isEqualTo(Code.LIMIT);
    }

    @Test
    @DisplayName("should refuse nesting that could exhaust the stack")
    void shouldRefuse_forDeepNesting() {
        String expression = "{\"not\": ".repeat(5000) + "true" + "}".repeat(5000);
        shapes().file("assets/behaviour.json", ("{\"format\": 1, \"derived\": {\"a\": {\"value\": " + expression + "}}}").getBytes(StandardCharsets.UTF_8)).write(directory);
        assertThat(refusal()).satisfies(refusal -> {
            assertThat(refusal.code()).isEqualTo(Code.LIMIT);
            assertThat(refusal.file()).isEqualTo("assets/behaviour.json");
        });
    }

    // ---- content with the right digest

    @Test
    @DisplayName("should refuse a repeated key, a wrong schema and text that is not UTF-8 in a correctly listed companion")
    void shouldRefuse_forBrokenCompanion() {
        shapes().file("assets/storage.json", "{\"format\": 1, \"backend\": \"generic\", \"backend\": \"generic\"}".getBytes(StandardCharsets.UTF_8)).write(directory);
        assertThat(refusal().toString()).startsWith("SCHEMA assets/storage.json#/backend").contains("Duplicate field");
        shapes().file("assets/storage.json", "{\"format\": 1, \"backend\": \"sql\"}".getBytes(StandardCharsets.UTF_8)).write(directory);
        assertThat(refusal().toString()).startsWith("SCHEMA assets/storage.json#/backend: must be one of");
        shapes().file("assets/storage.json", "{\"format\": 1, \"backend\": \"generic\", \"\u00e9\": 1}".getBytes(StandardCharsets.ISO_8859_1)).write(directory);
        assertThat(refusal().toString()).isEqualTo("SCHEMA assets/storage.json: is not UTF-8 text");
    }

    @Test
    @DisplayName("should refuse a layout payload that is not canonical Base64 or not strict JSON")
    void shouldRefuse_forBrokenPayload() {
        for (String data : new String[] {"", "e30", "e31=", "e3 0=", "@@@@", "bnVsbCB4"}) {
            shapes().edit(SamplePackage.QUESTIONNAIRE, form -> form.get("extension").forEach(extension -> {
                if (extension.has("valueAttachment")) ((ObjectNode) extension.get("valueAttachment")).put("data", data);
            })).edit("manifest.json", _ -> { }).writeWithManifest(directory);
            assertThat(refusal()).as(data).extracting(SpecException::code).isEqualTo(Code.SCHEMA);
        }
    }

    @Test
    @DisplayName("should refuse media that is not what its name says")
    void shouldRefuse_forDisguisedMedia() {
        shapes().file("assets/grid.png", "<html><script>x</script></html>".getBytes(StandardCharsets.UTF_8)).write(directory);
        assertThat(refusal().toString()).isEqualTo("UNREADABLE assets/grid.png: is not a PNG, JPEG or PDF file with the right extension");
        shapes().file("assets/grid.png", "\u0089PNG\r\n\u001a\n<html>".getBytes(StandardCharsets.ISO_8859_1)).write(directory);
        assertThat(refusal().toString()).isEqualTo("UNREADABLE assets/grid.png: cannot be read as a picture");
    }

    @Test
    @DisplayName("should refuse a picture that is cut off or damaged, or that hides something")
    void shouldRefuse_forDamagedPicture() throws SpecException {
        byte[] whole = png(4, 4);
        shapes().file("assets/grid.png", whole).write(directory);
        assertThat(compile().assets()).containsKey("assets/grid.png");
        byte[] damaged = whole.clone();
        // One bit in the data of the points: 8 signature, 25 header, 8 length and name.
        damaged[45] ^= 1;
        for (byte[] picture : List.of(Arrays.copyOf(whole, whole.length - 12), Arrays.copyOf(whole, whole.length - 20), damaged, Arrays.copyOf(whole, whole.length + 9))) {
            shapes().file("assets/grid.png", picture).write(directory);
            assertThat(refusal().toString()).isEqualTo("UNREADABLE assets/grid.png: is a damaged picture, or has something behind it");
        }
        byte[] photograph = Base64.getDecoder().decode(PRINT_COLOURS + "mv/Z");
        shapes().file("assets/grid.jpg", Arrays.copyOf(photograph, photograph.length - 6)).write(directory);
        assertThat(refusal().toString()).isEqualTo("UNREADABLE assets/grid.jpg: is a damaged picture, or has something behind it");
    }

    /** A picture above the limit could be installed but not printed when the two limits are different. */
    @ParameterizedTest
    @CsvSource({"65535, 65535, true", "8000, 4251, true", "8000, 4250, false"})
    @DisplayName("should refuse a small picture that declares more pixels than the paper takes")
    void shouldRefuse_forEnormousPicture(int width, int height, boolean refused) {
        byte[] picture = png(4, 4);
        // Width and height follow the signature, the length and the name of the first chunk.
        java.nio.ByteBuffer.wrap(picture).putInt(16, width).putInt(20, height);
        var checksum = new java.util.zip.CRC32();
        checksum.update(picture, 12, 17);
        java.nio.ByteBuffer.wrap(picture).putInt(29, (int) checksum.getValue());
        shapes().file("assets/grid.png", picture).write(directory);
        if (refused) assertThat(refusal().toString()).isEqualTo("LIMIT assets/grid.png: has more than 34 million pixels");
        else assertThatCode(this::compile).doesNotThrowAnyException();
    }

    /** Eight by eight equal points in CMYK, written by another program. The last points are missing. */
    private static final String PRINT_COLOURS = "/9j/7gAOQWRvYmUAZAAAAAAA/9sAQwBQNzxGPDJQRkFGWlVQX3jIgnhubnj1r7mRyP///////////////////////////////////////////////////8AA"
            + "FAgACAAIBEMRAE0RAFkRAEsRAP/EABQAAQAAAAAAAAAAAAAAAAAAAAT/xAAUEAEAAAAAAAAAAAAAAAAAAAAA/9oADgRDAE0AWQBLAAA/AGmm";

    /** Such files hold every colour inverted. A decoder that does not know this shows a white page as black. */
    @ParameterizedTest
    @CsvSource({"mv/Z, ffffffff", "hP/Z, ff000000"})
    @DisplayName("should accept page art in print colours, which is read with its right colours")
    void shouldAcceptPicture_inPrintColours(String points, String colour) throws SpecException, IOException {
        shapes().remove("assets/grid.png").file("assets/grid.jpg", Base64.getDecoder().decode(PRINT_COLOURS + points))
                .set("reports", "/reports/map/sheets/0/background/asset", "'assets/grid.jpg'").set("layout", "/pages/0/items/0/asset", "'assets/grid.jpg'").write(directory);
        var art = compile().assets().get("assets/grid.jpg");
        assertThat(Integer.toHexString(ImageIO.read(art.file().toFile()).getRGB(3, 3))).isEqualTo(colour);
    }

    private static byte[] png(int width, int height) {
        var output = new ByteArrayOutputStream();
        try {
            ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), "png", output);
        } catch (IOException failure) {
            throw new java.io.UncheckedIOException(failure);
        }
        return output.toByteArray();
    }

    // ---- the manifest

    @Test
    @DisplayName("should refuse a manifest that does not list exactly the operations in use")
    void shouldRefuse_forUndeclaredOperation() {
        for (String operations : new String[] {"['measurement.history@1']", "['measurement.append@1', 'measurement.history@1', 'directory.provider@1']", "[]"}) {
            shapes().edit("manifest.json", manifest -> ((ObjectNode) manifest.get("requires")).set("operations", SamplePackage.parse(operations))).write(directory);
            assertThat(refusal().toString()).as(operations)
                    .isEqualTo("REFERENCE manifest.json#/requires/operations: must list exactly the operations that the package uses: measurement.append@1, measurement.history@1");
        }
    }

    @Test
    @DisplayName("should refuse a manifest that does not list exactly the site settings in use")
    void shouldRefuse_forUndeclaredSetting() {
        var reads = SamplePackage.of("visit-check").set("behaviour", "/prefill/0/value", "{'fact': 'site.setting.FAKE_ward'}").set("behaviour", "/prefill/0/overflow", "'blank'");
        reads.write(directory);
        assertThat(refusal().toString()).isEqualTo("REFERENCE manifest.json#/requires/settings: must list exactly the settings that the package uses: site.setting.FAKE_ward");
        reads.set("manifest.json", "/requires/settings", "['site.setting.FAKE_ward', 'user.setting.FAKE_unused']").write(directory);
        assertThat(refusal().toString()).startsWith("REFERENCE manifest.json#/requires/settings");
        reads.set("manifest.json", "/requires/settings", "['site.setting.FAKE_ward']").write(directory);
        assertThatCode(() -> assertThat(compile().settings()).containsExactly("site.setting.FAKE_ward")).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("should refuse a setting that looks like a credential, also when the manifest lists it")
    void shouldRefuse_forCredential() {
        SamplePackage.of("visit-check").set("behaviour", "/prefill/0/value", "{'fact': 'site.setting.db_password'}")
                .set("manifest.json", "/requires/settings", "['site.setting.db_password']").write(directory);
        assertThat(refusal().toString()).startsWith("REFERENCE assets/behaviour.json#/prefill/0/value");
    }

    @Test
    @DisplayName("should refuse a package of a later specification")
    void shouldRefuse_forOtherSpecification() {
        shapes().edit("manifest.json", manifest -> manifest.put("format", 2)).write(directory);
        assertThat(refusal().toString()).startsWith("SCHEMA manifest.json#/format");
    }
}
