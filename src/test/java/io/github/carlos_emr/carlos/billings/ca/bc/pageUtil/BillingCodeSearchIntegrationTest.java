/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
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
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.CtlServiceCodesDxCodesDao;
import io.github.carlos_emr.carlos.billing.CA.BC.model.CtlServiceCodesDxCodes;
import io.github.carlos_emr.carlos.billings.ca.bc.service.BcBillingCodeService;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.dao.BillingreferralDao;
import io.github.carlos_emr.carlos.commn.dao.DiagnosticCodeDao;
import io.github.carlos_emr.carlos.commn.model.BillingService;
import io.github.carlos_emr.carlos.commn.model.Billingreferral;
import io.github.carlos_emr.carlos.commn.model.DiagnosticCode;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;

/**
 * Uses the lists of codes as a browser does: presses a button that the page shows and sends what its form holds.
 *
 * <p>The codes are those of the reference data that every installation in British Columbia starts with.</p>
 *
 * @since 2026-12-29
 */
@DisplayName("Lists of codes beside a BC bill")
@Tag("integration")
@Tag("billing")
class BillingCodeSearchIntegrationTest {

    private static final String DIAGNOSES = "/billing/CA/BC/ViewBillingDigNewSearch";
    private static final String DIAGNOSES_OF_CORRECTION = "/billing/CA/BC/ViewBillingDigSearch";
    private static final String SERVICE_CODES = "/billing/CA/BC/ViewBillingCodeNewSearch";
    private static final String REFERRAL_DOCTORS = "/billing/CA/BC/ViewBillingReferCodeSearch";

    private static final Path REFERENCE_DATA = Path.of("database/mysql/migration/bc/V1.0.2__bc_data.sql");
    private static final Pattern DIAGNOSIS_ROW = Pattern.compile("\\(\\d+,'([^']+)','(.*)','A','BC'\\)[,;]");
    private static final Pattern SERVICE_ROW = Pattern.compile("\\(\\d+,(?:NULL|'[^']*'),'([^']+)','(.*?)',.*");
    /** Codes that a clinic adds itself: an A and one to nine characters. The third ends like a code of the province. */
    private static final List<String> PRIVATE_CODES = List.of("A1", "A123", "A00010", "A123456789");
    private static final String NEW_TEXT = "FAKE new description";

    private static Map<String, String> diagnosesOfTheProvince;
    private static Map<String, String> servicesOfTheProvince;

    /** What the database holds: the description of each code. */
    private static final Map<String, String> diagnoses = new LinkedHashMap<>();
    private static final Map<String, String> services = new LinkedHashMap<>();
    /** The codes that a search finds. */
    private static Collection<String> found = List.of();
    /** The diagnoses that the clinic has stored for a service code. */
    private static Map<String, List<String>> associations = Map.of();

    @TempDir
    static Path directory;
    private static JspRenderServer server;
    private static Object previousRegion;

    @BeforeAll
    static void startServer() throws Exception {
        diagnosesOfTheProvince = codes("diagnosticcode", DIAGNOSIS_ROW);
        servicesOfTheProvince = codes("billingservice", SERVICE_ROW);
        PRIVATE_CODES.forEach(code -> servicesOfTheProvince.put(code, "FAKE private service"));

        previousRegion = CarlosProperties.getInstance().put("billregion", "BC");
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        BcBillingCodeService codes = new BcBillingCodeService(diagnosisRows(), serviceRows(), associationRows(), doctorRows());
        server = JspRenderServer.builder(directory).grantRole("doctor", "x", rights).mapErrorPage()
                .controller(BillingCodeSearchController.class, () -> new BillingCodeSearchController(codes))
                .jsp(Stream.of("billingDigSearch", "billingDigNewSearch", "billingCodeNewSearch", "billingReferCodeSearch",
                        "billingCodesTaken", "billingCodeUpdated").map(page -> "/WEB-INF/jsp/billing/CA/BC/" + page + ".jsp").toArray(String[]::new))
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (previousRegion == null) {
            CarlosProperties.getInstance().remove("billregion");
        } else {
            CarlosProperties.getInstance().put("billregion", previousRegion);
        }
        if (server != null) {
            server.close();
        }
    }

    @BeforeEach
    void resetDatabase() {
        diagnoses.clear();
        diagnoses.putAll(diagnosesOfTheProvince);
        services.clear();
        services.putAll(servicesOfTheProvince);
        associations = Map.of();
    }

    @ParameterizedTest
    @MethodSource("diagnosisOfEachShape")
    @DisplayName("should change the description of the diagnosis beside the button, and of no other")
    void shouldChangeOneDiagnosis_whenItsButtonIsPressed(String list, String code) throws Exception {
        Map<String, String> expected = new LinkedHashMap<>(diagnoses);
        expected.put(code, NEW_TEXT);

        changeDescription(list, code);

        assertThat(diagnoses).isEqualTo(expected);
    }

