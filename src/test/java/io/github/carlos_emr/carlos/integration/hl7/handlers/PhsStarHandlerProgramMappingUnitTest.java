/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.hl7.handlers;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ca.uhn.hl7v2.HL7Exception;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.OtherIdManager;
import io.github.carlos_emr.carlos.commn.dao.AppointmentArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.OtherIdDAO;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.OtherId;
import io.github.carlos_emr.carlos.PMmodule.model.Program;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.integration.hl7.model.PatientId;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Date;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

/**
 * The program mapping file a PHS/STAR reschedule reads (property {@code phs_star.program_file}):
 * a matching {@code mapping} row picks the program that is looked up, anything else leaves the
 * appointment without one.
 *
 * @since 2026-12-21
 */
@Tag("unit")
@Isolated
class PhsStarHandlerProgramMappingUnitTest extends CarlosUnitTestBase {

    private static final String PROPERTY = "phs_star.program_file";

    @TempDir Path directory;

    private ProgramDao programDao;
    private OscarAppointmentDao appointmentDao;
    private AppointmentArchiveDao archiveDao;
    private OtherIdDAO otherIdDao;
    private PhsStarHandler handler;
    private MockedStatic<OtherIdManager> otherIds;
    private String originalProperty;

    @BeforeEach
    void setUp() throws Exception {
        programDao = createAndRegisterMock(ProgramDao.class);
        appointmentDao = createAndRegisterMock(OscarAppointmentDao.class);
        archiveDao = createAndRegisterMock(AppointmentArchiveDao.class);
        DemographicDao demographicDao = createAndRegisterMock(DemographicDao.class);
        ProviderDao providerDao = createAndRegisterMock(ProviderDao.class);
        // OtherIdManager reads its DAO from SpringUtils when the class initializes.
        otherIdDao = createAndRegisterMock(OtherIdDAO.class);
        originalProperty = CarlosProperties.getInstance().getProperty(PROPERTY);

        Appointment appointment = new Appointment();
        appointment.setDemographicNo(1);
        when(appointmentDao.find(Integer.valueOf(501))).thenReturn(appointment);
        when(demographicDao.getClientByDemographicNo(1)).thenReturn(new Demographic());
        when(providerDao.getProvider("FAKE900")).thenReturn(new Provider("FAKE900"));

        OtherId appointmentId = new OtherId();
        appointmentId.setTableId("501");
        OtherId providerId = new OtherId();
        providerId.setTableId("FAKE900");
        otherIds = Mockito.mockStatic(OtherIdManager.class);
        otherIds.when(() -> OtherIdManager.searchTable(any(), any(), any()))
                .thenAnswer(
                        call ->
                                OtherIdManager.APPOINTMENT.equals(call.getArgument(0))
                                        ? appointmentId
                                        : providerId);

        handler = spy(new PhsStarHandler(demographicDao, appointmentDao, archiveDao, providerDao, programDao,
                org.mockito.Mockito.mock(org.springframework.transaction.PlatformTransactionManager.class),
                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.DemographicExtDao.class),
                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.DemographicArchiveDao.class),
                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.DemographicExtArchiveDao.class),
                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao.class),
                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao.class),
                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.ProviderPreferenceDao.class)));
        doReturn(Map.of("TAN", new PatientId("FAKE-TAN", "FAKE", "TAN")))
                .when(handler)
                .extractInternalPatientIds();
        doReturn("FAKE900").when(handler).getApptPractitionerNo();
        doReturn(new Date(0L)).when(handler).getApptStartDate();
        doReturn(new Date(60_000L)).when(handler).getApptEndDate(any());
        doReturn("FAKE-SERVICE").when(handler).getValueAndTryGroup("/PV1-10", "INSURANCE");
        doReturn("FAKE-TYPE").when(handler).getValueAndTryGroup("/PV1-18", "INSURANCE");
        doReturn("FAKE-LOCATION").when(handler).getValueAndTryGroup("/PV2-23-3", "INSURANCE");
    }

    @AfterEach
    void tearDown() throws ReflectiveOperationException {
        try {
            if (otherIds != null) {
                otherIds.close();
            }
            Field daoField = OtherIdManager.class.getDeclaredField("otherIdDao");
            daoField.setAccessible(true);
            if (daoField.get(null) == otherIdDao) {
                daoField.set(
                        null,
                        Proxy.newProxyInstance(
                                OtherIdDAO.class.getClassLoader(),
                                new Class<?>[] {OtherIdDAO.class},
                                (proxy, method, args) -> {
                                    try {
                                        return method.invoke(
                                                SpringUtils.getBean(OtherIdDAO.class), args);
                                    } catch (InvocationTargetException e) {
                                        throw e.getCause();
                                    }
                                }));
            }
        } finally {
            if (originalProperty == null) {
                CarlosProperties.getInstance().remove(PROPERTY);
            } else {
                CarlosProperties.getInstance().setProperty(PROPERTY, originalProperty);
            }
        }
    }

    private void mappingFile(String xml) throws Exception {
        Path file = directory.resolve("program-mapping.xml");
        Files.writeString(file, xml);
        CarlosProperties.getInstance().setProperty(PROPERTY, file.toString());
    }

    @Test
    void shouldLookUpMappedProgram_whenMappingRowMatches() throws Exception {
        mappingFile(
                "<mappings>"
                        + "<mapping service='FAKE-OTHER' patientType='FAKE-TYPE'"
                        + " location='FAKE-LOCATION' programId='11'/>"
                        + "<mapping service='FAKE-SERVICE' patientType='FAKE-TYPE'"
                        + " location='FAKE-LOCATION' programId='22'/>"
                        + "</mappings>");
        Program program = new Program();
        program.setId(22);
        when(programDao.getProgram(22)).thenReturn(program);

        handler.rescheduleAppointment();

        verify(programDao).getProgram(22);
        verify(programDao, never()).getProgram(11);
        verify(archiveDao).archiveAppointment(any());
        verify(appointmentDao).merge(any());
    }

    @Test
    void shouldRefuseReschedule_whenMappedProgramIsNotConfigured() throws Exception {
        mappingFile(
                "<mappings><mapping service='FAKE-SERVICE' patientType='FAKE-TYPE'"
                        + " location='FAKE-LOCATION' programId='33'/></mappings>");
        when(programDao.getProgram(33)).thenReturn(null);

        assertThatThrownBy(() -> handler.rescheduleAppointment())
                .isInstanceOf(HL7Exception.class)
                .hasMessageContaining("Unconfigured appointment resource unit");
        verify(archiveDao, never()).archiveAppointment(any());
    }

    @Test
    void shouldLookUpNoProgram_whenNoMappingRowMatches() throws Exception {
        mappingFile(
                "<mappings><note/><mapping service='FAKE-SERVICE' patientType='FAKE-TYPE'"
                        + " location='FAKE-ELSEWHERE' programId='44'/></mappings>");

        handler.rescheduleAppointment();

        verify(programDao, never()).getProgram(anyInt());
        verify(appointmentDao).merge(any());
    }

    @Test
    void shouldLookUpNoProgram_whenMappingFileIsMalformed() throws Exception {
        mappingFile("<mappings><mapping service='FAKE-SERVICE'");

        handler.rescheduleAppointment();

        verify(programDao, never()).getProgram(anyInt());
        verify(appointmentDao).merge(any());
    }

    @Test
    void shouldLookUpNoProgram_whenMappingFileDeclaresDoctype() throws Exception {
        mappingFile(
                "<!DOCTYPE mappings [<!ENTITY fake 'FAKE'>]><mappings>"
                        + "<mapping service='FAKE-SERVICE' patientType='FAKE-TYPE'"
                        + " location='FAKE-LOCATION' programId='55'/></mappings>");

        handler.rescheduleAppointment();

        verify(programDao, never()).getProgram(anyInt());
        verify(appointmentDao).merge(any());
    }
}
