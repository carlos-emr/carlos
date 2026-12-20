/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.cleanroom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jcraft.jsch.JSch;
import io.github.carlos_emr.carlos.report.data.QueryByExampleSqlValidator;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Properties;
import javax.xml.XMLConstants;
import javax.xml.transform.stream.StreamSource;
import javax.xml.validation.Schema;
import javax.xml.validation.SchemaFactory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.xml.sax.SAXException;

/**
 * Pure black-box characterization tests for Track 2 Batch 9a external contracts:
 * OntarioMD HRM SFTP transport dependencies, Ontario Flyway migration and governance
 * alignment, Query-By-Example denylist enforcement, lazy Spring/JPA registration, and
 * OntarioMD HRM 1.1.2 XSD 9-character DeliverToUserID compliance.
 *
 * @since 2026-12-20
 */
@Tag("unit")
@Tag("cleanroom")
@DisplayName("Batch 9a HRM SFTP Transport, Schema and Governance Characterization")
class Batch9aCharacterizationTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String MIGRATION_REL = "on/V1.0.59.88__hrm_sftp_transport_and_audit.sql";
    private static final Path MIGRATION_PATH = Path.of("database", "mysql", "migration",
            "on", "V1.0.59.88__hrm_sftp_transport_and_audit.sql");
    private static final List<String> REQUIRED_TABLES = List.of(
            "hrm_sftp_config",
            "hrm_poll_lock",
            "hrm_poll_run",
            "hrm_poll_item",
            "hrm_alert_event");

    @Test
    void shouldProvideJschTransportLibrary_onRuntimeClasspath() {
        assertThat(new JSch()).isNotNull();
    }

    @Test
    void shouldDeclareIdempotentOntarioHrmSftpTables_inFlywayMigration() throws IOException {
        assertThat(MIGRATION_PATH)
                .as("Ontario HRM SFTP transport migration must exist")
                .isRegularFile();
        String sql = Files.readString(MIGRATION_PATH, StandardCharsets.UTF_8);
        for (String table : REQUIRED_TABLES) {
            assertThat(sql)
                    .as("Migration must idempotently create table %s", table)
                    .containsIgnoringCase("CREATE TABLE IF NOT EXISTS")
                    .contains(table);
        }
        assertThat(sql).contains("lastUpdateUser").contains("lastUpdateDate");
    }

    @Test
    void shouldRegisterMigrationAndTables_acrossGovernanceContracts() throws IOException {
        String mergeOrder = Files.readString(Path.of("scripts", "flyway-merge-order.txt"), StandardCharsets.UTF_8);
        assertThat(mergeOrder).contains(MIGRATION_REL);

        String onContract = Files.readString(
                Path.of("database", "mysql", "schema-contract", "on.json"), StandardCharsets.UTF_8);
        for (String table : REQUIRED_TABLES) {
            assertThat(onContract).contains("\"" + table + "\"");
        }

        String catalogueRaw = readClasspathResource("cds-export/source-catalogue.json");
        JsonNode catalogue = JSON.readTree(catalogueRaw);
        JsonNode classifications = catalogue.path("tables");
        for (String table : REQUIRED_TABLES) {
            assertThat(classifications.path(table).asText())
                    .as("CDS source catalogue must classify %s as OPERATIONAL", table)
                    .isEqualTo("OPERATIONAL");
        }

        String grants = readClasspathResource("db/reporting/carlos_report_grants.sql");
        for (String table : REQUIRED_TABLES) {
            assertThat(grants)
                    .as("Reporting grants must classify %s as restricted", table)
                    .contains("'" + table + "'");
        }
    }

    @Test
    void shouldRejectSecretBearingHrmTables_inQueryByExampleValidator() {
        Properties props = new Properties();
        for (String table : REQUIRED_TABLES) {
            assertThatThrownBy(() -> QueryByExampleSqlValidator.validate("SELECT * FROM " + table, props))
                    .as("QueryByExampleSqlValidator must block ad-hoc SQL on %s", table)
                    .isInstanceOf(RuntimeException.class);
        }
    }

    @Test
    void shouldRegisterHrmJpaEntitiesAndLazySpringContext_onClasspath() throws IOException {
        String jpaXml = readClasspathResource("spring_jpa.xml");
        assertThat(jpaXml).contains("io.github.carlos_emr.carlos.integration.hrm.model");

        String appCtx = readClasspathResource("applicationContext.xml");
        assertThat(appCtx).contains("applicationContextHrmSftp.xml");

        String hrmCtx = readClasspathResource("applicationContextHrmSftp.xml");
        assertThat(hrmCtx).contains("default-lazy-init=\"true\"");
    }

    @Test
    void shouldValidateNineCharCnoAndRejectTenCharDeliverToUserId_againstHrmXsd112() throws Exception {
        SchemaFactory factory = SchemaFactory.newInstance(XMLConstants.W3C_XML_SCHEMA_NS_URI);
        factory.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        factory.setProperty(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "file,jar");
        Schema schema = factory.newSchema(getClass().getClassLoader().getResource("xsd/hrm/1.1.2/ontariomd_hrm.xsd"));

        String valid9CharXml = buildMinimalHrmXml("N12345678");
        assertThatCode(() -> schema.newValidator().validate(
                new StreamSource(new ByteArrayInputStream(valid9CharXml.getBytes(StandardCharsets.UTF_8)))))
                .doesNotThrowAnyException();

        String invalid10CharXml = buildMinimalHrmXml("N123456789");
        assertThatThrownBy(() -> schema.newValidator().validate(
                new StreamSource(new ByteArrayInputStream(invalid10CharXml.getBytes(StandardCharsets.UTF_8)))))
                .isInstanceOf(SAXException.class);
    }

    private static String readClasspathResource(String resourcePath) throws IOException {
        try (InputStream in = Batch9aCharacterizationTest.class.getClassLoader().getResourceAsStream(resourcePath)) {
            assertThat(in).as("Classpath resource %s must exist", resourcePath).isNotNull();
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static String buildMinimalHrmXml(String deliverToUserId) {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                + "<OmdCds xmlns=\"cds\" xmlns:cdsd=\"cds_dt\">\n"
                + "  <PatientRecord>\n"
                + "    <Demographics>\n"
                + "      <Names>\n"
                + "        <cdsd:LegalName namePurpose=\"L\">\n"
                + "          <cdsd:FirstName><cdsd:Part>FAKE-Pat</cdsd:Part><cdsd:PartType>GIV</cdsd:PartType></cdsd:FirstName>\n"
                + "          <cdsd:LastName><cdsd:Part>FAKE-Sample</cdsd:Part><cdsd:PartType>FAMC</cdsd:PartType></cdsd:LastName>\n"
                + "        </cdsd:LegalName>\n"
                + "      </Names>\n"
                + "      <DateOfBirth><cdsd:FullDate>1985-06-15</cdsd:FullDate></DateOfBirth>\n"
                + "      <HealthCard><cdsd:Number>9999999999</cdsd:Number><cdsd:Version>AB</cdsd:Version><cdsd:ProvinceCode>CA-ON</cdsd:ProvinceCode></HealthCard>\n"
                + "      <Gender>F</Gender>\n"
                + "      <UniqueVendorIdSequence>1</UniqueVendorIdSequence>\n"
                + "      <PersonStatusCode>A</PersonStatusCode>\n"
                + "    </Demographics>\n"
                + "    <ReportsReceived>\n"
                + "      <Media>Download</Media>\n"
                + "      <Format>Text</Format>\n"
                + "      <FileExtensionAndVersion>.txt</FileExtensionAndVersion>\n"
                + "      <Content><cdsd:TextContent>FAKE-CLINICAL-NOTE</cdsd:TextContent></Content>\n"
                + "      <Class>Medical Records Report</Class>\n"
                + "      <SubClass>Discharge Summary</SubClass>\n"
                + "      <EventDateTime><cdsd:FullDate>2026-12-01</cdsd:FullDate></EventDateTime>\n"
                + "      <ReceivedDateTime><cdsd:FullDate>2026-12-02</cdsd:FullDate></ReceivedDateTime>\n"
                + "      <SendingFacility>FAKE</SendingFacility>\n"
                + "      <SendingFacilityReportNumber>FAKE-RPT-001</SendingFacilityReportNumber>\n"
                + "      <ResultStatus>S</ResultStatus>\n"
                + "    </ReportsReceived>\n"
                + "    <TransactionInformation>\n"
                + "      <MessageUniqueID>FAKE-MSG-001</MessageUniqueID>\n"
                + "      <DeliverToUserID>" + deliverToUserId + "</DeliverToUserID>\n"
                + "      <Provider><cdsd:FirstName>FAKE-Clin</cdsd:FirstName><cdsd:LastName>FAKE-Provider</cdsd:LastName></Provider>\n"
                + "    </TransactionInformation>\n"
                + "  </PatientRecord>\n"
                + "</OmdCds>\n";
    }
}
