/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.commn.model.ReportConfig;
import io.github.carlos_emr.carlos.commn.model.ReportTemplates;
import io.github.carlos_emr.carlos.commn.service.ReportConfigurationService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.data.RptReportConfigData;
import io.github.carlos_emr.carlos.report.reportByTemplate.ReportManager;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.AdditionalAnswers.delegatesTo;

/** Real database commit/rollback coverage for the report editor's multi-write operations. */
@Tag("integration")
@Tag("dao")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class ReportConfigurationDaoIntegrationTest extends CarlosTestBase {
    @Autowired private ReportConfigDao configurations;
    @Autowired private ReportTemplatesDao templates;
    @Autowired private ReportTableFieldCaptionDao captions;
    @Autowired private ReportConfigurationService service;
    @Autowired private PlatformTransactionManager transactionManager;
    @PersistenceContext(unitName = "entityManagerFactory") private EntityManager entityManager;

    private ReportConfig config(String name, int order, String save) {
        ReportConfig r = new ReportConfig();
        r.setReportId(5549);
        r.setName(name);
        r.setCaption("");
        r.setTableName("formBCAR");
        r.setOrderNo(order);
        r.setSave(save);
        return r;
    }

    private void cleanup() {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            for (ReportConfig r : configurations.findByReportId(5549)) configurations.remove(r.getId());
        });
    }

    @Test
    void shouldRollbackTheFirstTemplate_whenTheSecondPersistenceCallFails() {
        String prefix = "Report upload fixture " + UUID.randomUUID();
        LoggedInInfo author = new LoggedInInfo();
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(author, "_admin.reporting", SecurityInfoManager.WRITE, null)).thenReturn(true);
        String upload = "<report-list>" + templateXml(prefix + " first", "")
                + templateXml(prefix + " second", "") + "</report-list>";
        ReportTemplatesDao failing = mock(ReportTemplatesDao.class, delegatesTo(templates));
        AtomicInteger inserts = new AtomicInteger();
        doAnswer(call -> {
            templates.persist(call.getArgument(0));
            templates.flush();
            if (inserts.incrementAndGet() == 2) {
                throw new DataIntegrityViolationException("Synthetic failure during the second template save");
            }
            return null;
        }).when(failing).persist(any(ReportTemplates.class));

        try (var beans = mockStatic(SpringUtils.class, CALLS_REAL_METHODS)) {
            beans.when(() -> SpringUtils.getBean(SecurityInfoManager.class)).thenReturn(security);
            beans.when(() -> SpringUtils.getBean(ReportTemplatesDao.class)).thenReturn(failing);
            assertThat(new ReportManager().addTemplate(null, upload, author))
                    .isEqualTo("Error: The report template could not be saved");
            assertThat(inserts.get()).isEqualTo(2);
            assertThat(templates.findAll()).noneMatch(row -> row.getTemplateTitle().startsWith(prefix));

            beans.when(() -> SpringUtils.getBean(ReportTemplatesDao.class)).thenReturn(templates);
            assertThat(new ReportManager().addTemplate(" ", upload, author))
                    .isEqualTo("Saved Successfully");
            var saved = templates.findAll().stream().filter(row -> row.getTemplateTitle().startsWith(prefix)).toList();
            assertThat(saved).extracting(ReportTemplates::getTemplateTitle)
                    .containsExactlyInAnyOrder(prefix + " first", prefix + " second");
            assertThat(saved).extracting(ReportTemplates::getUuid).doesNotHaveDuplicates()
                    .allSatisfy(uuid -> assertThat(uuid).isNotBlank());
        } finally {
            removeTemplatesWithTitlePrefix(prefix);
        }
    }

    @Test
    void shouldRejectOverlengthTemplateFields_beforeWritingAnyRow() {
        String prefix = "Field length fixture " + UUID.randomUUID();
        String title = prefix + "é".repeat(80 - prefix.length());
        String first = templateXml(prefix + " first", "");
        LoggedInInfo author = new LoggedInInfo();
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(author, "_admin.reporting", SecurityInfoManager.WRITE, null)).thenReturn(true);

        try (var beans = mockStatic(SpringUtils.class, CALLS_REAL_METHODS)) {
            beans.when(() -> SpringUtils.getBean(SecurityInfoManager.class)).thenReturn(security);
            ReportManager manager = new ReportManager();
            assertThat(manager.addTemplate(null, "<report-list>" + first + templateXml(title + "é", "") + "</report-list>", author))
                    .isEqualTo("Error: The report title must be at most 80 characters");
            assertThat(manager.addTemplate(null, "<report-list>" + first + templateXml(title, "t".repeat(33)) + "</report-list>", author))
                    .isEqualTo("Error: The report type must be at most 32 characters");
            assertThat(manager.addTemplate("u".repeat(61), "<report-list>" + first + "</report-list>", author))
                    .isEqualTo("Error: The template UUID must be at most 60 characters");
            assertThat(templates.findAll()).noneMatch(row -> row.getTemplateTitle().startsWith(prefix));
        } finally {
            removeTemplatesWithTitlePrefix(prefix);
        }
    }

    @Test
    void shouldRetainReportContent_whenEditingATitleAtItsCharacterLimit() {
        String prefix = "Field length fixture " + UUID.randomUUID();
        // H2 VARCHAR counts UTF-16 code units. The production utf8mb4 column counts a supplementary character once.
        String character = "true".equals(System.getenv("CARLOS_TEST_MARIADB_DAO")) ? "🧪" : "é";
        String title = prefix + character.repeat(80 - prefix.length());
        String type = "sql";
        String uuid = UUID.randomUUID().toString() + "u".repeat(24);
        String description = "Quarterly follow-up report. ".repeat(12).strip();
        String query = "SELECT '" + "Follow-up ".repeat(30).strip() + "'";
        LoggedInInfo author = new LoggedInInfo();
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(author, "_admin.reporting", SecurityInfoManager.WRITE, null)).thenReturn(true);

        try (var beans = mockStatic(SpringUtils.class, CALLS_REAL_METHODS)) {
            beans.when(() -> SpringUtils.getBean(SecurityInfoManager.class)).thenReturn(security);
            String report = """
                    <report title="%s" description="%s"><type>%s</type><query>%s</query></report>
                    """.formatted(title, description, type, query);
            String upload = "<report-list>" + report + "</report-list>";
            ReportManager manager = new ReportManager();
            assertThat(manager.addTemplate(uuid, upload, author)).isEqualTo("Saved Successfully");
            ReportTemplates saved = templates.findByUuid(uuid);
            assertThat(saved).isNotNull();
            assertThat(saved.getTemplateTitle()).isEqualTo(title);
            assertThat(saved.getType()).isEqualTo(type);
            assertThat(saved.getUuid()).isEqualTo(uuid);
            assertThat(saved.getTemplateDescription()).isEqualTo(description);
            assertThat(saved.getTemplateSql()).isEqualTo(query);
            assertThat(saved.getTemplateXml()).isEqualTo(report.strip());

            assertThat(manager.updateTemplate(uuid, saved.getId().toString(), saved.getTemplateXml(), author))
                    .isEqualTo("Saved Successfully");
            ReportTemplates edited = templates.findByUuid(uuid);
            assertThat(edited.getId()).isEqualTo(saved.getId());
            assertThat(edited.getTemplateTitle()).isEqualTo(title);
            assertThat(edited.getTemplateXml()).isEqualTo(saved.getTemplateXml());
        } finally {
            removeTemplatesWithTitlePrefix(prefix);
        }
    }

    private static String templateXml(String title, String type) {
        return """
                <report title="%s" description="Fixture"><type>%s</type><query>SELECT 1</query></report>
                """.formatted(title, type);
    }

    private void removeTemplatesWithTitlePrefix(String prefix) {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> templates.findAll().stream()
                .filter(row -> row.getTemplateTitle().startsWith(prefix)).forEach(row -> templates.remove(row.getId())));
    }

    @Test
    void shouldPreserveNativeMetadataDatesDecimalsAndOrdering_forConfiguredReports() throws Exception {
        var result = io.github.carlos_emr.carlos.report.data.ConfiguredReportQuery.read(
                "select * from (select cast('2026-08-02' as date) as service_date, cast(12.30 as decimal(8,2)) as amount "
                + "union all select cast('2026-08-01' as date), cast(-1.20 as decimal(8,2))) report_values order by service_date");
        assertThat(result.rows()).hasSize(2);
        assertThat(result.rows().get(0).value("service_date")).isEqualTo("2026-08-01");
        assertThat(result.rows().get(0).value("amount")).isEqualTo("-1.20");
        assertThat(result.rows().get(1).value("amount")).isEqualTo("12.30");
    }

    @Test
    void shouldCommitGeneratedIdentifiersAndOrderedReads_forSavedReportVariants() throws Exception {
        cleanup();
        try {
            ReportConfig first = config("first", 9, "A");
            ReportConfig other = config("other", 0, "B");
            new TransactionTemplate(transactionManager).executeWithoutResult(status -> configurations.persist(first));
            service.insertWithOrder(other);
            assertThat(first.getId()).isPositive();
            assertThat(other.getId()).isPositive().isNotEqualTo(first.getId());
            assertThat(other.getOrderNo()).isEqualTo(10);
            assertThat(configurations.findByReportIdAndSave(5549, "A")).extracting(ReportConfig::getName).containsExactly("first");
            assertThat(configurations.findByReportId(5549)).extracting(ReportConfig::getOrderNo).containsExactly(9, 10);
            assertThat(configurations.findFormTableNames(5549)).containsExactly("formBCAR");
            assertThat(new RptReportConfigData().getConfigObj("B", "5549")).hasSize(1);
        } finally {
            cleanup();
        }
    }

    @Test
    @Transactional
    void shouldReadNullOrderAsZero_forLegacySavedConfigurations() throws Exception {
        ReportConfig zeroOrder = config("zeroOrder", 0, "nullable-order");
        ReportConfig nullOrder = config("nullOrder", 1, "nullable-order");
        ReportConfig later = config("later", 2, "nullable-order");
        configurations.persist(zeroOrder);
        configurations.persist(nullOrder);
        configurations.persist(later);
        entityManager.flush();
        entityManager.createNativeQuery("update reportConfig set order_no=NULL where id=?1")
                .setParameter(1, nullOrder.getId()).executeUpdate();
        entityManager.clear();

        assertThat(configurations.findByReportIdAndSave(5549, "nullable-order"))
                .extracting(ReportConfig::getId)
                .containsExactly(zeroOrder.getId(), nullOrder.getId(), later.getId());
        var row = (java.util.Properties) new RptReportConfigData()
                .getConfigObj("nullable-order", "5549").get(1);
        assertThat(row).containsEntry("name", "nullOrder").containsEntry("order_no", "0");
        assertThat(configurations.nextOrder(5549)).isEqualTo(3);
        entityManager.flush();
        assertThat(entityManager.createNativeQuery("select order_no from reportConfig where id=?1")
                .setParameter(1, nullOrder.getId()).getSingleResult()).isNull();
    }

    @Test
    void shouldRollbackEarlierDelete_whenLaterWriteFails() {
        cleanup();
        try {
            ReportConfig first = config("duplicate", 1, "A");
            ReportConfig second = config("duplicate", 2, "A");
            new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
                configurations.persist(first);
                configurations.persist(second);
            });
            ReportConfigDao failing = mock(ReportConfigDao.class, delegatesTo(configurations));
            AtomicInteger deletes = new AtomicInteger();
            doAnswer(call -> {
                if (deletes.incrementAndGet() == 2) throw new IllegalStateException("synthetic second-write failure");
                Object id = call.getArgument(0);
                boolean removed = configurations.remove(id);
                configurations.flush(); // Execute the earlier DELETE on the physical connection before failing.
                return removed;
            }).when(failing).remove(anyInt());
            ProxyFactory factory = new ProxyFactory(new ReportConfigurationService(failing, captions));
            factory.setProxyTargetClass(true);
            factory.addAdvice(new TransactionInterceptor(transactionManager, new AnnotationTransactionAttributeSource()));
            ReportConfigurationService failingService = (ReportConfigurationService) factory.getProxy();
            assertThatThrownBy(() -> failingService.deleteMatching(5549, "duplicate", "", "formBCAR", "A"))
                    .isInstanceOf(IllegalStateException.class).hasMessage("synthetic second-write failure");
            assertThat(deletes.get()).isEqualTo(2);
            // This read opens a new transaction after the service transaction has ended.
            assertThat(configurations.findByReportId(5549)).hasSize(2);
        } finally {
            cleanup();
        }
    }

    @Test
    void shouldPreserveTheMovedField_whenTargetRangeIsEmpty() {
        cleanup();
        try {
            ReportConfig first = config("first", 1, "A");
            service.insertWithOrder(first);
            service.shiftAndRemove(5549, "A", first.getId(), 100);
            assertThat(configurations.find(first.getId())).isNotNull();
            assertThat(configurations.find(first.getId()).getOrderNo()).isEqualTo(100);
        } finally {
            cleanup();
        }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
            "third,first,third:first:second",
            "first,third,second:first:third"
    })
    @Tag("update")
    void shouldMoveTheSelectedField_beforeTheTargetWithoutDroppingRows(
            String selected, String target, String expectedNames) {
        cleanup();
        try {
            for (int index = 0; index < 3; index++) {
                ReportConfig row = config(java.util.List.of("first", "second", "third").get(index), index + 1, "A");
                row.setCaption("FAKE-5926 & Ω");
                new TransactionTemplate(transactionManager).executeWithoutResult(status -> configurations.persist(row));
            }
            ReportConfig otherVariant = config("other", 42, "B");
            new TransactionTemplate(transactionManager).executeWithoutResult(status -> configurations.persist(otherVariant));
            var before = configurations.findByReportIdAndSave(5549, "A");
            var selectedRow = before.stream().filter(row -> row.getName().equals(selected)).findFirst().orElseThrow();
            int position = before.stream().filter(row -> row.getName().equals(target)).findFirst().orElseThrow().getOrderNo();
            var originalIds = before.stream().map(ReportConfig::getId).toList();

            service.shiftAndRemove(5549, "A", selectedRow.getId(), position);

            var after = configurations.findByReportIdAndSave(5549, "A");
            assertThat(after).extracting(ReportConfig::getName).containsExactly(expectedNames.split(":"));
            assertThat(after).extracting(ReportConfig::getId).containsExactlyInAnyOrderElementsOf(originalIds);
            assertThat(after).allSatisfy(row -> {
                assertThat(row.getCaption()).isEqualTo("FAKE-5926 & Ω");
                assertThat(row.getTableName()).isEqualTo("formBCAR");
            });
            assertThat(configurations.find(selectedRow.getId()).getOrderNo()).isEqualTo(position);
            assertThat(configurations.find(otherVariant.getId()).getOrderNo()).isEqualTo(42);
        } finally { cleanup(); }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"third,second,first:third:second", "first,third,second:first:third"})
    @Tag("update")
    void shouldMoveToTheSpecificTarget_whenLegacyOrderNumbersAreTied(String selected, String target, String expected) {
        cleanup();
        try {
            for (String name : java.util.List.of("first", "second", "third")) {
                new TransactionTemplate(transactionManager).executeWithoutResult(status -> configurations.persist(config(name, 0, "A")));
            }
            var before = configurations.findByReportIdAndSave(5549, "A");
            var selectedRow = before.stream().filter(row -> row.getName().equals(selected)).findFirst().orElseThrow();
            var targetRow = before.stream().filter(row -> row.getName().equals(target)).findFirst().orElseThrow();
            new TransactionTemplate(transactionManager).executeWithoutResult(status -> entityManager.createNativeQuery(
                    "update reportConfig set order_no=NULL where id=?1").setParameter(1, targetRow.getId()).executeUpdate());
            new RptReportConfigData().updateRecordOrder("A", "5549", selectedRow.getId().toString(), "0", targetRow.getId().toString());
            var after = configurations.findByReportIdAndSave(5549, "A");
            assertThat(after).extracting(ReportConfig::getName).containsExactly(expected.split(":"));
            assertThat(after).extracting(ReportConfig::getId).containsExactlyInAnyOrderElementsOf(before.stream().map(ReportConfig::getId).toList());
        } finally { cleanup(); }
    }

    @Test
    @Tag("update")
    void shouldLeaveTiedOrdersUnchanged_whenTheSpecificTargetIsTheSelectedRow() {
        cleanup();
        try {
            ReportConfig first = config("first", 0, "A");
            ReportConfig second = config("second", 0, "A");
            new TransactionTemplate(transactionManager).executeWithoutResult(status -> {configurations.persist(first); configurations.persist(second);});
            service.moveBefore(5549, "A", second.getId(), second.getId());
            assertThat(configurations.findByReportIdAndSave(5549, "A"))
                    .extracting(ReportConfig::getId, ReportConfig::getOrderNo)
                    .containsExactly(tuple(first.getId(), 0), tuple(second.getId(), 0));
            int firstId = first.getId();
            int secondId = second.getId();
            assertThatThrownBy(() -> service.moveBefore(5549, "B", firstId, secondId)).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> service.moveBefore(5549, "A", firstId, -1)).isInstanceOf(IllegalArgumentException.class);
        } finally { cleanup(); }
    }

    @Test
    @Tag("update")
    void shouldRecomputeFromTheCommittedOrder_whenTwoMovesOverlap() throws Exception {
        cleanup();
        var pool = java.util.concurrent.Executors.newFixedThreadPool(2);
        var firstMoved = new java.util.concurrent.CountDownLatch(1);
        var commitFirst = new java.util.concurrent.CountDownLatch(1);
        var secondEntered = new java.util.concurrent.CountDownLatch(1);
        try {
            for (int index = 0; index < 3; index++) {
                var row = config(java.util.List.of("first", "second", "third").get(index), index + 1, "A");
                new TransactionTemplate(transactionManager).executeWithoutResult(status -> configurations.persist(row));
            }
            var rows = configurations.findByReportIdAndSave(5549, "A");
            var first = pool.submit(() -> new TransactionTemplate(transactionManager).execute(status -> {
                service.moveBefore(5549, "A", rows.get(2).getId(), rows.get(0).getId());
                firstMoved.countDown();
                try { if (!commitFirst.await(10, java.util.concurrent.TimeUnit.SECONDS)) throw new AssertionError("First move was never released"); }
                catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); throw new AssertionError(interrupted); }
                return true;
            }));
            assertThat(firstMoved.await(10, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
            var second = pool.submit(() -> {
                secondEntered.countDown();
                service.moveBefore(5549, "A", rows.get(0).getId(), rows.get(2).getId());
                return true;
            });
            assertThat(secondEntered.await(10, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
            assertThatThrownBy(() -> second.get(250, java.util.concurrent.TimeUnit.MILLISECONDS))
                    .isInstanceOf(java.util.concurrent.TimeoutException.class);
            commitFirst.countDown();
            assertThat(first.get(10, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
            assertThat(second.get(10, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
            assertThat(configurations.findByReportIdAndSave(5549, "A"))
                    .extracting(ReportConfig::getName).containsExactly("first", "third", "second");
        } finally {
            commitFirst.countDown();
            pool.shutdownNow();
            assertThat(pool.awaitTermination(15, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
            cleanup();
        }
    }

    @Test
    @Tag("update")
    void shouldRetainNullableVariantCompatibility_forTheLegacyMoveApi() {
        cleanup();
        try {
            ReportConfig row = config("nullable variant", 1, null);
            new TransactionTemplate(transactionManager).executeWithoutResult(status -> configurations.persist(row));
            service.shiftAndRemove(5549, null, row.getId(), 10);
            assertThat(configurations.find(row.getId()).getOrderNo()).isEqualTo(10);
        } finally { cleanup(); }
    }

    @Test
    @Tag("update")
    void shouldReorderBothLegacyNullVariantRows_whenTheTargetPositionIsOccupied() {
        cleanup();
        try {
            ReportConfig first = config("first nullable", 1, null);
            ReportConfig second = config("second nullable", 2, null);
            new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
                configurations.persist(first);
                configurations.persist(second);
            });
            service.shiftAndRemove(5549, null, second.getId(), 1);
            assertThat(configurations.find(second.getId()).getOrderNo()).isEqualTo(1);
            assertThat(configurations.find(first.getId()).getOrderNo()).isEqualTo(2);
            assertThat(configurations.findByReportIdAndSave(5549, null))
                    .extracting(ReportConfig::getId).containsExactly(second.getId(), first.getId());
        } finally { cleanup(); }
    }

    @Test
    @Tag("update")
    void shouldKeepEveryOrderNumber_whenMovingAFieldToItsCurrentPosition() {
        cleanup();
        try {
            ReportConfig first = config("first", 1, "A");
            ReportConfig second = config("second", 2, "A");
            new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
                configurations.persist(first);
                configurations.persist(second);
            });
            service.shiftAndRemove(5549, "A", first.getId(), 1);
            assertThat(configurations.findByReportIdAndSave(5549, "A"))
                    .extracting(ReportConfig::getId, ReportConfig::getOrderNo)
                    .containsExactly(tuple(first.getId(), 1), tuple(second.getId(), 2));
        } finally { cleanup(); }
    }

    @Test
    @Tag("update")
    void shouldMoveBeforeALegacyNullOrder_whenTheTargetIsZero() {
        cleanup();
        try {
            ReportConfig legacy = config("legacy", 0, "A");
            ReportConfig selected = config("selected", 2, "A");
            new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
                configurations.persist(legacy);
                configurations.persist(selected);
                configurations.flush();
                entityManager.createNativeQuery("update reportConfig set order_no=null where id=?1")
                        .setParameter(1, legacy.getId()).executeUpdate();
                entityManager.clear();
            });
            assertThat(configurations.find(legacy.getId()).getOrderNo()).isZero();
            service.shiftAndRemove(5549, "A", selected.getId(), 0);
            assertThat(configurations.findByReportIdAndSave(5549, "A"))
                    .extracting(ReportConfig::getId).containsExactly(selected.getId(), legacy.getId());
            assertThat(configurations.find(legacy.getId()).getOrderNo()).isEqualTo(1);
        } finally { cleanup(); }
    }

    @Test
    @Tag("read")
    void shouldUseIdentifierOrder_forNullAndZeroOrderTies() {
        cleanup();
        try {
            ReportConfig zero = config("zero", 0, "A");
            ReportConfig legacy = config("legacy", 0, "A");
            new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
                configurations.persist(zero);
                configurations.persist(legacy);
                configurations.flush();
                entityManager.createNativeQuery("update reportConfig set order_no=null where id=?1")
                        .setParameter(1, legacy.getId()).executeUpdate();
                entityManager.clear();
            });
            assertThat(configurations.findByReportIdAndSave(5549, "A"))
                    .extracting(ReportConfig::getId).containsExactly(zero.getId(), legacy.getId());
            assertThat(configurations.findByReportId(5549))
                    .extracting(ReportConfig::getId).containsExactly(zero.getId(), legacy.getId());
        } finally { cleanup(); }
    }

    @Test
    void shouldRejectRemoval_forMismatchedReportOrSavedVariant() {
        cleanup();
        try {
            ReportConfig first = config("first", 1, "A");
            service.insertWithOrder(first);
            int configurationId = first.getId();
            assertThatThrownBy(() -> service.shiftAndRemove(5549, "B", configurationId, 1))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> service.shiftAndRemove(5550, "A", configurationId, 1))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThat(configurations.find(configurationId)).isNotNull();
        } finally {
            cleanup();
        }
    }
}
