/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.eform.actions;

import java.util.function.Consumer;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.EFormDao;
import io.github.carlos_emr.carlos.commn.model.EForm;
import io.github.carlos_emr.carlos.eform.EFormNotice;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * {@link OpenEFormByNameController}: the route an eForm uses to chain to another eForm by name.
 *
 * <p>The OSCAR 19 "Rourke Baby Record" replaces its own window with this route straight after Sign
 * &amp; Save. The cases that used to end on an unmapped redirect, and so a bare 404 that read as a
 * failed save, must now be answered with the explanatory page.</p>
 */
@Tag("unit")
@Tag("eform")
@DisplayName("OpenEFormByNameController")
class OpenEFormByNameControllerUnitTest extends CarlosUnitTestBase {

    private static final String ROUTE = "/carlos/eform/efmOpenEformByName.do";

    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final EFormDao eformDao = mock(EFormDao.class);
    private final MockHttpServletRequest request = new MockHttpServletRequest("GET", ROUTE);
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final LoggedInInfo login = new LoggedInInfo();

    @BeforeEach
    void setUp() {
        // The action fetches both through SpringUtils; the base answers those lookups.
        registerMock(SecurityInfoManager.class, security);
        registerMock(EFormDao.class, eformDao);
        request.setContextPath("/carlos");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);
        when(security.hasPrivilege(login, "_eform", "w", null)).thenReturn(true);
    }

    /** Runs the action against the request and response it reads statically, then hands over its result. */
    private void execute(Consumer<String> assertions) throws Exception {
        try (MockedStatic<CurrentRequest> servlet = mockStatic(CurrentRequest.class)) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            servlet.when(CurrentRequest::getResponse).thenReturn(response);

            assertions.accept(newController(OpenEFormByNameController.class).execute());
        }
    }

    private void installForm(String name, int fid) {
        EForm form = mock(EForm.class);
        when(form.getId()).thenReturn(fid);
        when(eformDao.findByName(name)).thenReturn(form);
    }

    @Test
    @DisplayName("should redirect to a new instance of the named form for the patient")
    void shouldRedirectToNewFormInstance_whenFormAndPatientAreKnown() throws Exception {
        installForm("NDDS 4 Months", 7);
        request.setParameter("eform_name", "NDDS 4 Months");
        request.setParameter("demographic_no", "42");

        execute(result -> {
            // NONE, not null: the redirect is the whole response.
            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(response.getRedirectedUrl())
                    .isEqualTo("/carlos/eform/efmformadd_data?fid=7&demographic_no=42");
            assertThat(request.getAttribute(EFormNotice.MESSAGE_KEY)).isNull();
        });
    }

    @Test
    @DisplayName("should answer with the explanatory page, not an unmapped redirect, when no form has that name")
    void shouldAnswerNotFoundPage_whenNoFormHasThatName() throws Exception {
        request.setParameter("eform_name", "Summary Report: Well Baby Visit");
        request.setParameter("demographic_no", "42");

        execute(result -> {
            assertThat(result).isEqualTo(OpenEFormByNameController.NOTICE);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
            assertThat(response.getRedirectedUrl()).isNull();
            // setStatus, not sendError: the container's error page must not replace the explanation.
            assertThat(response.getErrorMessage()).isNull();
            assertThat(request.getAttribute(EFormNotice.MESSAGE_KEY))
                    .isEqualTo(OpenEFormByNameController.NOT_INSTALLED_KEY);
            assertThat(request.getAttribute(EFormNotice.DETAIL))
                    .isEqualTo("Summary Report: Well Baby Visit");
            assertThat(request.getAttribute(EFormNotice.TITLE_KEY)).isEqualTo("eform.openByName.title");
            // The route is reached seconds after Sign & Save: the page must say the save stands.
            assertThat(request.getAttribute(EFormNotice.ADVICE_KEY)).isEqualTo("eform.openByName.alreadySaved");
        });
    }

    @ParameterizedTest(name = "eform_name \"{0}\"")
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    @DisplayName("should answer 400 with the page, looking nothing up, when no form name is given")
    void shouldAnswerBadRequestPage_whenFormNameIsBlank(String formName) throws Exception {
        if (formName != null) {
            request.setParameter("eform_name", formName);
        }
        request.setParameter("demographic_no", "42");

        execute(result -> {
            assertThat(result).isEqualTo(OpenEFormByNameController.NOTICE);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
            assertThat(response.getRedirectedUrl()).isNull();
            assertThat(request.getAttribute(EFormNotice.MESSAGE_KEY))
                    .isEqualTo(OpenEFormByNameController.NO_FORM_NAME_KEY);
            assertThat(request.getAttribute(EFormNotice.DETAIL)).isNull();
            verifyNoInteractions(eformDao);
        });
    }

    @ParameterizedTest(name = "demographic_no \"{0}\"")
    @NullAndEmptySource
    @ValueSource(strings = {"abc", "12x", "4 2", "99999999999", "0", "-3", "042", "+42"})
    @DisplayName("should answer 400 with the page when the patient is missing or not a positive whole number")
    void shouldAnswerBadRequestPage_whenPatientIsMissingOrNotANumber(String demographicNo) throws Exception {
        installForm("NDDS 4 Months", 7);
        request.setParameter("eform_name", "NDDS 4 Months");
        if (demographicNo != null) {
            request.setParameter("demographic_no", demographicNo);
        }

        execute(result -> {
            assertThat(result).isEqualTo(OpenEFormByNameController.NOTICE);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
            assertThat(response.getRedirectedUrl()).isNull();
            assertThat(request.getAttribute(EFormNotice.MESSAGE_KEY))
                    .isEqualTo(OpenEFormByNameController.NO_PATIENT_KEY);
            assertThat(request.getAttribute(EFormNotice.DETAIL))
                    .isEqualTo("NDDS 4 Months");
        });
    }

    @Test
    @DisplayName("should refuse a caller without eForm write before looking any form up")
    void shouldRefuse_whenEformWriteIsNotHeld() {
        when(security.hasPrivilege(login, "_eform", "w", null)).thenReturn(false);
        request.setParameter("eform_name", "NDDS 4 Months");
        request.setParameter("demographic_no", "42");

        assertThatThrownBy(() -> execute(result -> { }))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_eform)");

        verifyNoInteractions(eformDao);
        assertThat(response.getRedirectedUrl()).isNull();
    }
}
