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
package io.github.carlos_emr.carlos.demographic;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import java.util.concurrent.atomic.AtomicReference;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.model.Program;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider;
import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.server.ResponseStatusException;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Labels and the printed sheet of a patient: who may have them, the templates and the chosen printer. */
@Tag("unit")
class PatientLabelControllerUnitTest extends CarlosUnitTestBase {
    enum Route {
        DEMOGRAPHIC(PatientLabelController::printPatientLabel),
        ADDRESS(PatientLabelController::printAddressLabel),
        CHART(PatientLabelController::printChartLabel),
        CLIENT_LAB(PatientLabelController::printClientLabLabel);

        private final Handler handler;
        Route(Handler handler) { this.handler = handler; }
    }

    @FunctionalInterface
    interface Handler {
        void print(PatientLabelController controller, HttpServletRequest request, HttpServletResponse response,
                LoggedInInfo user) throws IOException;
    }

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private SecurityInfoManager security;
    private UserPropertyDAO preferences;
    private ProgramManager2 programs;
    private LoggedInInfo loggedInInfo;
    private PatientLabelController controller;
    private MockedStatic<DemographicLabelPdf> pdf;

    @BeforeEach
    void setUp() {
        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();
        request.setParameter("demographic_no", "12345");
        security = mock(SecurityInfoManager.class);
        preferences = mock(UserPropertyDAO.class);
        programs = mock(ProgramManager2.class);
        loggedInInfo = mock(LoggedInInfo.class);
        Provider provider = mock(Provider.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        when(loggedInInfo.getLoggedInProvider()).thenReturn(provider);
        when(provider.getProviderNo()).thenReturn("999998");
        // Answer as SecurityInfoManager does: it refuses any patient number that is not already
        // canonical (#6958), so a test that hands it an unvalidated identifier sees that refusal.
        when(security.hasPrivilege(eq(loggedInInfo), eq("_demographic"), eq("r"), any()))
                .thenAnswer(invocation -> {
                    String patient = invocation.getArgument(3);
                    return patient == null || PatientRecordAccess.canonicalizePositiveDemographicNo(patient) != null;
                });
        controller = new PatientLabelController(
                new PatientLabelLoader(preferences),
                programs,
                security,
                mock(DemographicLabelPrintSettingViewModelAssembler.class),
                mock(DemographicPrintLabelSheetViewModelAssembler.class),
                mock(DemographicPdfLabelViewModelAssembler.class));
        pdf = mockStatic(DemographicLabelPdf.class);
    }

    @AfterEach
    void tearDown() {
        if (pdf != null) pdf.close();
    }

    @ParameterizedTest @EnumSource(Route.class)
    void shouldRejectPatientDenial_beforeLoadingLabel(Route route) {
        when(security.hasPrivilege(loggedInInfo, "_demographic", "r", "12345"))
                .thenReturn(false);
        assertThrows(SecurityException.class, () -> print(route));
        assertNoLabelAccess();
    }

    @ParameterizedTest @EnumSource(Route.class)
    void shouldCheckChartReadBeforePatientRead_forCanonicalPatient(Route route) throws Exception {
        assertRendered(route, null);
        InOrder order = inOrder(security);
        order.verify(security).hasPrivilege(loggedInInfo, "_demographic", "r", null);
        order.verify(security).hasPrivilege(loggedInInfo, "_demographic", "r", "12345");
    }

    static Stream<Arguments> invalidIds() {
        // The HIN-shaped values are what the installed phi-in-error-pages check sends; the
        // padded and signed spellings are aliases JDBC would match to patient 12345.
        return Arrays.stream(Route.values()).flatMap(route ->
                Stream.of(null, "", "abc", "0", "-1", "2147483648", "1000000000x", "9999999999x", "1 OR 1=1",
                                "0012345", "+12345", " 12345", "12345 ", "12345,1")
                        .map(id -> Arguments.of(route, id)));
    }

    @ParameterizedTest @MethodSource("invalidIds")
    void shouldReturnBadRequest_whenPatientIdInvalid(Route route, String id) throws Exception {
        if (id == null) request.removeParameter("demographic_no");
        else request.setParameter("demographic_no", id);
        print(route);
        assertThat(response.getStatus()).isEqualTo(400);
        // Only the chart-wide check ran: no patient, valid or aliased, was looked up.
        verify(security).hasPrivilege(loggedInInfo, "_demographic", "r", null);
        verify(security, never()).hasPrivilege(eq(loggedInInfo), eq("_demographic"), eq("r"), notNull());
        assertNoLabelAccess();
    }

    static Stream<Arguments> deniedInvalidIds() {
        return Arrays.stream(Route.values()).flatMap(route ->
                Stream.of(null, "invalid").map(id -> Arguments.of(route, id)));
    }

    @ParameterizedTest @MethodSource("deniedInvalidIds")
    void shouldDenyAccessBeforeValidation_whenUnauthorizedIdentifierInvalid(Route route, String id) {
        if (id == null) request.removeParameter("demographic_no");
        else request.setParameter("demographic_no", id);
        when(security.hasPrivilege(eq(loggedInInfo), eq("_demographic"), eq("r"), any()))
                .thenReturn(false);
        assertThrows(SecurityException.class, () -> print(route));
        assertThat(response.getErrorMessage()).isNull();
        assertNoLabelAccess();
    }

    @ParameterizedTest @EnumSource(Route.class)
    void shouldRenderWithoutAutomaticPrinting_whenStoredPreferencesNull(Route route) throws Exception {
        when(preferences.getProp(eq("999998"), anyString())).thenReturn(new UserProperty());
        assertRendered(route, null);
    }

    @ParameterizedTest @EnumSource(Route.class)
    void shouldKeepPrintDialog_whenSilentPreferenceNull(Route route) throws Exception {
        stubPreferences(null);
        assertRendered(route, false);
    }

    @ParameterizedTest @EnumSource(Route.class)
    void shouldEnableSilentPrinting_whenPreferenceYes(Route route) throws Exception {
        stubPreferences("yes");
        assertRendered(route, true);
    }

    @ParameterizedTest @EnumSource(Route.class)
    void shouldUseBundledTemplate_whenOverridePathRejected(Route route) throws Exception {
        try (MockedStatic<PathValidationUtils> paths = mockStatic(PathValidationUtils.class)) {
            paths.when(() -> PathValidationUtils.resolveTrustedPath(any(File.class)))
                    .thenThrow(new SecurityException("Invalid override path"));
            assertRendered(route, null);
        }
    }

    @ParameterizedTest @EnumSource(Route.class)
    void shouldUseBundledTemplate_whenOverrideCannotBeOpened(Route route, @TempDir Path directory)
            throws Exception {
        try (MockedStatic<PathValidationUtils> paths = mockStatic(PathValidationUtils.class)) {
            // An existing directory passes File.exists(), but cannot be opened as a template.
            paths.when(() -> PathValidationUtils.resolveTrustedPath(any(File.class)))
                    .thenReturn(directory.toFile());
            assertRendered(route, null);
        }
    }

    private void print(Route route) throws IOException {
        route.handler.print(controller, request, response, loggedInInfo);
    }

    private void stubPreferences(String silentValue) {
        // Each action reads its printer first and its silent-print flag second.
        UserProperty printer = new UserProperty();
        printer.setValue("Test printer");
        UserProperty silent = new UserProperty();
        silent.setValue(silentValue);
        when(preferences.getProp(eq("999998"), anyString())).thenReturn(printer, silent);
    }

    private void assertRendered(Route route, Boolean silent) throws Exception {
        pdf.when(() -> DemographicLabelPdf.write(eq(request), eq(response), anyMap(), any(), any()))
                .thenAnswer(invocation -> {
                    Map<String, Object> parameters = invocation.getArgument(2);
                    assertThat(parameters).containsEntry("demo", "12345");
                    try (InputStream template = invocation.getArgument(3)) {
                        assertThat(template).isNotNull();
                    }
                    String javascript = invocation.getArgument(4);
                    if (silent == null) assertThat(javascript).isNull();
                    else {
                        assertThat(javascript).contains("this.print(params)", "params.printerName='Test\\x20printe\\x72';");
                        if (silent) assertThat(javascript).contains("interactionLevel.silent");
                        else assertThat(javascript).doesNotContain("interactionLevel.silent");
                    }
                    return null;
                });
        print(route);
        assertThat(response.getStatus()).isEqualTo(200);
        pdf.verify(() -> DemographicLabelPdf.write(eq(request), eq(response), anyMap(), any(), any()));
    }

    @Test
    void shouldPrintTheLabelOfTheClinic_whenItIsNamed() throws Exception {
        request.setParameter("labelName", "SexualHealthClinicLabel");
        AtomicReference<String> template = new AtomicReference<>();
        pdf.when(() -> DemographicLabelPdf.write(any(), any(), anyMap(), any(), any())).thenAnswer(invocation -> {
            try (InputStream file = invocation.getArgument(3)) {
                template.set(new String(file.readAllBytes(), StandardCharsets.UTF_8));
            }
            return null;
        });

        print(Route.CHART);

        try (InputStream expected = getClass().getResourceAsStream("/oscar/oscarDemographic/SexualHealthClinicLabel.xml")) {
            assertThat(template.get()).isEqualTo(new String(expected.readAllBytes(), StandardCharsets.UTF_8));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "Chartlabel.xml", "../label"})
    void shouldRefuse_forALabelThatDoesNotExist(String name) {
        request.setParameter("labelName", name);

        assertThatThrownBy(() -> print(Route.CHART)).isInstanceOf(ResponseStatusException.class)
                .extracting("statusCode.value").isEqualTo(400);

        assertNoLabelAccess();
    }

    @Test
    void shouldNameTheProgramOfTheUser_onTheChartLabel() throws Exception {
        ProgramProvider membership = new ProgramProvider();
        membership.setProgramId(5L);
        Program program = new Program();
        program.setName("FAKE Program");
        when(programs.getCurrentProgramInDomain(loggedInInfo, "999998")).thenReturn(membership);
        when(programs.getProgram(loggedInInfo, 5)).thenReturn(program);

        print(Route.CHART);

        assertThat(printedValues()).containsEntry("program", "FAKE Program");
    }

    @Test
    void shouldLeaveTheProgramOpen_forAUserWithoutOne() throws Exception {
        print(Route.CHART);

        assertThat(printedValues()).containsEntry("program", "N/A");
    }

    @ParameterizedTest
    @CsvSource(nullValues = "absent", value = {"77, clinic.xml, 77", "77, '', absent", "'', clinic.xml, absent", "absent, clinic.xml, absent"})
    void shouldPrintForTheAppointment_onlyWithATemplateOfTheClinic(String appointment, String template, String printed)
            throws Exception {
        if (appointment != null) request.setParameter("appointment_no", appointment);
        CarlosProperties settings = mock(CarlosProperties.class);
        when(settings.getProperty("pdfLabelApptProvider", "")).thenReturn(template);
        when(settings.getProperty(eq("pdfLabelMRP"), anyString())).thenReturn("absent.xml");
        when(settings.getProperty("pdfLabelApptProvider")).thenReturn(template);
        try (MockedStatic<CarlosProperties> properties = mockStatic(CarlosProperties.class)) {
            properties.when(CarlosProperties::getInstance).thenReturn(settings);
            print(Route.DEMOGRAPHIC);
        }

        assertThat(printedValues().get("appt")).isEqualTo(printed);
    }

    private Map<String, Object> printedValues() {
        ArgumentCaptor<Map<String, Object>> values = ArgumentCaptor.captor();
        pdf.verify(() -> DemographicLabelPdf.write(any(), any(), values.capture(), any(), any()));
        return values.getValue();
    }

    @ParameterizedTest
    @CsvSource({"/demographic/ViewPrintDemoLabel, printDemoLabel", "/demographic/ViewPrintAddressLabel, printAddressLabel",
            "/demographic/ViewPrintDemoChartLabel, printDemoChartLabel",
            "/demographic/ViewPrintClientLabLabel, printClientLabLabel"})
    void shouldRecordThatTheRecordWasRead_whenAWindowOpens(String address, String page) throws Exception {
        try (PageServletFixture pages = PageServletFixture.with(security, PatientLabelController.class, () -> controller)) {
            when(security.hasPrivilege(any(), eq("_demographic"), eq("r"), isNull())).thenReturn(true);
            when(security.hasPrivilege(any(), eq("_demographic"), eq("r"), eq("12345"))).thenReturn(true);
            when(security.isAllowedAccessToPatientRecord(any(), eq(12345))).thenReturn(true);
            MockHttpServletRequest opened = pages.signedIn("GET", address);
            opened.setParameter("demographic_no", "12345");

            assertThat(pages.send(opened).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/demographic/" + page + ".jsp");
            assertThat(opened.getAttribute("page")).isInstanceOf(PatientLabelViewModel.class);

            logActionMock.verify(() -> LogAction.addLog(LoggedInInfo.getLoggedInInfoFromSession(opened).getLoggedInProviderNo(),
                    LogConst.READ, LogConst.CON_DEMOGRAPHIC, "12345", opened.getRemoteAddr(), "12345"));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"/demographic/ViewPrintDemoLabel", "/demographic/ViewPrintAddressLabel",
            "/demographic/ViewPrintDemoChartLabel", "/demographic/ViewPrintClientLabLabel"})
    void shouldNotRecordRead_whenPatientPrivilegeDenied(String address) throws Exception {
        try (PageServletFixture pages = PageServletFixture.with(security, PatientLabelController.class, () -> controller)) {
            when(security.hasPrivilege(any(), eq("_demographic"), eq("r"), isNull())).thenReturn(true);
            when(security.hasPrivilege(any(), eq("_demographic"), eq("r"), eq("12345"))).thenReturn(false);
            MockHttpServletRequest opened = pages.signedIn("GET", address);
            opened.setParameter("demographic_no", "12345");

            assertThat(pages.send(opened).getStatus()).isEqualTo(403);

            logActionMock.verifyNoInteractions();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"/demographic/ViewPrintDemoLabel", "/demographic/ViewPrintAddressLabel",
            "/demographic/ViewPrintDemoChartLabel", "/demographic/ViewPrintClientLabLabel"})
    void shouldNotRecordRead_whenPatientRecordLocked(String address) throws Exception {
        try (PageServletFixture pages = PageServletFixture.with(security, PatientLabelController.class, () -> controller)) {
            when(security.hasPrivilege(any(), eq("_demographic"), eq("r"), isNull())).thenReturn(true);
            when(security.hasPrivilege(any(), eq("_demographic"), eq("r"), eq("12345"))).thenReturn(true);
            when(security.isAllowedAccessToPatientRecord(any(), eq(12345))).thenReturn(false);
            MockHttpServletRequest opened = pages.signedIn("GET", address);
            opened.setParameter("demographic_no", "12345");

            assertThat(pages.send(opened).getStatus()).isEqualTo(403);

            logActionMock.verifyNoInteractions();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"/demographic/ViewPrintDemoLabel", "/demographic/ViewPrintAddressLabel",
            "/demographic/ViewPrintDemoChartLabel", "/demographic/ViewPrintClientLabLabel"})
    void shouldNotRecordRead_whenWindowPatientIdInvalid(String address) throws Exception {
        try (PageServletFixture pages = PageServletFixture.with(security, PatientLabelController.class, () -> controller)) {
            when(security.hasPrivilege(any(), eq("_demographic"), eq("r"), isNull())).thenReturn(true);
            for (String invalid : new String[] {"", "0", "-1", "0012345", "invalid"}) {
                MockHttpServletRequest opened = pages.signedIn("GET", address);
                opened.setParameter("demographic_no", invalid);

                assertThat(pages.send(opened).getStatus()).as("[%s %s]", address, invalid).isEqualTo(400);
            }

            logActionMock.verifyNoInteractions();
        }
    }

    @Test
    void shouldPopulateEnvelopeViewModel_whenPreferencesNull() throws Exception {
        when(preferences.getProp(eq("999998"), anyString())).thenReturn(new UserProperty());
        try (PageServletFixture pages = PageServletFixture.with(security, PatientLabelController.class, () -> controller)) {
            when(security.hasPrivilege(any(), eq("_demographic"), eq("r"), isNull())).thenReturn(true);
            MockHttpServletRequest opened = pages.signedIn("GET", "/demographic/ViewPrintEnvelope");
            opened.setParameter("demos", "1,2");

            assertThat(pages.send(opened).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/demographic/printEnvelope.jsp");
            PatientLabelViewModel model = (PatientLabelViewModel) opened.getAttribute("page");
            assertThat(model.hasDefaultPrinter()).isFalse();
            assertThat(model.defaultPrinterName()).isEmpty();
            assertThat(model.silentPrint()).isFalse();
            assertThat(model.pdfUrl()).isEqualTo("/report/GenerateEnvelopes?demos=1%2C2");
            logActionMock.verifyNoInteractions();
        }
    }

    @Test
    void shouldIncludeLabelNameInChartLabelUrl_whenProvided() throws Exception {
        try (PageServletFixture pages = PageServletFixture.with(security, PatientLabelController.class, () -> controller)) {
            when(security.hasPrivilege(any(), eq("_demographic"), eq("r"), isNull())).thenReturn(true);
            when(security.hasPrivilege(any(), eq("_demographic"), eq("r"), eq("12345"))).thenReturn(true);
            when(security.isAllowedAccessToPatientRecord(any(), eq(12345))).thenReturn(true);
            MockHttpServletRequest opened = pages.signedIn("GET", "/demographic/ViewPrintDemoChartLabel");
            opened.setParameter("demographic_no", "12345");
            opened.setParameter("labelName", "SexualHealthClinicLabel");

            assertThat(pages.send(opened).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/demographic/printDemoChartLabel.jsp");
            PatientLabelViewModel model = (PatientLabelViewModel) opened.getAttribute("page");
            assertThat(model.pdfUrl()).isEqualTo("printDemoChartLabelAction?demographic_no=12345&labelName=SexualHealthClinicLabel");
        }
    }

    @Test
    void shouldPopulateLabelPrinterSettings_whenConfigured() throws Exception {
        stubPreferences("yes");
        try (PageServletFixture pages = PageServletFixture.with(security, PatientLabelController.class, () -> controller)) {
            when(security.hasPrivilege(any(), eq("_demographic"), eq("r"), isNull())).thenReturn(true);
            when(security.hasPrivilege(any(), eq("_demographic"), eq("r"), eq("12345"))).thenReturn(true);
            when(security.isAllowedAccessToPatientRecord(any(), eq(12345))).thenReturn(true);
            MockHttpServletRequest opened = pages.signedIn("GET", "/demographic/ViewPrintDemoLabel");
            opened.setParameter("demographic_no", "12345");
            opened.setParameter("appointment_no", "77");

            assertThat(pages.send(opened).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/demographic/printDemoLabel.jsp");
            PatientLabelViewModel model = (PatientLabelViewModel) opened.getAttribute("page");
            assertThat(model.hasDefaultPrinter()).isTrue();
            assertThat(model.defaultPrinterName()).isEqualTo("Test printer");
            assertThat(model.silentPrint()).isTrue();
            assertThat(model.pdfUrl()).isEqualTo("printDemoLabelAction?demographic_no=12345&appointment_no=77");
        }
    }

    @Test
    void shouldAskForReadingPatients_forEveryPage() {
        for (String handler : List.of("showPatientLabel", "showAddressLabel", "showChartLabel", "showClientLabLabel",
                "showEnvelope", "printPatientLabel", "printAddressLabel", "printChartLabel", "printClientLabLabel",
                "askForLabelSheet", "showLabelSheet")) {
            DeclaredRights.assertNeeds(controller, handler, "r", "_demographic");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"00123", "+123", " 123", "42,_demographic"})
    void shouldRefuseThePatientSheet_forAnotherSpellingOfAPatient(String alias) {
        // The record itself is open, so only the spelling can be the reason.
        when(security.isAllowedAccessToPatientRecord(any(), anyInt())).thenReturn(true);
        request.setParameter("demographic_no", alias);

        assertThrows(SecurityException.class,
                () -> controller.showPatientSheet(request, loggedInInfo, new org.springframework.ui.ExtendedModelMap()));

        verify(security, never()).isAllowedAccessToPatientRecord(any(), anyInt());
    }

    @Test
    void shouldShowThePatientSheet_unlessTheRecordIsClosed() {
        when(security.isAllowedAccessToPatientRecord(loggedInInfo, 12345)).thenReturn(true, false);

        assertThat(controller.showPatientSheet(request, loggedInInfo, new org.springframework.ui.ExtendedModelMap()))
                .isEqualTo("demographic/demographicpdflabel");
        assertThatThrownBy(() -> controller.showPatientSheet(request, loggedInInfo, new org.springframework.ui.ExtendedModelMap()))
                .isInstanceOf(SecurityException.class)
                .hasMessage("Patient record access denied");
    }

    @Test
    void shouldAskForTheRight_whenThePatientSheetNamesNobody() {
        request.removeParameter("demographic_no");
        assertThat(controller.showPatientSheet(request, loggedInInfo, new org.springframework.ui.ExtendedModelMap()))
                .isEqualTo("demographic/demographicpdflabel");

        when(security.hasPrivilege(loggedInInfo, "_demographic", "r", null)).thenReturn(false);
        assertThatThrownBy(() -> controller.showPatientSheet(request, loggedInInfo, new org.springframework.ui.ExtendedModelMap()))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_demographic)");
    }

    private void assertNoLabelAccess() {
        verifyNoInteractions(preferences, programs);
        pdf.verifyNoInteractions();
    }
}
