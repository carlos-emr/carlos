/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.utility;

import java.util.ConcurrentModificationException;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.commn.model.ProfessionalContact;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilege;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilegePrimaryKey;
import io.github.carlos_emr.carlos.daos.security.SecobjprivilegeDao;
import io.github.carlos_emr.carlos.daos.security.SecuserroleDao;
import io.github.carlos_emr.carlos.model.security.Secuserrole;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Real-database transactional integration tests for {@link SpecialistContactEditPersister}
 * verifying pessimistic row locking, optimistic version verification, rollback on invalid
 * addresses, and {@code _demographic} write-privilege enforcement (#6134).
 *
 * @since 2026-12-03
 */
@Tag("integration")
@Tag("dao")
@Tag("demographic")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class SpecialistContactEditPersisterIntegrationTest extends CarlosTestBase {

    private static final String WRITER_PROVIDER = "986134";
    private static final String READER_PROVIDER = "986135";
    private static final String WRITER_ROLE = "fake_spec_w_6134";
    private static final String READER_ROLE = "fake_spec_r_6134";

    @Autowired
    private SpecialistContactEditPersister persister;

    @Autowired
    private ProfessionalSpecialistDao specialistDao;

    @Autowired
    private SecuserroleDao secUserRoleDao;

    @Autowired
    private SecRoleDao secRoleDao;

    @Autowired
    private SecobjprivilegeDao secobjprivilegeDao;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    private Integer specialistId;

    @AfterEach
    void cleanUpCommittedData() {
        try {
            new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
                if (specialistId != null) {
                    entityManager.createQuery("delete from ProfessionalSpecialist p where p.id = :id")
                            .setParameter("id", specialistId)
                            .executeUpdate();
                }
                entityManager.createQuery("delete from Secuserrole r where r.providerNo in (:p1, :p2)")
                        .setParameter("p1", WRITER_PROVIDER)
                        .setParameter("p2", READER_PROVIDER)
                        .executeUpdate();
                entityManager.createQuery("delete from SecObjPrivilege p where p.id.roleUserGroup in (:r1, :r2)")
                        .setParameter("r1", WRITER_ROLE)
                        .setParameter("r2", READER_ROLE)
                        .executeUpdate();
            });
        } finally {
            specialistId = null;
        }
    }

    private LoggedInInfo loggedInAs(String providerNo, String roleName, String privilege) {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            Secuserrole role = new Secuserrole();
            role.setProviderNo(providerNo);
            role.setRoleName(roleName);
            role.setActiveyn(1);
            role.setLastUpdateDate(new java.util.Date());
            entityManager.persist(role);

            SecObjPrivilege grant = new SecObjPrivilege();
            grant.setId(new SecObjPrivilegePrimaryKey(roleName, "_demographic"));
            grant.setPrivilege(privilege);
            grant.setPriority(0);
            grant.setProviderNo(providerNo);
            entityManager.persist(grant);
            entityManager.flush();
        });
        Provider provider = new Provider();
        provider.setProviderNo(providerNo);
        LoggedInInfo info = new LoggedInInfo();
        info.setLoggedInProvider(provider);
        return info;
    }

    private ProfessionalSpecialist createCommittedSpecialist(String address) {
        Integer savedId = new TransactionTemplate(transactionManager).execute(status -> {
            ProfessionalSpecialist specialist = new ProfessionalSpecialist();
            specialist.setFirstName("Synthetic");
            specialist.setLastName("Cardiologist");
            specialist.setStreetAddress(address);
            specialist.setPhoneNumber("416-555-0190");
            specialist.setFaxNumber("416-555-0191");
            specialist.setReferralNo("REF6134");
            specialistDao.persist(specialist);
            entityManager.flush();
            return specialist.getId();
        });
        specialistId = savedId;
        return specialistDao.find(savedId);
    }

    private static ProfessionalContact editedContact(int id, String street, String city, String postal,
                                                     String province, String country) {
        ProfessionalContact contact = new ProfessionalContact();
        contact.setId(id);
        contact.setFirstName("Synthetic");
        contact.setLastName("Cardiologist");
        contact.setAddress(street);
        contact.setCity(city);
        contact.setPostal(postal);
        contact.setProvince(province);
        contact.setCountry(country);
        contact.setWorkPhone("416-555-0190");
        contact.setFax("416-555-0191");
        contact.setCpso("REF6134");
        return contact;
    }

    @Test
    void shouldRefuseAndSaveNothing_whenAChangedValueIsNotANumber() {
        var writer = loggedInAs(WRITER_PROVIDER, WRITER_ROLE, "w");
        var initial = createCommittedSpecialist("1 Test St, Testville, A1A 1A1, ON, CA, ");
        String before = SpecialistContactEditVersion.of(initial);
        var contact = editedContact(initial.getId(), "2 Test St", "Testville", "A1A 1A1", "ON", "CA");
        var request = new org.springframework.mock.web.MockHttpServletRequest();
        request.setParameter("workPhone", "604-555-0100");
        request.setParameter("fax", "604-555-0101 (mom)");
        assertThatThrownBy(() -> persister.update(writer, contact, before, request, null))
                .isInstanceOf(io.github.carlos_emr.carlos.phone.PhoneColumnForm.Refused.class);
        assertThat(SpecialistContactEditVersion.of(specialistDao.find(initial.getId()))).isEqualTo(before);
    }

    @Test
    void shouldRefuseChangedExtensionForClearedNumberBeforeUpdatingSpecialist() {
        var writer = loggedInAs(WRITER_PROVIDER, WRITER_ROLE, "w");
        var initial = createCommittedSpecialist("1 Test St, Testville, A1A 1A1, ON, CA,");
        var contact = editedContact(initial.getId(), "2 Test St", "Testville", "A1A 1A1", "ON", "CA");
        var request = new MockHttpServletRequest();
        request.setParameter("workPhone", "");
        request.setParameter("workPhoneExtension", "22");
        request.setParameter("fax", "604-555-0110");
        var before = committedFields();

        assertThatThrownBy(() -> persister.update(writer, contact, SpecialistContactEditVersion.of(initial), request, null))
                .isInstanceOf(io.github.carlos_emr.carlos.phone.PhoneColumnForm.Refused.class);

        assertThat(committedFields()).containsExactly(before);
    }

    @ParameterizedTest
    @CsvSource({"6045550100, '', +16045550100", "(604) 555-0100, '', +16045550100",
            "1-604-555-0100 x22, '', +16045550100;ext=22", "604-555-0100, 33, +16045550100;ext=33",
            "'', '',"})
    void shouldSaveTheStoredForm_forEachUsualStyle(String number, String extension, String stored) {
        var writer = loggedInAs(WRITER_PROVIDER, WRITER_ROLE, "w");
        var initial = createCommittedSpecialist("1 Test St, Testville, A1A 1A1, ON, CA,");
        var contact = editedContact(initial.getId(), "2 Test St", "Testville", "A1A 1A1", "ON", "CA");
        var request = new MockHttpServletRequest();
        request.setParameter("workPhone", number);
        request.setParameter("workPhoneExtension", extension);

        persister.update(writer, contact, SpecialistContactEditVersion.of(initial), request, null);

        assertThat(committedFields()).startsWith("2 Test St, Testville, A1A 1A1, ON, CA,", stored);
    }

    @Test
    void shouldWriteNoContactField_whenNoneWasChanged() {
        var writer = loggedInAs(WRITER_PROVIDER, WRITER_ROLE, "w");
        createCommittedSpecialist("1 Test St, Testville, A1A 1A1, ON, CA,");
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> entityManager.createNativeQuery(
                "update professionalSpecialists set phone = ?1, privatePhoneNumber = ?2, cellPhoneNumber = null,"
                        + " fax = ?3 where specId = ?4")
                .setParameter(1, "  old desk  ").setParameter(2, " 604.555.0104 ")
                .setParameter(3, "  old fax  ").setParameter(4, specialistId).executeUpdate());
        var initial = specialistDao.find(specialistId);
        var shown = DemographicContactCreator.buildContact(initial);
        var request = new MockHttpServletRequest();
        request.setParameter("workPhone", shown.getWorkPhone());
        request.setParameter("workPhoneExtension", "");
        request.setParameter("residencePhone", shown.getResidencePhone());
        request.setParameter("cellPhone", "");
        request.setParameter("fax", shown.getFax());
        var contact = editedContact(specialistId, "2 Test St", "Testville", "A1A 1A1", "ON", "CA");

        persister.update(writer, contact, SpecialistContactEditVersion.of(initial), request, null);

        assertThat(committedFields()).containsExactly("2 Test St, Testville, A1A 1A1, ON, CA,",
                "  old desk  ", " 604.555.0104 ", null, "  old fax  ");
    }

    @ParameterizedTest(name = "directory {0}, shown {1}")
    @CsvSource(nullValues = "-", value = {
            "Cardiology, Family Doctor, Cardiology", "5, 64, 5", "-, Family Doctor, -", "64, 64, Family Doctor",
            "64, -, Family Doctor"})
    void shouldReplaceTheDirectorysSpecialty_onlyWhenItWasShown(String stored, String shown, String expected) {
        var writer = loggedInAs(WRITER_PROVIDER, WRITER_ROLE, "w");
        createCommittedSpecialist("1 Test St, Testville, A1A 1A1, ON, CA,");
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> entityManager
                .createQuery("update ProfessionalSpecialist p set p.specialtyType = :type where p.id = :id")
                .setParameter("type", stored).setParameter("id", specialistId).executeUpdate());
        var initial = specialistDao.find(specialistId);
        var contact = editedContact(specialistId, "2 Test St", "Testville", "A1A 1A1", "ON", "CA");
        contact.setSpecialty("Family Doctor");

        persister.update(writer, contact, SpecialistContactEditVersion.of(initial), new MockHttpServletRequest(), shown);

        assertThat(committedFields()[0]).isEqualTo("2 Test St, Testville, A1A 1A1, ON, CA,");
        assertThat(new TransactionTemplate(transactionManager).<Object>execute(status -> entityManager
                .createNativeQuery("select specType from professionalSpecialists where specId = ?1")
                .setParameter(1, specialistId).getSingleResult())).isEqualTo(expected);
    }

    private Object[] committedFields() {
        return new TransactionTemplate(transactionManager).execute(status -> (Object[]) entityManager.createNativeQuery(
                "select address, phone, privatePhoneNumber, cellPhoneNumber, fax from professionalSpecialists where specId = ?1")
                .setParameter(1, specialistId).getSingleResult());
    }

    @Test
    void shouldPersistAddressUpdateAndRefreshTimestamp_whenVersionMatches() {
        LoggedInInfo writer = loggedInAs(WRITER_PROVIDER, WRITER_ROLE, "w");
        ProfessionalSpecialist initial = createCommittedSpecialist("100 King St, Toronto, M5V 1A1, ON, CA, ");
        String version = SpecialistContactEditVersion.of(initial);

        ProfessionalContact submitted = editedContact(initial.getId(), "250 University Ave", "Toronto", "M5H 3E5", "ON", "CA");
        ProfessionalSpecialist updated = persister.update(writer, submitted, version);

        assertThat(updated.getStreetAddress()).isEqualTo("250 University Ave, Toronto, M5H 3E5, ON, CA,");
        assertThat(updated.getLastUpdated()).isNotNull();

        ProfessionalSpecialist reloaded = specialistDao.find(initial.getId());
        assertThat(reloaded.getStreetAddress()).isEqualTo("250 University Ave, Toronto, M5H 3E5, ON, CA,");
    }

    @Test
    void shouldRejectStaleVersion_withoutMutatingCommittedSpecialist() {
        LoggedInInfo writer = loggedInAs(WRITER_PROVIDER, WRITER_ROLE, "w");
        ProfessionalSpecialist initial = createCommittedSpecialist("100 King St, Toronto, M5V 1A1, ON, CA,");
        String staleVersion = SpecialistContactEditVersion.of(initial);

        // Concurrent writer commits first.
        ProfessionalContact firstEdit = editedContact(initial.getId(), "200 Bloor St", "Toronto", "M5S 1T8", "ON", "CA");
        persister.update(writer, firstEdit, staleVersion);

        // Second writer submits with the stale version token.
        ProfessionalContact conflictingEdit = editedContact(initial.getId(), "300 Yonge St", "Toronto", "M5B 1R4", "ON", "CA");
        assertThatThrownBy(() -> persister.update(writer, conflictingEdit, staleVersion))
                .isInstanceOf(ConcurrentModificationException.class);

        ProfessionalSpecialist reloaded = specialistDao.find(initial.getId());
        assertThat(reloaded.getStreetAddress()).isEqualTo("200 Bloor St, Toronto, M5S 1T8, ON, CA,");
    }

    @Test
    void shouldRollBackInvalidCommaAddress_withoutMutatingCommittedSpecialist() {
        LoggedInInfo writer = loggedInAs(WRITER_PROVIDER, WRITER_ROLE, "w");
        ProfessionalSpecialist initial = createCommittedSpecialist("100 King St, Toronto, M5V 1A1, ON, CA,");
        String version = SpecialistContactEditVersion.of(initial);

        ProfessionalContact invalidEdit = editedContact(initial.getId(), "100 King St, Suite 9", "Toronto", "M5V 1A1", "ON", "CA");
        assertThatThrownBy(() -> persister.update(writer, invalidEdit, version))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("commas");

        ProfessionalSpecialist reloaded = specialistDao.find(initial.getId());
        assertThat(reloaded.getStreetAddress()).isEqualTo("100 King St, Toronto, M5V 1A1, ON, CA,");
    }

    @Test
    void shouldRefuseUpdate_whenCallerLacksDemographicWritePrivilege() {
        LoggedInInfo reader = loggedInAs(READER_PROVIDER, READER_ROLE, "r");
        ProfessionalSpecialist initial = createCommittedSpecialist("100 King St, Toronto, M5V 1A1, ON, CA,");
        String version = SpecialistContactEditVersion.of(initial);

        io.github.carlos_emr.carlos.managers.SecurityInfoManagerImpl realSecurity =
                new io.github.carlos_emr.carlos.managers.SecurityInfoManagerImpl();
        ReflectionTestUtils.setField(realSecurity, "secUserRoleDao", secUserRoleDao);
        ReflectionTestUtils.setField(realSecurity, "secRoleDao", secRoleDao);
        ReflectionTestUtils.setField(realSecurity, "secobjprivilegeDao", secobjprivilegeDao);
        SpecialistContactEditPersister enforcedPersister = new SpecialistContactEditPersister(realSecurity,
                specialistDao, org.mockito.Mockito.mock(io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao.class),
                transactionManager);
        ReflectionTestUtils.setField(enforcedPersister, "entityManager", entityManager);

        ProfessionalContact submitted = editedContact(initial.getId(), "999 Blocked Rd", "Toronto", "M5V 9Z9", "ON", "CA");
        assertThatThrownBy(() -> new TransactionTemplate(transactionManager)
                .execute(status -> enforcedPersister.update(reader, submitted, version)))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_demographic)");

        ProfessionalSpecialist reloaded = specialistDao.find(initial.getId());
        assertThat(reloaded.getStreetAddress()).isEqualTo("100 King St, Toronto, M5V 1A1, ON, CA,");
    }
}
