/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.encounter.pageUtil;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.ContactDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicContactDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.model.DemographicContact;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.util.List;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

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
        try (var context = mockStatic(ServletActionContext.class)) {
            context.when(ServletActionContext::getRequest).thenReturn(request);
            var action = new EctDisplayContacts2Action();
            assertThat(action.getInfo(bean, request, panel)).isTrue();
        }
        assertThat(panel.getItem(0).getTitle()).contains("N/A");
        assertThat(panel.getItem(1).getTitle()).endsWith(display);
        assertThat(panel.getItem(1).getLinkTitle()).contains(display + " Ok to contact");
    }
}
