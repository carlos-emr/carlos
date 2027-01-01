/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
package io.github.carlos_emr.carlos.documentManager;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.documentManager.data.AttachmentLabResultData;
import io.github.carlos_emr.carlos.eform.viewmodel.EFormAttachmentsViewModel;
import io.github.carlos_emr.carlos.eform.web.EFormListViewModelAssembler;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.EmailComposeManager;
import io.github.carlos_emr.carlos.managers.FormsManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.mocks.MockInvocationReleaseExtension;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.nio.file.Path;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;
import org.jsoup.nodes.FormElement;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** The imported letter has three unresolved links, and two sources both reporting lab 77. */
@Tag("integration")
@Tag("documentManager")
@ExtendWith(MockInvocationReleaseExtension.class)
class AttachEformJspIntegrationTest {
    private static final String LETTER = "/WEB-INF/jsp/eform/attachEform.jsp";
    private static final String PANEL = "/WEB-INF/jsp/eform/displayAttachedFiles.jsp";
    private static final String PICKER = "/WEB-INF/jsp/documentManager/attachDocument.jsp";
    private static final LoggedInInfo READER = new LoggedInInfo();
    private static final LoggedInInfo RESTRICTED = new LoggedInInfo();
    private static JspRenderServer server;
    private static EFormListViewModelAssembler assembler;

    @BeforeAll
    static void start(@TempDir Path directory) throws Exception {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        EFormDataDao forms = mock(EFormDataDao.class);
        DocumentAttachmentManager attachments = mock(DocumentAttachmentManager.class);
        EFormData form = new EFormData();
        form.setDemographicId(123);
        when(forms.find(66)).thenReturn(form);
        EFormData otherPatient = new EFormData();
        otherPatient.setDemographicId(456);
        when(forms.find(67)).thenReturn(otherPatient);
        for (LoggedInInfo user : List.of(READER, RESTRICTED)) {
            when(security.hasPrivilege(user, "_eform", "r", null)).thenReturn(true);
            when(security.hasPrivilege(user, "_eform", "r", 123)).thenReturn(true);
            when(security.isAllowedAccessToPatientRecord(user, 123)).thenReturn(true);
            when(security.hasPrivilege(user, "_lab", "r", null)).thenReturn(true);
            when(attachments.getEFormAttachments(user, 66, DocumentType.LAB, 123))
                    .thenReturn(List.of("UNRESOLVED:77", "UNRESOLVED:78", "UNRESOLVED:79"));
        }
        when(security.hasPrivilege(READER, "_lab", "r", 123)).thenReturn(true);
        when(attachments.getAllLabsSortedByVersions(READER, "123")).thenReturn(labs());
        assembler = new EFormListViewModelAssembler(
                security,
                mock(DemographicManager.class),
                mock(UserPropertyDAO.class),
                mock(ProviderDao.class),
                forms,
                attachments,
                mock(FormsManager.class),
                mock(EmailComposeManager.class));
        server = JspRenderServer.builder(directory).jsp(LETTER).jsp(PICKER).jsp(PANEL)
                .grantRole("doctor", "x", security)
                .bean(EFormDataDao.class, forms)
                .bean(FormsManager.class, mock(FormsManager.class))
                .bean(DocumentAttachmentManager.class, attachments)
                .start();
    }

    private static List<AttachmentLabResultData> labs() {
        var hl7 = new AttachmentLabResultData("77", "Synthetic panel", new Date(0), "HL7");
        hl7.getLabVersionIds().put("42", "Earlier panel");
        return List.of(hl7, new AttachmentLabResultData("77", "Synthetic panel", new Date(0), "MDS"));
    }

    @AfterAll
    static void stop() throws Exception {
        if (server != null) server.close();
    }

    private static EFormAttachmentsViewModel.Picker pick(LoggedInInfo user, String fdid, String language) {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setParameter("demo", "123");
        req.setParameter("requestId", fdid);
        req.addHeader("Accept-Language", language);
        return assembler.assembleAttachmentPicker(user, req);
    }

