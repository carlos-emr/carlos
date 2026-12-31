/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.commn.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.concurrent.BrokenBarrierException;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.persistenceunit.PersistenceManagedTypes;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.ContactDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicContactDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicContactDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicContact;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.IsolatedJpaTestDatabase;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.EntityManagerFactory;

/**
 * The contacts of a patient as the database holds them after the transaction of the service: everything the user sent, or
 * nothing.
 *
 * @since 2026-12-31
 */
@DisplayName("Storing the contacts of a patient")
@ExtendWith(SpringExtension.class)
@ContextConfiguration(classes = PatientContactServiceIntegrationTest.Config.class)
@Tag("integration")
@Tag("demographic")
class PatientContactServiceIntegrationTest extends CarlosUnitTestBase {

    private static final AtomicInteger NEXT_PATIENT = new AtomicInteger(8800);
    /** Longer than the column of the role: the database refuses the row. */
    private static final String TOO_LONG = "x".repeat(300);

    @Autowired private PatientContactService service;
    @Autowired private DemographicContactDao links;
    @Autowired private DemographicDao patients;
    @Autowired private JdbcTemplate jdbc;

    private final LoggedInInfo user = mock(LoggedInInfo.class);
    private int patient;
    private int relative;

    @BeforeEach
    void setUp() {
        patient = NEXT_PATIENT.getAndAdd(2);
        relative = patient + 1;
        when(user.getLoggedInProviderNo()).thenReturn("999998");
        Demographic record = mock(Demographic.class);
        when(record.getSex()).thenReturn("F");
        when(patients.getDemographicById(any())).thenReturn(record);
        jdbc.update("INSERT INTO demographic (demographic_no) VALUES (?)", patient);
    }

    private static PatientContactService.Entry relative(int id, int contact, String role) {
        return new PatientContactService.Entry(id, DemographicContact.TYPE_DEMOGRAPHIC, "" + contact, role,
                "FAKE note", true, true, true, true);
    }

    private static PatientContactService.Entry directoryEntry(String contact, String role) {
        return new PatientContactService.Entry(0, DemographicContact.TYPE_CONTACT, contact, role, "", false, false, true,
                true);
    }

    private List<DemographicContact> stored(int owner) {
        return links.findByDemographicNo(owner);
    }

    @Test
    void shouldStoreBothListsAndTheLinkBack_whenTheListsAreSaved() {
        service.saveLists(user, patient, List.of(relative(0, relative, "Mother")),
                List.of(directoryEntry("77", "Pharmacist")), List.of());

        assertThat(stored(patient)).extracting(DemographicContact::getCategory, DemographicContact::getContactId,
                        DemographicContact::getRole, DemographicContact::getSdm, DemographicContact::getCreator)
                .containsExactlyInAnyOrder(
                        tuple("personal", "" + relative, "Mother", "true", "999998"),
                        tuple("professional", "77", "Pharmacist", "", "999998"));
        assertThat(stored(relative)).extracting(DemographicContact::getContactId, DemographicContact::getRole,
                        DemographicContact::getSdm, DemographicContact::getEc)
                .containsExactly(tuple("" + patient, "Daughter", "", ""));
    }

    @Test
    void shouldChangeAndRemoveTogether_whenTheListsAreSavedAgain() {
        service.saveLists(user, patient, List.of(relative(0, relative, "Friend")),
                List.of(directoryEntry("77", "Pharmacist")), List.of());
        int friend = id("Friend");
        int pharmacist = id("Pharmacist");

        service.saveLists(user, patient, List.of(relative(friend, relative, "Neighbour")), List.of(),
                List.of(pharmacist, 0));

        assertThat(stored(patient)).extracting(DemographicContact::getId, DemographicContact::getRole)
                .containsExactly(tuple(friend, "Neighbour"));
        assertThat(links.find(pharmacist).isDeleted()).isTrue();
    }

    @Test
    void shouldStoreNothing_whenTheDatabaseRefusesALaterRow() {
        service.saveLists(user, patient, List.of(relative(0, relative, "Friend")), List.of(), List.of());
        int friend = id("Friend");
        List<PatientContactService.Entry> personal = List.of(relative(friend, relative, "Neighbour"));
        List<PatientContactService.Entry> professional =
                List.of(directoryEntry("77", "Pharmacist"), directoryEntry("78", TOO_LONG));
        List<Integer> removed = List.of();

        assertThatThrownBy(() -> service.saveLists(user, patient, personal, professional, removed))
                .isInstanceOf(RuntimeException.class);

        assertThat(stored(patient)).extracting(DemographicContact::getId, DemographicContact::getRole)
                .containsExactly(tuple(friend, "Friend"));
    }

    @Test
    void shouldStoreNothing_whenARemovedLinkIsOfAnotherPatient() {
        service.saveLists(user, relative, List.of(), List.of(directoryEntry("77", "Pharmacist")), List.of());
        int ofAnother = stored(relative).getFirst().getId();
        List<PatientContactService.Entry> professional = List.of(directoryEntry("78", "Nurse"));
        List<PatientContactService.Entry> personal = List.of();
        List<Integer> removed = List.of(ofAnother);

        assertThatThrownBy(() -> service.saveLists(user, patient, personal, professional, removed))
                .isInstanceOf(SecurityException.class);

        assertThat(stored(patient)).isEmpty();
        assertThat(stored(relative)).hasSize(1);
    }

