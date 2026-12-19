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

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@Tag("integration")
@Tag("form")
class NativeInrLabsIntegrationTest {
    private final LoggedInInfo actor = mock(LoggedInInfo.class);
    private final SecurityInfoManager access = mock(SecurityInfoManager.class);
    private final Map<String, String> row = new HashMap<>();
    private Connection db;

    @BeforeEach
    void install() throws SQLException {
        db = NativeRowStorageIntegrationTest.database();
        try (var query = db.createStatement()) {
            query.execute("CREATE TABLE patientLabRouting (demographic_no INT, lab_no INT, lab_type CHAR(3))");
            query.execute("CREATE TABLE hl7_pid (pid_id INT PRIMARY KEY, message_id INT)");
            query.execute("CREATE TABLE hl7_obr (obr_id INT PRIMARY KEY, pid_id INT)");
            query.execute("CREATE TABLE hl7_obx (obx_id INT PRIMARY KEY, obr_id INT, observation_identifier VARCHAR,"
                    + " observation_date_time DATETIME, observation_results VARCHAR, observation_result_status CHAR(1))");
            query.execute("INSERT INTO patientLabRouting VALUES(22,1,'BCP'),(22,1,'BCP'),(23,2,'BCP'),(22,3,'HL7')");
            query.execute("INSERT INTO hl7_pid VALUES(11,1),(12,2),(13,3)");
            query.execute("INSERT INTO hl7_obr VALUES(101,11),(102,11),(201,12),(301,13)");
        }
        db.setAutoCommit(false);
        when(access.hasPrivilege(actor, "_form", "w", "22")).thenReturn(true);
        when(access.hasPrivilege(actor, "_lab", "r", null)).thenReturn(true);
        when(access.hasPrivilege(actor, "_lab", "r", "22")).thenReturn(true);
        when(access.isAllowedAccessToPatientRecord(actor, 22)).thenReturn(true);
    }

    @AfterEach void close() throws SQLException {
        if (db != null) db.close();
    }

    private NativeInrLabs load() throws SQLException {
        return NativeInrLabs.load(db, access, actor, 22, 7, 7, row);
    }

    private void observation(int id, int order, String test, String when, String result, String status) throws SQLException {
        try (var insert = db.prepareStatement("INSERT INTO hl7_obx VALUES(?,?,?,?,?,?)")) {
            insert.setInt(1, id);
            insert.setInt(2, order);
            insert.setString(3, test);
            insert.setString(4, when);
            insert.setString(5, result);
            insert.setString(6, status);
            assertEquals(1, insert.executeUpdate());
        }
    }

    @Test
    void includesLaterFinalInrFromEveryOrderOnlyForTheSelectedPatientAndSource() throws SQLException {
        row.put("date2", "2024-02-27");
        row.put("date12", "2024-02-25");
        observation(1, 101, "INR", "2024-02-26 09:00:00", "4.5", "F");
        observation(2, 101, "INR", "2024-02-26 11:00:00", "3.5", "F");
        observation(3, 101, "INR", "2024-02-28 14:00:00", "4.2", "P");
        observation(4, 201, "INR", "2024-02-28 15:00:00", "2.7", "F");
        observation(5, 301, "INR", "2024-02-28 15:00:00", "2.8", "F");
        observation(6, 101, "PT", "2024-02-28 15:00:00", "13", "F");
        observation(7, 102, "6301-6^INR^LN", "2024-02-29 16:00:00", "2.1", "F");
        observation(8, 102, "6301-6^INR", "2024-02-29 16:00:00", "2.1", "F");
        var findings = load();
        assertEquals(List.of(new NativeInrLabs.Suggestion(1, "29/02/2024", "2.1", 7)), findings.suggestions());
        assertEquals("", findings.warning());
        assertFalse(row.containsKey("date1"));
        assertEquals(NativeInrLabs.NONE, NativeInrLabs.load(db, access, actor, 22, 0, 7, row));
        assertEquals(NativeInrLabs.NONE, NativeInrLabs.load(db, access, actor, 22, 6, 7, row));
    }