    private static JspRenderServer.RenderedPage letter(LoggedInInfo user, String fdid, String language) throws Exception {
        EFormAttachmentsViewModel.Picker model = pick(user, fdid, language);
        return server.request(LETTER).parameter("demo", "123").parameter("requestId", fdid)
                .header("Accept-Language", language)
                .render(request -> {
                    LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), user);
                    request.setAttribute("page", model);
                });
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "fr-CA"})
    void shouldKeepOtherUnresolvedLinks_whenReplacingOnlyLab77OnTheLetter(String language) throws Exception {
        var html = letter(READER, "66", language).assertOk().document();
        for (String key : List.of("HL7:77", "HL7:42", "MDS:77")) {
            var input = html.selectFirst("input[name=labNo][value='" + key + "']");
            assertThat(html.getElementById(input.attr("aria-labelledby").split(" ")[0]).text()).contains(key);
        }
        var labels = ResourceBundle.getBundle("oscarResources", Locale.forLanguageTag(language));
        for (String id : List.of("77", "78", "79")) {
            var input = html.selectFirst("input[name=labNo][value='UNRESOLVED:" + id + "']");
            assertThat(input.hasAttr("checked")).isTrue();
            assertThat(input.parent().text()).isEqualTo(labels.getString("eform.attachment.unavailableLab").replace("{0}", id));
        }
        html.selectFirst("input[name=labNo][value='UNRESOLVED:77']").removeAttr("checked");
        html.selectFirst("input[name=labNo][value='MDS:77']").attr("checked", true);
        var form = (FormElement) html.selectFirst("form");
        assertThat(form.formData().stream().filter(field -> field.key().equals("shownLabNo")).map(field -> field.value()))
                .containsExactlyInAnyOrder("UNRESOLVED:77", "UNRESOLVED:78", "UNRESOLVED:79");
        assertThat(form.formData().stream().filter(field -> field.key().equals("labNo")).map(field -> field.value()))
                .containsExactlyInAnyOrder("MDS:77", "UNRESOLVED:78", "UNRESOLVED:79");
    }

    @Test
    void shouldHideLabNumbers_whenTheLetterUserLacksPatientLabAccess() throws Exception {
        var html = letter(RESTRICTED, "66", "en").assertOk().document();
        assertThat(html.select("input[name=labNo], input[name=shownLabNo]")).isEmpty();
        assertThat(html.select("label").text()).doesNotContain("77", "78", "79", "HL7", "MDS");
    }

    private static JspRenderServer.RenderedPage panel(LoggedInInfo user, String fdid) throws Exception {
        EFormAttachmentsViewModel.Panel model = assembler.assembleAttachedFilesPanel(user, fdid);
        return server.request(PANEL).parameter("requestId", fdid)
                .render(request -> {
                    LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), user);
                    request.setAttribute("page", model);
                });
    }

    @Test
    void shouldHideLabMetadata_whenOnlyGeneralLabReadIsGranted() throws Exception {
        var html = panel(RESTRICTED, "66").assertOk().document();
        assertThat(html.select(".lab")).isEmpty();
        assertThat(html.text()).doesNotContain("77", "78", "79", "UNRESOLVED", "source confirmation");
    }

    @Test
    void shouldShowLabStatus_whenPanelUserCanReadLabsForThisPatient() throws Exception {
        var html = panel(READER, "66").assertOk().document();
        assertThat(html.select(".lab").text()).contains("UNRESOLVED:77", "UNRESOLVED:78",
                "UNRESOLVED:79", "source confirmation required before printing");
    }

    @Test
    void shouldDenyAttachmentPanel_whenStoredPatientIsInaccessible() {
        assertThat(assembler.assembleAttachedFilesPanel(READER, "67")).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "0", "-1", "undefined", "2147483648"})
    void shouldRequestSaveBeforeOfferingAttachments_whenInstanceIdIsInvalid(String fdid) throws Exception {
        EFormAttachmentsViewModel.Picker model = pick(READER, fdid, "en");
        assertThat(model.state()).isEqualTo("NEEDS_SAVE");
        var page = server.request(LETTER).parameter("demo", "123").parameter("requestId", fdid)
                .render(request -> request.setAttribute("page", model));
        assertThat(page.document().text()).contains("Save the letter");
        assertThat(page.document().select("form")).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"67", "68"})
    void shouldDenyTheLetter_whenTheFormDoesNotBelongToThePatient(String fdid) {
        assertThat(pick(READER, fdid, "en").state()).isEqualTo("FORBIDDEN");
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldGateToolbarLabLabels_whenThePickerLoads(boolean canReadLabs) throws Exception {
        var html = server.request(PICKER).header("Accept-Language", "en").render(request -> {
            request.getSession().setAttribute("userrole", "doctor");
            request.getSession().setAttribute("user", "999998");
            request.setAttribute("demographicNo", "123");
            request.setAttribute("attachmentSecurityObject", "_eform");
            request.setAttribute("canManageAttachments", true);
            request.setAttribute("canReadLabs", canReadLabs);
            request.setAttribute("allLabsSortedByVersions", canReadLabs ? labs() : List.of());
        }).assertOk().document();
        var form = html.getElementById("attachDocumentsForm");
        var labels = ResourceBundle.getBundle("oscarResources", Locale.ENGLISH);
        assertThat(form.attr("data-unavailable-attachment")).isEqualTo(labels.getString("eform.attachment.unavailable"));
        assertThat(form.attr("data-unavailable-lab"))
                .isEqualTo(canReadLabs ? labels.getString("eform.attachment.unavailableLab") : "");
        if (canReadLabs) {
            assertThat(form.select("label[for=labNoHL777]").text()).contains("HL7:77");
            assertThat(form.select("label[for=labNoMDS77]").text()).contains("MDS:77");
            assertThat(form.select("label[for=labNoHL742]").text()).contains("HL7:42");
        } else {
            assertThat(form.select(".lab_check")).isEmpty();
        }
    }
}
