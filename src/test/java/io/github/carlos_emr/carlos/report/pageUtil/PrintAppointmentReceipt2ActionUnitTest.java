/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.report.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.OscarDocumentCreator;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.ProviderData;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Date;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;

/**
 * The appointment receipt PDF: who may print it, what the receipt is filled with, the language of its labels,
 * and the print script the viewer runs when the provider saved a default printer. The PDF engine itself is
 * replaced by a stand-in that records what it was given, so these tests pin the action's own decisions only.
 * All names and numbers are FAKE.
 *
 * @since 2026-12-06
 */
@Tag("unit")
@Tag("report")
@DisplayName("Printing an appointment receipt")
class PrintAppointmentReceipt2ActionUnitTest extends CarlosUnitTestBase {

    /** The signed-in user: the receipt reads that user's saved printer settings. */
    private static final String PROVIDER_NO = "999998";
    /** The appointment's own provider, a different person: the receipt names that provider. */
    private static final String APPOINTMENT_PROVIDER_NO = "100001";
    private static final String CLASSPATH_PROPERTY = "jasper.reports.compile.class.path";
    private static final byte[] TINY_PDF =
            "%PDF-1.4\n1 0 obj\n<< >>\nendobj\ntrailer\n<< >>\n%%EOF\n".getBytes(StandardCharsets.US_ASCII);
    private static final List<String> LABEL_KEYS = List.of(
            "report.appointmentReceipt.Name", "report.appointmentReceipt.Date", "report.appointmentReceipt.DOB",
            "report.appointmentReceipt.Time", "report.appointmentReceipt.With", "report.appointmentReceipt.Printed");
    private static final String PRINT_START =
            "var params = this.getPrintParams();params.pageHandling=params.constants.handling.none;";

    private final MockServletContext servletContext = new MockServletContext();
    private final MockHttpServletRequest request = new MockHttpServletRequest(servletContext, "GET", "/report/receipt");
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final List<Object[]> fills = new ArrayList<>();

    private SecurityInfoManager security;
    private OscarAppointmentDao appointmentDao;
    private DemographicDao demographicDao;
    private ProviderDataDao providerDao;
    private ClinicDAO clinicDao;
    private UserPropertyDAO propertyDao;
    private Demographic demographic;
    private String classpathBefore;
    private boolean pdfIsReturned = true;

    @BeforeEach
    void setUpReceipt() {
        classpathBefore = System.getProperty(CLASSPATH_PROPERTY);
        servletContext.setAttribute("org.apache.catalina.jsp_classpath", "FAKE-classpath");
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn(PROVIDER_NO);
        request.getSession().setAttribute(LoggedInInfo.class.getName() + ".LOGGED_IN_INFO_KEY", loggedInInfo);
        request.setParameter("appointment_no", "55");

        security = createAndRegisterMock(SecurityInfoManager.class);
        appointmentDao = createAndRegisterMock(OscarAppointmentDao.class);
        demographicDao = createAndRegisterMock(DemographicDao.class);
        providerDao = createAndRegisterMock(ProviderDataDao.class);
        clinicDao = createAndRegisterMock(ClinicDAO.class);
        propertyDao = createAndRegisterMock(UserPropertyDAO.class);

        Appointment appointment = new Appointment();
        appointment.setId(55);
        appointment.setDemographicNo(1234);
        appointment.setProviderNo(APPOINTMENT_PROVIDER_NO);
        appointment.setName("Patient,Fake");
        appointment.setAppointmentDate(Date.valueOf("2026-12-07"));
        appointment.setStartTime(new java.util.Date(0));
        when(appointmentDao.find(55)).thenReturn(appointment);

        demographic = mock(Demographic.class);
        when(demographic.getFormattedDob()).thenReturn("1980-01-02");
        when(demographicDao.getDemographic("1234")).thenReturn(demographic);

        ProviderData provider = new ProviderData();
        provider.setLastName("Fakeson");
        provider.setFirstName("Fiona");
        when(providerDao.findByProviderNo(APPOINTMENT_PROVIDER_NO)).thenReturn(provider);

        Clinic clinic = new Clinic();
        clinic.setClinicName("FAKE Clinic");
        clinic.setClinicAddress("1 Fake Street");
        clinic.setClinicCity("Faketown");
        clinic.setClinicProvince("ON");
        clinic.setClinicPostal("A1A1A1");
        clinic.setClinicPhone("555-0100");
        clinic.setClinicFax("555-0101");
        when(clinicDao.getClinic()).thenReturn(clinic);

        when(security.hasPrivilege(any(), eq("_report"), eq("r"), isNull())).thenReturn(true);
    }

