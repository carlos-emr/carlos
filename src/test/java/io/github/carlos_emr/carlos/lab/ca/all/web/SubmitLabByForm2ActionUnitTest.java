/**
 * Copyright (c) 2026. CARLOS EMR Project. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the CARLOS EMR Project.
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.lab.ca.all.web;

import java.io.InputStream;
import java.lang.reflect.InvocationTargetException;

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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mockStatic;

/**
 * Unit tests for {@link SubmitLabByForm2Action}, focused on the null guard
 * for HL7 generation and protection of request-derived data in logs.
 *
 * @since 2026-04-03
 */
@Tag("unit")
@Tag("lab")
@DisplayName("SubmitLabByForm2Action")
class SubmitLabByForm2ActionUnitTest extends CarlosWebTestBase {

    private SubmitLabByForm2Action action;
    private MockedStatic<CMLLabHL7Generator> cmlGeneratorMock;

    @BeforeEach
    void setUp() throws Exception {
        replaceSpringUtilsBean(SecurityInfoManager.class, mockSecurityInfoManager);
        allowPrivilege("_lab", "w");
        mockRequest.setMethod("POST");

        action = new SubmitLabByForm2Action() {
            @Override
            public String getText(String key) {
                return java.util.ResourceBundle.getBundle("oscarResources", java.util.Locale.ENGLISH).getString(key);
            }
        };

        // Inject mocked SecurityInfoManager via reflection (field initialized at declaration time)
        java.lang.reflect.Field secField = SubmitLabByForm2Action.class.getDeclaredField("securityInfoManager");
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

        // Stop immediately after the log statement so this test never writes to the configured
        // DOCUMENT_DIR or invokes the downstream lab import infrastructure.
        try (MockedStatic<Utilities> utilitiesMock = mockStatic(Utilities.class);
                LogCapture logs = LogCapture.forLogger(SubmitLabByForm2Action.class)) {
            utilitiesMock.when(() -> Utilities.saveFile(any(InputStream.class), anyString()))
                    .thenThrow(new IllegalStateException("stop after HL7 generation logging"));

            assertThatThrownBy(() -> executeActionMethod(action, "saveManage"))
                    .isInstanceOf(InvocationTargetException.class)
                    .hasCauseInstanceOf(IllegalStateException.class);

            assertThat(logs.messages()).contains("HL7 generated for lab submission");
            assertThat(String.join("\n", logs.messages()))
                    // Every PHI-bearing value in the generated MSH/PID segments, plus the raw
                    // request values they were built from (DOB, accession, billing number).
                    .doesNotContain("private-sender", "BAR260403100000", "Test^Patient", "1234567890",
                            "19900101", "555-0100", "X1234567890", "1990-01-01", "ACC001", "B001");
        }
    }
}
