/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.structured.row;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.commn.dao.WorkFlowDao;
import io.github.carlos_emr.carlos.commn.dao.WorkFlowDaoImpl;
import io.github.carlos_emr.carlos.commn.model.WorkFlow;
import io.github.carlos_emr.carlos.form.FrmRhImmuneGlobulinRecord;
import io.github.carlos_emr.carlos.form.structured.service.FormBindingParser;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormRegistry.Definition;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.hibernate.SessionFactory;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.SharedEntityManagerCreator;
import org.springframework.orm.jpa.vendor.HibernateJpaDialect;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ConcurrentModificationException;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** The RH parent and its WorkFlowState entity must commit and roll back as one Spring transaction. */
@Tag("integration")
@Tag("form")
@EnabledIfSystemProperty(named = "carlos.forms.test.root", matches = ".+")
class PregnancyRecordIntegrationTest {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final DataSource SOURCE = new DriverManagerDataSource(
            "jdbc:h2:mem:rh" + UUID.randomUUID() + ";MODE=MySQL;DATABASE_TO_UPPER=false;DB_CLOSE_DELAY=-1");
    private static final JdbcTemplate SQL = new JdbcTemplate(SOURCE);
    private static SessionFactory factory;
    private static JpaTransactionManager manager;
    private static Definition definition;
    private final LoggedInInfo actor = mock(LoggedInInfo.class);
    private final SecurityInfoManager access = mock(SecurityInfoManager.class);
    private MockedStatic<SpringUtils> spring;
    private TransactionTemplate tx;

    @BeforeAll
    static void database() throws IOException {
        var path = Path.of(System.getProperty("carlos.forms.test.root"), "rh-immune-globulin", "form.json");
        try (var input = Files.newInputStream(path)) {
            var bindings = new FormBindingParser().load(input);
            definition = new Definition("pregnancy-prevention", "formRhImmuneGlobulin", "RhImmuneGlobulin",
                    "formRhImmuneGlobulin", bindings, "a".repeat(64), "Rh", Files.readString(path),
                    Map.of(), null, List.of("formRhImmuneGlobulin"));
        }
        PregnancyRecord.verify(definition);
        var configuration = new Configuration().addAnnotatedClass(WorkFlow.class)
                .setProperty("hibernate.hbm2ddl.auto", "create-drop");
        configuration.getProperties().put("hibernate.connection.datasource", SOURCE);
        factory = configuration.buildSessionFactory();
        manager = new JpaTransactionManager();
        manager.setEntityManagerFactory(factory);
        manager.setDataSource(SOURCE);
        manager.setJpaDialect(new HibernateJpaDialect());
        manager.afterPropertiesSet();
        SQL.execute("CREATE TABLE demographic (demographic_no INT PRIMARY KEY)");
        SQL.update("INSERT INTO demographic VALUES (42), (43)");
        // Independent legacy column inventory. H2 normalizes widths of text and integer columns.
        SQL.execute("""
                CREATE TABLE formRhImmuneGlobulin (
                ID INT AUTO_INCREMENT PRIMARY KEY, demographic_no INT NOT NULL, provider_no INT, formCreated
                DATE, formEdited TIMESTAMP NOT NULL, workflowId INT, state VARCHAR(1),
                dateOfReferral DATETIME, edd DATETIME, motherSurname VARCHAR(30),
                motherFirstname VARCHAR(30), dob DATE, motherHIN VARCHAR(20), motherVC
                VARCHAR(30), motherAddress VARCHAR(60), motherCity VARCHAR(60), motherProvince
                VARCHAR(60), motherPostalCode VARCHAR(10), motherABO VARCHAR(3), motherRHtype
                VARCHAR(4), hospitalForDelivery VARCHAR(255), refPhySurname VARCHAR(30),
                refPhyFirstname VARCHAR(30), refPhyAddress VARCHAR(60), refPhyCity
                VARCHAR(60), refPhyProvince VARCHAR(60), refPhyPostalCode VARCHAR(10),
                refPhyPhone VARCHAR(20), refPhyFax VARCHAR(20), comments VARCHAR, obsHisG
                VARCHAR(10), obsHisP VARCHAR(10), obsHisT VARCHAR(10), obsHisA VARCHAR(10),
                obsHisL VARCHAR(10), obsHisTubMolPregYes TINYINT, obsHisTubMolPregNo TINYINT,
                obsHisMisAbortionYes TINYINT, obsHisMisAbortionNo TINYINT,
                obsHisReceiveAntiDYes TINYINT, obsHisReceiveAntiDNo TINYINT, motherAntibodies
                VARCHAR(4), fatherABO VARCHAR(3), fatherRHtype VARCHAR(4),
                pmHisBlClDisordersYes TINYINT, pmHisBlClDisordersNo TINYINT,
                pmHisBlClDisordersComment VARCHAR, pmHisBlPlTransfusYes TINYINT,
                pmHisBlPlTransfusNo TINYINT, pmHisBlPlTransfusComment VARCHAR, allReactionsYes
                TINYINT, allReactionsNo TINYINT, allReactionsComment VARCHAR,
                curPregDueDateChangeYes TINYINT, curPregDueDateChangeNo TINYINT,
                curPregProceduresYes TINYINT, curPregProceduresNo TINYINT,
                curPregProceduresComment VARCHAR, curPregBleedingYes TINYINT,
                curPregBleedingNo TINYINT, curPregBleedingComment VARCHAR,
                curPregBleedingContYes TINYINT, curPregBleedingContNo TINYINT,
                curPregTraumaYes TINYINT, curPregTraumaNo TINYINT, curPregAntiDYes TINYINT,
                curPregAntiDNo TINYINT, curPregAntiDComment VARCHAR, curPregAntiDReactionYes
                TINYINT, curPregAntiDReactionNo TINYINT, curPregBloodDrawnYes TINYINT,
                curPregBloodDrawnNo TINYINT, curPregDueDateChangeComment VARCHAR,
                famPhySurname VARCHAR(30), famPhyFirstname VARCHAR(30), famPhyAddress
                VARCHAR(60), famPhyCity VARCHAR(60), famPhyProvince VARCHAR(60),
                famPhyPostalCode VARCHAR(10), famPhyPhone VARCHAR(20), famPhyFax VARCHAR(20)
                )
                """);
    }

