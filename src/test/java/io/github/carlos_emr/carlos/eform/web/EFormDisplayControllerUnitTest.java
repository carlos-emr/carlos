/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.eform.web;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("eform")
class EFormDisplayControllerUnitTest extends CarlosUnitTestBase {

    private static final String NEW_FORM = "/eform/efmformadd_data";
    private static final String STORED_FORM = "/eform/efmshowform_data";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final EFormDataDao storedForms = mock(EFormDataDao.class);
    private final EFormData form = new EFormData();
    private PageServletFixture pages;

    @BeforeEach
    void open() {
        when(rights.hasPrivilege(any(), eq("_eform"), any(), isNull())).thenReturn(true);
        when(rights.hasPrivilege(any(), eq("_eform"), any(), eq("123"))).thenReturn(true);
        when(rights.isAllowedAccessToPatientRecord(any(), eq(123))).thenReturn(true);
        form.setDemographicId(123);
        when(storedForms.find(Integer.valueOf(12))).thenReturn(form);
        when(storedForms.find((Object) 12)).thenReturn(form);
        pages = PageServletFixture.with(rights, EFormDisplayController.class, () -> new EFormDisplayController(storedForms, rights));
    }

    @AfterEach
    void close() {
        pages.close();
    }

    /** @param values names and values in turn; a name with the value null is left out */
    private MockHttpServletResponse get(String address, String... values) throws Exception {
        MockHttpServletRequest request = pages.signedIn("GET", address);
        for (int i = 0; i < values.length; i += 2) {
            if (values[i + 1] != null) {
                request.addParameter(values[i], values[i + 1]);
            }
        }
        return pages.send(request);
    }

    private static void assertRefused(MockHttpServletResponse response, int status) {
        assertThat(response.getStatus()).isEqualTo(status);
        assertThat(response.getForwardedUrl()).isNotEqualTo("/WEB-INF/jsp/eform/efmshowform_data.jsp")
                .isNotEqualTo("/WEB-INF/jsp/eform/efmformadd_data.jsp");
    }

    @Test
    void shouldShowANewForm_forAPatientTheUserMayOpen() throws Exception {
        assertThat(get(NEW_FORM, "fid", "7", "demographic_no", "123").getForwardedUrl())
                .isEqualTo("/WEB-INF/jsp/eform/efmformadd_data.jsp");
    }

    @Test
    void shouldRefuseANewForm_withoutTheRight() throws Exception {
        when(rights.hasPrivilege(any(), eq("_eform"), eq("w"), isNull())).thenReturn(false);
        assertRefused(get(NEW_FORM, "fid", "7", "demographic_no", "123"), 403);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"0", "-1", "abc", "0123"})
    void shouldAnswer400ToANewForm_withoutAPatient(String patient) throws Exception {
        assertRefused(get(NEW_FORM, "fid", "7", "demographic_no", patient), 400);
    }

    @Test
    void shouldRefuseANewForm_forAnotherPatient() throws Exception {
        assertRefused(get(NEW_FORM, "fid", "7", "demographic_no", "124"), 403);
    }

    @ParameterizedTest
    @CsvSource({"demographic_no, 123", "demographicNo, 123", "demographicId, 123", "other, 9"})
    void shouldShowAStoredForm_forItsPatient(String parameter, String patient) throws Exception {
        assertThat(get(STORED_FORM, "fdid", "12", parameter, patient).getForwardedUrl())
                .isEqualTo("/WEB-INF/jsp/eform/efmshowform_data.jsp");
    }

    @ParameterizedTest
    @ValueSource(strings = {"demographic_no", "demographicNo", "demographicId"})
    void shouldRefuseAStoredForm_forAnotherPatientThanItsOwn(String parameter) throws Exception {
        assertRefused(get(STORED_FORM, "fdid", "12", parameter, "124"), 403);
    }

    @Test
    void shouldRefuseAStoredForm_ofARestrictedPatient() throws Exception {
        when(rights.isAllowedAccessToPatientRecord(any(), eq(123))).thenReturn(false);
        assertRefused(get(STORED_FORM, "fdid", "12"), 403);
    }

    @Test
    void shouldRefuseAStoredForm_withoutTheRight() throws Exception {
        when(rights.hasPrivilege(any(), eq("_eform"), eq("r"), isNull())).thenReturn(false);
        assertRefused(get(STORED_FORM, "fdid", "12"), 403);
        verifyNoInteractions(storedForms);
    }

    @ParameterizedTest
    @CsvSource({"doctor, false, 403", "doctor, true, 200", "' nurse ', false, 403", "null, false, 200", "' ', false, 200"})
    void shouldAskForTheRole_ofAFormThatHasOne(String role, boolean granted, int status) throws Exception {
        form.setRoleType(role);
        when(rights.hasPrivilege(any(), eq("_eform.doctor"), eq("r"), isNull())).thenReturn(granted);
        assertThat(get(STORED_FORM, "fdid", "12").getStatus()).isEqualTo(status);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"0", "-1", "012", "abc", "99999999999"})
    void shouldAnswer400_withoutAReadableNumber(String fdid) throws Exception {
        assertRefused(get(STORED_FORM, "fdid", fdid), 400);
        verifyNoInteractions(storedForms);
    }

    @Test
    void shouldAnswer404_forAFormWithoutAPatientOrNone() throws Exception {
        assertRefused(get(STORED_FORM, "fdid", "13"), 404);
        form.setDemographicId(0);
        assertRefused(get(STORED_FORM, "fdid", "12"), 404);
        form.setDemographicId(null);
        assertRefused(get(STORED_FORM, "fdid", "12"), 404);
    }

    @Test
    void shouldShowTheFormOfTheLibrary_onlyWithoutAStoredOne() throws Exception {
        assertThat(get(STORED_FORM, "fid", "7").getForwardedUrl()).isEqualTo("/WEB-INF/jsp/eform/efmshowform_data.jsp");
        assertThat(get(STORED_FORM, "fid", "7", "fdid", "").getStatus()).isEqualTo(200);
        assertRefused(get(STORED_FORM, "fid", "7", "fdid", "12"), 400);
        verifyNoInteractions(storedForms);
    }
}
