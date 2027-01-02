/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.appointment.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.sql.Date;
import java.sql.Time;
import java.text.SimpleDateFormat;
import javax.imageio.ImageIO;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.appointment.AppointmentCardContact;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@Tag("unit")
@Tag("appointment")
@DisplayName("AppointmentCardViewModelAssembler")
class AppointmentCardViewModelAssemblerUnitTest {

    private static final String LOGO_PROPERTY = "CLINIC_LOGO_FILE";

    private final ProviderDao providerDao = mock(ProviderDao.class);
    private final ClinicDAO clinicDao = mock(ClinicDAO.class);
    private final UserPropertyDAO userPropertyDao = mock(UserPropertyDAO.class);
    private final AppointmentCardViewModelAssembler assembler =
            new AppointmentCardViewModelAssembler(providerDao, clinicDao, userPropertyDao);

    private Clinic clinic;
    private Appointment appointment;

    @BeforeEach
    void setUp() {
        clinic = mock(Clinic.class);
        when(clinic.getClinicAddress()).thenReturn("100 FAKE St");
        when(clinic.getClinicCity()).thenReturn("Toronto");
        when(clinic.getClinicProvince()).thenReturn("ON");
        when(clinic.getClinicPostal()).thenReturn("M5V 1A1");
        when(clinic.getClinicPhone()).thenReturn("416-555-0100");
        when(clinic.getClinicFax()).thenReturn("416-555-0199");
        when(clinicDao.getClinic()).thenReturn(clinic);

        appointment = new Appointment();
        appointment.setProviderNo("101");
        appointment.setName("FAKE Patient");
        appointment.setAppointmentDate(Date.valueOf("2027-03-15"));
        appointment.setStartTime(Time.valueOf("10:30:00"));
    }

    @Test
    void shouldUseDoctorSalutationAndClinicDefaults_whenNoOverridesExist() {
        Provider doctor = new Provider("101");
        doctor.setProviderType("doctor");
        doctor.setFirstName("Dana");
        doctor.setLastName("FAKE-Doc");
        doctor.setSpecialty("Family Medicine");
        when(providerDao.getProvider("101")).thenReturn(doctor);

        CarlosProperties properties = CarlosProperties.getInstance();
        Object previous = properties.remove(LOGO_PROPERTY);
        try {
            AppointmentCardViewModel model = assembler.assemble(appointment);

            assertThat(model.showClinicLogo()).isFalse();
            assertThat(model.firstLine()).isEqualTo("Dr. Dana FAKE-Doc");
            assertThat(model.specialty()).isEqualTo("Family Medicine");
            assertThat(model.clinicAddress()).isEqualTo("100 FAKE St");
            assertThat(model.clinicCity()).isEqualTo("Toronto");
            assertThat(model.clinicProvince()).isEqualTo("ON");
            assertThat(model.clinicPostal()).isEqualTo("M5V 1A1");
            assertThat(model.phone()).isEqualTo("416-555-0100");
            assertThat(model.fax()).isEqualTo("416-555-0199");
            assertThat(model.patientName()).isEqualTo("FAKE Patient");
            assertThat(model.appointmentDate())
                    .isEqualTo(new SimpleDateFormat("EEE, d MMM yyyy").format(appointment.getAppointmentDate()));
            assertThat(model.appointmentTime())
                    .isEqualTo(new SimpleDateFormat("h:mm aaa").format(appointment.getStartTime()));
        } finally {
            restoreProperty(properties, LOGO_PROPERTY, previous);
        }
    }

    @Test
    void shouldOmitDoctorSalutation_forNonDoctorProvider() {
        Provider nurse = new Provider("101");
        nurse.setProviderType("nurse");
        nurse.setFirstName("Alex");
        nurse.setLastName("FAKE-Nurse");
        nurse.setSpecialty("Nursing");
        when(providerDao.getProvider("101")).thenReturn(nurse);

        AppointmentCardViewModel model = assembler.assemble(appointment);

        assertThat(model.firstLine()).isEqualTo(" Alex FAKE-Nurse");
        assertThat(model.specialty()).isEqualTo("Nursing");
    }

