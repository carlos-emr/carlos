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
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderLabRoutingModel;
import io.github.carlos_emr.carlos.lab.LabRequestReportLink;
import io.github.carlos_emr.carlos.lab.service.LabAssignmentReviewService;
import io.github.carlos_emr.carlos.lab.service.LabPdfPreviewSettings;
import io.github.carlos_emr.carlos.lab.service.LabPdfPreviewSettingsService;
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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Renders a stored HL7 lab report as clinicians see it: in the full viewer (labDisplay.jsp) and in the
 * preview of the classic inbox (labDisplayAjax.jsp). The parsers are the real ones; the DAOs are mocks.
 */
public final class LabReportPages implements AutoCloseable {
    /** The signed-in clinician. */
    public static final String PROVIDER = "999998";
    private static final String VIEWER = "/WEB-INF/jsp/lab/CA/ALL/labDisplay.jsp";
    private static final String PREVIEW = "/WEB-INF/jsp/lab/CA/ALL/labDisplayAjax.jsp";

    private final Hl7TextMessageDao messages = mock(Hl7TextMessageDao.class);
    private final Hl7TextInfoDao infos = mock(Hl7TextInfoDao.class);
    private final ProviderLabRoutingDao routings = mock(ProviderLabRoutingDao.class);
    private final JspRenderServer server;
    private int lastLab = 700;

    private LabReportPages(Path directory) throws Exception {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), any(), any(), (String) any())).thenReturn(true);
        LabPdfPreviewSettingsService previews = mock(LabPdfPreviewSettingsService.class);
        when(previews.load()).thenReturn(LabPdfPreviewSettings.DEFAULTS);
        server = JspRenderServer.builder(directory).jsp(VIEWER, PREVIEW)
                .grantRole("doctor", "x", security)
                // These keep their DAOs in static fields, which must be this fixture's.
                .isolateClass(Hl7textResultsData.class).isolateClass(LabRequestReportLink.class)
                .bean(Hl7TextMessageDao.class, messages)
                .bean(Hl7TextInfoDao.class, infos)
                .bean(ProviderLabRoutingDao.class, routings)
                .bean(PatientLabRoutingDao.class, mock(PatientLabRoutingDao.class))
                .bean(UserPropertyDAO.class, mock(UserPropertyDAO.class))
                .bean(PropertyDao.class, mock(PropertyDao.class))
                .bean(MeasurementMapDao.class, mock(MeasurementMapDao.class))
                .bean(MeasurementsExtDao.class, mock(MeasurementsExtDao.class))
                .bean(LabRequestReportLinkDao.class, mock(LabRequestReportLinkDao.class))
                .bean(ConsultDocsDao.class, mock(ConsultDocsDao.class))
                .bean(ConsultResponseDocDao.class, mock(ConsultResponseDocDao.class))
                .bean(EFormDocsDao.class, mock(EFormDocsDao.class))
                .bean(OscarLogDao.class, mock(OscarLogDao.class))
                .bean(TicklerManager.class, mock(TicklerManager.class))
                .bean(ProviderManager2.class, mock(ProviderManager2.class))
                .bean(LabAssignmentReviewService.class, mock(LabAssignmentReviewService.class))
                .bean(LabPdfPreviewSettingsService.class, previews)
                .start();
    }

    public static LabReportPages start(Path directory) throws Exception {
        return new LabReportPages(directory);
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
        return server.request(page).parameter("segmentID", Integer.toString(lab)).parameter("providerNo", providerNo)
                .render(request -> {
                    request.getSession().setAttribute("userrole", "doctor");
                    request.getSession().setAttribute("user", PROVIDER);
                    LoggedInInfo info = new LoggedInInfo();
                    Provider clinician = new Provider();
                    clinician.setProviderNo(PROVIDER);
                    info.setLoggedInProvider(clinician);
                    LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), info);
                }).assertOk().document();
    }

    @Override
    public void close() throws Exception {
        server.close();
    }
}