    @AfterAll
    static void release() {
        if (factory != null) factory.close();
        SQL.execute("SHUTDOWN");
    }

    @BeforeEach
    void authorize() {
        SQL.update("DELETE FROM formRhImmuneGlobulin");
        SQL.update("DELETE FROM workflow");
        var dao = new WorkFlowDaoImpl();
        ReflectionTestUtils.setField(dao, "entityManager", SharedEntityManagerCreator.createSharedEntityManager(factory));
        spring = mockStatic(SpringUtils.class);
        spring.when(() -> SpringUtils.getBean(WorkFlowDao.class)).thenReturn(dao);
        spring.when(() -> SpringUtils.getBean(DataSource.class)).thenReturn(SOURCE);
        spring.when(() -> SpringUtils.getBean(PlatformTransactionManager.class)).thenReturn(manager);
        spring.when(() -> SpringUtils.getBean(SecurityInfoManager.class)).thenReturn(access);
        when(actor.getLoggedInProviderNo()).thenReturn("0023");
        when(access.hasPrivilege(actor, "_form", "r", "42")).thenReturn(true);
        when(access.hasPrivilege(actor, "_form", "w", "42")).thenReturn(true);
        when(access.hasPrivilege(actor, "_demographic", "r", "42")).thenReturn(true);
        when(access.isAllowedAccessToPatientRecord(actor, 42)).thenReturn(true);
        tx = new TransactionTemplate(manager);
    }

    @AfterEach
    void close() {
        if (spring != null) spring.close();
        assertFalse(TransactionSynchronizationManager.hasResource(SOURCE));
    }

    private static void imported(Integer link) {
        SQL.update("""
                INSERT INTO formRhImmuneGlobulin
                (ID,demographic_no,provider_no,formEdited,workflowId,motherABO,fatherABO,
                 motherRHtype,motherAntibodies,curPregAntiDYes,fatherRHtype,comments,edd)
                VALUES (101,42,19,CURRENT_TIMESTAMP,?,'XX','U','N','Y',2,NULL,?,?)
                """, link, "Imported\r\nrévision", "2028-02-29 00:00:00");
    }

    private static void workflow() {
        SQL.update("""
                INSERT INTO workflow (ID,workflow_type,demographic_no,current_state,completion_date)
                VALUES (17,'RH','42','2','2028-02-29'), (18,'RH','43','1',NULL)
                """);
    }

    private int append(int source, String link, String baseline, JsonNode patch) {
        return PregnancyRecord.append(actor, 42, source, link, baseline, definition, patch);
    }

