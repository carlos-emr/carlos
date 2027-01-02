/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.lab.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementMapDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Hl7TextInfo;
import io.github.carlos_emr.carlos.commn.model.Hl7TextMessage;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.integration.olis.ingest.OlisPatientResolver;
import io.github.carlos_emr.carlos.lab.LabRequestReportLink;
import io.github.carlos_emr.carlos.lab.ca.all.AcknowledgementData;
import io.github.carlos_emr.carlos.lab.ca.all.Hl7textResultsData;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.Factory;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.MessageHandler;
import io.github.carlos_emr.carlos.lab.service.LabAssignmentReviewService;
import io.github.carlos_emr.carlos.lab.service.LabPdfPreviewSettings;
import io.github.carlos_emr.carlos.lab.service.LabPdfPreviewSettingsService;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.AppointmentManager;
import io.github.carlos_emr.carlos.managers.ProviderManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.mds.data.ReportStatus;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Unit tests for {@link LabDisplayViewModelAssembler}.
 *
 * @since 2027-01-01
 */
@Tag("unit")
@Tag("lab")
class LabDisplayViewModelAssemblerUnitTest extends CarlosUnitTestBase {

    private SecurityInfoManager securityInfoManager;
    private PatientLabRoutingDao patientLabRoutingDao;
    private UserPropertyDAO userPropertyDao;
    private MeasurementMapDao measurementMapDao;
    private LabPdfPreviewSettingsService previewSettingsService;
    private Hl7TextMessageDao hl7TextMessageDao;
    private Hl7TextInfoDao hl7TextInfoDao;
    private TicklerManager ticklerManager;
    private ProviderManager2 providerManager2;
    private PropertyDao propertyDao;
    private LabAssignmentReviewService assignmentReviewService;
    private OlisPatientResolver olisPatientResolver;
    private AppointmentManager appointmentManager;
    private LabDisplayViewModelAssembler assembler;

    private LoggedInInfo user;
    private MockHttpServletRequest request;
    private MockedStatic<Factory> factoryMock;
    private MockedStatic<AcknowledgementData> ackDataMock;
    private MockedStatic<LabRequestReportLink> reqLinkMock;
    private MockedStatic<CarlosProperties> propsMock;
    private MockedStatic<LocaleUtils> localeMock;

