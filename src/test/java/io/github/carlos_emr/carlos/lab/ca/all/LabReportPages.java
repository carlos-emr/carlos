/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.lab.ca.all;

import io.github.carlos_emr.carlos.commn.dao.ConsultDocsDao;
import io.github.carlos_emr.carlos.commn.dao.ConsultResponseDocDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDocsDao;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao;
import io.github.carlos_emr.carlos.commn.dao.LabPatientPhysicianInfoDao;
import io.github.carlos_emr.carlos.commn.dao.LabReportInformationDao;
import io.github.carlos_emr.carlos.commn.dao.LabRequestReportLinkDao;
import io.github.carlos_emr.carlos.commn.dao.LabTestResultsDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementMapDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementsExtDao;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Hl7TextInfo;
import io.github.carlos_emr.carlos.commn.model.Hl7TextMessage;
import io.github.carlos_emr.carlos.commn.model.LabPatientPhysicianInfo;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.commn.model.ProviderLabRoutingModel;
import io.github.carlos_emr.carlos.integration.olis.ingest.OlisPatientResolver;
import io.github.carlos_emr.carlos.lab.LabRequestReportLink;
import io.github.carlos_emr.carlos.lab.pageUtil.CmlLabDisplayViewModelAssembler;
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
import java.util.ArrayList;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import org.jsoup.nodes.Document;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Renders a stored HL7 lab report as clinicians see it: in the full viewer (labDisplay.jsp) and in the
 * preview of the classic inbox (labDisplayAjax.jsp). Also renders CML reports. The parsers are real and the DAOs are mocks.
 */
public final class LabReportPages implements AutoCloseable {
    /** The signed-in clinician. */
    public static final String PROVIDER = "999998";
    private static final String VIEWER = "/WEB-INF/jsp/lab/CA/ALL/labDisplay.jsp";
    private static final String PREVIEW = "/WEB-INF/jsp/lab/CA/ALL/labDisplayAjax.jsp";
    private static final String CML = "/WEB-INF/jsp/lab/CA/ON/CMLDisplay.jsp";

    private final LabPatientPhysicianInfoDao cmlReports = mock(LabPatientPhysicianInfoDao.class);
    private final LabRequestReportLinkDao links = mock(LabRequestReportLinkDao.class);
    private final Hl7TextMessageDao messages = mock(Hl7TextMessageDao.class);
    private final Hl7TextInfoDao infos = mock(Hl7TextInfoDao.class);
    private final ProviderLabRoutingDao routings = mock(ProviderLabRoutingDao.class);
    private final PatientLabRoutingDao patients = mock(PatientLabRoutingDao.class);
    private final TicklerManager ticklers = mock(TicklerManager.class);
    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final LabDisplayViewModelAssembler viewerAssembler;
    private final LabDisplayAjaxViewModelAssembler previewAssembler;
    private final CmlLabDisplayViewModelAssembler cmlAssembler;
    private final JspRenderServer server;
    private int lastLab = 700;

    private LabReportPages(Path directory) throws Exception {
        when(security.hasPrivilege(any(), any(), any(), (String) any())).thenReturn(true);
        LabPdfPreviewSettingsService previews = mock(LabPdfPreviewSettingsService.class);
        when(previews.load()).thenReturn(LabPdfPreviewSettings.DEFAULTS);
        UserPropertyDAO userProps = mock(UserPropertyDAO.class);
        PropertyDao props = mock(PropertyDao.class);
        MeasurementMapDao measurementMap = mock(MeasurementMapDao.class);
        ProviderManager2 providerManager = mock(ProviderManager2.class);
        LabAssignmentReviewService assignmentReview = mock(LabAssignmentReviewService.class);
        OlisPatientResolver olisPatient = mock(OlisPatientResolver.class);
        AppointmentManager appointments = mock(AppointmentManager.class);
        viewerAssembler = new LabDisplayViewModelAssembler(
                security, patients, userProps, measurementMap, previews, messages, infos, ticklers,
                providerManager, props, assignmentReview, olisPatient, appointments);
        previewAssembler = new LabDisplayAjaxViewModelAssembler(
                userProps, patients, infos, ticklers, previews, appointments);
        cmlAssembler = new CmlLabDisplayViewModelAssembler(patients, appointments);
        server = JspRenderServer.builder(directory).jsp(VIEWER, PREVIEW, CML)
                .grantRole("doctor", "x", security)
                // These keep their DAOs in static fields, which must be this fixture's.
                .isolateClass(Hl7textResultsData.class).isolateClass(LabRequestReportLink.class)
                .bean(Hl7TextMessageDao.class, messages)
                .bean(Hl7TextInfoDao.class, infos)
                .bean(OlisPatientResolver.class, olisPatient)
                .bean(ProviderLabRoutingDao.class, routings)
                .bean(PatientLabRoutingDao.class, patients)
                .bean(AppointmentManager.class, appointments)
                .bean(UserPropertyDAO.class, userProps)
                .bean(PropertyDao.class, props)
                .bean(MeasurementMapDao.class, measurementMap)
                .bean(MeasurementsExtDao.class, mock(MeasurementsExtDao.class))
                .bean(LabRequestReportLinkDao.class, links)
                .bean(LabPatientPhysicianInfoDao.class, cmlReports)
                .bean(LabReportInformationDao.class, mock(LabReportInformationDao.class))
                .bean(LabTestResultsDao.class, mock(LabTestResultsDao.class))
                .bean(ConsultDocsDao.class, mock(ConsultDocsDao.class))
                .bean(ConsultResponseDocDao.class, mock(ConsultResponseDocDao.class))
                .bean(EFormDocsDao.class, mock(EFormDocsDao.class))
                .bean(OscarLogDao.class, mock(OscarLogDao.class))
                .bean(TicklerManager.class, ticklers)
                .bean(ProviderManager2.class, providerManager)
                .bean(LabAssignmentReviewService.class, assignmentReview)
                .bean(LabPdfPreviewSettingsService.class, previews)
                .start();
    }