    private static int rows() {
        return SQL.queryForObject("SELECT COUNT(*) FROM formRhImmuneGlobulin", Integer.class);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void unlinkedImportedFormsNeverAcquireAnUnrelatedLaterPregnancy(boolean zero) {
        imported(zero ? 0 : null);
        workflow();
        var original = PregnancyRecord.load(actor, 42, 101, null);
        assertFalse(original.active().present());
        assertThrows(SecurityException.class, () -> PregnancyRecord.load(actor, 42, 101, "17"));
        var edits = JSON.createObjectNode().put("comments", "Edited\r\nnotes").put("curPregBleedingYes", true)
                .put("motherRHtype", "Not Set").put("motherAntibodies", "Not Set");
        int saved = tx.execute(_ -> append(101, null, original.baseline(), edits));
        var result = PregnancyRecord.load(actor, 42, saved, null);
        assertTrue(result.active().present());
        assertNotEquals("17", result.active().id());
        assertEquals("1", result.active().state());
        assertEquals("2028-02-29", result.active().edd());
        assertEquals("23", result.raw().get("provider_no"));
        assertEquals("Edited\r\nnotes", result.raw().get("comments"));
        assertEquals("XX", result.raw().get("motherABO"));
        assertEquals("U", result.raw().get("fatherABO"));
        assertEquals("2", result.raw().get("curPregAntiDYes"));
        assertEquals("1", result.raw().get("curPregBleedingYes"));
        for (var name : List.of("curPregBleedingNo", "fatherRHtype", "motherRHtype", "motherAntibodies")) {
            assertNull(result.raw().get(name), name);
        }
        assertEquals(original.raw(), PregnancyRecord.load(actor, 42, 101, null).raw());
        assertEquals("2", SQL.queryForObject("SELECT current_state FROM workflow WHERE ID=17", String.class));
        assertThrows(ConcurrentModificationException.class,
                () -> tx.execute(_ -> append(101, null, original.baseline(), edits)));
        assertEquals(2, rows());
    }

    @Test
    void newEntryAndLaterEditsShareRollbackAndUseTheLatestWorkflowBaseline() {
        var demographics = new Properties();
        demographics.setProperty("demographic_no", "42");
        demographics.setProperty("formCreated", "2026-01-14");
        demographics.setProperty("motherABO", "O");
        var edits = JSON.createObjectNode().put("edd", "2028-02-29").put("comments", "Synthetic");
        int first;
        try (var _ = mockConstruction(FrmRhImmuneGlobulinRecord.class, (formRecord, _) ->
                when(formRecord.getFormRecord(actor, 42, 0)).thenReturn(demographics))) {
            var opening = PregnancyRecord.load(actor, 42, 0, null);
            assertFalse(opening.active().present());
            var baseline = opening.baseline();
            assertThrows(IllegalStateException.class, () -> append(0, null, baseline, edits));
            tx.executeWithoutResult(status -> {
                assertTrue(append(0, null, opening.baseline(), edits) > 0);
                assertEquals(1, rows());
                status.setRollbackOnly();
            });
            assertEquals(0, rows());
            assertEquals(0, SQL.queryForObject("SELECT COUNT(*) FROM workflow", Integer.class));
            first = tx.execute(_ -> append(0, null, opening.baseline(), edits));
        }
        var original = PregnancyRecord.load(actor, 42, first, null);
        var id = original.active().id();
        assertEquals("o", original.raw().get("motherABO"));
        assertNull(original.raw().get("fatherABO"));
        assertNull(original.raw().get("motherRHtype"));
        assertEquals("2028-02-29", original.active().edd());
        assertThrows(SecurityException.class, () -> PregnancyRecord.load(actor, 42, first, "9999"));
        SQL.update("UPDATE workflow SET current_state='2' WHERE ID=?", Integer.valueOf(id));
        var changed = JSON.createObjectNode().put("state", "3").put("edd", "2028-03-04");
        assertThrows(ConcurrentModificationException.class,
                () -> tx.execute(_ -> append(first, id, original.baseline(), changed)));
        var refreshed = PregnancyRecord.load(actor, 42, first, id);
        int second = tx.execute(_ -> append(first, id, refreshed.baseline(), changed));
        var latest = PregnancyRecord.load(actor, 42, second, id);
        assertEquals("3", latest.active().state());
        assertEquals("2028-03-04", latest.active().edd());
        assertEquals("2028-03-04 00:00:00", latest.raw().get("edd"));
        assertEquals("2028-02-29 00:00:00", PregnancyRecord.load(actor, 42, first, id).raw().get("edd"));
        var prior = PregnancyRecord.load(actor, 42, first, id);
        assertTrue(prior.superseded());
        assertTrue(prior.readOnly());
        assertEquals("2028-02-29", prior.active().edd());
        assertEquals("1", prior.active().state());
        assertThrows(ConcurrentModificationException.class,
                () -> tx.execute(_ -> append(first, id, prior.baseline(), edits)));
        int closed = tx.execute(_ -> append(second, id, latest.baseline(), JSON.createObjectNode().put("state", "C")));
        var end = PregnancyRecord.load(actor, 42, closed, id);
        assertTrue(end.active().closed());
        assertThrows(ConcurrentModificationException.class, () -> tx.execute(_ -> append(closed, id, end.baseline(), edits)));
        assertEquals(3, rows());
    }

    @Test
    void injectionCannotFollowAClosureOrMoveToAnotherWorkflowBetweenValidationAndCommit() {
        imported(17);
        workflow();
        when(access.hasPrivilege(actor, "_prevention", "w", "42")).thenReturn(true);
        var parent = PregnancyRecord.load(actor, 42, 101, "17");
        String fingerprint = parent.baseline();
        assertThrows(IllegalStateException.class, () -> PregnancyRecord.lockEvent(actor, 42, 101, "17", fingerprint));
        var active = tx.execute(_ -> PregnancyRecord.lockEvent(actor, 42, 101, "17", fingerprint));
        assertEquals("17", active.id());
        assertThrows(SecurityException.class,
                () -> tx.execute(_ -> PregnancyRecord.lockEvent(actor, 42, 101, "18", fingerprint)));
        SQL.update("UPDATE workflow SET current_state='C' WHERE ID=17");
        assertThrows(ConcurrentModificationException.class,
                () -> tx.execute(_ -> PregnancyRecord.lockEvent(actor, 42, 101, "17", fingerprint)));
        assertEquals(1, rows());
    }

    @Test
    void completedWeeksChangeAtClinicDateBoundariesIncludingDaylightSaving() {
        var due = java.time.LocalDate.of(2026, java.time.Month.DECEMBER, 19);
        for (int days : new int[]{-280, -84, -49, -48, -47, -7, -1, 0, 6, 7}) {
            assertEquals(String.valueOf((280 + days) / 7),
                    PregnancyRecord.weeks(due.plusDays(days).toString(), due.toString()));
        }
        assertEquals("Unknown", PregnancyRecord.weeks("2026-02-30", due.toString()));
        assertEquals("Unknown", PregnancyRecord.weeks("2024-12-01", due.toString()));
        assertEquals("", PregnancyRecord.weeks(null, due.toString()));
    }

    @Test
    void invalidChoicesDatesAndCrossPatientRowsCannotBeCommitted() {
        imported(17);
        workflow();
        var opening = PregnancyRecord.load(actor, 42, 101, "17");
        for (var invalid : List.of(JSON.createObjectNode().put("edd", "2023-02-29"),
                JSON.createObjectNode().put("edd", "1899-12-31"), JSON.createObjectNode().put("dob", "3101-01-01"),
                JSON.createObjectNode().put("edd", "2026-01-11 12:00"), JSON.createObjectNode().put("state", "0"),
                JSON.createObjectNode().put("motherABO", "U"), JSON.createObjectNode().put("curPregAntiDYes", "1"),
                JSON.createObjectNode().put("curPregBleedingYes", true).put("curPregBleedingNo", true),
                JSON.createObjectNode().put("provider_no", "17"), JSON.createObjectNode().put("motherSurname", "a".repeat(31)))) {
            assertThrows(IllegalArgumentException.class, () -> tx.execute(_ -> append(101, "17", opening.baseline(), invalid)));
        }
        assertNull(PregnancyRecord.date("", false));
        assertEquals("1900-01-01", PregnancyRecord.date("1900-01-01", false));
        assertEquals("3100-12-31 00:00:00", PregnancyRecord.date("3100-12-31", true));
        SQL.update("UPDATE formRhImmuneGlobulin SET workflowId=18 WHERE ID=101");
        assertThrows(SecurityException.class, () -> PregnancyRecord.load(actor, 42, 101, null));
        assertEquals(1, rows());
    }
}
