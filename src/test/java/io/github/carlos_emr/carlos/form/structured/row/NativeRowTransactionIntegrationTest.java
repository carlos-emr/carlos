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

import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.form.FrmLabReq07Record;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormRegistry.Definition;
import io.github.carlos_emr.carlos.form.structured.service.NativeOpeningDate;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ConcurrentModificationException;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import static io.github.carlos_emr.carlos.form.structured.row.NativeRowStorageIntegrationTest.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Exercise the Spring boundary with a real transaction manager and a private database per test. */
@Tag("integration")
@Tag("form")
class NativeRowTransactionIntegrationTest {
    private static final NativeRowForm FORM = NativeRowForm.SELF_ASSESSMENT;
    private final LoggedInInfo actor = mock(LoggedInInfo.class);
    private final SecurityInfoManager access = mock(SecurityInfoManager.class);
    private final NativeRowAdapter adapter = new NativeRowAdapter();
    private final Definition form = new Definition(adapter.family(), FORM.view(), FORM.formClass, FORM.table,
            bindings(FORM), "a".repeat(64), "Assessment", "{}", Map.of(), null, List.of(FORM.view()));
    private Connection db;
    private DataSource source;
    private TransactionTemplate transaction;
    private MockedStatic<SpringUtils> spring;
    private int original;

    @BeforeEach
    void setup() throws SQLException {
        db = database();
        install(db, FORM);
        original = new NativeRowStore(db, FORM).append(22, 0, imported(FORM));
        db.commit();
        db.setAutoCommit(true);
        source = new SingleConnectionDataSource(db, true);
        var manager = new DataSourceTransactionManager(source);
        transaction = new TransactionTemplate(manager);
        spring = mockStatic(SpringUtils.class);
        spring.when(() -> SpringUtils.getBean(DataSource.class)).thenReturn(source);
        spring.when(() -> SpringUtils.getBean(PlatformTransactionManager.class)).thenReturn(manager);
        spring.when(() -> SpringUtils.getBean(SecurityInfoManager.class)).thenReturn(access);
        when(actor.getLoggedInProviderNo()).thenReturn("323");
        when(access.hasPrivilege(actor, "_form", "r", "22")).thenReturn(true);
        when(access.hasPrivilege(actor, "_demographic", "r", "22")).thenReturn(true);
        when(access.hasPrivilege(actor, "_form", "w", "22")).thenReturn(true);
        when(access.isAllowedAccessToPatientRecord(actor, 22)).thenReturn(true);
    }

    @AfterEach
    void close() throws SQLException {
        if (spring != null) spring.close();
        if (db != null) db.close();
        assertFalse(TransactionSynchronizationManager.isActualTransactionActive());
        assertFalse(TransactionSynchronizationManager.hasResource(source));
    }

    private int latest() {
        return latest(FORM);
    }

    private int save(String fingerprint) {
        return adapter.save(actor, form, 22, original, fingerprint, Map.of("faculty", "Nouvelle école"));
    }

    private static Definition definition(NativeRowForm table, String view) {
        return new Definition(new NativeRowAdapter(table.navigation()).family(), view, table.formClass, table.table,
                bindings(table), "a".repeat(64), table.id, "{}", Map.of(), null, table.pages());
    }

    private Demographic registerChart() {
        var person = new Demographic(22, "Ada", "Example");
        person.setYearOfBirth("1990");
        person.setMonthOfBirth("03");
        person.setDateOfBirth("01");
        var demographics = mock(DemographicManager.class);
        when(demographics.getDemographic(actor, 22)).thenReturn(person);
        spring.when(() -> SpringUtils.getBean(DemographicManager.class)).thenReturn(demographics);
        var provider = mock(Provider.class);
        when(provider.getFirstName()).thenReturn("Sam");
        when(provider.getLastName()).thenReturn("Practitioner");
        when(actor.getLoggedInProvider()).thenReturn(provider);
        return person;
    }

