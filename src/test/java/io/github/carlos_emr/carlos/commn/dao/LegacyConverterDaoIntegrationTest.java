/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.commn.model.DemographicExt;
import io.github.carlos_emr.carlos.commn.model.DemographicExtArchive;
import io.github.carlos_emr.carlos.commn.model.Relationships;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import java.util.stream.Stream;
import static org.assertj.core.api.Assertions.assertThat;

@Tag("integration")
@Tag("dao")
class LegacyConverterDaoIntegrationTest extends CarlosTestBase {
    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager em;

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
        assertThat(new DemographicExtArchive(loaded).isHidden()).isEqualTo(loaded.isHidden());
        assertThat(relation.getDeleted()).isEqualTo(loaded.isHidden());
        loaded.setValue("edited");
        history.setValue("edited");
        relation.setNotes("edited");
        em.flush();
        em.clear();
        assertThat(markers(live, archive, link)).containsExactly(before);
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
        detached.setMessage("FAKE edited");
        em.merge(detached);
        em.flush();
        em.clear();
        assertThat(ticklerValues(row)).containsExactly(before);
        var edited = em.find(Tickler.class, row.getId());
        assertThat(edited.getMessage()).isEqualTo("FAKE edited");
        edited.setStatus(Tickler.STATUS.C);
        edited.setPriority(Tickler.PRIORITY.High);
        em.flush();
        Object[] stored = ticklerValues(row);
        assertThat(stored[0].toString()).isEqualTo("C");
        assertThat(stored[1]).isEqualTo("High");
    }

    private Object[] ticklerValues(Tickler row) {
        return (Object[]) em.createNativeQuery("SELECT status, priority FROM tickler WHERE tickler_no=:id")
                .setParameter("id", row.getId()).getSingleResult();
    }
}
