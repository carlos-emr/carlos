/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.eform;

import io.github.carlos_emr.carlos.eform.data.EForm;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@Tag("unit")
@Tag("eform")
class EFormExportZipLimitsUnitTest {
    private static final byte[] FORM_PROPERTIES =
            "form.name=Synthetic\nform.htmlFilename=form.html\n".getBytes(StandardCharsets.UTF_8);
    @TempDir Path images;

    private void entry(ZipOutputStream zip, String name, int size) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        byte[] block = new byte[8192];
        for (int left = size; left > 0; left -= Math.min(left, block.length)) {
            zip.write(block, 0, Math.min(left, block.length));
        }
        zip.closeEntry();
    }

    private byte[] archive(String oversized, int count, int size) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            zip.putNextEntry(new ZipEntry("eform.properties"));
            zip.write(FORM_PROPERTIES);
            zip.closeEntry();
            entry(zip, "form.html", 20);
            entry(zip, "asset.png", 20);
            for (int i = 0; i < count; i++) entry(zip, count == 1 ? oversized : oversized + i, size);
        }
        return bytes.toByteArray();
    }

    private void rejected(byte[] archive, String message) throws Exception {
        assertThat(archive).hasSizeLessThan(160_000);
        try (var folders = mockStatic(EFormImageFolder.class); var forms = mockStatic(EFormUtil.class)) {
            folders.when(EFormImageFolder::getImageFolder).thenReturn(images.toFile());
            // Scale down only rejection fixtures; acceptance tests exercise the public defaults.
            assertThatThrownBy(() -> new EFormExportZip(read -> read.forEach(EFormUtil::saveEForm)).importForm(
                    new ByteArrayInputStream(archive), 16L << 20, 64L << 20, 1024))
                    .isInstanceOf(IOException.class).hasMessageContaining(message);
            forms.verify(() -> EFormUtil.saveEForm(any(EForm.class)), never());
        }
        try (var staged = Files.list(images.resolve("extractFolder")); var published = Files.list(images)) {
            assertThat(staged).isEmpty();
            assertThat(published.map(p -> p.getFileName().toString())).containsExactly("extractFolder");
        }
    }

    private void accepted(byte[] archive, String asset, long expectedBytes) throws Exception {
        accepted(archive, asset, expectedBytes, 1);
    }

    private void accepted(byte[] archive, String asset, long expectedBytes, int expectedForms) throws Exception {
        try (var folders = mockStatic(EFormImageFolder.class); var forms = mockStatic(EFormUtil.class)) {
            folders.when(EFormImageFolder::getImageFolder).thenReturn(images.toFile());
            assertThat(new EFormExportZip(read -> read.forEach(EFormUtil::saveEForm)).importForm(new ByteArrayInputStream(archive))).isEmpty();
            forms.verify(() -> EFormUtil.saveEForm(any(EForm.class)), times(expectedForms));
        }
        assertThat(Files.size(images.resolve(asset))).isEqualTo(expectedBytes);
        try (var staged = Files.list(images.resolve("extractFolder"))) {
            assertThat(staged.map(path -> path.getFileName().toString()))
                    .containsExactly(EFormImagePublicationLock.LOCK_FILE_NAME);
        }
    }

    @Test
    void shouldAcceptLargeImage_whenEntryReachesDefaultLimit() throws Exception {
        accepted(archive("large.png", 1, 256 << 20), "large.png", 256L << 20);
    }

    @Test
    void shouldAcceptImageHeavyPackage_whenExpansionExceedsFormerArchiveLimit() throws Exception {
        accepted(archive("large.png", 4, 17 << 20), "large.png3", 17L << 20);
    }

    @Test
    void shouldAcceptManyEntries_whenCountReachesDefaultLimit() throws Exception {
        // The three content entries plus 9,997 metadata entries exactly fill the entry budget.
        accepted(archive("__MACOSX/._asset", 9997, 0), "asset.png", 20);
    }

    @Test
    void shouldAcceptArchive_whenExpansionReachesDefaultAggregateLimit() throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            zip.putNextEntry(new ZipEntry("eform.properties"));
            zip.write(FORM_PROPERTIES);
            zip.closeEntry();
            entry(zip, "form.html", 20);
            entry(zip, "asset.png", 20);
            for (int i = 0; i < 3; i++) entry(zip, "__MACOSX/._asset" + i, 256 << 20);
            // Include properties and both content entries: total expansion is exactly 1 GiB.
            entry(zip, "__MACOSX/._last", (256 << 20) - FORM_PROPERTIES.length - 40);
        }
        accepted(bytes.toByteArray(), "asset.png", 20);
    }

    private byte[] textArchive(String htmlFilename, int forms, int htmlSize, int propertiesPadding) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            entry(zip, "asset.png", 20);
            for (int i = 0; i < forms; i++) {
                zip.putNextEntry(new ZipEntry("form" + i + "/eform.properties"));
                zip.write(("form.name=Synthetic" + i + "\nform.htmlFilename=" + i + htmlFilename + "\n#")
                        .getBytes(StandardCharsets.UTF_8));
                byte[] block = new byte[8192];
                for (int left = propertiesPadding; left > 0; left -= Math.min(left, block.length)) {
                    zip.write(block, 0, Math.min(left, block.length));
                }
                zip.closeEntry();
                entry(zip, i + htmlFilename, htmlSize);
            }
        }
        return bytes.toByteArray();
    }

    private void rejectedText(byte[] archive) throws Exception {
        rejectedText(archive, false);
    }

    private void rejectedText(byte[] archive, boolean formsAlreadyExist) throws Exception {
        try (var folders = mockStatic(EFormImageFolder.class); var forms = mockStatic(EFormUtil.class)) {
            folders.when(EFormImageFolder::getImageFolder).thenReturn(images.toFile());
            forms.when(() -> EFormUtil.formExistsInDB(any())).thenReturn(formsAlreadyExist);
            assertThatThrownBy(() -> new EFormExportZip(read -> read.forEach(EFormUtil::saveEForm)).importForm(new ByteArrayInputStream(archive)))
                    .isInstanceOf(IOException.class).hasMessageContaining("text byte limit");
            forms.verify(() -> EFormUtil.saveEForm(any(EForm.class)), never());
        }
        try (var staged = Files.list(images.resolve("extractFolder")); var published = Files.list(images)) {
            assertThat(staged).isEmpty();
            assertThat(published.map(p -> p.getFileName().toString())).containsExactly("extractFolder");
        }
    }

    @Test
    void shouldRejectLargeHtml_whenPropertiesReferenceAnAssetExtension() throws Exception {
        rejectedText(textArchive(".png", 1, (50 << 20) + 1, 0));
    }

    @Test
    void shouldRejectLargeProperties_beforeParsingAnExpandedLine() throws Exception {
        rejectedText(textArchive(".html", 1, 20, 16 << 20));
    }

    @Test
    void shouldRejectRetainedText_whenMultipleFormsExceedCombinedBudget() throws Exception {
        rejectedText(textArchive(".html", 5, 16 << 20, 0));
    }

    private byte[] combinedTextArchive(int extraBytes) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            entry(zip, "asset.png", 20);
            for (int i = 0; i < 4; i++) {
                byte[] properties = ("form.name=Synthetic" + i + "\nform.htmlFilename=" + i + ".html\n")
                        .getBytes(StandardCharsets.UTF_8);
                zip.putNextEntry(new ZipEntry("form" + i + "/eform.properties"));
                zip.write(properties);
                zip.closeEntry();
                // Each properties/HTML pair contributes exactly 16 MiB. Only the last HTML
                // receives the optional excess byte, and every individual entry stays below 16 MiB.
                entry(zip, i + ".html", (16 << 20) - properties.length + (i == 3 ? extraBytes : 0));
            }
        }
        return bytes.toByteArray();
    }

    @Test
    void shouldAcceptCombinedText_whenPropertiesAndHtmlReachDefaultTotalLimit() throws Exception {
        accepted(combinedTextArchive(0), "asset.png", 20, 4);
    }

    @Test
    void shouldRejectCombinedText_whenPropertiesAndHtmlExceedDefaultTotalLimitByOneByte() throws Exception {
        rejectedText(combinedTextArchive(1));
    }

    @Test
    void shouldCountSkippedFormProperties_whenTheyExceedCombinedTextBudget() throws Exception {
        // All five forms already exist, but 13 MiB of padding in each properties entry still counts.
        // The earlier asset must not become public when their combined text exceeds 64 MiB.
        rejectedText(textArchive(".html", 5, 20, 13 << 20), true);
    }

    @Test
    void shouldAcceptHtml_whenTextEntryReachesDefaultLimit() throws Exception {
        accepted(textArchive(".html", 1, 50 << 20, 0), "asset.png", 20);
    }

    @Test
    void shouldCloseInput_whenStagingParentCannotBeCreated() throws Exception {
        Files.writeString(images.resolve("extractFolder"), "blocks directory creation");
        ByteArrayInputStream input = spy(new ByteArrayInputStream(archive("unused", 0, 0)));
        try (var folders = mockStatic(EFormImageFolder.class); var forms = mockStatic(EFormUtil.class)) {
            folders.when(EFormImageFolder::getImageFolder).thenReturn(images.toFile());
            assertThatThrownBy(() -> new EFormExportZip(read -> read.forEach(EFormUtil::saveEForm)).importForm(input)).isInstanceOf(IOException.class);
            verify(input).close();
            forms.verify(() -> EFormUtil.saveEForm(any(EForm.class)), never());
        }
        try (var published = Files.list(images)) {
            assertThat(published.map(p -> p.getFileName().toString())).containsExactly("extractFolder");
        }
    }

    @Test
    void shouldRejectOversizedContent_whenEarlierFormAndAssetAreStaged() throws Exception {
        rejected(archive("payload", 1, (16 << 20) + 1), "expanded byte limit");
    }

    @Test
    void shouldBoundPropertiesAndSkippedMetadata_whenTheyExpandBeyondEntryLimit() throws Exception {
        for (String name : new String[] {"other/eform.properties", "__MACOSX/._asset", "folder/"}) {
            rejected(archive(name, 1, (16 << 20) + 1), "expanded byte limit");
        }
    }

    @Test
    void shouldRejectAggregateExpansion_whenIndividualEntriesFit() throws Exception {
        rejected(archive("payload", 4, 16 << 20), "expanded byte limit");
    }

    @Test
    void shouldCountSkippedEntries_whenMetadataEntriesHaveNoPayload() throws Exception {
        rejected(archive("__MACOSX/._asset", 1022, 0), "entry count limit");
    }
}