    public static LabReportPages start(Path directory) throws Exception {
        return new LabReportPages(directory);
    }

    /**
     * A report in which only the potassium has a test name: ZQ7 is a high result with a code alone, 77.7 has
     * not even a code, and the row ZQ8 says nothing.
     */
    public static String unnamedResults(String type) {
        String chemistry = switch (type) {
            case "MDS" -> "FAKE-1-K";
            case "ExcellerisON" -> "";
            default -> "CHEM^Chemistry";
        };
        String hl7 = "MSH|^~\\&|" + type + "|FAKELAB|CARLOS|CLINIC|20261001101500||ORU^R01|FAKE4|P|2.3\r"
                + "PID|1||9999999999|FAKE-ACC-4|FAKE^PATIENT^||19800102|F\r"
                + "OBR|1|PL|FAKE-ACC-4|CHEM^Chemistry^L^CHEM|R|20261001100000|20261001100000|||||||20261001100000"
                + "||99999^FAKE-ORDERING^DOC||||||20261001110000||CHEM|F\r"
                + "OBX|1|NM|K^Potassium^Potassium|" + chemistry + "|4.1|mmol/L|3.5-5.0|N|||F|||20261001110000\r"
                + "OBX|2|NM|" + ("BIOTEST".equals(type) ? "^ZQ7|" : "ZQ7|") + chemistry + "|88.8|U/L|0-20|H|||F|||20261001110000\r"
                + "OBX|3|NM||" + chemistry + "|77.7|U/L|0-99||||F|||20261001110000\r"
                + "OBX|4|NM|ZQ8|" + chemistry + "|||||||F|||20261001110000\r";
        return switch (type) {
            // MDS files end their lines with a line feed and name the section in lines of their own.
            case "MDS" -> (hl7 + "ZRG|1.1|4000|||FAKE CHEMISTRY|1|\rZMN||FAKE||FAKE|mmol/L||0-20|K||4000\r")
                    .replace('\r', '\n');
            case "ExcellerisON" -> hl7.replace("|P|2.3\r", "|P|2.3.1\r");
            // OBR-24 separates a report with single results from a narrative one.
            case "MEDITECH", "IHAPOI" -> hl7.replace("||CHEM|F\r", "||LAB|F\r");
            default -> hl7;
        };
    }

    /** A report of two orders with one result each: a potassium, and a high FAKE Troponin that has a name but no code. */
    public static String singleResultWithoutCode(String type) {
        String hl7 = unnamedResults(type);
        String end = "MDS".equals(type) ? "\n" : "\r";
        String potassium = hl7.substring(0, hl7.indexOf("OBX|2|"));
        String order = potassium.substring(potassium.indexOf("OBR|"));
        String section = order.substring(order.indexOf("Potassium|") + 10, order.indexOf("|4.1"));
        return potassium + order.substring(0, order.indexOf("OBX|")).replace("OBR|1|", "OBR|2|")
                .replace("CHEM^Chemistry^L^CHEM", "CARD^Cardiology^L^CARD")
                + "OBX|1|NM|^FAKE Troponin|" + section + "|99.9|ng/L|0-14|HH|||F|||20261001110000" + end
                + (hl7.contains("ZRG|") ? hl7.substring(hl7.indexOf("ZRG|")) : "");
    }