    @Test
    void newInvoiceUsesTheSameServerDayForPreviewAndSaveAfterMidnight() throws Exception {
        var invoice = NativeRowForm.INVOICE;
        installTable(db, invoice);
        var definition = definition(invoice, invoice.view());
        var chart = registerChart();
        var opened = adapter.open(actor, definition, 22, 0, definition.view());
        var day = NativeOpeningDate.from(opened.fingerprint()).orElseThrow();
        assertEquals(day.toString().replace('-', '/'), opened.values().columns().get("date_invoice"));

        var yesterday = day.minusDays(1);
        var raw = NativeRowPrefill.load(invoice, actor, 22, false, yesterday).values();
        var draft = new NativeRowSnapshot(invoice, 22, 0, 0, raw, Map.of());
        var version = draft.opening().fingerprint();
        var edits = Map.of("formCreated", "2099/12/31", "date_invoice", day.toString(), "amountBilled", "27.50");
        var report = adapter.preview(actor, definition, 22, 0, version, edits);
        try (var pdf = Loader.loadPDF(report)) {
            var text = new PDFTextStripper().getText(pdf);
            assertTrue(text.contains(yesterday.toString().replace('-', '/')));
            assertTrue(text.contains(day.toString().replace('-', '/')));
            assertTrue(text.contains("27.50"));
        }
        assertEquals(0, latest(invoice));
        chart.setLastName("Changed");
        assertThrows(ConcurrentModificationException.class, () -> adapter.preview(actor, definition, 22, 0, version, edits));
        assertThrows(ConcurrentModificationException.class, () -> transaction.execute(_ ->
                adapter.save(actor, definition, 22, 0, version, edits)));
        chart.setLastName("Example");
        assertEquals(0, latest(invoice));
        int saved = transaction.execute(_ -> adapter.save(actor, definition, 22, 0, version, edits));
        var stored = read(invoice, saved);
        assertEquals(yesterday.toString(), stored.get("formCreated"));
        assertEquals(yesterday.toString(), stored.get("date_signature"));
        assertEquals(day.toString(), stored.get("date_invoice"));
        assertEquals("27.50", stored.get("amountBilled"));
        assertThrows(ConcurrentModificationException.class, () -> transaction.execute(_ ->
                adapter.save(actor, definition, 22, 0, version, edits)));
        assertEquals(saved, latest(invoice));
    }

    @Test
    void labOrderKeepsBothOpeningDatesEvenWhenTheLegacyServiceSuppliesANewerDay() throws Exception {
        var lab = NativeRowForm.LAB_2007;
        installTable(db, lab);
        var order = definition(lab, lab.view());
        registerChart();
        var clinics = mock(ClinicDAO.class);
        when(clinics.getClinic()).thenReturn(new Clinic());
        spring.when(() -> SpringUtils.getBean(ClinicDAO.class)).thenReturn(clinics);
        var today = LocalDate.now();
        var yesterday = today.minusDays(1);
        try (var handlers = mockConstruction(FrmLabReq07Record.class, (handler, _) -> {
            var defaults = new Properties();
            defaults.setProperty("demographic_no", "22");
            defaults.setProperty("formCreated", today.toString().replace('-', '/'));
            when(handler.getFormRecord(actor, 22, 0)).thenReturn(defaults);
            when(handler.getFormCustRecord(actor, defaults, "323")).thenReturn(defaults);
        })) {
            var raw = NativeOrderWorkflow.fresh(lab, actor, 22, yesterday).values();
            var opening = new NativeRowSnapshot(lab, 22, 0, 0, raw, NativeOrderWorkflow.details(lab, raw)).opening();
            var version = opening.fingerprint();
            assertEquals(yesterday, NativeOpeningDate.from(version).orElseThrow());
            var forgedDay = today + version.substring(version.indexOf(':'));
            var edits = Map.of("b_hba1c", "on");
            assertThrows(ConcurrentModificationException.class, () -> transaction.execute(_ ->
                    adapter.save(actor, order, 22, 0, forgedDay, edits)));
            assertEquals(0, latest(lab));
            int id = transaction.execute(_ -> adapter.save(actor, order, 22, 0, version, edits));
            var stored = read(lab, id);
            assertEquals(yesterday.toString(), stored.get("formCreated"));
            assertEquals(yesterday.toString(), stored.get("b_dateSigned"));
            assertEquals("1", stored.get("b_hba1c"));
            assertEquals(3, handlers.constructed().size());
        }
    }

    @Test
    void firstAssessmentAfterMidnightKeepsTheDateOfferedOnTheSavedReferral() throws Exception {
        var mental = NativeRowForm.MENTAL_HEALTH;
        installTable(db, mental);
        var assessment = NativeRowAdapter.paged();
        var page = definition(mental, mental.pages().get(1));
        var chart = registerChart();
        var day = LocalDate.now().minusDays(1);
        var referral = NativeRowPrefill.fresh(mental, chart, null, day.minusDays(3));
        referral.put("c_lastVisited", "referral");
        referral.put("r_refComments", "Original referral");
        int id = transaction.execute(_ -> NativeRowTransaction.authorized(actor, 22, true, (connection, _) ->
                new NativeRowStore(connection, mental).append(22, 0, referral)));
        var raw = read(mental, id);
        var details = NativeMentalHealth.details(2, null, raw, id, id, day);
        var opened = new NativeRowSnapshot(mental, 22, id, id, raw, details, false, false, Map.of(), 2).opening();
        var offered = day.toString().replace('-', '/');
        assertEquals(Map.of("a_formDate", offered), opened.context().get("initialAnswers"));
        assertEquals(day, NativeOpeningDate.from(opened.fingerprint()).orElseThrow());
        try (var privileges = mockStatic(OscarRoleObjectPrivilege.class)) {
            privileges.when(() -> OscarRoleObjectPrivilege.getPrivilegeRows("_formMentalHealth")).thenReturn(List.of());
            privileges.when(() -> OscarRoleObjectPrivilege.resolveActiveRoleNames(access, actor))
                    .thenReturn(List.of("doctor"));
            int saved = transaction.execute(_ -> assessment.save(actor, page, 22, id, opened.fingerprint(),
                    Map.of("a_formDate", offered, "a_tp2", "9")));
            assertEquals(raw, read(mental, id));
            var stored = read(mental, saved);
            assertEquals(day.toString(), stored.get("a_formDate"));
            assertEquals("9", stored.get("a_tp2"));
            assertEquals("Original referral", stored.get("r_refComments"));
            assertEquals(raw.get("formCreated"), stored.get("formCreated"));
            var reopened = assessment.open(actor, page, 22, saved, page.view());
            assertFalse(reopened.context().containsKey("initialAnswers"));
            assertTrue(NativeOpeningDate.from(reopened.fingerprint()).isEmpty());
        }
    }

