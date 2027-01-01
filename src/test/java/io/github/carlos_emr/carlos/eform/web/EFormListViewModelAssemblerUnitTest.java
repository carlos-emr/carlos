/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.eform.web;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.dao.FaxConfigDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager;
import io.github.carlos_emr.carlos.eform.viewmodel.EFormAttachmentsViewModel;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.EmailComposeManager;
import io.github.carlos_emr.carlos.managers.FormsManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link EFormListViewModelAssembler}.
 *
 * @since 2027-01-01
 */
@DisplayName("EFormListViewModelAssembler")
@Tag("unit")
@Tag("eform")
class EFormListViewModelAssemblerUnitTest extends CarlosUnitTestBase {

    private SecurityInfoManager security;
    private EFormDataDao eFormDataDao;
    private DocumentAttachmentManager attachments;
    private EmailComposeManager emailCompose;
    private EFormListViewModelAssembler assembler;
    private LoggedInInfo user;

    @BeforeEach
    void setUp() {
        security = mock(SecurityInfoManager.class);
        eFormDataDao = mock(EFormDataDao.class);
        attachments = mock(DocumentAttachmentManager.class);
        emailCompose = mock(EmailComposeManager.class);
        assembler = new EFormListViewModelAssembler(
                security,
                mock(DemographicManager.class),
                mock(UserPropertyDAO.class),
                mock(ProviderDao.class),
                eFormDataDao,
                attachments,
                mock(FormsManager.class),
                emailCompose);
        user = new LoggedInInfo();
    }

    @Test
    void shouldReturnNoAttachments_whenRequestIdIsNotAnInteger() {
        EFormAttachmentsViewModel.Panel panel = assembler.assembleAttachedFilesPanel(user, "${fdid}");

        assertThat(panel).isNotNull();
        assertThat(panel.isNoAttachments()).isTrue();
        assertThat(panel.isHasError()).isFalse();
    }

    @Test
    void shouldReturnNull_whenPatientIsForbiddenOnAttachmentsPanel() {
        EFormData form = new EFormData();
        form.setDemographicId(42);
        when(eFormDataDao.find(7)).thenReturn(form);
        when(security.isAllowedAccessToPatientRecord(user, 42)).thenReturn(false);

        assertThat(assembler.assembleAttachedFilesPanel(user, "7")).isNull();
    }

    @Test
    void shouldMarkUnresolvedLabs_whenLabReadIsGrantedForPatient() {
        EFormData form = new EFormData();
        form.setDemographicId(42);
        when(eFormDataDao.find(7)).thenReturn(form);
        when(security.isAllowedAccessToPatientRecord(user, 42)).thenReturn(true);
        when(security.hasPrivilege(user, "_eform", SecurityInfoManager.READ, 42)).thenReturn(true);
        when(security.hasPrivilege(user, "_lab", SecurityInfoManager.READ, null)).thenReturn(true);
        when(security.hasPrivilege(user, "_lab", SecurityInfoManager.READ, 42)).thenReturn(true);
        when(attachments.getEFormAttachments(user, 7, DocumentType.LAB, 42))
                .thenReturn(List.of("UNRESOLVED:11", "HL7:12"));

        EFormAttachmentsViewModel.Panel panel = assembler.assembleAttachedFilesPanel(user, "7");

        assertThat(panel).isNotNull();
        assertThat(panel.isNoAttachments()).isFalse();
        assertThat(panel.getLabs()).containsExactly(
                new EFormAttachmentsViewModel.LabPanelItem("UNRESOLVED:11", true),
                new EFormAttachmentsViewModel.LabPanelItem("HL7:12", false));
    }

    @Test
    void shouldRejectNonIntegerDemographic_forAttachmentPicker() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("demo", "abc");

        EFormAttachmentsViewModel.Picker picker = assembler.assembleAttachmentPicker(user, request);

        assertThat(picker.state()).isEqualTo("BAD_DEMOGRAPHIC");
    }

    @Test
    void shouldExposeEmailFlag_whenAssemblingToolbar() {
        FaxConfigDao faxConfigDao = createAndRegisterMock(FaxConfigDao.class);
        when(faxConfigDao.findAll(0, null)).thenReturn(List.of());
        when(emailCompose.isEmailEnabled()).thenReturn(true);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Accept-Language", "fr-CA");

        assertThat(assembler.assembleToolbar(request).isEmailEnabled()).isTrue();
    }
}