    /** A report with one named result, the potassium, and rows without a name that the parser hides on purpose. */
    public static String hiddenRows(String type) {
        return switch (type) {
            case "GDML" -> "MSH|^~\\&|GDML|FAKELAB|HTTPCLIENT|carlos|20261001101500||ORU^R01|FAKE5|P|2.3|||ER|AL\r"
                    + "PID||9999999999|FAKE-ACC-5||FAKE^PATIENT||19800102|F\r"
                    + "OBR|1|PL|FAKE-ACC-5|CHEM^Chemistry^L^CHEM|R|20261001100000|20261001100000|||||||20261001100000"
                    + "||99999^FAKE-ORDERING^DOC||||||20261001110000||CHEM|F\r"
                    + "OBX|1|NM|K^Potassium^Potassium serum||4.1|mmol/L|3.5-5.0|N|||F|||20261001110000\r"
                    + "OBX|2|FT|ZQC||FAKE sample haemolysed||||||F|||20261001110000\r";
            case "ALPHA" -> "MSH|^~\\&|ALPHA|FAC|CARLOS|CLINIC|20261015080000||ORU^R01|FAKE5|P|2.2\r"
                    + "PID|1||FAKE-CLI-5||FAKE-DOE^FAKE-JANE||19850102|F\r"
                    + "OBR|1|PL1|ACC-5|100^CHEMISTRY||20261015070000|20261015073000||||||||||||||||||F\r"
                    + "OBX|1|ST|ZQF-K||4.1|mmol/L|^3.5-5.0|N|||F\r"
                    + "OBX|2|FT|ZQF^Potassium^Potassium^^^FORM||4.1||||||F\r"
                    + "OBX|3|CE|ZQE||4.1|||N|||F\r";
            case "MEDITECH" -> "MSH|^~\\&|LAB|FAKELAB|CARLOS|CLINIC|20261001101500||ORU^R01|FAKE5|P|2.3\r"
                    + "PID|1||9999999999|FAKE-ACC-5|FAKE^PATIENT^||19800102|F\r"
                    + "OBR|1|PL|FAKE-ACC-5|CHEM^Chemistry^L^CHEM|R|20261001100000|20261001100000|||||||20261001100000"
                    + "||99999^FAKE-ORDERING^DOC||||||20261001110000||LAB|F\r"
                    + "OBX|1|NM|K^Potassium^Potassium||4.1|mmol/L|3.5-5.0|N|||F|||20261001110000\r"
                    + "OBX|2|TX|||FAKE sample haemolysed||||||F|||20261001110000\r";
            default -> throw new IllegalArgumentException(type);
        };
    }

    /** Stores a report as its upload does and returns its number. */
    public int store(String type, String hl7) {
        int lab = ++lastLab;
        Hl7TextMessage message = new Hl7TextMessage();
        message.setType(type);
        message.setBase64EncodedeMessage(Base64.getEncoder().encodeToString(hl7.getBytes(StandardCharsets.UTF_8)));
        when(messages.find(lab)).thenReturn(message);
        Hl7TextInfo info = new Hl7TextInfo();
        info.setLabNumber(lab);
        when(infos.findLabId(lab)).thenReturn(info);
        return lab;
    }

    /** Only the full server-resolved history for this patient has these follow-ups. */
    void linkVersions(int earlier, int current, List<Tickler> followUps) {
        int patient = 7375;
        when(security.isAllowedAccessToPatientRecord(any(), eq(patient))).thenReturn(true);
        for (int lab : List.of(earlier, current)) {
            PatientLabRouting route = new PatientLabRouting();
            route.setLabType("HL7");
            route.setLabNo(lab);
            route.setDemographicNo(patient);
            when(patients.findByLabNoAndLabType(lab, "HL7")).thenReturn(List.of(route));
            infos.findLabId(lab).setObrDate("2026-03-10 08:00:00");
        }
        when(patients.findDemographicNosByLabTypeAndLabNos("HL7", java.util.Set.of(earlier, current)))
                .thenReturn(java.util.Map.of(earlier, java.util.Set.of(patient), current, java.util.Set.of(patient)));
        Hl7TextInfo selected = infos.findLabId(current);
        Hl7TextInfo previous = infos.findLabId(earlier);
        when(infos.findByLabIdViaMagic(current)).thenReturn(List.of(
                new Object[]{previous, selected}, new Object[]{selected, selected}));
        when(ticklers.getTicklersForLabDisplay(any(), eq(current), eq(earlier + "," + current), eq(patient)))
                .thenReturn(followUps);
    }

