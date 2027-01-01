/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.commn.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.persistenceunit.PersistenceManagedTypes;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;

import io.github.carlos_emr.carlos.commn.dao.ContactDao;
import io.github.carlos_emr.carlos.commn.dao.ContactDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalContactDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalContactDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.model.Contact;
import io.github.carlos_emr.carlos.commn.model.ProfessionalContact;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao;
import io.github.carlos_emr.carlos.test.base.IsolatedJpaTestDatabase;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.SpecialistContactEditPersister;
import jakarta.persistence.EntityManagerFactory;

/**
 * Two users who change the same entry of the contact directory at the same time, on a database that holds the row.
 *
 * @since 2026-12-31
 */
@DisplayName("Saving an entry of the contact directory while a colleague changes it")
@ExtendWith(SpringExtension.class)
@ContextConfiguration(classes = ContactDirectoryPersisterIntegrationTest.Config.class)
@Tag("integration")
@Tag("demographic")
class ContactDirectoryPersisterIntegrationTest extends CarlosUnitTestBase {

    @Autowired private ContactDirectoryPersister persister;
    @Autowired private PlatformTransactionManager transactions;
    @Autowired private JdbcTemplate jdbc;

    @BeforeEach
    void setUp() {
        registerMock(PlatformTransactionManager.class, transactions);
        registerMock(PhoneOriginalDao.class, mock(PhoneOriginalDao.class));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldKeepTheNumberOfAColleague_whenBothSaveTheSameEntry(boolean professional) throws Exception {
        int entry = save(professional, null, "FAKE-Before", new MockHttpServletRequest());

        try (ExecutorService colleague = Executors.newSingleThreadExecutor()) {
            InterruptedRequest request = new InterruptedRequest(colleague, () -> jdbc.update(
                    "UPDATE Contact SET residencePhone = '+16045550177' WHERE id = ?", entry));
            request.setParameter("fax", "604-555-0133");

            save(professional, entry, "FAKE-After", request);
            request.change.get(20, TimeUnit.SECONDS);
        }

        Map<String, Object> stored = jdbc.queryForMap("SELECT * FROM Contact WHERE id = ?", entry);
        assertThat(stored).containsEntry("lastName", "FAKE-After").containsEntry("fax", "+16045550133")
                .containsEntry("residencePhone", "+16045550177");
    }

    private int save(boolean professional, Integer id, String lastName, MockHttpServletRequest request) {
        Contact entered = professional ? new ProfessionalContact() : new Contact();
        entered.setId(id);
        entered.setLastName(lastName);
        return (professional ? persister.saveProfessional((ProfessionalContact) entered, request)
                : persister.savePerson(entered, request)).getId();
    }

    /** The colleague changes the entry when its numbers are looked at: after it was read, and before it is written. */
    private static final class InterruptedRequest extends MockHttpServletRequest {
        private final ExecutorService colleague;
        private final Runnable changing;
        private Future<?> change;

        private InterruptedRequest(ExecutorService colleague, Runnable changing) {
            this.colleague = colleague;
            this.changing = changing;
        }

        @Override
        public String getParameter(String name) {
            if (change == null) {
                change = colleague.submit(changing);
                try {
                    change.get(1, TimeUnit.SECONDS);
                } catch (TimeoutException _) {
                    // The colleague waits until the entry is saved.
                } catch (InterruptedException | ExecutionException failure) {
                    throw new IllegalStateException(failure);
                }
            }
            return super.getParameter(name);
        }
    }

    @Configuration
    @EnableTransactionManagement
    static class Config {
        @Bean(destroyMethod = "close")
        IsolatedJpaTestDatabase database() throws Exception {
            return new IsolatedJpaTestDatabase("contact_directory");
        }

        @Bean
        DataSource dataSource(IsolatedJpaTestDatabase database) {
            return database.dataSource();
        }

        @Bean
        JdbcTemplate jdbc(DataSource dataSource) {
            return new JdbcTemplate(dataSource);
        }

        @Bean
        LocalContainerEntityManagerFactoryBean entityManagerFactory(DataSource dataSource,
                IsolatedJpaTestDatabase database) {
            var factory = new LocalContainerEntityManagerFactoryBean();
            factory.setDataSource(dataSource);
            factory.setManagedTypes(PersistenceManagedTypes.of(Contact.class.getName(),
                    ProfessionalContact.class.getName()));
            factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
            factory.setJpaPropertyMap(database.jpaProperties());
            return factory;
        }

        @Bean
        PlatformTransactionManager transactionManager(EntityManagerFactory factory) {
            return new JpaTransactionManager(factory);
        }

        @Bean
        ContactDao contactDao() {
            return new ContactDaoImpl();
        }

        @Bean
        ProfessionalContactDao professionalContactDao() {
            return new ProfessionalContactDaoImpl();
        }

        @Bean
        ContactDirectoryPersister contactDirectoryPersister(ContactDao people, ProfessionalContactDao professionals,
                PlatformTransactionManager transactionManager) {
            return new ContactDirectoryPersister(people, professionals, mock(ProfessionalSpecialistDao.class),
                    mock(SpecialistContactEditPersister.class),
                    mock(io.github.carlos_emr.carlos.managers.SecurityInfoManager.class),
                    mock(PhoneOriginalDao.class), transactionManager);
        }
    }
}
