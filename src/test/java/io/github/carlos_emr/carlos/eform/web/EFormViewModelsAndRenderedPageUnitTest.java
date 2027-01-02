/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.eform.web;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.ui.ConcurrentModel;

import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadRefusal;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadRefusedException;
import io.github.carlos_emr.carlos.commn.dao.EFormDao;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.commn.model.EForm;
import io.github.carlos_emr.carlos.commn.model.SecRole;
import io.github.carlos_emr.carlos.eform.EFormPdfPages;
import io.github.carlos_emr.carlos.eform.service.EFormLibraryService;
import io.github.carlos_emr.carlos.eform.viewmodel.EFormUploadViewModel;
import io.github.carlos_emr.carlos.eform.viewmodel.VisualEFormEditorViewModel;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/**
 * Unit tests for the Wave W6 eForm view models and controller model population.
 */
@Tag("unit")
@Tag("eform")
class EFormViewModelsAndRenderedPageUnitTest extends CarlosUnitTestBase {

    private static SecRole role(String name) {
        SecRole role = new SecRole();
        role.setName(name);
        return role;
    }

    @Test
    void shouldHandleNullEmptyAndMixedRoles_inEFormUploadViewModel() {
        assertThat(EFormUploadViewModel.from(null).roles()).isEmpty();

        SecRoleDao emptyDao = mock(SecRoleDao.class);
        when(emptyDao.findAll()).thenReturn(List.of());
        assertThat(EFormUploadViewModel.from(emptyDao).roles()).isEmpty();

        SecRoleDao mixedDao = mock(SecRoleDao.class);
        when(mixedDao.findAll()).thenReturn(Arrays.asList(role("doctor"), null, role(null), role("nurse")));
        EFormUploadViewModel model = EFormUploadViewModel.from(mixedDao);
        assertThat(model.roles()).containsExactly("doctor", "nurse");
        assertThatThrownBy(() -> model.roles().add("admin")).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void shouldPopulateUploadRoles_inLibraryPageAndUploadControllers() {
        SecRoleDao roles = mock(SecRoleDao.class);
        when(roles.findAll()).thenReturn(List.of(role("doctor"), role("nurse")));
        EFormLibraryViewModelAssembler assembler = mock(EFormLibraryViewModelAssembler.class);
        EFormLibraryService library = mock(EFormLibraryService.class);

        ConcurrentModel getModel = new ConcurrentModel();
        assertThat(new EFormLibraryPageController(assembler, roles).upload(getModel))
                .isEqualTo("eform/partials/upload");
        assertThat(((EFormUploadViewModel) getModel.getAttribute("page")).roles())
                .containsExactly("doctor", "nurse");

        ConcurrentModel postModel = new ConcurrentModel();
        PageMessages messages = PageRequests.messages(Locale.ENGLISH);
        EFormUploadForm form = new EFormUploadForm("", "FAKE subject", false, false, "doctor");
        assertThat(new EFormLibraryController(library, roles)
                .upload(form, PageRequests.noProblems(), null, messages, postModel))
                .isEqualTo("eform/partials/upload");
        assertThat(((EFormUploadViewModel) postModel.getAttribute("page")).roles())
                .containsExactly("doctor", "nurse");

        ConcurrentModel refusedModel = new ConcurrentModel();
        UploadRefusedException refusal = new UploadRefusedException(
                List.of(new UploadRefusal("upload.refused.emptyFile", List.of("form.html"))));
        assertThat(new EFormLibraryController(library, roles)
                .refused(refusal, PageRequests.messages(Locale.ENGLISH), new MockHttpServletRequest(), refusedModel))
                .isEqualTo("eform/partials/upload");
        assertThat(((EFormUploadViewModel) refusedModel.getAttribute("page")).roles())
                .containsExactly("doctor", "nurse");
    }

    @Test
    void shouldBuildEditorSettingsAndUrls_inVisualEFormEditorViewModel() {
        VisualEFormEditorViewModel vm = VisualEFormEditorViewModel.of(42, true, null, "/carlos", Locale.ENGLISH);

        assertThat(vm.initialFid()).isEqualTo(42);
        assertThat(vm.pdfImportEnabled()).isTrue();
        assertThat(vm.pdfPageDate()).isEmpty();
        assertThat(vm.settings().contextPath()).isEqualTo("/carlos");
        assertThat(vm.settings().measurementsUrl()).isEqualTo("/carlos/encounter/oscarMeasurements/SetupDisplayMeasurementTypes");
        assertThat(vm.settings().dbTagsUrl()).isEqualTo("/carlos/eform/Eform_dbtags");
        assertThat(vm.settings().initialFid()).isEqualTo(42);
        assertThat(vm.settings().i18n().alertTitle()).isNotBlank();
    }

    @Test
    void shouldPopulateVisualEditorPageModel_alongsideInitialFidAttribute() {
        EFormDao forms = mock(EFormDao.class);
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        EForm existing = new EForm();
        existing.setCurrent(true);
        when(forms.findById(42)).thenReturn(existing);
        when(rights.hasPrivilege(any(), eq("_eform"), eq(SecurityInfoManager.READ), isNull())).thenReturn(true);

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/eform/visualEformEditor");
        request.setContextPath("/carlos");
        ConcurrentModel model = new ConcurrentModel();

        try (MockedStatic<EFormPdfPages> pdfPages = mockStatic(EFormPdfPages.class)) {
            pdfPages.when(EFormPdfPages::enabled).thenReturn(true);
            pdfPages.when(EFormPdfPages::currentPageDate).thenReturn("20261231");

            String view = new VisualEFormEditorController(forms, rights)
                    .show("42", new LoggedInInfo(), request, model);
            assertThat(view).isEqualTo("eform/visualEformEditor");
        }

        assertThat(model.getAttribute(VisualEFormEditorController.INITIAL_FID_ATTRIBUTE)).isEqualTo(42);
        VisualEFormEditorViewModel page = (VisualEFormEditorViewModel) model.getAttribute("page");
        assertThat(page).isNotNull();
        assertThat(page.initialFid()).isEqualTo(42);
        assertThat(page.pdfImportEnabled()).isTrue();
        assertThat(page.pdfPageDate()).isEqualTo("20261231");
        assertThat(page.settings().dbTagsUrl()).isEqualTo("/carlos/eform/Eform_dbtags");
    }
}
