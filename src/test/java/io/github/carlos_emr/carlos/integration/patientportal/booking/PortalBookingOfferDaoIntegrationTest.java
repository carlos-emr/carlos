/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
package io.github.carlos_emr.carlos.integration.patientportal.booking;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.commn.model.PortalBookingOffer;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import org.hibernate.SessionFactory;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Runs {@link PortalBookingOfferDao}'s real queries against an isolated in-memory H2 database, with the
 * real Hibernate mapping of {@link PortalBookingOffer}. The booking service tests mock the DAO, so this is
 * where the operation filter, the status filters, the strict start-time bound, the orderings and the bulk
 * close are executed at all. No Spring context is started; the DAO's entity manager is set by reflection,
 * as the field is injected in production. {@code lockProvider} is not covered: it reads the provider table,
 * which this mapping does not create. {@code PortalBookingLockMariaDbIntegrationTest} repeats its statement
 * to test the booking race, but does not call it.
 *
 * <p>Row order of this harness: without an {@code order by}, H2 returns the rows in the order it keeps
 * them, which is either insertion order or primary-key (slot id) order. The rows below are therefore
 * inserted in an order that matches neither the order a query must return nor the slot id order, so a
 * query that loses its {@code order by} fails whichever of the two H2 uses. Two rows that tie on creation
 * and start time are inserted against their slot ids: that pins the slot id's direction under either
 * order, and its presence as the last key only because H2 here returns the rows in insertion order (a
 * query without the slot id lists the tie in insertion order and fails; on a database that scanned by
 * primary key it would pass).
 */
@Tag("integration")
@Tag("dao")
@Tag("query")
@DisplayName("PortalBookingOfferDao against a real isolated database")
class PortalBookingOfferDaoIntegrationTest {
    private static final Date BASE = Date.from(Instant.parse("2026-10-01T12:00:00Z"));
    private static final String OP = "op-1";
    private static final String OTHER_OP = "op-2";

    private Connection keeper;
    private SessionFactory factory;
    private EntityManager manager;
    private PortalBookingOfferDao dao;

    @BeforeEach
    void createOwnedDatabase() throws SQLException {
        var source = new DriverManagerDataSource("jdbc:h2:mem:portal_booking_offer_dao_" + UUID.randomUUID()
                + ";MODE=MySQL;DATABASE_TO_UPPER=false", "sa", "");
        // Closing the last connection destroys this test's database, including when a test fails.
        keeper = source.getConnection();
        Configuration configuration = new Configuration().addAnnotatedClass(PortalBookingOffer.class)
                .setProperty("hibernate.hbm2ddl.auto", "create")
                .setProperty("hibernate.show_sql", "false");
        configuration.getProperties().put("hibernate.connection.datasource", source);
        factory = configuration.buildSessionFactory();
        manager = factory.createEntityManager();
        dao = new PortalBookingOfferDao();
        ReflectionTestUtils.setField(dao, "entityManager", manager);
    }

    @AfterEach
    void closeOwnedDatabase() throws SQLException {
        try {
            if (manager != null) manager.close();
        } finally {
            try {
                if (factory != null) factory.close();
            } finally {
                if (keeper != null) keeper.close();
            }
        }
    }

    private static Date at(int minutesAfterBase) {
        return new Date(BASE.getTime() + minutesAfterBase * 60_000L);
    }

    /** A synthetic offered time with every required column; the slot id is the primary key. */
    private PortalBookingOffer save(String slotId, String operationId, String status, Long choiceId,
            int startMinutes, int createdMinutes) {
        var row = new PortalBookingOffer();
        row.setSlotId(slotId);
        row.setOperationId(operationId);
        row.setDemographicNo(1001);
        row.setProviderNo("999998");
        row.setStartTime(at(startMinutes));
        row.setDurationMinutes(15);
        row.setTemplateCode("A");
        row.setOfferedBy("999998");
        row.setStatus(status);
        row.setChoiceId(choiceId);
        row.setCreatedAt(at(createdMinutes));
        row.setUpdatedAt(at(createdMinutes));
        manager.getTransaction().begin();
        try {
            dao.persist(row);
            manager.getTransaction().commit();
        } catch (RuntimeException failure) {
            if (manager.getTransaction().isActive()) manager.getTransaction().rollback();
            throw failure;
        }
        return row;
    }

    private static List<String> slots(List<PortalBookingOffer> rows) {
        return rows.stream().map(PortalBookingOffer::getSlotId).toList();
    }

    @Test
    @DisplayName("should store an offered time and read it back by slot id from the database")
    void shouldFindTheOffer_whenItWasPersisted() {
        save("slot-a", OP, PortalBookingOffer.OFFERED, 7L, 90, 0);
        manager.clear();

        PortalBookingOffer found = dao.find("slot-a");

        assertThat(found).isNotNull();
        assertThat(found.getOperationId()).isEqualTo(OP);
        assertThat(found.getStatus()).isEqualTo(PortalBookingOffer.OFFERED);
        assertThat(found.getChoiceId()).isEqualTo(7L);
        assertThat(found.getStartTime().getTime()).isEqualTo(at(90).getTime());
    }

