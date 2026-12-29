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
package io.github.carlos_emr.carlos.encounter.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.form.engine.status.HandlerProblem;
import io.github.carlos_emr.carlos.form.engine.status.HandlerState;
import io.github.carlos_emr.carlos.form.engine.history.FakeForms;
import io.github.carlos_emr.carlos.form.engine.history.FormHistory;
import io.github.carlos_emr.carlos.form.engine.operation.HistoryMarkResolver;
import io.github.carlos_emr.carlos.form.engine.operation.HistoryMarkResolver.Mark;
import io.github.carlos_emr.carlos.form.engine.store.StorageMismatch;
import io.github.carlos_emr.carlos.lab.LabRequestReportLink;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.jsoup.Jsoup;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;

import java.sql.Timestamp;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * The eChart Forms module over the real history service and a FAKE site. One "started" item per form whose link opens
 * {@code formId=latest}. Issue #4678: the item must be dated and titled from the record that link opens.
 */
@Tag("unit")
@Tag("encounter")
@Tag("form")
@DisplayName("eChart Forms module started-form items")
class EctDisplayFormControllerUnitTest {
    private static final String ANNUAL = "../form/formannual.jsp?demographic_no=";
    private static final String CHF = "../form/formchf.jsp?demographic_no=";

    private final FakeForms site = new FakeForms();
    private final HistoryMarkResolver marks = mock(HistoryMarkResolver.class);
    private MockedStatic<SpringUtils> spring;
    private MockedStatic<CurrentRequest> servlet;
    private MockHttpServletRequest request;
    private EctSessionBean session;

    @BeforeEach
    void setUp() {
        when(site.security.hasPrivilege(site.user, "_form", "r", null)).thenReturn(true);
        request = new MockHttpServletRequest();
        request.getSession().setAttribute(LoggedInInfo.class.getName() + ".LOGGED_IN_INFO_KEY", site.user);
        request.setContextPath("/carlos");
        session = new EctSessionBean();
        session.providerNo = "999998";
        session.demographicNo = "7";
        session.appointmentNo = "11";

        spring = mockStatic(SpringUtils.class);
        spring.when(() -> SpringUtils.getBean(SecurityInfoManager.class)).thenReturn(site.security);
        spring.when(() -> SpringUtils.getBean(FormHistory.class)).thenAnswer(_ -> site.history());
        spring.when(() -> SpringUtils.getBean(HistoryMarkResolver.class)).thenReturn(marks);
        servlet = mockStatic(CurrentRequest.class);
        servlet.when(CurrentRequest::getRequest).thenReturn(request);
    }

    @AfterEach
    void tearDown() {
        try {
            if (servlet != null) servlet.close();
        } finally {
            if (spring != null) spring.close();
        }
    }

    @Test
    void shouldKeepPopupHashPositive_whenStringHashIsMinimumInteger() {
        assertThat("polygenelubricants".hashCode()).isEqualTo(Integer.MIN_VALUE);
        assertThat(NavBarDisplayDAO.popupWindowHash("polygenelubricants")).isEqualTo(2147483648L);
    }

    @Test
    @DisplayName("should date, title and link the item from the row the latest shortcut opens")
    void shouldDescribeShortcutRow_whenFormHasBeenStarted() {
        site.register("Annual", ANNUAL, "formAnnual", 1);
        // The record that was edited last is not the one with the highest number.
        site.row("formAnnual", 10, "2026-03-09T14:00:00");
        site.row("formAnnual", 11, "2026-02-01T08:00:00");

        NavBarDisplayDAO panel = render();

        assertThat(panel.numItems()).isEqualTo(1);
        NavBarDisplayDAO.Item item = panel.getItem(0);
        assertThat(item.getTitle()).isEqualTo("Annual");
        assertThat(item.getDate()).isEqualTo(Timestamp.valueOf("2026-03-09 14:00:00"));
        assertThat(item.getLinkTitle()).isEqualTo("Annual 09-03-2026 14:00:00");
        assertThat(item.getURL())
                .contains("/carlos/form/forwardshortcutname?formname=Annual&demographic_no=7&formId=latest&appointmentNo=11")
                .endsWith("return false;");
        assertThat(panel.getAutoCompleteItems())
                .anySatisfy(entry -> assertThat(entry.key()).isEqualTo("Annual(09-03-2026 14:00:00)"));
    }