    @BeforeEach
    void setUp() {
        securityInfoManager = mock(SecurityInfoManager.class);
        patientLabRoutingDao = mock(PatientLabRoutingDao.class);
        userPropertyDao = mock(UserPropertyDAO.class);
        measurementMapDao = mock(MeasurementMapDao.class);
        previewSettingsService = mock(LabPdfPreviewSettingsService.class);
        hl7TextMessageDao = mock(Hl7TextMessageDao.class);
        hl7TextInfoDao = mock(Hl7TextInfoDao.class);
        ticklerManager = mock(TicklerManager.class);
        providerManager2 = mock(ProviderManager2.class);
        propertyDao = mock(PropertyDao.class);
        assignmentReviewService = mock(LabAssignmentReviewService.class);
        olisPatientResolver = mock(OlisPatientResolver.class);
        appointmentManager = mock(AppointmentManager.class);

        when(securityInfoManager.hasPrivilege(any(), eq("_lab"), eq("r"), any())).thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(), anyInt())).thenReturn(true);
        when(previewSettingsService.load()).thenReturn(LabPdfPreviewSettings.DEFAULTS);
        when(patientLabRoutingDao.findByLabNoAndLabType(anyInt(), anyString())).thenReturn(List.of());
        when(assignmentReviewService.hl7Revision(anyInt())).thenReturn("rev-77");
        when(appointmentManager.getNextAppointmentDate(anyInt())).thenReturn("2027-02-15");

        CarlosProperties fakeProps = mock(CarlosProperties.class);
        when(fakeProps.getProperty(anyString(), anyString())).thenAnswer(inv -> inv.getArgument(1));
        when(fakeProps.getProperty("appt_formview_name")).thenReturn("");

        user = mock(LoggedInInfo.class);
        when(user.getLoggedInProviderNo()).thenReturn("999998");
        request = new MockHttpServletRequest("GET", "/lab/CA/ALL/ViewLabDisplay");
        request.setContextPath("/carlos");
        request.setRemoteAddr("127.0.0.1");

        registerMock(io.github.carlos_emr.carlos.commn.dao.LabRequestReportLinkDao.class,
                mock(io.github.carlos_emr.carlos.commn.dao.LabRequestReportLinkDao.class));
        registerMock(io.github.carlos_emr.carlos.commn.dao.MeasurementsExtDao.class,
                mock(io.github.carlos_emr.carlos.commn.dao.MeasurementsExtDao.class));

        factoryMock = mockStatic(Factory.class);
        ackDataMock = mockStatic(AcknowledgementData.class);
        reqLinkMock = mockStatic(LabRequestReportLink.class);
        propsMock = mockStatic(CarlosProperties.class);
        localeMock = mockStatic(LocaleUtils.class);

        propsMock.when(CarlosProperties::getInstance).thenReturn(fakeProps);
        localeMock.when(() -> LocaleUtils.resolveBundleLocale(request)).thenReturn(Locale.ENGLISH);
        localeMock.when(() -> LocaleUtils.getMessage(any(Locale.class), anyString()))
                .thenAnswer(inv -> inv.getArgument(1));
        ackDataMock.when(() -> AcknowledgementData.getAcknowledgements(anyString())).thenReturn(new ArrayList<>());
        reqLinkMock.when(() -> LabRequestReportLink.getLinkByReport(eq("hl7TextMessage"), any()))
                .thenReturn(new java.util.HashMap<>());

        assembler = new LabDisplayViewModelAssembler(
                securityInfoManager, patientLabRoutingDao, userPropertyDao, measurementMapDao,
                previewSettingsService, hl7TextMessageDao, hl7TextInfoDao, ticklerManager,
                providerManager2, propertyDao, assignmentReviewService, olisPatientResolver, appointmentManager);
    }

    @AfterEach
    void tearDown() {
        closeQuietly(localeMock);
        closeQuietly(propsMock);
        closeQuietly(reqLinkMock);
        closeQuietly(ackDataMock);
        closeQuietly(factoryMock);
    }

    private static void closeQuietly(MockedStatic<?> mock) {
        if (mock != null) {
            mock.close();
        }
    }

    @Test
    void shouldReturnUnreadableViewModel_whenHandlerIsMissing() {
        factoryMock.when(() -> Factory.getHandler("77")).thenReturn(null);
        var displayRequest = new LabDisplayViewModelAssembler.DisplayRequest(
                "77", null, null, null, null, null, null, null, null, null);
        var chain = new Hl7textResultsData.DisplayLabVersions("77", true);

        LabDisplayViewModel model = assembler.assemble(displayRequest, chain, user, request, true, false);

        assertThat(model.unreadable()).isTrue();
        assertThat(model.printError()).isTrue();
        assertThat(model.versionChainReliable()).isTrue();
        assertThat(model.reports()).isEmpty();
        assertThat(model.clientSettings()).isNull();
    }

    @Test
    void shouldAssembleReportWithMacrosLabelAndClientSettings_forLinkedLocalLab() {
        MessageHandler handler = mock(MessageHandler.class);
        when(handler.getMsgType()).thenReturn("GDML");
        when(handler.getPatientName()).thenReturn("FAKE Patient");
        when(handler.getFirstName()).thenReturn("FAKE");
        when(handler.getLastName()).thenReturn("Patient");
        when(handler.getHeaders()).thenReturn(new ArrayList<>(List.of("CHEM")));
        when(handler.getOBRCount()).thenReturn(1);
        when(handler.getOBXCount(0)).thenReturn(0);
        when(handler.getOBRCommentHeader(0)).thenReturn("CHEM");
        when(handler.getOBRCommentCount(0)).thenReturn(0);
        when(handler.getNteForPID()).thenReturn("Line 1<br />Line 2");
        factoryMock.when(() -> Factory.getHandler("77")).thenReturn(handler);
        factoryMock.when(() -> Factory.getHL7Body("77")).thenReturn("MSH|^~\\&|FAKE");

        PatientLabRouting routing = new PatientLabRouting(77, "HL7", 456);
        when(patientLabRoutingDao.findByLabNoAndLabType(77, "HL7")).thenReturn(List.of(routing));

        Hl7TextMessage msg = new Hl7TextMessage();
        when(hl7TextMessageDao.find(77)).thenReturn(msg);

        Hl7TextInfo info = new Hl7TextInfo();
        info.setLabNumber(77);
        info.setLabel("FAKE Label");
        when(hl7TextInfoDao.findLabId(77)).thenReturn(info);

        UserProperty macroProp = new UserProperty();
        macroProp.setValue("[{\"name\":\"Normal Macro\",\"closeOnSuccess\":true}]");
        when(userPropertyDao.getProp("999998", UserProperty.LAB_MACRO_JSON)).thenReturn(macroProp);

        ReportStatus status = new ReportStatus("FAKE Doctor", "111", "999998", "N", "Saved note",
                "2026-12-01 09:00:00", "77");
        ackDataMock.when(() -> AcknowledgementData.getAcknowledgements("77"))
                .thenReturn(new ArrayList<>(List.of(status)));

        var displayRequest = new LabDisplayViewModelAssembler.DisplayRequest(
                "77", null, "999998", null, null, null, null, null, null, "true");
        var chain = new Hl7textResultsData.DisplayLabVersions("77", true);

        LabDisplayViewModel model = assembler.assemble(displayRequest, chain, user, request, false, true);

        assertThat(model.unreadable()).isFalse();
        assertThat(model.title()).isEqualTo("FAKE Patient Lab Results");
        assertThat(model.reports()).hasSize(1);
        LabDisplayViewModel.ReportSection section = model.reports().get(0);
        assertThat(section.linkedToDemographic()).isTrue();
        assertThat(section.label()).isEqualTo("FAKE Label");
        assertThat(section.hasLabel()).isTrue();
        assertThat(section.showMacros()).isTrue();
        assertThat(section.macros()).containsExactly(new LabDisplayViewModel.MacroOption("Normal Macro", true));
        assertThat(section.nextAppointment()).isEqualTo("2027-02-15");
        assertThat(section.reportRevision()).isEqualTo("rev-77");
        assertThat(section.remarks()).isEqualTo("Line 1<br />Line 2");
        assertThat(section.ackHistory()).hasSize(1);
        assertThat(section.ackHistory().get(0).entries().get(0).commentTextId()).isEqualTo("999998_77commentText");
        assertThat(model.clientSettings().contextPath()).isEqualTo("/carlos");
        assertThat(model.clientSettings().inWindow()).isTrue();
        assertThat(model.clientSettings().matchOnLoad()).isFalse();
        assertThat(model.clientSettings().labConfigs()).isNotEmpty();

        verify(appointmentManager).getNextAppointmentDate(456);
        logActionMock.verify(() -> LogAction.addLog("999998", LogConst.READ, LogConst.CON_HL7_LAB,
                "77", "127.0.0.1", "456"));
    }

    @Test
    void shouldDisableMutationsAndKeepSelectedSegment_whenVersionChainIsUnreliable() {
        MessageHandler handler = mock(MessageHandler.class);
        when(handler.getMsgType()).thenReturn("GDML");
        when(handler.getPatientName()).thenReturn("FAKE Unmatched");
        when(handler.getFirstName()).thenReturn("FAKE");
        when(handler.getLastName()).thenReturn("Unmatched");
        when(handler.getHeaders()).thenReturn(new ArrayList<>());
        when(handler.getOBRCount()).thenReturn(0);
        factoryMock.when(() -> Factory.getHandler("77")).thenReturn(handler);
        factoryMock.when(() -> Factory.getHL7Body("77")).thenReturn("MSH|FAKE");

        var displayRequest = new LabDisplayViewModelAssembler.DisplayRequest(
                "77", null, "", null, null, null, "true", "77,88", null, "false");
        var chain = new Hl7textResultsData.DisplayLabVersions("77", false);

        LabDisplayViewModel model = assembler.assemble(displayRequest, chain, user, request, false, false);

        assertThat(model.versionChainReliable()).isFalse();
        assertThat(model.reports()).hasSize(1);
        assertThat(model.reports().get(0).showReviewAndUnlink()).isFalse();
        assertThat(model.reports().get(0).showEChartButton()).isFalse();
        assertThat(model.reports().get(0).showMacros()).isFalse();
        assertThat(model.reports().get(0).patientNameLinksToSearch()).isFalse();
        assertThat(model.clientSettings().matchOnLoad()).isFalse();
        assertThat(model.clientSettings().inWindow()).isFalse();
        logActionMock.verifyNoInteractions();
    }
}
