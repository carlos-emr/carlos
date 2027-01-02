/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.AllergyDao;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestDao;
import io.github.carlos_emr.carlos.commn.dao.ConsultationServiceDao;
import io.github.carlos_emr.carlos.commn.dao.ContactSpecialtyDao;
import io.github.carlos_emr.carlos.commn.dao.FaxConfigDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.FaxJob;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.fax.core.FaxRecipient;
import io.github.carlos_emr.carlos.managers.ConsultationSignatureService;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.LookupListManager;
import io.github.carlos_emr.carlos.managers.RxManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Renders the fax label of the consultation form, taken from {@code ConsultationFormRequest.jsp} as
 * it stands and populated by {@link CarlosConsultationFormRequestViewModelAssembler}.
 */
@Tag("integration")
@Tag("consultation")
class ConsultationSpecialistFaxStatusJspIntegrationTest {
    private static final Path FORM = Path.of(
            "src/main/webapp/WEB-INF/jsp/encounter/oscarConsultationRequest/ConsultationFormRequest.jsp");
    private static final String PAGE = "/WEB-INF/jsp/test/specialistFaxStatus.jsp";
    private static final int PATIENT = 42;
    private static final String SIGNED_IN = "999998";
    private static final Pattern FAX_LABEL = Pattern.compile(
            "<td class=\"consult-form-label\">\\s*<fmt:message key=\"encounter\\.oscarConsultationRequest"
                    + "\\.ConsultationFormRequest\\.formFax\"/>\\s*<c:if.*?</td>", Pattern.DOTALL);

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        Matcher cell = FAX_LABEL.matcher(Files.readString(FORM));
        assertThat(cell.find()).as("the specialist's fax label on the consultation form").isTrue();
        server = JspRenderServer.builder(directory)
                .file(PAGE, """
                        <%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
                        <%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
                        <%@ taglib uri="jakarta.tags.core" prefix="c" %>
                        <%@ taglib uri="carlos" prefix="carlos" %>
                        <fmt:setBundle basename="oscarResources"/>
                        <table><tr>""" + cell.group() + "</tr></table>")
                .jsp(PAGE)
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    private static CarlosConsultationFormRequestViewModelAssembler assemblerFor(FaxRecipient specialistFax) {
        ConsultationEditSnapshotLoader snapshots = mock(ConsultationEditSnapshotLoader.class);
        EctConsultationFormRequestUtil details = mock(EctConsultationFormRequestUtil.class);
        when(details.getSpecialistFaxLog()).thenReturn(specialistFax);
        EctConsultationFormRequest2Form form = new EctConsultationFormRequest2Form();
        form.setFollowUpDate("");
        when(snapshots.load(any(), eq("9"), eq(Integer.toString(PATIENT)), any(), any()))
                .thenReturn(new ConsultationEditSnapshotLoader.Snapshot(PATIENT, details, form,
                        List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), "",
                        Map.of(), Map.of()));
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), anyString(), anyString(), nullable(String.class))).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(), anyInt())).thenReturn(true);
        ClinicDAO clinics = mock(ClinicDAO.class);
        when(clinics.getClinic()).thenReturn(new Clinic());
        ProviderDao providers = mock(ProviderDao.class);
        when(providers.getActiveProviders()).thenReturn(List.of());
        DemographicManager demographics = mock(DemographicManager.class);
        Demographic patient = new Demographic();
        patient.setDemographicNo(PATIENT);
        when(demographics.getDemographic(any(LoggedInInfo.class), eq(PATIENT))).thenReturn(patient);
        return new CarlosConsultationFormRequestViewModelAssembler(
                snapshots,
                mock(ConsultationRequestDao.class),
                security,
                demographics,
                mock(SiteDao.class),
                providers,
                mock(UserPropertyDAO.class),
                clinics,
                mock(ConsultationServiceDao.class),
                mock(ContactSpecialtyDao.class),
                mock(CarlosConsultationHealthCareTeamLinker.class),
                mock(ProgramDao.class),
                mock(LookupListManager.class),
                mock(FaxConfigDao.class),
                mock(ConsultationSignatureService.class),
                mock(CaseManagementManager.class),
                mock(AllergyDao.class),
                mock(RxManager.class));
    }

    private static String label(FaxRecipient specialistFax) throws Exception {
        CarlosConsultationFormRequestViewModelAssembler assembler = assemblerFor(specialistFax);
        Provider provider = new Provider();
        provider.setProviderNo(SIGNED_IN);
        LoggedInInfo user = new LoggedInInfo();
        user.setLoggedInProvider(provider);
        return server.request(PAGE)
                .parameter("de", Integer.toString(PATIENT))
                .parameter("requestId", "9")
                .render(request -> {
                    request.getSession().setAttribute("user", SIGNED_IN);
                    request.setAttribute("page", assembler.assemble(request, user, "9"));
                })
                .assertOk().document().selectFirst("td").text();
    }

    @Test
    void shouldShowTheDateBesideTheStatus_forTheSpecialistsFax() throws Exception {
        FaxRecipient fax = new FaxRecipient();
        fax.setStatus(FaxJob.STATUS.ERROR);
        fax.setSent(Timestamp.valueOf("2026-12-23 14:05:59"));

        assertThat(label(fax)).endsWith("Status: ERROR 2026-12-23 14:05");
    }

    @Test
    void shouldShowTheStatusAlone_whenTheFaxHasNoDate() throws Exception {
        FaxRecipient fax = new FaxRecipient();
        fax.setStatus(FaxJob.STATUS.COMPLETE);

        assertThat(label(fax)).endsWith("Status: COMPLETE");
    }

    @Test
    void shouldShowNoStatus_whenTheReferralWasNeverFaxedToTheSpecialist() throws Exception {
        assertThat(label(null)).doesNotContain("Status");
    }
}
