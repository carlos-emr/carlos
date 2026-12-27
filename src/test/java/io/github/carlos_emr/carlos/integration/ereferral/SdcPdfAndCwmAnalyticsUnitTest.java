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
package io.github.carlos_emr.carlos.integration.ereferral;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.integration.ereferral.analytics.CwmAnalyticsContributorService;
import io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralMessageValidationException;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import io.github.carlos_emr.carlos.integration.ereferral.pdf.EReferralPdfComposer;
import io.github.carlos_emr.carlos.integration.ereferral.sdc.SdcPatientPopulationContext;
import io.github.carlos_emr.carlos.integration.ereferral.sdc.SdcQuestionnaireService;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralConfigDao;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralConfig;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import java.io.ByteArrayOutputStream;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.hl7.fhir.r4.model.CodeType;
import org.hl7.fhir.r4.model.Extension;
import org.hl7.fhir.r4.model.Questionnaire;
import org.hl7.fhir.r4.model.QuestionnaireResponse;
import org.hl7.fhir.r4.model.StringType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.openpdf.text.Document;
import org.openpdf.text.Paragraph;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.PdfWriter;
import org.openpdf.text.pdf.parser.PdfTextExtractor;

/**
 * Clean-room unit tests for Ontario eForms SDC v1.2.0 population/extraction/EN-FR XSS-safe
 * narratives, consolidated OpenPDF referral PDF composition, and redacted CWM MDS analytics
 * using synthetic {@code FAKE-*} data only.
 *
 * @since 2026-12-21
 */
@Tag("unit")
@DisplayName("Track 2 Batch 11b — SDC v1.2.0 eForms, Consolidated PDF Composer & Redacted CWM Analytics")
class SdcPdfAndCwmAnalyticsUnitTest {

    private final SdcQuestionnaireService sdcService = new SdcQuestionnaireService();
    private final EReferralPdfComposer pdfComposer = new EReferralPdfComposer();

    @Test
    void shouldPopulateExtractAndRenderBilingualXssSafeNarratives() {
        Questionnaire q = new Questionnaire();
        q.setUrl("https://eforms.example.test/Questionnaire/fake-referral");
        Questionnaire.QuestionnaireItemComponent nameItem = q.addItem()
                .setLinkId("patient.name.family")
                .setText("Family Name")
                .setType(Questionnaire.QuestionnaireItemType.STRING);
        Extension frTrans = new Extension(SdcQuestionnaireService.TRANSLATION_EXTENSION_URL);
        frTrans.addExtension("lang", new CodeType("fr"));
        frTrans.addExtension("content", new StringType("Nom de famille"));
        nameItem.getTextElement().addExtension(frTrans);

        q.addItem().setLinkId("patient.problems").setText("Active Problems")
                .setType(Questionnaire.QuestionnaireItemType.STRING);
        q.addItem().setLinkId("patient.allergies").setText("Allergies")
                .setType(Questionnaire.QuestionnaireItemType.STRING);

        SdcPatientPopulationContext ctx = new SdcPatientPopulationContext(
                1001, "FAKE-Alex", "FAKE-O'Connor & <Test>", "9998887776",
                LocalDate.of(1980, 5, 14), "other",
                List.of("FAKE-Hypertension"), List.of("FAKE-Ramipril"), List.of("FAKE-Penicillin"));

        QuestionnaireResponse populated = sdcService.populate(q, ctx, Locale.CANADA_FRENCH);
        var summary = sdcService.extractSummaryMap(populated);
        assertThat(summary.get("patient.name.family")).isEqualTo("FAKE-O'Connor & <Test>");
        assertThat(summary.get("patient.problems")).contains("FAKE-Hypertension");
        assertThat(summary.get("patient.allergies")).contains("FAKE-Penicillin");

        String frHtml = sdcService.renderSafeNarrative(populated, q, Locale.CANADA_FRENCH);
        assertThat(frHtml)
                .contains("lang=\"fr\"")
                .contains("Nom de famille")
                .contains("FAKE-O'Connor &amp; &lt;Test&gt;")
                .doesNotContain("<Test>");

        String enHtml = sdcService.renderSafeNarrative(populated, q, Locale.CANADA);
        assertThat(enHtml).contains("lang=\"en\"").contains("Family Name");

        // Reject active XSS/script injection in QuestionnaireResponse answers
        QuestionnaireResponse poisoned = new QuestionnaireResponse();
        poisoned.setStatus(QuestionnaireResponse.QuestionnaireResponseStatus.COMPLETED);
        poisoned.addItem().setLinkId("note").setText("Note")
                .addAnswer().setValue(new StringType("<script>alert(1)</script>"));
        assertThatThrownBy(() -> sdcService.renderSafeNarrative(poisoned, null, Locale.CANADA))
                .isInstanceOf(EReferralMessageValidationException.class)
                .hasMessageContaining("Unsafe HTML");
    }

