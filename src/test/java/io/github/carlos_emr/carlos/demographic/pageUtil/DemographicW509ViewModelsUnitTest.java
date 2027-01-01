/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.demographic.pageUtil;

import java.util.Date;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.commn.model.Contact;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicContact;
import io.github.carlos_emr.carlos.commn.model.OscarLog;
import io.github.carlos_emr.carlos.commn.model.ProfessionalContact;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.commn.service.ContactDirectoryService;
import io.github.carlos_emr.carlos.integration.mchcv.HCMagneticStripe;
import io.github.carlos_emr.carlos.integration.mchcv.HCValidationResult;
import io.github.carlos_emr.carlos.integration.mchcv.SwipeCardViewModel;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/** Unit tests for the W5-09 demographic view models and assemblers. */
@Tag("unit")
@Tag("demographic")
@DisplayName("Demographic W5-09 view models and assemblers")
class DemographicW509ViewModelsUnitTest {

    @Test
    void shouldMapContactSearchResults_whenKeywordProvided() {
        Contact contact = new Contact();
        contact.setId(42);
        contact.setLastName("FAKE-O'Neil");
        contact.setFirstName("Sam");
        contact.setResidencePhone("555-0100");

        ContactSearchViewModel model = ContactSearchViewModel.of(
                "contactForm", "contact_1.contactName", "contact_1.contactId", "FAKE", List.of(contact));

        assertThat(model.searched()).isTrue();
        assertThat(model.contacts()).singleElement().satisfies(row -> {
            assertThat(row.id()).isEqualTo("42");
            assertThat(row.selectionName()).isEqualTo("FAKE-O'Neil,Sam");
            assertThat(row.residencePhone()).isEqualTo("555-0100");
        });
        assertThat(model.settings().elementId()).isEqualTo("contact_1.contactId");
    }

    @Test
    void shouldMapSpecialistSearchResults_whenKeywordAbsentOrPresent() {
        ProfessionalSpecialist specialist = new ProfessionalSpecialist();
        ReflectionTestUtils.setField(specialist, "id", 77);
        specialist.setLastName("FAKE-Spec");
        specialist.setFirstName("Pat");
        specialist.setPhoneNumber("555-0111");

        assertThat(ProfessionalSpecialistSearchViewModel.of(null, null, null, null, null).searched()).isFalse();

        ProfessionalSpecialistSearchViewModel model = ProfessionalSpecialistSearchViewModel.of(
                "f", "n", "i", "FAKE", List.of(specialist));
        assertThat(model.searched()).isTrue();
        assertThat(model.contacts()).singleElement().satisfies(row -> {
            assertThat(row.id()).isEqualTo("77");
            assertThat(row.selectionName()).isEqualTo("FAKE-Spec,Pat");
            assertThat(row.phoneNumber()).isEqualTo("555-0111");
        });
    }

    @Test
    void shouldBuildPersonalContactRowModel_withTrimmedIdAndTypeConstants() {
        PersonalContactRowViewModel model = PersonalContactRowViewModel.of(" 3 ", "Search");

        assertThat(model.id()).isEqualTo("3");
        assertThat(model.searchLabel()).isEqualTo("Search");
        assertThat(model.demographicType()).isEqualTo(DemographicContact.TYPE_DEMOGRAPHIC);
        assertThat(model.contactType()).isEqualTo(DemographicContact.TYPE_CONTACT);
    }

    @Test
    void shouldBuildRegistrationResultModel_withEncodedAppointmentUrl() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("fromAppt", "1");
        request.setParameter("start_time", "09:00");
        request.setParameter("provider_no", "999998");
        request.setParameter("year", "2027");
        request.setParameter("month", "01");
        request.setParameter("day", "15");
        request.setParameter("notes", "FAKE & note");

        RegistrationResultViewModel model = RegistrationResultViewModel.of(
                "123", PatientFormFields.of(request), "FAKE,Pat", "C1", "999998");

