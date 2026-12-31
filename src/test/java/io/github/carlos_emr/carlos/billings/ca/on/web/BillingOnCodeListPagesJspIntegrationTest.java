/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.on.web;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import jakarta.servlet.http.HttpServletRequest;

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
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.carlos.billing.CA.ON.dao.BillingPercLimitDao;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingCodeSearchAjaxViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingCodeSearchViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingDiagCodeViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.DiagCodeDescriptionPersister;
import io.github.carlos_emr.carlos.billings.ca.on.service.ServiceCodePersister;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.dao.DiagnosticCodeDao;
import io.github.carlos_emr.carlos.commn.dao.IchppccodeDao;
import io.github.carlos_emr.carlos.commn.model.BillingService;
import io.github.carlos_emr.carlos.commn.model.DiagnosticCode;
import io.github.carlos_emr.carlos.commn.model.Ichppccode;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Presses the buttons of the search windows of an Ontario bill, on the real pages, with a database of two maps. */
@DisplayName("Search windows for the codes of an Ontario bill")
@Tag("integration")
@Tag("billing")
class BillingOnCodeListPagesJspIntegrationTest {

    private static final String SERVICE_CODES = "/billing/CA/ON/ViewBillingCodeSearch";
    private static final String DIAGNOSES = "/billing/CA/ON/ViewBillingDigSearch";
    private static final String RESEARCH_CODES = "/billing/CA/ON/ViewBillingResearchCodeSearch";
    private static final String NEW_TEXT = "FAKE \"new\" text";