    /** Puts a report on the list of a provider, with that provider's comment. */
    public void route(int lab, String providerNo, String practitionerNo, String comment) {
        Provider provider = new Provider();
        provider.setProviderNo(providerNo);
        provider.setPractitionerNo(practitionerNo);
        provider.setFirstName("FAKE");
        provider.setLastName("Doctor" + providerNo);
        ProviderLabRoutingModel routing = new ProviderLabRoutingModel();
        routing.setStatus("N");
        routing.setComment(comment);
        routing.setTimestamp(new Date());
        List<Object[]> rows = new ArrayList<>(routings.getProviderLabRoutings(lab, "HL7"));
        rows.add(new Object[] {provider, routing});
        when(routings.getProviderLabRoutings(lab, "HL7")).thenReturn(rows);
    }

    void requisitions(String table, int lab, Integer... requestIds) {
        var rows = new ArrayList<io.github.carlos_emr.carlos.commn.model.LabRequestReportLink>();
        for (Integer requestId : requestIds) {
            var row = new io.github.carlos_emr.carlos.commn.model.LabRequestReportLink();
            row.setId(41 + rows.size());
            row.setReportTable(table);
            row.setReportId(lab);
            row.setRequestId(requestId);
            rows.add(row);
        }
        when(links.findByReportTableAndReportId(table, lab)).thenReturn(rows);
    }

    Document cml(int lab) throws Exception {
        var report = new LabPatientPhysicianInfo();
        report.setPatientHin("X");
        report.setLabStatus("U");
        report.setAccessionNum("FAKE-CML");
        // CMLLabTest passes an Integer, selecting find(Object) instead of find(int).
        when(cmlReports.find(Integer.valueOf(lab))).thenReturn(report);
        return open(CML, lab, PROVIDER);
    }

    public Document viewer(int lab) throws Exception {
        return open(VIEWER, lab, PROVIDER);
    }

    public Document preview(int lab) throws Exception {
        return open(PREVIEW, lab, PROVIDER);
    }

    /** Opens the preview for the list of another provider. */
    public Document preview(int lab, String providerNo) throws Exception {
        return open(PREVIEW, lab, providerNo);
    }

    private Document open(String page, int lab, String providerNo) throws Exception {
        return open(page, lab, providerNo, null);
    }

    Document comparison(int lab, String versions) throws Exception {
        return open(VIEWER, lab, PROVIDER, versions);
    }

    private Document open(String page, int lab, String providerNo, String versions) throws Exception {
        var report = server.request(page).parameter("segmentID", Integer.toString(lab)).parameter("providerNo", providerNo);
        if (versions != null) report.parameter("all", "true").parameter("multiID", versions);
        return report
                .render(request -> {
                    request.getSession().setAttribute("userrole", "doctor");
                    request.getSession().setAttribute("user", PROVIDER);
                    LoggedInInfo info = new LoggedInInfo();
                    Provider clinician = new Provider();
                    clinician.setProviderNo(PROVIDER);
                    info.setLoggedInProvider(clinician);
                    LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), info);
                    String segId = Integer.toString(lab);
                    if (VIEWER.equals(page)) {
                        var req = new LabDisplayViewModelAssembler.DisplayRequest(
                                segId, providerNo, request.getParameter("searchProviderNo"),
                                request.getParameter("remoteFacilityId"), request.getParameter("remoteLabKey"),
                                request.getParameter("demographicId"), versions != null ? "true" : null,
                                versions, request.getParameter("showLatest"), request.getParameter("inWindow"));
                        request.setAttribute("page", viewerAssembler.assemble(req, null, info, request, false, false));
                    } else if (PREVIEW.equals(page)) {
                        request.setAttribute("page", previewAssembler.assemble(
                                segId, providerNo, request.getParameter("searchProviderNo"), info, request, false));
                    } else if (CML.equals(page)) {
                        request.setAttribute("page", cmlAssembler.assemble(
                                segId, providerNo, request.getParameter("searchProviderNo"), info,
                                request.getRemoteAddr(), request.getContextPath()));
                    }
                }).assertOk().document();
    }

    @Override
    public void close() throws Exception {
        server.close();
    }

    /** Epsilon reports all three discrete test names under one shared section code. */
    public static String epsilonFlaps() {
        String hl7 = unnamedResults("EPSILON");
        return hl7.substring(0, hl7.indexOf("OBX|"))
                + "OBX|1|FT|FOBT^FOB3||Negative||||||F\r"
                + "OBX|2|FT|FOBT^FOB2||Positive|units|Negative|A|||F\r"
                + "OBX|3|FT|FOBT^FOB1||Negative||||||F\r"
                + "OBX|4|FT|FOBT^COMMENT||FAKE follow up||||||F\r";
    }
}
