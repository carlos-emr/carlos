/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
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
import io.github.carlos_emr.carlos.documentManager.EDoc;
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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;

/**
 * Verifies how {@code ConsultationFormRequest.jsp}, {@code unavailableAttachmentRows.jspf},
 * {@code carlosConsultationFormAttachments.js}, and
 * {@link CarlosConsultationFormRequestViewModelAssembler} handle stored references whose record
 * is gone: the eForm and document lists, and the list of practitioners.
 */
@Tag("integration")
@Tag("consultation")
class ConsultationUnavailableAttachmentsJspIntegrationTest {
    private static final String FOLDER = "/WEB-INF/jsp/encounter/oscarConsultationRequest/";
    private static final String LISTS = FOLDER + "attachmentLists.jsp";
    private static final Path ATTACHMENTS_JS =
            Path.of("src/main/webapp/js/encounter/carlosConsultationFormAttachments.js");
    private static final int PATIENT = 42;
    private static final String SIGNED_IN = "999998";

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        String form = Files.readString(Path.of("src/main/webapp" + FOLDER + "ConsultationFormRequest.jsp"));
        String documents = "<table id=\"attachedDocumentsTable\">";
        server = JspRenderServer.builder(directory)
                .file(LISTS, """
                        <%@ page contentType="text/html; charset=UTF-8" %>
                        <%@ taglib uri="jakarta.tags.core" prefix="c" %>
                        <%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
                        <%@ taglib uri="carlos" prefix="carlos" %>
                        <fmt:setBundle basename="oscarResources"/>
                        """ + cut(form, "<table id=\"attachedEFormsTable\">", "</table>") + "</table>"
                        + cut(form, documents, "</table>") + "</table>")
                .start();
    }

    private static String cut(String page, String from, String to) {
        int start = page.indexOf(from);
        assertThat(start).as(from).isPositive();
        return page.substring(start, page.indexOf(to, start));
    }

    private static CarlosConsultationFormRequestViewModelAssembler assembler(
            ConsultationEditSnapshotLoader snapshots, ProviderDao providers) {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), anyString(), anyString(), nullable(String.class))).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(), anyInt())).thenReturn(true);
        ClinicDAO clinics = mock(ClinicDAO.class);
        when(clinics.getClinic()).thenReturn(new Clinic());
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

    private static LoggedInInfo signedInUser() {
        Provider provider = new Provider();
        provider.setProviderNo(SIGNED_IN);
        provider.setFirstName("FAKE");
        provider.setLastName("Signed");
        LoggedInInfo user = new LoggedInInfo();
        user.setLoggedInProvider(provider);
        return user;
    }

    private static ConsultationEditSnapshotLoader.Snapshot snapshotWith(
            EctConsultationFormRequestUtil details,
            List<EDoc> documents,
            Map<Integer, String> unavailableDocuments,
            Map<Integer, String> unavailableEForms) {
        EctConsultationFormRequest2Form form = new EctConsultationFormRequest2Form();
        form.setFollowUpDate("");
        return new ConsultationEditSnapshotLoader.Snapshot(PATIENT, details, form,
                documents, List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), "",
                unavailableDocuments, unavailableEForms);
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @Test
    void shouldPostEachUnavailableRecordAgain_untilStaffRemoveItsRow() throws Exception {
        EDoc live = new EDoc();
        live.setDocId("11");
        live.setDescription("FAKE letter");
        ConsultationEditSnapshotLoader snapshots = mock(ConsultationEditSnapshotLoader.class);
        EctConsultationFormRequestUtil details = mock(EctConsultationFormRequestUtil.class);
        when(snapshots.load(any(), eq("9"), eq(Integer.toString(PATIENT)), any(), any()))
                .thenReturn(snapshotWith(details, List.of(live),
                        Map.of(12, "FAKE deleted <scan>"), Map.of(22, "")));
        ProviderDao providers = mock(ProviderDao.class);
        when(providers.getActiveProviders()).thenReturn(List.of());
        CarlosConsultationFormRequestViewModelAssembler modelAssembler = assembler(snapshots, providers);
        LoggedInInfo user = signedInUser();

        var page = server.request(LISTS).header("Accept-Language", "en")
                .parameter("de", Integer.toString(PATIENT))
                .parameter("requestId", "9")
                .render(setup -> {
                    setup.getSession().setAttribute("user", SIGNED_IN);
                    setup.setAttribute("page", modelAssembler.assemble(setup, user, "9"));
                }).assertOk().document();

        assertThat(page.select("#attachedDocumentsTable input[name=docNo]").eachAttr("value")).containsExactly("11", "12");
        assertThat(page.select("#attachedEFormsTable input[name=eFormNo]").eachAttr("value")).containsExactly("22");
        assertThat(page.select("#entry_docNo11 button")).isEmpty();
        for (String row : List.of("docNo12", "eFormNo22")) {
            assertThat(page.select("#entry_" + row + " #delegate_" + row + ".delegateAttachment")).hasSize(1);
            assertThat(page.select("#entry_" + row).text()).contains("Attachment unavailable");
            var button = page.select("#entry_" + row + " button[type=button]");
            assertThat(button.attr("data-on-click")).isEqualTo("consultation.removeRow");
            assertThat(button.hasAttr("onclick")).isFalse();
        }
        assertThat(page.select("#entry_docNo12").text()).contains("FAKE deleted <scan>");
        assertThat(page.select("#entry_docNo12 scan")).isEmpty();
        assertThat(Files.readString(ATTACHMENTS_JS))
                .contains("'consultation.removeRow': (button) => {")
                .contains("const row = button.closest('tr');")
                .contains("if (row) row.remove();");
    }

    /** {@code ProviderDao} answers an unknown number with null or a provider that has no number. */
    @ParameterizedTest
    @ValueSource(strings = {"", "FAKE-gone"})
    void shouldOpenTheFormAsWithoutPractitioner_whenTheStoredOneIsUnknown(String stored) throws Exception {
        ConsultationEditSnapshotLoader snapshots = mock(ConsultationEditSnapshotLoader.class);
        EctConsultationFormRequestUtil details = mock(EctConsultationFormRequestUtil.class);
        details.providerNo = stored;
        when(snapshots.load(any(), eq("9"), eq(Integer.toString(PATIENT)), any(), any()))
                .thenReturn(snapshotWith(details, List.of(), Map.of(), Map.of()));
        ProviderDao providers = mock(ProviderDao.class);
        when(providers.getActiveProviders()).thenReturn(List.of());
        when(providers.getProvider(anyString())).thenReturn(new Provider());

        CarlosProperties props = CarlosProperties.getInstance();
        String faxBefore = (String) props.setProperty("consultation_fax_enabled", "true");
        String listBefore = (String) props.setProperty("consultation_dynamic_labelling_enabled", "true");
        String sigBefore = (String) props.setProperty("consultation_signature_enabled", "true");
        try {
            MockHttpServletRequest request = new MockHttpServletRequest("GET", "/encounter/ViewRequest");
            request.setParameter("de", Integer.toString(PATIENT));
            request.setParameter("requestId", "9");
            request.getSession().setAttribute("user", SIGNED_IN);
            CarlosConsultationFormRequestViewModel model =
                    assembler(snapshots, providers).assemble(request, signedInUser(), "9");

            assertThat(model.providerOptions()).isEmpty();
            assertThat(model.signatureProviderNo()).isEqualTo(SIGNED_IN);
        } finally {
            restore(props, "consultation_fax_enabled", faxBefore);
            restore(props, "consultation_dynamic_labelling_enabled", listBefore);
            restore(props, "consultation_signature_enabled", sigBefore);
        }
    }

    @Test
    void shouldListAnInactivePractitioner_whenTheConsultationNamesOne() throws Exception {
        ConsultationEditSnapshotLoader snapshots = mock(ConsultationEditSnapshotLoader.class);
        EctConsultationFormRequestUtil details = mock(EctConsultationFormRequestUtil.class);
        details.providerNo = "FAKE-7";
        when(snapshots.load(any(), eq("9"), eq(Integer.toString(PATIENT)), any(), any()))
                .thenReturn(snapshotWith(details, List.of(), Map.of(), Map.of()));
        ProviderDao providers = mock(ProviderDao.class);
        Provider inactive = new Provider();
        inactive.setProviderNo("FAKE-7");
        inactive.setFirstName("FAKE");
        inactive.setLastName("Inactive");
        when(providers.getActiveProviders()).thenReturn(List.of());
        when(providers.getProvider("FAKE-7")).thenReturn(inactive);

        CarlosProperties props = CarlosProperties.getInstance();
        String faxBefore = (String) props.setProperty("consultation_fax_enabled", "true");
        String listBefore = (String) props.setProperty("consultation_dynamic_labelling_enabled", "true");
        String sigBefore = (String) props.setProperty("consultation_signature_enabled", "true");
        try {
            MockHttpServletRequest request = new MockHttpServletRequest("GET", "/encounter/ViewRequest");
            request.setParameter("de", Integer.toString(PATIENT));
            request.setParameter("requestId", "9");
            request.getSession().setAttribute("user", SIGNED_IN);
            CarlosConsultationFormRequestViewModel model =
                    assembler(snapshots, providers).assemble(request, signedInUser(), "9");

            assertThat(model.providerOptions())
                    .extracting(CarlosConsultationFormRequestViewModel.ProviderOption::providerNo)
                    .containsExactly("FAKE-7");
            assertThat(model.providerOptions().get(0).selected()).isTrue();
            assertThat(model.signatureProviderNo()).isEqualTo("FAKE-7");
        } finally {
            restore(props, "consultation_fax_enabled", faxBefore);
            restore(props, "consultation_dynamic_labelling_enabled", listBefore);
            restore(props, "consultation_signature_enabled", sigBefore);
        }
    }

    private static void restore(CarlosProperties props, String key, String previous) {
        if (previous == null) {
            props.remove(key);
        } else {
            props.setProperty(key, previous);
        }
    }
}
