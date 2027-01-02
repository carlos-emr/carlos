/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software; you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation; either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.gate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.dao.EncounterFormDao;
import io.github.carlos_emr.carlos.commn.model.EncounterForm;
import io.github.carlos_emr.carlos.form.ClinicalForm;
import io.github.carlos_emr.carlos.form.ClinicalFormService;
import io.github.carlos_emr.carlos.form.FrmController;
import io.github.carlos_emr.carlos.form.FrmCounsellorAssessmentRecord;
import io.github.carlos_emr.carlos.form.FrmDischargeSummaryRecord;
import io.github.carlos_emr.carlos.form.FrmRecordFactory;
import io.github.carlos_emr.carlos.form.LegacyFormRecordService;
import io.github.carlos_emr.carlos.form.data.FrmData;
import io.github.carlos_emr.carlos.form.engine.availability.FormAccess;
import io.github.carlos_emr.carlos.form.engine.catalog.FormCatalog;
import io.github.carlos_emr.carlos.form.engine.catalog.SiteForms;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.Registration;
import io.github.carlos_emr.carlos.form.engine.store.RecordDirectory;
import io.github.carlos_emr.carlos.form.engine.web.FormAudit;
import io.github.carlos_emr.carlos.form.engine.web.FormExplanation;
import io.github.carlos_emr.carlos.form.engine.web.NativeFormAddressFilter;
import io.github.carlos_emr.carlos.form.engine.web.NativeFormRouter;
import io.github.carlos_emr.carlos.form.engine.web.RemovedForms;
import io.github.carlos_emr.carlos.form.pageUtil.FormForwardController;
import io.github.carlos_emr.carlos.form.pageUtil.FormForwardNamedController;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.net.MalformedURLException;
import java.net.URI;
import java.net.URL;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedConstruction;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;

/**
 * Verifies that retired legacy form URLs, shortcuts, and save endpoints fall back to audited
 * {@link RemovedForms} HTTP 503 explanations when no native package is installed, redirect to
 * {@code /form/native} when a package claims the route, and preserve 404/400 for unknown forms.
 *
 * @since 2027-01-02
 */
@Tag("integration")
@Tag("form")
@DisplayName("Retired legacy form fallback routing")
class RetiredFormsFallbackIntegrationTest extends CarlosUnitTestBase {

    private static final String RAW_MARKER = "FAKE_RAW_SENTINEL";
    private static final String UNAVAILABLE_JSP = "/WEB-INF/jsp/form/engine/unavailable.jsp";

    private SecurityInfoManager rights;
    private EncounterFormDao encounterFormDao;
    private RecordDirectory recordDirectory;
    private FormCatalog catalog;
    private PageServletFixture pages;

    @BeforeEach
    void setUp() {
        rights = mock(SecurityInfoManager.class);
        encounterFormDao = mock(EncounterFormDao.class);
        recordDirectory = mock(RecordDirectory.class);
        catalog = mock(FormCatalog.class);
        ClinicalFormService clinicalFormService = mock(ClinicalFormService.class);
        FormAccess formAccess = mock(FormAccess.class);
        FormAccess.Chart chart = mock(FormAccess.Chart.class);

        when(rights.hasPrivilege(any(LoggedInInfo.class), eq("_form"), eq(SecurityInfoManager.READ), eq("1")))
                .thenReturn(true);
        when(rights.hasPrivilege(any(LoggedInInfo.class), eq("_form"), eq(SecurityInfoManager.READ), isNull()))
                .thenReturn(true);
        when(rights.hasPrivilege(any(LoggedInInfo.class), eq("_form"), eq(SecurityInfoManager.WRITE), eq("1")))
                .thenReturn(true);
        when(rights.hasPrivilege(any(LoggedInInfo.class), eq("_form"), eq(SecurityInfoManager.WRITE), isNull()))
                .thenReturn(true);
        when(rights.hasPrivilege(any(LoggedInInfo.class), eq("_eChart"), eq(SecurityInfoManager.READ), isNull()))
                .thenReturn(true);
        when(rights.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(1))).thenReturn(true);

        when(formAccess.chart(any(LoggedInInfo.class), anyInt())).thenReturn(chart);
        when(chart.readable(Registration.FORM)).thenReturn(true);
        when(recordDirectory.sources()).thenReturn(List.of());
        when(catalog.active()).thenReturn(Map.of());
        when(catalog.problems()).thenReturn(List.of());

