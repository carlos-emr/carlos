/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.assertj.core.api.InstanceOfAssertFactories;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.billings.ca.bc.data.ServiceCodeAssociation;
import io.github.carlos_emr.carlos.billings.ca.bc.service.ServiceCodeAssociationService;
import io.github.carlos_emr.carlos.commn.dao.QueryPage;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.support.ClinicSettings;

/** The clinic has the service codes 00100 and 11000 and the diagnoses 250 and 401; 00100 comes with 250. */
@DisplayName("ServiceCodeAssociationController")
@Tag("unit")
@Tag("billing")
class ServiceCodeAssociationControllerUnitTest {

    private static final String BC = "/billing/CA/BC/";
    private static final String TO_LIST = BC + "showServiceCodeAssocs";
    private static final String TO_TRAY_FEES = BC + "supServiceCodeAssocAction";
    private static final String CODE = "00100";
    private static final String OTHER_CODE = "11000";
    private static final ServiceCodeAssociation STORED = new ServiceCodeAssociation(CODE, List.of("250"));

    private final ClinicSettings settings = new ClinicSettings().set("billregion", "BC");
    /** The rights of the user, each as object and level. */
    private final Set<String> held = new HashSet<>(Set.of("_billing:r", "_billing:w", "_admin.billing:w"));
    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final ServiceCodeAssociationService associations = mock(ServiceCodeAssociationService.class);
    private final PageServletFixture pages = PageServletFixture.with(rights, ServiceCodeAssociationController.class,
            () -> new ServiceCodeAssociationController(associations, rights));

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @BeforeEach
    void setUp() {
        when(rights.hasPrivilege(any(), anyString(), anyString(), nullable(String.class))).thenAnswer(
                asked -> held.contains(asked.getArgument(1) + ":" + asked.getArgument(2)));
        for (String code : List.of(CODE, OTHER_CODE)) {
            when(associations.serviceCodeExists(code)).thenReturn(true);
        }
        for (String code : List.of("250", "401")) {
            when(associations.diagnosisExists(code)).thenReturn(true);
        }
        when(associations.all()).thenReturn(List.of(STORED));
        when(associations.find(anyString())).thenReturn(Optional.empty());
        when(associations.find(CODE)).thenReturn(Optional.of(STORED));
        when(associations.trayFees(anyInt())).thenReturn(new QueryPage<>(List.of(Map.of("id", "7")), 1, 0, 50));
    }

    @AfterEach
    void tearDown() {
        pages.close();
        settings.close();
    }

    private void send(String method, String address, String... parameters) throws Exception {
        request = pages.signedIn(method, BC + address);
        for (int i = 0; i < parameters.length; i += 2) {
            request.addParameter(parameters[i], parameters[i + 1]);
        }
        response = pages.send(request);
    }

    private void assertPage(String page) {
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/billing/CA/BC/" + page + ".jsp");
    }

    private void assertEditor(String mode, ServiceCodeAssociation shown, String... errors) {
        assertPage("dxcode_svccode_assoc");
        assertThat(request.getAttribute("mode")).isEqualTo(mode);
        assertThat(request.getAttribute("serviceCodeAssociation")).isEqualTo(shown);
        assertErrors(errors);
    }

    private void assertErrors(String... errors) {
        Object shown = request.getAttribute("actionErrors");
        if (errors.length == 0) {
            assertThat(shown).satisfiesAnyOf(none -> assertThat(none).isNull(),
                    empty -> assertThat(empty).asInstanceOf(InstanceOfAssertFactories.LIST).isEmpty());
        } else {
            assertThat(shown).asInstanceOf(InstanceOfAssertFactories.list(String.class)).containsExactly(errors);
        }
    }

    private void assertNothingSaved() {
        verify(associations, never()).add(any());
        verify(associations, never()).replace(any());
        verify(associations, never()).remove(any());
        verify(associations, never()).saveTrayFee(any(), any());
        verify(associations, never()).removeTrayFee(anyInt());
    }

