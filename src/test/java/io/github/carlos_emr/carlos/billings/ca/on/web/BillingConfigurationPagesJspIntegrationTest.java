/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.on.web;

import jakarta.servlet.http.HttpServletRequest;
import java.nio.file.Path;
import java.util.List;

import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;

import io.github.carlos_emr.carlos.billings.ca.on.assembler.ManageBillingFormBillTypeViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.ManageBillingFormViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingCodeStyleService;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingFormConfigurationService;
import io.github.carlos_emr.carlos.commn.dao.ClinicLocationDao;
import io.github.carlos_emr.carlos.commn.dao.CtlBillingServiceDao;
import io.github.carlos_emr.carlos.commn.dao.CtlBillingServicePremiumDao;
import io.github.carlos_emr.carlos.commn.dao.CtlBillingTypeDao;
import io.github.carlos_emr.carlos.commn.dao.CtlDiagCodeDao;
import io.github.carlos_emr.carlos.commn.model.ClinicLocation;
import io.github.carlos_emr.carlos.commn.model.CssStyle;
import io.github.carlos_emr.carlos.commn.model.CtlBillingService;
import io.github.carlos_emr.carlos.commn.model.CtlBillingServicePremium;
import io.github.carlos_emr.carlos.commn.model.CtlDiagCode;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.support.FieldNames;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;

import static io.github.carlos_emr.carlos.billings.ca.on.web.PressedButton.press;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/** Presses the buttons of the pages on which an administrator sets up the billing page. */
@DisplayName("Pages with the forms, the places and the styles of the billing page")
@Tag("integration")
@Tag("billing")
class BillingConfigurationPagesJspIntegrationTest {

    private static final String FORMS = "/billing/CA/ON/ManageBillingform";

    private static final BillingFormConfigurationService configuration = mock(BillingFormConfigurationService.class);
    private static final BillingCodeStyleService styles = mock(BillingCodeStyleService.class);
    private static final ClinicLocationDao locations = mock(ClinicLocationDao.class);

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        CtlBillingServiceDao codes = mock(CtlBillingServiceDao.class);
        CtlBillingService code = new CtlBillingService();
        code.setServiceTypeName("Family Medicine");
        code.setServiceGroupName("Common Codes");
        code.setServiceCode("A007A");
        code.setServiceOrder(3);
        when(codes.findByServiceGroupAndServiceTypeId("Group1", "MFP")).thenReturn(List.of(code));
        CtlDiagCodeDao diagnoses = mock(CtlDiagCodeDao.class);
        CtlDiagCode diagnosis = new CtlDiagCode();
        diagnosis.setDiagnosticCode("250");
        when(diagnoses.findByServiceType("MFP")).thenReturn(List.of(diagnosis));
        CtlBillingServicePremiumDao premiums = mock(CtlBillingServicePremiumDao.class);
        CtlBillingServicePremium premium = new CtlBillingServicePremium();
        premium.setServiceCode("K130A");
        when(premiums.findByStatus("A")).thenReturn(List.of(premium));
        var forms = new ServiceCodeFormController(configuration, new ManageBillingFormViewModelAssembler(codes, diagnoses, premiums),
                new ManageBillingFormBillTypeViewModelAssembler(mock(CtlBillingTypeDao.class)));
        var places = new BillingLocationController(configuration, locations);
        var codeStyles = new BillingCodeStyleController(styles);
        server = JspRenderServer.builder(directory).grantRole("doctor", "x", rights)
                .controller(ServiceCodeFormController.class, () -> forms)
                .controller(BillingLocationController.class, () -> places)
                .controller(BillingCodeStyleController.class, () -> codeStyles)
                .jsp("/WEB-INF/jsp/billing/CA/ON/manageBillingform.jsp", "/WEB-INF/jsp/billing/CA/ON/manageBillingLocation.jsp",
                        "/WEB-INF/jsp/admin/manageCSSStyles.jsp")
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @BeforeEach
    void setUp() {
        reset(configuration, styles);
        CssStyle style = new CssStyle();
        style.setId(28);
        style.setName("Owned style");
        style.setStyle("color:red;");
        when(styles.all()).thenReturn(List.of(style));
        ClinicLocation location = new ClinicLocation();
        location.setClinicLocationNo("1234");
        location.setClinicLocationName("Downtown");
        when(locations.findByClinicNo(1)).thenReturn(List.of(location));
    }

