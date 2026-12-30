/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
package io.github.carlos_emr.carlos.eform;

import io.github.carlos_emr.carlos.commn.dao.EFormDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDocsDao;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.commn.model.EFormDocs;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManagerImpl;
import io.github.carlos_emr.carlos.encounter.data.EctFormData;
import io.github.carlos_emr.carlos.managers.EformDataManager;
import io.github.carlos_emr.carlos.managers.FormsManager;
import io.github.carlos_emr.carlos.managers.EmailComposeManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpSession;
import java.nio.file.Path;
import java.util.Date;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Tag("integration")
@Tag("eform")
class EFormCopyLabAccessJspIntegrationTest {
    private static final String PAGE = "/WEB-INF/jsp/eform/efmshowform_data.jsp";

    @Test
    void shouldConcealLabPresence_whenOpeningAnExistingFormWithoutPatientLabRead(@TempDir Path directory)
            throws Exception {
        var user = new LoggedInInfo();
        user.setLoggedInProvider(new Provider("999998"));
        var security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(user, "_eform", "r", 123)).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(user, 123)).thenReturn(true);
        when(security.hasPrivilege(user, "_lab", "r", null)).thenReturn(true);
        var saved = new EFormData();
        saved.setFormId(1);
        saved.setDemographicId(123);
        saved.setProviderNo("999998");
        saved.setFormName("Synthetic letter");
        saved.setFormDate(new Date(0));
        saved.setFormData("<html><body><form></form></body></html>");
        var forms = mock(EFormDataDao.class);
        when(forms.find(Integer.valueOf(66))).thenReturn(saved);
        var readers = mock(EformDataManager.class);
        when(readers.findByFdid(user, 66)).thenReturn(saved);
        var links = mock(EFormDocsDao.class);
        var clinicalForms = mock(FormsManager.class);
        var attachments = new DocumentAttachmentManagerImpl();
        ReflectionTestUtils.setField(attachments, "formsManager", clinicalForms);
        ReflectionTestUtils.setField(attachments, "securityInfoManager", security);
        ReflectionTestUtils.setField(attachments, "eformDataManager", readers);
        ReflectionTestUtils.setField(attachments, "eFormDocsDao", links);
        try (var server = JspRenderServer.builder(directory).jsp(PAGE)
                .bean(SecurityInfoManager.class, security)
                .bean(EFormDao.class, mock(EFormDao.class))
                .bean(EFormDataDao.class, forms)
                .bean(EmailComposeManager.class, mock(EmailComposeManager.class))
                .bean(DocumentAttachmentManager.class, attachments).start()) {
            assertThat(render(server, user, false)).isEmpty();
            when(links.findByFdidIdDocType(66, DocumentType.LAB.getType()))
                    .thenReturn(List.of(new EFormDocs(66, 77, "L", "999998")));
            assertThat(render(server, user, false)).isEmpty();
            when(security.hasPrivilege(user, "_lab", "r", 123)).thenReturn(true);
            assertThat(render(server, user, true)).containsExactly("UNRESOLVED:77");

            // The server snapshot must match the actual controls with or without a printable report.
            when(links.findByFdidIdDocType(66, DocumentType.FORM.getType()))
                    .thenReturn(List.of(new EFormDocs(66, 12, "F", "999998")));
            when(security.hasPrivilege(user, "_form", "r", 123)).thenReturn(true);
            assertThat(render(server, user, true)).containsExactly("UNRESOLVED:77");
            when(clinicalForms.getEncounterFormsbyDemographicNumber(user, 123, true, true))
                    .thenReturn(List.of(new EctFormData.PatientForm("Annual", 12, 123, new Date(0), new Date(0))));
            assertThat(render(server, user, true, "12")).containsExactly("UNRESOLVED:77", "12");
        }
    }

    private static List<String> render(JspRenderServer server, LoggedInInfo user, boolean visible, String... formIds) throws Exception {
        var session = new AtomicReference<HttpSession>();
        var html = server.request(PAGE).parameter("fdid", "66").render(request -> {
            session.set(request.getSession());
            LoggedInInfo.setLoggedInInfoIntoSession(session.get(), user);
        }).assertOk().document();
        var tokens = html.select("input[name=" + EFormSubmissionGuard.PARAMETER + "]");
        assertThat(tokens).hasSize(1);
        try (var claim = EFormSubmissionGuard.attempt(session.get(), tokens.val(), "1", "123").claim()) {
            assertThat(claim.copySource()).isEqualTo(new EFormSubmissionGuard.CopySource(66,
                    visible ? java.util.Set.of("UNRESOLVED:77") : java.util.Set.of(), java.util.Set.of(formIds)));
        }
        assertThat(html.select("input[name=formNo]").eachAttr("value")).containsExactly(formIds);
        assertThat(html.select("input[name=labNo]")).hasSize(visible ? 1 : 0);
        return html.select(".delegateAttachment").eachAttr("value");
    }
}
