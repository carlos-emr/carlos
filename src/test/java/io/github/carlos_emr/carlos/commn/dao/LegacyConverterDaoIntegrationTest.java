/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.TicklerUpdate;
import io.github.carlos_emr.carlos.commn.model.DemographicExt;
import io.github.carlos_emr.carlos.commn.model.DemographicExtArchive;
import io.github.carlos_emr.carlos.commn.model.Relationships;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import java.util.stream.Stream;
import static org.assertj.core.api.Assertions.assertThat;

@Tag("integration")
@Tag("dao")
class LegacyConverterDaoIntegrationTest extends CarlosTestBase {
    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager em;
    @org.springframework.beans.factory.annotation.Autowired
    private AppointmentArchiveDao archiveDao;
    @org.springframework.beans.factory.annotation.Autowired
    private OscarAppointmentDao appointmentDao;

    @org.junit.jupiter.api.BeforeEach
    void parents() {
        for (int patient : new int[]{987001, 987002}) {
            em.createNativeQuery("INSERT INTO demographic (demographic_no,first_name,last_name,sex,year_of_birth,"
                    + "month_of_birth,date_of_birth) VALUES (:id,'FAKE','Patient','M','1990','01','15')")
                    .setParameter("id", patient).executeUpdate();
        }
        var provider = new io.github.carlos_emr.carlos.commn.model.Provider();
        provider.setProviderNo("T7624");
        provider.setFirstName("FAKE");
        provider.setLastName("Provider");
        provider.setProviderType("doctor");
        provider.setSex("U");
        provider.setSpecialty("");
        provider.setStatus("1");
        em.persist(provider);
        em.flush();
    }

    // Hibernate-generated schemas have CHECK constraints absent from the released Flyway columns.
    static boolean physicalSchema() {
        return "flyway".equals(System.getenv("CARLOS_TEST_MARIADB_SCHEMA"));
    }

    static Stream<String> flags() {
        return physicalSchema() ? Stream.of(null, "", " ", "0", "1", "?") : Stream.of(null, "0", "1");
    }

    static Stream<String> statuses() {
        return physicalSchema() ? Stream.of(null, "", " ", "a", "?") : Stream.of(null, "A");
    }

    @ParameterizedTest
    @MethodSource("flags")
    void shouldPreserveStoredMarkers_whenEditingLiveArchivedAndRelationshipText(String marker) {
        var live = new DemographicExt("T7624", 987001, "FAKE", "original");
        live.setDateCreated(new java.util.Date());
        var archive = new DemographicExtArchive(live);
        var link = new Relationships();
        link.setCreator("T7624");
        link.setDemographicNo(987001);
        link.setRelationDemographicNo(987002);
        link.setCreationDate(new java.util.Date());
        em.persist(live);
        em.persist(archive);
        em.persist(link);
        em.flush();
        em.createNativeQuery("UPDATE demographicExt SET hidden=:v WHERE id=:id")
                .setParameter("v", marker).setParameter("id", live.getId()).executeUpdate();
        em.createNativeQuery("UPDATE demographicExtArchive SET hidden=:v WHERE id=:id")
                .setParameter("v", marker).setParameter("id", archive.getId()).executeUpdate();
        em.createNativeQuery("UPDATE relationships SET deleted=:v WHERE id=:id")
                .setParameter("v", marker).setParameter("id", link.getId()).executeUpdate();
        em.clear();
        Object[] before = markers(live, archive, link);
        var loaded = em.find(DemographicExt.class, live.getId());
        var history = em.find(DemographicExtArchive.class, archive.getId());
        var relation = em.find(Relationships.class, link.getId());
        assertThat(loaded.isHidden()).isEqualTo("1".equals(marker));
        assertThat(history.isHidden()).isEqualTo(loaded.isHidden());
        var copy = new DemographicExtArchive(loaded);
        assertThat(copy.isHidden()).isEqualTo(loaded.isHidden());
        em.persist(copy);
        assertThat(relation.getDeleted()).isEqualTo(loaded.isHidden());
        loaded.setValue("edited");
        history.setValue("edited");
        relation.setNotes("edited");
        em.flush();
        em.clear();
        assertThat(markers(live, archive, link)).containsExactly(before);
        assertThat(markers(live, copy, link)[1]).isEqualTo(before[0]);

        var edited = em.find(DemographicExt.class, live.getId());
        edited.setHidden(true);
        em.flush();
        edited.setHidden(false);
        em.flush();
        var latest = new DemographicExtArchive(edited);
        em.persist(latest);
        em.flush();
        Object[] after = markers(live, latest, link);
        assertThat(after[0]).hasToString("0");
        assertThat(after[1]).isEqualTo(after[0]);
    }