    /**
     * A partner message may hold 10 MB. Each text needs milliseconds when the time grows with its length and
     * minutes when it grows with the square; the limit lies far from both, for a slow machine.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '"', textBlock = """
            "<"  | "<"
            "<"  | " "
            "<a" | "<a "
            "<a" | "\u0301"
            "a"  | "\u0301"
            """)
    void shouldRenderNarrativeWithoutDelay_forLongHostileAnswer(String start, String repeated) {
        String answer = start + repeated.repeat(60_000 / repeated.length()) + " FAKE end";

        String html = assertTimeoutPreemptively(Duration.ofSeconds(10),
                () -> sdcService.renderSafeNarrative(responseWith(answer), null, Locale.CANADA));

        assertThat(html).contains(SafeEncode.forHtmlContent(answer));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "<script>", "< / SCRIPT>", "<\n\t/\n iframe src=x>", "<svg/onload=x>", "< style>", "<<math>",
        "JavaScript :x", "vbscript:", "data : text/html,x",
        "<img src=x\nonerror = 1>", "<a <b title=\"x\" onwheel=1", "< on time onset =", "x onclick =1"})
    void shouldRejectAnswer_withActiveMarkup(String answer) {
        assertThatThrownBy(() -> sdcService.renderSafeNarrative(responseWith(answer), null, Locale.CANADA))
                .isInstanceOf(EReferralMessageValidationException.class)
                .hasMessageContaining("Unsafe HTML");
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "BP < 140 / 90, HbA1c <7", "< 5 / / form", "<scripts>", "the form of a script", "data: text",
        "a < b > onset= 3 days", "<condonation=", "on = 3", "onset = 3 days", "< on"})
    void shouldRenderAnswer_withoutActiveMarkup(String answer) {
        assertThat(sdcService.renderSafeNarrative(responseWith(answer), null, Locale.CANADA))
                .contains(SafeEncode.forHtmlContent(answer));
    }

    private static QuestionnaireResponse responseWith(String answer) {
        QuestionnaireResponse response = new QuestionnaireResponse();
        response.setStatus(QuestionnaireResponse.QuestionnaireResponseStatus.COMPLETED);
        response.addItem().setLinkId("note").setText("Note").addAnswer().setValue(new StringType(answer));
        return response;
    }

    @Test
    void shouldComposeConsolidatedReferralAndAttachmentPdfWithUnicodeAndRejectRevoked() throws Exception {
        EReferralRequest req = new EReferralRequest();
        req.setFhirServiceRequestId("fake-sr-pdf-1");
        req.setWorkflowKind(EReferralRequest.WORKFLOW_EREFERRAL);
        req.setStatus("active");
        req.setTaskStatus("received");
        req.setPlacerIdentifier("FAKE-PLACER-42");

        // Build a valid 1-page synthetic PDF attachment
        ByteArrayOutputStream attOut = new ByteArrayOutputStream();
        Document attDoc = new Document();
        PdfWriter.getInstance(attDoc, attOut);
        attDoc.open();
        attDoc.add(new Paragraph("FAKE Attachment Document"));
        attDoc.close();

        byte[] consolidated = pdfComposer.compose(
                req,
                "FAKE-Patient \u9673 (\u00c9l\u00e8ve)",
                "FAKE Clinical reason for cardiology assessment.",
                List.of(new SdcQuestionnaireService.ExtractedAnswer(
                        "q1", "Primary symptom", List.of("FAKE Exertional dyspnea"), false)),
                List.of(new EReferralPdfComposer.AttachmentEntry(
                        "FAKE ECG Report", "application/pdf", attOut.toByteArray())));

        assertThat(consolidated.length).isGreaterThan(500);
        assertThat(new String(consolidated, 0, 5, java.nio.charset.StandardCharsets.US_ASCII)).isEqualTo("%PDF-");
        try (PdfReader reader = new PdfReader(consolidated)) {
            assertThat(reader.getNumberOfPages()).isGreaterThanOrEqualTo(2);
        }

        // Minor 15: AttachmentEntry.pdfBytes() returns a defensive copy (EI_EXPOSE_REP)
        byte[] rawAtt = attOut.toByteArray();
        var attEntry = new EReferralPdfComposer.AttachmentEntry("FAKE ECG Report", "application/pdf", rawAtt);
        byte[] firstCopy = attEntry.pdfBytes();
        assertThat(firstCopy).isNotSameAs(rawAtt);
        firstCopy[0] = (byte) (firstCopy[0] ^ 0xFF);
        assertThat(attEntry.pdfBytes()).isEqualTo(rawAtt);

        // Revoked referrals must never render a clinical PDF
        req.setRevoked(true);
        assertThatThrownBy(() -> pdfComposer.compose(req, "FAKE", "FAKE", List.of(), List.of()))
                .isInstanceOf(IllegalStateException.class);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldSayThatChangeWaits_onlyWhileOneDoes(boolean waits) throws Exception {
        EReferralRequest req = new EReferralRequest();
        req.setFhirServiceRequestId("fake-sr-pdf-2");
        req.setStatus("active");
        req.setPendingCorrectionAt(waits ? LocalDateTime.of(2026, 12, 1, 8, 0) : null);

        byte[] packet = pdfComposer.compose(req, "FAKE-Patient", "FAKE reason", List.of(), List.of());

        try (PdfReader reader = new PdfReader(packet)) {
            String text = new PdfTextExtractor(reader).getTextFromPage(1).replaceAll("\\s+", " ");
            assertThat(text.contains("A change from the partner waits for a decision. It is not in this packet."))
                    .as(text).isEqualTo(waits);
        }
    }

    @Test
    void shouldEmitRedactedCwmAnalyticsOnlyWhenEnabledAndContainZeroPhi() throws Exception {
        Clock clock = Clock.fixed(Instant.parse("2026-12-21T07:05:00Z"), ZoneOffset.UTC);
        SmartFeatureAvailability bcAvail = mock(SmartFeatureAvailability.class);
        when(bcAvail.isOntarioBillingRegion()).thenReturn(false);
        EReferralConfigDao cfgDao = mock(EReferralConfigDao.class);

        // Zero SQL outside Ontario
        CwmAnalyticsContributorService bcService = new CwmAnalyticsContributorService(bcAvail, cfgDao, clock);
        bcService.setEventSink(event -> { });
        assertThat(bcService.isEnabled()).isFalse();
        verify(cfgDao, never()).findSingleton();

        // Disabled by default in Ontario
        SmartFeatureAvailability onAvail = mock(SmartFeatureAvailability.class);
        when(onAvail.isOntarioBillingRegion()).thenReturn(true);
        EReferralConfig cfg = new EReferralConfig();
        cfg.setEnabled(true);
        cfg.setCwmAnalyticsEnabled(false);
        when(cfgDao.findSingleton()).thenReturn(Optional.of(cfg));

        CwmAnalyticsContributorService service = new CwmAnalyticsContributorService(onAvail, cfgDao, clock);
        service.setEventSink(event -> { });
        EReferralRequest req = new EReferralRequest();
        req.setFhirServiceRequestId("fake-sr-cwm");
        req.setDemographicNo(1001);
        req.setWorkflowKind(EReferralRequest.WORKFLOW_EREFERRAL);
        req.setStatus("active");
        req.setTaskStatus("accepted");
        req.setCentralIntakeRoutingId("fake-ci-1");
        req.setPayloadJson("{\"patientName\":\"FAKE-SECRET-NAME\",\"hin\":\"9991112222\"}");

        assertThat(service.buildRedactedEventIfEnabled(
                req, "add-service-request", "urgent", "cardiology", "2.16.840.1", "2.16.840.2", false)).isEmpty();

        // Enabled -> strictly redacted JSON with ZERO PHI
        cfg.setCwmAnalyticsEnabled(true);
        var eventOpt = service.buildRedactedEventIfEnabled(
                req, "notify-update-process-request", "urgent", "cardiology", "2.16.840.1", "2.16.840.2", true);
        assertThat(eventOpt).isPresent();
        String json = service.serializeRedactedEvent(eventOpt.get());
        // A random event UUID can contain the digits of the fixture's demographic number.
        var event = new com.fasterxml.jackson.databind.ObjectMapper().readValue(
                json, com.fasterxml.jackson.databind.node.ObjectNode.class);
        assertThat(event.remove("eventId").asText()).isEqualTo(eventOpt.get().eventId());
        assertThat(event.has("demographicNo")).isFalse();
        assertThat(event.toString())
                .contains("\"workflowKind\":\"EREFERRAL\"")
                .contains("\"centralIntakeRouted\":true")
                .contains("\"convertedFromEconsult\":true")
                .doesNotContain("FAKE-SECRET-NAME")
                .doesNotContain("9991112222")
                .doesNotContain("1001")
                .doesNotContain("payloadJson");
    }

    /** An installation can still hold the setting from the time when the page offered it. */
    @Test
    void shouldBuildNoAnalyticsEvent_withoutADestination() {
        SmartFeatureAvailability ontario = mock(SmartFeatureAvailability.class);
        when(ontario.isOntarioBillingRegion()).thenReturn(true);
        EReferralConfig config = new EReferralConfig();
        config.setEnabled(true);
        config.setCwmAnalyticsEnabled(true);
        EReferralConfigDao configDao = mock(EReferralConfigDao.class);
        when(configDao.findSingleton()).thenReturn(Optional.of(config));
        var service = new CwmAnalyticsContributorService(ontario, configDao, Clock.systemUTC());
        EReferralRequest referral = new EReferralRequest();

        assertThat(service.isEnabled()).isFalse();
        assertThat(service.publishRedactedEventIfEnabled(
                referral, "add-service-request", null, null, null, null, false)).isEmpty();

        List<String> received = new ArrayList<>();
        service.setEventSink(received::add);
        assertThat(service.publishRedactedEventIfEnabled(
                referral, "add-service-request", null, null, null, null, false)).isPresent();
        assertThat(received).hasSize(1);

        service.setEventSink(null);
        assertThat(service.isEnabled()).isFalse();
    }
}
