/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License, version 3 or any later version.
 */
package io.github.carlos_emr.carlos.eform;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("APCache lookup parameter resolver")
@Tag("unit")
@Tag("fast")
@Tag("eform")
class ApCacheLookupParameterResolverUnitTest extends CarlosUnitTestBase {

    @Test
    @DisplayName("should resolve the form id from the add/edit viewer's plain parameter")
    void shouldResolveFid_fromPlainParameter() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("fid", "12");

        assertThat(ApCacheLookupParameterResolver.resolveFid(request, mock(EFormDataDao.class))).isEqualTo("12");
    }

    @Test
    @DisplayName("should resolve the form id from the save result view's efm-prefixed parameter")
    void shouldResolveFid_fromEfmPrefixedParameter() {
        // The form action EForm writes is addEForm?efmfid=..&efmdemographic_no=..&efmprovider_no=..,
        // so this is the only spelling a post-save lookup carries.
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("efmfid", "12");
        request.setParameter("efmdemographic_no", "1");
        request.setParameter("efmprovider_no", "999998");
        EFormDataDao savedForms = mock(EFormDataDao.class);

        assertThat(ApCacheLookupParameterResolver.resolveFid(request, savedForms)).isEqualTo("12");
        assertThat(ApCacheLookupParameterResolver.resolveDemographicNo(request, savedForms)).isEqualTo("1");
    }

    @Test
    @DisplayName("should prefer the plain form id when both spellings are present")
    void shouldPreferPlainFid_whenBothPresent() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("fid", "12");
        request.setParameter("efmfid", "34");

        assertThat(ApCacheLookupParameterResolver.resolveFid(request, mock(EFormDataDao.class))).isEqualTo("12");
    }

    @Test
    @DisplayName("should refuse a form id that is not all digits under either spelling")
    void shouldReturnNullFid_whenNotNumeric() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("fid", "12; drop table");
        request.setParameter("efmfid", "");

        assertThat(ApCacheLookupParameterResolver.resolveFid(request, mock(EFormDataDao.class))).isNull();
    }

    @Test
    @DisplayName("should fall through to a numeric efm-prefixed form id when the plain one is malformed")
    void shouldResolveFid_fromEfmPrefixedParameterWhenPlainMalformed() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("fid", "abc");
        request.setParameter("efmfid", "7");

        assertThat(ApCacheLookupParameterResolver.resolveFid(request, mock(EFormDataDao.class))).isEqualTo("7");
    }

    @Test
    @DisplayName("should resolve no patient when neither spelling is present or non-blank")
    void shouldReturnNullDemographicNo_whenAbsent() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("fid", "12");
        request.setParameter("demographic_no", "  ");

        assertThat(ApCacheLookupParameterResolver.resolveDemographicNo(request, mock(EFormDataDao.class))).isNull();
    }

    @Test
    @DisplayName("should resolve no patient when the page sends its missing patient as the text null")
    void shouldReturnNullDemographicNo_whenThePageSendsTheTextNull() {
        // APCache.js builds demographic_no from encodeURIComponent(demographicNo), which is "null" for a form
        // opened without a patient. The lookup then runs as it does with no patient parameter at all.
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("fid", "12");
        request.setParameter("demographic_no", "null");

        assertThat(ApCacheLookupParameterResolver.resolveDemographicNo(request, mock(EFormDataDao.class))).isNull();
    }

    @Test
    @DisplayName("should read the save result's patient when the page sends its own as the text null")
    void shouldReadTheSaveResultsPatient_whenThePageSendsTheTextNull() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("efmfid", "12");
        request.setParameter("demographic_no", "null");
        request.setParameter("efmdemographic_no", "2");

        assertThat(ApCacheLookupParameterResolver.resolveDemographicNo(request, mock(EFormDataDao.class))).isEqualTo("2");
    }

    @Test
    @DisplayName("should prefer the plain patient parameter when both spellings are present")
    void shouldPreferPlainDemographicNo_whenBothPresent() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("demographic_no", "1");
        request.setParameter("efmdemographic_no", "2");

        assertThat(ApCacheLookupParameterResolver.resolveDemographicNo(request, mock(EFormDataDao.class))).isEqualTo("1");
    }

    /** A saved form row of form 12 for patient 101, as a reopened form's fdid names it. */
    private EFormDataDao savedFormRow(int fdid) {
        EFormDataDao savedForms = createAndRegisterMock(EFormDataDao.class);
        EFormData saved = new EFormData();
        saved.setFormId(12);
        saved.setDemographicId(101);
        when(savedForms.find((Object) fdid)).thenReturn(saved);
        return savedForms;
    }

    @Test
    @DisplayName("should read the form and patient from the saved row when a reopened form sends only fdid")
    void shouldResolveFormAndPatient_fromTheSavedFormRow() {
        // A form reopened from the chart is efmshowform_data?fdid=..&appointment=..&parentAjaxId=..,
        // and APCache.js forwards that query with every lookup.
        EFormDataDao savedForms = savedFormRow(345);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("oscarAPCacheLookupType", "medications");
        request.setParameter("key", "medications");
        request.setParameter("fdid", "345");
        request.setParameter("appointment", "0");
        request.setParameter("parentAjaxId", "eforms");

        assertThat(ApCacheLookupParameterResolver.resolveFid(request, savedForms)).isEqualTo("12");
        assertThat(ApCacheLookupParameterResolver.resolveDemographicNo(request, savedForms)).isEqualTo("101");
    }

    @Test
    @DisplayName("should take the patient from the saved row, not from a patient named alongside its fdid")
    void shouldIgnoreQueryPatient_whenTheFormComesFromTheSavedRow() {
        EFormDataDao savedForms = savedFormRow(345);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("fdid", "345");
        request.setParameter("demographic_no", "202");

        assertThat(ApCacheLookupParameterResolver.resolveDemographicNo(request, savedForms)).isEqualTo("101");
    }

    @Test
    @DisplayName("should not read the saved row when the request names its form id")
    void shouldKeepQueryFormAndPatient_whenFidIsPresent() {
        EFormDataDao savedForms = savedFormRow(345);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("fid", "7");
        request.setParameter("fdid", "345");
        request.setParameter("demographic_no", "202");

        assertThat(ApCacheLookupParameterResolver.resolveFid(request, savedForms)).isEqualTo("7");
        assertThat(ApCacheLookupParameterResolver.resolveDemographicNo(request, savedForms)).isEqualTo("202");
        verify(savedForms, never()).find(any());
    }

    @Test
    @DisplayName("should refuse the lookup when fdid names no saved form or is not a usable number")
    void shouldReturnNullFid_whenFdidNamesNoSavedForm() {
        EFormDataDao savedForms = savedFormRow(345);
        MockHttpServletRequest missing = new MockHttpServletRequest();
        missing.setParameter("fdid", "346");
        MockHttpServletRequest tooLarge = new MockHttpServletRequest();
        tooLarge.setParameter("fdid", "99999999999");
        MockHttpServletRequest malformed = new MockHttpServletRequest();
        malformed.setParameter("fdid", "345 or 1=1");

        assertThat(ApCacheLookupParameterResolver.resolveFid(missing, savedForms)).isNull();
        assertThat(ApCacheLookupParameterResolver.resolveDemographicNo(missing, savedForms)).isNull();
        assertThat(ApCacheLookupParameterResolver.resolveFid(tooLarge, savedForms)).isNull();
        assertThat(ApCacheLookupParameterResolver.resolveFid(malformed, savedForms)).isNull();
    }

    /**
     * A saved row with no form id gives no form id, so the page refuses the lookup; one with no
     * patient runs as a lookup for no patient, never for a patient named alongside it in the query.
     */
    @Test
    @DisplayName("should give no form id or patient when the saved row has none")
    void shouldGiveNoFormOrPatient_whenTheSavedRowHasNone() {
        EFormDataDao savedForms = createAndRegisterMock(EFormDataDao.class);
        EFormData noForm = new EFormData();
        noForm.setDemographicId(101);
        EFormData noPatient = new EFormData();
        noPatient.setFormId(12);
        when(savedForms.find((Object) 345)).thenReturn(noForm);
        when(savedForms.find((Object) 346)).thenReturn(noPatient);
        MockHttpServletRequest withoutForm = new MockHttpServletRequest();
        withoutForm.setParameter("fdid", "345");
        MockHttpServletRequest withoutPatient = new MockHttpServletRequest();
        withoutPatient.setParameter("fdid", "346");
        withoutPatient.setParameter("demographic_no", "202");

        assertThat(ApCacheLookupParameterResolver.resolveFid(withoutForm, savedForms)).isNull();
        assertThat(ApCacheLookupParameterResolver.resolveFid(withoutPatient, savedForms)).isEqualTo("12");
        assertThat(ApCacheLookupParameterResolver.resolveDemographicNo(withoutPatient, savedForms)).isNull();
    }

    /**
     * The page refuses a missing form id as a refused patient (403) when the request names a saved
     * form by a numeric fdid, so a saved form that does not exist cannot be told apart from one
     * whose patient this user may not read.
     */
    @Test
    @DisplayName("should treat a numeric fdid with no form id as naming a saved form")
    void shouldNameASavedForm_whenOnlyANumericFdidIsGiven() {
        MockHttpServletRequest missing = new MockHttpServletRequest();
        missing.setParameter("fdid", "346");
        MockHttpServletRequest tooLarge = new MockHttpServletRequest();
        tooLarge.setParameter("fdid", "99999999999");
        MockHttpServletRequest malformedFid = new MockHttpServletRequest();
        malformedFid.setParameter("fid", "abc");
        malformedFid.setParameter("fdid", "346");

        assertThat(ApCacheLookupParameterResolver.namesSavedForm(missing)).isTrue();
        assertThat(ApCacheLookupParameterResolver.namesSavedForm(tooLarge)).isTrue();
        assertThat(ApCacheLookupParameterResolver.namesSavedForm(malformedFid)).isTrue();
    }

    /** A request naming no form, a non-numeric fdid, or a form id given directly names no saved form. */
    @Test
    @DisplayName("should not treat a request as naming a saved form when it gives a form id or no numeric fdid")
    void shouldNameNoSavedForm_whenAFormIdOrNoNumericFdidIsGiven() {
        MockHttpServletRequest none = new MockHttpServletRequest();
        MockHttpServletRequest malformed = new MockHttpServletRequest();
        malformed.setParameter("fdid", "345 or 1=1");
        MockHttpServletRequest withFid = new MockHttpServletRequest();
        withFid.setParameter("fid", "7");
        withFid.setParameter("fdid", "346");
        MockHttpServletRequest withEfmfid = new MockHttpServletRequest();
        withEfmfid.setParameter("efmfid", "7");
        withEfmfid.setParameter("fdid", "346");

        assertThat(ApCacheLookupParameterResolver.namesSavedForm(none)).isFalse();
        assertThat(ApCacheLookupParameterResolver.namesSavedForm(malformed)).isFalse();
        assertThat(ApCacheLookupParameterResolver.namesSavedForm(withFid)).isFalse();
        assertThat(ApCacheLookupParameterResolver.namesSavedForm(withEfmfid)).isFalse();
    }

    @Test
    @DisplayName("should let a lookup with no patient run without a patient check")
    void shouldAllowLookup_whenNoPatientIsNamed() {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        LoggedInInfo user = mock(LoggedInInfo.class);

        assertThat(ApCacheLookupParameterResolver.mayReadPatient(security, user, null)).isTrue();
        assertThat(ApCacheLookupParameterResolver.mayReadPatient(security, user, "")).isTrue();
        assertThat(ApCacheLookupParameterResolver.mayReadPatient(security, user, "null")).isTrue();
        assertThat(ApCacheLookupParameterResolver.mayReadPatient(security, user, "-1")).isTrue();
        assertThat(ApCacheLookupParameterResolver.mayReadPatient(security, user, "0")).isTrue();
        verifyNoInteractions(security);
    }

    @Test
    @DisplayName("should let the lookup run for a patient whose chart the user may open")
    void shouldAllowLookup_whenTheUserMayOpenThePatientsChart() {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        LoggedInInfo user = mock(LoggedInInfo.class);
        when(security.hasPrivilege(user, "_eform", "r", 7)).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(user, 7)).thenReturn(true);

        // "007" is checked as patient 7, the patient the lookup's query would read.
        assertThat(ApCacheLookupParameterResolver.mayReadPatient(security, user, "007")).isTrue();
        verify(security).hasPrivilege(user, "_eform", "r", 7);
        verify(security).isAllowedAccessToPatientRecord(user, 7);
    }

    @Test
    @DisplayName("should refuse the lookup when the user lacks eForm read for that patient")
    void shouldRefuseLookup_whenPatientLevelEformReadIsMissing() {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        LoggedInInfo user = mock(LoggedInInfo.class);
        when(security.hasPrivilege(user, "_eform", "r", 101)).thenReturn(false);
        when(security.isAllowedAccessToPatientRecord(user, 101)).thenReturn(true);

        assertThat(ApCacheLookupParameterResolver.mayReadPatient(security, user, "101")).isFalse();
    }

    @Test
    @DisplayName("should refuse the lookup when the patient's record is locked to the user")
    void shouldRefuseLookup_whenPatientRecordIsLockedOut() {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        LoggedInInfo user = mock(LoggedInInfo.class);
        when(security.hasPrivilege(user, "_eform", "r", 101)).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(user, 101)).thenReturn(false);

        assertThat(ApCacheLookupParameterResolver.mayReadPatient(security, user, "101")).isFalse();
    }

    @Test
    @DisplayName("should refuse a patient that is not a number, and any patient without a signed-in user")
    void shouldRefuseLookup_forMalformedPatientOrNoUser() {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), anyString(), anyString(), anyInt())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(), any())).thenReturn(true);

        assertThat(ApCacheLookupParameterResolver.mayReadPatient(security, mock(LoggedInInfo.class), "101abc"))
                .isFalse();
        assertThat(ApCacheLookupParameterResolver.mayReadPatient(security, mock(LoggedInInfo.class), " 101"))
                .isFalse();
        assertThat(ApCacheLookupParameterResolver.mayReadPatient(security, null, "101")).isFalse();
    }

    @Test
    @DisplayName("should check the patient in ApConfigLookupController before reading any key and keep lookup JSP scriptlet-free")
    void shouldCheckThePatientFirst_onTheLookupPage() throws java.io.IOException {
        String controller = java.nio.file.Files.readString(
                java.nio.file.Path.of("src/main/java/io/github/carlos_emr/carlos/eform/web/ApConfigLookupController.java"));
        int check = controller.indexOf("ApCacheLookupParameterResolver.mayReadPatient(");
        assertThat(check)
                .isPositive()
                .isLessThan(controller.indexOf("request.getParameterValues(\"key\")"))
                .isLessThan(controller.indexOf("lookupService.lookup("));
        assertThat(controller.indexOf("resolveDemographicNo(request, eFormDataDao)")).isLessThan(controller.lastIndexOf("ApCacheLookupParameterResolver.mayReadPatient("));
        assertThat(controller.split("resolveDemographicNo\\(request, eFormDataDao\\)", -1)).hasSize(2);

        String page = java.nio.file.Files.readString(
                java.nio.file.Path.of("src/main/webapp/WEB-INF/jsp/eform/efmformapconfig_lookup.jsp"));
        assertThat(page).doesNotContain("<% ").doesNotContain("<%=").doesNotContain("request.getParameter");
    }
}
