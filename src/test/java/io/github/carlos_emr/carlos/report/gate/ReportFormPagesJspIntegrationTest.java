/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.report.gate;

import java.nio.file.Path;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.ReportConfigDao;
import io.github.carlos_emr.carlos.commn.dao.ReportItemDao;
import io.github.carlos_emr.carlos.commn.model.EncounterForm;
import io.github.carlos_emr.carlos.commn.model.ReportConfig;
import io.github.carlos_emr.carlos.commn.model.ReportItem;
import io.github.carlos_emr.carlos.commn.service.ReportConfigurationService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.service.ReportFieldService;
import io.github.carlos_emr.carlos.report.service.ReportFieldService.Field;
import io.github.carlos_emr.carlos.report.service.ReportListService;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The five pages that set up the configured reports, whose buttons are pressed as a browser does it. */
@Tag("integration")
@Tag("report")
class ReportFormPagesJspIntegrationTest {

    private static final String NAME = "FAKE <report> & \"more\"";
    private static final ReportItemDao REPORTS = mock(ReportItemDao.class);
    private static final ReportConfigDao CONFIGURED = mock(ReportConfigDao.class);
    private static final ReportConfigurationService CONFIGURATION = mock(ReportConfigurationService.class);
    private static final ReportFieldService FIELDS = mock(ReportFieldService.class);

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        server = JspRenderServer.builder(directory)
                .jsp("/WEB-INF/jsp/report/reportFormConfig.jsp", "/WEB-INF/jsp/report/reportFormDemoConfig.jsp",
                        "/WEB-INF/jsp/report/reportFormCaption.jsp", "/WEB-INF/jsp/report/reportFormOrder.jsp",
                        "/WEB-INF/jsp/report/reportFormRecord.jsp")
                .controller(ReportFormController.class, () -> new ReportFormController(new ReportListService(REPORTS)))
                .controller(ReportFormFieldsController.class, () -> new ReportFormFieldsController(REPORTS, CONFIGURED, CONFIGURATION, FIELDS))
                .grantRole("doctor", "x", security)
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @BeforeEach
    void storeOneReport() {
        reset(REPORTS, CONFIGURED, CONFIGURATION, FIELDS);
        ReportItem report = new ReportItem();
        report.setId(7);
        report.setReportName(NAME);
        when(REPORTS.find(7)).thenReturn(report);
        when(REPORTS.findByStatus(1)).thenReturn(List.of(report));
        when(REPORTS.findByStatus(0)).thenReturn(List.of(report));
        when(CONFIGURED.findByReportIdAndSave(7, "default")).thenReturn(List.of(stored(11, "city", "City"), stored(12, "pg1_age", "Age | <b>")));
        EncounterForm form = new EncounterForm();
        form.setFormName("FAKE BC \"AR\"");
        form.setFormTable("formBCAR");
        when(FIELDS.forms()).thenReturn(List.of(form));
        when(FIELDS.isReportTable("formBCAR")).thenReturn(true);
        when(FIELDS.fields("formBCAR")).thenReturn(List.of(new Field("pg1_age", "A"), new Field("pg1_x", "")));
        when(FIELDS.fields("demographic")).thenReturn(List.of(new Field("sex", "Sex, <i>")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "fr", "es", "pl", "pt-BR"})
    void shouldAddAndRemoveAField_inEveryLanguage(String language) throws Exception {
        Document page = get("/report/ViewReportFormConfig?id=7&tableName=formBCAR", language);
        assertThat(page.select("select[name=selField] option").eachText()).containsExactly("A |pg1_age", "|pg1_x");
        assertThat(page.select("select[name=selConfig] option").eachText()).containsExactly("City |city", "Age | <b> |pg1_age");
        assertThat(page.select("select[name=selTable]")).isEmpty();

        page.selectFirst("select[name=selField] option").attr("selected", "");
        press(page.selectFirst("button[formaction$=/report/ReportFormConfigAddField]"), language);
        verify(CONFIGURATION).insertWithOrder(argThat(added -> added.getReportId() == 7 && added.getName().equals("pg1_age")
                && added.getCaption().equals("A") && added.getTableName().equals("formBCAR")));

        page.select("select[name=selConfig] option").last().attr("selected", "");
        press(page.selectFirst("button[formaction$=/report/ReportFormConfigDeleteField]"), language);
        verify(CONFIGURATION).deleteMatching(7, "pg1_age", "Age | <b>", "formBCAR", "default");
    }

    @Test
    void shouldAddAndRemoveAField_ofThePatient() throws Exception {
        Document page = get("/report/ViewReportFormDemoConfig?id=7", "en");
        assertThat(page.select("select[name=selField] option").eachText()).containsExactly("Sex, <i> |sex");

        page.selectFirst("select[name=selField] option").attr("selected", "");
        press(page.selectFirst("button[formaction$=/report/ReportFormDemoConfigAddField]"), "en");
        verify(CONFIGURATION).insertWithOrder(argThat(added -> added.getName().equals("sex") && added.getCaption().equals("Sex, <i>")
                && added.getTableName().equals("demographic")));

        page.selectFirst("select[name=selConfig] option").attr("selected", "");
        press(page.selectFirst("button[formaction$=/report/ReportFormDemoConfigDeleteField]"), "en");
        verify(CONFIGURATION).deleteMatching(7, "city", "City", "formBCAR", "default");
    }

    @Test
    void shouldAskForTheForm_whenTheReportHasNone() throws Exception {
        Document page = get("/report/ViewReportFormConfig?id=7", "en");
        assertThat(page.select("select[name=selTable] option").eachText()).containsExactly("FAKE BC \"AR\"");

        page.selectFirst("select[name=selTable] option").attr("selected", "");
        Document chosen = press(page.selectFirst("select[name=selTable] ~ button"), "en");

        assertThat(chosen.selectFirst("input[name=tableName]").val()).isEqualTo("formBCAR");
        assertThat(chosen.select("select[name=selField] option")).hasSize(2);
    }

    @Test
    void shouldLeadBack_toThePageOfTheTable() throws Exception {
        assertThat(get("/report/ViewReportFormCaption?id=7&tableName=formBCAR", "en").select("a").eachAttr("href"))
                .containsExactly("/carlos/report/ViewReportFormConfig?id=7&tableName=formBCAR");
        assertThat(get("/report/ViewReportFormCaption?id=7&tableName=demographic", "en").selectFirst("a").attr("href"))
                .startsWith("/carlos/report/ViewReportFormDemoConfig?id=7");
        assertThat(get("/report/ViewReportFormOrder?id=7&tableName=formBCAR", "en").select("a").eachAttr("href"))
                .containsExactly("/carlos/report/ViewReportFormConfig?id=7&tableName=formBCAR");
    }

    /** A caption of one character counts as well: the button says that it is there, and the text is replaced. */
    @ParameterizedTest
    @CsvSource({"en,Update,Add", "fr,Mettre à jour,Ajouter", "pl,Aktualizuj,Dodaj"})
    void shouldStoreTheCaption_inEveryLanguage(String language, String update, String add) throws Exception {
        Document page = get("/report/ViewReportFormCaption?id=7&tableName=formBCAR", language);
        assertThat(page.select("input[type=submit]").eachAttr("value")).containsExactly(update, add);
        assertThat(page.select("input[name=caption]").eachAttr("value")).containsExactly("A", "");

        page.select("input[name=caption]").last().val("New, \"caption\"");
        press(page.select("input[type=submit]").last(), language);

        verify(CONFIGURATION).saveCaption("formBCAR", "pg1_x", "New, \"caption\"");
    }

    @Test
    void shouldMoveTheTickedField_beforeTheOneOfTheButton() throws Exception {
        Document page = get("/report/ViewReportFormOrder?id=7&tableName=formBCAR", "fr");
        assertThat(page.select("span[title]").eachText()).containsExactly("City", "Age | <b>");

        page.select("input[name=nameSelected]").last().attr("checked", "");
        press(page.selectFirst("button[name=target]"), "fr");

        verify(CONFIGURATION).moveBefore(7, "default", 12, 11);
    }

    @ParameterizedTest
    @CsvSource({"en,Delete,Restore,Add", "fr,Supprimer,Restaurer,Ajouter"})
    void shouldChangeTheList_inEveryLanguage(String language, String delete, String restore, String add) throws Exception {
        Document list = get("/report/ViewReportFormRecord", language);
        assertThat(list.select("td[data-on-click=report.formRecord.open]").eachText()).containsExactly(NAME);
        assertThat(list.select("input[type=submit]").eachAttr("value")).containsExactly(delete, add);
        press(list.selectFirst("input[type=submit]"), language);
        verify(REPORTS).updateStatus(7, 0);

        list.selectFirst("input[name=name]").val("FAKE new, report");
        press(list.select("input[type=submit]").last(), language);
        verify(REPORTS).persist(argThat((ReportItem added) -> added.getReportName().equals("FAKE new, report")));

        Document deleted = get("/report/ViewReportFormRecord?undelete=true", language);
        assertThat(deleted.selectFirst("input[type=submit]").val()).isEqualTo(restore);
        press(deleted.selectFirst("input[type=submit]"), language);
        verify(REPORTS).updateStatus(7, 1);
    }

    private static ReportConfig stored(int id, String name, String caption) {
        ReportConfig field = new ReportConfig();
        field.setId(id);
        field.setReportId(7);
        field.setTableName("formBCAR");
        field.setName(name);
        field.setCaption(caption);
        return field;
    }

    private static Document get(String address, String language) throws Exception {
        String[] parts = address.split("[?&]");
        JspRenderServer.Request request = server.open(parts[0]);
        for (int i = 1; i < parts.length; i++) {
            request.parameter(parts[i].split("=")[0], parts[i].split("=")[1]);
        }
        return draw(request, language);
    }

    /** Sends the form of the button with its fields, those that name the form by its id included. */
    private static Document press(Element button, String language) throws Exception {
        Element form = button.closest("form");
        String action = button.hasAttr("formaction") ? button.attr("formaction") : form.attr("action");
        assertThat(form.attr("method")).isEqualTo("post");
        JspRenderServer.Request request = server.open(action.substring(JspRenderServer.CONTEXT_PATH.length())).post();
        for (Element field : form.select("input[name]:not([type=submit], [type=checkbox]), input[type=checkbox][checked]")) {
            request.parameter(field.attr("name"), field.val());
        }
        if (form.hasAttr("id")) {
            for (Element field : form.ownerDocument().select("input[form=" + form.id() + "]")) {
                request.parameter(field.attr("name"), field.val());
            }
        }
        for (Element option : form.select("select[name] option[selected]")) {
            request.parameter(option.closest("select").attr("name"), option.val());
        }
        if (button.hasAttr("name")) {
            request.parameter(button.attr("name"), button.val());
        }
        return draw(request, language);
    }

    private static Document draw(JspRenderServer.Request request, String language) throws Exception {
        return request.header("Accept-Language", language).render(ReportFormPagesJspIntegrationTest::signIn).assertOk().document();
    }

    private static void signIn(HttpServletRequest request) {
        PageServletFixture.signIn(request.getSession());
        request.getSession().setAttribute("userrole", "doctor");
    }
}