    static Stream<String> bookingSources() {
        return physicalSchema() ? Stream.of(null, "", " ", "OSCAR", "oscar", "OSCAR ", "FAKE")
                : Stream.of(null, "OSCAR");
    }

    @ParameterizedTest
    @MethodSource("bookingSources")
    void shouldCopyBookingSourceVerbatim_whenArchivingThroughEitherDao(String source) {
        var row = new Appointment();
        row.setProviderNo("T7624");
        row.setDemographicNo(987001);
        var now = new java.util.Date();
        row.setAppointmentDate(now);
        row.setStartTime(now);
        row.setEndTime(now);
        row.setStatus("t");
        em.persist(row);
        em.flush();
        em.createNativeQuery("UPDATE appointment SET bookingSource=:v WHERE appointment_no=:id")
                .setParameter("v", source).setParameter("id", row.getId()).executeUpdate();
        em.clear();
        var loaded = em.find(Appointment.class, row.getId());
        assertThat(loaded.getBookingSource()).isEqualTo("OSCAR".equals(source) ? Appointment.BookingSource.OSCAR : null);
        archiveDao.archiveAppointment(loaded);
        appointmentDao.archiveAppointment(row.getId());
        loaded.setNotes("FAKE");
        em.flush();
        em.clear();
        assertThat(em.createNativeQuery("SELECT bookingSource FROM appointment WHERE appointment_no=:id")
                .setParameter("id", row.getId()).getSingleResult()).isEqualTo(source);
        java.util.List<?> stored = em.createNativeQuery("SELECT bookingSource FROM appointmentArchive WHERE appointment_no=:id")
                .setParameter("id", row.getId()).getResultList();
        assertThat(stored).hasSize(2);
        for (Object token : stored) assertThat(token).isEqualTo(source);

        var edited = em.find(Appointment.class, row.getId());
        edited.setBookingSource(Appointment.BookingSource.OSCAR);
        em.flush();
        edited.setBookingSource(null);
        em.flush();
        var latest = archiveDao.archiveAppointment(edited);
        em.flush();
        assertThat(em.createNativeQuery("SELECT bookingSource FROM appointmentArchive WHERE id=:id")
                .setParameter("id", latest.getId()).getSingleResult()).isNull();
    }

    private Object[] markers(DemographicExt live, DemographicExtArchive archive, Relationships link) {
        return (Object[]) em.createNativeQuery("""
                SELECT d.hidden AS liveFlag, a.hidden AS historyFlag, r.deleted AS relationFlag
                FROM demographicExt d, demographicExtArchive a, relationships r
                WHERE d.id=:live AND a.id=:history AND r.id=:link
                """).setParameter("live", live.getId()).setParameter("history", archive.getId())
                .setParameter("link", link.getId()).getSingleResult();
    }