        EncounterForm bcar2012 = new EncounterForm();
        bcar2012.setFormName("BCAR 2012");
        bcar2012.setFormValue("../form/formbcar2012.jsp?demographic_no=");
        bcar2012.setFormTable("formBCAR2012");
        bcar2012.setDisplayOrder(1);
        when(encounterFormDao.findAll()).thenReturn(List.of(bcar2012));

        RemovedForms removedForms = new RemovedForms(encounterFormDao, recordDirectory, formAccess, new FormAudit());

        registerMock(SecurityInfoManager.class, rights);
        registerMock(DemographicManager.class, mock(DemographicManager.class));
        registerMock(DemographicExtDao.class, mock(DemographicExtDao.class));
        registerMock(ClinicalFormService.class, clinicalFormService);
        registerMock(FormViewVersionValidator.class, new FormViewVersionValidator(clinicalFormService));
        registerMock(RemovedForms.class, removedForms);
        registerMock(LegacyFormRecordService.class, mock(LegacyFormRecordService.class));

        pages = PageServletFixture.withRegisteredMocks(
                ViewFormController.class,
                RetiredFormController.class,
                FormForwardController.class,
                FormForwardNamedController.class,
                FrmController.class);
    }

    @AfterEach
    void tearDown() {
        if (pages != null) {
            pages.close();
        }
    }

    @Test
    void shouldRedirectToNativeForm_whenPackageClaimsRetiredRoute() throws Exception {
        FormPlan plan = mock(FormPlan.class);
        Registration registration = mock(Registration.class);
        when(plan.id()).thenReturn("fake-bcar-2012");
        when(plan.registration()).thenReturn(registration);
        when(registration.parameters()).thenReturn(Map.of());
        when(catalog.active()).thenReturn(Map.of("fake-bcar-2012", plan));
        when(catalog.route(eq("/form/formbcar2012"), any()))
                .thenReturn(Optional.of(new FormCatalog.Route(plan, "main", null, null, null, null)));

        NativeFormRouter router = new NativeFormRouter(catalog, encounterFormDao);
        NativeFormAddressFilter filter = new NativeFormAddressFilter(router, new FormAudit());
        MockHttpServletRequest request = pages.signedIn("GET", "/form/formbcar2012");
        request.setParameter("demographic_no", "1");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertThat(response.getStatus()).isEqualTo(302);
        assertThat(response.getRedirectedUrl())
                .isEqualTo("/carlos/form/native?form=fake-bcar-2012&demographic_no=1&entry=main");
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(chain.getRequest()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "/form/formbcar2012",
            "/form/BCAR2020",
            "/form/SetupForm",
            "/form/formlabreq10",
            "/form/createpdf",
            "/formBPMH"
    })
    void shouldReturn503ExplanationAndAudit_forRetiredLegacyGetsWithoutPackage(String path) throws Exception {
        NativeFormRouter router = new NativeFormRouter(catalog, encounterFormDao);
        NativeFormAddressFilter filter = new NativeFormAddressFilter(router, new FormAudit());
        MockHttpServletRequest request = pages.signedIn("GET", path);
        request.setParameter("demographic_no", "1");
        request.setParameter("extra", RAW_MARKER);
        MockFilterChain chain = new MockFilterChain();
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, chain);
        assertThat(chain.getRequest()).isSameAs(request);

        pages.send(request, response);

        assertUnavailableExplained(request, response, "1");
    }

    @Test
    void shouldReturn503ExplanationAndAudit_forRetiredForwardShortcutName() throws Exception {
        try (MockedConstruction<FrmData> ignored = mockConstruction(FrmData.class,
                (forms, context) -> when(forms.getShortcutFormValue("1", "BCAR 2012"))
                        .thenReturn(new String[] {"../form/formbcar2012.jsp?demographic_no=", "0"}))) {
            MockHttpServletRequest request = pages.signedIn("GET", "/form/forwardshortcutname");
            request.setParameter("demographic_no", "1");
            request.setParameter("formname", "BCAR 2012");
            request.setParameter("extra", RAW_MARKER);

            MockHttpServletResponse response = pages.send(request);

            assertUnavailableExplained(request, response, "1");
        }
    }

    @Test
    void shouldReturn503ExplanationAndAudit_forRetiredForwardName() throws Exception {
        MockHttpServletRequest request = pages.signedIn("GET", "/form/forwardname");
        request.setParameter("demographic_no", "1");
        request.setParameter("form_link", "formbcar2012");
        request.setParameter("extra", RAW_MARKER);

        MockHttpServletResponse response = pages.send(request);

        assertUnavailableExplained(request, response, "1");
    }

    @ParameterizedTest
    @CsvSource({
            "/form/SaveForm, form_class, BCAR2012, demographic_no",
            "/form/BCAR2020Save, extra, " + RAW_MARKER + ", demographicNo",
            "/form/SubmitForm, value(formName), " + RAW_MARKER + ", demographic_no",
            "/form/RHPrevention, extra, " + RAW_MARKER + ", demographic_no",
            "/formBPMHSave, extra, " + RAW_MARKER + ", demographic_no"
    })
    void shouldReturn503ExplanationAndAudit_forRetiredLegacyPostsWithoutPackage(
            String path, String paramName, String paramValue, String patientParam) throws Exception {
        MockHttpServletRequest request = pages.signedIn("POST", path);
        request.setParameter(patientParam, "1");
        request.setParameter(paramName, paramValue);
        request.setParameter("note", RAW_MARKER);

        MockHttpServletResponse response = pages.send(request);

        assertUnavailableExplained(request, response, "1");
    }

    @Test
    void shouldRequireReadPrivilegeOnly_forRetiredCreatePdfPost() throws Exception {
        when(rights.hasPrivilege(any(LoggedInInfo.class), eq("_form"), eq(SecurityInfoManager.WRITE), eq("1")))
                .thenReturn(false);
        when(rights.hasPrivilege(any(LoggedInInfo.class), eq("_form"), eq(SecurityInfoManager.WRITE), isNull()))
                .thenReturn(false);
        MockHttpServletRequest request = pages.signedIn("POST", "/form/createpdf");
        request.setParameter("demographic_no", "1");
        request.setParameter("extra", RAW_MARKER);

        MockHttpServletResponse response = pages.send(request);

        assertUnavailableExplained(request, response, "1");
    }

    @Test
    void shouldReturn404WithoutAudit_forUnknownFormGet() throws Exception {
        MockHttpServletRequest request = pages.signedIn("GET", "/form/doesNotExist");
        request.setParameter("demographic_no", "1");

        MockHttpServletResponse response = pages.send(request);

        assertThat(response.getStatus()).isEqualTo(404);
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldReturn400WithoutEchoOrAudit_forUnknownFormClassOnSaveForm() throws Exception {
        MockHttpServletRequest request = pages.signedIn("POST", "/form/SaveForm");
        request.setParameter("demographic_no", "1");
        request.setParameter("form_class", "NoSuchForm");

        MockHttpServletResponse response = pages.send(request);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getErrorMessage()).doesNotContain("NoSuchForm");
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldResolveKeptRoutesAndClinicalForms_whileRetiringLegacyPaths() throws Exception {
        Set<String> keptWildcardViews = Set.of(
                "formselect",
                "formDischargeSummary",
                "formDischargeSummaryPrint",
                "formcounsellorassessment",
                "formreceptionassessment");
        MockServletContext context = new MockServletContext() {
            @Override
            public URL getResource(String path) throws MalformedURLException {
                return keptWildcardViews.stream()
                        .anyMatch(view -> path.equals("/WEB-INF/jsp/form/" + view + ".jsp"))
                        ? URI.create("file:" + path).toURL()
                        : null;
            }
        };

        for (String view : keptWildcardViews) {
            assertThat(FormViewRoutes.pageOf(view, context)).isEqualTo("form/" + view);
            assertThat(FormViewRoutes.resolveActionPath("/form/" + view + ".jsp?demographic_no="))
                    .isEqualTo("/form/" + view + "?demographic_no=");
            assertThat(FormViewRoutes.isOriginalView("form/" + view)).isTrue();
            assertThat(FormViewRoutes.isRetiredActionPath("/form/" + view)).isFalse();
        }
        assertThat(FormViewRoutes.resolveActionPath("/form/formXmlUpload.jsp")).isEqualTo("/form/formXmlUpload");
        assertThat(FormViewRoutes.resolveActionPath("/form/forwardshortcutname.jsp"))
                .isEqualTo("/form/forwardshortcutname");
        assertThat(FormViewRoutes.resolveActionPath("/form/forwardname.jsp")).isEqualTo("/form/forwardname");
        assertThat(FormViewRoutes.resolveActionPath("/billing/CA/BC/viewformwcb.do"))
                .isEqualTo("/billing/CA/BC/viewformwcb");

        assertThat(FormViewRoutes.resolveActionPath("/form/SetupForm.do?formName=VTForm")).isNull();
        assertThat(FormViewRoutes.resolveActionPath("/form/pharmaForms/formBPMH.jsp")).isNull();
        assertThat(FormViewRoutes.resolveActionPath("/formBPMH.do?demographic_no=")).isNull();
        assertThat(FormViewRoutes.resolveActionPath("/form/formbcar2012.jsp")).isNull();
        assertThat(FormViewRoutes.isRetiredActionPath("/formBPMH")).isTrue();
        assertThat(FormViewRoutes.isRetiredActionPath("/form/BCAR2020")).isTrue();
        assertThat(FormViewRoutes.isRetiredActionPath("/form/SetupForm")).isTrue();
        assertThat(FormViewRoutes.isRetiredActionPath("/form/createpdf")).isTrue();
        assertThat(FormViewRoutes.isOriginalView("form/doesNotExist")).isFalse();

        EncounterForm bpmh = new EncounterForm();
        bpmh.setFormName("BPMH");
        bpmh.setFormValue("../formBPMH.do?demographic_no=");
        bpmh.setFormTable("formBPMH");
        bpmh.setDisplayOrder(1);
        assertThat(new SiteForms(List.of(bpmh)).rows().getFirst().external()).isFalse();

        NativeFormRouter router = new NativeFormRouter(catalog, encounterFormDao);
        assertThat(router.claim("/form/native", Map.of())).isEmpty();
        assertThat(router.claim("/form/nativeHistory", Map.of())).isEmpty();

        FrmRecordFactory factory = new FrmRecordFactory();
        assertThat(FrmRecordFactory.ALLOWED_FORM_CLASSES)
                .containsExactlyInAnyOrder("CounsellorAssessment", "DischargeSummary", "ReceptionAssessment");
        assertThat(FrmRecordFactory.RETIRED_FORM_CLASSES).hasSize(53);
        assertThat(FrmRecordFactory.RETIRED_FORM_CLASSES).doesNotContainAnyElementsOf(FrmRecordFactory.ALLOWED_FORM_CLASSES);
        assertThat(factory.factory("CounsellorAssessment")).isInstanceOf(FrmCounsellorAssessmentRecord.class);
        assertThat(factory.factory("DischargeSummary")).isInstanceOf(FrmDischargeSummaryRecord.class);
        assertThat(factory.factory("ReceptionAssessment")).isInstanceOf(ClinicalForm.class);
        assertThat(factory.factory("BCAR2012")).isNull();
        assertThat(FrmRecordFactory.isRetired("BCAR2012")).isTrue();
        assertThat(FrmRecordFactory.isRetired(null)).isFalse();
    }

    private void assertUnavailableExplained(
            MockHttpServletRequest request, MockHttpServletResponse response, String patient) {
        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(response.getForwardedUrl()).isEqualTo(UNAVAILABLE_JSP);
        assertThat(response.getErrorMessage()).isNull();
        assertThat(request.getAttribute("page")).isInstanceOf(FormExplanation.class);
        FormExplanation explanation = (FormExplanation) request.getAttribute("page");
        assertThat(explanation.status()).isEqualTo(503);
        assertThat(explanation.title()).doesNotContain(RAW_MARKER);
        assertThat(explanation.text()).doesNotContain(RAW_MARKER);
        assertThat(explanation.form() == null || !explanation.form().contains(RAW_MARKER)).isTrue();
        logActionMock.verify(() -> LogAction.addLog(
                any(LoggedInInfo.class),
                eq(LogConst.REFUSED),
                eq(LogConst.CON_FORM),
                isNull(),
                eq(patient),
                argThat(data -> data.contains("outcome=unavailable")
                        && data.contains("detail=removed")
                        && !data.contains(RAW_MARKER))));
    }
}
