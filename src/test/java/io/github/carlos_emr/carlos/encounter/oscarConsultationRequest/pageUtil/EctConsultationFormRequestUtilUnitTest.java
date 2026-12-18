/**
 * Copyright (c) 2026 CARLOS EMR Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil;

import io.github.carlos_emr.carlos.commn.dao.ConsultRequestDao;
import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestExtDao;
import io.github.carlos_emr.carlos.commn.dao.ConsultationServiceDao;
import io.github.carlos_emr.carlos.commn.dao.ContactDao;
import io.github.carlos_emr.carlos.commn.dao.ContactSpecialtyDao;
import io.github.carlos_emr.carlos.commn.model.ContactSpecialty;
import io.github.carlos_emr.carlos.commn.model.ConsultationServices;
import io.github.carlos_emr.carlos.commn.dao.FaxClientLogDao;
import io.github.carlos_emr.carlos.commn.dao.FaxJobDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.model.ConsultationRequest;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicExt;
import io.github.carlos_emr.carlos.commn.model.DemographicExt.DemographicProperty;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.Collections;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link EctConsultationFormRequestUtil}.
 *
 * @since 2026-04-19
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("EctConsultationFormRequestUtil Unit Tests")
@Tag("unit")
@Tag("consultation")
class EctConsultationFormRequestUtilUnitTest extends CarlosUnitTestBase {

    @Mock
    private DemographicManager mockDemographicManager;

    @Mock
    private ConsultRequestDao mockConsultRequestDao;

    @Mock
    private ConsultationRequestExtDao mockConsultationRequestExtDao;

    @Mock
    private ConsultationServiceDao mockConsultationServiceDao;

    @Mock
    private ContactDao mockContactDao;

    @Mock
    private FaxJobDao mockFaxJobDao;

    @Mock
    private FaxClientLogDao mockFaxClientLogDao;

    @Mock
    private ProfessionalSpecialistDao mockProfessionalSpecialistDao;

    @Mock
    private LoggedInInfo mockLoggedInInfo;

    @Mock
    private ContactSpecialtyDao mockContactSpecialtyDao;

    private EctConsultationFormRequestUtil consultationFormRequestUtil;

    @BeforeEach
    void setUp() {
        // EctConsultationFormRequestUtil's field initializers call SpringUtils.getBean(...)
        // for every collaborator — register them all before constructing it.
        registerMock(DemographicManager.class, mockDemographicManager);
        registerMock(ConsultRequestDao.class, mockConsultRequestDao);
        registerMock(ConsultationRequestExtDao.class, mockConsultationRequestExtDao);
        registerMock(ConsultationServiceDao.class, mockConsultationServiceDao);
        registerMock(ContactDao.class, mockContactDao);
        registerMock(ContactSpecialtyDao.class, mockContactSpecialtyDao);
        registerMock(FaxJobDao.class, mockFaxJobDao);
        registerMock(FaxClientLogDao.class, mockFaxClientLogDao);
        registerMock(ProfessionalSpecialistDao.class, mockProfessionalSpecialistDao);
        consultationFormRequestUtil = new EctConsultationFormRequestUtil();
    }

    @Test
    void shouldMapHealthCareTeamRole_byServiceDescription() {
        consultationFormRequestUtil.setService("7");
        ConsultationServices service = new ConsultationServices();
        service.setServiceDesc("Cardiology");
        ContactSpecialty specialty = new ContactSpecialty();
        specialty.setId(42);
        when(mockConsultationServiceDao.find(7)).thenReturn(service);
        when(mockContactSpecialtyDao.findBySpecialty("Cardiology")).thenReturn(specialty);

        assertThat(consultationFormRequestUtil.getHealthCareTeamRole()).isEqualTo("42");
        verify(mockContactSpecialtyDao, never()).findBySpecialty("7");
        verify(mockContactSpecialtyDao, never()).findBySpecialty("other");
    }

    @Test
    void shouldUseOtherSpecialty_whenConsultationServiceHasNoCatalogueMatch() {
        consultationFormRequestUtil.setService("7");
        ConsultationServices service = new ConsultationServices();
        service.setServiceDesc("Unmapped specialty");
        ContactSpecialty fallback = new ContactSpecialty();
        fallback.setId(81);
        when(mockConsultationServiceDao.find(7)).thenReturn(service);
        when(mockContactSpecialtyDao.findBySpecialty("Unmapped specialty")).thenReturn(null);
        when(mockContactSpecialtyDao.findBySpecialty("other")).thenReturn(fallback);

        assertThat(consultationFormRequestUtil.getHealthCareTeamRole()).isEqualTo("81");
    }

    @Test
    void shouldUseUnspecifiedRole_whenServiceAndOtherSpecialtyAreMissing() {
        consultationFormRequestUtil.setService("7");
        assertThat(consultationFormRequestUtil.getHealthCareTeamRole()).isEqualTo("0");
    }

    @Test
    void shouldUseUnspecifiedRole_whenNeitherSpecialtyNorFallbackExists() {
        consultationFormRequestUtil.setService("7");
        ConsultationServices service = new ConsultationServices();
        service.setServiceDesc("Unmapped specialty");
        when(mockConsultationServiceDao.find(7)).thenReturn(service);

        assertThat(consultationFormRequestUtil.getHealthCareTeamRole()).isEqualTo("0");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"0", "-1", "invalid", "2147483648"})
    void shouldResolveUnspecifiedHealthCareTeamRole_withAbsentOrInvalidService(String service) {
        consultationFormRequestUtil.setService(service);
        assertThat(consultationFormRequestUtil.getHealthCareTeamRole()).isEqualTo("0");
        verifyNoInteractions(mockConsultationServiceDao);
    }

    @Test
    @DisplayName("should keep the address lines as plain text when the patient exists")
    void shouldKeepPlainAddressLines_whenPatientExists() {
        Demographic demographic = new Demographic();
        demographic.setFirstName("John");
        demographic.setLastName("Doe");
        demographic.setAddress("12 <Main>");
        demographic.setCity("Toronto");
        demographic.setProvince("ON");
        demographic.setPostal("A1A 1A1");
        demographic.setPhone("416-111-2222");
        demographic.setPhone2("416-333-4444");
        demographic.setEmail("john@example.com");
        demographic.setHin("1234567890");
        demographic.setHcType("ON");
        demographic.setVer("AB");
        demographic.setChartNo("CH-1");
        demographic.setSex("M");
        demographic.setYearOfBirth("1980");
        demographic.setMonthOfBirth("01");
        demographic.setDateOfBirth("02");

        DemographicExt demographicExt = new DemographicExt();
        demographicExt.setValue("416-555-6666");

        when(mockDemographicManager.getDemographic(mockLoggedInInfo, 123)).thenReturn(demographic);
        when(mockDemographicManager.getDemographicExt(eq(mockLoggedInInfo), eq(123), eq(DemographicProperty.demo_cell)))
                .thenReturn(demographicExt);

        boolean patientFound = consultationFormRequestUtil.estPatient(mockLoggedInInfo, "123");

        assertThat(patientFound).isTrue();
        // Encoded where it is shown (ConsultationFormRequest.jsp), never here (#6946).
        assertThat(consultationFormRequestUtil.getPatientAddress())
                .isEqualTo("12 <Main>\nToronto,ON\nA1A 1A1");
    }

    @Test
    @DisplayName("should print an address with an apostrophe and ampersand unchanged on the consultation letter")
    void shouldPrintAddressUnchanged_onConsultationLetter() throws Exception {
        Demographic demographic = new Demographic();
        demographic.setFirstName("Pat");
        demographic.setLastName("Synthetic");
        demographic.setAddress("O'Brien & Co");
        demographic.setCity("St. John's");
        demographic.setProvince("NL");
        demographic.setPostal("A1C 5M2");
        demographic.setSex("F");
        when(mockDemographicManager.getDemographic(mockLoggedInInfo, 123)).thenReturn(demographic);

        assertThat(consultationFormRequestUtil.estPatient(mockLoggedInInfo, "123")).isTrue();

        // The letter the print and fax paths build (ConsultationPDFCreator) from this address.
        var letter = new ConsultationLetterDto(
                java.util.Locale.ENGLISH,
                new ConsultationLetterDto.Letterhead("Synthetic Clinic", "", "", "", "Synthetic Clinic",
                        "1 Test Street", "Testville", "ON", "A1A 1A1", "555-0100", "555-0101"),
                new ConsultationLetterDto.Request("0", "2026-01-15", "1", "Synthetic Service", "", true, false),
                new ConsultationLetterDto.Specialist("Specialist, Sam MD", "555-0400", "555-0401", "7 Consult Way"),
                new ConsultationLetterDto.Patient("SYNTHETIC, PAT", consultationFormRequestUtil.patientAddress,
                        "555-0300", "", "", "", "2001-02-03", "F", "ON", "0000000000", "AB", "", "", "", "", ""),
                new ConsultationLetterDto.Clinical("Synthetic reason", "", "", "", "", "", ""),
                new ConsultationLetterDto.Footer(false, "", "", false, "", ""),
                new ConsultationLetterDto.Images(false, null, false, null, null));
        java.io.ByteArrayOutputStream output = new java.io.ByteArrayOutputStream();
        new ConsultationPDFCreator(letter, output).printLetter();
        String text;
        try (var document = org.apache.pdfbox.Loader.loadPDF(output.toByteArray())) {
            text = new org.apache.pdfbox.text.PDFTextStripper().getText(document);
        }

        assertThat(text).contains("O'Brien & Co\nSt. John's,NL\nA1C 5M2")
                .doesNotContain("&#39;", "&amp;");
    }

    @Test
    @DisplayName("should load request with associations when estimating request fields")
    void shouldLoadRequestWithAssociations_whenEstimatingRequestFields() {
        ConsultationRequest request = new ConsultationRequest();
        org.springframework.test.util.ReflectionTestUtils.setField(request, "id", 456);
        request.setDemographicId(123);
        request.setServiceId(10);
        request.setPatientWillBook(false);

        Demographic demographic = new Demographic();
        demographic.setFirstName("John");
        demographic.setLastName("Doe");

        when(mockConsultRequestDao.findWithAssociations(456)).thenReturn(request);
        when(mockDemographicManager.getDemographic(mockLoggedInInfo, 123)).thenReturn(demographic);
        when(mockFaxClientLogDao.findConsultationFaxRows(456)).thenReturn(Collections.emptyList());

        boolean requestFound = consultationFormRequestUtil.estRequestFromId(mockLoggedInInfo, "456");

        assertThat(requestFound).isTrue();
        verify(mockConsultRequestDao).findWithAssociations(456);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.NullAndEmptySource
    @org.junit.jupiter.params.provider.ValueSource(strings = {"invalid", "2147483648", "0", "-1"})
    void shouldRefuseInvalidRequestId_beforeQueryingCollaborators(String id) {
        assertThat(consultationFormRequestUtil.estRequestFromId(mockLoggedInInfo, id)).isFalse();
        org.mockito.Mockito.verifyNoInteractions(mockConsultRequestDao, mockProfessionalSpecialistDao);
    }

    @Test
    void shouldLoadWithoutContact_whenHealthCareTeamEnabled() {
        var properties = io.github.carlos_emr.CarlosProperties.getInstance();
        String key = "ENABLE_HEALTH_CARE_TEAM_IN_CONSULTATION_REQUESTS";
        String previous = properties.getProperty(key);
        properties.setProperty(key, "true");
        try {
            stubRequestForForm();
            assertThat(consultationFormRequestUtil.estRequestFromId(mockLoggedInInfo, "456")).isTrue();
        } finally {
            if (previous == null) properties.remove(key); else properties.setProperty(key, previous);
        }
    }

    @Test
    void shouldUseRequestSpecialistContactDetails_whenRequestAndSpecialistIdsDiffer() {
        ConsultationRequest request = stubRequestForForm();
        var specialist = new io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist();
        org.springframework.test.util.ReflectionTestUtils.setField(specialist, "id", 37);
        specialist.setPhoneNumber("555-0101");
        specialist.setFaxNumber("555-0102");
        specialist.setStreetAddress("Synthetic address");
        specialist.setEmailAddress("specialist@example.test");
        request.setProfessionalSpecialist(specialist);
        assertThat(consultationFormRequestUtil.estRequestFromId(mockLoggedInInfo, "456")).isTrue();
        assertThat(consultationFormRequestUtil.getSpecPhone()).isEqualTo("555-0101");
        assertThat(consultationFormRequestUtil.getSpecFax()).isEqualTo("555-0102");
        assertThat(consultationFormRequestUtil.getSpecAddr()).isEqualTo("Synthetic address");
        assertThat(consultationFormRequestUtil.getSpecEmail()).isEqualTo("specialist@example.test");
        org.mockito.Mockito.verifyNoInteractions(mockProfessionalSpecialistDao);
    }

    @Test
    void shouldReportMissingRequest_withoutReadingSpecialist() {
        assertThat(consultationFormRequestUtil.estRequestFromId(mockLoggedInInfo, "789")).isFalse();
        org.mockito.Mockito.verifyNoInteractions(mockProfessionalSpecialistDao);
    }

    private ConsultationRequest stubRequestForForm() {
        ConsultationRequest request = new ConsultationRequest();
        org.springframework.test.util.ReflectionTestUtils.setField(request, "id", 456);
        request.setDemographicId(123);
        request.setServiceId(10);
        Demographic demographic = new Demographic();
        demographic.setFirstName("Synthetic");
        demographic.setLastName("Patient");
        when(mockConsultRequestDao.findWithAssociations(456)).thenReturn(request);
        org.mockito.Mockito.lenient().when(mockDemographicManager.getDemographic(mockLoggedInInfo, 123)).thenReturn(demographic);
        org.mockito.Mockito.lenient().when(mockFaxClientLogDao.findConsultationFaxRows(456)).thenReturn(Collections.emptyList());
        return request;
    }

    @Test
    @DisplayName("should return the service description for a numeric id")
    void shouldReturnServiceDescription_whenIdIsNumeric() {
        ConsultationServices service = new ConsultationServices();
        service.setServiceDesc("Cardiology");
        when(mockConsultationServiceDao.find(eq(7))).thenReturn(service);

        assertThat(consultationFormRequestUtil.getServiceName(" 7 ")).isEqualTo("Cardiology");
    }

    @Test
    @DisplayName("should return empty text instead of throwing for a missing or malformed id")
    void shouldReturnEmpty_whenServiceIdMissingOrMalformed() {
        assertThat(consultationFormRequestUtil.getServiceName(null)).isEmpty();
        assertThat(consultationFormRequestUtil.getServiceName("  ")).isEmpty();
        assertThat(consultationFormRequestUtil.getServiceName("abc")).isEmpty();
        verifyNoInteractions(mockConsultationServiceDao);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
            "(555) 123-4567, 5551234567",
            "+44 20 7946 0100, +442079460100",
            "+60 4-555 0123, +6045550123",
            "+1 416-555-0100 ext. 12, 4165550100",
            "+1 416-555-0100 ext. 12, 14165550100"
    })
    @DisplayName("should classify joined fax rows without loading jobs individually")
    void shouldClassifyFaxHistory_fromJoinedRows(String specialistFax, String destination) {
        var logDao = mock(io.github.carlos_emr.carlos.commn.dao.FaxClientLogDao.class);
        registerMock(io.github.carlos_emr.carlos.commn.dao.FaxClientLogDao.class, logDao);
        var specialist = new io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist();
        specialist.setFaxNumber(specialistFax);
        var util = new EctConsultationFormRequestUtil();
        org.springframework.test.util.ReflectionTestUtils.setField(util, "professionalSpecialist", specialist);
        var main = new io.github.carlos_emr.carlos.consultation.dto.ConsultationFaxRow(
                destination, "Specialist", io.github.carlos_emr.carlos.commn.model.FaxJob.STATUS.SENT, new java.util.Date(1000L));
        var copy = new io.github.carlos_emr.carlos.consultation.dto.ConsultationFaxRow(
                "5557654321", "Copy", io.github.carlos_emr.carlos.commn.model.FaxJob.STATUS.ERROR, new java.util.Date(500L));
        org.mockito.Mockito.when(logDao.findConsultationFaxRows(42)).thenReturn(java.util.List.of(main, copy));
        org.springframework.test.util.ReflectionTestUtils.invokeMethod(util, "getFaxLogs", "42");
        org.assertj.core.api.Assertions.assertThat(util.getSpecialistFaxLog().getStatus()).isEqualTo(main.status());
        org.assertj.core.api.Assertions.assertThat(util.getSpecialistFaxLog().getSent()).isEqualTo(main.sent());
        org.assertj.core.api.Assertions.assertThat(util.getCopyToFaxLog()).hasSize(1);
        org.assertj.core.api.Assertions.assertThat(util.getCopyToFaxLog().iterator().next().getFax()).isEqualTo(copy.destination());
        verify(logDao).findConsultationFaxRows(42);
        org.mockito.Mockito.verifyNoInteractions(mockFaxJobDao);
    }

    /** The consultation request 77 of patient 42, as the chart loads it. */
    private io.github.carlos_emr.carlos.commn.model.ConsultationRequest request(
            io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist specialist,
            io.github.carlos_emr.carlos.commn.model.DemographicContact link) {
        var request = new io.github.carlos_emr.carlos.commn.model.ConsultationRequest();
        org.springframework.test.util.ReflectionTestUtils.setField(request, "id", 77);
        request.setDemographicId(42);
        request.setReferralDate(new java.util.Date(0));
        request.setProfessionalSpecialist(specialist);
        request.setDemographicContact(link);
        when(mockConsultRequestDao.findWithAssociations(77)).thenReturn(request);
        return request;
    }

    /** A health-care-team link of patient 42. */
    private static io.github.carlos_emr.carlos.commn.model.DemographicContact link(
            int type, String category, String contactId) {
        var link = new io.github.carlos_emr.carlos.commn.model.DemographicContact();
        org.springframework.test.util.ReflectionTestUtils.setField(link, "id", 12);
        link.setDemographicNo(42);
        link.setType(type);
        link.setCategory(category);
        link.setContactId(contactId);
        return link;
    }

    /** Runs the chart's request load with the health care team on, as its Print does. */
    private EctConsultationFormRequestUtil load(boolean demographicRead) {
        var security = mock(io.github.carlos_emr.carlos.managers.SecurityInfoManager.class);
        org.mockito.Mockito.lenient()
                .when(security.hasPrivilege(org.mockito.ArgumentMatchers.any(), eq("_demographic"), eq("r"),
                        org.mockito.ArgumentMatchers.<String>isNull()))
                .thenReturn(demographicRead);
        registerMock(io.github.carlos_emr.carlos.managers.SecurityInfoManager.class, security);
        var properties = io.github.carlos_emr.CarlosProperties.getInstance();
        String previous = properties.getProperty("ENABLE_HEALTH_CARE_TEAM_IN_CONSULTATION_REQUESTS");
        properties.setProperty("ENABLE_HEALTH_CARE_TEAM_IN_CONSULTATION_REQUESTS", "true");
        try {
            var util = new EctConsultationFormRequestUtil();
            util.estRequestFromId(mockLoggedInInfo, "77");
            return util;
        } finally {
            if (previous == null) properties.remove("ENABLE_HEALTH_CARE_TEAM_IN_CONSULTATION_REQUESTS");
            else properties.setProperty("ENABLE_HEALTH_CARE_TEAM_IN_CONSULTATION_REQUESTS", previous);
        }
    }

    private io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao directoryWithAnUnrelatedSpecialist40() {
        // A directory specialist that happens to share the team contact's id 40.
        var directory = mock(io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao.class);
        var unrelated = new io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist();
        unrelated.setSalutation("Dr.");
        unrelated.setFirstName("Other");
        unrelated.setLastName("DIRECTORY");
        unrelated.setProfessionalLetters("MD");
        unrelated.setPhoneNumber("555-0900");
        org.mockito.Mockito.lenient().when(directory.find(40)).thenReturn(unrelated);
        registerMock(io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao.class, directory);
        return directory;
    }

    @Test
    @DisplayName("should print a health-care-team contact with its own values, never a directory row sharing its id")
    void shouldPrintTheTeamContactsOwnValues_whenADirectorySpecialistSharesItsId() {
        var directory = directoryWithAnUnrelatedSpecialist40();
        var contact = new io.github.carlos_emr.carlos.commn.model.ProfessionalContact();
        contact.setId(40);
        contact.setFirstName("Nora");
        contact.setLastName("NURSE");
        contact.setAddress("8 Care Rd");
        contact.setCity("Testville");
        contact.setProvince("ON");
        contact.setWorkPhone("555-0500");
        contact.setFax("555-0501");
        contact.setCpso("12345");
        when(mockContactDao.find((Object) 40)).thenReturn(contact);
        request(null, link(io.github.carlos_emr.carlos.commn.model.DemographicContact.TYPE_CONTACT, "Professional", "40"));

        var consultant = load(true).getProfessionalSpecialist();

        assertThat(consultant.getFormattedTitle()).isEqualTo("NURSE, Nora");
        assertThat(consultant.getPhoneNumber()).isEqualTo("555-0500");
        assertThat(consultant.getFaxNumber()).isEqualTo("555-0501");
        assertThat(consultant.getStreetAddress()).isEqualTo("8 Care Rd, Testville, ON");
        assertThat(consultant.getId()).isNull();
        verify(directory, never()).find(40);
    }

    @Test
    @DisplayName("should print a team contact without a phone or CPSO number, as a CDS import creates one")
    void shouldPrintBlankValues_whenTheTeamContactHasNoPhoneOrCpso() {
        directoryWithAnUnrelatedSpecialist40();
        var contact = new io.github.carlos_emr.carlos.commn.model.ProfessionalContact();
        contact.setId(40);
        contact.setFirstName("Nora");
        contact.setLastName("NURSE");
        when(mockContactDao.find((Object) 40)).thenReturn(contact);
        request(null, link(io.github.carlos_emr.carlos.commn.model.DemographicContact.TYPE_CONTACT, "professional", "40"));

        var consultant = load(true).getProfessionalSpecialist();

        assertThat(consultant.getFormattedTitle()).isEqualTo("NURSE, Nora");
        assertThat(consultant.getPhoneNumber()).isNull();
        assertThat(consultant.getFaxNumber()).isNull();
        assertThat(consultant.getStreetAddress()).isEmpty();
    }

    @Test
    @DisplayName("should print the directory specialist when the request has no team contact, or one the form never offers")
    void shouldPrintTheDirectorySpecialist_whenTheRequestHasNoProfessionalTeamContact() {
        directoryWithAnUnrelatedSpecialist40();
        var specialist = new io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist();
        specialist.setLastName("SPECIALIST");
        specialist.setFirstName("Sam");
        // A request saved before the health care team was turned on has no link at all.
        request(specialist, null);
        assertThat(load(true).getProfessionalSpecialist()).isSameAs(specialist);
        // A directory specialist on the team is the request's own specialist.
        request(specialist, link(io.github.carlos_emr.carlos.commn.model.DemographicContact.TYPE_PROFESSIONALSPECIALIST, "professional", "9001"));
        assertThat(load(true).getProfessionalSpecialist()).isSameAs(specialist);
        // A professional link to a personal Contact row, or with an unreadable id, names no consultant.
        when(mockContactDao.find((Object) 40)).thenReturn(new io.github.carlos_emr.carlos.commn.model.Contact());
        request(null, link(io.github.carlos_emr.carlos.commn.model.DemographicContact.TYPE_CONTACT, "professional", "40"));
        assertThat(load(true).getProfessionalSpecialist()).isNull();
        request(null, link(io.github.carlos_emr.carlos.commn.model.DemographicContact.TYPE_CONTACT, "professional", "forty"));
        assertThat(load(true).getProfessionalSpecialist()).isNull();
    }

    /** A directory where specialist 77, the request's own id, is an unrelated specialist. */
    private io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao directoryWithAnUnrelatedSpecialist77() {
        var directory = mock(io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao.class);
        var unrelated = new io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist();
        unrelated.setLastName("UNRELATED");
        unrelated.setPhoneNumber("555-0900");
        unrelated.setFaxNumber("555-0999");
        unrelated.setStreetAddress("99 Elsewhere St");
        org.mockito.Mockito.lenient().when(directory.find((Object) 77)).thenReturn(unrelated);
        registerMock(io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao.class, directory);
        return directory;
    }

    @Test
    @DisplayName("should show the request's own specialist's phone, fax and address, not those of the specialist sharing the request's id")
    void shouldShowTheRequestsOwnSpecialist_whenAnotherSpecialistSharesTheRequestId() {
        var directory = directoryWithAnUnrelatedSpecialist77();
        var specialist = new io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist();
        org.springframework.test.util.ReflectionTestUtils.setField(specialist, "id", 5);
        specialist.setLastName("SPECIALIST");
        specialist.setPhoneNumber("555-0400");
        specialist.setFaxNumber("555-0401");
        specialist.setStreetAddress("7 Consult Way");
        // The request carries its own specialist; the directory is never searched by the request's id.
        request(specialist, null);

        var util = load(true);

        assertThat(util.specPhone).isEqualTo("555-0400");
        assertThat(util.specFax).isEqualTo("555-0401");
        assertThat(util.specAddr).isEqualTo("7 Consult Way");
        verify(directory, never()).find((Object) 77);
    }

    @Test
    @DisplayName("should leave the consultant's phone, fax and address empty when the request's specialist is gone")
    void shouldLeaveConsultantContactEmpty_whenTheRequestsSpecialistIsGone() {
        var directory = directoryWithAnUnrelatedSpecialist77();
        request(null, null);

        var util = load(true);

        assertThat(util.specPhone).isNull();
        assertThat(util.specFax).isNull();
        assertThat(util.specAddr).isNull();
        verify(directory, never()).find((Object) 77);
    }

    @Test
    @DisplayName("should require demographic read rights to print a team contact")
    void shouldRefuseTheTeamContact_withoutDemographicReadRights() {
        directoryWithAnUnrelatedSpecialist40();
        var contact = new io.github.carlos_emr.carlos.commn.model.ProfessionalContact();
        contact.setId(40);
        when(mockContactDao.find((Object) 40)).thenReturn(contact);
        request(null, link(io.github.carlos_emr.carlos.commn.model.DemographicContact.TYPE_CONTACT, "professional", "40"));

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> load(false))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_demographic)");
    }
}
