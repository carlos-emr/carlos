/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.demographic.pageUtil;

import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.WaitingListDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.CarlosWebTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.waitinglist.WaitingListAvailabilityService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for demographic add-record field length validation.
 *
 * @since 2026-04-21
 */
@DisplayName("DemographicAddRecordController Tests")
@Tag("unit")
@Tag("web")
@Tag("demographic")
class DemographicAddRecordControllerTest extends CarlosWebTestBase {

    private static final String TEST_PROVIDER = "999998";

    @Mock
    private DemographicDao mockDemographicDao;
    @Mock
    private DemographicCustDao mockDemographicCustDao;
    @Mock
    private WaitingListDao mockWaitingListDao;
    @Mock
    private WaitingListAvailabilityService mockWaitingListAvailability;

    private AutoCloseable mockCloseable;
    private DemographicAddRecordController action;

    @BeforeEach
    void setUp() throws Exception {
        mockCloseable = MockitoAnnotations.openMocks(this);
        replaceSpringUtilsBean(SecurityInfoManager.class, mockSecurityInfoManager);
        replaceSpringUtilsBean(DemographicDao.class, mockDemographicDao);
        replaceSpringUtilsBean(WaitingListDao.class, mockWaitingListDao);
        replaceSpringUtilsBean(WaitingListAvailabilityService.class, mockWaitingListAvailability);

        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn(TEST_PROVIDER);
        setSessionAttribute("user", TEST_PROVIDER);
        String key = LoggedInInfo.class.getName() + ".LOGGED_IN_INFO_KEY";
        setSessionAttribute(key, mockLoggedInInfo);

        action = new DemographicAddRecordController();

        java.lang.reflect.Field secField = DemographicAddRecordController.class.getDeclaredField("securityInfoManager");
        secField.setAccessible(true);
        secField.set(action, mockSecurityInfoManager);

        java.lang.reflect.Field demographicDaoField = DemographicAddRecordController.class.getDeclaredField("demographicDao");
        demographicDaoField.setAccessible(true);
        demographicDaoField.set(action, mockDemographicDao);

        java.lang.reflect.Field custDaoField = DemographicAddRecordController.class.getDeclaredField("demographicCustDao");
        custDaoField.setAccessible(true);
        custDaoField.set(action, mockDemographicCustDao);
    }

    private void postValidNewPatient() {
        allowPrivilege("_demographic", "w");
        mockRequest.setMethod("POST");
        addRequestParameter("last_name", "FAKE-PATIENT");
        addRequestParameter("first_name", "Check");
        addRequestParameter("sex", "F");
    }

    @AfterEach
    void tearDown() throws Exception {
        if (mockCloseable != null) {
            mockCloseable.close();
        }
    }

    @ParameterizedTest
    @CsvSource({"pronouns,Pronouns,A", "gender,Gender,A", "pronouns,Pronouns,😀", "gender,Gender,😀"})
    void shouldRejectOverlongFields_whenPostedWithoutBrowserValidation(String field, String label, String character) throws Exception {
        allowPrivilege("_demographic", "w");
        mockRequest.setMethod("POST");
        addRequestParameter("last_name", "FAKE-PATIENT");
        addRequestParameter("first_name", "Check");
        addRequestParameter("sex", "F");
        String invalid = character.repeat(26);
        addRequestParameter(field, invalid);

        assertThat(executeAction(action)).isEqualTo("validationError");
        assertThat(mockResponse.getStatus()).isEqualTo(400);
        assertThat(mockRequest.getAttribute("fieldLengthValidationErrors"))
                .isEqualTo(List.of(label + " exceeds maximum length of 25 characters."));
        verify(mockDemographicDao, never()).save(any(Demographic.class));
    }