    private int latest(NativeRowForm table) {
        return NativeRowTransaction.authorized(actor, 22, false,
                (connection, _) -> new NativeRowStore(connection, table).latest(22, false));
    }

    private Map<String, String> read(NativeRowForm table, int id) {
        return NativeRowTransaction.authorized(actor, 22, false,
                (connection, _) -> new NativeRowStore(connection, table).read(22, id, false));
    }

    @Test
    void chartRevisionCommitsWithItsCallerAndRejectsStaleResubmission() throws Exception {
        var opening = adapter.open(actor, form, 22, original, form.view());
        var saved = transaction.execute(_ -> save(opening.fingerprint()));
        assertNotNull(saved);
        assertTrue(saved > original);
        assertEquals(saved.intValue(), latest());
        NativeRowTransaction.authorized(actor, 22, false, (connection, _) -> {
            var store = new NativeRowStore(connection, FORM);
            assertEquals("Nouvelle école", store.read(22, saved, false).get("faculty"));
            assertEquals("323", store.read(22, saved, false).get("provider_no"));
            assertEquals("café", store.read(22, original, false).get("faculty"));
            return true;
        });
        assertThrows(ConcurrentModificationException.class,
                () -> transaction.execute(_ -> save(opening.fingerprint())));
        assertEquals(saved.intValue(), latest());
    }

    @Test
    void aLaterLedgerFailureRollsBackTheWholeSave() throws Exception {
        var opening = adapter.open(actor, form, 22, original, form.view());
        var error = assertThrows(IllegalStateException.class, () -> transaction.execute(_ -> {
            int saved = save(opening.fingerprint());
            assertTrue(saved > original);
            assertEquals(saved, latest());
            throw new IllegalStateException("No ledger receipt");
        }));
        assertEquals("No ledger receipt", error.getMessage());
        assertEquals(original, latest());
        assertEquals(opening.fingerprint(), adapter.open(actor, form, 22, original, form.view()).fingerprint());
    }

    @Test
    void translateDriverErrorWithoutReturningClinicalValues() {
        var error = assertThrows(IllegalStateException.class, () -> transaction.execute(_ ->
                NativeRowTransaction.authorized(actor, 22, true, (connection, security) -> {
                    assertSame(access, security);
                    assertFalse(connection.getAutoCommit());
                    new NativeRowStore(connection, FORM).append(22, original, imported(FORM));
                    throw new SQLException("Synthetic chart content", "23000");
                })));
        assertEquals("Native form storage failed (23000)", error.getMessage());
        assertNull(error.getCause());
        assertEquals(original, latest());
    }

    @Test
    void writesRequireAnExistingWritableTransactionAndBothChartPermissions() throws Exception {
        var opening = adapter.open(actor, form, 22, original, form.view());
        verify(access, never()).hasPrivilege(actor, "_form", "w", "22");
        var fingerprint = opening.fingerprint();
        assertThrows(IllegalStateException.class, () -> save(fingerprint));
        transaction.setReadOnly(true);
        assertThrows(IllegalStateException.class, () -> transaction.execute(_ -> save(fingerprint)));
        transaction.setReadOnly(false);
        when(access.hasPrivilege(actor, "_form", "w", "22")).thenReturn(false);
        assertThrows(SecurityException.class, () -> transaction.execute(_ -> save(fingerprint)));
        assertEquals(original, latest());
        when(access.isAllowedAccessToPatientRecord(actor, 22)).thenReturn(false);
        var view = form.view();
        assertThrows(SecurityException.class, () -> adapter.open(actor, form, 22, original, view));
        when(access.isAllowedAccessToPatientRecord(actor, 22)).thenReturn(true);
        when(access.hasPrivilege(actor, "_demographic", "r", "22")).thenReturn(false);
        assertThrows(SecurityException.class, () -> adapter.open(actor, form, 22, original, view));
    }
}