    @Test
    void shouldLinkBackOnce_whenTwoUsersSaveTheSameRelativeAtTheSameTime() throws Exception {
        CyclicBarrier bothHaveChecked = new CyclicBarrier(2);
        Demographic record = patients.getDemographicById(patient);
        // The sex of the patient is asked for after the look for a link back, and before the first change.
        when(patients.getDemographicById(patient)).thenAnswer(call -> {
            try {
                bothHaveChecked.await(1, TimeUnit.SECONDS);
            } catch (TimeoutException | BrokenBarrierException _) {
                // The other user waits for this one to finish.
            }
            return record;
        });
        Callable<Void> saving = () -> {
            service.saveLists(user, patient, List.of(relative(0, relative, "Mother")), List.of(), List.of());
            return null;
        };

        try (ExecutorService users = Executors.newFixedThreadPool(2)) {
            for (Future<Void> saved : users.invokeAll(List.of(saving, saving))) saved.get();
        }

        assertThat(stored(relative)).extracting(DemographicContact::getContactId, DemographicContact::getRole)
                .containsExactly(tuple("" + patient, "Daughter"));
    }

    @Test
    void shouldKeepOneMember_whenTheSameOneIsAddedTwice() {
        service.addTeamMember(user, patient, DemographicContact.TYPE_CONTACT, "077", "Pharmacist");
        service.addTeamMember(user, patient, DemographicContact.TYPE_CONTACT, "77", "PHARMACIST ");

        assertThat(stored(patient)).extracting(DemographicContact::getContactId, DemographicContact::getRole)
                .containsExactly(tuple("077", "Pharmacist"));
    }

    @Test
    void shouldChangeOnlyTheRole_ofATeamMember() {
        service.saveLists(user, patient, List.of(), List.of(new PatientContactService.Entry(0,
                DemographicContact.TYPE_CONTACT, "077", "Pharmacist", "FAKE note", true, true, false, true)), List.of());
        int member = id("Pharmacist");

        service.changeTeamRole(user, patient, member, "77", "Nurse");

        assertThat(links.find(member)).extracting(DemographicContact::getRole, DemographicContact::getContactId,
                        DemographicContact::getNote, DemographicContact::getSdm, DemographicContact::getConsentToContact)
                .containsExactly("Nurse", "77", "FAKE note", "true", false);
    }

    @Test
    void shouldRefuseTheRole_whenTheMemberWasRemovedMeanwhile() {
        service.addTeamMember(user, patient, DemographicContact.TYPE_CONTACT, "77", "Pharmacist");
        int member = id("Pharmacist");
        service.remove(patient, member);

        assertThatThrownBy(() -> service.changeTeamRole(user, patient, member, "77", "Nurse"))
                .isInstanceOf(OptimisticLockingFailureException.class);

        assertThat(links.find(member)).extracting(DemographicContact::isDeleted, DemographicContact::getRole)
                .containsExactly(true, "Pharmacist");
    }

    private int id(String role) {
        return stored(patient).stream().filter(link -> role.equals(link.getRole())).findFirst().orElseThrow().getId();
    }

    @Configuration
    @EnableTransactionManagement
    static class Config {
        @Bean(destroyMethod = "close")
        IsolatedJpaTestDatabase database() throws Exception {
            return new IsolatedJpaTestDatabase("patient_contacts");
        }

        @Bean
        DataSource dataSource(IsolatedJpaTestDatabase database) {
            return database.dataSource();
        }

        @Bean
        LocalContainerEntityManagerFactoryBean entityManagerFactory(DataSource dataSource,
                IsolatedJpaTestDatabase database) {
            var factory = new LocalContainerEntityManagerFactoryBean();
            factory.setDataSource(dataSource);
            factory.setManagedTypes(PersistenceManagedTypes.of(DemographicContact.class.getName()));
            factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
            factory.setJpaPropertyMap(database.jpaProperties());
            return factory;
        }

        @Bean
        PlatformTransactionManager transactionManager(EntityManagerFactory factory) {
            return new JpaTransactionManager(factory);
        }

        @Bean
        DemographicContactDao demographicContactDao() {
            return new DemographicContactDaoImpl();
        }

        @Bean
        JdbcTemplate jdbc(DataSource dataSource) {
            return new JdbcTemplate(dataSource);
        }

        /** Locks the row of a patient in the transaction of the caller, and reads nothing else from the database. */
        @Bean
        DemographicDao demographicDao(JdbcTemplate jdbc) {
            jdbc.execute("CREATE TABLE demographic (demographic_no INT NOT NULL PRIMARY KEY)");
            DemographicDao patients = mock(DemographicDao.class);
            when(patients.lockForMerge(any())).thenAnswer(call -> !jdbc.queryForList(
                    "SELECT demographic_no FROM demographic WHERE demographic_no = ? FOR UPDATE",
                    call.getArgument(0, Integer.class)).isEmpty());
            return patients;
        }

        @Bean
        PatientContactService patientContactService(DemographicContactDao links, DemographicDao patients) {
            SecurityInfoManager rights = mock(SecurityInfoManager.class);
            when(rights.hasPrivilege(any(), any(), any(), any(String.class))).thenReturn(true);
            when(rights.isAllowedAccessToPatientRecord(any(), anyInt())).thenReturn(true);
            return new PatientContactService(links, patients, mock(ContactDao.class), mock(ProviderDao.class),
                    mock(ProfessionalSpecialistDao.class), rights);
        }
    }
}
