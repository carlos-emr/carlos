/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.on.web;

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
        ClinicLocationDao locations = mock(ClinicLocationDao.class);
        ClinicLocation location = new ClinicLocation();
        location.setClinicLocationNo("1234");
        location.setClinicLocationName("Downtown");
        when(locations.findByClinicNo(1)).thenReturn(List.of(location));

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
    }

    @Test
    void shouldAddAForm_withTheFieldsOfThePage() throws Exception {
        Document page = page(FORMS, "billingform", "000");
        page.selectFirst("[name=typeid]").val("Z01");
        when(configuration.add(any(), any(), any(), any())).thenReturn(true);

        assertThat(press(server, page.selectFirst("[name=addForm]"), request -> { }).header("Location"))
                .hasValueSatisfying(address -> assertThat(address).endsWith(FORMS));

        verify(configuration).add(eq("Z01"), any(), any(), eq("no"));
    }

    @Test
    void shouldReplaceTheServiceCodes_ofTheChosenForm() throws Exception {
        press(server, submitOf(page(FORMS, "billingform", "MFP", "reportAction", "servicecode"), "DbManageBillingformService"),
                request -> { });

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
                request -> { });

        ArgumentCaptor<List<CtlDiagCode>> saved = ArgumentCaptor.captor();
        verify(configuration).replaceDiagCodes(eq("MFP"), saved.capture());
        assertThat(saved.getValue()).extracting(CtlDiagCode::getDiagnosticCode).containsExactly("250");
    }

    @Test
    void shouldDeleteThePremium_thatIsTicked() throws Exception {
        Document page = page(FORMS, "billingform", "***");
        page.selectFirst("[name=serviceK130A]").attr("checked", "checked");

        press(server, submitOf(page, "DbManageBillingformPremiumDelete"), request -> { });

        verify(configuration).removePremiumServiceCodes(List.of("K130A"));
    }

    @Test
    void shouldAddAPremium_forACodeThatIsTyped() throws Exception {
        Document page = page(FORMS, "billingform", "***");
        page.selectFirst("[name=service10]").val("Q012A");

        press(server, submitOf(page, "DbManageBillingformPremium"), request -> { });

        ArgumentCaptor<List<CtlBillingServicePremium>> added = ArgumentCaptor.captor();
        verify(configuration).addPremiumServiceCodes(added.capture());
        assertThat(added.getValue()).extracting(CtlBillingServicePremium::getServiceCode).containsExactly("Q012A");
    }

    @Test
    void shouldAddAPlace_withNumberAndDescription() throws Exception {
        Document page = page("/billing/CA/ON/ManageBillingLocation");
        page.selectFirst("[name=location1]").val("1235");
        page.selectFirst("[name=location1desc]").val("Harbour");

        press(server, submitOf(page, "DbManageBillingLocation"), request -> { });

        ArgumentCaptor<List<ClinicLocation>> added = ArgumentCaptor.captor();
        verify(configuration).saveLocations(added.capture());
        assertThat(added.getValue()).extracting(ClinicLocation::getClinicLocationNo, ClinicLocation::getClinicLocationName)
                .containsExactly(tuple("1235", "Harbour"));
    }

    @Test
    void shouldDeleteAPlace_whenItsButtonIsPressed() throws Exception {
        press(server, submitOf(page("/billing/CA/ON/ManageBillingLocation"), "ManageBillingLocationDelete"), request -> { });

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
        assertThat(press(server, delete, request -> { }).assertOk().document().select(".alert-success")).hasSize(1);
        verify(styles).delete(28);
        verify(styles, never()).change(any(), any(), any());

        Element save = page.selectFirst("[type=submit]:not([formaction])");
        assertThat(press(server, save, request -> { }).assertOk().document().select(".alert-success")).hasSize(1);
        verify(styles).change(28, "Changed", "color:blue;");
        verify(styles).delete(28);
    }

    @Test
    void shouldKeepWhatWasTyped_whenAStyleIsRefused() throws Exception {
        Document page = page("/admin/manageCSSStyles");
        page.selectFirst("[name=styleName]").val("FAKE <style>");
        page.selectFirst("[name=styleText]").text("position:fixed;");

        Document answer = press(server, page.selectFirst("[type=submit]:not([formaction])"), request -> { }).assertOk().document();

        assertThat(answer.selectFirst("[name=styleName]").val()).isEqualTo("FAKE <style>");
        assertThat(answer.selectFirst("[name=styleText]").text()).isEqualTo("position:fixed;");
        assertThat(answer.select(".alert-danger")).hasSize(1);
        assertThat(answer.select(".alert-success")).isEmpty();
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
        return request.render(attributes -> { }).assertOk().document();
    }
}
