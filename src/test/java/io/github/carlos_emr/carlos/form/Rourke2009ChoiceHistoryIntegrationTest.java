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
package io.github.carlos_emr.carlos.form;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.form.structured.service.RehabSubmission;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Properties;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/** Exercise the legacy writer with updatable result sets. Only the Spring lookups and configuration are mocked. */
@DisplayName("Rourke 2009 full-post history")
@Tag("integration")
@Tag("form")
class Rourke2009ChoiceHistoryIntegrationTest {
    private static final String CLEARED = "__clearedChoices";
    private static final String OK = "p1_breastFeeding1wOk";
    private static final String NO = "p1_breastFeeding1wNo";
    private static final String HINT = "p1_formulaFeeding1wNotDiscussed";
    private static final String HIDDEN = "p2_liquids6mNo";
    private static final String UNKNOWN = "p1_formulaFeeding1wNo";
    private static final String CEREAL = "p3_cereal9mOk";
    private static final String MILK = "p3_introCowMilk9mOk";
    private static final String MILK_CONCERNS = "p3_introCowMilk9mOkConcerns";
    private static final String ID = "ID";
    private static final String FORM_ID = "formId";
    private static final String PATIENT = "demographic_no";
    private static final String SELECT = """
            SELECT ID, demographic_no, c_birthRemarks,
                CAST(p1_breastFeeding1wOk AS INTEGER) AS p1_breastFeeding1wOk,
                CAST(p1_breastFeeding1wNo AS INTEGER) AS p1_breastFeeding1wNo,
                CAST(p1_breastFeeding1wNotDiscussed AS INTEGER) AS p1_breastFeeding1wNotDiscussed,
                CAST(p1_formulaFeeding1wNotDiscussed AS INTEGER) AS p1_formulaFeeding1wNotDiscussed,
                CAST(p2_liquids6mNo AS INTEGER) AS p2_liquids6mNo,
                CAST(p1_formulaFeeding1wNo AS INTEGER) AS p1_formulaFeeding1wNo,
                CAST(importedFlag AS INTEGER) AS importedFlag,
                CAST(p3_cereal9mOk AS INTEGER) AS p3_cereal9mOk,
                CAST(p3_introCowMilk9mOk AS INTEGER) AS p3_introCowMilk9mOk,
                CAST(p3_introCowMilk9mOkConcerns AS INTEGER) AS p3_introCowMilk9mOkConcerns
            FROM formRourke2009 WHERE ID = ?
            """;
    private static final String COUNT = "SELECT COUNT(*) FROM formRourke2009";
    private static final String SOURCE = "42";
    private static final String CHECKED = "on";

    private Connection keeper;
    private JdbcTemplate jdbc;
    private MockedStatic<SpringUtils> spring;
    private MockedStatic<CarlosProperties> properties;

    @BeforeEach
    void setUp() throws SQLException {
        var source = new DriverManagerDataSource("jdbc:h2:mem:r09_" + UUID.randomUUID()
                + ";MODE=MySQL;DATABASE_TO_UPPER=false", "sa", "");
        keeper = source.getConnection();
        jdbc = new JdbcTemplate(source);
        jdbc.execute("""
                CREATE TABLE formRourke2009 (
                    ID INT AUTO_INCREMENT PRIMARY KEY, demographic_no INT, c_birthRemarks VARCHAR(80),
                    p1_breastFeeding1wOk TINYINT, p1_breastFeeding1wNo TINYINT, p1_breastFeeding1wNotDiscussed TINYINT,
                    p1_formulaFeeding1wNotDiscussed TINYINT, p2_liquids6mNo TINYINT, p1_formulaFeeding1wNo TINYINT,
                    importedFlag TINYINT, p3_cereal9mOk TINYINT, p3_cereal9mOkConcerns TINYINT,
                    p3_introCowMilk9mOk TINYINT, p3_introCowMilk9mOkConcerns TINYINT)
                """);
        jdbc.execute("""
                INSERT INTO formRourke2009 VALUES
                    (41,7,'previous',0,0,0,0,0,0,0,0,0,0,0), (42,7,'original',1,0,NULL,0,1,7,NULL,1,0,0,1),
                    (43,8,'other',1,1,1,1,1,1,1,1,1,1,1)
                """);
        spring = mockStatic(SpringUtils.class);
        spring.when(() -> SpringUtils.getBean(DataSource.class)).thenReturn(source);
        var manager = mock(DemographicManager.class);
        var dao = mock(DemographicExtDao.class);
        spring.when(() -> SpringUtils.getBean(DemographicManager.class)).thenReturn(manager);
        spring.when(() -> SpringUtils.getBean(DemographicExtDao.class)).thenReturn(dao);
        var config = mock(CarlosProperties.class);
        when(config.getProperty("db_type", "")).thenReturn("mysql");
        when(config.getProperty("save_as_xml", "false")).thenReturn("false");
        properties = mockStatic(CarlosProperties.class);
        properties.when(CarlosProperties::getInstance).thenReturn(config);
    }

