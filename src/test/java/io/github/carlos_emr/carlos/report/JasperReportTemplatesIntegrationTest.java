/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors.
 */
package io.github.carlos_emr.carlos.report;

import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.sf.jasperreports.engine.JRField;
import net.sf.jasperreports.engine.JasperCompileManager;
import net.sf.jasperreports.engine.JasperExportManager;
import net.sf.jasperreports.engine.xml.JRXmlLoader;
import net.sf.jasperreports.engine.xml.JRXmlWriter;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.TestFactory;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Compile every packaged Jasper template with the actual report engine, including expression imports.
 *
 * <p>Templates named {@code .xml} (labels, day sheets) are included: they kept JasperReports 6
 * root attributes after the 7.x upgrade, failed to load at all, and went unnoticed while this test
 * only looked at {@code .jrxml} files (issue #5046).
 */
@Tag("integration")
@Tag("report")
class JasperReportTemplatesIntegrationTest {
    private static final Path RESOURCES = Path.of("src/main/resources");

    @TestFactory
    List<DynamicTest> shouldCompilePackagedTemplates_withCurrentJasperReports() throws Exception {
        try (var files = Files.walk(RESOURCES)) {
            var templates = files.filter(JasperReportTemplatesIntegrationTest::isJasperTemplate).sorted().toList();
            assertThat(templates).hasSizeGreaterThanOrEqualTo(38);
            return templates.stream().map(path -> DynamicTest.dynamicTest(RESOURCES.relativize(path).toString(), () -> {
                byte[] template = Files.readAllBytes(validateResource(path));
                assertThat(JasperCompileManager.compileReport(new ByteArrayInputStream(template)).getName()).isNotBlank();
                // Jackson needs native StAX2 writeRaw support when writing the JRXML design.
                var design = JRXmlLoader.load(new ByteArrayInputStream(template));
                var output = new ByteArrayOutputStream();
                JRXmlWriter.writeReport(design, output, StandardCharsets.UTF_8.name());
                var reloaded = JRXmlLoader.load(new ByteArrayInputStream(output.toByteArray()));
                assertThat(reloaded.getName()).isEqualTo(design.getName());
                assertThat(reloaded.getFields()).extracting(JRField::getName)
                        .containsExactlyElementsOf(java.util.Arrays.stream(design.getFields())
                                .map(JRField::getName).toList());
            })).toList();
        }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {
            "oscar/oscarDemographic/label.xml", "oscar/oscarDemographic/Chartlabel.xml"})
    void shouldPrintReadableHomeNumbers_whenTheQueryReturnsStoredText(String template) throws Exception {
        try (var input = Files.newInputStream(validateResource(RESOURCES.resolve(template)))) {
            var report = JasperCompileManager.compileReport(input);
            var line = new java.util.HashMap<String, Object>();
            for (var field : report.getFields()) line.put(field.getName(), "");
            line.put("year_of_birth", "1990");
            line.put("phone", "+14165550100;ext=02");
            var data = new net.sf.jasperreports.engine.data.JRMapCollectionDataSource(List.of(line));
            var print = net.sf.jasperreports.engine.JasperFillManager.fillReport(report,
                    new java.util.HashMap<>(), data);
            assertThat(print.getPages().stream().flatMap(page -> page.getElements().stream())
                    .filter(net.sf.jasperreports.engine.JRPrintText.class::isInstance)
                    .map(net.sf.jasperreports.engine.JRPrintText.class::cast)
                    .map(net.sf.jasperreports.engine.JRPrintText::getFullText))
                    .anyMatch(text -> text.contains("416-555-0100 ext. 02"));
            try (var pdf = Loader.loadPDF(JasperExportManager.exportReportToPdf(print))) {
                assertThat(pdf.getNumberOfPages()).isEqualTo(1);
                assertThat(new PDFTextStripper().getText(pdf)).contains("416-555-0100 ext. 02");
            }
        }
    }

    static boolean isJasperTemplate(Path path) {
        String name = path.toString();
        if (name.endsWith(".jrxml")) {
            return true;
        }
        try {
            return name.endsWith(".xml")
                    && Files.readString(validateResource(path), StandardCharsets.UTF_8).contains("<jasperReport");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static Path validateResource(Path path) {
        return PathValidationUtils.validateExistingPath(path.toFile(), RESOURCES.toFile()).toPath();
    }
}
