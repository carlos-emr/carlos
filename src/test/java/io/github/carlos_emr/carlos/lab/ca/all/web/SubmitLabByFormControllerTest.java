/**
 * Copyright (c) 2026. CARLOS EMR Project. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 * <p>
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the CARLOS EMR Project.
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.lab.ca.all.web;

import io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao;
import io.github.carlos_emr.carlos.commn.model.Lab;
import io.github.carlos_emr.carlos.commn.model.LabTest;
import io.github.carlos_emr.carlos.lab.ca.all.util.CMLLabHL7Generator;
import io.github.carlos_emr.carlos.lab.ca.all.util.Utilities;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.CarlosWebTestBase;
import io.github.carlos_emr.carlos.test.logging.LogCapture;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

/**
 * Unit tests for {@link SubmitLabByFormController}, focused on the null guard
 * for HL7 generation and protection of request-derived data in logs.
 *
 * @since 2026-04-03
 */
@Tag("unit")
@Tag("lab")
@DisplayName("SubmitLabByFormController")
class SubmitLabByFormControllerTest extends CarlosWebTestBase {

    private SubmitLabByFormController action;
    private MockedStatic<CMLLabHL7Generator> cmlGeneratorMock;

    @BeforeEach
    void setUp() throws Exception {
        replaceSpringUtilsBean(SecurityInfoManager.class, mockSecurityInfoManager);
        allowPrivilege("_lab", "w");
        mockRequest.setMethod("POST");

        action = new SubmitLabByFormController() {
            @Override
            public String getText(String key) {
                return java.util.ResourceBundle.getBundle("oscarResources", java.util.Locale.ENGLISH).getString(key);
            }
        };

        // Inject mocked SecurityInfoManager via reflection (field initialized at declaration time)
        java.lang.reflect.Field secField = SubmitLabByFormController.class.getDeclaredField("securityInfoManager");
        secField.setAccessible(true);
        secField.set(action, mockSecurityInfoManager);

        // Set up minimal valid request parameters for Lab construction
        addRequestParameter("labname", "CML");
        addRequestParameter("accession", "ACC001");
        addRequestParameter("lab_req_date", "2026-04-03 10:00");
        addRequestParameter("lastname", "Test");
        addRequestParameter("firstname", "Patient");
        addRequestParameter("hin", "1234567890");
        addRequestParameter("sex", "M");
        addRequestParameter("dob", "1990-01-01");
        addRequestParameter("phone", "555-0100");
        addRequestParameter("billingNo", "B001");
        addRequestParameter("pLastname", "Doc");
        addRequestParameter("pFirstname", "Test");
        addRequestParameter("cc", "");
        addRequestParameter("test_num", "1");
        addTestRow(1);
    }

    private void addTestRow(int id) {
        String prefix = "test_" + id + ".";
        addRequestParameter(prefix + "id", Integer.toString(id));
        addRequestParameter(prefix + "valDate", "2026-04-03 10:00");
        addRequestParameter(prefix + "lab_test_name", "Test " + id);
        addRequestParameter(prefix + "codeVal", "value " + id);
        addRequestParameter(prefix + "codeUnit", "unit " + id);
        addRequestParameter(prefix + "flag", id % 2 == 0 ? "A" : "N");
    }

    @AfterEach
    void tearDownStatic() {
        if (cmlGeneratorMock != null) {
            cmlGeneratorMock.close();
        }
    }

