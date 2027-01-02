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
package io.github.carlos_emr.carlos.form;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;

import io.github.carlos_emr.carlos.commn.dao.WorkFlowDao;
import io.github.carlos_emr.carlos.commn.dao.WorkFlowDaoImpl;
import io.github.carlos_emr.carlos.workflow.RHWorkFlow;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.PersistenceException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * The RH workflow's pages (issue #4992): the WorkFlow queue's link (finding 287), the RH form's Add Injection button
 * (288), the injection editor's Save handler (290) and the injection panel, which shows again once the panel's lookup is
 * fixed (291) and so must encode what it prints and list only the chart's own patient.
 *
 * @since 2026-10-22
 */
@DisplayName("RH workflow pages")
@Tag("unit")
@Tag("form")
class RhWorkflowPagesRegressionUnitTest extends io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase {

    private static final Path JSPS = Path.of("src/main/webapp/WEB-INF/jsp");

    private static String read(String page) throws IOException {
        return Files.readString(JSPS.resolve(page), StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("should open the workflow's own RH form from the queue, inside the application")
    void shouldOpenWorkflowRhForm_fromQueueRow() throws Exception {
        // "../form/forwardshortcutname?formname=RH Form" left the application against the queue page's
        // context-root base, and named a Forms-menu shortcut no shipped install registers.
        {
            var dao = org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.WorkFlowDao.class);
            registerMock(io.github.carlos_emr.carlos.commn.dao.WorkFlowDao.class, dao);
            when(dao.findLatestRhFormId(42, 7)).thenReturn(55);

            assertThat(new RHWorkFlow().getLink("42", "7"))
                    .isEqualTo("/form/formRhImmuneGlobulin?demographic_no=42&formId=55&workflowId=7");
        }

        assertThat(read("oscarWorkflow/WorkFlowList.jsp"))
                .contains("request.getContextPath() + flow.getLink(")
                .doesNotContain("href=\"<%=flow.getLink(");
    }

    @Test
    @DisplayName("should open a new form when no form is bound to the workflow")
    void shouldOpenNewForm_whenNoFormIsBoundToTheWorkflow() throws Exception {
        // The patient's other RH forms may belong to an earlier pregnancy; offering one would let a save copy
        // that pregnancy's values into this workflow, so only a form bound to this workflow is opened.
        {
            var dao = org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.WorkFlowDao.class);
            registerMock(io.github.carlos_emr.carlos.commn.dao.WorkFlowDao.class, dao);

            assertThat(new RHWorkFlow().getLink("42", "7")).isEqualTo("/form/formRhImmuneGlobulin?demographic_no=42&formId=0&workflowId=7");
            org.mockito.Mockito.verify(dao).findLatestRhFormId(42, 7);
        }
    }

    @Test
    @DisplayName("should retain the queue link when the DAO cannot start its transaction")
    void shouldRetainQueueLink_whenDaoTransactionCannotStart() {
        var entityManagerFactory = mock(EntityManagerFactory.class);
        when(entityManagerFactory.createEntityManager()).thenThrow(
                new PersistenceException("Synthetic connection failure", new SQLException("Pool unavailable")));
        var transactions = new JpaTransactionManager(entityManagerFactory);
        var interceptor = new TransactionInterceptor();
        interceptor.setTransactionManager(transactions);
        interceptor.setTransactionAttributeSource(new AnnotationTransactionAttributeSource());
        var factory = new ProxyFactory(new WorkFlowDaoImpl());
        factory.setInterfaces(WorkFlowDao.class);
        factory.addAdvice(interceptor);
        var dao = (WorkFlowDao) factory.getProxy();
        registerMock(WorkFlowDao.class, dao);

        // The transaction proxy wraps acquisition failures before the DAO executes its query.
        assertThatThrownBy(() -> dao.findLatestRhFormId(42, 7))
                .isInstanceOf(CannotCreateTransactionException.class);
        assertThat(new RHWorkFlow().getLink("42", "7"))
                .isEqualTo("/form/formRhImmuneGlobulin?demographic_no=42&formId=0&workflowId=7");
    }

    @Test
    @DisplayName("should not query for a row whose ids are not numbers")
    void shouldNotQuery_whenQueueRowIdsAreNotNumbers() {
        var dao = mock(WorkFlowDao.class);
        registerMock(WorkFlowDao.class, dao);
        assertThat(new RHWorkFlow().getLink("x' OR 1=1", "7"))
                .isEqualTo("/form/formRhImmuneGlobulin?demographic_no=0&formId=0&workflowId=7");
        verifyNoInteractions(dao);
    }

    /** COR-10. The due date 2026-06-10 is 280 days after 2025-09-03, so 27 weeks and 0 days is 2026-03-11. */
    @ParameterizedTest
    @CsvSource({"2026-03-11,27", "2026-03-17,27", "2026-03-18,28", "2026-06-10,40"})
    @DisplayName("should count completed weeks, not the week that is still running")
    void shouldCountCompletedWeeks_onBothPages(String day, String weeks) throws IOException {
        assertThat(LegacyPregnancyWeeks.weeks(day, "2026-06-10")).isEqualTo(weeks);
        String assembler = Files.readString(
                Path.of("src/main/java/io/github/carlos_emr/carlos/form/web/RhAndGrowthFormPageAssembler.java"),
                StandardCharsets.UTF_8);
        assertThat(assembler).contains("LegacyPregnancyWeeks.weeks(").doesNotContain("UtilDateUtilities.calculateGestationAge(");
    }