    @AfterEach
    void tearDown() throws SQLException {
        properties.close();
        spring.close();
        keeper.close();
    }

    private static Properties submitted() {
        var post = new Properties();
        post.setProperty(PATIENT, "7");
        post.setProperty(FORM_ID, SOURCE);
        post.setProperty(ID, SOURCE);
        post.setProperty("c_birthRemarks", "updated");
        post.setProperty(CLEARED, "");
        post.setProperty(CEREAL, CHECKED);
        post.setProperty(MILK_CONCERNS, CHECKED);
        return post;
    }

    private void assertAppend(Properties post, int selected, int alternative, int hint) throws SQLException {
        var original = jdbc.queryForMap(SELECT, 42);
        new FrmRourke2009Record().saveFormRecord(post);
        // H2 stores the legacy explicit ID=0 instead of allocating MySQL's next sequence value.
        assertThat(jdbc.queryForMap(SELECT, 0))
                .containsEntry(PATIENT, 7).containsEntry("c_birthRemarks", "updated")
                .containsEntry(OK, selected).containsEntry(NO, alternative)
                .containsEntry("p1_breastFeeding1wNotDiscussed", null)
                .containsEntry(HINT, hint).containsEntry(HIDDEN, 1)
                .containsEntry(UNKNOWN, 7).containsEntry("importedFlag", null)
                .containsEntry(CEREAL, 1).containsEntry(MILK, 0).containsEntry(MILK_CONCERNS, 1);
        assertThat(jdbc.queryForMap(SELECT, 42)).isEqualTo(original);
        assertThat(jdbc.queryForObject(COUNT, Integer.class)).isEqualTo(4);
    }

    @Test
    void shouldKeepRawCodesAndUnrenderedFields_whenOnlyNotesChange() throws SQLException {
        // Given an appointment number unrelated to the revision and a blank group displayed as a hint
        var post = submitted();
        post.setProperty("appointmentNo", "43");
        post.setProperty(OK, CHECKED);

        // When the note is saved, then the authorized form row alone supplies the physical flags
        assertAppend(post, 1, 0, 0);
    }

    @Test
    void shouldRetainCheckedFlag_whenMarkedPostOmitsControlWithoutClear() throws SQLException {
        // Given an omitted control with an empty list of changes
        var post = submitted();

        // When the post is saved, then the missing control is preserved
        assertAppend(post, 1, 0, 0);
    }

    @Test
    void shouldApplyClearAndConfirmedHint_whenClinicianChangesAnswers() throws SQLException {
        // Given an explicit clear and a deliberate Not Discussed selection
        var post = submitted();
        post.setProperty(CLEARED, OK);
        post.setProperty(HINT, CHECKED);

        // When the post is saved, then the two changes are recorded
        assertAppend(post, 0, 0, 1);
    }

