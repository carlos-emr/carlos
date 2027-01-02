/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.olis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.ConsultDocsDao;
import io.github.carlos_emr.carlos.commn.dao.ConsultResponseDocDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDocsDao;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao;
import io.github.carlos_emr.carlos.commn.dao.LabRequestReportLinkDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementMapDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementsExtDao;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Hl7TextInfo;
import io.github.carlos_emr.carlos.commn.model.Hl7TextMessage;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.integration.olis.ingest.OlisPatientIdentity.Element;
import io.github.carlos_emr.carlos.integration.olis.ingest.OlisPatientResolver;
import io.github.carlos_emr.carlos.lab.LabRequestReportLink;
import io.github.carlos_emr.carlos.lab.ca.all.AcknowledgementData;
import io.github.carlos_emr.carlos.lab.ca.all.Hl7textResultsData;
import io.github.carlos_emr.carlos.lab.pageUtil.LabDisplayAjaxViewModelAssembler;
import io.github.carlos_emr.carlos.lab.pageUtil.LabDisplayViewModelAssembler;
import io.github.carlos_emr.carlos.lab.service.LabAssignmentReviewService;
import io.github.carlos_emr.carlos.lab.service.LabPdfPreviewSettings;
import io.github.carlos_emr.carlos.lab.service.LabPdfPreviewSettingsService;
import io.github.carlos_emr.carlos.managers.AppointmentManager;
import io.github.carlos_emr.carlos.managers.ProviderManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Base64;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;
import java.util.Set;
import org.apache.commons.lang3.StringUtils;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** What the lab page of the inbox says about a stored OLIS report. */
@Tag("integration")
@Tag("lab")
@Tag("olis")
@Isolated("Installs the beans of the rendered page for the whole JVM")
@DisplayName("OLIS report on the lab page")
class OlisLabDisplayJspIntegrationTest {

    private static final String PAGE = "/WEB-INF/jsp/lab/CA/ALL/labDisplay.jsp";
    private static final String PREVIEW = "/WEB-INF/jsp/lab/CA/ALL/labDisplayAjax.jsp";
    private static final int UNMATCHED = 71;
    private static final int MATCHED = 72;
    private static final String REPORT = String.join("\r",
            "MSH|^~\\&|OLIS|FAKE-LAB|CARLOS|CARLOS|20261219120000||ORU^R01^ORU_R01|FAKE-CTRL-1|P|2.5.1",
            "PID|1||9999999991^^^ON^JHN^AB||FAKE-LAST^FAKE-FIRST||19820515|F",
            "ORC|RE|FAKE-PLAC-1|FAKE-FILL-1|FAKE-PGN-1",
            "OBR|1|FAKE-PLAC-1|FAKE-FILL-1|TR10101-1^FAKE Chemistry^LN|||202612190900||||||||||||||||||F",
            "NTE|1|L|FAKE note of the laboratory",
            "OBX|1|NM|3142-7^FAKE Weight stated^LN|1|70|kg||N|||Z",
            "OBX|2|NM|14682-9^FAKE Creatinine^LN|1|88|umol/L|50-100|N|||F",
            "OBX|3|NM|2823-3^FAKE Potassium^LN|1|4.1|mmol/L|3.5-5.0|N|||F");

    private static final Set<Element> OPEN = EnumSet.of(Element.LAST_NAME, Element.BIRTH_DATE);

    @TempDir
    static Path directory;
    private static JspRenderServer server;
    private static LabDisplayViewModelAssembler viewerAssembler;
    private static LabDisplayAjaxViewModelAssembler previewAssembler;

