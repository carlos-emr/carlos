/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.utility;

import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.model.ProfessionalContact;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * {@link DemographicContactCreator#convertProfessionalContactAsProfessionalSpecialist}: the contact
 * editor's conversion of a professional contact into the directory specialist it edits. It is
 * guarded by {@code _demographic} read rights, merges into the existing specialist for a positive
 * id, and never stores the text "null" for a missing phone or CPSO number.
 */
@Tag("unit")
class DemographicContactCreatorSpecialistConversionUnitTest extends CarlosUnitTestBase {

    private final ProfessionalSpecialistDao specialists = mock(ProfessionalSpecialistDao.class);
    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final LoggedInInfo user = new LoggedInInfo();

    @BeforeEach
    void installCollaborators() {
        registerMock(ProfessionalSpecialistDao.class, specialists);
        registerMock(SecurityInfoManager.class, security);
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("r"), (String) isNull())).thenReturn(true);
    }

    @Test
    void shouldUseCurrentCollaborators_whenTheSpringContextChanges() {
        var original = new ProfessionalSpecialist(7);
        when(specialists.find((Object) 7)).thenReturn(original);
        assertThat(DemographicContactCreator.convertProfessionalContactAsProfessionalSpecialist(user, contact(7),
                security, specialists))
                .isSameAs(original);

        var currentDao = mock(ProfessionalSpecialistDao.class);
        var currentSecurity = mock(SecurityInfoManager.class);
        assertThatThrownBy(() -> DemographicContactCreator.convertProfessionalContactAsProfessionalSpecialist(user,
                contact(7), currentSecurity, currentDao))
                .isInstanceOf(SecurityException.class);
        var unchanged = new ProfessionalSpecialist(7);
        unchanged.setLastName("Original");
        assertThatThrownBy(() -> DemographicContactCreator.copySpecialistDetails(user, contact(7), unchanged,
                currentSecurity))
                .isInstanceOf(SecurityException.class);
        assertThat(unchanged.getLastName()).isEqualTo("Original");
        verifyNoInteractions(currentDao);

        when(currentSecurity.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("r"), (String) isNull()))
                .thenReturn(true);
        var current = new ProfessionalSpecialist(7);
        when(currentDao.find((Object) 7)).thenReturn(current);
        assertThat(DemographicContactCreator.convertProfessionalContactAsProfessionalSpecialist(user, contact(7),
                currentSecurity, currentDao))
                .isSameAs(current);
    }

    @Test
    void shouldDisplayTheSpecialistsOwnPrivateAndCellNumbers_inTheHealthCareTeamEditor() {
        var specialist = new ProfessionalSpecialist();
        specialist.setPhoneNumber("604-555-0100");
        specialist.setPrivatePhoneNumber("604-555-0101");
        specialist.setCellPhoneNumber("604-555-0102");
        var shown = DemographicContactCreator.buildContact(specialist);
        assertThat(shown.getResidencePhone()).isEqualTo("604-555-0101");
        assertThat(shown.getCellPhone()).isEqualTo("604-555-0102");
    }

    @Test
    void shouldCompareTheActualSplitWorkNumberAndExtension_whenThePhysicalColumnIsJoined() {
        var row = new ProfessionalSpecialist(37);
        row.setPhoneNumber("604-555-0100 x22");
        var shown = DemographicContactCreator.buildContact(row);
        assertThat(shown.getWorkPhone()).isEqualTo("604-555-0100");
        assertThat(shown.getWorkPhoneExtension()).isEqualTo("22");
        var request = new org.springframework.mock.web.MockHttpServletRequest();
        request.setParameter("workPhone", shown.getWorkPhone());
        request.setParameter("workPhoneExtension", "22");
        assertThat(DemographicContactCreator.specialistPhones(request, row).check().toStore()).isEmpty();
        request.setParameter("workPhone", "604-555-0101 x33");
        assertThat(DemographicContactCreator.specialistPhones(request, row).check().errors())
                .containsEntry("workPhone", "phone.error.extensionConflict");
        request.removeParameter("workPhone");
        request.setParameter("workPhoneExtension", "33");
        var form = DemographicContactCreator.specialistPhones(request, row);
        var checked = form.check();
        assertThat(checked.toStore()).containsEntry("workPhone", "+16045550100;ext=33");
        form.save(checked, () -> {}, row::getId,
                mock(io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao.class),
                mock(org.springframework.transaction.PlatformTransactionManager.class));
        assertThat(row.phoneNumberAsNumber().stored()).isEqualTo("+16045550100;ext=33");
    }

    @Test
    void shouldArchiveAJoinedSpecialistFixUnderItsPhysicalColumn() {
        var row = new ProfessionalSpecialist(37);
        var req = new org.springframework.mock.web.MockHttpServletRequest();
        req.setParameter("workPhone", "604=555-0100");
        req.setParameter("workPhoneExtension", "22");
        var form = DemographicContactCreator.specialistPhones(req, row);
        var checked = form.check();
        assertThat(checked.serverFixes()).singleElement().satisfies(fix -> {
            assertThat(fix.table()).isEqualTo("professionalSpecialists");
            assertThat(fix.field()).isEqualTo("phone");
            assertThat(fix.before()).isEqualTo("604=555-0100 ext 22");
            assertThat(fix.after()).isEqualTo("+16045550100;ext=22");
        });
        var tx = mock(org.springframework.transaction.PlatformTransactionManager.class);
        var archive = mock(io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao.class);
        form.save(checked, () -> {}, row::getId, archive, tx);
        var records = org.mockito.ArgumentCaptor.<java.util.List<io.github.carlos_emr.carlos.phone.archive.PhoneOriginalRow>>captor();
        var writes = org.mockito.Mockito.inOrder(tx, archive);
        writes.verify(tx).getTransaction(any());
        writes.verify(archive).save(records.capture(), eq("37"));
        writes.verify(tx).commit(any());
        assertThat(records.getValue()).singleElement().satisfies(stored -> {
            assertThat(stored.rowKey()).isEqualTo("37");
            assertThat(stored.after()).isEqualTo(row.phoneNumberAsNumber().stored());
        });
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldArchiveTheFinalPhoneAndFaxValues_whenTheSpecialistIsWritten(boolean clearedByWriter) {
        var row = new ProfessionalSpecialist(37);
        var request = new org.springframework.mock.web.MockHttpServletRequest();
        request.setParameter("workPhone", "604=555-0100");
        request.setParameter("fax", "604=555-0101");
        request.setParameter("residencePhone", "604=555-0102");
        request.setParameter("cellPhone", "604=555-0103");
        var form = DemographicContactCreator.specialistPhones(request, row);
        var checked = form.requireValid();
        var tx = mock(org.springframework.transaction.PlatformTransactionManager.class);
        var archive = mock(io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao.class);
        form.save(checked, () -> {
            if (clearedByWriter) {
                row.setPhoneNumber(null);
                row.setFaxNumber(null);
            }
        }, row::getId, archive, tx);

        var records = org.mockito.ArgumentCaptor.<java.util.List<io.github.carlos_emr.carlos.phone.archive.PhoneOriginalRow>>captor();
        org.mockito.Mockito.verify(archive).save(records.capture(), eq("37"));
        assertThat(records.getValue()).extracting(item -> item.field(), item -> item.after())
                .containsExactlyInAnyOrder(
                        org.assertj.core.api.Assertions.tuple("phone", clearedByWriter ? null : "+16045550100"),
                        org.assertj.core.api.Assertions.tuple("fax", clearedByWriter ? null : "+16045550101"),
                        org.assertj.core.api.Assertions.tuple("privatePhoneNumber", "+16045550102"),
                        org.assertj.core.api.Assertions.tuple("cellPhoneNumber", "+16045550103"));
    }

    private static ProfessionalContact contact(Integer id) {
        ProfessionalContact contact = new ProfessionalContact();
        contact.setId(id);
        contact.setFirstName("FAKE");
        contact.setLastName("Consultant");
        contact.setAddress("1 FAKE Street");
        contact.setCity("Faketown");
        contact.setPostal("A1A 1A1");
        contact.setProvince("ON");
        contact.setCountry("CA");
        contact.setFax("555-0101");
        return contact;
    }

    @Test
    @DisplayName("should refuse the conversion without demographic read rights")
    void shouldThrowSecurityException_withoutDemographicReadRight() {
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("r"), (String) isNull())).thenReturn(false);

        ProfessionalContact submitted = contact(7);

        assertThatThrownBy(() -> DemographicContactCreator.convertProfessionalContactAsProfessionalSpecialist(user,
                submitted, security, specialists))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_demographic)");
        verifyNoInteractions(specialists);
    }

    @Test
    @DisplayName("should build a new specialist with phone extension and trimmed number for a contact without an id")
    void shouldBuildNewSpecialist_forContactWithoutId() {
        ProfessionalContact submitted = contact(null);
        submitted.setWorkPhone(" 555-0100 ");
        submitted.setWorkPhoneExtension(" 12 ");
        submitted.setCpso(" 999998 ");

        ProfessionalSpecialist converted =
                DemographicContactCreator.convertProfessionalContactAsProfessionalSpecialist(user, submitted,
                        security, specialists);

        verifyNoInteractions(specialists);
        assertThat(converted.getId()).isNull();
        assertThat(converted.getLastName()).isEqualTo("Consultant");
        assertThat(converted.getPhoneNumber()).isEqualTo("555-0100 ext 12");
        assertThat(converted.getReferralNo()).isEqualTo("999998");
        assertThat(converted.getFaxNumber()).isEqualTo("555-0101");
        assertThat(converted.getStreetAddress()).contains("1 FAKE Street").contains("Faketown");
    }

    @Test
    @DisplayName("should merge into the existing specialist and keep missing phone and number empty")
    void shouldMergeIntoExistingSpecialist_forPositiveId() {
        ProfessionalSpecialist existing = new ProfessionalSpecialist();
        existing.setStreetAddress("9 FAKE Old Road, Oldtown, B2B 2B2, ON, CA");
        existing.setPhoneNumber("555-0199");
        existing.setReferralNo("111111");
        when(specialists.find((Object) 7)).thenReturn(existing);
        ProfessionalContact submitted = contact(7);
        submitted.setWorkPhoneExtension("12");

        ProfessionalSpecialist converted =
                DemographicContactCreator.convertProfessionalContactAsProfessionalSpecialist(user, submitted,
                        security, specialists);

        assertThat(converted).isSameAs(existing);
        assertThat(converted.getStreetAddress()).contains("1 FAKE Street").doesNotContain("Old Road");
        // No work phone: the extension alone is not stored, and nothing reads "null".
        assertThat(converted.getPhoneNumber()).isNull();
        assertThat(converted.getReferralNo()).isNull();
    }

    @Test
    @DisplayName("should keep the stored address text when the submitted address is unchanged")
    void shouldKeepStoredAddress_whenAddressUnchanged() {
        ProfessionalSpecialist existing = new ProfessionalSpecialist();
        existing.setStreetAddress(SpecialistContactAddress.write(null, contact(7)));
        // The entity setter normalises the text; compare with what it actually holds.
        String stored = existing.getStreetAddress();
        when(specialists.find((Object) 7)).thenReturn(existing);
        ProfessionalContact submitted = contact(7);
        submitted.setWorkPhone("555-0100");

        ProfessionalSpecialist converted =
                DemographicContactCreator.convertProfessionalContactAsProfessionalSpecialist(user, submitted,
                        security, specialists);

        assertThat(converted.getStreetAddress()).isSameAs(stored);
        assertThat(converted.getPhoneNumber()).isEqualTo("555-0100");
    }
}
