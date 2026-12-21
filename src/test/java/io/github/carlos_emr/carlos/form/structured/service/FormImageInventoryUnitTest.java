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

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.HexFormat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIOException;

/** Image references must resolve to bounded, verified package bytes. */
@Tag("unit")
class FormImageInventoryUnitTest {
    private static final String ASSET = "assets/scale.png";
    private static final String RESOURCE = "/io/github/carlos_emr/carlos/form/structured/layout-features.json";
    private static final String QUESTIONNAIRE =
            "/io/github/carlos_emr/carlos/form/structured/layout-features-questionnaire.json";
    private static final String PIXEL =
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=";

    private static String digest(Path file) throws IOException, NoSuchAlgorithmException {
        var sha = MessageDigest.getInstance("SHA-256");
        return HexFormat.of().formatHex(sha.digest(Files.readAllBytes(file)));
    }

    @Test
    void shouldRejectAbsentOrOversizedImages_evenWithMatchingPackageDigests(@TempDir Path root) throws Exception {
        var loader = new InstalledFormService();
        var folder = Files.createDirectory(root.resolve("feature-sample"));
        var form = folder.resolve("form.json");
        try (var input = getClass().getResourceAsStream(RESOURCE)) {
            assertThat(input).isNotNull();
            Files.copy(input, form);
        }
        var json = new ObjectMapper();
        var manifest = json.createObjectNode().put("format", 1).put("id", "feature-sample")
                .put("edition", "1").put("language", "en").put("region", "CA")
                .put("license", "AGPL-3.0-only").put("release", "1.0.0");
        var hashes = manifest.putObject("sha256").put("form.json", digest(form))
                .put("LICENSE.md", digest(Files.writeString(folder.resolve("LICENSE.md"), "AGPL-3.0-only")));
        Files.createDirectory(folder.resolve("assets"));
        // Generated from layout-features.json by scripts/native-form-questionnaire.py.
        var profile = folder.resolve(NativeQuestionnaire.PRIMARY);
        try (var input = getClass().getResourceAsStream(QUESTIONNAIRE)) {
            assertThat(input).isNotNull();
            Files.copy(input, profile);
        }
        hashes.put(NativeQuestionnaire.PRIMARY, digest(profile));
        var requirements = folder.resolve(NativeFormRequirements.ASSET);
        Files.writeString(requirements, """
                {"format":1,"form":"feature-sample","edition":"1","scope":"review","requires":["shared-grid"],
                 "checks":[{"feature":"shared-grid","event":"open","fields":["note"],"when":"Open","expect":"Visible"}],
                 "gaps":[]}
                """);
        hashes.put(NativeFormRequirements.ASSET, digest(requirements));
        var metadata = folder.resolve("manifest.json").toFile();
        json.writeValue(metadata, manifest);
        assertThatIOException().isThrownBy(() -> loader.discover(root));
        var asset = folder.resolve(ASSET);
        byte[] png = Base64.getDecoder().decode(PIXEL);
        var oversized = png.clone();
        ByteBuffer.wrap(oversized).putInt(16, 65536).putInt(20, 65536);
        var damaged = png.clone();
        damaged[42] ^= 1;
        for (var bad : new byte[][] {new byte[80], oversized, damaged, java.util.Arrays.copyOf(png, png.length - 1)}) {
            hashes.put(ASSET, digest(Files.write(asset, bad)));
            json.writeValue(metadata, manifest);
            assertThatIOException().isThrownBy(() -> loader.discover(root));
        }
        hashes.put(ASSET, digest(Files.write(asset, png)));
        json.writeValue(metadata, manifest);
        assertThat(loader.discover(root).get("feature-sample").bindings().imageKeys()).containsExactly(ASSET);
        Files.write(asset, oversized);
        assertThatIOException().isThrownBy(() -> loader.discover(root));
    }
}