    @Test
    void shouldAddAForm_withTheFieldsOfThePage() throws Exception {
        Document page = page(FORMS, "billingform", "000");
        page.selectFirst("[name=typeid]").val("Z01");
        when(configuration.add(any(), any(), any(), any())).thenReturn(true);

        assertThat(press(server, page.selectFirst("[name=addForm]"), BillingConfigurationPagesJspIntegrationTest::asDoctor).header("Location"))
                .hasValueSatisfying(address -> assertThat(address).endsWith(FORMS));

        verify(configuration).add(eq("Z01"), any(), any(), eq("no"));
    }

    @Test
    @DisplayName("should show the page again with what was typed, however long, if a new form is refused")
    void shouldKeepWhatWasTyped_whenANewFormIsRefused() throws Exception {
        String tooLong = "FAKE <\"name\"> ".repeat(2000);
        Document page = page(FORMS, "billingform", "000");
        page.selectFirst("[name=typeid]").val("Z01");
        page.selectFirst("[name=type]").val(tooLong);
        page.selectFirst("[name=group2]").val("Second");
        page.select("[name=billtype] [selected]").removeAttr("selected");
        page.selectFirst("[name=billtype] [value=PAT]").attr("selected", "selected");

        Document answer = press(server, page.selectFirst("[name=addForm]"), BillingConfigurationPagesJspIntegrationTest::asDoctor).assertOk().document();

        verifyNoInteractions(configuration);
        assertThat(answer.select(".errorMessage li").eachText()).singleElement().asString().contains("at most 150 characters");
        assertThat(answer.selectFirst("[name=typeid]").val()).isEqualTo("Z01");
        assertThat(answer.selectFirst("[name=type]").val()).isEqualTo(tooLong);
        assertThat(answer.selectFirst("[name=group1]").val()).isEqualTo(page.selectFirst("[name=group1]").val()).isNotEmpty();
        assertThat(answer.selectFirst("[name=group2]").val()).isEqualTo("Second");
        assertThat(answer.select("[name=billtype] [selected]").eachAttr("value")).containsExactly("PAT");
    }

    @Test
    void shouldSayWhatIsWrong_withTheIdOfANewForm() throws Exception {
        Document page = page(FORMS, "billingform", "000");
        page.selectFirst("[name=typeid]").val("A&B");

        Document answer = press(server, page.selectFirst("[name=addForm]"), BillingConfigurationPagesJspIntegrationTest::asDoctor)
                .assertOk().document();

        verifyNoInteractions(configuration);
        assertThat(answer.select(".errorMessage li").eachText())
                .containsExactly("Error: Service Type ID must be 1 to 3 letters or digits.");
        assertThat(answer.selectFirst("[name=typeid]").val()).isEqualTo("A&B");
    }

    @Test
    void shouldReplaceTheServiceCodes_ofTheChosenForm() throws Exception {
        press(server, submitOf(page(FORMS, "billingform", "MFP", "reportAction", "servicecode"), "DbManageBillingformService"),
                BillingConfigurationPagesJspIntegrationTest::asDoctor);

        ArgumentCaptor<List<CtlBillingService>> saved = ArgumentCaptor.captor();
        verify(configuration).replaceServiceCodes(eq("MFP"), saved.capture());
        assertThat(saved.getValue())
                .extracting(CtlBillingService::getServiceTypeName, CtlBillingService::getServiceGroupName,
                        CtlBillingService::getServiceCode, CtlBillingService::getServiceOrder)
                .containsExactly(tuple("Family Medicine", "Common Codes", "A007A", 3));
    }

