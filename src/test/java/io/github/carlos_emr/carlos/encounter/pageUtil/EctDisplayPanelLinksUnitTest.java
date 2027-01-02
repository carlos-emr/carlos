/*
 * SPDX-License-Identifier: GPL-3.0-or-later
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
 *
 * The records it sets up come from EctDisplayStoredTitleEncodingUnitTest.java.
 */
package io.github.carlos_emr.carlos.encounter.pageUtil;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.commn.dao.ContactDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicContactDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.model.DemographicContact;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import java.util.Date;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Where the entries of the chart panels lead, and what the window is called in which they open.
 *
 * @since 2026-12-29
 */
@Tag("unit")
@Tag("encounter")
class EctDisplayPanelLinksUnitTest extends CarlosUnitTestBase {

    private static final String HEALTH_CARE_TEAM = "DEMOGRAPHIC_PATIENT_HEALTH_CARE_TEAM";

    private String previousTeam;
    private MockHttpServletRequest request;
    private EctSessionBean bean;

    @BeforeEach
    void prepare() {
        previousTeam = CarlosProperties.getInstance().getProperty(HEALTH_CARE_TEAM);
        CarlosProperties.getInstance().setProperty(HEALTH_CARE_TEAM, "false");
        request = new MockHttpServletRequest();
        request.setContextPath("/carlos");
        bean = mock(EctSessionBean.class);
        bean.demographicNo = "101";
    }

    @AfterEach
    void restoreTheTeam() {
        if (previousTeam == null) {
            CarlosProperties.getInstance().remove(HEALTH_CARE_TEAM);
        } else {
            CarlosProperties.getInstance().setProperty(HEALTH_CARE_TEAM, previousTeam);
        }
    }

    @Test
    void shouldOpenTheProviderInAdministration_whenAnAdministratorClicksAProviderContact() {
        request.getSession().setAttribute("userrole", "doctor,admin");

        assertThat(linkOfProviderAfterSpecialist())
                .contains("/carlos/admin/ViewProviderUpdateProvider?keyword=999901'")
                .doesNotContain("EditSpecialists");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = "doctor")
    void shouldSayThatAProviderCannotBeEdited_whenTheUserIsNoAdministrator(String roles) {
        request.getSession().setAttribute("userrole", roles);

        assertThat(linkOfProviderAfterSpecialist()).isEqualTo("alert('Cannot Edit');return false;");
    }

    /** The link of a provider of the clinic that stands below a specialist in the list. */
    private String linkOfProviderAfterSpecialist() {
        createAndRegisterMock(SecurityInfoManager.class);
        createAndRegisterMock(ContactDao.class);
        createAndRegisterMock(ProviderDao.class);
        createAndRegisterMock(ProfessionalSpecialistDao.class);
        var contacts = createAndRegisterMock(DemographicContactDao.class);
        var entries = List.of(contact(DemographicContact.TYPE_PROFESSIONALSPECIALIST, "7"),
                contact(DemographicContact.TYPE_PROVIDER, "999901"));
        when(contacts.findActiveByDemographicNo(101)).thenReturn(entries);
        var panel = new NavBarDisplayDAO();

        assertThat(newController(EctDisplayContactsController.class)
                .getInfo(bean, request, PageRequests.messages(), panel)).isTrue();

        assertThat(panel.getItem(0).getURL()).contains("/carlos/encounter/EditSpecialists?specId=7'");
        return panel.getItem(1).getURL();
    }

    private static DemographicContact contact(int type, String id) {
        var contact = new DemographicContact();
        contact.setCategory(DemographicContact.CATEGORY_PROFESSIONAL);
        contact.setType(type);
        contact.setContactId(id);
        return contact;
    }

    @Test
    void shouldNameTheTicklerWindowWithoutAMinusSign_whenTheHashCodeIsTheSmallestNumber() {
        String message = "polygenelubricants";
        assertThat(message.hashCode()).isEqualTo(Integer.MIN_VALUE);
        var security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), eq("_tickler"), eq("r"), isNull())).thenReturn(true);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), mock(LoggedInInfo.class));
        var tickler = new Tickler();
        tickler.setId(123);
        tickler.setMessage(message);
        tickler.setPriority(Tickler.PRIORITY.Normal);
        tickler.setServiceDate(new Date(1000));
        var ticklers = createAndRegisterMock(TicklerManager.class);
        when(ticklers.findActiveByDemographicNo(any(), eq(101))).thenReturn(List.of(tickler));
        var panel = new NavBarDisplayDAO();

        assertThat(newController(EctDisplayTicklerController.class)
                .getInfo(bean, request, PageRequests.messages(), panel)).isTrue();

        assertThat(panel.getItem(0).getURL()).startsWith("popupPage(500,900,'2147483648','");
    }
}