    @ParameterizedTest
    @CsvSource({"GET, showServiceCodeAssocs, r", "GET, editServiceCodeAssocAction, w", "POST, associateCodesAction, w",
            "POST, saveAssocAction, w", "POST, deleteServiceCodeAssoc, w", "GET, supServiceCodeAssocAction, w",
            "POST, supServiceCodeAssocSave, w", "POST, supServiceCodeAssocDelete, w"})
    void shouldRefuse_withoutTheRightToBill(String method, String address, String level) throws Exception {
        held.remove("_billing:" + level);

        send(method, address, "svcCode", CODE, "xml_other1", CODE, "primaryCode", CODE, "secondaryCode", OTHER_CODE, "id", "7");

        assertThat(response.getStatus()).isEqualTo(403);
        verifyNoInteractions(associations);
    }

    @ParameterizedTest
    @ValueSource(strings = {"associateCodesAction", "saveAssocAction", "deleteServiceCodeAssoc", "supServiceCodeAssocSave",
            "supServiceCodeAssocDelete"})
    void shouldChangeNothing_withoutPost(String address) throws Exception {
        for (String method : List.of("GET", "HEAD")) {
            send(method, address, "svcCode", CODE, "xml_other1", CODE, "primaryCode", CODE, "secondaryCode", OTHER_CODE, "id", "7");
            assertThat(response.getStatus()).as(method).isEqualTo(405);
        }
        verifyNoInteractions(associations);
    }

    @Test
    void shouldListTheServiceCodes_withTheirDiagnoses() throws Exception {
        send("GET", "showServiceCodeAssocs");

        assertPage("manageSVCDXAssoc");
        assertThat(request.getAttribute("assocs")).isEqualTo(List.of(STORED));
    }

    @Test
    void shouldOpenTheAssociation_whenItsServiceCodeIsNamed() throws Exception {
        send("GET", "editServiceCodeAssocAction", "svcCode", " 00100 ");

        assertEditor("edit", STORED);
    }

