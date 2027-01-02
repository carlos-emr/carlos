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
package io.github.carlos_emr.carlos.form.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.form.StaleFormRevisionException;
import io.github.carlos_emr.carlos.form.service.RhImmuneGlobulinPersister;
import io.github.carlos_emr.carlos.form.service.RhImmuneGlobulinPersister.SavedForm;
import io.github.carlos_emr.carlos.form.web.FormPageRequest;
import io.github.carlos_emr.carlos.form.web.FormPageResolution;
import io.github.carlos_emr.carlos.form.web.RhAndGrowthFormPageAssembler;
import io.github.carlos_emr.carlos.form.web.RhImmuneGlobulinPageViewModel;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.lang.reflect.RecordComponent;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** The answers to a save of the RH form of a FAKE patient. */
@Tag("unit")
@Tag("form")
class RhImmuneGlobulinControllerUnitTest extends CarlosUnitTestBase {

    private static final String FORM = "/form/RHPrevention";
    private static final String WORKFLOW = "/form/AddRHWorkFlow";
    private static final String PAGE = "/WEB-INF/jsp/form/formRhImmuneGlobulin.jsp";
    private static final String PATIENT = "770001";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final RhImmuneGlobulinPersister pregnancies = mock(RhImmuneGlobulinPersister.class);
    private final RhAndGrowthFormPageAssembler assembler = mock(RhAndGrowthFormPageAssembler.class);
    private final RhImmuneGlobulinPageViewModel pageModel = new RhImmuneGlobulinPageViewModel(
            "formRhImmuneGlobulin.jsp", 32, false, PATIENT, Map.of(), false, "", null, "", "", "", "", List.of(), "", null);
    private PageServletFixture pages;
    private MockHttpServletRequest request;

    @BeforeEach
    void open() {
        when(rights.hasPrivilege(any(), eq("_form"), eq("w"), isNull())).thenReturn(true);
        when(assembler.resolve(any())).thenReturn(Optional.of(FormPageResolution.ofModel(pageModel)));
        pages = PageServletFixture.with(rights, RhImmuneGlobulinController.class,
                () -> new RhImmuneGlobulinController(pregnancies, assembler));
    }

    @AfterEach
    void close() {
        pages.close();
    }

    private MockHttpServletResponse send(String method, String address, String... fields) throws Exception {
        request = pages.signedIn(method, address);
        for (int i = 0; i < fields.length; i += 2) {
            request.setParameter(fields[i], fields[i + 1]);
        }
        return pages.send(request);
    }

