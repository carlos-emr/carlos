/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.gate;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.form.ClinicalFormService;
import io.github.carlos_emr.carlos.form.ClinicalForms;
import io.github.carlos_emr.carlos.form.Growth0To36FormService;
import io.github.carlos_emr.carlos.form.RehabStudyFormService;
import io.github.carlos_emr.carlos.form.RehabStudyForms;
import io.github.carlos_emr.carlos.form.engine.web.RemovedForms;
import io.github.carlos_emr.carlos.form.web.AnnualAndLabReqFormPageAssembler;
import io.github.carlos_emr.carlos.form.web.BcAr2007FormPageAssembler;
import io.github.carlos_emr.carlos.form.web.BcAr2012FormPageAssembler;
import io.github.carlos_emr.carlos.form.web.BcAr2020FormPageAssembler;
import io.github.carlos_emr.carlos.form.web.BcArClassicFormPageAssembler;
import io.github.carlos_emr.carlos.form.web.BcNewbornFormPageAssembler;
import io.github.carlos_emr.carlos.form.web.BcPerinatalOtherFormPageAssembler;
import io.github.carlos_emr.carlos.form.web.ClinicalPartAFormPageAssembler;
import io.github.carlos_emr.carlos.form.web.ClinicalPartBFormPageAssembler;
import io.github.carlos_emr.carlos.form.web.FormPageRequest;
import io.github.carlos_emr.carlos.form.web.FormPageResolution;
import io.github.carlos_emr.carlos.form.web.FormPageViewModel;
import io.github.carlos_emr.carlos.form.web.FormPageViewModelAssembler;
import io.github.carlos_emr.carlos.form.web.MentalHealthFormPageAssembler;
import io.github.carlos_emr.carlos.form.web.RehabStudyPartAFormPageAssembler;
import io.github.carlos_emr.carlos.form.web.RehabStudyPartBFormPageAssembler;
import io.github.carlos_emr.carlos.form.web.RhAndGrowthFormPageAssembler;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.RequestDispatcher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.springframework.ui.ConcurrentModel;
import org.springframework.ui.Model;
import org.springframework.web.server.ResponseStatusException;

import java.net.MalformedURLException;
import java.net.URI;
import java.net.URL;
import java.util.HashSet;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Who may open the pages of the forms, and what an address without a page answers. What happens when a page refuses while
 * it is drawn is in {@link ViewFormControllerIntegrationTest}.
 *
 * @since 2026-04-15
 */
@Tag("unit")
@Tag("form")
@DisplayName("Pages of the forms")
class ViewFormControllerTest extends CarlosUnitTestBase {

    private final LoggedInInfo user = new LoggedInInfo();
    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final RemovedForms removedForms = mock(RemovedForms.class);
    private final RehabStudyFormService questionnaires = mock(RehabStudyFormService.class);
    private final ClinicalFormService clinicalForms = mock(ClinicalFormService.class);
    private final AnnualAndLabReqFormPageAssembler annualAndLabReq = mock(AnnualAndLabReqFormPageAssembler.class);
    /** The pages that CARLOS is packaged with here. */
    private final Set<String> packaged = new HashSet<>(Set.of("formannual"));
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final Model model = new ConcurrentModel();
    private MockHttpServletRequest request;
    private ViewFormController controller;

    @BeforeEach
    void setUp() {
        registerMock(SecurityInfoManager.class, rights);
        registerMock(RemovedForms.class, removedForms);
        when(rights.isAllowedAccessToPatientRecord(user, 123)).thenReturn(true);
        when(rights.hasPrivilege(user, "_form", "r", "123")).thenReturn(true);
        controller = newController(ViewFormController.class,
                new FormViewVersionValidator(questionnaires, mock(Growth0To36FormService.class), clinicalForms),
                new FormPageViewModelAssembler(
                        questionnaires,
                        annualAndLabReq,
                        mock(BcAr2007FormPageAssembler.class),
                        mock(BcAr2012FormPageAssembler.class),
                        mock(BcAr2020FormPageAssembler.class),
                        mock(BcArClassicFormPageAssembler.class),
                        mock(BcNewbornFormPageAssembler.class),
                        mock(BcPerinatalOtherFormPageAssembler.class),
                        mock(ClinicalPartAFormPageAssembler.class),
                        mock(ClinicalPartBFormPageAssembler.class),
                        mock(MentalHealthFormPageAssembler.class),
                        mock(RehabStudyPartAFormPageAssembler.class),
                        mock(RehabStudyPartBFormPageAssembler.class),
                        mock(RhAndGrowthFormPageAssembler.class)));
        open("formannual");
    }