    @ParameterizedTest
    @MethodSource("statuses")
    void shouldPreserveUnknownTicklerValues_whenMergingDetachedTextEdit(String marker) {
        var row = new Tickler();
        row.setDemographicNo(987001);
        row.setCreator("T7624");
        row.setTaskAssignedTo("T7624");
        row.setMessage("FAKE");
        em.persist(row);
        em.flush();
        em.createNativeQuery("UPDATE tickler SET status=:v,priority=:priority WHERE tickler_no=:id")
                .setParameter("priority", physicalSchema() ? "high" : null)
                .setParameter("v", marker).setParameter("id", row.getId()).executeUpdate();
        em.clear();
        Object[] before = ticklerValues(row);
        var detached = em.find(Tickler.class, row.getId());
        em.clear();
        assertThat(detached.getStatus()).isEqualTo(Tickler.STATUS.A);
        assertThat(detached.getPriority()).isEqualTo(Tickler.PRIORITY.Normal);
        var history = new TicklerUpdate();
        history.setTicklerNo(detached.getId());
        history.setProviderNo(detached.getCreator());
        history.copyOriginalState(detached);
        em.persist(history);
        detached.setMessage("FAKE edited");
        em.merge(detached);
        em.flush();
        em.clear();
        assertThat(ticklerValues(row)).containsExactly(before);
        Object[] snapshot = (Object[]) em.createNativeQuery("SELECT status,priority FROM tickler_update WHERE id=:id")
                .setParameter("id", history.getId()).getSingleResult();
        assertThat(snapshot).containsExactly(before);
        var edited = em.find(Tickler.class, row.getId());
        assertThat(edited.getMessage()).isEqualTo("FAKE edited");
        edited.setStatus(Tickler.STATUS.C);
        edited.setPriority(Tickler.PRIORITY.High);
        em.flush();
        Object[] stored = ticklerValues(row);
        assertThat(stored[0]).hasToString("C");
        assertThat(stored[1]).isEqualTo("High");
        edited.setStatus(Tickler.STATUS.A);
        edited.setPriority(Tickler.PRIORITY.Normal);
        em.flush();
        var latest = new TicklerUpdate();
        latest.setTicklerNo(edited.getId());
        latest.setProviderNo(edited.getCreator());
        latest.copyOriginalState(edited);
        em.persist(latest);
        em.flush();
        Object[] rewritten = (Object[]) em.createNativeQuery("SELECT status,priority FROM tickler_update WHERE id=:id")
                .setParameter("id", latest.getId()).getSingleResult();
        assertThat(rewritten).containsExactly(ticklerValues(edited));
    }

    @Test
    void shouldKeepTheCreationDate_whenATicklerIsEditedAndCompletedLater() {
        var row = new Tickler();
        row.setDemographicNo(987001);
        row.setCreator("T7624");
        row.setTaskAssignedTo("T7624");
        row.setMessage("FAKE");
        em.persist(row);
        em.flush();
        var created = java.time.LocalDateTime.of(2001, 9, 9, 1, 46, 40);
        em.createNativeQuery("UPDATE tickler SET creation_date=:created WHERE tickler_no=:id")
                .setParameter("created", created).setParameter("id", row.getId()).executeUpdate();
        em.clear();

        // The released column moves to the current time in any UPDATE that does not name it.
        var edited = em.find(Tickler.class, row.getId());
        edited.setMessage("FAKE edited");
        em.flush();
        assertThat(creationDate(row)).isEqualTo(created);
        edited.setStatus(Tickler.STATUS.C);
        em.flush();
        assertThat(creationDate(row)).isEqualTo(created);
        assertThat(edited.getCreateDate()).isEqualTo(java.sql.Timestamp.valueOf(created));

        em.clear();
        edited.setMessage("FAKE edited again");
        em.merge(edited);
        em.flush();
        assertThat(creationDate(row)).isEqualTo(created);
    }

    private Object creationDate(Tickler row) {
        return em.createNativeQuery("SELECT creation_date FROM tickler WHERE tickler_no=:id",
                java.time.LocalDateTime.class).setParameter("id", row.getId()).getSingleResult();
    }

    private Object[] ticklerValues(Tickler row) {
        return (Object[]) em.createNativeQuery("SELECT status, priority FROM tickler WHERE tickler_no=:id")
                .setParameter("id", row.getId()).getSingleResult();
    }
}