    @ParameterizedTest
    @CsvSource({"2,3", "1,3", "3,4"})
    void shouldFileExactlyTheSurvivingRowsInOrder(int first, int second) throws Exception {
        mockRequest.removeParameter("test_1.id");
        // Deliberately submit the higher id first, as fragments may load out of order.
        addTestRow(second);
        addTestRow(first);
        addRequestParameter("test_num", "2");
        cmlGeneratorMock = mockStatic(CMLLabHL7Generator.class);

        assertThat(action.saveManage()).isEqualTo("manage");
        ArgumentCaptor<Lab> submitted = ArgumentCaptor.forClass(Lab.class);
        cmlGeneratorMock.verify(() -> CMLLabHL7Generator.generate(submitted.capture()));
        assertThat(submitted.getValue().getTests())
                .extracting(LabTest::getName, LabTest::getCodeValue, LabTest::getCodeUnit, LabTest::getFlag)
                .containsExactly(tuple("Test " + first, "value " + first, "unit " + first, first % 2 == 0 ? "A" : "N"),
                        tuple("Test " + second, "value " + second, "unit " + second, second % 2 == 0 ? "A" : "N"));
    }

    @ParameterizedTest
    @CsvSource({"test_1.id,0,Add at least one test before submitting the lab.",
            "test_1.lab_test_name,1,A test row is invalid. Review the tests and try again."})
    void shouldShowValidationBeforeCreatingAnEmptyOrIncompleteLab(String missingField, String count, String message) throws Exception {
        mockRequest.removeParameter(missingField);
        addRequestParameter("test_num", count);
        cmlGeneratorMock = mockStatic(CMLLabHL7Generator.class);

        assertThat(action.saveManage()).isEqualTo("manage");
        assertThat(action.getActionErrors()).containsExactly(message);
        cmlGeneratorMock.verifyNoInteractions();
    }

    @Test
    @DisplayName("should return manage with action error when HL7 generation returns null")
    void shouldReturnManageWithActionError_whenHL7GenerationReturnsNull() throws Exception {
        // Given — CML generator returns null
        cmlGeneratorMock = mockStatic(CMLLabHL7Generator.class);
        cmlGeneratorMock.when(() -> CMLLabHL7Generator.generate(any())).thenReturn(null);

        // When
        String result = executeActionMethod(action, "saveManage");

        // Then — action returns "manage" (from the early return) with user-facing error
        assertThat(result).isEqualTo("manage");
        assertThat(action.getActionErrors()).isNotEmpty();
        assertThat(action.getActionErrors().iterator().next())
            .contains("Failed to generate lab result");
    }

    @ParameterizedTest
    @ValueSource(strings = {"   ", "\t", "\u00a0", "\ufeff"})
    void shouldKeepAllSubmittedRowsWhenOneNameIsWhitespace(String blank) throws Exception {
        addTestRow(4);
        mockRequest.setParameter("test_4.lab_test_name", blank);
        mockRequest.setParameter("test_num", "2");
        cmlGeneratorMock = mockStatic(CMLLabHL7Generator.class);
        assertThat(executeActionMethod(action, "saveManage")).isEqualTo("manage");
        assertThat(action.getActionErrors()).isNotEmpty();
        assertThat((int[]) mockRequest.getAttribute("submittedLabRows")).containsExactly(1, 4);
        assertThat(mockRequest.getAttribute("lastSubmittedLabRow")).isEqualTo(4);
        cmlGeneratorMock.verifyNoInteractions();
    }

    @Test
    void shouldRejectMutation_whenRequestUsesGet() throws Exception {
        mockRequest.setMethod("GET");
        cmlGeneratorMock = mockStatic(CMLLabHL7Generator.class);
        assertThat(executeActionMethod(action, "saveManage")).isEqualTo("none");
        assertThat(mockResponse.getStatus()).isEqualTo(405);
        assertThat(mockResponse.getHeader("Allow")).isEqualTo("POST");
        cmlGeneratorMock.verifyNoInteractions();
    }

