/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.encounter.immunization.config.pageUtil;

import io.github.carlos_emr.carlos.commn.dao.ConfigImmunizationDao;
import io.github.carlos_emr.carlos.commn.model.ConfigImmunization;
import io.github.carlos_emr.carlos.encounter.immunization.service.ImmunizationSetPersister;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.test.web.JspRenderServer.RenderedPage;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;

import java.nio.file.Path;
import java.util.Date;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The pages of the immunization sets, from the request to the drawn page, and what their buttons do. The clinic has one
 * FAKE set.
 *
 * @since 2026-12-25
 */
@Tag("integration")
@Tag("prevention")
@DisplayName("Pages of the immunization sets")
class ImmunizationSetPagesJspIntegrationTest {

    private static final String AREA = "/encounter/immunization/config/";
    private static final int IN_USE = 0;
    private static final int DELETED = 2;
    private static final ConfigImmunizationDao SETS = mock(ConfigImmunizationDao.class);
    private static final SecurityInfoManager SECURITY = mock(SecurityInfoManager.class);

    @TempDir
    static Path directory;
    private static JspRenderServer server;
    private static ConfigImmunization set;

    @BeforeAll
    static void startServer() throws Exception {
        ImmunizationSetViewModelAssembler viewModels = new ImmunizationSetViewModelAssembler(SETS);
        server = JspRenderServer.builder(directory)
                .controller(ImmunizationSetController.class,
                        () -> new ImmunizationSetController(SECURITY, new ImmunizationSetPersister(SETS), viewModels))
                .grantRole("doctor", "x", SECURITY)
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @BeforeEach
    void storeOneSet() {
        allowNewSets(true);
        when(SECURITY.hasPrivilege(any(), eq("_demographic"), eq("w"), isNull())).thenReturn(true);
        when(SECURITY.hasPrivilege(any(), eq("_eChart"), eq("r"), isNull())).thenReturn(true);
        set = new ConfigImmunization();
        set.setId(41);
        set.setName("FAKE infant <b>schedule</b>");
        set.setXmlDoc("<immunizationSet name='FAKE infant &lt;b&gt;schedule&lt;/b&gt;' headers='true'><columnList>"
                + "<column name='2 mo'/><column name='4 mo&lt;br&gt;&lt;b&gt;'/></columnList><rowList><row name='FAKE vaccine'>"
                + "<cell index='2'/></row></rowList></immunizationSet>");
        set.setCreateDate(new Date(0));
        reset(SETS);
        when(SETS.find(41)).thenAnswer(call -> set);
        when(SETS.find((Object) 41)).thenAnswer(call -> set);
        when(SETS.findByArchived(anyInt(), anyBoolean())).thenAnswer(call ->
                set.getArchived() == (int) call.getArgument(0) ? List.of(set) : List.of());
    }

    private static void allowNewSets(boolean allowed) {
        when(SECURITY.hasPrivilege(any(), eq("_prevention"), eq("w"), isNull())).thenReturn(allowed);
    }

    // The list

    @ParameterizedTest
    @CsvSource({"en, Delete", "fr-CA, Supprimer", "es, Borrar", "pl, Usu\u0119", "pt-BR, Deletar", "de, Delete"})
    void shouldDeleteTheTickedSet_inEveryLanguage(String language, String label) throws Exception {
        RenderedPage answer = press(onlySubmitButton(language, IN_USE, label));

        assertThat(set.getArchived()).isEqualTo(DELETED);
        assertThat(answer.header("Location").orElseThrow()).endsWith(AREA + "initConfig");
    }

    @ParameterizedTest
    @CsvSource({"en, Restore", "fr-CA, Restaurer", "es, Restablecer", "pl, Przywr\u00f3\u0107", "pt-BR, Restaurar"})
    void shouldRestoreTheTickedSet_inEveryLanguage(String language, String label) throws Exception {
        set.setArchived(DELETED);

        RenderedPage answer = press(onlySubmitButton(language, DELETED, label));

        assertThat(set.getArchived()).isEqualTo(IN_USE);
        assertThat(answer.header("Location").orElseThrow()).endsWith(AREA + "initConfig?stat=2");
    }

    private Element onlySubmitButton(String language, int stat, String label) throws Exception {
        Document page = draw(server.open(AREA + "initConfig").parameter("stat", String.valueOf(stat)), language);
        assertThat(page.select("input[name=chkSetId]")).extracting(Element::val).containsExactly("41");
        assertThat(page.select("form [type=submit]").eachText()).containsExactly(label);
        return page.selectFirst("form [type=submit]");
    }

    /** Sends what the browser would send for the ticked set. */
    private static RenderedPage press(Element button) throws Exception {
        String address = button.closest("form").attr("action");
        assertThat(address).startsWith(JspRenderServer.CONTEXT_PATH);
        JspRenderServer.Request request = server.open(address.substring(JspRenderServer.CONTEXT_PATH.length())).post()
                .parameter("chkSetId", "41");
        if (!button.attr("name").isEmpty()) {
            request.parameter(button.attr("name"), button.val());
        }
        RenderedPage answer = request.render(sent -> sent.getSession().setAttribute("userrole", "doctor"));
        assertThat(answer.status()).isEqualTo(302);
        return answer;
    }

    @Test
    void shouldNameTheSetAsText_andLinkToIt() throws Exception {
        Document page = draw(server.open(AREA + "initConfig"), "en");

        Element link = page.selectFirst("a[href*=ImmunizationSetDisplay]");
        assertThat(link.text()).isEqualTo("FAKE infant <b>schedule</b>");
        assertThat(link.attr("href")).isEqualTo(JspRenderServer.CONTEXT_PATH + AREA + "ImmunizationSetDisplay?setId=41");
        assertThat(link.attr("data-on-click")).isEqualTo("open-window");
        assertThat(link.attr("data-window")).isEqualTo("immSet");
        assertThat(link.attr("data-window-size")).isEqualTo("1024x768");
        assertThat(link.closest("tr").select("td").last().text()).matches("19(69-12-31|70-01-01)");
        assertThat(page.select("a b")).isEmpty();
    }

    // One set

    @Test
    void shouldDrawTheGrid_ofTheSet() throws Exception {
        Document page = draw(server.open(AREA + "ImmunizationSetDisplay").parameter("setId", "41"), "en");

        assertThat(page.selectFirst("h1").text()).endsWith("FAKE infant <b>schedule</b>");
        assertThat(page.select("#tblSet0 tr").first().select("td").eachText()).contains("2 mo", "4 mo <b>");
        assertThat(page.select("#tblSet0 tr").first().select("td br")).hasSize(1);
        assertThat(page.select("#tdSet0_Row0_Col2")).hasSize(1);
        assertThat(page.select("#tdSet0_Row0_Col1")).isEmpty();
    }

    // A new set

    @Test
    @DisplayName("should draw the form again with the reasons")
    void shouldDrawFormWithReasons_whenValuesAreMissing() throws Exception {
        Document page = post("en", "", "", "").assertOk().document();

        assertThat(reasons(page)).containsExactly("You must enter a Set Name", "You must enter a Row Number",
                "You must enter a Column number");
        assertThat(page.select("form input[type=text]").eachAttr("name")).containsExactly("setName", "numRows", "numCols");
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', quoteCharacter = '"', textBlock = """
            en    | You must enter a Set Name
            fr-CA | Vous devez entrer le nom du groupe d'immunisations
            es    | Debe ingresar un nombre al conjunto
            pt-BR | Você deve inserir um nome de conjunto
            pl    | Musisz podać nazwę zestawu szczepień
            """)
    @DisplayName("should ask for the name of the set when nothing else is missing")
    void shouldAskForSetName_whenOnlyTheNameIsMissing(String language, String reason) throws Exception {
        assertThat(reasons(post(language, "", "3", "2").assertOk().document())).containsExactly(reason);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', quoteCharacter = '"', textBlock = """
            en    | Row value must be greater than 0                 | Column value must be greater than 0
            fr-CA | La valeur de la ligne doit être supérieure à 0  | La valeur de la colonne doit être supérieure à 0
            es    | El valor de la fila debe ser mayor a 0           | El valor de la columna debe ser mayor a 0
            pt-BR | O valor da linha deve ser maior que 0            | O valor da coluna deve ser maior que 0
            pl    | Wartość wiersza musi być większa niż 0          | Wartość kolumny musi być większa niż 0
            """)
    @DisplayName("should name the rows or the columns, whichever number is zero")
    void shouldNameTheWrongNumber_whenRowsOrColumnsAreZero(String language, String rows, String columns) throws Exception {
        assertThat(reasons(post(language, "FAKE set", "0", "2").assertOk().document())).containsExactly(rows);
        assertThat(reasons(post(language, "FAKE set", "3", "0").assertOk().document())).containsExactly(columns);
    }

    @Test
    @DisplayName("should draw the refusal without the right")
    void shouldDrawRefusal_withoutTheRight() throws Exception {
        allowNewSets(false);

        RenderedPage page = post("en", "", "", "");

        assertThat(page.status()).isEqualTo(403);
        assertThat(page.document().select("#carlos-permission-denied")).hasSize(1);
        assertThat(page.document().select("form")).isEmpty();
        assertThat(reasons(page.document())).isEmpty();
    }

    /** Fills in the grid that the page draws and sends its form. */
    @Test
    void shouldStoreTheGrid_thatThePageOffers() throws Exception {
        Element form = post("en", "FAKE \"new\" set", "2", "2").assertOk().document().selectFirst("form");
        assertThat(form.select("textarea").eachAttr("name")).containsExactly("heading0D1", "heading0D2",
                "immunization1D0", "immunization2D0");
        assertThat(form.select("input[type=checkbox]").eachAttr("name")).containsExactly("yearAge1D1", "yearAge1D2",
                "yearAge2D1", "yearAge2D2");

        JspRenderServer.Request sent = server.open(form.attr("action").substring(JspRenderServer.CONTEXT_PATH.length()))
                .post().parameter("name", form.selectFirst("[name=name]").val());
        for (Element field : form.select("textarea")) {
            sent.parameter(field.attr("name"), "FAKE " + field.attr("name"));
        }
        assertThat(sent.parameter("yearAge2D1", "on")
                .render(request -> request.getSession().setAttribute("userrole", "doctor")).status()).isEqualTo(302);

        ArgumentCaptor<ConfigImmunization> stored = ArgumentCaptor.forClass(ConfigImmunization.class);
        verify(SETS).persist(stored.capture());
        assertThat(stored.getValue().getName()).isEqualTo("FAKE \"new\" set");
        assertThat(stored.getValue().getXmlDoc()).contains("<column name=\"FAKE heading0D2\"/>",
                "<row name=\"FAKE immunization2D0\"><cell index=\"1\"/></row>");
    }

    private static List<String> reasons(Document page) {
        return page.select(".action-errors li").eachText();
    }

    private static RenderedPage post(String language, String name, String rows, String columns) throws Exception {
        return server.open(AREA + "CreateInitImmunization").post()
                .header("Accept-Language", language)
                .parameter("setName", name).parameter("numRows", rows).parameter("numCols", columns)
                .render(request -> request.getSession().setAttribute("userrole", "doctor"));
    }

    private static Document draw(JspRenderServer.Request request, String language) throws Exception {
        return request.header("Accept-Language", language)
                .render(sent -> sent.getSession().setAttribute("userrole", "doctor")).assertOk().document();
    }
}