    private static final Map<String, String> services = new LinkedHashMap<>();
    private static final Map<String, String> diagnoses = new LinkedHashMap<>();

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        BillingServiceDao serviceRows = serviceRows();
        DiagnosticCodeDao diagnosisRows = diagnosisRows();
        BillingOnCodeSearchController controller = new BillingOnCodeSearchController(
                new BillingCodeSearchViewModelAssembler(serviceRows, researchRows()),
                mock(BillingCodeSearchAjaxViewModelAssembler.class), new BillingDiagCodeViewModelAssembler(diagnosisRows),
                new ServiceCodePersister(serviceRows, mock(BillingPercLimitDao.class)),
                new DiagCodeDescriptionPersister(diagnosisRows));
        server = JspRenderServer.builder(directory).grantRole("doctor", "x", rights).mapErrorPage()
                .controller(BillingOnCodeSearchController.class, () -> controller)
                .jsp(Stream.of("billingCodeSearch", "billingCodeConfirm", "billingCodeUpdate", "billingDigSearch",
                        "billingDigUpdate", "billingResearchCodeSearch", "billingResearchCodeUpdate")
                        .map(page -> "/WEB-INF/jsp/billing/CA/ON/" + page + ".jsp").toArray(String[]::new))
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @BeforeEach
    void resetDatabase() {
        services.clear();
        services.putAll(Map.of("A001A", "FAKE minor", "A007A", "FAKE visit", "_FAKE12", "FAKE private", "_AKE12", "FAKE other"));
        diagnoses.clear();
        diagnoses.putAll(Map.of("250", "FAKE diabetes", "2740", "FAKE gout", "740", "FAKE other"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"A001A", "_FAKE12"})
    @DisplayName("should change the description of the service code beside the button, and of no other")
    void shouldChangeOneServiceCode_whenItsButtonIsPressed(String code) throws Exception {
        Map<String, String> expected = new LinkedHashMap<>(services);
        expected.put(code, NEW_TEXT);

        changeDescription(SERVICE_CODES, code);

        assertThat(services).containsExactlyInAnyOrderEntriesOf(expected);
    }

    @ParameterizedTest
    @ValueSource(strings = {"250", "2740"})
    @DisplayName("should change the description of the diagnosis beside the button, and of no other")
    void shouldChangeOneDiagnosis_whenItsButtonIsPressed(String code) throws Exception {
        Map<String, String> expected = new LinkedHashMap<>(diagnoses);
        expected.put(code, NEW_TEXT);

        changeDescription(DIAGNOSES, code);

        assertThat(diagnoses).containsExactlyInAnyOrderEntriesOf(expected);
    }

    @ParameterizedTest
    @CsvSource({"BillingCodeUpdate, Z999Z, new text, 404", "BillingCodeUpdate, A001A, , 400", "BillingCodeUpdate, , new text, 400",
            "BillingDigUpdate, 999, new text, 404", "BillingDigUpdate, 250, , 400", "BillingDigUpdate, , new text, 400"})
    @DisplayName("should change nothing for an unknown code or without a text")
    void shouldChangeNothing_whenTheRequestIsIncomplete(String address, String code, String description, int status) throws Exception {
        Map<String, String> servicesBefore = Map.copyOf(services);
        Map<String, String> diagnosesBefore = Map.copyOf(diagnoses);
        JspRenderServer.Request request = server.open("/billing/CA/ON/" + address).post();
        if (code != null) {
            request.parameter("code", code);
        }
        if (description != null) {
            request.parameter("description", description);
        }

        assertThat(request.render(BillingOnCodeListPagesJspIntegrationTest::asDoctor).status()).isEqualTo(status);
        assertThat(services).containsExactlyInAnyOrderEntriesOf(servicesBefore);
        assertThat(diagnoses).containsExactlyInAnyOrderEntriesOf(diagnosesBefore);
    }

    @Test
    @DisplayName("should write the ticked service codes into the three fields of a new bill")
    void shouldFillTheThreeFields_ofANewBill() throws Exception {
        String page = confirm(SERVICE_CODES, "", "A001A", "A007A");

        assertThat(page).contains("self.opener.document.serviceform.xml_other1.value = File0;",
                "CodeAttach('A001A', 'A007A', '');");
    }

    @Test
    @DisplayName("should write the first ticked service code into the field that the opening page has named")
    void shouldFillTheNamedField_whenTheOpeningPageNamesOne() throws Exception {
        String field = "document.forms[1].elements['servicecode0'].value";

        String page = confirm(SERVICE_CODES, field, "A007A");

        assertThat(page).contains("self.opener." + field + " = File0;", "CodeAttach('A007A', '', '');")
                .doesNotContain("xml_other1");
    }

    @Test
    @DisplayName("should write the ticked research codes into the bill")
    void shouldFillTheResearchFields_ofTheBill() throws Exception {
        assertThat(confirm(RESEARCH_CODES, "", "P1")).contains("xml_research1.value = File0;", "CodeAttach('P1', '', '');");
    }

    @ParameterizedTest
    @ValueSource(strings = {SERVICE_CODES, RESEARCH_CODES})
    @DisplayName("should say so when no code is ticked")
    void shouldSayThatNothingIsSelected_withoutATick(String list) throws Exception {
        assertThat(confirm(list, "")).contains("No input selected").doesNotContain("CodeAttach('");
    }

    private static void changeDescription(String list, String code) throws Exception {
        Element text = search(list, "").selectFirst("[name=description][aria-label=" + code + "]");
        text.val(NEW_TEXT);
        assertThat(press(text.closest("form").selectFirst("[type=submit]")).body()).contains("The description has been saved.");
    }

    private static String confirm(String list, String field, String... codes) throws Exception {
        Document page = search(list, field);
        page.select("[name=selected]").forEach(box -> box.attr("checked", List.of(codes).contains(box.val())));
        return press(page.selectFirst("[type=submit][value=Confirm]")).assertOk().body();
    }

    private static Document search(String list, String field) throws Exception {
        return server.open(list).parameter("name", DIAGNOSES.equals(list) ? "FAKE" : "").parameter("nameF", field)
                .render(BillingOnCodeListPagesJspIntegrationTest::asDoctor).assertOk().document();
    }

    /** What a browser sends for a button: the fields of its form, those included that stand elsewhere on the page. */
    private static JspRenderServer.RenderedPage press(Element button) throws Exception {
        String elsewhere = button.attr("form");
        Element form = elsewhere.isEmpty() ? button.closest("form") : button.ownerDocument().getElementById(elsewhere);
        JspRenderServer.Request request = server.open(form.attr("action").substring(JspRenderServer.CONTEXT_PATH.length())).post();
        for (Element field : button.ownerDocument().select("input[name]")) {
            boolean belongs = field.hasAttr("form") ? field.attr("form").equals(form.id()) : field.closest("form") == form;
            if (belongs && (!field.attr("type").equals("checkbox") || field.hasAttr("checked"))) {
                request.parameter(field.attr("name"), field.val());
            }
        }
        return request.render(BillingOnCodeListPagesJspIntegrationTest::asDoctor);
    }

    private static void asDoctor(HttpServletRequest request) {
        request.getSession().setAttribute("userrole", "doctor");
    }

    private static BillingServiceDao serviceRows() {
        BillingServiceDao rows = mock(BillingServiceDao.class);
        when(rows.search_service_code(any(), any(), any(), any(), any(), any())).thenAnswer(_ -> services.keySet().stream()
                .sorted().map(BillingOnCodeListPagesJspIntegrationTest::service).toList());
        when(rows.findByServiceCode(anyString())).thenAnswer(call -> Stream.of(call.<String>getArgument(0))
                .filter(services::containsKey).map(BillingOnCodeListPagesJspIntegrationTest::service).toList());
        doAnswer(call -> {
            BillingService row = call.getArgument(0);
            services.put(row.getServiceCode(), row.getDescription());
            return null;
        }).when(rows).merge(any(BillingService.class));
        return rows;
    }

    private static DiagnosticCodeDao diagnosisRows() {
        DiagnosticCodeDao rows = mock(DiagnosticCodeDao.class, call -> List.class.isAssignableFrom(call.getMethod().getReturnType())
                ? diagnoses.keySet().stream().sorted().map(BillingOnCodeListPagesJspIntegrationTest::diagnosis).toList() : null);
        doAnswer(call -> Stream.of(call.<String>getArgument(0)).filter(diagnoses::containsKey)
                .map(BillingOnCodeListPagesJspIntegrationTest::diagnosis).toList()).when(rows).findByDiagnosticCode(anyString());
        doAnswer(call -> {
            DiagnosticCode row = call.getArgument(0);
            diagnoses.put(row.getDiagnosticCode(), row.getDescription());
            return null;
        }).when(rows).merge(any(DiagnosticCode.class));
        return rows;
    }

    private static IchppccodeDao researchRows() {
        IchppccodeDao rows = mock(IchppccodeDao.class);
        List<Ichppccode> found = Stream.of("P1", "P2").map(code -> {
            Ichppccode row = new Ichppccode();
            row.setId(code);
            row.setDescription("FAKE problem");
            return row;
        }).toList();
        when(rows.search_research_code(any(), any(), any(), any(), any(), any())).thenReturn(found);
        return rows;
    }

    private static BillingService service(String code) {
        BillingService row = new BillingService();
        row.setServiceCode(code);
        row.setDescription(services.get(code));
        return row;
    }

    private static DiagnosticCode diagnosis(String code) {
        DiagnosticCode row = new DiagnosticCode();
        row.setDiagnosticCode(code);
        row.setDescription(diagnoses.get(code));
        return row;
    }
}