    @Test
    @DisplayName("should open the injection editor under form/ from the RH form")
    void shouldOpenInjectionEditorUnderForm_fromRhForm() throws IOException {
        String form = read("form/formRhImmuneGlobulin.jsp");
        String script = Files.readString(Path.of("src/main/webapp/js/form/carlosRhForm.js"), StandardCharsets.UTF_8);
        String assembler = Files.readString(
                Path.of("src/main/java/io/github/carlos_emr/carlos/form/web/RhAndGrowthFormPageAssembler.java"),
                StandardCharsets.UTF_8);
        assertThat(form).contains("data-on-click=\"rh.add-injection\"").contains("/js/form/carlosRhForm.js");
        assertThat(assembler).contains("\"form/addRhInjection\"");
        assertThat(script).contains("window.popup(700, 600, settings.addInjectionAddress");
    }

    @Test
    @DisplayName("should show and save the queue row's workflow when it is one of the patient's active workflows")
    void shouldBindRequestedWorkflow_whenQueueRowNamesIt() throws IOException {
        // Two active RH workflows for one patient: the row's link names its own, and the page must not fall
        // back to the first active one, or the form shown and saved would belong to another pregnancy.
        String form = read("form/formRhImmuneGlobulin.jsp");
        String assembler = Files.readString(
                Path.of("src/main/java/io/github/carlos_emr/carlos/form/web/RhAndGrowthFormPageAssembler.java"),
                StandardCharsets.UTF_8);
        assertThat(assembler).contains("if (requestedWorkflowId == null) {\n            return activeWorkflows.get(0);")
                .contains("requestedWorkflowId.equals(String.valueOf(candidate.getId()))");
        // A named workflow that is no longer active is still posted, so form/RHPrevention refuses the save.
        assertThat(form).contains("<c:when test=\"${page.requestedWorkflowId ne null}\">")
                .contains("<input type=\"hidden\" name=\"workflowId\" value=\"${carlos:forHtmlAttribute(page.requestedWorkflowId)}\"/>");
    }

    @Test
    @DisplayName("should name the injection's type when the panel's Delete removes one")
    void shouldSendPreventionType_whenPanelDeletesInjection() throws IOException {
        // A request that names no type, or another one, does not reach an injection.
        String form = read("form/formRhImmuneGlobulin.jsp");
        String script = Files.readString(Path.of("src/main/webapp/js/form/carlosRhForm.js"), StandardCharsets.UTF_8);
        String assembler = Files.readString(
                Path.of("src/main/java/io/github/carlos_emr/carlos/form/web/RhAndGrowthFormPageAssembler.java"),
                StandardCharsets.UTF_8);
        assertThat(form).contains("/prevention/DeletePrevention\" id=\"deleteForm\"")
                .contains("<input type=\"hidden\" name=\"prevention\" value=\"RH\"/>");
        assertThat(script).contains("function deleteInjection(idval)")
                .contains("fetch(deleteForm.action,")
                .contains("new URLSearchParams(new FormData(deleteForm)).toString()");
        assertThat(assembler).contains("\"/prevention/DeletePrevention\"");
    }

    @Test
    @DisplayName("should let the injection editor's Save submit without a script error")
    void shouldSubmitWithoutScriptError_fromInjectionEditor() throws IOException {
        String editor = read("form/addRhInjection.jsp");
        String script = Files.readString(Path.of("src/main/webapp/js/form/carlosAddRhInjection.js"), StandardCharsets.UTF_8);
        assertThat(editor).contains("/js/form/carlosAddRhInjection.js").contains("data-on-submit=\"rh.submit-injection\"");
        assertThat(script).doesNotContain("return False").contains("return true;");
        assertThat(script).contains("for (var i = 0; i < formInject.reason_check.length; i++)");
    }

    @Test
    @DisplayName("should encode the injection panel and list only the chart's patient")
    void shouldEncodePanelAndListOnlyChartPatient_forInjectionPanel() throws IOException {
        String panel = read("form/RhInjectionDisplay.jsp");
        String assembler = Files.readString(
                Path.of("src/main/java/io/github/carlos_emr/carlos/form/web/RhAndGrowthFormPageAssembler.java"),
                StandardCharsets.UTF_8);
        for (String field : new String[] {"location", "lot", "product", "dosage", "reason"}) {
            assertThat(panel).contains("<carlos:encode value=\"${injection." + field + "}\"/>");
        }
        assertThat(assembler).contains("rowDemo == null || !trimmedDemo.equals(rowDemo)");
        assertThat(panel).contains("data-prevention-id=\"${carlos:forHtmlAttribute(injection.preventionId)}\"")
                .contains("data-on-click=\"rh.delete-injection\"");
        // Delete acts rather than navigates: a button, not an anchor with a javascript: href.
        assertThat(panel).contains("<button type=\"button\" class=\"rh-injection-delete\"").doesNotContain("href=\"javascript:");
    }
}