    @Test
    void shouldReplaceTheDiagnoses_ofTheChosenForm() throws Exception {
        press(server, submitOf(page(FORMS, "billingform", "MFP", "reportAction", "dxcode"), "DbManageBillingformDx"),
                BillingConfigurationPagesJspIntegrationTest::asDoctor);

        ArgumentCaptor<List<CtlDiagCode>> saved = ArgumentCaptor.captor();
        verify(configuration).replaceDiagCodes(eq("MFP"), saved.capture());
        assertThat(saved.getValue()).extracting(CtlDiagCode::getDiagnosticCode).containsExactly("250");
    }

    @Test
    void shouldDeleteThePremium_thatIsTicked() throws Exception {
        Document page = page(FORMS, "billingform", "***");
        page.selectFirst("[name=service][value=K130A]").attr("checked", "checked");

        press(server, submitOf(page, "DbManageBillingformPremiumDelete"), BillingConfigurationPagesJspIntegrationTest::asDoctor);

        verify(configuration).removePremiumServiceCodes(List.of("K130A"));
    }

    @Test
    void shouldAddAPremium_forACodeThatIsTyped() throws Exception {
        Document page = page(FORMS, "billingform", "***");
        page.select("[type=text][name=service]").last().val("Q012A");

        press(server, submitOf(page, "DbManageBillingformPremium"), BillingConfigurationPagesJspIntegrationTest::asDoctor);

        ArgumentCaptor<List<CtlBillingServicePremium>> added = ArgumentCaptor.captor();
        verify(configuration).addPremiumServiceCodes(added.capture());
        assertThat(added.getValue()).extracting(CtlBillingServicePremium::getServiceCode).containsExactly("Q012A");
    }

    @Test
    void shouldNameEveryField_forAScreenReader() throws Exception {
        assertThat(FieldNames.missingOn(page("/billing/CA/ON/ManageBillingLocation"))).isEmpty();
        assertThat(FieldNames.missingOn(page(FORMS, "billingform", "000"))).isEmpty();
    }

    @Test
    void shouldAddAPlace_withNumberAndDescription() throws Exception {
        Document page = page("/billing/CA/ON/ManageBillingLocation");
        page.selectFirst("[name=location1]").val("1235");
        page.selectFirst("[name=location1desc]").val("Harbour");

        press(server, submitOf(page, "DbManageBillingLocation"), BillingConfigurationPagesJspIntegrationTest::asDoctor);

        ArgumentCaptor<List<ClinicLocation>> added = ArgumentCaptor.captor();
        verify(configuration).saveLocations(added.capture());
        assertThat(added.getValue()).extracting(ClinicLocation::getClinicLocationNo, ClinicLocation::getClinicLocationName)
                .containsExactly(tuple("1235", "Harbour"));
    }

    @Test
    void shouldKeepWhatWasTyped_whenAPlaceHasNoDescription() throws Exception {
        Document page = page("/billing/CA/ON/ManageBillingLocation");
        page.selectFirst("[name=location1]").val("1235");
        page.selectFirst("[name=location1desc]").val("FAKE \"Harbour\" <b>");
        page.selectFirst("[name=location2]").val("1236");

        Document answer = press(server, submitOf(page, "DbManageBillingLocation"), BillingConfigurationPagesJspIntegrationTest::asDoctor).assertOk().document();

        verifyNoInteractions(configuration);
        assertThat(answer.select(".alert-danger li").eachText()).singleElement().asString().contains("Nothing has been saved");
        assertThat(answer.selectFirst("[name=location1desc]").val()).isEqualTo("FAKE \"Harbour\" <b>");
        assertThat(answer.selectFirst("[name=location2]").val()).isEqualTo("1236");
        assertThat(answer.select("[name^=location]:not([type=hidden])")).hasSize(10);
    }

