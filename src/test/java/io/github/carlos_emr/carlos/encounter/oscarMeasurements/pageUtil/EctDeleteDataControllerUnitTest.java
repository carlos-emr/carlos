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

package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementsDeletedDao;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.MeasurementsDeleted;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Ownership checks for {@link EctDeleteDataController}.
 *
 * <p>The endpoint is handed a measurement id and nothing else, so the chart-wide
 * {@code _measurement d} privilege it checks first says only that the caller may
 * delete measurements <em>somewhere</em>. The deleted row names its own patient,
 * and this is the check that asks whether the caller may delete in <em>that</em>
 * chart — without it, changing the posted id reaches any patient's measurement.
 */
@ExtendWith(MockitoExtension.class)
@Tag("unit")
@Tag("fast")
@Tag("measurement")
class EctDeleteDataControllerUnitTest extends CarlosUnitTestBase {

    private MockedStatic<CurrentRequest> servletActionContextMock;

    @Mock
    private SecurityInfoManager securityInfoManager;

    @Mock
    private MeasurementDao measurementDao;

    @Mock
    private MeasurementsDeletedDao measurementsDeletedDao;

    private EctDeleteDataController action;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @BeforeEach
    void setUp() {
        servletActionContextMock = mockStatic(CurrentRequest.class);
        request = new MockHttpServletRequest();
        request.setMethod("POST");
        response = new MockHttpServletResponse();
        servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);