    @Test
    void shouldReplaceSelectedAnswer_whenAnotherControlIsChosen() throws SQLException {
        // Given a replacement in a full post
        var post = submitted();
        post.setProperty(CLEARED, OK);
        post.setProperty(NO, CHECKED);

        // When the post is saved, then the opening answer is cleared
        assertAppend(post, 0, 1, 0);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "42"})
    void shouldAcceptUnambiguousLegacyChanges_whenAlreadyOpenPageHasNoMarker(String selected) throws SQLException {
        // Given an older page that supplies the original row ID
        var post = submitted();
        post.remove(CLEARED);
        post.setProperty(FORM_ID, selected);
        post.setProperty(NO, "checked='checked'");

        // When the post is saved, then the rendered clear and replacement both apply
        assertAppend(post, 0, 1, 0);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1"})
    void shouldKeepFirstSaveDefaults_whenOpeningANewFormOnAChartWithHistory(String source) throws SQLException {
        // Given a new form with the JSP's default ID and two checked hints
        var post = submitted();
        post.setProperty(FORM_ID, source);
        post.setProperty(ID, "0");
        post.remove(CEREAL);
        post.remove(MILK_CONCERNS);
        post.setProperty("p1_breastFeeding1wNotDiscussed", CHECKED);
        post.setProperty(HINT, CHECKED);

        // When a genuine first revision is saved
        new FrmRourke2009Record().saveFormRecord(post);

        // Then there is no inheritance from an earlier visit
        assertThat(jdbc.queryForMap(SELECT, 0)).containsEntry(OK, 0)
                .containsEntry(HIDDEN, 0).containsEntry(HINT, 1)
                .containsEntry("p1_breastFeeding1wNotDiscussed", 1);
    }

    @ParameterizedTest
    @CsvSource({"8,42,42", "7,41,41", "7,43,43", "7,42,41", "7,0,42", "7,-1,42", "7,42,0",
            "0,0,0", "-1,42,42", "7,2147483648,2147483648", "7,9x,42", "7,,", "7,-2,0"})
    void shouldRejectWithoutAppend_whenChartOrRevisionIsAmbiguous(String patient, String selected, String id) {
        // Given an inconsistent identity or a superseded row
        var post = submitted();
        post.setProperty(PATIENT, patient);
        if (selected == null) post.remove(FORM_ID);
        else post.setProperty(FORM_ID, selected);
        if (id == null) post.remove(ID);
        else post.setProperty(ID, id);

        // When the writer checks its source, then it refuses before inserting
        assertRejected(post);
    }

    @ParameterizedTest
    @CsvSource({"p2_liquids6mNo,on,''", "p1_formulaFeeding1wNo,on,''", "p1_formulaFeeding1wNotDiscussed,on,",
            "p1_breastFeeding1wOk,on,p1_breastFeeding1wOk", "p1_breastFeeding1wOk,other,''",
            "p1_breastFeeding1wOk,on,p1_breastFeeding1wNo", "p1_breastFeeding1wOk,on,missing",
            "p1_breastFeeding1wOk,on,p2_liquids6mNo", "p1_breastFeeding1wOkConcerns,on,''"})
    void shouldRejectWithoutAppend_whenChoiceIntentIsAmbiguous(String key, String value, String cleared) {
        // Given an ambiguous pre-upgrade hint, contradictory clear, or unsupported physical field
        var post = submitted();
        if (cleared == null) post.remove(CLEARED);
        else post.setProperty(CLEARED, cleared);
        post.setProperty(key, value);

        // When the writer checks the full post, then it refuses before inserting
        assertRejected(post);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldRefuseUnreviewedCerealProjection_whenAnOlderWindowWouldAlterMilkAnswers(boolean duplicated) {
        // Given a pre-upgrade screen showing cereal in place of milk
        var post = submitted();
        post.remove(CLEARED);
        if (duplicated) post.setProperty(MILK, CHECKED);
        else post.remove(MILK_CONCERNS);

        // When the legacy screen submits, then neither copied nor hidden choices are silently recorded
        assertRejected(post);
    }

    @Test
    void shouldAcceptDeliberateSelection_whenMarkerlessChangeDiffersFromOldDisplay() throws SQLException {
        // Given a pre-upgrade screen showing neither concern, and an intentional new selection
        jdbc.update("UPDATE formRourke2009 SET p3_introCowMilk9mOkConcerns = 0 WHERE ID = 42");
        var post = submitted();
        post.remove(CLEARED);
        post.setProperty(OK, CHECKED);

        // When the legacy screen submits, then the confirmed change survives
        assertAppend(post, 1, 0, 0);
    }

    private void assertRejected(Properties post) {
        var form = new FrmRourke2009Record();
        assertThatThrownBy(() -> form.saveFormRecord(post)).isInstanceOf(RehabSubmission.Stale.class);
        assertThat(jdbc.queryForObject(COUNT, Integer.class)).isEqualTo(3);
    }
}