    @Test
    @DisplayName("should answer null for a slot id that has no row")
    void shouldFindNothing_whenTheSlotHasNoRow() {
        save("slot-a", OP, PortalBookingOffer.OFFERED, null, 90, 0);

        assertThat(dao.find("slot-missing")).isNull();
    }

    @Test
    @DisplayName("should read an offered time with a write lock inside a transaction")
    void shouldFindForUpdate_insideATransaction() {
        save("slot-a", OP, PortalBookingOffer.OFFERED, null, 90, 0);
        manager.clear();
        manager.getTransaction().begin();
        try {
            PortalBookingOffer locked = dao.findForUpdate("slot-a");

            assertThat(locked).isNotNull();
            assertThat(locked.getSlotId()).isEqualTo("slot-a");
            assertThat(manager.getLockMode(locked)).isEqualTo(LockModeType.PESSIMISTIC_WRITE);
        } finally {
            manager.getTransaction().rollback();
        }
    }

    @Test
    @DisplayName("should refresh a previously managed offer when locking it for cancellation")
    void shouldRefreshPreviouslyManagedOffer_whenLockingForCancellation() {
        save("slot-stale", OP, PortalBookingOffer.CONFIRMED, 7L, 90, 0);
        PortalBookingOffer stale = manager.find(PortalBookingOffer.class, "slot-stale");
        try (EntityManager other = factory.createEntityManager()) {
            other.getTransaction().begin();
            PortalBookingOffer changed = other.find(PortalBookingOffer.class, "slot-stale");
            changed.setStatus(PortalBookingOffer.CLOSED);
            other.getTransaction().commit();
        }
        assertThat(stale.getStatus()).isEqualTo(PortalBookingOffer.CONFIRMED);
        manager.getTransaction().begin();
        try {
            PortalBookingOffer refreshed = dao.findFreshForUpdate("slot-stale");
            assertThat(refreshed.getStatus()).isEqualTo(PortalBookingOffer.CLOSED);
            assertThat(manager.getLockMode(refreshed)).isEqualTo(LockModeType.PESSIMISTIC_WRITE);
        } finally {
            manager.getTransaction().rollback();
        }
    }

    @Test
    @DisplayName("should list one operation's times by creation time, then start time, and no other operation's")
    void shouldListTheTimesOfOneOperation_inTheOrderTheyWereOffered() {
        // Inserted b, d, q, a, c, p: neither the expected order nor slot id order, so only the query's own ordering lists them right.
        save("s-b", OP, PortalBookingOffer.BOOKED, null, 200, 10);
        save("s-d", OP, PortalBookingOffer.OFFERED, null, 300, 0);
        save("s-q", OP, PortalBookingOffer.OFFERED, null, 400, 30);
        save("s-a", OP, PortalBookingOffer.OFFERED, null, 50, 20);
        save("s-c", OP, PortalBookingOffer.CLOSED, null, 100, 10);
        save("s-p", OP, PortalBookingOffer.OFFERED, null, 400, 30);
        save("s-z", OTHER_OP, PortalBookingOffer.OFFERED, null, 10, 5);
        manager.clear();

        List<PortalBookingOffer> rows = dao.findByOperation(OP);

        // s-d was created first; s-c and s-b share a creation time and are split by their start times;
        // s-p and s-q share both, so the slot id decides.
        assertThat(slots(rows)).containsExactly("s-d", "s-c", "s-b", "s-a", "s-p", "s-q");
    }

    @Test
    @DisplayName("should list nothing for an operation with no offered times")
    void shouldListNothing_forAnOperationWithNoOffers() {
        save("slot-a", OP, PortalBookingOffer.OFFERED, null, 90, 0);

        assertThat(dao.findByOperation("op-missing")).isEmpty();
    }

    @Test
    @DisplayName("should list only the offered times that start after now, earliest first, for one operation")
    void shouldListOnlyFutureOfferedTimes_forOneOperation() {
        Date now = at(60);
        save("s-y", OP, PortalBookingOffer.OFFERED, null, 120, 0);
        save("s-z", OP, PortalBookingOffer.OFFERED, null, 90, 1);
        save("s-p", OP, PortalBookingOffer.OFFERED, null, 30, 2);       // already started
        save("s-n", OP, PortalBookingOffer.OFFERED, null, 60, 3);       // starts exactly now: not after it
        save("s-b", OP, PortalBookingOffer.BOOKED, null, 100, 4);
        save("s-c", OP, PortalBookingOffer.CLOSED, null, 110, 5);
        save("s-u", OP, PortalBookingOffer.UNAVAILABLE, null, 115, 6);
        save("s-o", OTHER_OP, PortalBookingOffer.OFFERED, null, 95, 7);
        save("s-k", OP, PortalBookingOffer.CONFIRMED, null, 125, 8);
        manager.clear();

        List<PortalBookingOffer> rows = dao.findOpenForOperation(OP, now);

        // Insertion order and slot id order both list s-y first; only "order by startTime" lists s-z (90) before s-y (120).
        assertThat(slots(rows)).containsExactly("s-z", "s-y");
    }