    @Test
    @DisplayName("should list only the new-form menu entry when the patient has not started the form")
    void shouldOfferOnlyNewForm_whenPatientHasNoRows() {
        site.register("Annual", ANNUAL, "formAnnual", 1);

        NavBarDisplayDAO panel = render();

        assertThat(panel.numItems()).isZero();
        assertThat(panel.numPopUpMenuItems()).isEqualTo(1);
        assertThat(panel.getPopUpConfig(0).url())
                .startsWith("/carlos/form/formannual?demographic_no=7&formId=0&provNo=999998");
        assertThat(panel.getPopUpText(0)).isEqualTo("Annual");
    }

    @Test
    @DisplayName("should keep the module working and leave the date blank when the chosen row has no edit time")
    void shouldRenderUndatedItem_whenChosenRowHasNoEditTime() {
        site.register("Annual", ANNUAL, "formAnnual", 1);
        site.register("CHF", CHF, "formchf", 2);
        site.row("formAnnual", 10, "2026-03-09T14:00:00");
        site.row("formchf", 30, null);

        NavBarDisplayDAO panel = render();

        assertThat(panel.numItems()).isEqualTo(2);
        NavBarDisplayDAO.Item undated = itemTitled(panel, "CHF");
        assertThat(undated.getDate()).isNull();
        assertThat(undated.getLinkTitle()).isEqualTo("CHF ");
        assertThat(undated.getURL()).contains("formname=CHF&demographic_no=7&formId=latest&appointmentNo=11");
        // A preceding form's date must not leak onto the undated item.
        assertThat(itemTitled(panel, "Annual").getDate()).isEqualTo(Timestamp.valueOf("2026-03-09 14:00:00"));
    }

    @Test
    @DisplayName("should order started forms from most recently edited")
    void shouldSortItemsByEditTime_whenSeveralFormsAreStarted() {
        site.register("Annual", ANNUAL, "formAnnual", 1);
        site.register("CHF", CHF, "formchf", 2);
        site.row("formAnnual", 10, "2026-01-01T08:00:00");
        site.row("formchf", 30, "2026-05-01T08:00:00");

        NavBarDisplayDAO panel = render();

        assertThat(titles(panel)).containsExactly("CHF", "Annual");
    }

    @Test
    void shouldOfferFormsByName_withBcFormsFirst() {
        site.register("Annual", ANNUAL, "formAnnual", 1);
        site.register("CHF", CHF, "formchf", 2);
        site.register("BC-INR", "../form/formbcinr.jsp?demographic_no=", "formBCINR", 9);
        site.register("Hidden", "../form/formalpha.jsp?demographic_no=", "formAlpha", 0);
        site.install("note");

        NavBarDisplayDAO panel = render();

        assertThat(IntStream.range(0, panel.numPopUpMenuItems()).mapToObj(panel::getPopUpText))
                .containsExactly("BC-INR", "Annual", "CHF", "FAKE note");
        assertThat(panel.getPopUpConfig(3).url())
                .isEqualTo("/carlos/form/native?form=note&entry=note&demographic_no=7&formId=new&provNo=999998&parentAjaxId=forms&appointmentNo=11");
    }

    @Test
    void shouldWarnAndExplain_whenFormIsNotInstalled() {
        site.describe("closed");
        site.row("closed", 5, "2026-03-09T14:00:00");
        site.register("Annual", ANNUAL, "formAnnual", 1);
        site.row("formAnnual", 10, "2026-01-01T08:00:00");

        NavBarDisplayDAO panel = render();

        assertThat(titles(panel)).containsExactly("FAKE history closed", "Annual");
        var icon = Jsoup.parseBodyFragment(panel.getItem(0).getTitle()).selectFirst("i.fa-solid.fa-triangle-exclamation[role=img]");
        assertThat(icon.attr("aria-label")).startsWith("This form is not installed").contains("The saved record is kept");
        assertThat(panel.getItem(0).getLinkTitle()).contains("cannot be opened here");
        assertThat(panel.getItem(0).getURL()).contains("/carlos/form/native?source=closed&demographic_no=7&formId=5&appointmentNo=11");
        assertThat(panel.getItem(1).getTitle()).isEqualTo("Annual");
    }

