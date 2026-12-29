/*
 * Copyright (c) 2026 CARLOS EMR Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.managers;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleDateDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleHolidayDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleTemplateDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.ScheduleDate;
import io.github.carlos_emr.carlos.commn.model.ScheduleTemplate;
import io.github.carlos_emr.carlos.commn.model.ScheduleTemplatePrimaryKey;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.sql.Date;
import java.sql.Time;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@Tag("integration")
@Tag("appointment")
@Tag("dao")
@Tag("create")
@Tag("delete")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class BookingConfirmationIntegrationTest extends CarlosTestBase {
    private static final String PROVIDER = "973042";
    private static final String TEMPLATE = "test7239";
    private static final Date DAY = Date.valueOf("2038-11-16");

    @PersistenceContext(unitName = "entityManagerFactory") private EntityManager em;
    @Autowired private PlatformTransactionManager transactionManager;
    @Autowired private OscarAppointmentDao appointments;
    @Autowired private ScheduleDateDao dates;
    @Autowired private ScheduleTemplateDao templates;
    @Autowired private ScheduleHolidayDao holidays;
    @Autowired private ProviderDao providers;

    @Test
    void shouldCommitOnlyOneAppointment_whenTwoTransactionsAcceptTheSameOffer() throws Exception {
        var manager = new ScheduleManagerImpl();
        ReflectionTestUtils.setField(manager, "oscarAppointmentDao", appointments);
        // Rendezvous inside both active transactions, immediately before acquiring the real database lock.
        var start = new CyclicBarrier(2);
        var synchronizedDates = mock(ScheduleDateDao.class, delegatesTo(dates));
        doAnswer(call -> {
            start.await(15, TimeUnit.SECONDS);
            return dates.lockProviderForScheduleChange(PROVIDER);
        }).when(synchronizedDates).lockProviderForScheduleChange(PROVIDER);
        ReflectionTestUtils.setField(manager, "scheduleDateDao", synchronizedDates);
        ReflectionTestUtils.setField(manager, "scheduleTemplateDao", templates);
        ReflectionTestUtils.setField(manager, "scheduleHolidayDao", holidays);
        ReflectionTestUtils.setField(manager, "providerDao", providers);
        var tx = new TransactionTemplate(transactionManager);
        var templateId = new ScheduleTemplatePrimaryKey(PROVIDER, TEMPLATE);
        tx.setTimeout(25);
        var scheduleId = tx.execute(status -> {
            em.createNativeQuery("INSERT INTO provider (provider_no,first_name,last_name,ohip_no,"
                            + "billing_no,provider_type,sex,specialty,status,lastUpdateDate)"
                            + " VALUES (:provider,'Synthetic','Book','','','doctor','F','','1',CURRENT_TIMESTAMP)")
                    .setParameter("provider", PROVIDER).executeUpdate();
            var template = new ScheduleTemplate();
            template.setId(templateId);
            template.setTimecode("1".repeat(96));
            em.persist(template);
            var schedule = new ScheduleDate();
            schedule.setDate(DAY);
            schedule.setProviderNo(PROVIDER);
            schedule.setHour(TEMPLATE);
            schedule.setStatus('A');
            schedule.setAvailable('1');
            schedule.setPriority('1');
            schedule.setCreator(PROVIDER);
            em.persist(schedule);
            em.flush();
            return schedule.getId();
        });
        var inserted = new ConcurrentLinkedQueue<Integer>();
        var threads = Executors.newFixedThreadPool(2, Thread.ofPlatform().daemon().factory());
        try {
            Callable<Boolean> confirm = () -> {
                var request = new Appointment();
                request.setAppointmentDate(DAY);
                request.setProviderNo(PROVIDER);
                request.setStartTime(Time.valueOf("09:00:00"));
                request.setEndTime(Time.valueOf("09:29:00"));
                request.setName("Synthetic");
                request.setStatus("t");
                request.setDemographicNo(-1); // Unassigned, never reference an existing patient.
                var security = new Security();
                security.setSecurityNo(999);
                security.setUserName("synthetic");
                try (var audit = mockStatic(LogAction.class)) {
                    return tx.execute(status -> {
                        boolean booked = manager.bookIfUnoccupied(new LoggedInInfo(), security, request, '1');
                        if (booked) {
                            em.flush();
                            inserted.add(request.getId());
                        }
                        return booked;
                    });
                }
            };
            var left = threads.submit(confirm);
            var right = threads.submit(confirm);
            assertThat(List.of(left.get(30, TimeUnit.SECONDS), right.get(30, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(true, false);
            verify(synchronizedDates, times(2)).lockProviderForScheduleChange(PROVIDER);
            List<Appointment> stored = tx.execute(status -> appointments.findDayForBooking(PROVIDER, DAY));
            assertThat(stored).hasSize(1);
        } finally {
            threads.shutdownNow();
            if (!threads.awaitTermination(10, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Booking workers did not stop within the cleanup deadline");
            }
            tx.executeWithoutResult(status -> {
                for (Integer id : inserted) {
                    em.createQuery("delete from Appointment a where a.id = :id and a.providerNo = :p")
                            .setParameter("p", PROVIDER).setParameter("id", id).executeUpdate();
                }
                em.remove(em.find(ScheduleDate.class, scheduleId));
                em.remove(em.find(ScheduleTemplate.class, templateId));
                em.createNativeQuery("delete from provider where provider_no = :p").setParameter("p", PROVIDER).executeUpdate();
            });
        }
    }
}
