/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.dashboard.service;

import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import org.assertj.core.groups.Tuple;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.AutowireCapableBeanFactory;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.carlos_emr.carlos.PMmodule.service.ProviderManager;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicExt;
import io.github.carlos_emr.carlos.commn.model.OscarLog;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.MessagingManager;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

/**
 * Each change is stored whole or not at all. The test has no transaction of its own, so that the service begins and ends
 * its transactions as in the application.
 *
 * @since 2026-12-31
 */
@DisplayName("Transactions of the changes to the ticked patients of a dashboard")
@Tag("integration")
@Tag("dashboard")
@Tag("update")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class DrilldownPatientsServiceIntegrationTest extends CarlosTestBase {

    private static final String PROVIDER = "fkdril";
    private static final String INDICATOR = "FAKE indicator|Chronic|Diabetes";
    private static final Timestamp DUE = Timestamp.valueOf("2030-12-31 10:30:00");

    @Autowired
    private AutowireCapableBeanFactory beans;
    @Autowired
    private PlatformTransactionManager transactions;
    @Autowired
    private DemographicDao demographicDao;
    @Autowired
    private DemographicExtDao demographicExtDao;
    @Autowired
    private TicklerManager ticklerManager;
    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entities;

    private final LoggedInInfo user = new LoggedInInfo();
    private final List<Integer> patients = new ArrayList<>();
    private TicklerManager ticklers;
    private DrilldownPatientsService service;

    @BeforeEach
    void storeTwoPatients() {
        Provider provider = new Provider(PROVIDER, "FAKE-Drilldown", "doctor", "M", "GP", "FAKE");
        provider.setStatus("1");
        user.setLoggedInProvider(provider);
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            entities.persist(provider);
            patients.add(patient());
            patients.add(patient());
        });
        ticklers = mock(TicklerManager.class, delegatesTo(ticklerManager));
        service = (DrilldownPatientsService) beans.applyBeanPostProcessorsAfterInitialization(
                new DrilldownPatientsService(demographicDao, demographicExtDao, ticklers, mock(MessagingManager.class),
                        mock(ProviderManager.class)), "drilldownPatientsService");
    }

    private Integer patient() {
        Demographic patient = new Demographic();
        patient.setFirstName("FAKE");
        patient.setLastName("FAKE-Drilldown");
        patient.setSex("U");
        patient.setPatientStatus("AC");
        entities.persist(patient);
        return patient.getDemographicNo();
    }

    @AfterEach
    void removeWhatWasStored() {
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            for (String rows : List.of("Tickler x where x.demographicNo", "DemographicExt x where x.demographicNo",
                    "OscarLog x where x.demographicId", "Demographic x where x.demographicNo")) {
                entities.createQuery("delete from " + rows + " in :patients").setParameter("patients", patients).executeUpdate();
            }
            entities.createQuery("delete from OscarLog x where x.providerNo = :provider").setParameter("provider", PROVIDER)
                    .executeUpdate();
            entities.createQuery("delete from Provider x where x.providerNo = :provider").setParameter("provider", PROVIDER)
                    .executeUpdate();
        });
    }

    @Test
    void shouldSaveACopyOfTheTickler_forEachPatient() {
        assertThat(service.addTicklers(user, tickler(), patients)).isTrue();

        assertThat(storedTicklers()).extracting(Tickler::getDemographicNo, Tickler::getMessage, Tickler::getPriority,
                        Tickler::getStatus, Tickler::getTaskAssignedTo, Tickler::getCreator,
                        tickler -> new Timestamp(tickler.getServiceDate().getTime()))
                .containsExactly(ticklerOf(patients.getFirst()), ticklerOf(patients.getLast()));
    }

    private static Tuple ticklerOf(Integer patient) {
        return tuple(patient, "FAKE follow up", Tickler.PRIORITY.High, Tickler.STATUS.A, PROVIDER, PROVIDER, DUE);
    }

    @Test
    void shouldSaveNoTickler_whenOnePatientIsRefused() {
        doThrow(new SecurityException("missing required sec object (_tickler)")).when(ticklers)
                .addTickler(any(), argThat(tickler -> patients.getLast().equals(tickler.getDemographicNo())));

        Tickler tickler = tickler();
        assertThatThrownBy(() -> service.addTicklers(user, tickler, patients)).isInstanceOf(SecurityException.class);

        assertThat(storedTicklers()).isEmpty();
    }

    private static Tickler tickler() {
        Tickler tickler = new Tickler();
        tickler.setMessage("FAKE follow up");
        tickler.setPriority(Tickler.PRIORITY.High);
        tickler.setServiceDate(DUE);
        tickler.setTaskAssignedTo(PROVIDER);
        return tickler;
    }

    private List<Tickler> storedTicklers() {
        return entities.createQuery("select x from Tickler x where x.demographicNo in :patients order by x.demographicNo",
                Tickler.class).setParameter("patients", patients).getResultList();
    }

    @Test
    void shouldStoreTheStatusWithItsAuditEntry_whenAPatientIsSetInactive() {
        Integer patient = patients.getFirst();

        assertThat(service.setInactive(user, patient)).isTrue();

        assertThat(status(patient)).isEqualTo("IN");
        assertThat(status(patients.getLast())).isEqualTo("AC");
        assertThat(entities.createQuery("select x from OscarLog x where x.demographicId = :patient", OscarLog.class)
                .setParameter("patient", patient).getResultList())
                .extracting(OscarLog::getProviderNo, OscarLog::getAction, OscarLog::getContent, OscarLog::getContentId,
                        OscarLog::getData)
                .containsExactly(tuple(PROVIDER, "update", "demographic", patient.toString(), "patient_status: IN"));
    }

    @Test
    void shouldChangeNobody_whenTheAuditEntryCannotBeStored() {
        Integer patient = patients.getFirst();
        try (MockedStatic<LogAction> audit = mockStatic(LogAction.class)) {
            audit.when(() -> LogAction.addLogStrict(any(LoggedInInfo.class), any(), any(), any(), any(), any()))
                    .thenThrow(new IllegalStateException("FAKE failure of the audit log"));

            assertThatThrownBy(() -> service.setInactive(user, patient)).isInstanceOf(IllegalStateException.class);
            assertThatThrownBy(() -> service.exclude(user, PROVIDER, patient, INDICATOR))
                    .isInstanceOf(IllegalStateException.class);
        }

        assertThat(status(patient)).isEqualTo("AC");
        assertThat(entities.createQuery("select x from DemographicExt x where x.demographicNo = :patient",
                DemographicExt.class).setParameter("patient", patient).getResultList()).isEmpty();
    }

    private String status(Integer patient) {
        return entities.createQuery("select x.patientStatus from Demographic x where x.demographicNo = :patient", String.class)
                .setParameter("patient", patient).getSingleResult();
    }
}
