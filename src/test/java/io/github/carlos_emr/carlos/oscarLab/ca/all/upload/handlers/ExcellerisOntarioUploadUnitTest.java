/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.oscarLab.ca.all.upload.handlers;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.Factory;
import io.github.carlos_emr.carlos.lab.ca.all.upload.MessageUploader;
import io.github.carlos_emr.carlos.lab.ca.all.upload.RouteReportResults;
import io.github.carlos_emr.carlos.lab.ca.all.upload.handlers.ExcellerisOntarioHandler;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.utility.XmlUtils;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@org.junit.jupiter.api.Tag("unit")
@org.junit.jupiter.api.Tag("lab")
@Isolated("Overrides legacy lab configuration and routing")
class ExcellerisOntarioUploadUnitTest {
    private static final String FEED = "ExcellerisON";
    // The vendor samples follow the Excelleris Technologies EMR Interface Guide
    // for Ontario, version 1.3.3 (18 October 2023).
    private static final String DIRECTORY = "/labs/Excelleris-ON/";
    static final String DISCIPLINE = "PROTEIN ELECTROPHORESIS/PROTEIN ELECTROPHORESIS/ACUTE HEPATITIS: "
            + "BIOCHEMISTRY / ".repeat(19) + "Anti-Phospholipid Antibody";

    static String fixtureBody() throws Exception {
        return messages("synthetic-ontario.xml").item(0).getTextContent();
    }

    private static org.w3c.dom.NodeList messages(String name) throws Exception {
        try (var in = ExcellerisOntarioUploadUnitTest.class.getResourceAsStream(DIRECTORY + name)) {
            assertThat(in).isNotNull();
            return XmlUtils.createSecureDocumentBuilderFactory().newDocumentBuilder().parse(in).getElementsByTagName("Message");
        }
    }

    @ParameterizedTest
    @CsvSource({"Accession Format Update_ Clinical Phase 1 QA.xml,6,9,44",
            "Accession Format Update_ Clinical Phase 2 QA.xml,3,4,33", "excellerisON-Micro.xml,5,5,86"})
    void shouldReadEveryOrderAndObservation_whenParsingTheCompleteVendorEnvelopes(String file, int reportCount, int orderCount, int obxCount) throws Exception {
        var all = messages(file);
        assertThat(all.getLength()).isEqualTo(reportCount);
        int orders = 0;
        int observations = 0;
        for (int n = 0; n < reportCount; n++) {
            var handler = Factory.getHandler(FEED, all.item(n).getTextContent());
            assertThat(handler).isInstanceOf(io.github.carlos_emr.carlos.lab.ca.all.parsers.ExcellerisOntarioHandler.class);
            orders += handler.getOBRCount();
            for (int i = 0; i < handler.getOBRCount(); i++) observations += handler.getOBXCount(i);
        }
        assertThat(orders).isEqualTo(orderCount);
        assertThat(observations).isEqualTo(obxCount);
    }

    @ParameterizedTest
    @CsvSource({"F,Completed,true", "I,Pending,false", "P,Preliminary,false", "A,Partial,false",
            "C,Completed/Corrected,true"})
    void shouldRespectOtherOrders_whenAnOntarioReportIncludesFinalResults(
            String firstStatus, String expectedStatus, boolean expectedFinal) throws Exception {
        // Change only the first OBR-25. The other two orders remain final.
        String body = fixtureBody().replaceFirst("PROTEIN ELECTROPHORESIS[|]F", "PROTEIN ELECTROPHORESIS|" + firstStatus);
        var report = Factory.getHandler(FEED, body);
        // LabResultData looks up the audit DAO on construction.
        try (var _ = mockStatic(SpringUtils.class)) {
            var listing = new LabResultData(LabResultData.HL7TEXT);
            listing.applyListingReportStatus(report.getOrderStatus());

            assertThat(listing.reportStatus).isEqualTo(expectedStatus);
            assertThat(listing.isFinal()).isEqualTo(expectedFinal);
        }
    }

