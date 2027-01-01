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
package io.github.carlos_emr.carlos.prescript.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.managers.RxSourceVersionValidator;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

/** Drug 77 of patient 42 in a window of its own, through the page servlet. */
@Tag("unit")
@Tag("prescript")
@Tag("security")
class DrugRecordControllerUnitTest extends CarlosUnitTestBase {

    private static final Map<String, String> CHANGE = Map.of("id", "77", "drugForm", "Capsule", "originalVersion", "3");

    private SecurityInfoManager rights;
    private DrugDao drugs;
    private RxSourceVersionValidator versions;
    private RxRecordDetailsViewModelAssembler recordDetails;
    private RxRecordDetailsViewModel detailsView;
    private Drug drug;
    private MockHttpServletRequest shown;

    @BeforeEach
    void setUp() {
        rights = createAndRegisterMock(SecurityInfoManager.class);
        drugs = createAndRegisterMock(DrugDao.class);
        versions = createAndRegisterMock(RxSourceVersionValidator.class);
        recordDetails = createAndRegisterMock(RxRecordDetailsViewModelAssembler.class);
        detailsView = RxRecordDetailsViewModel.builder().build();
        when(rights.hasPrivilege(any(), eq("_rx"), anyString(), (String) any())).thenReturn(true);
        when(rights.hasPrivilege(any(), eq("_rx"), anyString(), anyInt())).thenReturn(true);
        when(rights.isAllowedAccessToPatientRecord(any(), any())).thenReturn(true);
        drug = new Drug();
        drug.setId(77);
        drug.setDemographicId(42);
        drug.setDrugForm("Tablet");
        when(drugs.find(77)).thenReturn(drug);
        when(recordDetails.assemble(any(), eq(drug))).thenReturn(detailsView);
    }

    /** Sends a request, which stays in {@link #shown} with what the page got. */
    private MockHttpServletResponse send(String method, String address, Map<String, String> parameters) throws Exception {
        try (PageServletFixture pages = PageServletFixture.withRegisteredMocks(DrugRecordController.class)) {
            shown = pages.signedIn(method, address);
            parameters.forEach(shown::setParameter);
            return pages.send(shown);
        }
    }

    @ParameterizedTest
    @CsvSource({"/rx/ViewUpdateForm, /WEB-INF/jsp/rx/updateForm.jsp",
            "/carlosrx/ViewUpdateForm, /WEB-INF/jsp/carlosrx/updateForm.jsp"})
    void shouldShowTheStoredForm_ofTheDrug(String address, String page) throws Exception {
        MockHttpServletResponse response = send("GET", address, Map.of("id", "77"));

        assertThat(response.getForwardedUrl()).isEqualTo(page);
        assertThat(shown.getAttribute("drugId")).isEqualTo(77);
        assertThat(shown.getAttribute("drugForm")).isEqualTo("Tablet");
        assertThat(shown.getAttribute("drugFormUpdated")).isNull();
    }

    @ParameterizedTest
    @CsvSource({"/rx/ViewDisplayRxRecord, /WEB-INF/jsp/rx/DisplayRxRecord.jsp",
            "/carlosrx/ViewDisplayRxRecord, /WEB-INF/jsp/carlosrx/DisplayRxRecord.jsp"})
    void shouldShowTheRecord_ofTheDrug(String address, String page) throws Exception {
        MockHttpServletResponse response = send("GET", address, Map.of("id", "77"));

        assertThat(response.getForwardedUrl()).isEqualTo(page);
        assertThat(shown.getAttribute("reviewedDrug")).isSameAs(drug);
        assertThat(shown.getAttribute("rxRecordDetails")).isSameAs(detailsView);
        verify(rights).isAllowedAccessToPatientRecord(any(), eq(42));
    }

    @Test
    void shouldShowTheRecord_withTheHighestPossibleNumber() throws Exception {
        when(drugs.find(Integer.MAX_VALUE)).thenReturn(drug);

        send("GET", "/rx/ViewDisplayRxRecord", Map.of("id", "2147483647"));

        assertThat(shown.getAttribute("reviewedDrug")).isSameAs(drug);
    }

    /** The number of another patient in the request has no effect. */
    @ParameterizedTest
    @CsvSource({"/rx/ViewUpdateForm, role", "/rx/ViewUpdateForm, patient", "/rx/ViewUpdateForm, record",
            "/rx/ViewDisplayRxRecord, role", "/rx/ViewDisplayRxRecord, patient", "/rx/ViewDisplayRxRecord, record"})
    void shouldShowNothing_withoutTheRight(String address, String missing) throws Exception {
        switch (missing) {
            case "role" -> when(rights.hasPrivilege(any(), eq("_rx"), eq("r"), (String) any())).thenReturn(false);
            case "patient" -> when(rights.hasPrivilege(any(), eq("_rx"), eq("r"), eq(42))).thenReturn(false);
            default -> when(rights.isAllowedAccessToPatientRecord(any(), eq(42))).thenReturn(false);
        }

        assertThat(send("GET", address, Map.of("id", "77", "demographicNo", "123")).getStatus()).isEqualTo(403);
        assertThat(shown.getAttribute("drugForm")).isNull();
        assertThat(shown.getAttribute("reviewedDrug")).isNull();
        assertThat(shown.getAttribute("rxRecordDetails")).isNull();
    }