    @ParameterizedTest
    @ValueSource(strings = {"wason", "changeto", "repeat", "inr", "bill", "notified"})
    void neverReplacesAnyPartOfAnOccupiedRow(String key) throws SQLException {
        row.put(key + 1, "notified".equals(key) ? "2" : "kept");
        observation(10, 101, "INR", "2024-03-01 10:00:00", "2.5", "F");
        assertEquals(2, load().suggestions().getFirst().row());
        for (int i = 2; i <= 20; i++) row.put("wason" + i, "preserved");
        var full = load();
        assertTrue(full.suggestions().isEmpty());
        assertTrue(full.warning().contains("No empty rows"));
    }

    @Test
    void suppressesAmbiguousResultsAndShowsMissingOrMalformedDataWithoutBlockingTheSheet() throws SQLException {
        observation(1, 101, "INR", "2024-02-22 10:00:00", "2.3", "F");
        observation(2, 101, "INR", "2024-02-22 14:00:00", "2.6", "F");
        observation(3, 101, "INR", "2024-02-24 08:00:00", "1234567", "F");
        observation(4, 101, "INR", null, "2.6", "F");
        observation(5, 101, "INR", "2024-02-25 10:00:00", null, "F");
        var findings = load();
        assertTrue(findings.suggestions().isEmpty());
        assertTrue(findings.warning().contains("Multiple"));
        assertTrue(findings.warning().contains("needs review"));
        row.put("date1", "0000-00-00");
        assertTrue(load().warning().contains("saved INR dates"));
    }

    @Test
    void aDifferentResultOnAnAlreadyRecordedDayRequiresReviewAndDoesNotReplaceTheSavedValue() throws SQLException {
        row.put("date4", "2024-01-05");
        row.put("inr4", "2.2");
        observation(7, 101, "INR", "2024-01-05 08:00:00", "2.4", "F");
        assertTrue(load().suggestions().isEmpty());
        assertTrue(load().warning().contains("differs"));
        assertEquals("2.2", row.get("inr4"));
    }

    @Test
    void missingLaboratoryAccessAndAmbiguousPatientRoutingOfferNoData() throws SQLException {
        observation(7, 101, "INR", "2024-01-05 08:00:00", "2.4", "F");
        when(access.hasPrivilege(actor, "_lab", "r", "22")).thenReturn(false);
        var denied = load();
        assertTrue(denied.suggestions().isEmpty());
        assertTrue(denied.warning().contains("unavailable"));
        when(access.hasPrivilege(actor, "_lab", "r", "22")).thenReturn(true);
        try (var query = db.createStatement()) {
            query.execute("INSERT INTO patientLabRouting VALUES(23,1,'BCP')");
            assertEquals(denied, load());
            query.execute("DELETE FROM patientLabRouting WHERE demographic_no=23 AND lab_no=1");
            query.execute("INSERT INTO hl7_pid VALUES(14,1)");
            assertEquals(denied, load());
        }
    }

    @Test
    void changedObservationInvalidatesAnOpenDraftWithoutSendingLaboratoryIds() throws SQLException {
        observation(71, 101, "INR", "2024-01-05 08:00:00", "2.4", "F");
        var form = NativeRowForm.BC_INR;
        var before = NativeRowStorageIntegrationTest.imported(form);
        before.put(form.primary, "7");
        var snapshot = new NativeRowSnapshot(form, 22, 7, 7, before, Map.of(), false, false, Map.of(), 1, load());
        var projected = snapshot.opening().context().get("labSuggestions");
        assertEquals(List.of(Map.of("row", 1, "date", "05/01/2024", "value", "2.4")), projected);
        try (var query = db.createStatement()) {
            query.execute("UPDATE hl7_obx SET observation_results='3.1' WHERE obx_id=71");
        }
        var changed = new NativeRowSnapshot(form, 22, 7, 7, before, Map.of(), false, false, Map.of(), 1, load());
        assertNotEquals(snapshot.fingerprint(), changed.fingerprint());
    }

    @Test
    void siteGuidanceUsesOnlyAnApprovedHttpsDocument() throws IOException {
        String site = "https://clinic.example/guidance/anticoagulation.pdf";
        assertEquals(Map.of("overanticoag", site), NativeReferenceLinks.resolve(NativeRowForm.BC_INR, site));
        assertTrue(NativeReferenceLinks.resolve(NativeRowForm.BC_INR, "http://clinic.example/guidance.pdf").isEmpty());
        var wrong = new ObjectMapper().readTree("{\"labRows\":[{\"date\":\"date1\",\"value\":\"inr2\"}]}");
        assertThrows(IOException.class, () -> NativeInrLabs.verify(wrong, NativeRowForm.BC_INR));
    }
}
