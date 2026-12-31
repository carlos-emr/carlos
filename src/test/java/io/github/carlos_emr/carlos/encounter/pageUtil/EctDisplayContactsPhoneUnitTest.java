/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.encounter.pageUtil;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.commn.dao.ContactDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicContactDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.model.DemographicContact;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

@Tag("unit")
class EctDisplayContactsPhoneUnitTest extends CarlosUnitTestBase {
    @Test
    void shouldShowTheFullSpecialistPhone_whenAnEarlierContactIsMissingAndHeadingsAreLong() {
        createAndRegisterMock(SecurityInfoManager.class);
        createAndRegisterMock(ContactDao.class);
        createAndRegisterMock(ProviderDao.class);
        var links = createAndRegisterMock(DemographicContactDao.class);
        var directory = createAndRegisterMock(ProfessionalSpecialistDao.class);
        var link = new DemographicContact();
        link.setCategory(DemographicContact.CATEGORY_PROFESSIONAL);
        link.setType(DemographicContact.TYPE_PROFESSIONALSPECIALIST);
        link.setContactId("7");
        link.setConsentToContact(true);
        var orphan = new DemographicContact();
        orphan.setCategory(DemographicContact.CATEGORY_PROFESSIONAL);
        orphan.setType(DemographicContact.TYPE_CONTACT);
        orphan.setContactId("8");
        orphan.setConsentToContact(false);
        when(links.findActiveByDemographicNo(42)).thenReturn(List.of(orphan, link));

        var specialist = mock(ProfessionalSpecialist.class);
        String display = "604-555-0123 ext. 0123456789";
        when(specialist.getFormattedName()).thenReturn("Synthetic Specialist With A Long Name");
        when(specialist.getSpecialtyType()).thenReturn("Paediatric cardiology");
        when(specialist.getPhoneNumber()).thenReturn(display);
        when(directory.find(7)).thenReturn(specialist);

        var bean = mock(EctSessionBean.class);
        bean.demographicNo = "42";
        var panel = new NavBarDisplayDAO();
        var request = new MockHttpServletRequest();
        var action = newController(EctDisplayContactsController.class);
        assertThat(action.getInfo(bean, request, PageRequests.messages(), panel)).isTrue();
        assertThat(panel.getItem(0).getTitle()).contains("N/A");
        assertThat(panel.getItem(1).getTitle()).endsWith(display);
        assertThat(panel.getItem(1).getLinkTitle()).contains(display + " Ok to contact");
    }

    /** Somebody typed the role. */
    @Test
    void shouldKeepTheRoleInsideTheAddress_whateverItHolds() {
        createAndRegisterMock(SecurityInfoManager.class);
        createAndRegisterMock(ContactDao.class);
        createAndRegisterMock(ProviderDao.class);
        createAndRegisterMock(ProfessionalSpecialistDao.class);
        var link = new DemographicContact();
        ReflectionTestUtils.setField(link, "id", 31);
        link.setCategory(DemographicContact.CATEGORY_PROFESSIONAL);
        link.setType(DemographicContact.TYPE_PROFESSIONALSPECIALIST);
        link.setContactId("7");
        link.setRole("FAKE's \"role\" & more");
        when(createAndRegisterMock(DemographicContactDao.class).findActiveByDemographicNo(42)).thenReturn(List.of(link));
        var bean = mock(EctSessionBean.class);
        bean.demographicNo = "42";
        var panel = new NavBarDisplayDAO();

        newController(EctDisplayContactsController.class)
                .getInfo(bean, new MockHttpServletRequest(), PageRequests.messages(), panel);

        assertThat(panel.getItem(0).getURL())
                .endsWith("&contactId=31&role=FAKE%27s%20%22role%22%20%26%20more'); return false;");
    }
}