    /** "Create New Association" names no code, and a code whose diagnoses were removed meanwhile is a new one. */
    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "11000"})
    void shouldOpenAnEmptyEditor_whenTheCodeHasNoDiagnoses(String svcCode) throws Exception {
        send("GET", "editServiceCodeAssocAction", "svcCode", svcCode);
        assertEditor("", new ServiceCodeAssociation("", List.of()));

        send("GET", "editServiceCodeAssocAction");
        assertEditor("", new ServiceCodeAssociation("", List.of()));
    }

    /** Old versions of CARLOS could store diagnoses without a service code; "Create New Association" must not open them. */
    @ParameterizedTest
    @ValueSource(strings = {"", "  "})
    void shouldNotOpenDiagnosesWithoutACode_whenANewAssociationIsMade(String svcCode) throws Exception {
        when(associations.find("")).thenReturn(Optional.of(new ServiceCodeAssociation("", List.of("780"))));

        send("GET", "editServiceCodeAssocAction", "svcCode", svcCode);

        assertEditor("", new ServiceCodeAssociation("", List.of()));
    }

    @Test
    void shouldReplaceTheDiagnoses_whenAnAssociationWasEdited() throws Exception {
        send("POST", "associateCodesAction", "mode", "edit", "xml_other1", " 00100 ", "xml_diagnostic_detail1", " 401 ",
                "xml_diagnostic_detail2", "", "xml_diagnostic_detail3", "250");

        verify(associations).replace(new ServiceCodeAssociation(CODE, List.of("401", "250")));
        verify(associations, never()).add(any());
        assertThat(response.getRedirectedUrl()).endsWith(TO_LIST);
    }

    @Test
    void shouldAddTheDiagnoses_whenTheAssociationIsNew() throws Exception {
        send("POST", "associateCodesAction", "mode", "", "xml_other1", OTHER_CODE, "xml_diagnostic_detail1", "250",
                "xml_diagnostic_detail2", "401");

        verify(associations).add(new ServiceCodeAssociation(OTHER_CODE, List.of("250", "401")));
        assertThat(response.getRedirectedUrl()).endsWith(TO_LIST);
    }

    /** As a program of a clinic sends it that names the values itself. */
    @Test
    void shouldSaveTheAssociation_fromAProgramThatNamesTheValues() throws Exception {
        send("POST", "associateCodesAction", "svcAssoc.serviceCode", OTHER_CODE, "svcAssoc.dxCodes", "250",
                "svcAssoc.dxCodes", "401");
        verify(associations).add(new ServiceCodeAssociation(OTHER_CODE, List.of("250", "401")));
        assertThat(response.getRedirectedUrl()).endsWith(TO_LIST);

        send("POST", "associateCodesAction", "mode", "edit", "svcAssoc.serviceCode", CODE, "svcAssoc.dxCodes", "401");
        verify(associations).replace(new ServiceCodeAssociation(CODE, List.of("401")));
    }

    /** One value is one diagnosis: a comma does not divide it, and an empty one is no diagnosis. */
    @ParameterizedTest
    @ValueSource(strings = {"250,401", ""})
    void shouldRefuseTheAssociation_whenAProgramNamesADiagnosisThatDoesNotExist(String dxCode) throws Exception {
        send("POST", "associateCodesAction", "mode", "edit", "svcAssoc.serviceCode", CODE, "svcAssoc.dxCodes", dxCode);

        assertEditor("edit", new ServiceCodeAssociation(CODE, List.of(dxCode)),
                "Diagnostic code: " + dxCode + " doesn't exist in database");
        assertNothingSaved();
    }

    @Test
    void shouldChangeNothing_whenAProgramNamesNoDiagnosis() throws Exception {
        send("POST", "associateCodesAction", "mode", "edit", "svcAssoc.serviceCode", CODE);

        assertThat(response.getRedirectedUrl()).endsWith(TO_LIST);
        assertNothingSaved();
    }

    @Test
    void shouldAnswerWithTheList_underTheOtherAddress() throws Exception {
        send("POST", "saveAssocAction", "mode", "edit", "xml_other1", CODE, "xml_diagnostic_detail1", "401");

        verify(associations).replace(new ServiceCodeAssociation(CODE, List.of("401")));
        assertPage("manageSVCDXAssoc");
        assertThat(request.getAttribute("assocs")).isEqualTo(List.of(STORED));
    }

    @ParameterizedTest
    @ValueSource(strings = {"associateCodesAction", "saveAssocAction"})
    void shouldShowTheEditorAgain_whenACodeIsRefused(String address) throws Exception {
        send("POST", address, "mode", "", "xml_other1", "   ", "xml_diagnostic_detail1", "250");
        assertEditor("", new ServiceCodeAssociation("", List.of("250")), "Service code:  doesn't exist in database");

        send("POST", address, "mode", "", "xml_other1", CODE, "xml_diagnostic_detail1", "401");
        assertPage("dxcode_svccode_assoc");
        assertThat(request.getAttribute("serviceCodeAssociation")).isEqualTo(new ServiceCodeAssociation(CODE, List.of("401")));
        assertThat(request.getAttribute("actionErrors")).asInstanceOf(InstanceOfAssertFactories.LIST).hasSize(1);

        send("POST", address, "mode", "edit", "xml_other1", "<b>1</b>", "xml_diagnostic_detail1", "Z0000");
        assertEditor("edit", new ServiceCodeAssociation("<b>1</b>", List.of("Z0000")),
                "Service code: <b>1</b> doesn't exist in database", "Diagnostic code: Z0000 doesn't exist in database");

        assertNothingSaved();
    }

    @Test
    void shouldRemoveTheDiagnoses_ofTheNamedCodeOnly() throws Exception {
        send("POST", "deleteServiceCodeAssoc", "svcCode", CODE);
        verify(associations).remove(CODE);
        assertThat(response.getRedirectedUrl()).endsWith(TO_LIST);

        send("POST", "deleteServiceCodeAssoc");
        assertThat(response.getStatus()).isEqualTo(400);
    }

    @Test
    void shouldListTheTrayFees_forAUserWhoMayBill() throws Exception {
        held.remove("_admin.billing:w");

        send("GET", "supServiceCodeAssocAction", "tablePage", "3");

        assertPage("billingSVCTrayAssoc");
        verify(associations).trayFees(3);
        assertThat(request.getAttribute("list")).isEqualTo(List.of(Map.of("id", "7")));
        assertThat(request.getAttribute("serverTableAction")).asString().endsWith(TO_TRAY_FEES);
        assertThat(request.getAttribute("serverTableParameters")).isEqualTo(Map.of());
    }

    @ParameterizedTest
    @CsvSource({"tablePage, -1", "tablePage, x", "actionMode, edit", "actionMode, delete"})
    void shouldRefuseTheListOfTrayFees_forAValueThatItDoesNotTake(String name, String value) throws Exception {
        send("GET", "supServiceCodeAssocAction", name, value);

        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(associations);
    }

    @ParameterizedTest
    @ValueSource(strings = {"_admin", "_admin.billing"})
    void shouldChangeTrayFees_onlyForAnAdministrator(String administration) throws Exception {
        held.remove("_admin.billing:w");
        for (String address : List.of("supServiceCodeAssocSave", "supServiceCodeAssocDelete")) {
            send("POST", address, "primaryCode", CODE, "secondaryCode", OTHER_CODE, "id", "7");
            assertThat(response.getStatus()).as(address).isEqualTo(403);
        }
        assertNothingSaved();

        held.add(administration + ":w");
        send("POST", "supServiceCodeAssocSave", "primaryCode", CODE, "secondaryCode", OTHER_CODE);
        verify(associations).saveTrayFee(CODE, OTHER_CODE);
        assertThat(response.getRedirectedUrl()).endsWith(TO_TRAY_FEES);
        send("POST", "supServiceCodeAssocDelete", "id", "7");
        verify(associations).removeTrayFee(7);
        assertThat(response.getRedirectedUrl()).endsWith(TO_TRAY_FEES);
    }

    @ParameterizedTest
    @CsvSource({"99999, 11000, Service code: 99999 doesn't exist in database",
            "00100, 99999, Service code: 99999 doesn't exist in database"})
    void shouldNameTheRefusedCode_aboveTheTrayFees(String procedure, String trayFee, String message) throws Exception {
        send("POST", "supServiceCodeAssocSave", "primaryCode", procedure, "secondaryCode", trayFee);

        assertPage("billingSVCTrayAssoc");
        assertErrors(message);
        assertThat(request.getAttribute("list")).isEqualTo(List.of(Map.of("id", "7")));
        assertThat(request.getAttribute("primaryCode")).isEqualTo(procedure);
        assertThat(request.getAttribute("secondaryCode")).isEqualTo(trayFee);
        assertNothingSaved();
    }

    @Test
    void shouldAskForBothCodes_whenNoneWasTyped() throws Exception {
        send("POST", "supServiceCodeAssocSave", "primaryCode", "");

        assertPage("billingSVCTrayAssoc");
        assertThat(request.getAttribute("actionErrors")).asInstanceOf(InstanceOfAssertFactories.LIST).hasSize(2);
        assertNothingSaved();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "bad", "7;x"})
    void shouldRemoveNoTrayFee_whenTheNumberCannotBeRead(String id) throws Exception {
        send("POST", "supServiceCodeAssocDelete", "id", id);

        assertThat(response.getStatus()).isEqualTo(400);
        assertNothingSaved();
    }
}