    @Test
    void shouldPreferSavedCardContactOverrides_overClinicDefaults() {
        Provider doctor = new Provider("101");
        doctor.setProviderType("doctor");
        doctor.setFirstName("Dana");
        doctor.setLastName("FAKE-Doc");
        when(providerDao.getProvider("101")).thenReturn(doctor);
        when(userPropertyDao.getProp("101", AppointmentCardContact.Field.NAME.key()))
                .thenReturn(property("FAKE Saved Clinic"));
        when(userPropertyDao.getProp("101", AppointmentCardContact.Field.PHONE.key()))
                .thenReturn(property("613-555-0111"));
        when(userPropertyDao.getProp("101", AppointmentCardContact.Field.FAX.key()))
                .thenReturn(property("613-555-0122"));

        AppointmentCardViewModel model = assembler.assemble(appointment);

        assertThat(model.firstLine()).isEqualTo("FAKE Saved Clinic");
        assertThat(model.phone()).isEqualTo("613-555-0111");
        assertThat(model.fax()).isEqualTo("613-555-0122");
    }

    @Test
    void shouldFallbackToLegacyCardKeys_whenSavedValuesAreBlank() {
        when(userPropertyDao.getProp("101", AppointmentCardContact.Field.NAME.key())).thenReturn(property("  "));
        when(userPropertyDao.getProp("101", AppointmentCardContact.Field.NAME.legacyKey()))
                .thenReturn(property("FAKE Legacy Name"));
        when(userPropertyDao.getProp("101", AppointmentCardContact.Field.PHONE.legacyKey()))
                .thenReturn(property("613-555-0133"));
        when(userPropertyDao.getProp("101", AppointmentCardContact.Field.FAX.legacyKey()))
                .thenReturn(property("613-555-0144"));

        AppointmentCardViewModel model = assembler.assemble(appointment);

        assertThat(model.firstLine()).isEqualTo("FAKE Legacy Name");
        assertThat(model.phone()).isEqualTo("613-555-0133");
        assertThat(model.fax()).isEqualTo("613-555-0144");
    }

    @Test
    void shouldHandleMissingProviderClinicAndDates_withoutThrowing() {
        when(clinicDao.getClinic()).thenReturn(null);
        when(providerDao.getProvider("101")).thenReturn(null);
        Appointment empty = new Appointment();
        empty.setProviderNo("101");

        AppointmentCardViewModel model = assembler.assemble(empty);

        assertThat(model.firstLine()).isEmpty();
        assertThat(model.specialty()).isEmpty();
        assertThat(model.clinicAddress()).isEmpty();
        assertThat(model.clinicCity()).isEmpty();
        assertThat(model.clinicProvince()).isEmpty();
        assertThat(model.clinicPostal()).isEmpty();
        assertThat(model.phone()).isEmpty();
        assertThat(model.fax()).isEmpty();
        assertThat(model.appointmentDate()).isEmpty();
        assertThat(model.appointmentTime()).isEmpty();
    }

    @Test
    void shouldReportClinicLogoPresent_whenLogoFileExists(@TempDir Path directory) throws Exception {
        Path logo = directory.resolve("logo.png");
        ImageIO.write(new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), "png", logo.toFile());
        CarlosProperties properties = CarlosProperties.getInstance();
        Object previous = properties.setProperty(LOGO_PROPERTY, logo.toString());
        try {
            assertThat(assembler.assemble(appointment).showClinicLogo()).isTrue();
        } finally {
            restoreProperty(properties, LOGO_PROPERTY, previous);
        }
    }

    @ParameterizedTest
    @CsvSource({"FAKE Laser, yes, true, 42", "FAKE Laser, YES, true, 42", "FAKE Laser, no, false, 42",
            "FAKE Laser, '', false, 42"})
    void shouldAssembleReceiptPrinterSettings_forSignedInProvider(String printer, String silent,
                                                                  boolean expectedSilent, String appointmentNo) {
        when(userPropertyDao.getProp("101", UserProperty.DEFAULT_PRINTER_APPOINTMENT_RECEIPT))
                .thenReturn(property(printer));
        when(userPropertyDao.getProp("101", UserProperty.DEFAULT_PRINTER_APPOINTMENT_RECEIPT_SILENT_PRINT))
                .thenReturn(property(silent));

        AppointmentReceiptViewModel model = assembler.assembleReceipt("101", appointmentNo);

        assertThat(model).isEqualTo(new AppointmentReceiptViewModel(printer, expectedSilent, appointmentNo));
    }

    @Test
    void shouldUseEmptyDefaults_whenReceiptPropertiesAndAppointmentNoAreNull() {
        AppointmentReceiptViewModel model = assembler.assembleReceipt("101", null);

        assertThat(model).isEqualTo(new AppointmentReceiptViewModel("", false, ""));
    }

    private static UserProperty property(String value) {
        UserProperty prop = new UserProperty();
        prop.setValue(value);
        return prop;
    }

    private static void restoreProperty(CarlosProperties properties, String key, Object previous) {
        if (previous == null) {
            properties.remove(key);
        } else {
            properties.put(key, previous);
        }
    }
}