    @ParameterizedTest
    @MethodSource("serviceOfEachShape")
    @DisplayName("should change the description of the service code beside the button, and of no other")
    void shouldChangeOneServiceCode_whenItsButtonIsPressed(String code) throws Exception {
        Map<String, String> expected = new LinkedHashMap<>(services);
        expected.put(code, NEW_TEXT);

        changeDescription(SERVICE_CODES, code);

        assertThat(services).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({"no such code, new text, 404", "250, , 400", ", new text, 400"})
    @DisplayName("should change nothing for an unknown code or without a text")
    void shouldChangeNothing_whenRequestIsIncomplete(String code, String description, int status) throws Exception {
        JspRenderServer.Request request = server.open("/billing/CA/BC/BillingDigNewUpdate").post();
        if (code != null) {
            request.parameter("code", code);
        }
        if (description != null) {
            request.parameter("description", description);
        }

        assertThat(request.render(BillingCodeSearchIntegrationTest::asDoctor).status()).isEqualTo(status);
        assertThat(diagnoses).isEqualTo(diagnosesOfTheProvince);
    }

    @ParameterizedTest
    @CsvSource({DIAGNOSES + ", xml_diagnostic_detail", REFERRAL_DOCTORS + ", xml_refer"})
    @DisplayName("should write the ticked codes into the bill, at most three")
    void shouldFillThreeFields_whenMoreCodesAreTicked(String list, String field) throws Exception {
        assertThat(filledIn(confirm(list, "", "250", "4010", "V010", "780")))
                .isEqualTo(Map.of(field + 1, "250", field + 2, "4010", field + 3, "V010"));
        assertThat(filledIn(confirm(list, "", "250"))).isEqualTo(Map.of(field + 1, "250", field + 2, "", field + 3, ""));
    }

    @Test
    @DisplayName("should write the ticked service codes into the bill, each with the first diagnosis stored for it")
    void shouldFillInDiagnoses_ofTheTickedServiceCodes() throws Exception {
        associations = Map.of("00010", List.of("780", "250"), "00039", List.of("401"), "00101", List.of("460"));

        assertThat(filledIn(confirm(SERVICE_CODES, "", "00010", "00012", "00039", "00101"))).isEqualTo(Map.of(
                "xml_other1", "00010", "xml_other2", "00012", "xml_other3", "00039",
                "xml_diagnostic_detail1", "780", "xml_diagnostic_detail2", "", "xml_diagnostic_detail3", "401"));
    }

    @ParameterizedTest
    @ValueSource(strings = {DIAGNOSES, SERVICE_CODES, REFERRAL_DOCTORS})
    @DisplayName("should write the first code only into the field that the list was opened for")
    void shouldFillOneField_whenListWasOpenedForIt(String list) throws Exception {
        String target = "formName=reprocessBilling&formElement=dx2";

        JspRenderServer.RenderedPage ticked = confirm(list, target, "00010", "00012");
        found = List.of("00010");
        JspRenderServer.RenderedPage only = search(list, target);

        assertThat(List.of(ticked, only)).allSatisfy(page -> {
            assertThat(codesTaken(page).attr("data-form")).isEqualTo("reprocessBilling");
            assertThat(filledIn(page)).isEqualTo(Map.of("dx2", "00010"));
        });
    }

    @Test
    @DisplayName("should write the only service code found into the bill, with all diagnoses stored for it")
    void shouldFillInServiceCode_whenOnlyOneIsFound() throws Exception {
        found = List.of("00010");
        associations = Map.of("00010", List.of("780", "250"));

        JspRenderServer.RenderedPage page = search(SERVICE_CODES, "name=00010");

        assertThat(codesTaken(page).attr("data-form")).isEqualTo("BillingCreateBillingForm");
        assertThat(filledIn(page)).isEqualTo(Map.of("xml_other1", "00010", "xml_other2", "", "xml_other3", "",
                "xml_diagnostic_detail1", "780", "xml_diagnostic_detail2", "250", "xml_diagnostic_detail3", ""));
    }

    @Test
    @DisplayName("should write the only diagnosis found into the correction page, with its description")
    void shouldFillInDiagnosisOfCorrection_whenOnlyOneIsFound() throws Exception {
        found = List.of("0021");

        JspRenderServer.RenderedPage page = search(DIAGNOSES_OF_CORRECTION, "name=0021%7CPARATYPHOID");

        assertThat(codesTaken(page).attr("data-form")).isEqualTo("serviceform");
        assertThat(filledIn(page)).isEqualTo(Map.of("xml_diagnostic_detail", "0021|PARATYPHOID FEVER 'A'"));
    }

    @Test
    @DisplayName("should offer each diagnosis with its description to the correction page")
    void shouldOfferCodeAndDescription_inTheListOfTheCorrectionPage() throws Exception {
        found = List.of("0021", "250");

        assertThat(search(DIAGNOSES_OF_CORRECTION, "coderange=0&codedesc=").document().select("button").eachAttr("value"))
                .containsExactly("0021|PARATYPHOID FEVER 'A'", "250|" + diagnoses.get("250"));
    }

    @ParameterizedTest
    @ValueSource(strings = {DIAGNOSES, SERVICE_CODES, REFERRAL_DOCTORS})
    @DisplayName("should tick the codes that the bill already has")
    void shouldTickCodes_thatTheBillAlreadyHas(String list) throws Exception {
        found = List.of("250", "00010", "401", "780");

        assertThat(search(list, "name=250&name1=&name2=401").document().select("[name=selected][checked]").eachAttr("value"))
                .containsExactly("250", "401");
    }

    @ParameterizedTest
    @ValueSource(strings = {DIAGNOSES, SERVICE_CODES, REFERRAL_DOCTORS})
    @DisplayName("should lead back to the list when Confirm is pressed without a ticked code")
    void shouldLeadBack_whenNothingIsTicked(String list) throws Exception {
        Document page = confirm(list, "").document();
        assertThat(page.select("button").attr("data-on-click")).isEqualTo("go-back");
        assertThat(page.select("script[src*=\"/js/carlosPage.js\"]")).hasSize(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {DIAGNOSES, DIAGNOSES_OF_CORRECTION, SERVICE_CODES, REFERRAL_DOCTORS})
    @DisplayName("should say that nothing was found")
    void shouldSaySo_whenNothingIsFound(String list) throws Exception {
        found = List.of();

        assertThat(search(list, "").document().text()).contains("No match found.");
    }

    /** One diagnosis for each first character and length, in both lists that offer the change. */
    static Stream<Arguments> diagnosisOfEachShape() throws IOException {
        Collection<String> codes = oneOfEachShape(codes("diagnosticcode", DIAGNOSIS_ROW).keySet());
        return Stream.of(DIAGNOSES_OF_CORRECTION, DIAGNOSES).flatMap(list -> codes.stream().map(code -> Arguments.of(list, code)));
    }

    static Collection<String> serviceOfEachShape() throws IOException {
        return Stream.concat(oneOfEachShape(codes("billingservice", SERVICE_ROW).keySet()).stream(), PRIVATE_CODES.stream()).toList();
    }

    private static Collection<String> oneOfEachShape(Collection<String> codes) {
        return codes.stream().collect(Collectors.toMap(code -> code.charAt(0) + "/" + code.length(), code -> code,
                (first, other) -> first, LinkedHashMap::new)).values();
    }

    /** Opens a list with several codes, types another description beside one and presses the button there. */
    private static void changeDescription(String list, String code) throws Exception {
        found = List.of("E01", code, "00012");
        Element text = search(list, "").document().selectFirst("[name=description][aria-label='Description for " + code + "']");
        Element form = text.val(NEW_TEXT).closest("form");
        press(form.selectFirst("[type=submit]")).assertOk();
    }

    /** Opens a list with more codes than the given ones, ticks these and presses Confirm. */
    private static JspRenderServer.RenderedPage confirm(String list, String query, String... codes) throws Exception {
        found = Stream.concat(Stream.of(codes), Stream.of("999", "9999")).toList();
        Document page = search(list, query).document();
        page.select("[name=selected]").forEach(box -> box.attr("checked", List.of(codes).contains(box.val())));
        return press(page.selectFirst("[type=submit][value=Confirm]")).assertOk();
    }

    private static JspRenderServer.RenderedPage search(String list, String query) throws Exception {
        return server.open(list + "?" + query).render(BillingCodeSearchIntegrationTest::asDoctor).assertOk();
    }

    /** What a browser sends for a button: the fields of its form, those included that stand elsewhere on the page. */
    private static JspRenderServer.RenderedPage press(Element button) throws Exception {
        String elsewhere = button.attr("form");
        Element form = elsewhere.isEmpty() ? button.closest("form") : button.ownerDocument().getElementById(elsewhere);
        JspRenderServer.Request request = server.open(form.attr("action").substring(JspRenderServer.CONTEXT_PATH.length())).post();
        for (Element field : button.ownerDocument().select("input[name]")) {
            boolean belongs = field.hasAttr("form") ? field.attr("form").equals(elsewhere) : field.closest("form") == form;
            if (belongs && (!field.attr("type").equals("checkbox") || field.hasAttr("checked"))) {
                request.parameter(field.attr("name"), field.val());
            }
        }
        return request.render(BillingCodeSearchIntegrationTest::asDoctor);
    }

    /** The container that hands the chosen codes to {@code billingCodesTaken.js}. */
    private static Element codesTaken(JspRenderServer.RenderedPage page) {
        Document document = page.document();
        assertThat(document.select("script[src*=\"/js/billing/CA/BC/billingCodesTaken.js\"]")).hasSize(1);
        Element container = document.selectFirst("div[data-start=\"billing.bc.codesTaken\"]");
        assertThat(container).isNotNull();
        return container;
    }

    /** The fields that the page hands to its script, with their values. */
    private static Map<String, String> filledIn(JspRenderServer.RenderedPage page) {
        return codesTaken(page).select("span[data-bc-code-field]").stream()
                .collect(Collectors.toMap(
                        entry -> entry.attr("data-bc-code-field"),
                        entry -> entry.attr("data-bc-code-value")));
    }

    private static void asDoctor(HttpServletRequest request) {
        request.getSession().setAttribute("userrole", "doctor");
    }

    /** The codes of a table with their descriptions, each once. */
    private static Map<String, String> codes(String table, Pattern row) throws IOException {
        Map<String, String> codes = new LinkedHashMap<>();
        boolean inTable = false;
        for (String line : Files.readAllLines(REFERENCE_DATA)) {
            if (!line.startsWith("(")) {
                inTable = line.startsWith("INSERT INTO `" + table + "` ");
            } else if (inTable) {
                Matcher values = row.matcher(line);
                assertThat(values.matches()).as(line).isTrue();
                codes.putIfAbsent(values.group(1), values.group(2).trim().replace("\\'", "'"));
            }
        }
        return codes;
    }

    private static DiagnosticCodeDao diagnosisRows() {
        DiagnosticCodeDao rows = mock(DiagnosticCodeDao.class);
        when(rows.searchCode(any())).thenAnswer(call -> found.stream().map(BillingCodeSearchIntegrationTest::diagnosis).toList());
        when(rows.newSearch(any(), any(), any(), any(), any(), any()))
                .thenAnswer(call -> found.stream().map(BillingCodeSearchIntegrationTest::diagnosis).toList());
        when(rows.findByDiagnosticCode(anyString())).thenAnswer(call -> Stream.of(call.<String>getArgument(0))
                .filter(diagnoses::containsKey).map(BillingCodeSearchIntegrationTest::diagnosis).toList());
        doAnswer(call -> {
            DiagnosticCode row = call.getArgument(0);
            diagnoses.put(row.getDiagnosticCode(), row.getDescription());
            return row;
        }).when(rows).merge(any(DiagnosticCode.class));
        return rows;
    }

    private static BillingServiceDao serviceRows() {
        BillingServiceDao rows = mock(BillingServiceDao.class);
        when(rows.search_service_code(any(), any(), any(), any(), any(), any()))
                .thenAnswer(call -> found.stream().map(BillingCodeSearchIntegrationTest::service).toList());
        when(rows.findByServiceCode(anyString())).thenAnswer(call -> Stream.of(call.<String>getArgument(0))
                .filter(services::containsKey).map(BillingCodeSearchIntegrationTest::service).toList());
        doAnswer(call -> {
            BillingService row = call.getArgument(0);
            services.put(row.getServiceCode(), row.getDescription());
            return row;
        }).when(rows).merge(any(BillingService.class));
        return rows;
    }

    private static CtlServiceCodesDxCodesDao associationRows() {
        CtlServiceCodesDxCodesDao rows = mock(CtlServiceCodesDxCodesDao.class);
        when(rows.findByServiceCode(any())).thenAnswer(call -> associations.getOrDefault(call.<String>getArgument(0), List.of())
                .stream().map(BillingCodeSearchIntegrationTest::association).toList());
        return rows;
    }

    private static BillingreferralDao doctorRows() {
        BillingreferralDao rows = mock(BillingreferralDao.class);
        when(rows.searchReferralCode(any(), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenAnswer(call -> found.stream().map(BillingCodeSearchIntegrationTest::doctor).toList());
        return rows;
    }

    private static DiagnosticCode diagnosis(String code) {
        DiagnosticCode row = new DiagnosticCode();
        row.setDiagnosticCode(code);
        row.setDescription(diagnoses.get(code));
        return row;
    }

    private static BillingService service(String code) {
        BillingService row = new BillingService();
        row.setServiceCode(code);
        row.setDescription(services.get(code));
        return row;
    }

    private static CtlServiceCodesDxCodes association(String diagnosis) {
        CtlServiceCodesDxCodes row = new CtlServiceCodesDxCodes();
        row.setDxCode(diagnosis);
        return row;
    }

    private static Billingreferral doctor(String number) {
        Billingreferral row = new Billingreferral();
        row.setReferralNo(number);
        row.setLastName("FAKE");
        row.setFirstName("Doctor");
        return row;
    }
}
