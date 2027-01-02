/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.immunization.config.pageUtil;

import java.nio.file.Path;
import java.util.List;

import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import io.github.carlos_emr.carlos.commn.dao.ConfigImmunizationDao;
import io.github.carlos_emr.carlos.encounter.immunization.service.ImmunizationSetPersister;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.test.web.JspRenderServer.RenderedPage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * The form for the name and the size of a new immunization set, from the posted values to the drawn page.
 *
 * @since 2026-12-29
 */
@Tag("integration")
@Tag("prevention")
@DisplayName("Form for a new immunization set")
class NewImmunizationSetJspIntegrationTest {

    private static final SecurityInfoManager SECURITY = mock(SecurityInfoManager.class);

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        ConfigImmunizationDao sets = mock(ConfigImmunizationDao.class);
        server = JspRenderServer.builder(directory)
                .controller(ImmunizationSetController.class, () -> new ImmunizationSetController(
                        SECURITY, mock(ImmunizationSetPersister.class), new ImmunizationSetViewModelAssembler(sets)))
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
    void allowChanges() {
        when(SECURITY.hasPrivilege(any(), eq("_eChart"), eq("r"), isNull())).thenReturn(true);
        allowChanges(true);
    }

    @Test
    @DisplayName("should draw the form again with the reasons")
    void shouldDrawFormWithReasons_whenValuesAreMissing() throws Exception {
        Document page = post("en", "", "", "").assertOk().document();

        assertThat(reasons(page)).containsExactly("You must enter a Set Name", "You must enter a Row Number",
                "You must enter a Column number");
        assertThat(page.select(".action-errors ul")).hasSize(1);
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
        allowChanges(false);

        RenderedPage page = post("en", "", "", "");

        assertThat(page.status()).isEqualTo(403);
        assertThat(page.document().select("#carlos-permission-denied")).hasSize(1);
        assertThat(page.document().select("form")).isEmpty();
        assertThat(reasons(page.document())).isEmpty();
    }

    private static void allowChanges(boolean allowed) {
        when(SECURITY.hasPrivilege(any(), eq("_prevention"), eq("w"), isNull())).thenReturn(allowed);
    }

    private static List<String> reasons(Document page) {
        return page.select(".action-errors li").eachText();
    }

    private static RenderedPage post(String language, String name, String rows, String columns) throws Exception {
        return server.open("/encounter/immunization/config/CreateInitImmunization").post()
                .header("Accept-Language", language)
                .parameter("setName", name).parameter("numRows", rows).parameter("numCols", columns)
                .render(request -> request.getSession().setAttribute("userrole", "doctor"));
    }
}
