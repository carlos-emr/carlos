/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.appointment.service;

import io.github.carlos_emr.carlos.commn.dao.AppointmentArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.AppointmentDaySheetRow;
import io.github.carlos_emr.carlos.commn.dao.MyGroupDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.ConsultationListProviderScopeResolver;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.sql.Date;
import java.sql.Time;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Commits real appointment/archive rows and proves a later archive failure rolls the report back. */
@Tag("integration")
@Tag("appointment")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class AppointmentDaySheetServiceIntegrationTest extends CarlosTestBase {
    private static final String DAY = "2026-11-06";
    private static final String PROVIDER = "999998";
    @PersistenceContext(unitName = "entityManagerFactory") private EntityManager entityManager;
    @Autowired private PlatformTransactionManager transactionManager;
    @Autowired private OscarAppointmentDao appointments;
    @Autowired private AppointmentArchiveDao archives;
    private final List<Integer> ids = new ArrayList<>();
    private TransactionTemplate tx;
    private String ownedProvider;

    @BeforeEach
    void createAppointments() {
        tx = new TransactionTemplate(transactionManager);
        tx.executeWithoutResult(status -> {
            for (int i = 0; i < 2; i++) {
                Appointment appointment = new Appointment();
                appointment.setProviderNo(PROVIDER);
                appointment.setAppointmentDate(Date.valueOf(DAY));
                appointment.setStartTime(Time.valueOf("09:00:00"));
                appointment.setEndTime(Time.valueOf("09:15:00"));
                appointment.setName("DaySheetSynthetic");
                appointment.setStatus("t");
                appointment.setLastUpdateUser("prior");
                entityManager.persist(appointment);
                entityManager.flush();
                ids.add(appointment.getId());
            }
        });
    }

    @AfterEach
    void removeOwnedRows() {
        if (ids.isEmpty()) return;
        tx.executeWithoutResult(status -> {
            entityManager.createQuery("DELETE FROM AppointmentArchive a WHERE a.appointmentNo IN :ids")
                    .setParameter("ids", ids).executeUpdate();
            entityManager.createQuery("DELETE FROM Appointment a WHERE a.id IN :ids")
                    .setParameter("ids", ids).executeUpdate();
            if (ownedProvider != null) {
                entityManager.createNativeQuery("DELETE FROM provider WHERE provider_no=:provider")
                        .setParameter("provider", ownedProvider).executeUpdate();
            }
        });
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "CARLOS_TEST_MARIADB_DAO", matches = "true")
    void shouldReadPhysicalIdsAndEditVersions_beforeAcknowledgingNativeDaySheetRows() {
        String provider = giveAppointmentsToAProviderOfTheirOwn();
        tx.executeWithoutResult(status ->
                entityManager.createNativeQuery("UPDATE appointment SET updatedatetime=NULL WHERE appointment_no=:id")
                        .setParameter("id", ids.get(1)).executeUpdate());

        List<AppointmentDaySheetRow> rows = appointments.findDaySheet(DAY, DAY, "00:00:00", "24:00:00",
                provider, true, "start_time");

        assertThat(rows).extracting(AppointmentDaySheetRow::appointmentNo).containsExactlyInAnyOrderElementsOf(ids);
        assertThat(appointments.findDaySheet(DAY, DAY, "00:00:00", "24:00:00", null, true, "name"))
                .extracting(AppointmentDaySheetRow::appointmentNo).containsAll(ids);
        assertThatThrownBy(() -> appointments.findDaySheet(DAY, DAY, "00:00:00", "24:00:00",
                provider, true, "unknown_column")).isInstanceOf(IllegalArgumentException.class);
        assertThat(appointments.findDaySheet(DAY, DAY, "09:00:00", "09:30:00", null, false, "name"))
                .filteredOn(row -> provider.equals(row.providerNo()))
                .extracting(AppointmentDaySheetRow::appointmentNo).containsExactlyInAnyOrderElementsOf(ids);
        assertThatThrownBy(() -> appointments.findDaySheet(DAY, DAY, "09:00:00", "09:30:00", provider, false, "unknown"))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Invalid day-sheet sort");
        for (AppointmentDaySheetRow row : rows) {
            String expectedVersion = tx.execute(status -> appointments.find(row.appointmentNo()).getEditVersion());
            assertThat(row.editVersion()).isEqualTo(expectedVersion);
            assertThat(row.providerNo()).isEqualTo(provider);
            assertThat(row.date()).isEqualTo(DAY);
            assertThat(row.startTime()).isEqualTo("09:00:00");
            assertThat(row.name()).isEqualTo("DaySheetSynthetic");
        }
        assertThat(rows).filteredOn(row -> row.appointmentNo().equals(ids.get(1)))
                .extracting(AppointmentDaySheetRow::editVersion).containsExactly("unversioned");

        assertThat(service(archives).acknowledge(rows, provider)).containsExactlyElementsOf(rows);
        assertThat(statuses()).containsExactly("T", "T");
        assertThat(archivedStatuses()).containsExactly("t", "t");
        assertThat(appointments.findDaySheet(DAY, DAY, "00:00:00", "24:00:00", provider, true, "start_time")).isEmpty();
        assertThat(appointments.findDaySheet(DAY, DAY, "00:00:00", "24:00:00", provider, false, "start_time"))
                .extracting(AppointmentDaySheetRow::appointmentNo).containsExactlyInAnyOrderElementsOf(ids);
    }

    @Test
    void shouldAcknowledgeOnlyRenderedVersions_whenRowsAreBookedOrEditedAfterPreview() {
        List<AppointmentDaySheetRow> preview = List.of(row(ids.get(0)), row(ids.get(1)));
        List<String> parameters = preview.stream()
                .map(row -> row.appointmentNo() + ":" + row.editVersion()).toList();
        tx.executeWithoutResult(status -> {
            Appointment changed = appointments.find(ids.get(1));
            changed.setUpdateDateTime(new java.util.Date(changed.getUpdateDateTime().getTime() + 5000));
            appointments.merge(changed);
            Appointment later = new Appointment();
            later.setProviderNo(PROVIDER);
            later.setAppointmentDate(Date.valueOf(DAY));
            later.setStartTime(Time.valueOf("09:00:00"));
            later.setEndTime(Time.valueOf("09:15:00"));
            later.setStatus("t");
            entityManager.persist(later);
            entityManager.flush();
            ids.add(later.getId());
        });
        var selection = DaySheetSelection.of(parameters, "2");
        List<AppointmentDaySheetRow> fresh = ids.stream().map(this::row).toList();
        assertThat(service(archives).acknowledge(selection.matching(fresh), PROVIDER))
                .extracting(AppointmentDaySheetRow::appointmentNo).containsExactly(ids.get(0));
        assertThat(statuses()).containsExactly("T", "t", "t");
        assertThat(archivedStatuses()).containsExactly("t");
        assertThat(service(archives).acknowledge(selection.matching(ids.stream().map(this::row).toList()),
                PROVIDER)).isEmpty();
        assertThat(statuses()).containsExactly("T", "t", "t");
        assertThat(archivedStatuses()).containsExactly("t");
    }

    @Test
    void shouldCommitAcknowledgmentsAndOriginalVersions_whenEveryArchiveSucceeds() {
        List<AppointmentDaySheetRow> rows = List.of(row(ids.get(1)), row(ids.get(0)));
        assertThat(service(archives).acknowledge(rows, PROVIDER)).containsExactlyElementsOf(rows);

        assertThat(statuses()).containsExactly("T", "T");
        assertThat(archivedStatuses()).containsExactly("t", "t");
        List<String> archivedUsers = tx.execute(status -> entityManager.createQuery(
                        "SELECT a.lastUpdateUser FROM AppointmentArchive a WHERE a.appointmentNo IN :ids ORDER BY a.appointmentNo",
                        String.class).setParameter("ids", ids).getResultList());
        assertThat(archivedUsers).containsExactly("prior", "prior");
    }

    @Test
    void shouldRollBackEarlierAcknowledgmentAndBothArchives_whenLaterArchiveFails() {
        AppointmentArchiveDao failing = mock(AppointmentArchiveDao.class, delegatesTo(archives));
        doAnswer(call -> {
            Appointment appointment = call.getArgument(0);
            var archived = archives.archiveAppointment(appointment);
            entityManager.flush();
            if (appointment.getId().equals(ids.get(1))) {
                assertThat(statuses()).containsExactly("T", "t");
                throw new IllegalStateException("later archive failed");
            }
            return archived;
        }).when(failing).archiveAppointment(any());

        assertThatThrownBy(() -> service(failing).acknowledge(List.of(row(ids.get(1)), row(ids.get(0))),
                PROVIDER))
                .isInstanceOf(IllegalStateException.class).hasMessage("later archive failed");

        assertThat(statuses()).containsExactly("t", "t");
        assertThat(archivedStatuses()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @EnabledIfEnvironmentVariable(named = "CARLOS_TEST_MARIADB_DAO", matches = "true")
    void shouldLeaveNewAppointmentsAndArchivesUnchanged_whenPreparingReport(boolean newOnly) {
        String provider = giveAppointmentsToAProviderOfTheirOwn();
        ConsultationListProviderScopeResolver privacy = mock(ConsultationListProviderScopeResolver.class);
        LoggedInInfo user = new LoggedInInfo();
        when(privacy.resolveAllowedProviderNos(user)).thenReturn(Optional.of(Set.of(provider)));
        DaySheetLoader loader = new DaySheetLoader(appointments, mock(MyGroupDao.class), privacy);

        assertThat(loader.load(new DaySheetQuery(provider, DAY, DAY, null, null, "start_time", false, newOnly), user))
                .extracting(AppointmentDaySheetRow::appointmentNo).containsExactlyInAnyOrderElementsOf(ids);

        assertThat(statuses()).containsExactly("t", "t");
        assertThat(archivedStatuses()).isEmpty();
    }

    private String giveAppointmentsToAProviderOfTheirOwn() {
        String provider = "DS" + UUID.randomUUID().toString().substring(0, 4);
        tx.executeWithoutResult(status -> {
            entityManager.createNativeQuery("INSERT INTO provider (provider_no,first_name,last_name,ohip_no,"
                            + "billing_no,provider_type,status,lastUpdateDate)"
                            + " VALUES (:provider,'Synthetic','DaySheet','','','doctor','1',CURRENT_TIMESTAMP)")
                    .setParameter("provider", provider).executeUpdate();
            entityManager.createNativeQuery("UPDATE appointment SET provider_no=:provider WHERE appointment_no IN (:ids)")
                    .setParameter("provider", provider).setParameter("ids", ids).executeUpdate();
        });
        ownedProvider = provider;
        return provider;
    }

    private AppointmentDaySheetService service(AppointmentArchiveDao archiveDao) {
        ProxyFactory proxy = new ProxyFactory(new AppointmentDaySheetService(appointments, archiveDao));
        proxy.setProxyTargetClass(true);
        TransactionInterceptor interceptor = new TransactionInterceptor();
        interceptor.setTransactionManager(transactionManager);
        interceptor.setTransactionAttributeSource(new AnnotationTransactionAttributeSource());
        proxy.addAdvice(interceptor);
        return (AppointmentDaySheetService) proxy.getProxy();
    }

    private List<String> statuses() {
        return tx.execute(status -> entityManager.createQuery(
                "SELECT a.status FROM Appointment a WHERE a.id IN :ids ORDER BY a.id", String.class)
                .setParameter("ids", ids).getResultList());
    }

    private List<String> archivedStatuses() {
        return tx.execute(status -> entityManager.createQuery(
                "SELECT a.status FROM AppointmentArchive a WHERE a.appointmentNo IN :ids ORDER BY a.appointmentNo", String.class)
                .setParameter("ids", ids).getResultList());
    }

    private AppointmentDaySheetRow row(int id) {
        String version = tx.execute(status -> appointments.find(id).getEditVersion());
        return new AppointmentDaySheetRow(null, null, DAY, PROVIDER, null, null, null, null, null,
                null, null, null, null, null, null, null, "NR", null, null, null, id, version);
    }
}