    @Test
    void shouldAlsoOfferNewestReadableRecord_whenLatestReleaseIsMissing() {
        var plan = site.install("note");
        site.saved("note", plan.manifest(), 3, "2026-01-01");
        site.saved("note", plan.manifest(), 4, "2026-02-01");
        site.saved("note", "gone", 5, "2026-03-01");
        site.releaseProblems.put("gone", HandlerProblem.of(HandlerState.RELEASE_MISSING, "note", "FAKE note", "gone"));

        NavBarDisplayDAO panel = render();

        assertThat(panel.numItems()).isEqualTo(2);
        assertThat(panel.getItem(0).getTitle()).contains("fa-triangle-exclamation");
        assertThat(panel.getItem(0).getURL()).contains("/carlos/form/native?form=note&source=note&demographic_no=7&formId=5&appointmentNo=11");
        assertThat(panel.getItem(1).getTitle()).isEqualTo("FAKE note");
        assertThat(panel.getItem(1).getURL()).contains("/carlos/form/native?form=note&source=note&demographic_no=7&formId=4&appointmentNo=11");
    }

    @Test
    void shouldKeepOtherFormsAndSayWhatFailed_whenOneSourceCannotBeRead() {
        site.register("Annual", ANNUAL, "formAnnual", 1);
        site.register("CHF", CHF, "formchf", 2);
        site.row("formAnnual", 10, "2026-01-01T08:00:00");
        site.failures.put("formchf", new StorageMismatch(StorageMismatch.Reason.UNAVAILABLE, "formchf"));

        NavBarDisplayDAO panel = render();

        assertThat(titles(panel)).containsExactly("CHF", "Annual");
        assertThat(panel.getItem(0).getTitle()).contains("fa-triangle-exclamation");
        assertThat(panel.getItem(0).getLinkTitle()).contains("There may be records that are not listed");
        assertThat(panel.getItem(0).getURL()).contains("/carlos/encounter/ViewFormlist?demographic_no=7");
    }

    @Test
    void shouldStarRequisition_untilReportIsLinked() {
        site.register("Lab", "../form/formlabreq07.jsp?demographic_no=", "formLabReq07", 1);
        site.row("formLabReq07", 10, "2026-01-01T08:00:00");
        site.install("order");
        site.saved("order", "m-order", 4, "2026-02-01");
        when(marks.mark(any(), any())).thenReturn(Mark.WAITING);
        try (var links = mockStatic(LabRequestReportLink.class)) {
            links.when(() -> LabRequestReportLink.getLinkByRequestId("formLabReq07", 10L)).thenReturn(new HashMap<>());
            assertThat(titles(render())).containsExactly("*FAKE order*", "*Lab*");
            links.when(() -> LabRequestReportLink.getLinkByRequestId("formLabReq07", 10L)).thenReturn(new HashMap<>(Map.of("report_id", 9L)));
            when(marks.mark(any(), any())).thenReturn(Mark.NONE);
            assertThat(titles(render())).containsExactly("FAKE order", "Lab");
        }
    }

    /** Without a word a requisition that nobody could look up looks like one whose report has come. */
    @Test
    void shouldSayThatNobodyKnows_whenTheReportOfARequisitionCannotBeRead() {
        site.register("Lab", "../form/formlabreq07.jsp?demographic_no=", "formLabReq07", 1);
        site.row("formLabReq07", 10, "2026-01-01T08:00:00");
        site.install("order");
        site.saved("order", "m-order", 4, "2026-02-01");
        when(marks.mark(any(), any())).thenReturn(Mark.UNKNOWN);
        try (var links = mockStatic(LabRequestReportLink.class)) {
            links.when(() -> LabRequestReportLink.getLinkByRequestId("formLabReq07", 10L)).thenThrow(new IllegalStateException("FAKE"));

            NavBarDisplayDAO panel = render();

            assertThat(titles(panel)).containsExactly("FAKE order: FAKE not known", "Lab: FAKE not known");
            assertThat(panel.getItem(0).getTitle()).contains("fa-circle-question");
            assertThat(panel.getItem(0).getLinkTitle()).endsWith(". FAKE not known");
        }
    }