    @Test
    @DisplayName("should not log any generated HL7 fields")
    void shouldNotLogHl7Fields_whenLabIsGenerated() throws Exception {
        // MSH can also contain sender-supplied fields, so neither segment is safe to log.
        String msh = "MSH|^~\\&|private-sender|CML|OSCAR|OSCAR|20260403100000||ORU^R01|BAR260403100000|P|2.3|||ER|AL";
        String pid = "PID||||1234567890|Test^Patient||19900101|M|||||555-0100||||||X1234567890";
        String hl7WithLf = msh + "\n" + pid + "\n";

        cmlGeneratorMock = mockStatic(CMLLabHL7Generator.class);
        cmlGeneratorMock.when(() -> CMLLabHL7Generator.generate(any())).thenReturn(hl7WithLf);

        try (LogCapture logs = LogCapture.forLogger(SubmitLabByFormController.class)) {
            // File-save infrastructure is not set up in this unit test; inspect the logs
            // emitted before that boundary regardless of its outcome.
            try {
                executeActionMethod(action, "saveManage");
            } catch (Exception expected) {
                // The request has already passed HL7 generation.
            }

            assertThat(logs.messages()).contains("HL7 generated for lab submission");
            assertThat(String.join("\n", logs.messages()))
                    // Every PHI-bearing value in the generated MSH/PID segments, plus the raw
                    // request values they were built from (DOB, accession, billing number).
                    .doesNotContain("private-sender", "BAR260403100000", "Test^Patient", "1234567890",
                            "19900101", "555-0100", "X1234567890", "1990-01-01", "ACC001", "B001");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {
            // A note line that is not a segment: the CML parser refuses the whole message.
            "OBX|1|ST|7941^Test 1^|GENERAL|value 1|unit 1||N|||F||||20260403100000\nNTE|1|L|NOTE: first\nsecond line\n",
            // The value is cut at a separator.
            "OBX|1|ST|7941^Test 1^|GENERAL|value^ 1|unit 1||N|||F||||20260403100000\n",
            // The abnormal flag is lost.
            "OBX|1|ST|7941^Test 1^|GENERAL|value 1|unit 1|||||F||||20260403100000\n",
            // The result is lost.
            ""})
    void shouldRefuseAndKeepTheForm_whenTheMessageCannotBeReadBack(String results) throws Exception {
        cmlGeneratorMock = mockStatic(CMLLabHL7Generator.class);
        cmlGeneratorMock.when(() -> CMLLabHL7Generator.generate(any())).thenReturn(
                "MSH|^~\\&|CML|CML|OSCAR|OSCAR|20260403100000||ORU^R01|BAR1|P|2.3|||ER|AL\n"
                        + "PID||||1234567890|Test^Patient||19900101|M|||||555-0100||||||X1234567890\n"
                        + "ORC|RE|ACC001|||F|||||||B001^Doc^Test|||20260403100000\n"
                        + "OBR|1|||UR^General Lab^L1^GENERAL LAB||20260403100000|20260403100000|||||||||B001^Doc^Test||||||||LAB|F\n"
                        + results);

        try (MockedStatic<Utilities> storage = mockStatic(Utilities.class)) {
            assertThat(executeActionMethod(action, "saveManage")).isEqualTo("manage");

            storage.verifyNoInteractions();
        }
        assertThat(action.getActionErrors()).containsExactly("The lab was not saved because CARLOS could not read "
                + "back every result. Review the results and notes, then submit again.");
        assertThat((int[]) mockRequest.getAttribute("submittedLabRows")).containsExactly(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"CML", "GDML", "MDS"})
    void shouldStoreTheLab_whenEveryResultIsReadBack(String labType) throws Exception {
        replaceSpringUtilsBean(Hl7TextInfoDao.class, mock(Hl7TextInfoDao.class));
        mockRequest.setParameter("labname", labType);
        addTestRow(2);
        mockRequest.setParameter("test_num", "2");
        mockRequest.setParameter("test_1.codeVal", " 10^5  CFU. ");
        mockRequest.setParameter("test_1.flag", "");
        mockRequest.setParameter("test_1.labnotes", "first\r\nsecond | line");
        mockRequest.setParameter("test_2.codeVal", "");

        try (MockedStatic<Utilities> storage = mockStatic(Utilities.class)) {
            // No path means that the file was not written, which ends the submission at this boundary.
            executeActionMethod(action, "saveManage");

            storage.verify(() -> Utilities.saveFile(any(), any()));
        }
    }
}