    private void open(String view) {
        MockServletContext application = new MockServletContext() {
            @Override
            public URL getResource(String path) throws MalformedURLException {
                return packaged.stream().anyMatch(page -> path.equals("/WEB-INF/jsp/form/" + page + ".jsp"))
                        ? URI.create("file:" + path).toURL() : null;
            }
        };
        request = new MockHttpServletRequest(application, "GET", "/form/" + view);
        request.setServletPath("/form/" + view);
        request.setParameter("demographic_no", "123");
    }

    private String show() throws Exception {
        return controller.show(request, response, user, model);
    }

    private void assertRefused(int status) {
        assertThatThrownBy(this::show).isInstanceOfSatisfying(ResponseStatusException.class,
                refusal -> assertThat(refusal.getStatusCode().value()).isEqualTo(status));
    }

    /** The page itself has no Java that could read the record. */
    @Test
    void shouldGiveThePageItsAnswers_forAPageWithoutJava() throws Exception {
        when(questionnaires.load(any(), any(), anyInt(), anyInt())).thenReturn(new Properties());
        packaged.add("formSF36");
        open("formSF36");
        request.setParameter("formId", "0");

        assertThat(show()).isEqualTo("form/formSF36");

        assertThat(model.getAttribute("page")).isInstanceOf(FormPageViewModel.class);
    }

    @Test
    void shouldLeaveModelEmpty_whenFamilyAssemblerReturnsEmpty() throws Exception {
        when(annualAndLabReq.resolve(any(FormPageRequest.class))).thenReturn(Optional.empty());

        assertThat(show()).isEqualTo("form/formannual");

        assertThat(model.asMap()).isEmpty();
        verify(annualAndLabReq).resolve(any(FormPageRequest.class));
    }

    @Test
    void shouldUseDispatchedViewAndBindPageModel_whenAssemblerResolvesTargetView() throws Exception {
        Object fakeModel = new Object();
        when(annualAndLabReq.resolve(any(FormPageRequest.class)))
                .thenReturn(Optional.of(FormPageResolution.ofView("form/formannualfemale", fakeModel)));

        assertThat(show()).isEqualTo("form/formannualfemale");

        assertThat(model.getAttribute("page")).isSameAs(fakeModel);
    }

    @ParameterizedTest
    @ValueSource(strings = {"formbcarpg1namepopup", "formRourke2006intro",
            "formlatelifedisabilityvisualAid1", "formlatelifedisabilityvisualAid2",
            "formlatelifefunctionvisualAid1", "formlatelifefunctionvisualAid2"})
    void shouldRequireGeneralFormReadOnlyForPatientFreeViews_withoutPatientParameters(String view) throws Exception {
        packaged.add(view);
        open(view);
        request.removeParameter("demographic_no");
        assertThatThrownBy(this::show).isInstanceOf(SecurityException.class);

        when(rights.hasPrivilege(user, "_form", "r", null)).thenReturn(true);
        assertThat(show()).isEqualTo("form/" + view);

        request.setParameter("demographicNo", "124");
        assertThatThrownBy(this::show).isInstanceOf(SecurityException.class);
        verify(rights).hasPrivilege(user, "_form", "r", "124");
    }

    @Test
    void shouldRefuseThePageOfAPatient_withoutAPatient() {
        request.removeParameter("demographic_no");

        assertRefused(400);
    }

    @Test
    void shouldRefuseTwoPatients_inOneRequest() {
        request.setParameter("demographicNo", "124");

        assertThatThrownBy(this::show).isInstanceOf(SecurityException.class);
    }

    @Test
    void shouldShowThePage_ofTheAddress() throws Exception {
        assertThat(show()).isEqualTo("form/formannual");
    }