    @Test
    @DisplayName("should list the offered replacements of one pick of one operation, earliest first")
    void shouldListTheReplacements_ofOnePickOfOneOperation() {
        save("s-y", OP, PortalBookingOffer.OFFERED, 7L, 120, 0);
        save("s-z", OP, PortalBookingOffer.OFFERED, 7L, 90, 1);
        save("s-8", OP, PortalBookingOffer.OFFERED, 8L, 100, 2);        // another pick
        save("s-n", OP, PortalBookingOffer.OFFERED, null, 105, 3);      // not a replacement
        save("s-c", OP, PortalBookingOffer.CLOSED, 7L, 110, 4);
        save("s-b", OP, PortalBookingOffer.BOOKED, 7L, 115, 5);
        save("s-o", OTHER_OP, PortalBookingOffer.OFFERED, 7L, 95, 6);
        save("s-k", OP, PortalBookingOffer.CONFIRMED, 7L, 118, 7);
        manager.clear();

        List<PortalBookingOffer> rows = dao.findReplacements(OP, 7L);

        assertThat(slots(rows)).containsExactly("s-z", "s-y");
    }

    @Test
    @DisplayName("should close the other offered times of the operation, count them, and leave every other row alone")
    void shouldCloseTheOtherOfferedTimes_whenOneIsBooked() {
        Date now = at(500);
        save("s-1", OP, PortalBookingOffer.OFFERED, null, 90, 0);       // the booked one: left as it is
        save("s-2", OP, PortalBookingOffer.OFFERED, null, 100, 1);
        save("s-3", OP, PortalBookingOffer.OFFERED, null, 110, 2);
        save("s-4", OP, PortalBookingOffer.BOOKED, null, 120, 3);
        save("s-5", OP, PortalBookingOffer.CONFIRMED, null, 130, 4);
        save("s-6", OP, PortalBookingOffer.UNAVAILABLE, null, 140, 5);
        save("s-7", OTHER_OP, PortalBookingOffer.OFFERED, null, 150, 6);
        manager.clear();

        manager.getTransaction().begin();
        int closed;
        try {
            closed = dao.closeOthers(OP, "s-1", now);
            manager.getTransaction().commit();
        } catch (RuntimeException failure) {
            if (manager.getTransaction().isActive()) manager.getTransaction().rollback();
            throw failure;
        }
        manager.clear();

        assertThat(closed).isEqualTo(2);
        assertThat(dao.find("s-1").getStatus()).isEqualTo(PortalBookingOffer.OFFERED);
        assertThat(dao.find("s-2").getStatus()).isEqualTo(PortalBookingOffer.CLOSED);
        assertThat(dao.find("s-3").getStatus()).isEqualTo(PortalBookingOffer.CLOSED);
        assertThat(dao.find("s-4").getStatus()).isEqualTo(PortalBookingOffer.BOOKED);
        assertThat(dao.find("s-5").getStatus()).isEqualTo(PortalBookingOffer.CONFIRMED);
        assertThat(dao.find("s-6").getStatus()).isEqualTo(PortalBookingOffer.UNAVAILABLE);
        assertThat(dao.find("s-7").getStatus()).isEqualTo(PortalBookingOffer.OFFERED);
        // Only the two closed rows are stamped with the close time.
        assertThat(dao.find("s-2").getUpdatedAt().getTime()).isEqualTo(now.getTime());
        assertThat(dao.find("s-3").getUpdatedAt().getTime()).isEqualTo(now.getTime());
        assertThat(dao.find("s-1").getUpdatedAt().getTime()).isEqualTo(at(0).getTime());
        assertThat(dao.find("s-7").getUpdatedAt().getTime()).isEqualTo(at(6).getTime());
    }

    @Test
    @DisplayName("should close nothing when no other time of the operation is still offered")
    void shouldCloseNothing_whenNoOtherTimeIsOffered() {
        save("s-1", OP, PortalBookingOffer.OFFERED, null, 90, 0);
        save("s-2", OP, PortalBookingOffer.BOOKED, null, 100, 1);
        manager.clear();

        manager.getTransaction().begin();
        int closed;
        try {
            closed = dao.closeOthers(OP, "s-1", at(500));
            manager.getTransaction().commit();
        } catch (RuntimeException failure) {
            if (manager.getTransaction().isActive()) manager.getTransaction().rollback();
            throw failure;
        }

        assertThat(closed).isZero();
    }
}
