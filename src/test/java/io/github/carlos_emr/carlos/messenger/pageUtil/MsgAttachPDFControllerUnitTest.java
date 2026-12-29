/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.messenger.pageUtil;

import java.util.ArrayList;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.DeclaredMethods;
import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.EChartDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.CdsLegacyProjectionException;
import io.github.carlos_emr.carlos.commn.model.EChart;
import io.github.carlos_emr.carlos.commn.model.MessageTbl;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.messenger.data.MsgMessageData;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBeanResolver;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Pins the server-side rendering contract of {@code messenger/Doc2PDF} (carlos-emr/carlos#4133):
 * the request names a patient and item keys, the server chooses the route that renders each
 * item, and no request-supplied HTML can reach the PDF. Attached PDFs are staged for the compose
 * window that opened the chooser only, with the patient they were rendered for (issue #4673).
 */
@DisplayName("MsgAttachPDFController")
@Tag("unit")
@Tag("messenger")
@Tag("security")
class MsgAttachPDFControllerUnitTest extends CarlosUnitTestBase {

    private static final int PATIENT = 4133;
    private static final String PROVIDER = "999998";
    /** A token that must never reach a PDF or a log line. */
    private static final String FORGED_MARKUP = "<script>alert('FAKE-forged')</script>";

    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private MockedStatic<RxSessionBeanResolver> rxResolverMock;

    private SecurityInfoManager securityInfoManager;
    private DemographicManager demographicManager;
    private EChartDao eChartDao;
    private LoggedInInfo loggedInInfo;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    /** The login's message bean: attachments must never be put on it any more. */
    private MsgSessionBean bean;
    /** The key of the compose window the chooser was opened from. */
    private String key;

    /** Routes the action asked to render, in order. */
    private final List<String> renderedRoutes = new ArrayList<>();
    /** HTML handed to the PDF converter, in order. */
    private final List<String> convertedHtml = new ArrayList<>();
    private boolean renderFails;
    /** What the converter returns for every rendered item. */
    private String base64Pdf = "JVBERi0xLjQ=";
    /** Patients the current encounter was printed for, in order. */
    private final List<Integer> printedEncounters = new ArrayList<>();
    /** The byte cap each chart print was given, in order. */
    private final List<Long> printBudgets = new ArrayList<>();
    /** PDF bytes streamed as a preview by an item that printed its own PDF. */
    private final List<byte[]> streamedPdfs = new ArrayList<>();
    /** What the current encounter's print does: returns these bytes, or throws. */
    private byte[] encounterPdf = "%PDF-1.4 FAKE current encounter".getBytes(java.nio.charset.StandardCharsets.UTF_8);
    private RuntimeException encounterFailure;
    /** Patients whose attached chart notes were recorded, in order. */
    private final List<Integer> recordedAttachments = new ArrayList<>();
    private final List<Integer> recordedPreviews = new ArrayList<>();
    private RuntimeException recordFailure;
    /** The form of the controller that was made last. */
    private MsgAttachPDFForm form;

    @BeforeEach
    void setUp() {
        securityInfoManager = mock(SecurityInfoManager.class);
        demographicManager = mock(DemographicManager.class);
        eChartDao = mock(EChartDao.class);
        loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn(PROVIDER);

        request = new MockHttpServletRequest("POST", "/carlos/messenger/Doc2PDF");
        response = new MockHttpServletResponse();
        bean = new MsgSessionBean();
        request.getSession().setAttribute("msgSessionBean", bean);
        key = MsgAttachmentStaging.newKey();

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(loggedInInfo);
        rxResolverMock = mockStatic(RxSessionBeanResolver.class);

        allow("_msg", "w");
        allow("_demographic", "r");
        allow("_eChart", "r");
        allow("_rx", "r");
        allow("_casemgmt.notes", "r");
        when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, PATIENT)).thenReturn(true);

        Demographic patient = new Demographic();
        patient.setLastName("FAKE-Doe");
        patient.setFirstName("Pat");
        when(demographicManager.getDemographic(loggedInInfo, String.valueOf(PATIENT))).thenReturn(patient);

        EChart chart = new EChart();
        chart.setId(77);
        chart.setDemographicNo(PATIENT);
        chart.setEncounter("Historical note");
        chart.setTimestamp(new Date(0));
        when(eChartDao.getLatestChart(PATIENT)).thenReturn(chart);
    }

    @AfterEach
    void tearDown() {
        rxResolverMock.close();
        loggedInInfoMock.close();
    }

    private void allow(String object, String privilege) {
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq(object), eq(privilege), isNull()))
                .thenReturn(true);
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq(object), eq(privilege), eq(PATIENT)))
                .thenReturn(true);
    }

    private void deny(String object, String privilege) {
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq(object), eq(privilege), isNull()))
                .thenReturn(false);
    }

    /** Global read stays; only this patient is restricted for the module. */
    private void denyForPatient(String object) {
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq(object), eq("r"), eq(PATIENT)))
                .thenReturn(false);
    }

    private MsgAttachPDFController newAction() {
        MsgAttachPdfConfiguration.RouteRenderer renderer = (req, res, route) -> {
            renderedRoutes.add(route);
            if (renderFails) {
                throw new ServletException("FAKE render failure");
            }
            return "<html><body>rendered " + route + "</body></html>";
        };
        MsgAttachPdfConfiguration.PdfConverter converter = new MsgAttachPdfConfiguration.PdfConverter() {
            @Override
            public void streamPdf(HttpServletRequest req, HttpServletResponse res, String html) {
                convertedHtml.add(html);
                res.setContentType("application/pdf");
            }

            @Override
            public String toBase64Pdf(HttpServletRequest req, HttpServletResponse res, String html) {
                convertedHtml.add(html);
                return base64Pdf;
            }

            @Override
            public void streamPdfBytes(HttpServletResponse res, byte[] pdf) {
                streamedPdfs.add(pdf);
                res.setContentType("application/pdf");
            }
        };
        MsgAttachPdfConfiguration.EncounterPrinter encounterPrinter = (req, login, demographicNo, maxBytes) -> {
            printedEncounters.add(demographicNo);
            printBudgets.add(maxBytes);
            if (encounterFailure != null) {
                throw encounterFailure;
            }
            // As the composer does: a print longer than the cap is stopped and refused, never returned.
            // A null print is handed back as it is, so the action itself meets "printed nothing".
            if (encounterPdf != null && encounterPdf.length > maxBytes) {
                throw new MsgEncounterPdfComposer.PrintTooLargeException(maxBytes);
            }
            return encounterPdf;
        };
        MsgAttachPdfConfiguration.ChartNotesAudit recorder = (login, demographicNo, preview) -> {
            if (recordFailure != null) {
                throw recordFailure;
            }
            (preview ? recordedPreviews : recordedAttachments).add(demographicNo);
        };
        MsgAttachPDFController action = new MsgAttachPDFController(securityInfoManager, demographicManager,
                new MsgPdfAttachmentResolver(eChartDao), renderer, converter, encounterPrinter, recorder);
        form = new MsgAttachPDFForm();
        form.setDemographic_no(String.valueOf(PATIENT));
        form.setAttachmentKey(key);
        return action;
    }

    /** The chart PDFs staged for this test's compose window, or null. */
    private String stagedPdfs() {
        MsgAttachmentStaging.Staged staged = MsgAttachmentStaging.peek(request.getSession(), key);
        return staged == null ? null : staged.pdfAttachment();
    }

    /** Stages one earlier chart PDF for this test's compose window. */
    private void givenEarlierAttachment() {
        MsgAttachmentStaging.stagePdfs(request.getSession(), key, PATIENT, pdfRecord("FAKE earlier attachment"));
    }

    private static String pdfRecord(String title) {
        MsgSessionBean records = new MsgSessionBean();
        records.setAppendPDFAttachment("JVBERi0xLjQ=", title);
        return records.getPDFAttachment();
    }

    @Nested
    @DisplayName("request gate")
    class RequestGate {

        @Test
        @DisplayName("should refuse without _msg write")
        void shouldThrowSecurityException_whenMsgWriteDenied() {
            deny("_msg", "w");
            MsgAttachPDFController action = newAction();

            assertThatThrownBy(() -> DeclaredRights.check(action, "execute", securityInfoManager, request)).isInstanceOf(SecurityException.class).hasMessageContaining("_msg");
            assertThat(renderedRoutes).isEmpty();
        }

        @Test
        @DisplayName("should answer GET with 405 before rendering anything")
        void shouldReturn405_whenMethodIsGet() throws Exception {
            request.setMethod("GET");
            MsgAttachPDFController action = newAction();
            form.setIsPreview(true);
            form.setPreviewItem("demographic");

            DeclaredMethods.refuse(action, "execute", request, response);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            assertThat(response.getHeader("Allow")).isEqualTo("POST");
            assertThat(renderedRoutes).isEmpty();
        }

        @Test
        @DisplayName("should answer 400 when the patient number is missing or malformed")
        void shouldReturn400_whenDemographicNoInvalid() throws Exception {
            MsgAttachPDFController action = newAction();
            form.setDemographic_no("1 OR 1=1");

            assertThat(action.execute(request, response, form)).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
            assertThat(renderedRoutes).isEmpty();
        }

        @Test
        @DisplayName("should refuse a patient the caller may not open")
        void shouldThrowSecurityException_whenPatientAccessDenied() {
            when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, PATIENT)).thenReturn(false);
            MsgAttachPDFController action = newAction();
            form.setIsPreview(true);
            form.setPreviewItem("demographic");

            assertThatThrownBy(() -> action.execute(request, response, form)).isInstanceOf(SecurityException.class);
            assertThat(renderedRoutes).isEmpty();
        }
    }

    @Nested
    @DisplayName("preview")
    class Preview {

        @Test
        @DisplayName("should render the server-chosen demographic route and stream it as a PDF")
        void shouldStreamServerRenderedPdf_forDemographicItem() throws Exception {
            // A legacy client (or a forger) may still post srcText; it is not a parameter of the
            // action any more, so it cannot reach the converter.
            request.addParameter("srcText", FORGED_MARKUP);
            MsgAttachPDFController action = newAction();
            form.setIsPreview(true);
            form.setPreviewItem("demographic");

            assertThat(action.execute(request, response, form)).isEqualTo(PageSupport.NONE);

            assertThat(renderedRoutes).containsExactly("/demographic/DemographicPdfLabel?demographic_no=" + PATIENT);
            assertThat(convertedHtml).singleElement().asString()
                    .contains("rendered /demographic/DemographicPdfLabel")
                    .doesNotContain(FORGED_MARKUP);
            assertThat(response.getContentType()).isEqualTo("application/pdf");
            assertThat(stagedPdfs()).as("preview never attaches").isNull();
        }

        @Test
        @DisplayName("should render the latest encounter of the named patient")
        void shouldRenderLatestChart_forEncounterItem() throws Exception {
            MsgAttachPDFController action = newAction();
            form.setIsPreview(true);
            form.setPreviewItem("encounter");

            action.execute(request, response, form);

            assertThat(renderedRoutes)
                    .containsExactly("/encounter/ViewEcharthistoryprint?echartid=77&demographic_no=" + PATIENT);
        }

        @Test
        @DisplayName("should answer 400 for an item key the chooser never offers")
        void shouldReturn400_whenPreviewItemUnknown() throws Exception {
            MsgAttachPDFController action = newAction();
            form.setIsPreview(true);
            form.setPreviewItem("/admin/../security");

            assertThat(action.execute(request, response, form)).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
            assertThat(request.getAttribute("carlosMessengerAttachmentUnavailable")).isNull();
            assertThat(renderedRoutes).isEmpty();
        }

        @Test
        @DisplayName("should refuse an item whose module the caller cannot read, before including it")
        void shouldThrowSecurityException_whenItemModuleDenied() {
            deny("_rx", "r");
            MsgAttachPDFController action = newAction();
            form.setIsPreview(true);
            form.setPreviewItem("prescriptions");

            assertThatThrownBy(() -> action.execute(request, response, form)).isInstanceOf(SecurityException.class).hasMessageContaining("_rx");
            assertThat(renderedRoutes).isEmpty();
        }

        @Test
        @DisplayName("should refuse an encounter preview without _eChart read before looking the chart up")
        void shouldNotLookUpChart_whenEncounterReadDenied() {
            deny("_eChart", "r");
            MsgAttachPDFController action = newAction();
            form.setIsPreview(true);
            form.setPreviewItem("encounter");

            // Same refusal whether or not a chart exists: the lookup never runs, so the response
            // cannot reveal the encounter's existence.
            assertThatThrownBy(() -> action.execute(request, response, form)).isInstanceOf(SecurityException.class).hasMessageContaining("_eChart");
            verify(eChartDao, never()).getLatestChart(anyInt());
            assertThat(renderedRoutes).isEmpty();
        }

        @Test
        @DisplayName("should answer 500 rather than a PDF of an error when the item fails to render")
        void shouldReturn500_whenRenderFails() throws Exception {
            renderFails = true;
            MsgAttachPDFController action = newAction();
            form.setIsPreview(true);
            form.setPreviewItem("demographic");

            assertThat(action.execute(request, response, form)).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            assertThat(convertedHtml).isEmpty();
        }
    }

    @Nested
    @DisplayName("attach")
    class Attach {

        @Test
        @DisplayName("should store one PDF per ticked item with server-computed titles, in chooser order")
        void shouldAttachEachTickedItem_withServerTitles() throws Exception {
            givenEarlierAttachment();
            MsgAttachPDFController action = newAction();
            // Out of order, duplicated, and with a key the chooser never offers.
            form.setItem(new String[]{"prescriptions", "demographic", "prescriptions", "srcText"});

            assertThat(action.execute(request, response, form)).isEqualTo(PageSupport.SUCCESS);

            assertThat(renderedRoutes).containsExactly(
                    "/demographic/DemographicPdfLabel?demographic_no=" + PATIENT,
                    "/rx/ViewPrintDrugProfile2?demographic_no=" + PATIENT);
            String stored = stagedPdfs();
            assertThat(stored)
                    .doesNotContain("FAKE earlier attachment")
                    .contains("<TITLE>FAKE-Doe, Pat Information</TITLE>")
                    .containsPattern("(?i)<TITLE>Current prescriptions</TITLE>");
            assertThat(stored.split("<STATUS>OK</STATUS>", -1)).hasSize(3);
            rxResolverMock.verify(() -> RxSessionBeanResolver.ensure(request, PATIENT, PROVIDER));
        }

        @Test
        @DisplayName("should title stored PDFs in the first Accept-Language preference that has a bundle")
        void shouldUseNegotiatedLocale_forServerTitles() throws Exception {
            // German has no bundle; the second preference, French, must win over the server locale.
            request.addHeader("Accept-Language", "de-DE, fr;q=0.8");
            // Spelled out rather than left to the mock's parsing of the header.
            request.setPreferredLocales(List.of(Locale.GERMANY, Locale.FRENCH));
            MsgAttachPDFController action = newAction();
            form.setItem(new String[]{"prescriptions"});

            action.execute(request, response, form);

            assertThat(stagedPdfs()).contains("<TITLE>Ordonnances en cours</TITLE>");
        }

        @Test
        @DisplayName("should attach prescriptions without _demographic read, never looking the patient up")
        void shouldAttachPrescriptions_withoutDemographicRead() throws Exception {
            // DemographicManager.getDemographic enforces _demographic read; only the demographic
            // item's title needs the patient's name, so the other items must not depend on it.
            deny("_demographic", "r");
            MsgAttachPDFController action = newAction();
            form.setItem(new String[]{"prescriptions"});

            assertThat(action.execute(request, response, form)).isEqualTo(PageSupport.SUCCESS);

            assertThat(renderedRoutes).containsExactly("/rx/ViewPrintDrugProfile2?demographic_no=" + PATIENT);
            verify(demographicManager, never()).getDemographic(any(LoggedInInfo.class), anyString());
        }

        @Test
        @DisplayName("should answer 404 and attach nothing when the demographic item's patient does not exist")
        void shouldReturn404_whenDemographicItemPatientMissing() throws Exception {
            givenEarlierAttachment();
            when(demographicManager.getDemographic(loggedInInfo, String.valueOf(PATIENT))).thenReturn(null);
            MsgAttachPDFController action = newAction();
            form.setItem(new String[]{"demographic", "prescriptions"});

            assertThat(action.execute(request, response, form)).isEqualTo(PageSupport.NONE);

            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
            assertThat(renderedRoutes).isEmpty();
            assertThat(stagedPdfs()).contains("FAKE earlier attachment");
        }

        @Test
        @DisplayName("should number the stored PDFs 0, 1, ... and keep them off the login's message bean")
        void shouldAssignDistinctFileIds_whenAttachingSeveralItems() throws Exception {
            MsgAttachPDFController action = newAction();
            form.setItem(new String[]{"demographic", "encounter", "prescriptions"});

            action.execute(request, response, form);

            assertThat(stagedPdfs())
                    .contains("<FILE_ID>0</FILE_ID>", "<FILE_ID>1</FILE_ID>", "<FILE_ID>2</FILE_ID>");
            assertThat(bean.getPDFAttachment()).isNull();
            assertThat(bean.getAttachment()).isNull();
        }

        @Test
        @DisplayName("should refuse chart PDFs that together are larger than a message can hold, and keep what was attached before")
        void shouldReturn413AndKeepExistingAttachments_whenPdfsAreTooLargeForAMessage() throws Exception {
            givenEarlierAttachment();
            // Two PDFs that are each just over half of what a message holds.
            base64Pdf = "A".repeat(MessageTbl.PDF_ATTACHMENT_MAX_BYTES / 2 + 1);
            MsgAttachPDFController action = newAction();
            form.setItem(new String[]{"demographic", "prescriptions"});

            assertThat(action.execute(request, response, form)).isEqualTo("none");

            assertThat(response.getStatus()).isEqualTo(413);
            assertThat(response.getErrorMessage()).isEqualTo(MsgAttachPDFController.PDFS_TOO_LARGE);
            assertThat(stagedPdfs()).contains("FAKE earlier attachment").doesNotContain("AAAA");
        }

        /** How long the record of one attached PDF is besides the PDF's own text, found by attaching a one-character one. */
        private int recordFramingLength() throws Exception {
            base64Pdf = "A";
            MsgAttachPDFController probe = newAction();
            form.setItem(new String[]{"demographic"});
            assertThat(probe.execute(request, response, form)).isEqualTo("success");
            return stagedPdfs().length() - base64Pdf.length();
        }

        @Test
        @DisplayName("should judge chart PDFs by the text the send stores, with a backslash doubled, and keep what was attached before")
        void shouldReturn413_whenPdfsOnlyOverflowOnceQuoted() throws Exception {
            int framing = recordFramingLength();
            givenEarlierAttachment();
            // Not the base64 of a real PDF: a record of exactly the column's size as it is attached, with one backslash in
            // it, which is one byte over once the send doubles it.
            base64Pdf = "A".repeat(MessageTbl.PDF_ATTACHMENT_MAX_BYTES - framing - 1) + "\\";
            assertThat(framing + base64Pdf.length()).isEqualTo(MessageTbl.PDF_ATTACHMENT_MAX_BYTES);
            MsgAttachPDFController action = newAction();
            MsgAttachPDFForm actionForm = form;
            actionForm.setItem(new String[]{"demographic"});

            assertThat(action.execute(request, response, actionForm)).isEqualTo("none");

            assertThat(response.getStatus()).isEqualTo(413);
            assertThat(response.getErrorMessage()).isEqualTo(MsgAttachPDFController.PDFS_TOO_LARGE);
            assertThat(stagedPdfs()).contains("FAKE earlier attachment");
        }

        @Test
        @DisplayName("should attach chart PDFs that fill a message exactly once a backslash is doubled, and stage them whole")
        void shouldStageWhole_whenPdfsFillAMessageExactlyOnceQuoted() throws Exception {
            int framing = recordFramingLength();
            base64Pdf = "A".repeat(MessageTbl.PDF_ATTACHMENT_MAX_BYTES - framing - 2) + "\\";
            MsgAttachPDFController action = newAction();
            MsgAttachPDFForm actionForm = form;
            actionForm.setItem(new String[]{"demographic"});

            assertThat(action.execute(request, response, actionForm)).isEqualTo("success");

            assertThat(stagedPdfs()).contains(base64Pdf).hasSize(MessageTbl.PDF_ATTACHMENT_MAX_BYTES - 1);
        }

        @Test
        @DisplayName("should attach several PDFs of about 40 KB to one message, which its column now holds")
        void shouldStageAll_whenSeveralPdfsFitAMessage() throws Exception {
            base64Pdf = "A".repeat(55_000);
            MsgAttachPDFController action = newAction();
            form.setItem(new String[]{"demographic", "encounter", "prescriptions"});

            assertThat(action.execute(request, response, form)).isEqualTo("success");

            assertThat(stagedPdfs()).contains("<FILE_ID>0</FILE_ID>", "<FILE_ID>1</FILE_ID>", "<FILE_ID>2</FILE_ID>");
            assertThat(stagedPdfs().length()).isGreaterThan(3 * 55_000);
            assertThat(MsgMessageData.pdfAttachmentFits(stagedPdfs())).isTrue();
        }

        @Test
        @DisplayName("should attach one PDF of about 40 KB, which fits a message, and stage it whole")
        void shouldStageWhole_whenOnePdfFitsAMessage() throws Exception {
            base64Pdf = "A".repeat(55_000);
            MsgAttachPDFController action = newAction();
            form.setItem(new String[]{"demographic"});

            assertThat(action.execute(request, response, form)).isEqualTo("success");

            assertThat(stagedPdfs()).contains("A".repeat(55_000));
            assertThat(MessageTbl.pdfAttachmentFits(stagedPdfs())).isTrue();
        }

        @Test
        @DisplayName("should refuse an item whose module is restricted for this patient, before rendering")
        void shouldThrowSecurityException_whenItemRestrictedForPatient() {
            givenEarlierAttachment();
            denyForPatient("_rx");
            MsgAttachPDFController action = newAction();
            form.setItem(new String[]{"demographic", "prescriptions"});

            assertThatThrownBy(() -> action.execute(request, response, form)).isInstanceOf(SecurityException.class).hasMessageContaining("_rx");
            assertThat(renderedRoutes).isEmpty();
            assertThat(stagedPdfs()).contains("FAKE earlier attachment");
        }

        @Test
        @DisplayName("should keep the existing PDFs when building the replacement fails part-way")
        void shouldKeepExistingAttachments_whenReplacementFailsMidway() {
            givenEarlierAttachment();
            when(eChartDao.getLatestChart(PATIENT)).thenThrow(new IllegalStateException("FAKE lookup failure"));
            MsgAttachPDFController action = newAction();
            form.setItem(new String[]{"demographic", "encounter"});

            assertThatThrownBy(() -> action.execute(request, response, form)).isInstanceOf(IllegalStateException.class);
            assertThat(stagedPdfs()).contains("FAKE earlier attachment");
        }

        @Test
        @DisplayName("should keep a non-PDF attachment on the message when replacing the chart PDFs")
        void shouldKeepTransferredAttachment_whenAttachingChartPdfs() throws Exception {
            MsgAttachmentStaging.stageItems(request.getSession(), key, "<root><table name=\"FAKE\"/></root>");
            givenEarlierAttachment();
            MsgAttachPDFController action = newAction();
            form.setItem(new String[]{"demographic"});

            assertThat(action.execute(request, response, form)).isEqualTo(PageSupport.SUCCESS);

            MsgAttachmentStaging.Staged staged = MsgAttachmentStaging.peek(request.getSession(), key);
            assertThat(staged.itemAttachment()).isEqualTo("<root><table name=\"FAKE\"/></root>");
            assertThat(staged.pdfAttachment()).doesNotContain("FAKE earlier attachment").contains("Information");
        }

        @Test
        @DisplayName("should leave existing attachments untouched when one ticked item is refused")
        void shouldKeepExistingAttachments_whenItemPrivilegeDenied() {
            givenEarlierAttachment();
            deny("_eChart", "r");
            MsgAttachPDFController action = newAction();
            form.setItem(new String[]{"demographic", "encounter"});

            assertThatThrownBy(() -> action.execute(request, response, form)).isInstanceOf(SecurityException.class).hasMessageContaining("_eChart");
            assertThat(renderedRoutes).isEmpty();
            assertThat(stagedPdfs()).contains("FAKE earlier attachment");
        }

        @Test
        @DisplayName("should record a failed render as a BAD entry instead of dropping it silently")
        void shouldStoreBadEntry_whenRenderFails() throws Exception {
            renderFails = true;
            MsgAttachPDFController action = newAction();
            form.setItem(new String[]{"demographic"});

            assertThat(action.execute(request, response, form)).isEqualTo(PageSupport.SUCCESS);
            assertThat(stagedPdfs())
                    .contains("<STATUS>BAD</STATUS>")
                    .contains("(N/A)")
                    .contains("<CONTENT></CONTENT>");
        }

        @Test
        @DisplayName("should preserve existing attachments when a selected encounter is unavailable")
        void shouldRefuseEncounter_whenPatientHasNoChart() throws Exception {
            when(eChartDao.getLatestChart(anyInt())).thenReturn(null);
            givenEarlierAttachment();
            MsgAttachPDFController action = newAction();
            form.setItem(new String[]{"encounter"});

            assertThat(action.execute(request, response, form)).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
            assertThat(renderedRoutes).isEmpty();
            assertThat(stagedPdfs()).contains("FAKE earlier attachment");
        }

        @Test
        @DisplayName("should clear the chart attachments when Attach is pressed with nothing ticked")
        void shouldClearAttachments_whenNothingTicked() throws Exception {
            givenEarlierAttachment();
            MsgAttachPDFController action = newAction();

            assertThat(action.execute(request, response, form)).isEqualTo(PageSupport.SUCCESS);
            assertThat(stagedPdfs()).isNull();
            assertThat(MsgAttachmentStaging.peek(request.getSession(), key)).isNull();
            assertThat(renderedRoutes).isEmpty();
        }

        @org.junit.jupiter.params.ParameterizedTest
        @org.junit.jupiter.params.provider.NullAndEmptySource
        @org.junit.jupiter.params.provider.ValueSource(strings = {"not-a-key", "AAAAAAAAAAAAAAAAAAAAA!"})
        @DisplayName("should answer 400 when the chooser names no compose window")
        void shouldReturn400_whenComposeKeyMissingOrMalformed(String composeKey) throws Exception {
            MsgAttachPDFController action = newAction();
            form.setAttachmentKey(composeKey);
            form.setItem(new String[]{"demographic"});

            assertThat(action.execute(request, response, form)).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
            assertThat(renderedRoutes).isEmpty();
        }

        @Test
        @DisplayName("should stage the PDFs for the patient they were rendered for")
        void shouldRecordRenderedPatient_whenAttaching() throws Exception {
            MsgAttachPDFController action = newAction();
            form.setItem(new String[]{"demographic"});

            action.execute(request, response, form);

            assertThat(MsgAttachmentStaging.peek(request.getSession(), key).pdfDemographicNo()).isEqualTo(PATIENT);
        }

        @Test
        @DisplayName("should leave another compose window's attachments alone")
        void shouldKeepOtherWindowsAttachments_whenAttaching() throws Exception {
            // Window B was opened for another patient and has attached that patient's chart.
            String otherWindow = MsgAttachmentStaging.newKey();
            MsgAttachmentStaging.stagePdfs(request.getSession(), otherWindow, 5000, pdfRecord("FAKE other patient"));
            MsgAttachPDFController action = newAction();
            form.setItem(new String[]{"demographic"});

            action.execute(request, response, form);

            MsgAttachmentStaging.Staged other = MsgAttachmentStaging.peek(request.getSession(), otherWindow);
            assertThat(other.pdfDemographicNo()).isEqualTo(5000);
            assertThat(other.pdfAttachment()).contains("FAKE other patient").doesNotContain("Information");
            assertThat(stagedPdfs()).contains("Information").doesNotContain("FAKE other patient");
        }

        @Test
        @DisplayName("should log neither the patient nor the rendered content when an item fails")
        void shouldNotLogPhi_whenRenderFails() throws Exception {
            renderFails = true;
            try (LogCapture logs = LogCapture.forLogger(MsgAttachPDFController.class)) {
                MsgAttachPDFController action = newAction();
                form.setItem(new String[]{"demographic"});
                action.execute(request, response, form);

                assertThat(logs.messages())
                        .isNotEmpty()
                        .noneMatch(message -> message.contains(String.valueOf(PATIENT)))
                        .noneMatch(message -> message.contains("FAKE-Doe"));
            }
        }
    }

    /** #5856: the patient's current notes and CPP, printed by the modern chart's own print. */
    @Nested
    @DisplayName("current encounter")
    class CurrentEncounter {

        @Test
        @DisplayName("should preview the chart print's PDF for the named patient, with no route or HTML")
        void shouldStreamTheChartPrint_forACurrentEncounterPreview() throws Exception {
            MsgAttachPDFController action = newAction();
            form.setIsPreview(true);
            form.setPreviewItem("currentEncounter");

            assertThat(action.execute(request, response, form)).isEqualTo(PageSupport.NONE);

            assertThat(printedEncounters).containsExactly(PATIENT);
            assertThat(streamedPdfs).containsExactly(encounterPdf);
            assertThat(renderedRoutes).isEmpty();
            assertThat(convertedHtml).isEmpty();
            verify(eChartDao, never()).getLatestChart(anyInt());
        }

        @Test
        @DisplayName("should attach the chart print's PDF with its title, beside the other ticked items")
        void shouldAttachTheChartPrint_withItsTitle() throws Exception {
            MsgAttachPDFController action = newAction();
            form.setItem(new String[]{"prescriptions", "currentEncounter", "encounter"});

            assertThat(action.execute(request, response, form)).isEqualTo(PageSupport.SUCCESS);

            String stored = stagedPdfs();
            String printed = java.util.Base64.getEncoder().encodeToString(encounterPdf);
            // Chooser order: the current encounter, then the historical one, then prescriptions.
            assertThat(stored).containsSubsequence(
                    "<TITLE>All current chart notes and CPP</TITLE>", "<CONTENT>" + printed + "</CONTENT>",
                    "<TITLE>Historical encounter:", "<TITLE>Current ")
                    .containsPattern("(?i)<TITLE>Current prescriptions</TITLE>");
            assertThat(stored.split("<STATUS>OK</STATUS>", -1)).hasSize(4);
            assertThat(renderedRoutes).containsExactly(
                    "/encounter/ViewEcharthistoryprint?echartid=77&demographic_no=" + PATIENT,
                    "/rx/ViewPrintDrugProfile2?demographic_no=" + PATIENT);
        }

        @Test
        @DisplayName("should refuse without note read, as the chart print does, before printing anything")
        void shouldRefuse_withoutNoteRead() {
            deny("_casemgmt.notes", "r");
            MsgAttachPDFController action = newAction();
            form.setIsPreview(true);
            form.setPreviewItem("currentEncounter");

            assertThatThrownBy(() -> action.execute(request, response, form)).isInstanceOf(SecurityException.class)
                    .hasMessageContaining("_casemgmt.notes");
            assertThat(printedEncounters).isEmpty();
            assertThat(streamedPdfs).isEmpty();
        }

        @Test
        @DisplayName("should refuse a patient whose record is restricted, keeping the message's attachments")
        void shouldRefuse_whenThePatientsDemographicIsRestricted() {
            denyForPatient("_demographic");
            givenEarlierAttachment();
            MsgAttachPDFController action = newAction();
            form.setItem(new String[]{"currentEncounter"});

            assertThatThrownBy(() -> action.execute(request, response, form)).isInstanceOf(SecurityException.class)
                    .hasMessageContaining("_demographic");
            assertThat(printedEncounters).isEmpty();
            assertThat(stagedPdfs()).contains("FAKE earlier attachment");
        }

        @Test
        @DisplayName("should answer 409 and stage nothing for a chart the print cannot show in full")
        void shouldRefuseWith409_whenTheChartPrintCannotShowTheRecord() throws Exception {
            encounterFailure = new CdsLegacyProjectionException();
            givenEarlierAttachment();
            MsgAttachPDFController action = newAction();
            form.setItem(new String[]{"demographic", "currentEncounter"});

            assertThat(action.execute(request, response, form)).isEqualTo(PageSupport.NONE);

            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
            assertThat(stagedPdfs()).contains("FAKE earlier attachment").doesNotContain("Information");
        }

        @Test
        @DisplayName("should answer 500 to a preview, and record a BAD entry on attach, when the print fails")
        void shouldReportAFailedPrint_withoutItsContentOrThePatient() throws Exception {
            encounterFailure = new IllegalStateException("FAKE print failure for FAKE-Doe " + PATIENT);
            try (LogCapture logs = LogCapture.forLogger(MsgAttachPDFController.class)) {
                MsgAttachPDFController preview = newAction();
                MsgAttachPDFForm previewForm = form;
                previewForm.setIsPreview(true);
                previewForm.setPreviewItem("currentEncounter");
                assertThat(preview.execute(request, response, previewForm)).isEqualTo(PageSupport.NONE);
                assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
                assertThat(streamedPdfs).isEmpty();

                response = new MockHttpServletResponse();
                MsgAttachPDFController attach = newAction();
                MsgAttachPDFForm attachForm = form;
                attachForm.setItem(new String[]{"currentEncounter"});
                assertThat(attach.execute(request, response, attachForm)).isEqualTo(PageSupport.SUCCESS);
                assertThat(stagedPdfs()).contains("<STATUS>BAD</STATUS>").contains("<CONTENT></CONTENT>");

                assertThat(logs.messages())
                        .isNotEmpty()
                        .noneMatch(message -> message.contains(String.valueOf(PATIENT)))
                        .noneMatch(message -> message.contains("FAKE-Doe"));
            }
        }

        @Test
        @DisplayName("should record attached chart notes once, before staging, and a preview as a preview")
        void shouldRecordAttachedChartNotes_andAPreviewAsAPreview() throws Exception {
            MsgAttachPDFController preview = newAction();
            MsgAttachPDFForm previewForm = form;
            previewForm.setIsPreview(true);
            previewForm.setPreviewItem("currentEncounter");
            preview.execute(request, response, previewForm);
            assertThat(recordedPreviews).as("the preview is the full chart print").containsExactly(PATIENT);
            assertThat(recordedAttachments).isEmpty();

            MsgAttachPDFController attach = newAction();
            MsgAttachPDFForm attachForm = form;
            attachForm.setItem(new String[]{"demographic", "currentEncounter"});
            assertThat(attach.execute(request, response, attachForm)).isEqualTo(PageSupport.SUCCESS);
            assertThat(recordedAttachments).containsExactly(PATIENT);
            assertThat(stagedPdfs()).contains("<TITLE>All current chart notes and CPP</TITLE>");

            // Other items alone are not chart notes.
            recordedAttachments.clear();
            MsgAttachPDFController others = newAction();
            MsgAttachPDFForm othersForm = form;
            othersForm.setItem(new String[]{"demographic", "prescriptions"});
            others.execute(request, response, othersForm);
            assertThat(recordedAttachments).isEmpty();
        }

        @Test
        @DisplayName("should send no preview when it cannot be recorded, as the chart print sends nothing")
        void shouldSendNothing_whenThePreviewCannotBeRecorded() {
            recordFailure = new IllegalStateException("FAKE audit failure");
            MsgAttachPDFController preview = newAction();
            form.setIsPreview(true);
            form.setPreviewItem("currentEncounter");

            assertThatThrownBy(() -> preview.execute(request, response, form)).isInstanceOf(IllegalStateException.class);
            assertThat(printedEncounters).containsExactly(PATIENT);
            assertThat(streamedPdfs).isEmpty();
        }

        @Test
        @DisplayName("should stage nothing when the attachment cannot be recorded")
        void shouldStageNothing_whenTheAttachmentCannotBeRecorded() {
            recordFailure = new IllegalStateException("FAKE audit failure");
            givenEarlierAttachment();
            MsgAttachPDFController action = newAction();
            form.setItem(new String[]{"currentEncounter"});

            assertThatThrownBy(() -> action.execute(request, response, form)).isInstanceOf(IllegalStateException.class);
            assertThat(stagedPdfs()).contains("FAKE earlier attachment").doesNotContain("All current chart notes");
        }

        @Test
        @DisplayName("should answer 413, keep the earlier attachments and record nothing for a chart too large to send")
        void shouldReturn413AndKeepEarlierAttachments_whenTheChartPrintPassesItsCap() throws Exception {
            // One byte more than a whole message can carry once Base64-encoded.
            encounterPdf = new byte[chartNotesOnlyByteBudget() + 1];
            givenEarlierAttachment();
            MsgAttachPDFController action = newAction();
            form.setItem(new String[]{"demographic", "currentEncounter"});

            try (LogCapture logs = LogCapture.forLogger(MsgAttachPDFController.class)) {
                assertThat(action.execute(request, response, form)).isEqualTo(PageSupport.NONE);

                assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE);
                assertThat(response.getErrorMessage()).isEqualTo(MsgAttachPDFController.PDFS_TOO_LARGE);
                assertThat(stagedPdfs()).contains("FAKE earlier attachment").doesNotContain("All current chart notes");
                assertThat(recordedAttachments).as("nothing left the chart").isEmpty();
                assertThat(logs.messages()).isNotEmpty()
                        .noneMatch(message -> message.contains(String.valueOf(PATIENT)))
                        .noneMatch(message -> message.contains("FAKE-Doe"));
            }
        }

        @Test
        @DisplayName("should cap the chart print at what the message has left after the other ticked items")
        void shouldCapTheChartPrint_atWhatTheOtherItemsLeave() throws Exception {
            base64Pdf = "A".repeat(1_000_000);
            MsgAttachPDFController action = newAction();
            form.setItem(new String[]{"currentEncounter", "demographic", "prescriptions"});

            assertThat(action.execute(request, response, form)).isEqualTo(PageSupport.SUCCESS);

            // The stored order is still the chooser's (demographic, current encounter, prescriptions), although the
            // chart notes were printed last. Positions only: a failure must not print megabytes of records.
            String stored = stagedPdfs();
            long bytesWithoutChartPayload = MsgMessageData.pdfAttachmentStorageBytes(stored)
                    - Base64.getEncoder().encodeToString(encounterPdf).length();
            assertThat(printBudgets).containsExactly(
                    (MessageTbl.PDF_ATTACHMENT_MAX_BYTES - bytesWithoutChartPayload) / 4 * 3);
            int demographic = stored.indexOf("<TITLE>FAKE-Doe");
            int chartNotes = stored.indexOf("<TITLE>All current chart notes and CPP</TITLE>");
            int prescriptions = stored.toLowerCase(java.util.Locale.ROOT).indexOf("<title>current prescriptions</title>");
            assertThat(demographic).isNotNegative();
            assertThat(chartNotes).isGreaterThan(demographic);
            assertThat(prescriptions).isGreaterThan(chartNotes);
        }

        @Test
        @DisplayName("should refuse the chart print once the other ticked items fill the message")
        void shouldReturn413_whenTheOtherItemsLeaveTooLittleForTheChartPrint() throws Exception {
            base64Pdf = "A".repeat(MessageTbl.PDF_ATTACHMENT_MAX_BYTES / 2);
            givenEarlierAttachment();
            MsgAttachPDFController action = newAction();
            form.setItem(new String[]{"currentEncounter", "demographic", "prescriptions"});

            assertThat(action.execute(request, response, form)).isEqualTo(PageSupport.NONE);

            assertThat(printBudgets).containsExactly(0L);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE);
            assertThat(stagedPdfs()).contains("FAKE earlier attachment");
            assertThat(recordedAttachments).isEmpty();
        }

        @org.junit.jupiter.params.ParameterizedTest
        @org.junit.jupiter.params.provider.NullAndEmptySource
        void shouldReserveRecordSpace_whenAnotherSelectedPdfFailsToRender(String failedPdf) throws Exception {
            base64Pdf = failedPdf;
            MsgAttachPDFController action = newAction();
            form.setItem(new String[]{"demographic", "currentEncounter"});

            assertThat(action.execute(request, response, form)).isEqualTo(PageSupport.SUCCESS);

            String stored = stagedPdfs();
            assertThat(stored).contains("<STATUS>BAD</STATUS>", "<CONTENT></CONTENT>", "<STATUS>OK</STATUS>");
            long bytesWithoutChartPayload = MsgMessageData.pdfAttachmentStorageBytes(stored)
                    - Base64.getEncoder().encodeToString(encounterPdf).length();
            assertThat(printBudgets).containsExactly(
                    (MessageTbl.PDF_ATTACHMENT_MAX_BYTES - bytesWithoutChartPayload) / 4 * 3);
        }

        @Test
        @DisplayName("should preview and attach the largest chart PDF that fits its message record")
        void shouldPreviewAndAttach_theLargestChartPdfThatFits() throws Exception {
            int largestPdf = chartNotesOnlyByteBudget();
            encounterPdf = new byte[largestPdf];
            MsgAttachPDFController preview = newAction();
            MsgAttachPDFForm previewForm = form;
            previewForm.setIsPreview(true);
            previewForm.setPreviewItem("currentEncounter");

            assertThat(preview.execute(request, response, previewForm)).isEqualTo(PageSupport.NONE);

            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
            assertThat(streamedPdfs).hasSize(1);
            assertThat(streamedPdfs.getFirst()).hasSize(largestPdf);
            assertThat(recordedPreviews).containsExactly(PATIENT);

            MsgAttachPDFController attach = newAction();
            MsgAttachPDFForm attachForm = form;
            attachForm.setItem(new String[]{"currentEncounter"});

            assertThat(attach.execute(request, response, attachForm)).isEqualTo(PageSupport.SUCCESS);
            assertThat(printBudgets).containsExactly((long) largestPdf, (long) largestPdf);
            assertThat(recordedAttachments).containsExactly(PATIENT);
            assertThat(MsgMessageData.pdfAttachmentFits(stagedPdfs())).isTrue();
        }

        @Test
        @DisplayName("should answer 413 to preview and attach for a chart PDF one byte over the limit")
        void shouldReturn413_forAChartPdfOneByteOverTheLimit() throws Exception {
            encounterPdf = new byte[chartNotesOnlyByteBudget() + 1];
            MsgAttachPDFController action = newAction();
            MsgAttachPDFForm actionForm = form;
            actionForm.setIsPreview(true);
            actionForm.setPreviewItem("currentEncounter");

            assertThat(action.execute(request, response, actionForm)).isEqualTo(PageSupport.NONE);

            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE);
            assertThat(streamedPdfs).isEmpty();
            assertThat(recordedPreviews).isEmpty();

            response = new MockHttpServletResponse();
            MsgAttachPDFController attach = newAction();
            MsgAttachPDFForm attachForm = form;
            attachForm.setItem(new String[]{"currentEncounter"});
            assertThat(attach.execute(request, response, attachForm)).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE);
            assertThat(recordedAttachments).isEmpty();
            assertThat(stagedPdfs()).isNull();
        }

        private int chartNotesOnlyByteBudget() {
            MsgSessionBean record = new MsgSessionBean();
            record.setAppendPDFAttachment("A", "All current chart notes and CPP");
            int framingBytes = MsgMessageData.pdfAttachmentStorageBytes(record.getPDFAttachment()) - 1;
            return (MessageTbl.PDF_ATTACHMENT_MAX_BYTES - framingBytes) / 4 * 3;
        }

        @Test
        @DisplayName("should record nothing when the attachment is refused as too large")
        void shouldRecordNothing_whenTheAttachmentIsTooLarge() throws Exception {
            encounterPdf = new byte[MessageTbl.PDF_ATTACHMENT_MAX_BYTES];
            MsgAttachPDFController action = newAction();
            form.setItem(new String[]{"currentEncounter"});

            assertThat(action.execute(request, response, form)).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE);
            assertThat(recordedAttachments).isEmpty();
        }

        @Test
        @DisplayName("should refuse, not fail, when the chart print refuses the user")
        void shouldRefuse_whenTheChartPrintRefuses() {
            encounterFailure = new SecurityException("FAKE chart context refused");
            givenEarlierAttachment();
            MsgAttachPDFController preview = newAction();
            MsgAttachPDFForm previewForm = form;
            previewForm.setIsPreview(true);
            previewForm.setPreviewItem("currentEncounter");
            assertThatThrownBy(() -> preview.execute(request, response, previewForm)).isInstanceOf(SecurityException.class);
            assertThat(streamedPdfs).isEmpty();
            assertThat(recordedPreviews).as("nothing was printed, so nothing is recorded").isEmpty();

            MsgAttachPDFController attach = newAction();
            MsgAttachPDFForm attachForm = form;
            attachForm.setItem(new String[]{"currentEncounter"});
            assertThatThrownBy(() -> attach.execute(request, response, attachForm)).isInstanceOf(SecurityException.class);
            assertThat(stagedPdfs()).contains("FAKE earlier attachment");
            assertThat(recordedAttachments).isEmpty();
        }

        @Test
        @DisplayName("should answer a preview with 409 for a chart the print cannot show in full")
        void shouldRefusePreviewWith409_whenTheChartPrintCannotShowTheRecord() throws Exception {
            encounterFailure = new CdsLegacyProjectionException();
            MsgAttachPDFController action = newAction();
            form.setIsPreview(true);
            form.setPreviewItem("currentEncounter");

            assertThat(action.execute(request, response, form)).isEqualTo(PageSupport.NONE);

            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
            assertThat(streamedPdfs).isEmpty();
            assertThat(recordedPreviews).isEmpty();
        }

        @Test
        @DisplayName("should treat a print that wrote nothing as a failed print")
        void shouldTreatAnEmptyPrint_asAFailedPrint() throws Exception {
            for (byte[] nothing : new byte[][]{null, new byte[0]}) {
                encounterPdf = nothing;
                response = new MockHttpServletResponse();
                MsgAttachPDFController action = newAction();
                form.setIsPreview(true);
                form.setPreviewItem("currentEncounter");

                assertThat(action.execute(request, response, form)).isEqualTo(PageSupport.NONE);
                assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            }
            assertThat(streamedPdfs).isEmpty();
        }

        @Test
        @DisplayName("should stream a printed PDF as it is, with the PDF content type, by default")
        void shouldStreamThePrintedBytes_forTheDefaultConverter() throws Exception {
            MsgAttachPdfConfiguration.PdfConverter converter = new MsgAttachPdfConfiguration.PdfConverter() {
                @Override
                public void streamPdf(HttpServletRequest req, HttpServletResponse res, String html) {
                    throw new AssertionError("not for a printed PDF");
                }

                @Override
                public String toBase64Pdf(HttpServletRequest req, HttpServletResponse res, String html) {
                    throw new AssertionError("not for a printed PDF");
                }
            };

            converter.streamPdfBytes(response, encounterPdf);

            assertThat(response.getContentType()).startsWith("application/pdf");
            assertThat(response.getContentAsByteArray()).isEqualTo(encounterPdf);
        }

        @Test
        @DisplayName("should offer the current encounter only with read on chart, record and notes")
        void shouldRequireEveryChartPrintRead_forTheChooserRow() {
            assertThat(MsgPdfAttachmentResolver.canReadItem(securityInfoManager, loggedInInfo,
                    MsgPdfAttachmentResolver.Item.CURRENT_ENCOUNTER, PATIENT)).isTrue();

            denyForPatient("_casemgmt.notes");
            assertThat(MsgPdfAttachmentResolver.canReadItem(securityInfoManager, loggedInInfo,
                    MsgPdfAttachmentResolver.Item.CURRENT_ENCOUNTER, PATIENT)).isFalse();
            assertThat(MsgPdfAttachmentResolver.canReadItem(securityInfoManager, loggedInInfo,
                    MsgPdfAttachmentResolver.Item.ENCOUNTER, PATIENT)).as("the historical item needs chart read only")
                    .isTrue();
        }
    }

    @Test
    @DisplayName("should present the include as a GET of the route carrying only the route's parameters")
    void shouldPresentIncludeAsGetOfRoute_forItemRoutes() {
        request.addParameter("item", "demographic");
        request.addParameter("srcText", FORGED_MARKUP);
        request.addParameter("demographic_no", "999");

        HttpServletRequest view = new MsgAttachPdfConfiguration.IncludedViewRequest(request,
                "/encounter/ViewEcharthistoryprint?echartid=77&demographic_no=" + PATIENT);

        assertThat(view.getMethod()).isEqualTo("GET");
        assertThat(view.getParameterMap()).containsOnlyKeys("echartid", "demographic_no");
        assertThat(view.getParameter("demographic_no")).isEqualTo(String.valueOf(PATIENT));
        assertThat(view.getParameterValues("demographic_no")).containsExactly(String.valueOf(PATIENT));
        assertThat(view.getParameter("srcText")).isNull();
        assertThat(view.getParameterValues("item")).isNull();
        assertThat(java.util.Collections.list(view.getParameterNames())).containsExactly("echartid", "demographic_no");
        assertThat(view.getSession()).as("the session (and so the login) is the caller's").isSameAs(request.getSession());
    }

    @Test
    @DisplayName("should never expose a setter for client-supplied HTML")
    void shouldNotBindSrcText_forTypeContract() {
        assertThat(java.util.stream.Stream.of(MsgAttachPDFController.class, MsgAttachPDFForm.class)
                .flatMap(type -> java.util.Arrays.stream(type.getMethods())))
                .extracting(java.lang.reflect.Method::getName)
                .doesNotContain("setSrcText", "setAttachmentTitle", "setAttachmentCount")
                .contains("setItem", "setPreviewItem", "setDemographic_no", "setAttachmentKey");
    }

    @Nested
    @DisplayName("chooser item rule")
    class ChooserItemRule {

        @Test
        @DisplayName("should offer an item only with its module read both globally and for the patient")
        void shouldRequireGlobalAndPatientRead_forChooserItem() {
            allow("_eChart", "r");
            assertThat(MsgPdfAttachmentResolver.canReadItem(securityInfoManager, loggedInInfo,
                    MsgPdfAttachmentResolver.Item.ENCOUNTER, PATIENT)).isTrue();

            denyForPatient("_eChart");
            assertThat(MsgPdfAttachmentResolver.canReadItem(securityInfoManager, loggedInInfo,
                    MsgPdfAttachmentResolver.Item.ENCOUNTER, PATIENT)).isFalse();

            deny("_rx", "r");
            assertThat(MsgPdfAttachmentResolver.canReadItem(securityInfoManager, loggedInInfo,
                    MsgPdfAttachmentResolver.Item.PRESCRIPTIONS, PATIENT)).isFalse();
        }
    }
}
