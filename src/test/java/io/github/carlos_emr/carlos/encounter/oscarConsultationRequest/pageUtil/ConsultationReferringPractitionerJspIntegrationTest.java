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

import io.github.carlos_emr.CarlosProperties;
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
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.ConsultationSignatureService;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.LookupListManager;
import io.github.carlos_emr.carlos.managers.RxManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Renders the block of {@code ConsultationFormRequest.jsp} that posts the referring practitioner
 * when the form does not offer the practitioner list, driven by
 * {@link CarlosConsultationFormRequestViewModelAssembler}.
 */
@Tag("integration")
@Tag("consultation")
class ConsultationReferringPractitionerJspIntegrationTest {
    private static final Path FORM = Path.of(
            "src/main/webapp/WEB-INF/jsp/encounter/oscarConsultationRequest/ConsultationFormRequest.jsp");
    private static final String PAGE = "/WEB-INF/jsp/encounter/oscarConsultationRequest/referringPractitionerBlock.jsp";
    private static final String LIST_SWITCH = "consultation_dynamic_labelling_enabled";
    private static final String FAX_SWITCH = "consultation_fax_enabled";
    private static final String EDITOR = "999998";
    private static final int PATIENT = 42;

    @TempDir
    static Path directory;
    private static JspRenderServer server;
    private static CarlosConsultationFormRequestViewModelAssembler assembler;

    @BeforeAll
    static void startServer() throws Exception {
        String form = Files.readString(FORM);
        int field = form.indexOf("<input type=\"hidden\" name=\"providerNo\"");
        assertThat(field).as("hidden practitioner field").isPositive();
        String block = form.substring(form.lastIndexOf("<c:if", field),
                form.indexOf("<input type=\"hidden\" name=\"demographicNo\"", field));
        server = JspRenderServer.builder(directory)
                .file(PAGE, """
                        <%@ page contentType="text/html; charset=UTF-8" %>
                        <%@ taglib uri="jakarta.tags.core" prefix="c" %>
                        <%@ taglib uri="carlos" prefix="carlos" %>
                        <form>
                        """ + block + "</form>")
                .start();

        ConsultationEditSnapshotLoader snapshots = mock(ConsultationEditSnapshotLoader.class);
        EctConsultationFormRequestUtil details = mock(EctConsultationFormRequestUtil.class);
        EctConsultationFormRequest2Form storedForm = new EctConsultationFormRequest2Form();
        storedForm.setFollowUpDate("");
        when(snapshots.load(any(), eq("9"), eq(Integer.toString(PATIENT)), any(), any()))
                .thenReturn(new ConsultationEditSnapshotLoader.Snapshot(PATIENT, details, storedForm,
                        List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), "",
                        Map.of(), Map.of()));
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), anyString(), anyString(), nullable(String.class))).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(), anyInt())).thenReturn(true);
        ClinicDAO clinics = mock(ClinicDAO.class);
        when(clinics.getClinic()).thenReturn(new Clinic());
        ProviderDao providers = mock(ProviderDao.class);
        Provider editor = editorProvider();
        when(providers.getActiveProviders()).thenReturn(List.of());
        when(providers.getProvider(EDITOR)).thenReturn(editor);
        DemographicManager demographics = mock(DemographicManager.class);
        Demographic patient = new Demographic();
        patient.setDemographicNo(PATIENT);
        when(demographics.getDemographic(any(LoggedInInfo.class), eq(PATIENT))).thenReturn(patient);

        assembler = new CarlosConsultationFormRequestViewModelAssembler(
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

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    private static Provider editorProvider() {
        Provider provider = new Provider();
        provider.setProviderNo(EDITOR);
        provider.setFirstName("FAKE");
        provider.setLastName("Editor");
        return provider;
    }

    @ParameterizedTest(name = "saved request {0}, may fax {1}, list switched on {2}: posts {3}")
    @CsvSource({
            "9, false, true,",
            "9, true, false,",
            "9, false, false,",
            "9, true, true,",
            ", false, true, 999998",
            ", true, false, 999998",
            ", true, true,"})
    void shouldPostTheSignedInUser_onlyForANewRequestWithoutTheList(String requestId, boolean canFax, boolean listOn,
            String posted) throws Exception {
        CarlosProperties properties = CarlosProperties.getInstance();
        String listBefore = (String) properties.setProperty(LIST_SWITCH, Boolean.toString(listOn));
        String faxBefore = (String) properties.setProperty(FAX_SWITCH, Boolean.toString(canFax));
        try {
            JspRenderServer.Request request = server.request(PAGE).parameter("de", Integer.toString(PATIENT));
            if (requestId != null) {
                request.parameter("requestId", requestId);
            }
            LoggedInInfo user = new LoggedInInfo();
            user.setLoggedInProvider(editorProvider());
            List<String> values = request.render(setup -> {
                setup.getSession().setAttribute("user", EDITOR);
                EctConsultationFormRequest2Form form = new EctConsultationFormRequest2Form();
                form.setFollowUpDate("");
                setup.setAttribute("EctConsultationFormRequest2Form", form);
                CarlosConsultationFormRequestViewModel model = assembler.assemble(setup, user, requestId);
                assertThat(model.showProviderSelect()).isEqualTo(canFax && listOn);
                setup.setAttribute("page", model);
            }).assertOk().document().select("input[name=providerNo]").eachAttr("value");

            assertThat(values).isEqualTo(posted == null ? List.of() : List.of(posted));
        } finally {
            restore(properties, LIST_SWITCH, listBefore);
            restore(properties, FAX_SWITCH, faxBefore);
        }
    }

    private static void restore(CarlosProperties properties, String key, String previous) {
        if (previous == null) {
            properties.remove(key);
        } else {
            properties.setProperty(key, previous);
        }
    }
}