    @Test
    void shouldShowTheStoredVersion_afterASave() throws Exception {
        ArgumentCaptor<RhImmuneGlobulinForm> sent = ArgumentCaptor.forClass(RhImmuneGlobulinForm.class);
        ArgumentCaptor<FormPageRequest> assembled = ArgumentCaptor.forClass(FormPageRequest.class);
        when(pregnancies.saveForm(eq("999998"), eq(PATIENT), sent.capture())).thenReturn(new SavedForm(32, "2"));

        MockHttpServletResponse response = send("POST", FORM, "demographic_no", PATIENT, "workflowId", "17", "state", "2",
                "edd", "2027-01-01", "comments", "FAKE comment, with a comma", "obsHisMisAbortionYes", "on",
                "provider_no", "forged", "formId", "31", "submit", "exit");

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getForwardedUrl()).isEqualTo(PAGE);
        assertThat(request.getAttribute("savedRhFormId")).isEqualTo("32");
        assertThat(request.getAttribute("page")).isSameAs(pageModel);
        verify(assembler).resolve(assembled.capture());
        assertThat(assembled.getValue().view()).isEqualTo("formRhImmuneGlobulin");
        assertThat(assembled.getValue().formId()).isEqualTo(32);
        assertThat(assembled.getValue().demographicNo()).isEqualTo(770001);
        assertThat(sent.getValue().columns()).containsOnly(entry("demographic_no", PATIENT), entry("workflowId", "17"),
                entry("state", "2"), entry("edd", "2027-01-01"), entry("comments", "FAKE comment, with a comma"),
                entry("obsHisMisAbortionYes", "on"));
        logActionMock.verify(() -> LogAction.addLog("999998", "add", "RhImmuneGlobulin", "32", "127.0.0.1"));
        logActionMock.verify(() -> LogAction.addLog("999998", "update", "WF_RH", "2", "127.0.0.1"));
    }

    @Test
    void shouldShowTheForm_afterAChangeOfTheWorkflow() throws Exception {
        ArgumentCaptor<FormPageRequest> assembled = ArgumentCaptor.forClass(FormPageRequest.class);
        MockHttpServletResponse response = send("POST", WORKFLOW, "demographic_no", PATIENT, "workflowId", "17",
                "state", "2", "end_date", "2027-01-01", "motherABO", "AB", "motherRHtype", "NEG");

        assertThat(response.getForwardedUrl()).isEqualTo(PAGE);
        assertThat(request.getAttribute("page")).isSameAs(pageModel);
        verify(assembler).resolve(assembled.capture());
        assertThat(assembled.getValue().view()).isEqualTo("formRhImmuneGlobulin");
        assertThat(assembled.getValue().formId()).isZero();
        verify(pregnancies).saveWorkflow("999998", PATIENT,
                new RhWorkflowForm(PATIENT, "17", "2", "2027-01-01", "AB", "NEG"));
    }

    @ParameterizedTest
    @ValueSource(strings = {FORM, WORKFLOW})
    void shouldRefuse_withoutTheRightToWriteForms(String address) throws Exception {
        when(rights.hasPrivilege(any(), eq("_form"), eq("w"), isNull())).thenReturn(false);

        assertThat(send("POST", address, "demographic_no", PATIENT).getStatus()).isEqualTo(403);
        verifyNoInteractions(pregnancies);
    }

    @ParameterizedTest
    @ValueSource(strings = {FORM, WORKFLOW})
    void shouldRefuseEveryOtherMethod_thanPost(String address) throws Exception {
        MockHttpServletResponse response = send("GET", address, "demographic_no", PATIENT, "state", "3");

        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(pregnancies);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "0", "-1", "0770001", "770001 ", "x"})
    void shouldAskForAPatient_whenNoneIsNamed(String patient) throws Exception {
        for (String address : List.of(FORM, WORKFLOW)) {
            assertRefusal(send("POST", address, "demographic_no", patient), 400, "Select a valid patient and try again.");
            assertRefusal(send("POST", address), 400, "Select a valid patient and try again.");
        }
        verifyNoInteractions(pregnancies);
    }

    private static void assertRefusal(MockHttpServletResponse response, int status, String text) throws Exception {
        assertThat(response.getStatus()).isEqualTo(status);
        assertThat(response.getContentType()).isEqualTo("text/plain;charset=UTF-8");
        assertThat(response.getContentAsString()).isEqualTo(text);
    }

    @Test
    void shouldAskToReloadTheChart_whenThePregnancyIsNotAnOpenOneOfThePatient() throws Exception {
        String text = "Invalid RH workflow selection. Reload the patient chart and try again.";
        when(pregnancies.saveForm(any(), any(), any())).thenThrow(new IllegalArgumentException("synthetic"));
        doThrow(new IllegalArgumentException("synthetic")).when(pregnancies).saveWorkflow(any(), any(), any());

        assertRefusal(send("POST", FORM, "demographic_no", PATIENT), 400, text);
        assertRefusal(send("POST", WORKFLOW, "demographic_no", PATIENT), 400, text);
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldSayThatNothingWasSaved_withoutLoggingWhatWasSent() throws Exception {
        String text = "The RH form or workflow was not saved. Reload the patient chart before retrying.";
        when(pregnancies.saveForm(any(), any(), any())).thenThrow(new SQLException("FAKE comment of 770001"));
        doThrow(new IllegalStateException("FAKE comment of 770001")).when(pregnancies).saveWorkflow(any(), any(), any());

        try (LogCapture log = LogCapture.forLogger(RhImmuneGlobulinController.class)) {
            assertRefusal(send("POST", FORM, "demographic_no", PATIENT), 500, text);
            assertRefusal(send("POST", WORKFLOW, "demographic_no", PATIENT), 500, text);

            assertThat(log.messages()).hasSize(2).allSatisfy(line -> assertThat(line).doesNotContain("FAKE", PATIENT));
            assertThat(log.messages().getFirst()).contains("java.sql.SQLException");
        }
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldAnswerConflict_whenAnInstalledFormHasTakenOverTheRecords() throws Exception {
        when(pregnancies.saveForm(any(), any(), any())).thenThrow(new StaleFormRevisionException());

        assertThat(send("POST", FORM, "demographic_no", PATIENT).getStatus()).isEqualTo(409);
    }

    @Test
    void shouldHaveAFieldForEachColumn_thatThePageCanFill() throws Exception {
        String schema = Files.readString(Path.of("database/mysql/migration/common/V1__baseline_schema.sql"));
        String table = schema.substring(schema.indexOf("CREATE TABLE `formRhImmuneGlobulin`"));
        List<String> columns = Pattern.compile("(?m)^\\s+`(\\w+)` ").matcher(table.substring(0, table.indexOf("ENGINE")))
                .results().map(column -> column.group(1)).toList();
        String page = Files.readString(Path.of("src/main/webapp" + PAGE));

        List<String> fields = Arrays.stream(RhImmuneGlobulinForm.class.getRecordComponents()).map(RecordComponent::getName)
                .toList();

        assertThat(columns).containsAll(fields).filteredOn(column -> !fields.contains(column))
                .containsExactly("ID", "provider_no", "formEdited");
        assertThat(fields).allSatisfy(field -> assertThat(page).contains("name=\"" + field + "\""));
    }
}