    @ParameterizedTest
    @CsvSource({"/rx/ViewUpdateForm, true", "/rx/ViewUpdateForm, false", "/rx/ViewDisplayRxRecord, true",
            "/rx/ViewDisplayRxRecord, false"})
    void shouldAnswerNotFound_withoutADrugOrItsPatient(String address, boolean exists) throws Exception {
        drug.setDemographicId(null);
        when(drugs.find(77)).thenReturn(exists ? drug : null);

        assertThat(send("GET", address, Map.of("id", "77")).getStatus()).isEqualTo(404);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"abc", "-1", "2147483648", "12345678901"})
    void shouldRefuse_anUnreadableNumber(String id) throws Exception {
        Map<String, String> parameters = id == null ? Map.of() : Map.of("id", id);

        assertThat(send("GET", "/rx/ViewDisplayRxRecord", parameters).getStatus()).isEqualTo(400);
        assertThat(send("GET", "/rx/ViewUpdateForm", parameters).getStatus()).isEqualTo(400);
        verifyNoInteractions(drugs);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "77,78"})
    void shouldRefuseToShowARecord_withoutExactlyOneNumber(String ids) throws Exception {
        try (PageServletFixture pages = PageServletFixture.withRegisteredMocks(DrugRecordController.class)) {
            MockHttpServletRequest request = pages.signedIn("GET", "/rx/ViewDisplayRxRecord");
            request.addParameter("id", ids.split(","));

            assertThat(pages.send(request).getStatus()).isEqualTo(400);
        }
        verifyNoInteractions(drugs);
    }

    @ParameterizedTest
    @CsvSource({"/rx/updateDrugForm, /WEB-INF/jsp/rx/updateForm.jsp",
            "/carlosrx/updateDrugForm, /WEB-INF/jsp/carlosrx/updateForm.jsp"})
    void shouldStoreTheForm_forTheVersionThatWasShown(String address, String page) throws Exception {
        when(versions.updateForm("999998", 42, 77, 3L, "Capsule")).thenReturn(4L);

        MockHttpServletResponse response = send("POST", address, CHANGE);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getForwardedUrl()).isEqualTo(page);
        assertThat(shown.getAttribute("drugFormUpdated")).isEqualTo(Boolean.TRUE);
        assertThat(shown.getAttribute("drugForm")).isEqualTo("Capsule");
        assertThat(shown.getAttribute("drugFormVersion")).isEqualTo(4L);
        verify(drugs, never()).merge(any());
    }

    @Test
    void shouldShowBothForms_whenSomebodyElseHasChangedTheDrug() throws Exception {
        when(versions.updateForm(any(), anyInt(), anyInt(), any(), any())).thenThrow(new RxSourceVersionValidator.Conflict());
        when(versions.currentForm(42, 77)).thenReturn(new RxSourceVersionValidator.CurrentForm("Cream", 8L));

        MockHttpServletResponse response = send("POST", "/rx/updateDrugForm", CHANGE);

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/rx/updateForm.jsp");
        assertThat(shown.getAttribute("drugForm")).isEqualTo("Cream");
        assertThat(shown.getAttribute("drugFormVersion")).isEqualTo(8L);
        assertThat(shown.getAttribute("drugFormConflict")).isEqualTo(Boolean.TRUE);
        assertThat(shown.getAttribute("rejectedDrugForm")).isEqualTo("Capsule");
        assertThat(shown.getAttribute("drugFormUpdated")).isNull();
    }

    @ParameterizedTest
    @CsvSource({"id, abc", "originalVersion, abc", "drugForm, 123456789012345678901234567890123456789012345678901"})
    void shouldStoreNothing_whenAValueCannotBeRead(String name, String value) throws Exception {
        Map<String, String> parameters = new HashMap<>(CHANGE);
        parameters.put(name, value);

        assertThat(send("POST", "/rx/updateDrugForm", parameters).getStatus()).isEqualTo(400);
        verify(versions, never()).updateForm(any(), anyInt(), anyInt(), any(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"id", "originalVersion", "drugForm"})
    void shouldStoreNothing_whenAValueIsMissing(String name) throws Exception {
        Map<String, String> parameters = new HashMap<>(CHANGE);
        parameters.remove(name);

        assertThat(send("POST", "/rx/updateDrugForm", parameters).getStatus()).isEqualTo(400);
        verifyNoInteractions(versions);
    }

    @ParameterizedTest
    @CsvSource({"GET, /rx/updateDrugForm, 405", "HEAD, /rx/updateDrugForm, 405", "POST, /rx/ViewUpdateForm, 405",
            "GET, /rx/ViewUpdateForm, 400"})
    void shouldStoreNothing_exceptByPostToItsOwnAddress(String method, String address, int status) throws Exception {
        Map<String, String> parameters = new HashMap<>(CHANGE);
        parameters.put("action", "update");

        assertThat(send(method, address, parameters).getStatus()).isEqualTo(status);
        verifyNoInteractions(drugs, versions);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldStoreNothing_withoutTheRightToWrite(boolean role) throws Exception {
        when(rights.hasPrivilege(any(), eq("_rx"), eq("w"), (String) any())).thenReturn(role);
        when(rights.hasPrivilege(any(), eq("_rx"), eq("w"), eq(42))).thenReturn(!role);

        assertThat(send("POST", "/rx/updateDrugForm", CHANGE).getStatus()).isEqualTo(403);
        verifyNoInteractions(versions);
    }
}