    @ParameterizedTest
    @CsvSource({"cust3,Alert,A", "cust1,Nurse,A", "cust2,Resident,A", "cust4,Midwife,A",
            "cust3,Alert,😀", "cust4,Midwife,😀"})
    void shouldRejectOverlongCustomFields_beforeAnyWrite(String field, String label, String character) throws Exception {
        // Issue #5869: these fields were cut silently under an empty sql_mode. The alert is TEXT (D244).
        int limit = "cust3".equals(field) ? io.github.carlos_emr.carlos.commn.model.DemographicCust.ALERT_MAX_LENGTH : 255;
        postValidNewPatient();
        addRequestParameter(field, character.repeat(limit + 1));

        assertThat(executeAction(action)).isEqualTo("validationError");
        assertThat(mockResponse.getStatus()).isEqualTo(400);
        assertThat(mockRequest.getAttribute("fieldLengthValidationErrors"))
                .isEqualTo(List.of(label + " exceeds maximum length of " + limit + " characters."));
        verify(mockDemographicDao, never()).save(any(Demographic.class));
        verifyNoInteractions(mockDemographicCustDao, mockWaitingListDao);
    }

    @Test
    @DisplayName("should refuse a waiting-list note over 255 characters when a list is chosen")
    void shouldRejectOverlongWaitingListNote_whenAListIsChosen() throws Exception {
        postValidNewPatient();
        addRequestParameter("list_id", "12");
        addRequestParameter("waiting_list_note", "😀".repeat(256));
        when(mockWaitingListAvailability.isSelectable(any(), eq(12))).thenReturn(true);

        assertThat(executeAction(action)).isEqualTo("validationError");
        assertThat(mockResponse.getStatus()).isEqualTo(400);
        assertThat(mockRequest.getAttribute("fieldLengthValidationErrors"))
                .isEqualTo(List.of("Waiting list note exceeds maximum length of 255 characters."));
        verify(mockDemographicDao, never()).save(any(Demographic.class));
        verifyNoInteractions(mockDemographicCustDao, mockWaitingListDao);
    }

    @ParameterizedTest
    // An empty list_id is what the form posts when no list is picked: like "0", no note is checked.
    @CsvSource({"12,255", "0,256", "'',256"})
    void shouldNotReportTheNote_whenItFitsOrNoListIsChosen(String listId, int noteLength) throws Exception {
        postValidNewPatient();
        lenient().when(mockWaitingListAvailability.isSelectable(any(), eq(12))).thenReturn(true);
        addRequestParameter("cust3", "😀".repeat(io.github.carlos_emr.carlos.commn.model.DemographicCust.ALERT_MAX_LENGTH));
        addRequestParameter("list_id", listId);
        addRequestParameter("waiting_list_note", "A".repeat(noteLength));
        // An over-long year of birth stops the save at validation, before any write.
        addRequestParameter("year_of_birth", "20255");

        assertThat(executeAction(action)).isEqualTo("validationError");
        assertThat(mockRequest.getAttribute("fieldLengthValidationErrors"))
                .isEqualTo(List.of("Year of birth exceeds maximum length of 4 characters."));
        verify(mockDemographicDao, never()).save(any(Demographic.class));
    }

    @Test
    @DisplayName("should return 409 conflict when chosen waiting list is not selectable")
    void shouldReturnConflict_whenChosenWaitingListIsNotSelectable() throws Exception {
        postValidNewPatient();
        addRequestParameter("list_id", "12");
        when(mockWaitingListAvailability.isSelectable(any(), eq(12))).thenReturn(false);

        assertThat(executeAction(action)).isEqualTo("none");
        assertThat(mockResponse.getStatus()).isEqualTo(409);
        verify(mockDemographicDao, never()).save(any(Demographic.class));
        verifyNoInteractions(mockDemographicCustDao, mockWaitingListDao);
    }

    @Test
    @DisplayName("should refuse invalid waiting-list referral date before saving patient")
    void shouldRejectInvalidWaitingListReferralDate_beforeAnyWrite() throws Exception {
        postValidNewPatient();
        addRequestParameter("list_id", "12");
        addRequestParameter("waiting_list_referral_date", "2026-02-31");
        when(mockWaitingListAvailability.isSelectable(any(), eq(12))).thenReturn(true);

        assertThat(executeAction(action)).isEqualTo("validationError");
        assertThat(mockResponse.getStatus()).isEqualTo(400);
        assertThat(mockRequest.getAttribute("invalidWaitingListDate")).isEqualTo(Boolean.TRUE);
        verify(mockDemographicDao, never()).save(any(Demographic.class));
        verifyNoInteractions(mockDemographicCustDao, mockWaitingListDao);
    }

