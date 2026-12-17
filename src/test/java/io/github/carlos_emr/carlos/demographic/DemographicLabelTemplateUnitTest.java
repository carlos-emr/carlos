/* Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later. */
package io.github.carlos_emr.carlos.demographic;

import java.io.InputStream;
import java.sql.Connection;
import java.sql.DriverManager;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.sf.jasperreports.engine.*;
import net.sf.jasperreports.engine.data.JRMapCollectionDataSource;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.parser.PdfTextExtractor;
import static org.assertj.core.api.Assertions.assertThat;

@Tag("unit")
class DemographicLabelTemplateUnitTest {
    @ParameterizedTest
    @ValueSource(strings = {"label.xml", "Addresslabel.xml", "Chartlabel.xml", "ClientLabLabel.xml", "SexualHealthClinicLabel.xml"})
    void shouldRender_withPatientIdentityUsingRuntimeJasperVersion(String name) throws Exception {
        try (InputStream template = getClass().getResourceAsStream("/oscar/oscarDemographic/" + name)) {
            assertThat(template).isNotNull();
            JasperReport report = JasperCompileManager.compileReport(template);
            assertThat(report.getQuery().getText()).contains("$P{demo}");
            Map<String, Object> row = new HashMap<>();
            for (JRField field : report.getFields()) {
                row.put(field.getName(), field.getValueClass() == Integer.class ? Integer.valueOf(123) : "123");
            }
            row.put("first_name", "TestGiven");
            row.put("middle_name", name.equals("label.xml") ? null : "Łukasz");
            row.put("last_name", "TestFamily");
            row.put("year_of_birth", "2000");
            row.put("month_of_birth", "01");
            row.put("date_of_birth", "02");
            JasperPrint print = JasperFillManager.fillReport(report, new HashMap<>(),
                    new JRMapCollectionDataSource(List.of(row)));
            byte[] pdf = JasperExportManager.exportReportToPdf(print);
            try (PdfReader reader = new PdfReader(pdf)) {
                assertThat(reader.getNumberOfPages()).isEqualTo(1);
                String text = new PdfTextExtractor(reader).getTextFromPage(1);
                assertThat(text).contains("TestGiven", "TestFamily");
                if (name.equals("label.xml")) assertThat(text).doesNotContain("null");
                if (name.equals("Chartlabel.xml")) assertThat(text).contains("Łukasz");
            }
        }
    }

    @Test
    void shouldPrintDoctorOnlyWithAName_onTheDefaultPdfLabel() throws Exception {
        try (InputStream template = getClass().getResourceAsStream("/oscar/oscarDemographic/label.xml");
             Connection db = DriverManager.getConnection("jdbc:h2:mem:;MODE=MariaDB");
             var sql = db.createStatement()) {
            JasperReport report = JasperCompileManager.compileReport(template);
            sql.execute("""
                    CREATE TABLE provider (provider_no VARCHAR PRIMARY KEY, last_name VARCHAR, first_name VARCHAR)
                    """);
            sql.execute("""
                    INSERT INTO provider VALUES ('1', '', ''), ('2', '  ', '\t '),
                        ('3', ' Smith ', ' '), ('4', NULL, ' Jo '), ('5', ' Smith ', ' Jo ')
                    """);
            sql.execute("""
                    CREATE TABLE demographic AS SELECT id AS demographic_no, id AS provider_no,
                        'FAKE' AS last_name, 'Anne' AS first_name, '' AS middleNames, '42' AS chart_no,
                        '' AS address, '' AS city, '' AS province, '' AS postal,
                        '+14165550100' AS phone, '' AS phone2, 'a@example.org' AS email,
                        '2000' AS year_of_birth, '01' AS month_of_birth, '02' AS date_of_birth,
                        '' AS hin, '' AS ver, 'F' AS sex FROM (VALUES ('0'), ('1'), ('2'), ('3'), ('4'), ('5')) patients(id)
                    """);

            assertThat(labelText(report, db, "0")).doesNotContain("Dr.", "EMAIL:", "a@example.org");
            for (String id : List.of("1", "2")) {
                assertThat(labelText(report, db, id)).contains("EMAIL: a@example.org").doesNotContain("Dr.");
            }
            assertThat(labelText(report, db, "3")).contains("Dr. Smith").doesNotContain("Dr. Smith,");
            assertThat(labelText(report, db, "4")).contains("Dr. Jo");
            assertThat(labelText(report, db, "5")).contains("Dr. Smith, Jo", "EMAIL: a@example.org");
        }
    }

    private static String labelText(JasperReport report, Connection db, String id) throws Exception {
        Map<String, Object> parameters = new HashMap<>();
        parameters.put("demo", id);
        JasperPrint print = JasperFillManager.fillReport(report, parameters, db);
        try (PdfReader reader = new PdfReader(JasperExportManager.exportReportToPdf(print))) {
            assertThat(reader.getNumberOfPages()).isEqualTo(1);
            assertThat(reader.getPageSize(1).getWidth()).isEqualTo(350f);
            assertThat(reader.getPageSize(1).getHeight()).isEqualTo(75f);
            String text = new PdfTextExtractor(reader).getTextFromPage(1);
            assertThat(text).contains("FAKE", "Anne", "DOB:", "2000", "416-555-0100").doesNotContain("null");
            return text;
        }
    }

    @Test
    void shouldRenderBlankAge_whenBirthDateFieldsAreEmpty() throws Exception {
        try (InputStream template = getClass().getResourceAsStream("/oscar/oscarDemographic/Chartlabel.xml")) {
            JasperReport report = JasperCompileManager.compileReport(template);
            Map<String, Object> row = new HashMap<>();
            for (JRField field : report.getFields()) row.put(field.getName(), "");
            row.put("first_name", "Anne");
            row.put("last_name", "FAKE Partial");
            JasperPrint print = JasperFillManager.fillReport(report, new HashMap<>(),
                    new JRMapCollectionDataSource(List.of(row)));
            try (PdfReader reader = new PdfReader(JasperExportManager.exportReportToPdf(print))) {
                String text = new PdfTextExtractor(reader).getTextFromPage(1);
                assertThat(text).contains("Anne", "AGE:").doesNotContain("null");
                assertThat(text).doesNotContainPattern("AGE:\\s*\\d");
            }
        }
    }

}
