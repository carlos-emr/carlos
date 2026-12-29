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
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormFields;
import io.github.carlos_emr.carlos.app.mvc.form.Forms;
import io.github.carlos_emr.carlos.commn.dao.BillingreferralDao;
import io.github.carlos_emr.carlos.commn.model.Billingreferral;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.http.HttpServletRequest;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Unit tests for {@link AddReferralDocController}: the save behind BC Administration ▸ Billing ▸ Manage Referral
 * Doctors' Add and Update form.
 *
 * @since 2026-10-17
 */
@DisplayName("AddReferralDocController")
@Tag("unit")
@Tag("billing")
class AddReferralDocControllerUnitTest extends CarlosUnitTestBase {

    private MockedStatic<LoggedInInfo> loggedInInfoMock;

    @Mock
    private SecurityInfoManager mockSecurityInfoManager;

    @Mock
    private BillingreferralDao mockBillingreferralDao;

    @Mock
    private LoggedInInfo mockLoggedInInfo;

    private MockHttpServletRequest mockRequest;
    /** The form of the controller that was made last. */
    private Map<String, Object> form;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);

        mockRequest = new MockHttpServletRequest();
        mockRequest.setMethod("POST");

        registerMock(SecurityInfoManager.class, mockSecurityInfoManager);
        registerMock(BillingreferralDao.class, mockBillingreferralDao);

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(mockLoggedInInfo);

        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull()))
                .thenReturn(true);
    }

    @AfterEach
    void tearDown() {
        if (loggedInInfoMock != null) loggedInInfoMock.close();
    }

    /** The values the form posts, set the way the form binding sets them. */
    private AddReferralDocController postedForm() {
        AddReferralDocController action = newController(AddReferralDocController.class);
        form = new HashMap<>();
        form.put("referral_no", "90001");
        form.put("last_name", "FAKE-Last");
        form.put("first_name", "FAKE-First");
        form.put("specialty", "FAKE-Specialty");
        form.put("address1", "1 FAKE Street");
        form.put("address2", "Unit FAKE");
        form.put("city", "Faketown");
        form.put("province", "BC");
        form.put("postal", "V0V0V0");
        mockRequest.setParameter("phone", "604-555-0100");
        form.put("phone", mockRequest.getParameter("phone"));
        mockRequest.setParameter("fax", "604-555-0101");
        form.put("fax", mockRequest.getParameter("fax"));
        return action;
    }

    private Billingreferral storedDoctor(int id, String referralNo) {
        Billingreferral doctor = new Billingreferral();
        doctor.setBillingreferralNo(id);
        doctor.setReferralNo(referralNo);
        doctor.setSpecialty("FAKE-Old");
        return doctor;
    }

    @Test
    @DisplayName("should update every field of the doctor, specialty included, when the form posts its id and keeps its number")
    void shouldUpdateEveryField_whenFormPostsDoctorId() {
        Billingreferral doctor = storedDoctor(7, "90001");
        when(mockBillingreferralDao.getById(7)).thenReturn(doctor);
        when(mockBillingreferralDao.getBillingreferral("90001")).thenReturn(List.of(doctor));
        mockRequest.setParameter("id", "7");

        assertThat(postedForm().execute(mockRequest, new MockHttpServletResponse(), Forms.of(AddReferralDocForm.class, form))).isEqualTo(PageSupport.SUCCESS);

        // The one stored doctor is updated in place; nothing new is added.
        verify(mockBillingreferralDao).updateBillingreferral(doctor);
        assertThat(doctor.getBillingreferralNo()).isEqualTo(7);
        assertThat(doctor.getLastName()).isEqualTo("FAKE-Last");
        assertThat(doctor.getFirstName()).isEqualTo("FAKE-First");
        assertThat(doctor.getSpecialty()).isEqualTo("FAKE-Specialty");
        assertThat(doctor.getAddress1()).isEqualTo("1 FAKE Street");
        assertThat(doctor.getAddress2()).isEqualTo("Unit FAKE");
        assertThat(doctor.getCity()).isEqualTo("Faketown");
        assertThat(doctor.getFax()).isEqualTo("604-555-0101");
    }

    @Test
    @DisplayName("should update the doctor to a billing number no one has")
    void shouldUpdateDoctor_whenNewBillingNumberIsFree() {
        Billingreferral doctor = storedDoctor(7, "90009");
        when(mockBillingreferralDao.getById(7)).thenReturn(doctor);
        when(mockBillingreferralDao.getBillingreferral("90001")).thenReturn(null);
        mockRequest.setParameter("id", "7");

        assertThat(postedForm().execute(mockRequest, new MockHttpServletResponse(), Forms.of(AddReferralDocForm.class, form))).isEqualTo(PageSupport.SUCCESS);

        verify(mockBillingreferralDao).updateBillingreferral(doctor);
        assertThat(doctor.getReferralNo()).isEqualTo("90001");
    }

    @Test
    @DisplayName("should refuse to give the doctor a billing number another doctor already has")
    void shouldRefuseUpdate_whenBillingNumberBelongsToAnotherDoctor() {
        Billingreferral doctor = storedDoctor(7, "90009");
        when(mockBillingreferralDao.getById(7)).thenReturn(doctor);
        when(mockBillingreferralDao.getBillingreferral("90001")).thenReturn(List.of(storedDoctor(8, "90001")));
        mockRequest.setParameter("id", "7");

        assertThat(postedForm().execute(mockRequest, new MockHttpServletResponse(), Forms.of(AddReferralDocForm.class, form))).isEqualTo(PageSupport.ERROR);

        assertThat(mockRequest.getAttribute("Error")).isEqualTo("Billing # already in use");
        verify(mockBillingreferralDao, never()).updateBillingreferral(any(Billingreferral.class));
        assertThat(doctor.getReferralNo()).isEqualTo("90009");
        assertThat(doctor.getSpecialty()).isEqualTo("FAKE-Old");
    }

    @Test
    @DisplayName("should add a new doctor when the form posts no id and the billing number is free")
    void shouldAddNewDoctor_whenFormPostsNoId() {
        when(mockBillingreferralDao.getBillingreferral("90001")).thenReturn(null);

        assertThat(postedForm().execute(mockRequest, new MockHttpServletResponse(), Forms.of(AddReferralDocForm.class, form))).isEqualTo(PageSupport.SUCCESS);

        ArgumentCaptor<Billingreferral> added = ArgumentCaptor.forClass(Billingreferral.class);
        verify(mockBillingreferralDao).updateBillingreferral(added.capture());
        verify(mockBillingreferralDao, never()).getById(any(Integer.class));
        assertThat(added.getValue().getBillingreferralNo()).isNull();
        assertThat(added.getValue().getReferralNo()).isEqualTo("90001");
        assertThat(added.getValue().getSpecialty()).isEqualTo("FAKE-Specialty");
        assertThat(added.getValue().getCountry()).isEqualTo("Canada");
    }

    /** The names are those of billingAddReferralDoc.jsp; the other tests call the setters. */
    @Test
    @DisplayName("should add the doctor from the fields the form posts")
    void shouldAddDoctor_fromThePostedFields() {
        when(mockBillingreferralDao.getBillingreferral("90001")).thenReturn(null);
        Map.of("referral_no", "90001", "last_name", "FAKE-Last", "first_name", "FAKE-First",
                "specialty", "FAKE-Specialty", "address1", "1 FAKE Street", "address2", "Unit FAKE",
                "city", "Faketown", "province", "BC", "postal", "V0V0V0", "phone", "604-555-0100")
                .forEach(mockRequest::setParameter);
        mockRequest.setParameter("fax", "604-555-0101");
        AddReferralDocController action = newController(AddReferralDocController.class);
        AddReferralDocForm posted = FormFields.read(AddReferralDocForm.class, mockRequest, Locale.CANADA);

        assertThat(action.execute(mockRequest, new MockHttpServletResponse(), posted)).isEqualTo(PageSupport.SUCCESS);

        ArgumentCaptor<Billingreferral> added = ArgumentCaptor.forClass(Billingreferral.class);
        verify(mockBillingreferralDao).updateBillingreferral(added.capture());
        Billingreferral doctor = added.getValue();
        assertThat(List.of(doctor.getReferralNo(), doctor.getLastName(), doctor.getFirstName(), doctor.getSpecialty()))
                .containsExactly("90001", "FAKE-Last", "FAKE-First", "FAKE-Specialty");
        assertThat(List.of(doctor.getAddress1(), doctor.getAddress2(), doctor.getCity(), doctor.getProvince(), doctor.getPostal()))
                .containsExactly("1 FAKE Street", "Unit FAKE", "Faketown", "BC", "V0V0V0");
        assertThat(List.of(doctor.getPhone(), doctor.getFax())).containsExactly("604-555-0100", "604-555-0101");
    }

    @Test
    @DisplayName("should refuse to add a doctor whose billing number is already in use")
    void shouldRefuseAdd_whenBillingNumberInUse() {
        when(mockBillingreferralDao.getBillingreferral("90001")).thenReturn(List.of(new Billingreferral()));

        assertThat(postedForm().execute(mockRequest, new MockHttpServletResponse(), Forms.of(AddReferralDocForm.class, form))).isEqualTo(PageSupport.ERROR);

        assertThat(mockRequest.getAttribute("Error")).isEqualTo("Billing # already in use");
        verify(mockBillingreferralDao, never()).updateBillingreferral(any(Billingreferral.class));
    }
}
