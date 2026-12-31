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
package io.github.carlos_emr.carlos.form.engine.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.app.mvc.DeclaredMethods;
import io.github.carlos_emr.carlos.form.engine.catalog.FormCatalog;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.web.WebFixture.Exchange;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

@Tag("unit")
class NativeFormAssetUnitTest {
    private static final byte[] PICTURE = "<svg xmlns='http://www.w3.org/2000/svg'><script>alert(1)</script></svg>".getBytes(StandardCharsets.UTF_8);

    @TempDir
    private Path folder;
    private Path file;
    private final FormCatalog catalog = mock(FormCatalog.class);
    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final FormAudit audit = WebFixture.audit();

    @BeforeEach
    void setUp() throws Exception {
        file = Files.write(folder.resolve("body.svg"), PICTURE);
        Files.writeString(folder.resolve("secret.txt"), "SECRET");
        FormPlan plain = WebFixture.plan();
        var assets = Map.of("assets/body.svg", new FormPlan.Asset("assets/body.svg", digest(PICTURE), "image/svg+xml", file),
                "assets/guide.pdf", new FormPlan.Asset("assets/guide.pdf", digest(PICTURE), "application/pdf", file));
        var plan = new FormPlan(plain.id(), plain.edition(), plain.release(), plain.specification(), plain.title(), plain.language(), null, plain.manifest(), plain.questions(),
                plain.groups(), plain.pages(), plain.layout(), Map.of(), plain.registration(), plain.behaviour(), plain.storage(), plain.reports(), plain.locales(), Map.of(),
                plain.operations(), assets);
        when(catalog.release(WebFixture.MANIFEST)).thenReturn(Optional.of(plan));
        when(security.hasPrivilege(WebFixture.USER, "_form", "r", null)).thenReturn(true);
    }