    @Test
    void shouldPreserveWireDisciplineAndEmbeddedDocument_whenParsingTheFixture() throws Exception {
        String body = fixtureBody();
        var handler = new io.github.carlos_emr.carlos.lab.ca.all.parsers.ExcellerisOntarioHandler();
        handler.init(body);
        assertThat(handler.getDiscipline()).isEqualTo(DISCIPLINE).hasSizeGreaterThan(255);
        assertThat(handler.permitsSharedLoinc(0, 0)).isFalse();
        assertThat(handler.permitsSharedLoinc(0, 1)).isTrue();
        assertThat(handler.getOBXDocumentEncoding(2, 0)).isEqualTo("Base64");
        assertThat(new String(Base64.getDecoder().decode(handler.getOBXEmbeddedDocumentData(2, 0)), StandardCharsets.US_ASCII))
                .startsWith("%PDF-1.4").endsWith("%%EOF\n");
        handler.init(body.replace("QAONTUNKNOWN^Unmapped, Ontario^L", "QAONTUNKNOWN^^L"));
        assertThat(handler.getOBXCount(1)).isEqualTo(1);
        assertThat(Factory.getHandler(FEED, body.replace("2.3.1", "2.5"))).isNull();
    }

    @Test
    void shouldReadButRefuseToUpload_whenTheReportIsNotOneOrderedOruR01() throws Exception {
        String body = fixtureBody();
        var admitted = new io.github.carlos_emr.carlos.lab.ca.all.parsers.ExcellerisOntarioHandler();
        admitted.init(body);
        admitted.requireUploadableReport();
        String pid = body.substring(body.indexOf("PID|"), body.indexOf("ORC|"));
        for (String refused : List.of(
                body.replace("|ORU^R01|", "|ADT^A01^ORU_R01|"),
                body.replace("|ORU^R01|", "|ORU^R30^ORU_R01|"),
                body.substring(0, body.indexOf("ORC|")),
                body + pid + body.substring(body.indexOf("ORC|")))) {
            // A stored report (an earlier release, or OSCAR 19) still opens for display and filing ...
            var handler = Factory.getHandler(FEED, refused);
            assertThat(handler).isInstanceOf(io.github.carlos_emr.carlos.lab.ca.all.parsers.ExcellerisOntarioHandler.class);
            // ... but a new upload is refused before anything is stored.
            org.assertj.core.api.Assertions.assertThatThrownBy(
                    ((io.github.carlos_emr.carlos.lab.ca.all.parsers.ExcellerisOntarioHandler) handler)::requireUploadableReport)
                    .isInstanceOf(ca.uhn.hl7v2.HL7Exception.class);
        }
    }

    @Test
    void shouldKeepWhitespaceOnlyDisciplines_whenTheyArePresentOnTheWire() throws Exception {
        String body = fixtureBody();
        int second = body.indexOf("||PROTEIN ELECTROPHORESIS|F", body.indexOf("OBR|2|"));
        String spaced = body.substring(0, second) + "||  |F" + body.substring(second + "||PROTEIN ELECTROPHORESIS|F".length());
        var handler = new io.github.carlos_emr.carlos.lab.ca.all.parsers.ExcellerisOntarioHandler();
        handler.init(spaced);
        assertThat(handler.getDiscipline()).startsWith("PROTEIN ELECTROPHORESIS/  /ACUTE HEPATITIS: ");
    }