    @BeforeAll
    static void startServer() throws Exception {
        Hl7TextMessage message = new Hl7TextMessage();
        message.setType("OLIS_HL7");
        message.setBase64EncodedeMessage(Base64.getEncoder().encodeToString(REPORT.getBytes(StandardCharsets.UTF_8)));
        Hl7TextMessageDao messages = mock(Hl7TextMessageDao.class);
        when(messages.find(any())).thenReturn(message);
        when(messages.find(anyInt())).thenReturn(message);
        PatientLabRouting chart = new PatientLabRouting();
        chart.setDemographicNo(1001);
        PatientLabRoutingDao patients = mock(PatientLabRoutingDao.class);
        when(patients.findByLabNoAndLabType(MATCHED, "HL7")).thenReturn(List.of(chart));
        Hl7TextInfoDao infos = mock(Hl7TextInfoDao.class);
        when(infos.findLabId(anyInt())).thenReturn(new Hl7TextInfo());
        LabPdfPreviewSettingsService previews = mock(LabPdfPreviewSettingsService.class);
        when(previews.load()).thenReturn(new LabPdfPreviewSettings(false, LabPdfPreviewSettings.DEFAULT_MAX_BYTES));
        OlisPatientResolver resolver = mock(OlisPatientResolver.class);
        when(resolver.openElements(any())).thenReturn(OPEN);
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.isAllowedAccessToPatientRecord(any(), anyInt())).thenReturn(true);
        UserPropertyDAO userProps = mock(UserPropertyDAO.class);
        PropertyDao props = mock(PropertyDao.class);
        MeasurementMapDao measurementMap = mock(MeasurementMapDao.class);
        TicklerManager ticklers = mock(TicklerManager.class);
        ProviderManager2 providerManager = mock(ProviderManager2.class);
        LabAssignmentReviewService assignmentReview = mock(LabAssignmentReviewService.class);
        AppointmentManager appointments = mock(AppointmentManager.class);
        viewerAssembler = new LabDisplayViewModelAssembler(
                security, patients, userProps, measurementMap, previews, messages, infos, ticklers,
                providerManager, props, assignmentReview, resolver, appointments);
        previewAssembler = new LabDisplayAjaxViewModelAssembler(
                userProps, patients, infos, ticklers, previews, appointments);
        server = JspRenderServer.builder(directory)
                .jsp(PAGE, PREVIEW)
                .isolateClass(Hl7textResultsData.class)
                .isolateClass(LabRequestReportLink.class)
                .isolateClass(AcknowledgementData.class)
                .grantRole("doctor", "x", security)
                .bean(Hl7TextMessageDao.class, messages)
                .bean(PatientLabRoutingDao.class, patients)
                .bean(LabPdfPreviewSettingsService.class, previews)
                .bean(OlisPatientResolver.class, resolver)
                .bean(Hl7TextInfoDao.class, infos)
                .bean(ProviderLabRoutingDao.class, mock(ProviderLabRoutingDao.class))
                .bean(MeasurementMapDao.class, measurementMap)
                .bean(MeasurementsExtDao.class, mock(MeasurementsExtDao.class))
                .bean(LabRequestReportLinkDao.class, mock(LabRequestReportLinkDao.class))
                .bean(ConsultDocsDao.class, mock(ConsultDocsDao.class))
                .bean(ConsultResponseDocDao.class, mock(ConsultResponseDocDao.class))
                .bean(EFormDocsDao.class, mock(EFormDocsDao.class))
                .bean(OscarLogDao.class, mock(OscarLogDao.class))
                .bean(UserPropertyDAO.class, userProps)
                .bean(PropertyDao.class, props)
                .bean(TicklerManager.class, ticklers)
                .bean(ProviderManager2.class, providerManager)
                .bean(LabAssignmentReviewService.class, assignmentReview)
                .bean(AppointmentManager.class, appointments)
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    private static Document open(int labNo) throws Exception {
        return open(PAGE, labNo, "en-CA");
    }

    private static Document open(String jsp, int labNo, String tag) throws Exception {
        LoggedInInfo user = mock(LoggedInInfo.class);
        when(user.getLoggedInProviderNo()).thenReturn("999998");
        Document page = server.request(jsp).header("Accept-Language", tag)
                .parameter("segmentID", Integer.toString(labNo)).parameter("providerNo", "999998")
                .render(request -> {
                    request.getSession().setAttribute("userrole", "doctor");
                    request.getSession().setAttribute("user", "999998");
                    request.getSession().setAttribute(new LoggedInInfo().LOGGED_IN_INFO_KEY, user);
                    String segId = Integer.toString(labNo);
                    if (PAGE.equals(jsp)) {
                        LabDisplayViewModelAssembler.DisplayRequest displayRequest =
                                new LabDisplayViewModelAssembler.DisplayRequest(
                                        segId, "999998", request.getParameter("searchProviderNo"),
                                        request.getParameter("remoteFacilityId"), request.getParameter("remoteLabKey"),
                                        request.getParameter("demographicId"), request.getParameter("all"),
                                        request.getParameter("multiID"), request.getParameter("showLatest"),
                                        request.getParameter("inWindow"));
                        request.setAttribute("page", viewerAssembler.assemble(
                                displayRequest, null, user, request, false, false));
                    } else if (PREVIEW.equals(jsp)) {
                        request.setAttribute("page", previewAssembler.assemble(
                                segId, "999998", request.getParameter("searchProviderNo"), user, request, false));
                    }
                }).assertOk().document();
        assertThat(page.text()).contains("FAKE-LAST", "FAKE Creatinine");
        return page;
    }

    @Test
    void shouldNameWhatDiffers_whenTheReportIsInNoChart() throws Exception {
        assertThat(open(UNMATCHED).select("[data-testid=olis-patient-open]").text())
                .contains("birth date, last name").doesNotContain("health number,", "sex");
    }

    @ParameterizedTest
    @CsvSource({PAGE + ", en-CA", PAGE + ", fr-CA", PAGE + ", es", PAGE + ", pl", PAGE + ", pt-BR", PREVIEW + ", en-CA"})
    void shouldKeepWhatTheRequisitionSaidApart_fromTheLaboratorysResults(String jsp, String tag) throws Exception {
        String orderInformation = ResourceBundle.getBundle("oscarResources", Locale.forLanguageTag(tag))
                .getString("oscarMDS.segmentDisplay.orderInformation");

        // The message itself follows at the end of the page.
        String page = StringUtils.substringBefore(open(jsp, MATCHED, tag).text(), "MSH|");

        String results = StringUtils.substringBetween(page, "FAKE Chemistry", "FAKE Chemistry - " + orderInformation);
        assertThat(results).contains("FAKE Creatinine", "FAKE Potassium", "FAKE note of the laboratory")
                .doesNotContain("FAKE Weight stated");
        assertThat(StringUtils.substringAfter(page, "FAKE Chemistry - " + orderInformation)).contains("FAKE Weight stated")
                .doesNotContain("FAKE Creatinine", "FAKE Potassium", "FAKE note of the laboratory");
    }

    @Test
    void shouldNotSpeakOfADifference_whenTheReportIsInAChart() throws Exception {
        assertThat(open(MATCHED).select("[data-testid=olis-patient-open]")).isEmpty();
    }
}