    @AfterEach
    void restoreClasspathProperty() {
        if (classpathBefore == null) {
            System.clearProperty(CLASSPATH_PROPERTY);
        } else {
            System.setProperty(CLASSPATH_PROPERTY, classpathBefore);
        }
    }

    @Test
    @DisplayName("should refuse a provider without the report privilege before reading any record")
    void shouldRefuseTheRequest_whenTheReportPrivilegeIsMissing() {
        when(security.hasPrivilege(any(), eq("_report"), eq("r"), isNull())).thenReturn(false);

        assertThatThrownBy(this::print)
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_report)");

        verifyNoInteractions(appointmentDao, demographicDao, providerDao, clinicDao, propertyDao);
        assertThat(fills).isEmpty();
    }

    @Test
    @DisplayName("should fill the receipt from the appointment, its patient, provider and the clinic")
    void shouldFillTheReceipt_fromTheAppointmentPatientProviderAndClinic() throws Exception {
        assertThat(print()).isEqualTo(ActionSupport.NONE);

        HashMap<String, String> parameters = onlyFill().parameters();
        assertThat(parameters)
                .containsEntry("apptId", "55")
                .containsEntry("apptName", "Patient,Fake")
                .containsEntry("apptDate", "2026-12-07")
                .containsEntry("apptTime", new SimpleDateFormat("HH:mm").format(new java.util.Date(0)))
                .containsEntry("DOB", "1980-01-02")
                .containsEntry("providerName", "Fakeson Fiona")
                .containsEntry("clinicName", "FAKE Clinic")
                .containsEntry("clinicAddress", "1 Fake Street")
                .containsEntry("clinicCity", "Faketown")
                .containsEntry("clinicProvince", "ON")
                .containsEntry("clinicPostal", "A1A1A1")
                .containsEntry("clinicPhone", "555-0100")
                .containsEntry("clinicFax", "555-0101");
        assertThat(parameters.get("printedDateTime")).matches("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}");
        assertThat(onlyFill().docType()).isEqualTo("pdf");
        assertThat(onlyFill().arguments()[3]).as("the receipt template stream").isNotNull();
        assertThat(response.getContentType()).isEqualTo("application/pdf");
        assertThat(response.getHeader("Content-Disposition")).isEqualTo("inline; filename=receipt_.pdf");
        assertThat(response.getContentAsByteArray()).isEqualTo(TINY_PDF);
        assertThat(System.getProperty(CLASSPATH_PROPERTY)).isEqualTo("FAKE-classpath");
    }

    @Test
    @DisplayName("should print an empty date of birth when the appointment's patient has no record")
    void shouldPrintAnEmptyDateOfBirth_whenThePatientRecordIsMissing() throws Exception {
        when(demographicDao.getDemographic("1234")).thenReturn(null);

        assertThat(print()).isEqualTo(ActionSupport.NONE);

        assertThat(onlyFill().parameters()).containsEntry("DOB", "");
        assertEveryLabelIs(Locale.ENGLISH);
    }

    @Test
    @DisplayName("should label the receipt in French for a patient whose official language is French")
    void shouldLabelTheReceiptInFrench_whenThePatientSpeaksFrench() throws Exception {
        when(demographic.getOfficialLanguage()).thenReturn("French");
        request.addPreferredLocale(Locale.ENGLISH);

        assertThat(print()).isEqualTo(ActionSupport.NONE);

        assertEveryLabelIs(Locale.FRENCH);
    }

    @Test
    @DisplayName("should follow the browser's language when the patient is not French")
    void shouldFollowTheBrowserLanguage_whenThePatientIsNotFrench() throws Exception {
        when(demographic.getOfficialLanguage()).thenReturn("English");
        request.addPreferredLocale(Locale.FRENCH);

        assertThat(print()).isEqualTo(ActionSupport.NONE);

        assertEveryLabelIs(Locale.FRENCH);
    }

    @Test
    @DisplayName("should label the receipt in English when neither the patient nor the browser is French")
    void shouldLabelTheReceiptInEnglish_whenNeitherThePatientNorTheBrowserIsFrench() throws Exception {
        when(demographic.getOfficialLanguage()).thenReturn("English");
        request.addPreferredLocale(Locale.ENGLISH);

        assertThat(print()).isEqualTo(ActionSupport.NONE);

        assertEveryLabelIs(Locale.ENGLISH);
    }

    @Test
    @DisplayName("should send no print script when the provider saved no default printer")
    void shouldSendNoPrintScript_whenNoDefaultPrinterIsSaved() throws Exception {
        savePrinter(null, "yes");

        assertThat(print()).isEqualTo(ActionSupport.NONE);

        assertThat(onlyFill().script()).isNull();
    }

    @Test
    @DisplayName("should follow the browser's language when the patient's language is French only in lower case")
    void shouldFollowTheBrowserLanguage_whenThePatientLanguageIsLowerCaseFrench() throws Exception {
        // Current behaviour: only the exact word "French" counts, so "french" falls to the browser's language.
        when(demographic.getOfficialLanguage()).thenReturn("french");
        request.addPreferredLocale(Locale.ENGLISH);

        assertThat(print()).isEqualTo(ActionSupport.NONE);

        assertEveryLabelIs(Locale.ENGLISH);
    }

    @Test
    @DisplayName("should use the Websphere class path when the Tomcat one is not set")
    void shouldUseTheWebsphereClassPath_whenTheTomcatOneIsNotSet() throws Exception {
        servletContext.removeAttribute("org.apache.catalina.jsp_classpath");
        servletContext.setAttribute("com.ibm.websphere.servlet.application.classpath", "FAKE-websphere-classpath");

        assertThat(print()).isEqualTo(ActionSupport.NONE);

        assertThat(System.getProperty(CLASSPATH_PROPERTY)).isEqualTo("FAKE-websphere-classpath");
    }

    @Test
    @DisplayName("should send no print script when the saved printer property has no value")
    void shouldSendNoPrintScript_whenTheSavedPrinterValueIsNull() throws Exception {
        UserProperty property = new UserProperty();
        property.setValue(null);
        when(propertyDao.getProp(PROVIDER_NO, UserProperty.DEFAULT_PRINTER_APPOINTMENT_RECEIPT)).thenReturn(property);

        assertThat(print()).isEqualTo(ActionSupport.NONE);

        assertThat(onlyFill().script()).isNull();
    }

    @Test
    @DisplayName("should send no print script when the saved printer name is empty")
    void shouldSendNoPrintScript_whenTheSavedPrinterNameIsEmpty() throws Exception {
        savePrinter("", "yes");

        assertThat(print()).isEqualTo(ActionSupport.NONE);

        assertThat(onlyFill().script()).isNull();
    }

    @Test
    @DisplayName("should name the saved printer in a print script that asks before printing")
    void shouldNameTheSavedPrinterInTheScript_whenSilentPrintIsNotSaved() throws Exception {
        savePrinter("FAKE-Printer-1", null);

        assertThat(print()).isEqualTo(ActionSupport.NONE);

        assertThat(onlyFill().script())
                .isEqualTo(PRINT_START + "params.printerName='FAKE-Printer-1';this.print(params);");
    }

    @ParameterizedTest
    @CsvSource({"yes,true", "YES,true", "Yes,true", "no,false", "true,false", "on,false", "1,false"})
    @DisplayName("should print without asking only when silent print is saved as yes")
    void shouldPrintWithoutAsking_onlyWhenSilentPrintIsYes(String saved, boolean silent) throws Exception {
        savePrinter("FAKE-Printer-1", saved);

        assertThat(print()).isEqualTo(ActionSupport.NONE);

        String expected = PRINT_START + "params.printerName='FAKE-Printer-1';"
                + (silent ? "params.interactive=params.constants.interactionLevel.silent;" : "")
                + "this.print(params);";
        assertThat(onlyFill().script()).isEqualTo(expected);
    }

    /**
     * KNOWN GAP, recorded so a fix has to change this test on purpose. The printer name is the provider's own
     * saved preference (Preferences, Printers; one provider writes only their own) and it runs as JavaScript
     * in the PDF viewer, so a quote breaks the script (nothing prints) and lets the same provider's own text
     * run in their own viewer. No fix in this change.
     */
    @Test
    @DisplayName("known gap: a quote in the saved printer name is copied into the print script unescaped")
    void shouldCopyAQuoteInThePrinterNameUnescaped_asAKnownGap() throws Exception {
        savePrinter("Fiona's printer", null);

        assertThat(print()).isEqualTo(ActionSupport.NONE);

        assertThat(onlyFill().script())
                .isEqualTo(PRINT_START + "params.printerName='Fiona's printer';this.print(params);");
    }

    @Test
    @DisplayName("should answer a server error and send no PDF when the renderer returns no complete PDF")
    void shouldAnswerAServerError_whenTheRendererReturnsNoPdf() throws Exception {
        pdfIsReturned = false;

        assertThat(print()).isEqualTo(ActionSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(response.getContentAsByteArray()).isEmpty();
        assertThat(response.getContentType()).isNotEqualTo("application/pdf");
    }

    private void savePrinter(String printer, String silent) {
        if (printer != null) {
            UserProperty property = new UserProperty();
            property.setValue(printer);
            when(propertyDao.getProp(PROVIDER_NO, UserProperty.DEFAULT_PRINTER_APPOINTMENT_RECEIPT))
                    .thenReturn(property);
        }
        if (silent != null) {
            UserProperty property = new UserProperty();
            property.setValue(silent);
            when(propertyDao.getProp(PROVIDER_NO, UserProperty.DEFAULT_PRINTER_APPOINTMENT_RECEIPT_SILENT_PRINT))
                    .thenReturn(property);
        }
    }

    private static ResourceBundle labels(Locale locale) {
        return ResourceBundle.getBundle("oscarResources", locale);
    }

    /** All six labels come from the bundle of the language; the languages differ for each, so a mix-up shows. */
    private void assertEveryLabelIs(Locale locale) {
        Locale other = Locale.FRENCH.equals(locale) ? Locale.ENGLISH : Locale.FRENCH;
        // "Date" reads the same in both languages; the other five differ, which is what makes a mix-up visible.
        assertThat(LABEL_KEYS.stream().filter(key -> !labels(locale).getString(key).equals(labels(other).getString(key))))
                .hasSizeGreaterThanOrEqualTo(5);
        for (String key : LABEL_KEYS) {
            assertThat(onlyFill().parameters().get(key)).as(key).isEqualTo(labels(locale).getString(key));
        }
    }

    private Fill onlyFill() {
        assertThat(fills).hasSize(1);
        return new Fill(fills.get(0));
    }

    private String print() throws Exception {
        try (var servlet = mockStatic(ServletActionContext.class);
                var ignored = mockConstruction(OscarDocumentCreator.class, (creator, context) -> doAnswer(call -> {
                    fills.add(call.getArguments());
                    if (pdfIsReturned) {
                        OutputStream output = call.getArgument(1);
                        output.write(TINY_PDF);
                    }
                    return null;
                }).when(creator).fillDocumentStream(any(), any(), any(), any(), any(), any()))) {
            servlet.when(ServletActionContext::getRequest).thenReturn(request);
            servlet.when(ServletActionContext::getResponse).thenReturn(response);
            return new PrintAppointmentReceipt2Action().execute();
        }
    }

    /** What the stand-in PDF engine was given: the six arguments of {@code fillDocumentStream}. */
    private record Fill(Object[] arguments) {
        @SuppressWarnings("unchecked")
        HashMap<String, String> parameters() {
            return (HashMap<String, String>) arguments[0];
        }

        String docType() {
            return (String) arguments[2];
        }

        String script() {
            return (String) arguments[5];
        }
    }
}