    @Test
    void shouldSayThatThereAreNone_whenTheClinicHasNoPlacesAndNoForms() throws Exception {
        when(locations.findByClinicNo(1)).thenReturn(List.of());

        assertThat(page("/billing/CA/ON/ManageBillingLocation").body().text())
                .contains("No billing locations yet.").doesNotContain("Unable to load");
        assertThat(page(FORMS, "billingform", "000").body().text())
                .contains("No billing service types yet.").doesNotContain("Unable to load");
    }

    @Test
    void shouldDeleteAPlace_whenItsButtonIsPressed() throws Exception {
        press(server, submitOf(page("/billing/CA/ON/ManageBillingLocation"), "ManageBillingLocationDelete"), BillingConfigurationPagesJspIntegrationTest::asDoctor);

        verify(configuration).deleteLocation("1234");
        verifyNoMoreInteractions(configuration);
    }

    @Test
    @DisplayName("should delete the chosen style with the button Delete and change it with the button Save")
    void shouldTellTheTwoButtonsApart_onThePageOfTheStyles() throws Exception {
        Document page = page("/admin/manageCSSStyles");
        page.selectFirst("[name=selectedStyle] [value=28]").attr("selected", "selected");
        page.selectFirst("[name=styleName]").val("Changed");
        page.selectFirst("[name=styleText]").text("color:blue;");
        when(styles.delete(28)).thenReturn(true);
        when(styles.change(28, "Changed", "color:blue;")).thenReturn(true);

        Element delete = page.selectFirst("[type=submit][formaction]");
        assertThat(press(server, delete, BillingConfigurationPagesJspIntegrationTest::asDoctor).assertOk().document().select(".alert-success")).hasSize(1);
        verify(styles).delete(28);
        verify(styles, never()).change(any(), any(), any());

        Element save = page.selectFirst("[type=submit]:not([formaction])");
        assertThat(press(server, save, BillingConfigurationPagesJspIntegrationTest::asDoctor).assertOk().document().select(".alert-success")).hasSize(1);
        verify(styles).change(28, "Changed", "color:blue;");
        verify(styles).delete(28);
    }

    @Test
    void shouldKeepWhatWasTyped_whenAStyleIsRefused() throws Exception {
        Document page = page("/admin/manageCSSStyles");
        page.selectFirst("[name=styleName]").val("FAKE <style>");
        page.selectFirst("[name=styleText]").text("position:fixed;");

        Document answer = press(server, page.selectFirst("[type=submit]:not([formaction])"), BillingConfigurationPagesJspIntegrationTest::asDoctor).assertOk().document();

        assertThat(answer.selectFirst("[name=styleName]").val()).isEqualTo("FAKE <style>");
        assertThat(answer.selectFirst("[name=styleText]").text()).isEqualTo("position:fixed;");
        assertThat(answer.select(".alert-danger")).hasSize(1);
        assertThat(answer.select(".alert-success")).isEmpty();
    }

    @Test
    void shouldSayThatTheNameIsMissing_whenAStyleHasNone() throws Exception {
        Document page = page("/admin/manageCSSStyles");
        page.selectFirst("[name=styleText]").text("color:blue;");

        Document answer = press(server, page.selectFirst("[type=submit]:not([formaction])"), BillingConfigurationPagesJspIntegrationTest::asDoctor)
                .assertOk().document();

        assertThat(answer.select(".alert-danger li")).hasSize(1);
        verify(styles, never()).add(any(), any());
    }

    private static Element submitOf(Document page, String address) {
        return page.forms().stream().filter(form -> form.attr("action").endsWith("/" + address)).findFirst().orElseThrow()
                .elements().stream().filter(element -> element.attr("type").equals("submit")).findFirst().orElseThrow();
    }

    private static Document page(String address, String... parameters) throws Exception {
        JspRenderServer.Request request = server.open(address);
        for (int i = 0; i < parameters.length; i += 2) {
            request.parameter(parameters[i], parameters[i + 1]);
        }
        return request.render(BillingConfigurationPagesJspIntegrationTest::asDoctor).assertOk().document();
    }

    private static void asDoctor(HttpServletRequest request) {
        request.getSession().setAttribute("userrole", "doctor");
    }
}