        registerMock(SecurityInfoManager.class, securityInfoManager);
        registerMock(MeasurementDao.class, measurementDao);
        registerMock(MeasurementsDeletedDao.class, measurementsDeletedDao);
        action = newController(EctDeleteDataController.class);
    }

    @AfterEach
    void tearDown() {
        if (servletActionContextMock != null) {
            servletActionContextMock.close();
        }
    }

    @Test
    @DisplayName("should reject GET with 405 before any measurement is looked up or deleted")
    void shouldReject_whenMethodIsGet() throws Exception {
        request.setMethod("GET");
        request.setParameter("deleteCheckbox", "42");
        action.setDeleteCheckbox(new String[] {"42"});

        String result = action.execute();

        assertThat(result).isEqualTo(EctDeleteDataController.NONE);
        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(measurementDao, measurementsDeletedDao, securityInfoManager);
    }

    @Test
    @DisplayName("should allow deletion when both patient-scoped checks pass")
    void shouldAllowDelete_whenPatientScopedPrivilegeHeld() {
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), anyString(), anyString(), eq("111")))
                .thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), anyInt()))
                .thenReturn(true);

        assertThat(action.isAllowedToDelete(mock(LoggedInInfo.class), 111)).isTrue();
    }

    @Test
    @DisplayName("should refuse deletion when the measurement belongs to a locked chart")
    void shouldRefuseDelete_whenPatientRecordNotAccessible() {
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), anyString(), anyString(), eq("111")))
                .thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), anyInt()))
                .thenReturn(false);

        assertThat(action.isAllowedToDelete(mock(LoggedInInfo.class), 111)).isFalse();
    }

    @Test
    @DisplayName("should refuse deletion when delete is denied for that patient")
    void shouldRefuseDelete_whenPatientScopedPrivilegeMissing() {
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), anyString(), anyString(), eq("111")))
                .thenReturn(false);

        assertThat(action.isAllowedToDelete(mock(LoggedInInfo.class), 111)).isFalse();
    }

    @Test
    @DisplayName("should delete nothing when one id in the batch belongs to another patient")
    void shouldDeleteNothing_whenBatchMixesPatients() {
        // The endpoint takes a String[] of ids. Authorizing inside the delete loop
        // would remove the first row and only then refuse the second, leaving a
        // partial delete behind; every id is authorized before any row is touched.
        // nullable: execute() resolves LoggedInInfo from a session this test does not
        // build, and the chart-wide check passes a null demographic.
        when(securityInfoManager.hasPrivilege(nullable(LoggedInInfo.class), anyString(), anyString(),
                nullable(String.class))).thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(nullable(LoggedInInfo.class), eq(111)))
                .thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(nullable(LoggedInInfo.class), eq(222)))
                .thenReturn(false);
        // AbstractDao declares both find(int) and find(Object); the action passes the
        // Integer from ConversionUtils, so the Object overload is the one to stub.
        when(measurementDao.find((Object) Integer.valueOf(1))).thenReturn(measurementFor(111));
        when(measurementDao.find((Object) Integer.valueOf(2))).thenReturn(measurementFor(222));
        action.setDeleteCheckbox(new String[]{"1", "2"});

        assertThatThrownBy(() -> action.execute())
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_measurement)");

        verify(measurementDao, never()).remove(anyInt());
        verify(measurementsDeletedDao, never()).persist(any(MeasurementsDeleted.class));
        // Nothing was deleted, so nothing is audited as deleted.
        logActionMock.verifyNoInteractions();
    }

    @Test
    @DisplayName("should audit each deleted reading against its patient, by id only")
    void shouldAuditEachDeletedReadingAgainstItsPatient_whenReadingsAreDeleted() throws Exception {
        LoggedInInfo signedIn = mock(LoggedInInfo.class);
        when(signedIn.getLoggedInProviderNo()).thenReturn("999998");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), signedIn);
        request.setRemoteAddr("192.0.2.7");
        request.setParameter("demographicNo", "111");
        when(securityInfoManager.hasPrivilege(nullable(LoggedInInfo.class), anyString(), anyString(),
                nullable(String.class))).thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(nullable(LoggedInInfo.class), eq(111)))
                .thenReturn(true);
        Measurement first = measurementFor(111, 5);
        first.setDataField("128/82");
        first.setComments("FAKE-COMMENT after exertion");
        when(measurementDao.find((Object) Integer.valueOf(5))).thenReturn(first);
        when(measurementDao.find((Object) Integer.valueOf(6))).thenReturn(measurementFor(111, 6));
        action.setDeleteCheckbox(new String[]{"5", "6"});

        action.execute();

        verify(measurementDao).remove((Object) Integer.valueOf(5));
        verify(measurementDao).remove((Object) Integer.valueOf(6));
        logActionMock.verify(() -> io.github.carlos_emr.carlos.log.LogAction.addLog("999998",
                io.github.carlos_emr.carlos.log.LogConst.DELETE, io.github.carlos_emr.carlos.log.LogConst.CON_MEASUREMENT,
                "5", "192.0.2.7", "111"));
        logActionMock.verify(() -> io.github.carlos_emr.carlos.log.LogAction.addLog("999998",
                io.github.carlos_emr.carlos.log.LogConst.DELETE, io.github.carlos_emr.carlos.log.LogConst.CON_MEASUREMENT,
                "6", "192.0.2.7", "111"));
        // Only that six-argument form: no data column for the reading or its comment.
        logActionMock.verifyNoMoreInteractions();
    }

    @Test
    @DisplayName("should refuse deletion when the row carries no demographic")
    void shouldRefuseDelete_whenDemographicNull() {
        assertThat(action.isAllowedToDelete(mock(LoggedInInfo.class), null)).isFalse();
    }

    @Test
    @DisplayName("should delete, archive and answer the close page when the read-only Add Measurement page posts")
    void shouldDeleteAndArchive_whenPostedByReadOnlyMeasurementPage() throws Exception {
        // AddMeasurementData.jsp opens a saved reading read-only and posts Delete with the form's
        // hidden inputs (issue #4715): the reading, the chart's patient and no history "type" to
        // return to, so the answer is the success result that closes the popup, not a redirect.
        request.setParameter("demographicNo", "111");
        when(securityInfoManager.hasPrivilege(nullable(LoggedInInfo.class), anyString(), anyString(),
                nullable(String.class))).thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(nullable(LoggedInInfo.class), eq(111)))
                .thenReturn(true);
        when(measurementDao.find((Object) Integer.valueOf(5))).thenReturn(measurementFor(111, 5));
        action.setDeleteCheckbox(new String[]{"5"});

        String result = action.execute();

        assertThat(result).isEqualTo(EctDeleteDataController.SUCCESS);
        assertThat(response.getRedirectedUrl()).isNull();
        assertThat(response.getStatus()).isEqualTo(200);
        verify(measurementsDeletedDao).persist(any(MeasurementsDeleted.class));
        verify(measurementDao).remove((Object) Integer.valueOf(5));
    }

    @Test
    @DisplayName("should answer 400 and delete nothing when the posted reading is another patient's")
    void shouldAnswerBadRequest_whenReadingBelongsToAnotherPatient() throws Exception {
        // The read-only page now submits its demographicNo, so the action can tell that the reading
        // named by deleteCheckbox is not in the chart the page was opened for.
        request.setParameter("demographicNo", "111");
        when(securityInfoManager.hasPrivilege(nullable(LoggedInInfo.class), anyString(), anyString(),
                nullable(String.class))).thenReturn(true);
        when(measurementDao.find((Object) Integer.valueOf(7))).thenReturn(measurementFor(222, 7));
        action.setDeleteCheckbox(new String[]{"7"});

        String result = action.execute();

        assertThat(result).isEqualTo(EctDeleteDataController.NONE);
        assertThat(response.getStatus()).isEqualTo(400);
        verify(measurementDao, never()).remove(any(Object.class));
        verify(measurementsDeletedDao, never()).persist(any(MeasurementsDeleted.class));
    }

    /**
     * A row as the endpoint sees it. Only the owning demographic matters here —
     * the test never reaches the delete pass, which is the point of it.
     */
    private static Measurement measurementFor(int demographicNo) {
        Measurement measurement = new Measurement();
        measurement.setDemographicId(demographicNo);
        return measurement;
    }

    /** The same row with its primary key, which a delete reads back through {@code getId()}. */
    private static Measurement measurementFor(int demographicNo, int id) {
        Measurement measurement = measurementFor(demographicNo);
        ReflectionTestUtils.setField(measurement, "id", id);
        return measurement;
    }
}