        assertThat(model.appointmentReturn()).isTrue();
        assertThat(model.appointmentUrl())
                .startsWith("/appointment/addappointment?")
                .contains("demographic_no=123")
                .contains("notes=FAKE+%26+note")
                .contains("name=FAKE%2CPat");
    }

    @Test
    void shouldReturnBlankHealthCardSwipeModel_whenTrackMalformedOrNull() {
        assertThat(HealthCardSwipeViewModel.of(null).hin()).isEmpty();
        assertThat(HealthCardSwipeViewModel.of("short").hin()).isEmpty();

        HealthCardSwipeViewModel parsed = HealthCardSwipeViewModel.of(
                "%b6100549267294685^fox/amanda                ^1501799219800407dkjacob10010101?5");
        assertThat(parsed.hin()).isEqualTo("9267294685");
        assertThat(parsed.lastName()).isEqualTo("FOX");
        assertThat(parsed.firstName()).isEqualTo("AMANDA");
        assertThat(parsed.dobYear()).isEqualTo("1980");
        assertThat(parsed.verCode()).isEqualTo("DK");
        assertThat(parsed.sex()).isEqualTo("F");
    }

    @Test
    void shouldBuildSwipeCardViewModel_withUppercaseNamesAndParsedDates() {
        HCMagneticStripe stripe = new HCMagneticStripe(
                "%b6100549267294685^FOX/AMANDA                ^1501799219800407dkJACOB10010101?5");
        HCValidationResult result = new HCValidationResult();
        result.setResponseCode("51");
        result.setResponseDescription("FAKE Valid");

        SwipeCardViewModel model = SwipeCardViewModel.of(stripe, result, false);

        assertThat(model.healthNumber()).isEqualTo("9267294685");
        assertThat(model.cardVersion()).isEqualTo("DK");
        assertThat(model.dobYear()).isEqualTo("1980");
        assertThat(model.dobMonth()).isEqualTo("04");
        assertThat(model.dobDate()).isEqualTo("07");
        assertThat(model.responseCode()).isEqualTo("51");
        assertThat(model.responseDescription()).isEqualTo("FAKE Valid");
    }

    @Test
    void shouldSortAuditRowsAscendingAndOmitNullLiterals_forPatientAudit() {
        DemographicDao demographicDao = mock(DemographicDao.class);
        OscarLogDao logDao = mock(OscarLogDao.class);
        ProviderDao providerDao = mock(ProviderDao.class);
        Demographic patient = new Demographic(50);
        when(demographicDao.getDemographic("50")).thenReturn(patient);
        OscarLog newer = new OscarLog(new Date(2_000_000L).toInstant());
        newer.setProviderNo("999998");
        newer.setAction("read");
        newer.setContentId("null");
        newer.setData("null");
        OscarLog older = new OscarLog(new Date(1_000_000L).toInstant());
        older.setProviderNo("999998");
        older.setAction("DemographicManager.mergeDemographics");
        older.setData("id=9");
        when(logDao.findByDemographicId(50)).thenReturn(List.of(newer, older));
        when(providerDao.getProviderName("999998")).thenReturn("FAKE, Doc");

        DemographicAuditViewModel model = new DemographicAuditViewModelAssembler(demographicDao, logDao, providerDao)
                .assemble("50");

        assertThat(model.demographicNo()).isEqualTo("50");
        assertThat(model.rows()).hasSize(2);
        assertThat(model.rows().get(0).actionMessageKey()).isNotBlank();
        assertThat(model.rows().get(0).detail()).isEqualTo("id=9");
        assertThat(model.rows().get(1).keyword()).isEmpty();
        assertThat(model.rows().get(1).detail()).isEmpty();
    }

    @Test
    void shouldMapFirstNationsDisplayFields_whenBandNumberOnlyDisabled() {
        DemographicExtDao extDao = mock(DemographicExtDao.class);
        when(extDao.getAllValuesForDemo(10)).thenReturn(Map.of(
                "statusNum", "1234567890",
                "fNationFamilyNumber", "F1",
                "fNationFamilyPosition", "P2",
                "ethnicity", "5"));
        CarlosProperties props = mock(CarlosProperties.class);
        when(props.getProperty("showBandNumberOnly", "true")).thenReturn("false");

        try (var mockedProps = mockStatic(CarlosProperties.class)) {
            mockedProps.when(CarlosProperties::getInstance).thenReturn(props);
            FirstNationsDisplayViewModel model =
                    new FirstNationsDisplayViewModelAssembler(extDao).forPatient(10, "FAKE Community");

            assertThat(model.showBandNumberOnly()).isFalse();
            assertThat(model.statusNum()).isEqualTo("1234567890");
            assertThat(model.community()).isEqualTo("FAKE Community");
            assertThat(model.familyNumber()).isEqualTo("F1");
            assertThat(model.familyPosition()).isEqualTo("P2");
            assertThat(model.ethnicityLabel()).isEqualTo("Metis");
        }
    }

    @Test
    void shouldMapHealthCareTeamDisplayMembers_withProfessionalDetails() {
        DemographicDao demographicDao = mock(DemographicDao.class);
        ContactDirectoryService directory = mock(ContactDirectoryService.class);
        Demographic patient = new Demographic(25);
        patient.setLastName("FAKE-Pat");
        patient.setFirstName("Sam");
        when(demographicDao.getClientByDemographicNo(25)).thenReturn(patient);
        ProfessionalContact details = new ProfessionalContact();
        details.setAddress("100 FAKE St");
        details.setCity("Ottawa");
        details.setProvince("ON");
        details.setFax("555-0199");
        details.setCpso("12345");
        DemographicContact link = new DemographicContact();
        ReflectionTestUtils.setField(link, "id", 8);
        link.setRole("Cardiologist");
        link.setContactName("FAKE, Dr");
        link.setDetails(details);
        when(directory.getDemographicContacts(patient, DemographicContact.CATEGORY_PROFESSIONAL))
                .thenReturn(List.of(link));

        HealthCareTeamDisplayViewModel model =
                new HealthCareTeamDisplayViewModelAssembler(directory, demographicDao).assemble("25");

        assertThat(model.patientLastName()).isEqualTo("FAKE-Pat");
        assertThat(model.members()).singleElement().satisfies(member -> {
            assertThat(member.id()).isEqualTo("8");
            assertThat(member.role()).isEqualTo("Cardiologist");
            assertThat(member.address()).isEqualTo("100 FAKE St");
            assertThat(member.city()).isEqualTo("Ottawa");
            assertThat(member.province()).isEqualTo("ON");
            assertThat(member.fax()).isEqualTo("555-0199");
            assertThat(member.cpso()).isEqualTo("12345");
        });
    }
}
