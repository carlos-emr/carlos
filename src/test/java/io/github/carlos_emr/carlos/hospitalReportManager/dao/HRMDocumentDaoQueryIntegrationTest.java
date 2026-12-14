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
package io.github.carlos_emr.carlos.hospitalReportManager.dao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentSubClass;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToProvider;
import jakarta.persistence.EntityManager;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Date;
import java.util.LinkedHashMap;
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
 * Runs the report-relationship, hash and inbox queries of {@link HRMDocumentDao} against an isolated
 * in-memory H2 database with the real Hibernate mappings of {@link HRMDocument} and the three entities
 * it maps one-to-many. {@code HRMDocumentDaoIntegrationTest} needs the whole Spring context and covers
 * the basic persistence methods; this class drives the queries that carry the parent and child logic
 * ({@code findAllWithSameNoDemographicInfoHash}, {@code findAllDocumentsWithRelationship},
 * {@code getAllChildrenOf}), the inbox filters and ordering of {@code query} and {@code queryForCount},
 * and the two native repair queries. No Spring context is started; the DAO's entity manager is set by
 * reflection, as the field is injected in production. All report and provider data is synthetic.
 *
 * <p>Limits of this harness. H2 returns rows without an {@code order by} in insertion order, and the
 * generated ids ascend in insertion order too, so an {@code order by x.id asc} cannot be seen to go
 * missing here; its direction can (descending fails). The inbox ordering by name is pinned because the
 * rows are inserted in an order that differs from both. {@code requireRepairAdmission} is only checked to
 * run: the shared admission lock its comment describes is a MariaDB behaviour that H2 does not model.
 * {@code queryForCount} is not driven with an order column: the page passes the same column it gives
 * {@code query}, giving {@code select count(x) ... order by x.formattedName}, which H2 refuses ("must be in
 * the GROUP BY list"; a MySQL in {@code ONLY_FULL_GROUP_BY} mode would refuse it too), while the MariaDB the
 * application runs on accepts it, so that call cannot be checked here.
 */
@Tag("integration")
@Tag("dao")
@Tag("query")
@Tag("hrm")
@DisplayName("HRMDocumentDao queries against a real isolated database")
class HRMDocumentDaoQueryIntegrationTest {
    private static final Date RECEIVED = new Date(1_790_000_000_000L);

    private Connection keeper;
    private SessionFactory factory;
    private EntityManager manager;
    private HRMDocumentDao dao;

    @BeforeEach
    void createOwnedDatabase() throws SQLException {
        var source = new DriverManagerDataSource("jdbc:h2:mem:hrm_document_dao_" + UUID.randomUUID()
                + ";MODE=MySQL;DATABASE_TO_UPPER=false", "sa", "");
        // Closing the last connection destroys this test's database, including when a test fails.
        keeper = source.getConnection();
        Configuration configuration = new Configuration()
                .addAnnotatedClass(HRMDocument.class)
                .addAnnotatedClass(HRMDocumentToDemographic.class)
                .addAnnotatedClass(HRMDocumentToProvider.class)
                .addAnnotatedClass(HRMDocumentSubClass.class)
                .setProperty("hibernate.hbm2ddl.auto", "create")
                .setProperty("hibernate.show_sql", "false");
        configuration.getProperties().put("hibernate.connection.datasource", source);
        factory = configuration.buildSessionFactory();
        manager = factory.createEntityManager();
        dao = new HRMDocumentDao();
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

    private void inTransaction(Runnable work) {
        manager.getTransaction().begin();
        try {
            work.run();
            manager.getTransaction().commit();
        } catch (RuntimeException failure) {
            if (manager.getTransaction().isActive()) manager.getTransaction().rollback();
            throw failure;
        }
    }

    /** A synthetic report; the hash pair and the parent are what the relationship queries read. */
    private HRMDocument report(String name, String reportHash, String demographicFreeHash, Integer parent) {
        var document = new HRMDocument();
        document.setTimeReceived(RECEIVED);
        document.setReportDate(RECEIVED);
        document.setReportHash(reportHash);
        document.setReportLessDemographicInfoHash(demographicFreeHash);
        document.setParentReport(parent);
        document.setFormattedName(name);
        document.setSourceFacility("FAKE Hospital");
        document.setReportFile("FAKE-file-of-" + name);
        inTransaction(() -> dao.persist(document));
        return document;
    }

    private void matchProvider(HRMDocument document, String providerNo, int signedOff) {
        var link = new HRMDocumentToProvider();
        link.setHrmDocumentId(document.getId());
        link.setProviderNo(providerNo);
        link.setSignedOff(signedOff);
        inTransaction(() -> manager.persist(link));
    }

    private void matchDemographic(HRMDocument document, int demographicNo) {
        var link = new HRMDocumentToDemographic();
        link.setHrmDocumentId(document.getId());
        link.setDemographicNo(demographicNo);
        link.setTimeAssigned(RECEIVED);
        inTransaction(() -> manager.persist(link));
    }

    private static List<Integer> ids(List<HRMDocument> documents) {
        return documents.stream().map(HRMDocument::getId).toList();
    }

    @Test
    @DisplayName("should answer the parent id and the null of the parentless report when both share the hash")
    void shouldListTheParentAndANull_whenTheParentSharesTheHashWithItsChild() {
        HRMDocument parent = report("FAKE Parent", "h-parent", "d-1", null);
        report("FAKE Child", "h-child", "d-1", parent.getId());
        report("FAKE Other", "h-other", "d-2", null);
        manager.clear();

        // The parentless report contributes a null to the distinct parents; the caller skips nulls.
        assertThat(dao.findAllWithSameNoDemographicInfoHash("d-1"))
                .containsExactlyInAnyOrder(null, parent.getId());
    }

    @Test
    @DisplayName("should answer the parent id, not the children, when only children share the hash")
    void shouldListTheParent_whenOnlyTheChildrenShareTheHash() {
        HRMDocument parent = report("FAKE Parent", "h-parent", "d-9", null);
        report("FAKE Child 1", "h-c1", "d-5", parent.getId());
        report("FAKE Child 2", "h-c2", "d-5", parent.getId());
        report("FAKE Other", "h-other", "d-2", null);
        manager.clear();

        assertThat(dao.findAllWithSameNoDemographicInfoHash("d-5")).containsExactly(parent.getId());
    }

    @Test
    @DisplayName("should answer the report ids when every matching report has no parent")
    void shouldListTheReportIds_whenNoMatchingReportHasAParent() {
        HRMDocument first = report("FAKE First", "h-1", "d-3", null);
        HRMDocument second = report("FAKE Second", "h-2", "d-3", null);
        report("FAKE Other", "h-3", "d-4", null);
        manager.clear();

        assertThat(dao.findAllWithSameNoDemographicInfoHash("d-3"))
                .containsExactlyInAnyOrder(first.getId(), second.getId());
        assertThat(dao.findAllWithSameNoDemographicInfoHash("d-missing")).isEmpty();
    }

    @Test
    @DisplayName("should list a parent report with all its children, by id, and nothing from another family")
    void shouldListTheFamily_whenTheReportIsTheParent() {
        HRMDocument parent = report("FAKE Parent", "h-p", "d-p", null);
        HRMDocument first = report("FAKE Child 1", "h-c1", "d-c1", parent.getId());
        HRMDocument second = report("FAKE Child 2", "h-c2", "d-c2", parent.getId());
        HRMDocument otherParent = report("FAKE Other Parent", "h-op", "d-op", null);
        report("FAKE Other Child", "h-oc", "d-oc", otherParent.getId());
        manager.clear();

        assertThat(ids(dao.findAllDocumentsWithRelationship(parent.getId())))
                .containsExactly(parent.getId(), first.getId(), second.getId());
    }

    @Test
    @DisplayName("should list the parent, then every sibling including the report itself, when the report is a child")
    void shouldListTheParentThenTheSiblings_whenTheReportIsAChild() {
        // The child is created first and re-parented afterwards, so its id is below its parent's: only the
        // query order (parent first, then siblings) puts the parent ahead, an id order would not.
        HRMDocument early = report("FAKE Early Child", "h-e", "d-e", null);
        HRMDocument parent = report("FAKE Parent", "h-p", "d-p", null);
        HRMDocument late = report("FAKE Late Child", "h-l", "d-l", parent.getId());
        report("FAKE Stranger", "h-s", "d-s", null);
        inTransaction(() -> early.setParentReport(parent.getId()));
        manager.clear();

        assertThat(ids(dao.findAllDocumentsWithRelationship(early.getId())))
                .containsExactly(parent.getId(), early.getId(), late.getId());
        assertThat(ids(dao.findAllDocumentsWithRelationship(late.getId())))
                .containsExactly(parent.getId(), early.getId(), late.getId());
    }

    @Test
    @DisplayName("should treat a report that names itself as its parent as a parent, and list nothing for an unknown id")
    void shouldTreatASelfParentedReportAsAParent_andListNothingForAnUnknownId() {
        HRMDocument self = report("FAKE Self", "h-self", "d-self", null);
        inTransaction(() -> self.setParentReport(self.getId()));
        HRMDocument child = report("FAKE Child", "h-c", "d-c", self.getId());
        manager.clear();

        assertThat(ids(dao.findAllDocumentsWithRelationship(self.getId())))
                .containsExactly(self.getId(), child.getId());
        assertThat(dao.findAllDocumentsWithRelationship(987_654)).isEmpty();
    }

    @Test
    @DisplayName("should list the children of a report without the report itself, even when it names itself as its parent")
    void shouldListTheChildrenOnly_whenTheReportNamesItselfAsItsParent() {
        HRMDocument self = report("FAKE Self", "h-self", "d-self", null);
        inTransaction(() -> self.setParentReport(self.getId()));
        HRMDocument first = report("FAKE Child 1", "h-1", "d-1", self.getId());
        HRMDocument second = report("FAKE Child 2", "h-2", "d-2", self.getId());
        HRMDocument stranger = report("FAKE Stranger", "h-s", "d-s", null);
        report("FAKE Stranger Child", "h-sc", "d-sc", stranger.getId());
        manager.clear();

        assertThat(ids(dao.getAllChildrenOf(self.getId()))).containsExactly(first.getId(), second.getId());
        assertThat(dao.getAllChildrenOf(987_654)).isEmpty();
    }

    /**
     * Inbox fixture: four parentless reports with providers, one child, and one parentless report with no
     * provider at all (the inner join drops it). Names ascend against the ids (inserted Charlie, Alpha,
     * Delta, Bravo), so neither id order nor insertion order is the name order.
     */
    private record Inbox(HRMDocument charlie, HRMDocument alpha, HRMDocument delta, HRMDocument bravo) {}

    /** Gives a report its position (0 to 3, ascending) in each of the four non-name ordering columns. */
    private void rank(HRMDocument document, int dob, int reportDate, int timeReceived, int sourceFacility) {
        inTransaction(() -> {
            document.setDob("1970-01-0" + (dob + 1));
            document.setReportDate(new Date(RECEIVED.getTime() + reportDate * 86_400_000L));
            document.setTimeReceived(new Date(RECEIVED.getTime() + timeReceived * 86_400_000L));
            document.setSourceFacility("FAKE Hospital " + (char) ('A' + sourceFacility));
        });
    }

    private Inbox inbox() {
        HRMDocument charlie = report("FAKE Charlie", "h-c", "d-c", null);
        matchProvider(charlie, "FAKE-P1", 0);
        matchDemographic(charlie, 1001);
        HRMDocument alpha = report("FAKE Alpha", "h-a", "d-a", null);
        matchProvider(alpha, "FAKE-P1", 1);
        HRMDocument delta = report("FAKE Delta", "h-d", "d-d", null);
        matchProvider(delta, "FAKE-P2", 0);
        HRMDocument bravo = report("FAKE Bravo", "h-b", "d-b", null);
        // The unmatched-provider link is signed off, so only the marker filter (not sign-off) lists it.
        matchProvider(bravo, "-1", 1);
        // Each ordering column ranks the four reports differently, and none equals the insertion order:
        // ascending by dob: Delta, Alpha, Charlie, Bravo; by report date: Bravo, Charlie, Delta, Alpha;
        // by time received: Alpha, Delta, Bravo, Charlie; by source facility: Charlie, Bravo, Alpha, Delta.
        rank(charlie, 2, 1, 3, 0);
        rank(alpha, 1, 3, 0, 2);
        rank(delta, 0, 2, 1, 3);
        rank(bravo, 3, 0, 2, 1);
        HRMDocument child = report("FAKE Child", "h-ch", "d-ch", charlie.getId());
        matchProvider(child, "FAKE-P1", 0);
        report("FAKE Unrouted", "h-u", "d-u", null);
        manager.clear();
        return new Inbox(charlie, alpha, delta, bravo);
    }

    @Test
    @DisplayName("should list a provider's top-level reports only, whatever their sign-off state")
    void shouldListTheProvidersReports_whenOnlyAProviderIsGiven() {
        Inbox inbox = inbox();

        List<HRMDocument> rows = dao.query("FAKE-P1", false, false, false, 0, 50, null, null);

        assertThat(ids(rows)).containsExactlyInAnyOrder(inbox.charlie().getId(), inbox.alpha().getId());
        assertThat(dao.queryForCount("FAKE-P1", false, false, false, 0, 50, null, null)).isEqualTo(2L);
    }

    @Test
    @DisplayName("should list only the provider's unsigned reports when sign-off is wanted")
    void shouldListTheUnsignedReports_whenNoSignOffIsSet() {
        Inbox inbox = inbox();

        assertThat(ids(dao.query("FAKE-P1", false, true, false, 0, 50, null, null)))
                .containsExactly(inbox.charlie().getId());
        assertThat(dao.queryForCount("FAKE-P1", false, true, false, 0, 50, null, null)).isEqualTo(1L);
        // Without a provider, the unsigned filter spans every provider's links (the signed-off ones stay out).
        assertThat(ids(dao.query(null, false, true, false, 0, 50, null, null)))
                .containsExactlyInAnyOrder(inbox.charlie().getId(), inbox.delta().getId());
        assertThat(dao.queryForCount(null, false, true, false, 0, 50, null, null)).isEqualTo(2L);
        // P2 has one unsigned link, so inverting the count's sign-off filter would turn this 1 into 0.
        assertThat(dao.queryForCount("FAKE-P2", false, true, false, 0, 50, null, null)).isEqualTo(1L);
    }

    @Test
    @DisplayName("should list only the reports with no matched patient when unmatched demographics are wanted")
    void shouldListTheReportsWithoutAPatient_whenDemographicUnmatchedIsSet() {
        Inbox inbox = inbox();

        assertThat(ids(dao.query("FAKE-P1", false, false, true, 0, 50, null, null)))
                .containsExactly(inbox.alpha().getId());
        assertThat(dao.queryForCount("FAKE-P1", false, false, true, 0, 50, null, null)).isEqualTo(1L);
        // P2's one report has no patient, so inverting the count's patient filter would turn this 1 into 0.
        assertThat(dao.queryForCount("FAKE-P2", false, false, true, 0, 50, null, null)).isEqualTo(1L);
    }

    @Test
    @DisplayName("should list the reports routed to the unmatched-provider marker, ignoring the given provider and the sign-off filter")
    void shouldListTheUnmatchedProviderReports_whenProviderUnmatchedIsSet() {
        Inbox inbox = inbox();

        assertThat(ids(dao.query("FAKE-P1", true, true, false, 0, 50, null, null)))
                .containsExactly(inbox.bravo().getId());
        assertThat(dao.queryForCount("FAKE-P1", true, true, false, 0, 50, null, null)).isEqualTo(1L);
    }

    @Test
    @DisplayName("should list every routed top-level report when no provider and no filter are given")
    void shouldListEveryRoutedReport_whenNothingNarrowsTheInbox() {
        Inbox inbox = inbox();

        assertThat(ids(dao.query(null, false, false, false, 0, 50, null, null)))
                .containsExactlyInAnyOrder(inbox.charlie().getId(), inbox.alpha().getId(),
                        inbox.delta().getId(), inbox.bravo().getId());
        assertThat(dao.queryForCount(null, false, false, false, 0, 50, null, null)).isEqualTo(4L);
    }

    @Test
    @DisplayName("should order the inbox by the named column in the named direction, and page it")
    void shouldOrderAndPageTheInbox_whenAColumnAndADirectionAreNamed() {
        Inbox inbox = inbox();

        assertThat(ids(dao.query(null, false, false, false, 0, 50, "formattedName", "ASC")))
                .containsExactly(inbox.alpha().getId(), inbox.bravo().getId(),
                        inbox.charlie().getId(), inbox.delta().getId());
        assertThat(ids(dao.query(null, false, false, false, 0, 50, "formattedName", "desc")))
                .containsExactly(inbox.delta().getId(), inbox.charlie().getId(),
                        inbox.bravo().getId(), inbox.alpha().getId());
        // Page 2 of size 2 by name: Charlie and Delta; the first page holds the other two.
        assertThat(ids(dao.query(null, false, false, false, 2, 2, "formattedName", "ASC")))
                .containsExactly(inbox.charlie().getId(), inbox.delta().getId());
        assertThat(ids(dao.query(null, false, false, false, 0, 2, "formattedName", "ASC")))
                .containsExactly(inbox.alpha().getId(), inbox.bravo().getId());
    }

    @Test
    @DisplayName("should order the inbox by each allowed column, ascending and descending")
    void shouldOrderTheInbox_byEveryAllowedColumn() {
        Inbox inbox = inbox();
        HRMDocument c = inbox.charlie();
        HRMDocument a = inbox.alpha();
        HRMDocument d = inbox.delta();
        HRMDocument b = inbox.bravo();
        // Ascending order of each column; the ranks are set in inbox().
        var ascending = new LinkedHashMap<String, List<HRMDocument>>();
        ascending.put("formattedName", List.of(a, b, c, d));
        ascending.put("dob", List.of(d, a, c, b));
        ascending.put("reportDate", List.of(b, c, d, a));
        ascending.put("timeReceived", List.of(a, d, b, c));
        ascending.put("sourceFacility", List.of(c, b, a, d));

        ascending.forEach((column, expected) -> {
            List<Integer> up = ids(expected);
            List<Integer> down = up.reversed();
            assertThat(ids(dao.query(null, false, false, false, 0, 50, column, "ASC")))
                    .as("ascending by %s", column).containsExactlyElementsOf(up);
            assertThat(ids(dao.query(null, false, false, false, 0, 50, column, "DESC")))
                    .as("descending by %s", column).containsExactlyElementsOf(down);
        });
    }

    @Test
    @DisplayName("should ignore an order column or direction that is not allowed, and still answer the inbox")
    void shouldIgnoreTheOrdering_whenTheColumnOrTheDirectionIsNotAllowed() {
        Inbox inbox = inbox();
        var all = new Integer[] {inbox.charlie().getId(), inbox.alpha().getId(), inbox.delta().getId(),
                inbox.bravo().getId()};
        List<Integer> byNameUp = ids(List.of(inbox.alpha(), inbox.bravo(), inbox.charlie(), inbox.delta()));

        assertThat(ids(dao.query(null, false, false, false, 0, 50, "formattedName; drop table x", "ASC")))
                .containsExactlyInAnyOrder(all);
        // A refused direction leaves the query unordered: the same reports, in neither name order.
        List<Integer> refused = ids(dao.query(null, false, false, false, 0, 50, "formattedName", "sideways"));
        assertThat(refused).containsExactlyInAnyOrder(all).isNotEqualTo(byNameUp)
                .isNotEqualTo(byNameUp.reversed());
        assertThat(dao.queryForCount(null, false, false, false, 0, 50, "nope", "ASC")).isEqualTo(4L);
    }

    @Test
    @DisplayName("should read the stored report file by id for a repair, and answer null for an unknown id")
    void shouldReadTheReportFile_forARepair() {
        HRMDocument first = report("FAKE One", "h-1", "d-1", null);
        HRMDocument second = report("FAKE Two", "h-2", "d-2", null);
        manager.clear();

        assertThat(dao.reportFileForRepair(first.getId())).isEqualTo("FAKE-file-of-FAKE One");
        assertThat(dao.reportFileForRepair(second.getId())).isEqualTo("FAKE-file-of-FAKE Two");
        assertThat(dao.reportFileForRepair(987_654)).isNull();
    }

    @Test
    @DisplayName("should run the repair admission query on an empty table and on one with reports")
    void shouldRunTheRepairAdmissionQuery_whetherOrNotReportsExist() {
        assertThatCode(() -> dao.requireRepairAdmission()).doesNotThrowAnyException();

        report("FAKE One", "h-1", "d-1", null);
        assertThatCode(() -> dao.requireRepairAdmission()).doesNotThrowAnyException();
    }
}