    @Test
    void shouldEnforceTheNativeByteLimit_withoutTrimmingWireText() {
        var row = new io.github.carlos_emr.carlos.commn.model.Hl7TextInfo();
        String discipline = "  ACUTE HEPATITIS / CHEMISTRY  ";
        row.setReportedDiscipline(discipline);
        assertThat(row.getDiscipline()).isEqualTo(discipline);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> row.setReportedDiscipline("🧪".repeat(4_194_304)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("byte limit");
    }

    @Test
    void shouldUseTheBuiltInOntarioHandler_forTheExcellerisOnFeed() {
        // Resolved before message_config.xml is read, so an unreadable or edited configuration
        // cannot send an ExcellerisON envelope to DefaultHandler.
        assertThat(io.github.carlos_emr.carlos.lab.ca.all.upload.HandlerClassFactory.getHandler(FEED))
                .isInstanceOf(ExcellerisOntarioHandler.class);
        // Handlers that name no rejection keep the upload audit empty.
        assertThat(new io.github.carlos_emr.carlos.lab.ca.all.upload.handlers.DefaultHandler().getRejectionReason()).isNull();
        // Mapping rows store the feed name as their lab type.
        assertThat(io.github.carlos_emr.carlos.commn.model.MeasurementMap.LAB_TYPE.valueOf(FEED).name()).isEqualTo(FEED);
    }

    @Test
    void shouldRefuseTheUpload_whenTheFileCannotBeReadAsAnEnvelope(@TempDir Path dir) throws Exception {
        var props = CarlosProperties.getInstance();
        String old = props.getProperty("DOCUMENT_DIR");
        var handler = new ExcellerisOntarioHandler();
        try (var route = mockStatic(MessageUploader.class)) {
            Path documents = Files.createDirectory(dir.resolve("documents"));
            Path outside = Files.writeString(dir.resolve("outside.xml"), "<HL7Messages/>");
            Path malformed = Files.writeString(documents.resolve("malformed.xml"), "<HL7Messages><Message>");
            Path folder = Files.createDirectory(documents.resolve("folder.xml"));
            props.setProperty("DOCUMENT_DIR", dir.resolve("missing").toString());
            assertThat(handler.parse(null, "qa", malformed.toString(), 1, "")).isNull();
            props.setProperty("DOCUMENT_DIR", documents.toString());
            for (Path refused : List.of(outside, documents.resolve("absent.xml"), folder, malformed)) {
                assertThat(handler.parse(null, "qa", refused.toString(), 1, "")).as(refused.getFileName().toString()).isNull();
                assertThat(handler.getLastLabNo()).isNull();
                assertThat(handler.getRejectionReason()).isEqualTo("Invalid ExcellerisON message envelope.");
            }
            route.verifyNoInteractions();
        } finally {
            if (old == null) props.remove("DOCUMENT_DIR"); else props.setProperty("DOCUMENT_DIR", old);
        }
    }

    @Test
    void shouldRejectTheWholeBatch_whenAnEnvelopeIsEmptyMalformedOrPartiallyRouted(@TempDir Path dir) throws Exception {
        var props = CarlosProperties.getInstance();
        String old = props.getProperty("DOCUMENT_DIR");
        props.setProperty("DOCUMENT_DIR", dir.toString());
        var handler = new ExcellerisOntarioHandler();
        Path file = dir.resolve("batch.xml");
        try (var spring = mockStatic(SpringUtils.class); var route = mockStatic(MessageUploader.class)) {
            var calls = new AtomicInteger();
            route.when(() -> MessageUploader.routeReport(isNull(), eq("qa"), eq(FEED), anyString(), eq(1), any(RouteReportResults.class)))
                    .thenAnswer(inv -> {
                        var result = inv.getArgument(5, RouteReportResults.class);
                        result.segmentId = "reject".equals(inv.getArgument(3)) ? 0 : calls.incrementAndGet();
                        return "";
                    });
            String valid = "<Message>valid</Message>";
            Files.writeString(file, "<!-- meta --><HL7Messages>\n  " + valid + "\n  " + valid + "</HL7Messages>");
            assertThat(handler.parse(null, "qa", file.toString(), 1, "")).isEqualTo("success");
            assertThat(handler.getLastLabNo()).isEqualTo(2);
            for (String invalid : List.of("<Wrong/>", "<HL7Messages/>", "<HL7Messages><Message> </Message></HL7Messages>",
                    "<HL7Messages><Message><Nested/></Message></HL7Messages>",
                    "<HL7Messages>" + valid + "<Message>reject</Message></HL7Messages>")) {
                Files.writeString(file, invalid);
                assertThat(handler.parse(null, "qa", file.toString(), 1, "")).isNull();
                assertThat(handler.getLastLabNo()).isNull();
                assertThat(handler.getRejectionReason()).isNotBlank();
            }
            assertThat(handler.getRejectionReason()).contains("message 2");
        } finally {
            if (old == null) props.remove("DOCUMENT_DIR"); else props.setProperty("DOCUMENT_DIR", old);
        }
    }
}