    @Test
    void shouldTellOfRecordsInAClosedChart_afterAMerge() {
        site.register("Annual", ANNUAL, "formAnnual", 1);
        site.row(8, "formAnnual", 10, "2026-01-01T08:00:00", "101", null);
        site.merged.put(7, List.of(8));
        site.locked.add(8);

        NavBarDisplayDAO panel = render();

        assertThat(panel.numItems()).isEqualTo(1);
        assertThat(titles(panel).getFirst()).startsWith("Some saved forms");
        assertThat(panel.getItem(0).getLinkTitle()).startsWith("Some saved forms of this patient are not shown here").doesNotContain("Annual", "8");
    }

    @Test
    void shouldEncodeStoredName_inTitleAndAddress() {
        site.register("<b>\"x'</b>", ANNUAL, "formAnnual", 1);
        site.row("formAnnual", 10, "2026-01-01T08:00:00");

        NavBarDisplayDAO.Item item = render().getItem(0);

        assertThat(item.getTitle()).isEqualTo("&lt;b&gt;\"x'&lt;/b&gt;");
        assertThat(item.getURL()).contains("formname=%3Cb%3E%22x%27%3C%2Fb%3E&demographic_no=7");
    }

    @Test
    void shouldListNothing_whenPatientIsClosedToTheUser() {
        site.register("Annual", ANNUAL, "formAnnual", 1);
        site.row("formAnnual", 10, "2026-01-01T08:00:00");
        site.locked.add(7);

        NavBarDisplayDAO panel = render();

        assertThat(panel.numItems()).isZero();
        assertThat(panel.numPopUpMenuItems()).isZero();
    }

    @Test
    void shouldSerializeGuardArgumentsAsJson_whenFormNameContainsPunctuation() throws Exception {
        String name = "Caregiver's, \\\"record\\\" \\\\ suivi";
        site.register(name, "../form/formcaregiver.jsp?demographic_no=", "formCaregiver", 1);
        String expression = render().getAutoCompleteItems().getFirst().jsExpression();
        String prefix = "openEncounterForm.apply(null,";
        assertThat(expression).startsWith(prefix).endsWith(");");
        var arguments = new com.fasterxml.jackson.databind.ObjectMapper().readTree(
                expression.substring(prefix.length(), expression.length() - 2));
        assertThat(arguments.size()).isEqualTo(3);
        assertThat(arguments.get(0).asText()).contains("demographic_no=7&formId=0");
        assertThat(arguments.get(1).asText()).endsWith("new");
        assertThat(arguments.get(2).asText()).isEqualTo(name);
    }

    private NavBarDisplayDAO render() {
        EctDisplayFormController action = spy(newController(EctDisplayFormController.class));
        doReturn("Forms").when(action).getText(anyString());
        doReturn("FAKE not known").when(action).getText("form.engine.history.reportUnknown");
        NavBarDisplayDAO panel = new NavBarDisplayDAO();
        assertThat(action.getInfo(session, request, panel)).isTrue();
        return panel;
    }

    /** No empty box for somebody whom no form of this chart is for. */
    @Test
    void shouldShowOnlyFormsOfBilling_toAUserWithoutTheUsualRight() {
        when(site.security.hasPrivilege(site.user, "_form", "r", null)).thenReturn(false);
        when(site.security.hasPrivilegeReadOnly(site.user, "_billing", "r", null)).thenReturn(true);
        site.grants.remove("_form:r");
        site.grants.add("_billing:r");
        site.install("note");
        site.saved("note", "m-note", 1, "2025-01-01");
        assertThat(render().getLeftHeading()).isNullOrEmpty();

        site.installFor("_billing", "bill", null);
        site.saved("bill", "m-bill", 2, "2025-01-02");
        NavBarDisplayDAO panel = render();
        assertThat(panel.getLeftHeading()).isEqualTo("Forms");
        assertThat(titles(panel)).containsExactly("FAKE bill");
    }

    /** Visible text, without the warning sign. */
    private static List<String> titles(NavBarDisplayDAO panel) {
        return IntStream.range(0, panel.numItems()).mapToObj(index -> Jsoup.parseBodyFragment(panel.getItem(index).getTitle()).text()).toList();
    }

    private static NavBarDisplayDAO.Item itemTitled(NavBarDisplayDAO panel, String title) {
        return IntStream.range(0, panel.numItems()).mapToObj(panel::getItem).filter(item -> title.equals(item.getTitle())).findFirst().orElseThrow();
    }
}
