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
package io.github.carlos_emr.carlos.lab.pageUtil;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.lab.service.Hl7LabLabelService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("lab")
@DisplayName("The label of a laboratory report")
class LabLabelControllerUnitTest {

    private static final String STORE = "/lab/CA/ALL/createLabLabel";
    private static final String REMOVE = "/lab/CA/ALL/RemoveLabLabel";
    private static final int PATIENT = 4410;

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final PatientLabRoutingDao patientRoutings = mock(PatientLabRoutingDao.class);
    private final Hl7TextInfoDao reports = mock(Hl7TextInfoDao.class);
    private PageServletFixture pages;

    @BeforeEach
    void open() {
        when(rights.hasPrivilege(any(), eq("_lab"), eq(SecurityInfoManager.WRITE), isNull())).thenReturn(true);
        when(patientRoutings.findByLabNoAndLabType(42, "HL7"))
                .thenReturn(List.of(new PatientLabRouting(42, "HL7", PATIENT)));
        when(rights.isAllowedAccessToPatientRecord(any(), eq(PATIENT))).thenReturn(true);
        pages = PageServletFixture.with(rights, LabLabelController.class,
                () -> new LabLabelController(rights, patientRoutings, new Hl7LabLabelService(reports)));
    }

    @AfterEach
    void close() {
        pages.close();
    }

    private MockHttpServletRequest post(String address, String report) {
        MockHttpServletRequest request = pages.signedIn("POST", address);
        request.setParameter("lab_no", report);
        return request;
    }

    @Test
    void shouldStoreTheLabel_asTyped() throws Exception {
        MockHttpServletRequest request = post(STORE, "42");
        request.setParameter("label", "FAKE lipids, repeat");

        assertThat(pages.send(request).getStatus()).isEqualTo(204);

        verify(reports).createUpdateLabelByLabNumber("FAKE lipids, repeat", 42);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    void shouldKeepTheStoredLabel_whenTheBoxIsEmpty(String typed) throws Exception {
        MockHttpServletRequest request = post(STORE, "42");
        request.setParameter("label", typed);

        assertThat(pages.send(request).getStatus()).isEqualTo(400);

        verifyNoInteractions(reports);
    }

    @Test
    void shouldTakeTheLabelOff_atItsOwnAddress() throws Exception {
        assertThat(pages.send(post(REMOVE, "42")).getStatus()).isEqualTo(204);

        verify(reports).createUpdateLabelByLabNumber("", 42);
    }

    @ParameterizedTest
    @ValueSource(strings = {STORE, REMOVE})
    void shouldRefuse_whenThePatientOfTheReportIsLocked(String address) throws Exception {
        when(rights.isAllowedAccessToPatientRecord(any(), eq(PATIENT))).thenReturn(false);
        MockHttpServletRequest request = post(address, "42");
        request.setParameter("label", "FAKE label");

        assertThat(pages.send(request).getStatus()).isEqualTo(403);

        verifyNoInteractions(reports);
    }
}
