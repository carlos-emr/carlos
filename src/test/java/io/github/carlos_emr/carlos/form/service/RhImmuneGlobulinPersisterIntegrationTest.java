/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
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
package io.github.carlos_emr.carlos.form.service;

import io.github.carlos_emr.carlos.app.mvc.form.Forms;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.WorkFlowDao;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.WorkFlow;
import io.github.carlos_emr.carlos.form.FrmRhImmuneGlobulinRecord;
import io.github.carlos_emr.carlos.form.pageUtil.RhImmuneGlobulinForm;
import io.github.carlos_emr.carlos.form.pageUtil.RhWorkflowForm;
import io.github.carlos_emr.carlos.form.service.RhImmuneGlobulinPersister.SavedForm;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedConstruction;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.when;

/** Saves of the RH form and of the workflow of a pregnancy of FAKE patients in the database. */
@Tag("integration")
@Tag("form")
@Transactional
class RhImmuneGlobulinPersisterIntegrationTest extends CarlosTestBase {

    private static final String PATIENT = "770001";
    private static final String OTHER_PATIENT = "770002";
    private static final String PROVIDER = "999998";
    private static final String DUE = "2027-01-01";

    @Autowired
    private RhImmuneGlobulinPersister persister;
    @Autowired
    private WorkFlowDao workflows;
    @Autowired
    private MeasurementDao measurements;
    @Autowired
    private PlatformTransactionManager transactions;

    /** What reached the table of the form, which this database does not have. */
    private final List<Properties> stored = new ArrayList<>();
    private SQLException failure;
    private MockedConstruction<FrmRhImmuneGlobulinRecord> table;

    @BeforeEach
    void open() {
        table = mockConstruction(FrmRhImmuneGlobulinRecord.class, (form, context) ->
                when(form.saveFormRecord(any())).thenAnswer(call -> {
                    if (failure != null) {
                        throw failure;
                    }
                    stored.add(call.getArgument(0));
                    return 31 + stored.size();
                }));
    }

    @AfterEach
    void close() {
        table.close();
    }

    private WorkFlow pregnancy(String patient, String state) {
        WorkFlow pregnancy = new WorkFlow();
        pregnancy.setWorkflowType("RH");
        pregnancy.setProviderNo("999997");
        pregnancy.setDemographicNo(patient);
        pregnancy.setCurrentState(state);
        pregnancy.setCompletionDate(java.sql.Date.valueOf("2026-12-01"));
        pregnancy.setCreateDateTime(new Date());
        workflows.persist(pregnancy);
        return pregnancy;
    }

    private static RhImmuneGlobulinForm form(Map<String, String> fields) {
        return Forms.of(RhImmuneGlobulinForm.class, fields);
    }

    private List<WorkFlow> pregnanciesOf(String patient) {
        return workflows.findByWorkflowType("RH").stream()
                .filter(pregnancy -> patient.equals(pregnancy.getDemographicNo())).toList();
    }

    private static LocalDate day(Date date) {
        return new java.sql.Date(date.getTime()).toLocalDate();
    }

    @Test
    void shouldStoreTheFormOfThePregnancy_thatItNames() throws SQLException {
        WorkFlow first = pregnancy(PATIENT, "1");
        WorkFlow second = pregnancy(PATIENT, "1");

        SavedForm saved = persister.saveForm(PROVIDER, PATIENT, form(Map.of("demographic_no", OTHER_PATIENT,
                "workflowId", second.getId().toString(), "state", "2", "edd", DUE, "comments", "FAKE comment")));

        assertThat(saved).isEqualTo(new SavedForm(32, "2"));
        assertThat(stored).containsExactly(properties(Map.of("demographic_no", PATIENT, "provider_no", PROVIDER,
                "workflowId", second.getId().toString(), "state", "2", "edd", DUE, "comments", "FAKE comment")));
        assertThat(second.getCurrentState()).isEqualTo("2");
        assertThat(day(second.getCompletionDate())).isEqualTo(LocalDate.parse(DUE));
        assertThat(first.getCurrentState()).isEqualTo("1");
        assertThat(day(first.getCompletionDate())).isEqualTo(LocalDate.parse("2026-12-01"));
    }

    private static Properties properties(Map<String, String> columns) {
        Properties properties = new Properties();
        properties.putAll(columns);
        return properties;
    }

    @Test
    void shouldUseTheOpenPregnancyAndItsState_whenTheFormNamesNeither() throws SQLException {
        pregnancy(PATIENT, "C");
        WorkFlow open = pregnancy(PATIENT, "3");

        SavedForm saved = persister.saveForm(PROVIDER, PATIENT, form(Map.of("edd", DUE)));

        assertThat(saved.state()).isEqualTo("3");
        assertThat(stored.getFirst()).containsEntry("workflowId", open.getId().toString()).containsEntry("state", "3");
        assertThat(pregnanciesOf(PATIENT)).hasSize(2);
    }

    @Test
    void shouldStartAPregnancy_whenNoneIsOpen() throws SQLException {
        pregnancy(PATIENT, "C");
        pregnancy(OTHER_PATIENT, "2");

        SavedForm saved = persister.saveForm(PROVIDER, PATIENT, form(Map.of("edd", DUE, "state", "4")));

        assertThat(saved.state()).isEqualTo("1");
        WorkFlow started = pregnanciesOf(PATIENT).getLast();
        assertThat(started.getProviderNo()).isEqualTo(PROVIDER);
        assertThat(started.getCurrentState()).isEqualTo("1");
        assertThat(day(started.getCompletionDate())).isEqualTo(LocalDate.parse(DUE));
        assertThat(day(started.getCreateDateTime())).isEqualTo(LocalDate.now());
        assertThat(stored.getFirst()).containsEntry("workflowId", started.getId().toString()).containsEntry("state", "1");
    }

