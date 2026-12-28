/*
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.commn.dao;

import static java.util.stream.Collectors.joining;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.stream.Stream;

import io.github.carlos_emr.carlos.commn.model.EForm;
import io.github.carlos_emr.carlos.commn.model.EFormReportTool;
import io.github.carlos_emr.carlos.commn.model.EFormValue;
import io.github.carlos_emr.carlos.managers.EFormReportToolManagerImpl;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/** Report tables of the eForm report tool, made and filled on a real database. */
@Tag("integration")
@Tag("dao")
@Tag("eform")
@Transactional(propagation = Propagation.NOT_SUPPORTED) // making a table commits, so each step commits by itself
class EFormReportToolDaoIntegrationTest extends CarlosTestBase {

    private static final int FORM = 990042;
    private static final String FIRST = "patientReportedMedicationHistoryFirst";
    private static final String SECOND = "patientReportedMedicationHistorySecond";
    private static final String CUT = "patientReportedMedicationHisto";

    @PersistenceContext private EntityManager em;
    @Autowired private EFormReportToolDao reports;
    @Autowired private EFormValueDao values;
    @Autowired private PlatformTransactionManager transactions;

    private final LoggedInInfo actor = new LoggedInInfo();
    private final EFormDataDao forms = mock(EFormDataDao.class);
    private final EFormReportToolManagerImpl manager = new EFormReportToolManagerImpl();
    private final List<EFormReportTool> made = new ArrayList<>();
    private TransactionTemplate tx;

    @BeforeEach
    void setUp() {
        tx = new TransactionTemplate(transactions);
        var security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(actor, "_admin.eformreporttool", "w", null)).thenReturn(true);
        var form = new EForm();
        ReflectionTestUtils.setField(form, "id", FORM);
        var library = mock(EFormDao.class);
        when(library.findById(FORM)).thenReturn(form);
        ReflectionTestUtils.setField(manager, "securityInfoManager", security);
        ReflectionTestUtils.setField(manager, "eformDao", library);
        ReflectionTestUtils.setField(manager, "eformDataDao", forms);
        ReflectionTestUtils.setField(manager, "eformValueDao", values);
        ReflectionTestUtils.setField(manager, "eformReportToolDao", reports);
    }

    @AfterEach
    void removeReports() {
        tx.executeWithoutResult(status -> em.createNativeQuery("delete from eform_values where fid = " + FORM)
                .executeUpdate());
        for (EFormReportTool report : made) {
            tx.executeWithoutResult(status -> reports.remove(report.getId()));
            tx.executeWithoutResult(status -> reports.drop(report));
        }
    }

    @Test
    void shouldKeepEveryAnswer_whenLongFieldNamesStartAlike() {
        String longest = "x".repeat(70);
        save(1, FIRST, "ONE", SECOND, "TWO");
        save(2, SECOND, "TWO");
        // Stored when a name was still cut at 30 characters.
        save(3, CUT, "ONE", CUT, "TWO");
        save(4, longest + "A", "ONE", longest + "B", "TWO");
        listForms(1, 2, 3, 4);
        var report = new EFormReportTool();
        report.setName("test");
        report.setEformId(FORM);
        tx.executeWithoutResult(status -> manager.addNew(actor, report));
        made.add(report);

        refresh(report);

        assertThat(read(report, FIRST, SECOND, CUT, "x".repeat(64))).containsExactly(
                row(1, "ONE", "TWO", null, null),
                row(2, null, "TWO", null, null),
                row(3, null, null, "ONE; TWO", null),
                row(4, null, null, null, "ONE; TWO"));
    }

    @Test
    void shouldFillTheShortColumn_whenTheTableIsOlderThanTheLongNames() {
        save(1, FIRST, "ONE", SECOND, "TWO", "short", "THREE");
        save(2, SECOND, "TWO");
        listForms(1, 2);
        var report = new EFormReportTool();
        report.setName("test");
        report.setEformId(FORM);
        report.setTableName("ERT_test" + String.format(java.util.Locale.ROOT, "%08o",
                java.util.concurrent.ThreadLocalRandom.current().nextInt(1 << 24)));
        tx.executeWithoutResult(status -> em.createNativeQuery("create table " + report.getTableName()
                + " (id int not null auto_increment primary key, fdid int not null, demographicNo int not null,"
                + " dateFormCreated datetime not null, providerNo varchar(6) not null, eft_latest int not null,"
                + " dateCreated timestamp not null, `" + CUT + "` text, `short` text)").executeUpdate());
        tx.executeWithoutResult(status -> reports.persist(report));
        made.add(report);

        refresh(report);

        assertThat(read(report, CUT, "short")).containsExactly(
                row(1, "ONE; TWO", "THREE"), row(2, "TWO", null));
    }

    private void save(int form, String... namesAndAnswers) {
        tx.executeWithoutResult(status -> {
            for (int i = 0; i < namesAndAnswers.length; i += 2) {
                var value = new EFormValue();
                value.setFormId(FORM);
                value.setFormDataId(form);
                value.setDemographicId(101);
                value.setVarName(namesAndAnswers[i]);
                value.setVarValue(namesAndAnswers[i + 1]);
                values.persist(value);
            }
        });
    }

    private void listForms(int... ids) {
        List<Object[]> rows = new ArrayList<>();
        for (int id : ids) {
            rows.add(new Object[] {id, 101, new Date(0L), new Date(0L), "999998"});
        }
        when(forms.findMetaFieldsByFormId(FORM)).thenReturn(rows);
    }

    private void refresh(EFormReportTool report) {
        tx.executeWithoutResult(status -> manager.populateReportTable(actor, report.getId()));
    }

    private static List<Object> row(Object... cells) {
        return Arrays.asList(cells);
    }

    private List<List<Object>> read(EFormReportTool report, String... columns) {
        String cells = Stream.of(columns).map(column -> ", substring(`" + column + "`, 1, 100)").collect(joining());
        List<?> rows = tx.execute(status -> em.createNativeQuery("select fdid" + cells + " from "
                + report.getTableName() + " r order by r.fdid").getResultList());
        return rows.stream().map(found -> row((Object[]) found)).toList();
    }
}