    @ParameterizedTest
    @CsvSource({
            "date_joined,Date Joined",
            "end_date,End Date",
            "eff_date,Effective Date",
            "roster_date,Roster Date",
            "hc_renew_date,HC Renew Date"
    })
    void shouldRejectImpossibleThreeBoxDate_beforeAnyWrite(String prefix, String label) throws Exception {
        postValidNewPatient();
        addRequestParameter(prefix + "_year", "2026");
        addRequestParameter(prefix + "_month", "02");
        addRequestParameter(prefix + "_date", "31");

        assertThat(executeAction(action)).isEqualTo("validationError");
        assertThat(mockResponse.getStatus()).isEqualTo(400);
        assertThat(mockRequest.getAttribute("fieldLengthValidationErrors"))
                .isEqualTo(List.of(label + " is not a valid calendar date."));
        verify(mockDemographicDao, never()).save(any(Demographic.class));
    }

    @Test
    @DisplayName("should normalize middle names when literal null is submitted")
    void shouldNormalizeMiddleNames_whenLiteralNullIsSubmitted() {
        assertThat(DemographicAddRecordController.normalizeOptionalMiddleNames(" null ")).isEmpty();
        assertThat(DemographicAddRecordController.normalizeOptionalMiddleNames("Anne Marie"))
                .isEqualTo("Anne Marie");
    }

    @Test
    @DisplayName("should return validationError when year of birth exceeds four characters")
    void shouldReturnValidationError_whenYearOfBirthExceedsFourCharacters() throws Exception {
        allowPrivilege("_demographic", "w");
        mockRequest.setMethod("POST");
        addRequestParameter("last_name", "Valid");
        addRequestParameter("first_name", "Valid");
        addRequestParameter("sex", "F");
        addRequestParameter("year_of_birth", "20255");

        String result = executeAction(action);

        assertThat(result).isEqualTo("validationError");
        assertThat(mockResponse.getStatus()).isEqualTo(400);
        @SuppressWarnings("unchecked")
        List<String> fieldLengthValidationErrors =
                (List<String>) mockRequest.getAttribute("fieldLengthValidationErrors");
        assertThat(fieldLengthValidationErrors)
                .contains("Year of birth exceeds maximum length of 4 characters.");
        verify(mockDemographicDao, never()).save(any(Demographic.class));
    }

    @Test
    @DisplayName("should refuse a 71-character Name Used with the form's error and save nothing")
    void shouldReturnValidationError_whenNameUsedExceedsSeventyCharacters() throws Exception {
        allowPrivilege("_demographic", "w");
        mockRequest.setMethod("POST");
        addRequestParameter("last_name", "Valid");
        addRequestParameter("first_name", "Valid");
        addRequestParameter("sex", "F");
        addRequestParameter("nameUsed", "D".repeat(Demographic.ALIAS_MAX_LENGTH + 1));

        String result = executeAction(action);

        // Issue #5128: over the alias column the save is refused, never a 500.
        assertThat(result).isEqualTo("validationError");
        assertThat(mockResponse.getStatus()).isEqualTo(400);
        @SuppressWarnings("unchecked")
        List<String> fieldLengthValidationErrors =
                (List<String>) mockRequest.getAttribute("fieldLengthValidationErrors");
        assertThat(fieldLengthValidationErrors)
                .containsExactly("Preferred name exceeds maximum length of 70 characters.");
        verify(mockDemographicDao, never()).save(any(Demographic.class));
    }

    @Test
    @DisplayName("should return validationError when last name exceeds fifty characters")
    void shouldReturnValidationError_whenLastNameExceedsFiftyCharacters() throws Exception {
        allowPrivilege("_demographic", "w");
        mockRequest.setMethod("POST");
        addRequestParameter("last_name", "X".repeat(Demographic.LAST_NAME_MAX_LENGTH + 1));

        String result = executeAction(action);

        assertThat(result).isEqualTo("validationError");
        assertThat(mockResponse.getStatus()).isEqualTo(400);
        @SuppressWarnings("unchecked")
        List<String> fieldLengthValidationErrors =
                (List<String>) mockRequest.getAttribute("fieldLengthValidationErrors");
        assertThat(fieldLengthValidationErrors)
                .contains("Last name exceeds maximum length of 50 characters.");
        verify(mockDemographicDao, never()).save(any(Demographic.class));
    }
}