    @Test
    void shouldRefuseAPregnancy_thatIsClosedOrNotOfThePatient() {
        WorkFlow closed = pregnancy(PATIENT, "C");
        WorkFlow other = pregnancy(OTHER_PATIENT, "2");
        pregnancy(PATIENT, "1");

        for (String named : List.of(closed.getId().toString(), other.getId().toString(), "", "x")) {
            assertThatThrownBy(() -> persister.saveForm(PROVIDER, PATIENT, form(Map.of("workflowId", named, "state", "3"))))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> persister.saveWorkflow(PROVIDER, PATIENT,
                    new RhWorkflowForm(PATIENT, named, "3", null, "AB", null))).isInstanceOf(IllegalArgumentException.class);
        }

        assertThat(closed.getCurrentState()).isEqualTo("C");
        assertThat(other.getCurrentState()).isEqualTo("2");
        assertThat(stored).isEmpty();
        assertThat(readings()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "6", "c", "12"})
    void shouldRefuseAState_thatNoPregnancyHas(String state) {
        WorkFlow open = pregnancy(PATIENT, "1");
        String named = open.getId().toString();

        assertThatThrownBy(() -> persister.saveForm(PROVIDER, PATIENT, form(Map.of("workflowId", named, "state", state))))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> persister.saveWorkflow(PROVIDER, PATIENT,
                new RhWorkflowForm(PATIENT, named, state, null, null, null))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> persister.saveWorkflow(PROVIDER, PATIENT,
                new RhWorkflowForm(PATIENT, named, null, null, null, null))).isInstanceOf(IllegalArgumentException.class);

        assertThat(open.getCurrentState()).isEqualTo("1");
        assertThat(stored).isEmpty();
    }

    private List<Measurement> readings() {
        return Stream.of("BLDT", "RHT")
                .flatMap(type -> measurements.findByDemographicNoAndType(Integer.valueOf(PATIENT), type).stream()).toList();
    }

    @Test
    void shouldAddTheBloodGroupToTheReadings_withTheWorkflow() {
        WorkFlow open = pregnancy(PATIENT, "1");

        persister.saveWorkflow(PROVIDER, PATIENT,
                new RhWorkflowForm(PATIENT, open.getId().toString(), "2", DUE, "AB", "NEG"));

        assertThat(open.getCurrentState()).isEqualTo("2");
        assertThat(day(open.getCompletionDate())).isEqualTo(LocalDate.parse("2026-12-01"));
        assertThat(readings()).extracting(Measurement::getDataField).containsExactly("AB", "NEG");
        assertThat(readings()).allSatisfy(reading -> {
            assertThat(reading.getProviderNo()).isEqualTo(PROVIDER);
            assertThat(reading.getMeasuringInstruction()).isEmpty();
            assertThat(reading.getComments()).isEmpty();
            assertThat(day(reading.getDateObserved())).isEqualTo(LocalDate.now());
        });
    }

    @Test
    void shouldStartAPregnancyBesideAnOpenOne_whenTheWorkflowIsNotNamed() {
        pregnancy(PATIENT, "2");

        persister.saveWorkflow(PROVIDER, PATIENT, new RhWorkflowForm(PATIENT, null, "3", DUE, null, null));

        assertThat(pregnanciesOf(PATIENT)).extracting(WorkFlow::getCurrentState).containsExactly("2", "1");
        assertThat(day(pregnanciesOf(PATIENT).getLast().getCompletionDate())).isEqualTo(LocalDate.parse(DUE));
        assertThat(readings()).isEmpty();
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void shouldLeaveThePregnancyAsItWas_whenTheFormCannotBeStored() {
        TransactionTemplate committed = new TransactionTemplate(transactions);
        failure = new SQLException("synthetic failure");
        try {
            WorkFlow open = committed.execute(status -> pregnancy(PATIENT, "2"));

            assertThatThrownBy(() -> persister.saveForm(PROVIDER, PATIENT, form(Map.of("state", "3", "edd", DUE))))
                    .isSameAs(failure);
            assertThatThrownBy(() -> persister.saveForm(PROVIDER, OTHER_PATIENT, form(Map.of("edd", DUE))))
                    .isSameAs(failure);

            committed.executeWithoutResult(status -> {
                WorkFlow now = workflows.findForUpdate(open.getId());
                assertThat(now.getCurrentState()).isEqualTo("2");
                assertThat(day(now.getCompletionDate())).isEqualTo(LocalDate.parse("2026-12-01"));
                assertThat(pregnanciesOf(OTHER_PATIENT)).isEmpty();
            });
        } finally {
            committed.executeWithoutResult(status -> {
                pregnanciesOf(PATIENT).forEach(workflows::remove);
                pregnanciesOf(OTHER_PATIENT).forEach(workflows::remove);
            });
        }
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void shouldStartNoPregnancy_whenItsReadingsCannotBeStored() {
        String tooLarge = "99999999999";
        TransactionTemplate committed = new TransactionTemplate(transactions);
        try {
            assertThatThrownBy(() -> persister.saveWorkflow(PROVIDER, tooLarge,
                    new RhWorkflowForm(tooLarge, null, null, DUE, "AB", "NEG"))).isInstanceOf(NumberFormatException.class);

            assertThat(pregnanciesOf(tooLarge)).isEmpty();
        } finally {
            committed.executeWithoutResult(status -> pregnanciesOf(tooLarge).forEach(workflows::remove));
        }
    }
}
