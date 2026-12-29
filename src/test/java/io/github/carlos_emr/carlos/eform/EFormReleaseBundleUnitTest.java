/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.eform;

import io.github.carlos_emr.carlos.eform.data.EForm;
import io.github.carlos_emr.carlos.eform.upload.ImageUploadController;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;

/**
 * An OSCAR 19 eForm package and the eForm SQL kept under {@code release/} can be installed on CARLOS.
 *
 * <p>A clinic loads these by hand: a package through the eForm Library's Import tab, and the
 * {@code .sql} files through the database. The SQL test reads the shipped file, so one that stops
 * being loadable fails the build instead of the clinic's install.</p>
 *
 * @since 2026-12-09
 */
@Tag("unit")
@Tag("eform")
@DisplayName("OSCAR 19 eForm packages and the SQL in release/")
class EFormReleaseBundleUnitTest {

    @TempDir
    Path images;

    @Test
    @DisplayName("should register the form and publish its chart files when an OSCAR 19 package is imported")
    void shouldRegisterFormAndPublishAssets_whenAnOscarPackageIsImported() throws Exception {
        List<String> assets = List.of("FAKE-growth.js", "FAKE-header.png", "FAKE-chart.pdf", "FAKE-chart.txt");
        var bytes = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(bytes)) {
            zip.putNextEntry(new ZipEntry("eform.properties"));
            zip.write("form.name=FAKE Growth Record\nform.htmlFilename=FAKE-growth.html\n".getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry("FAKE-growth.html"));
            zip.write("<html><head><title>FAKE Growth Record</title></head><body></body></html>".getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
            for (String asset : assets) {
                zip.putNextEntry(new ZipEntry(asset));
                zip.write(new byte[] {1, 2, 3});
                zip.closeEntry();
            }
        }
        ArgumentCaptor<EForm> saved = ArgumentCaptor.forClass(EForm.class);
        List<String> warnings;
        try (var folder = mockStatic(ImageUploadController.class); var forms = mockStatic(EFormUtil.class)) {
            folder.when(ImageUploadController::getImageFolder).thenReturn(images.toFile());

            warnings = new EFormExportZip(Runnable::run).importForm(new ByteArrayInputStream(bytes.toByteArray()));

            forms.verify(() -> EFormUtil.saveEForm(saved.capture()));
        }

        assertThat(warnings).isEmpty();
        assertThat(saved.getValue().getFormName()).isEqualTo("FAKE Growth Record");
        assertThat(saved.getValue().getFormFileName()).isEqualTo("FAKE-growth.html");
        assertThat(saved.getValue().getFormHtml()).contains("<title>FAKE Growth Record");
        assertThat(assets).allSatisfy(asset -> assertThat(images.resolve(asset)).isNotEmptyFile());
        // The form's own HTML is a database row, never a file a browser can fetch as an image.
        assertThat(images.resolve("FAKE-growth.html")).doesNotExist();
    }

    @Test
    @DisplayName("should name the form and the file when an archive's properties name HTML it does not hold")
    void shouldNameFormAndFile_whenArchiveLacksHtmlItsPropertiesName() throws Exception {
        var bytes = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(bytes)) {
            zip.putNextEntry(new ZipEntry("eform.properties"));
            zip.write("form.name=FAKE Growth Record\nform.htmlFilename=renamed-later.html\n"
                    .getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry("actual-name.html"));
            zip.write("<html><body>FAKE</body></html>".getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry("FAKE-chart.png"));
            zip.write(new byte[] {1, 2, 3});
            zip.closeEntry();
        }

        try (var folder = mockStatic(ImageUploadController.class); var forms = mockStatic(EFormUtil.class)) {
            folder.when(ImageUploadController::getImageFolder).thenReturn(images.toFile());
            var importer = new EFormExportZip(registrations -> {
                throw new AssertionError("A form without HTML reached registration");
            });

            assertThatThrownBy(() -> importer.importForm(new ByteArrayInputStream(bytes.toByteArray())))
                    .isInstanceOfSatisfying(EFormImportHtmlMissingException.class, missing -> {
                        assertThat(missing.getFormName()).isEqualTo("FAKE Growth Record");
                        assertThat(missing.getHtmlFileName()).isEqualTo("renamed-later.html");
                        assertThat(missing).hasMessage("ZIP form refers to a missing HTML entry");
                    });

            forms.verify(() -> EFormUtil.saveEForm(any(EForm.class)), never());
        }

        // Nothing from the refused archive is left where a browser could fetch it.
        assertThat(images.resolve("FAKE-chart.png")).doesNotExist();
        assertThat(images.resolve("actual-name.html")).doesNotExist();
        try (var staged = Files.list(images.resolve("extractFolder"))) {
            assertThat(staged.map(path -> path.getFileName().toString()))
                    .containsExactly(EFormImagePublicationLock.LOCK_FILE_NAME);
        }
    }

    /**
     * {@code eform.restrictToProgram} is {@code NOT NULL} on CARLOS. A single-row insert of an
     * explicit NULL is refused whatever the server's SQL mode, which made these files unloadable.
     */
    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = "ndss.sql")
    @DisplayName("should give every eForm row a restrictToProgram value in the release SQL")
    void shouldGiveRestrictToProgramValue_inReleaseEformSql(String fileName) throws Exception {
        String sql = Files.readString(Path.of("release", fileName), StandardCharsets.UTF_8);
        Matcher columns = Pattern.compile("INSERT INTO `eform` \\(([^)]*)\\) VALUES").matcher(sql);

        int statements = 0;
        while (columns.find()) {
            statements++;
            assertThat(columns.group(1).trim()).as("column list in %s", fileName).endsWith("`restrictToProgram`");
        }
        assertThat(statements).as("eForm inserts in %s", fileName).isPositive();
        // Each row ends "..., <showLatestFormOnly>, <programNo>, <restrictToProgram>)".
        Matcher rowEnds = Pattern.compile(", (?:NULL|\\d+), (NULL|\\d+)\\)[,;]\\s*$", Pattern.MULTILINE).matcher(sql);
        int rows = 0;
        while (rowEnds.find()) {
            rows++;
            assertThat(rowEnds.group(1)).as("restrictToProgram of row %s in %s", rows, fileName).isEqualTo("0");
        }
        assertThat(rows).as("eForm rows in %s", fileName).isGreaterThanOrEqualTo(statements);
    }
}