    /** The request of an include keeps the address of the page around it. */
    @Test
    void shouldShowThePageOfTheIncludedAddress_insideAnotherPage() throws Exception {
        request.setServletPath("/WEB-INF/jsp/encounter/FAKE.jsp");
        request.setDispatcherType(DispatcherType.INCLUDE);
        request.setAttribute(RequestDispatcher.INCLUDE_SERVLET_PATH, "/form/formannual");

        assertThat(show()).isEqualTo("form/formannual");
    }

    @ParameterizedTest
    @ValueSource(strings = {"doesNotExist", "eCARES/sections/info", "formchf"})
    void shouldAnswer404_withoutAPage(String view) {
        open(view);

        assertRefused(404);
    }

    @Test
    void shouldExplainInsteadOf404_whenTheOriginalPageOfAKnownFormWasRemoved() throws Exception {
        open("formchf");
        when(removedForms.explainPage(request, response, "/form/formchf", true)).thenReturn(true);

        assertThat(show()).isNull();
    }

    @Test
    void shouldCheckTheAccess_beforeExplainingARemovedPage() {
        open("formchf");
        when(rights.hasPrivilege(user, "_form", "r", "123")).thenReturn(false);

        assertThatThrownBy(this::show).isInstanceOf(SecurityException.class);

        verifyNoInteractions(removedForms);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "0", "FAKE"})
    void shouldReturn404WithoutAnExplanation_whenARemovedPageNamesNoPatient(String patient) {
        open("formchf");
        request.removeParameter("demographic_no");
        if (patient != null) {
            request.setParameter("demographic_no", patient);
        }

        assertRefused(404);

        verifyNoInteractions(removedForms);
    }

    @Test
    void shouldRefuseBeforeRendering_whenATypedFormPageNamesAnotherPatientsVersion() {
        when(questionnaires.load(any(), any(), anyInt(), anyInt())).thenReturn(new Properties());
        packaged.add("formSF36");
        open("formSF36");
        request.setParameter("formId", "44");
        SecurityException refusal = new SecurityException("missing required sec object (_form)");
        doThrow(refusal).when(questionnaires).requireReadable(user,
                RehabStudyForms.forFormClass("SF36").orElseThrow(), 123, 44);

        assertThatThrownBy(this::show).isSameAs(refusal);
    }

    /** The original writer would refuse the answers, so an empty page must not ask for them. */
    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "0", " 0 "})
    void shouldNotOfferAnEmptyOriginalPage_afterItsInstalledFormWasRemoved(String record) throws Exception {
        if (record != null) {
            request.setParameter("formId", record);
        }
        when(removedForms.explainUninstalled(request, response, "/form/formannual")).thenReturn(true);

        assertThat(show()).isNull();

        verify(removedForms).explainUninstalled(request, response, "/form/formannual");
        if ("0".equals(record)) {
            verify(clinicalForms).requireReadable(user, ClinicalForms.forView("formannual").orElseThrow(), 123, 0);
        } else {
            verifyNoInteractions(clinicalForms);
        }
    }

    @Test
    void shouldStillShowASavedRecordInItsOriginalPage_afterTheInstalledFormWasRemoved() throws Exception {
        request.setParameter("formId", "44");
        when(removedForms.explainUninstalled(any(), any(), any())).thenReturn(true);

        assertThat(show()).isEqualTo("form/formannual");

        verify(clinicalForms).requireReadable(user, ClinicalForms.forView("formannual").orElseThrow(), 123, 44);
        verifyNoInteractions(removedForms);
    }

    @Test
    void shouldRefuse_withoutTheRightToReadForms() {
        when(rights.hasPrivilege(user, "_form", "r", "123")).thenReturn(false);

        assertThatThrownBy(this::show).isInstanceOf(SecurityException.class).hasMessageContaining("_form");
    }

    /** The print of a chart includes the pages while it answers a POST. */
    @ParameterizedTest
    @ValueSource(strings = {"GET", "POST"})
    void shouldAnswerBothMethods_forAPage(String method) throws Exception {
        packaged.clear();
        try (PageServletFixture pages = PageServletFixture.with(rights, ViewFormController.class, () -> controller)) {
            MockHttpServletRequest asked = pages.signedIn(method, "/form/formannual");

            assertThat(pages.send(asked).getStatus()).isEqualTo(404);
        }
        assertThat(ViewFormController.class.getDeclaredMethods())
                .anyMatch(handler -> handler.isAnnotationPresent(GetOrPostMapping.class));
    }
}