    private static String digest(byte[] content) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
    }

    private Exchange request(String manifest, String path, String etag) throws Exception {
        Exchange exchange = Exchange.get("/form/nativeAsset", "manifest", manifest, "path", path);
        if (etag != null) exchange.request.addHeader("If-None-Match", etag);
        assertThat(new NativeFormAssetController(audit, catalog, security).execute(exchange.request, exchange.response)).isEqualTo("none");
        return exchange;
    }

    @Test
    void shouldServeAnApprovedPicture_withoutLettingItRunAnything() throws Exception {
        Exchange exchange = request(WebFixture.MANIFEST, "assets/body.svg", null);

        assertThat(exchange.response.getContentAsByteArray()).isEqualTo(PICTURE);
        assertThat(exchange.response.getContentType()).isEqualTo("image/svg+xml");
        assertThat(exchange.response.getHeader("Cache-Control")).isEqualTo("private, max-age=31536000, immutable");
        assertThat(exchange.response.getHeader("ETag")).isEqualTo('"' + digest(PICTURE) + '"');
        assertThat(exchange.response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(exchange.response.getHeader("Content-Security-Policy")).startsWith("sandbox;").contains("default-src 'none'").doesNotContain("allow-scripts");
        verifyNoInteractions(audit);
    }

    @Test
    void shouldLetTheViewerShowADocument_withoutScript() throws Exception {
        assertThat(request(WebFixture.MANIFEST, "assets/guide.pdf", null).response.getHeader("Content-Security-Policy")).isEqualTo("script-src 'none'");
    }

    @Test
    void shouldNotSendAnUnchangedPictureAgain_forItsTag() throws Exception {
        Exchange exchange = request(WebFixture.MANIFEST, "assets/body.svg", '"' + digest(PICTURE) + '"');

        assertThat(exchange.response.getStatus()).isEqualTo(304);
        assertThat(exchange.response.getContentAsByteArray()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"assets/../secret.txt", "../secret.txt", "secret.txt", "assets/body.svg/../../secret.txt", "/etc/passwd", "assets%2Fbody.svg", "assets/body.svg\u0000", "ASSETS/BODY.SVG", ""})
    void shouldNotFindAPath_thatTheApprovedReleaseDoesNotList(String path) throws Exception {
        Exchange exchange = request(WebFixture.MANIFEST, path, null);

        assertThat(exchange.response.getStatus()).isEqualTo(404);
        assertThat(exchange.response.getContentAsString()).doesNotContain("SECRET", folder.toString());
        assertThat(exchange.response.getHeader("Cache-Control")).isEqualTo("no-store");
    }

    @Test
    void shouldNotFindAnything_ofAPackageThatIsNotApproved() throws Exception {
        assertThat(request("cd".repeat(32), "assets/body.svg", null).response.getStatus()).isEqualTo(404);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "../x", "ABAB", "zz"})
    void shouldRefuseAManifest_thatIsNotADigest(String manifest) throws Exception {
        assertThat(request(manifest, "assets/body.svg", null).response.getStatus()).isEqualTo(400);
    }

    @Test
    void shouldNotServeAFile_thatWasChangedAfterTheApproval() throws Exception {
        Files.writeString(file, "<svg/>");

        Exchange exchange = request(WebFixture.MANIFEST, "assets/body.svg", null);

        assertThat(exchange.response.getStatus()).isEqualTo(500);
        assertThat(exchange.response.getContentAsString()).doesNotContain("<svg");
        assertThat(exchange.response.getHeader("ETag")).isNull();
    }

    @Test
    void shouldRefuseReportArtwork_whenItsApprovedDigestIsMissingOrMalformed() {
        for (String value : new String[] {null, "abc", "z".repeat(64)}) {
            var asset = new FormPlan.Asset("assets/body.svg", value, "image/svg+xml", file);
            assertThatThrownBy(asset::readVerified)
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("A form asset has an invalid digest");
        }
    }

    @Test
    void shouldRefuseReportArtwork_whenTheApprovedFileDisappears() throws Exception {
        var asset = new FormPlan.Asset("assets/body.svg", digest(PICTURE), "image/svg+xml", file);
        assertThat(asset.readVerified()).containsExactly(PICTURE);
        Files.delete(file);
        assertThatThrownBy(asset::readVerified)
                .isInstanceOf(java.io.UncheckedIOException.class)
                .hasCauseInstanceOf(java.nio.file.NoSuchFileException.class);
    }

    @Test
    void shouldRejectOversizedArtwork_whenTheFileGrowsAfterTheSizeCheck() throws Exception {
        var asset = new FormPlan.Asset("assets/body.svg", digest(PICTURE), "image/svg+xml", file);
        var original = Files.readAttributes(file, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        try (var big = new RandomAccessFile(file.toFile(), "rw")) {
            big.setLength(FormPlan.Asset.MAX_BYTES + 1L);
        }
        // Return the earlier metadata and let the bounded read see the actual, larger file.
        try (var files = mockStatic(Files.class, org.mockito.Mockito.CALLS_REAL_METHODS)) {
            files.when(() -> Files.readAttributes(file, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS))
                    .thenReturn(original);
            assertThatThrownBy(asset::readVerified)
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("A form asset exceeds its allowed size");
            files.verify(() -> Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS));
        }
    }

    @Test
    void shouldRefuseArtwork_whenTheDigestServiceIsUnavailable() throws Exception {
        var asset = new FormPlan.Asset("assets/body.svg", digest(PICTURE), "image/svg+xml", file);
        try (var digests = mockStatic(MessageDigest.class, org.mockito.Mockito.CALLS_REAL_METHODS)) {
            digests.when(() -> MessageDigest.getInstance("SHA-256")).thenThrow(new NoSuchAlgorithmException());
            assertThatThrownBy(asset::readVerified)
                    .isInstanceOf(IllegalStateException.class)
                    .hasCauseInstanceOf(NoSuchAlgorithmException.class);
        }
    }

    @Test
    void shouldNotServeASymlink_evenWhenTargetMatchesApprovedDigest() throws Exception {
        Path target = Files.write(folder.resolve("target.svg"), PICTURE);
        Files.delete(file);
        Files.createSymbolicLink(file, target);

        Exchange exchange = request(WebFixture.MANIFEST, "assets/body.svg", null);

        assertThat(exchange.response.getStatus()).isEqualTo(500);
        assertThat(exchange.response.getContentAsString()).doesNotContain("<svg");
        assertThat(exchange.response.getHeader("ETag")).isNull();
        var asset = new FormPlan.Asset("assets/body.svg", digest(PICTURE), "image/svg+xml", file);
        assertThatThrownBy(asset::readVerified).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void shouldNotServeAnOversizedFile_whenAssetExceedsSizeLimit() throws Exception {
        try (var big = new RandomAccessFile(file.toFile(), "rw")) {
            big.setLength(FormPlan.Asset.MAX_BYTES + 1L);
        }

        Exchange exchange = request(WebFixture.MANIFEST, "assets/body.svg", null);

        assertThat(exchange.response.getStatus()).isEqualTo(500);
        assertThat(exchange.response.getHeader("ETag")).isNull();
        var asset = new FormPlan.Asset("assets/body.svg", digest(PICTURE), "image/svg+xml", file);
        assertThatThrownBy(asset::readVerified).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void shouldNotAnswer_withoutTheFormPrivilege() throws Exception {
        when(security.hasPrivilege(WebFixture.USER, "_form", "r", null)).thenReturn(false);

        Exchange exchange = request(WebFixture.MANIFEST, "assets/body.svg", null);

        assertThat(exchange.response.getStatus()).isEqualTo(403);
        assertThat(exchange.response.getContentAsString()).doesNotContain("<svg");
        assertThat(exchange.response.getHeader("ETag")).isNull();
    }

    /** Without the right nobody finds out which releases are installed here. */
    @Test
    void shouldNotSayWhetherAReleaseIsKnown_withoutTheFormPrivilege() throws Exception {
        when(security.hasPrivilege(WebFixture.USER, "_form", "r", null)).thenReturn(false);

        assertThat(request("cd".repeat(32), "assets/body.svg", null).response.getStatus()).isEqualTo(403);
        assertThat(request("", "assets/body.svg", null).response.getStatus()).isEqualTo(403);
    }

    @ParameterizedTest
    @CsvSource({"_billing,_billing,200", "_form,_form,200", "_billing,_form,403", "_form,_billing,403"})
    void shouldAskForTheRightOfTheForm_thatThePictureBelongsTo(String form, String user, int status) throws Exception {
        FormPlan plan = WebFixture.withRight(catalog.release(WebFixture.MANIFEST).orElseThrow(), form);
        when(catalog.release(WebFixture.MANIFEST)).thenReturn(Optional.of(plan));
        when(security.hasPrivilege(WebFixture.USER, "_form", "r", null)).thenReturn(false);
        when(security.hasPrivilege(WebFixture.USER, user, "r", null)).thenReturn(true);

        Exchange exchange = request(WebFixture.MANIFEST, "assets/body.svg", null);

        assertThat(exchange.response.getStatus()).isEqualTo(status);
        assertThat(exchange.response.getContentAsString().contains("<svg")).isEqualTo(status == 200);
    }

    @Test
    void shouldAcceptOnlyReads_forAnAsset() throws Exception {
        Exchange exchange = Exchange.get("/form/nativeAsset", "manifest", WebFixture.MANIFEST, "path", "assets/body.svg");
        exchange.request.setMethod("POST");

        DeclaredMethods.refuse(new NativeFormAssetController(audit, catalog, security), "nativeAsset",
                exchange.request, exchange.response);

        assertThat(exchange.response.getStatus()).isEqualTo(405);
        assertThat(exchange.response.getHeader("Allow")).isEqualTo("GET, HEAD");
    }
}
