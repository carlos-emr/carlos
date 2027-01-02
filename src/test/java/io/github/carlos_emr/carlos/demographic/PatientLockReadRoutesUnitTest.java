/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.demographic;

import java.util.List;
import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.web.BillingPatientLookupController;
import io.github.carlos_emr.carlos.demographic.pageUtil.DemographicApptHistoryViewModelAssembler;
import io.github.carlos_emr.carlos.demographic.pageUtil.DemographicAuditViewModelAssembler;
import io.github.carlos_emr.carlos.demographic.pageUtil.EnrollmentHistoryViewModel;
import io.github.carlos_emr.carlos.demographic.pageUtil.EnrollmentHistoryViewModelAssembler;
import io.github.carlos_emr.carlos.demographic.pageUtil.FirstNationsDisplayViewModelAssembler;
import io.github.carlos_emr.carlos.demographic.pageUtil.FirstNationsModuleViewModelAssembler;
import io.github.carlos_emr.carlos.demographic.pageUtil.MasterRecordWindowController;
import io.github.carlos_emr.carlos.documentManager.TicklerAttachmentService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.model.security.Secobjprivilege;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.server.ResponseStatusException;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;


@Tag("unit") @Tag("security")
class PatientLockReadRoutesUnitTest extends CarlosUnitTestBase {
    enum Route { BILLING, ENROLLMENT, LABEL }
    private SecurityInfoManager security;
    private DemographicDao demographics;
    private TicklerManager ticklers;
    private TicklerAttachmentService attachments;
    private EnrollmentHistoryViewModelAssembler enrollmentHistory;
    private DemographicLabelPrintSettingViewModelAssembler labelSettingAssembler;
    private LoggedInInfo user;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private MockedStatic<LoggedInInfo> sessions;
    private final ExtendedModelMap model=new ExtendedModelMap();

    @BeforeEach void setup() {
        security=mock(SecurityInfoManager.class);demographics=mock(DemographicDao.class);
        ticklers=mock(TicklerManager.class);attachments=mock(TicklerAttachmentService.class);
        enrollmentHistory = mock(EnrollmentHistoryViewModelAssembler.class);
        when(enrollmentHistory.assemble(anyString(), any())).thenReturn(
                new EnrollmentHistoryViewModel("FAKE-OPEN-PATIENT", "", false, "", "", "", "", "", List.of()));
        labelSettingAssembler = mock(DemographicLabelPrintSettingViewModelAssembler.class);
        when(labelSettingAssembler.assemble(anyString())).thenReturn(
                new DemographicLabelPrintSettingViewModel(true, "", "FAKE-OPEN-PATIENT", "", "", "", "", "", "", "",
                        "", "", "", "", "", "", "1", "1", "1", "1", "1", "200", "24", "145", "0"));
        user=mock(LoggedInInfo.class);when(user.getLoggedInProviderNo()).thenReturn("999998");
        when(security.hasPrivilege(eq(user),anyString(),anyString(),(String)isNull())).thenReturn(true);
        when(security.hasPrivilege(eq(user),anyString(),anyString(),anyString())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(eq(user),anyInt())).thenReturn(true);
        when(security.getSecurityObjects(user)).thenReturn(List.of());
        registerMock(SecurityInfoManager.class,security);registerMock(DemographicDao.class,demographics);
        registerMock(ClinicDAO.class,mock(ClinicDAO.class));registerMock(TicklerManager.class,ticklers);
        registerMock(TicklerAttachmentService.class,attachments);
        request=new MockHttpServletRequest("GET","/patient/read");response=new MockHttpServletResponse();
        request.setParameter("demographicNo","7");request.setParameter("demographic_no","7");
        sessions=mockStatic(LoggedInInfo.class);sessions.when(()->LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(user);
    }
    @AfterEach void closeStatics(){sessions.close();}
    private String execute(Route route)throws Exception{return switch(route){
        case BILLING->{var lookup=new BillingPatientLookupController(demographics,security);
            DeclaredRights.check(lookup,"patient",security,request);lookup.patient(request,user,response);yield PageSupport.NONE;}
        case ENROLLMENT->page(new MasterRecordWindowController(
                security,
                mock(FirstNationsModuleViewModelAssembler.class),
                mock(DemographicApptHistoryViewModelAssembler.class),
                mock(DemographicAuditViewModelAssembler.class),
                mock(FirstNationsDisplayViewModelAssembler.class),
                enrollmentHistory),
                "showEnrolments");
        case LABEL->page(new PatientLabelController(
                null,
                null,
                security,
                labelSettingAssembler,
                mock(DemographicPrintLabelSheetViewModelAssembler.class),
                mock(DemographicPdfLabelViewModelAssembler.class)),
                "askForLabelSheet");};}
    /** The answer of the page servlet: the handler after the declared right, and the status of a refused number. */
    private String page(Object controller,String handler)throws Exception{
        try{return PageRequests.answer(controller,handler,security,request,response,model);}
        catch(ResponseStatusException refused){response.setStatus(refused.getStatusCode().value());return PageSupport.NONE;}
    }
    private void selected(String patient){request.setParameter("demographicNo",patient);request.setParameter("demographic_no",patient);}
    private void locks(){when(security.isAllowedAccessToPatientRecord(user,7)).thenReturn(false);
        when(security.getSecurityObjects(user)).thenReturn(List.of(new Secobjprivilege("doctor","_eChart$7","|o|",0,"999998")));}

    @ParameterizedTest @EnumSource(Route.class)
    void lockedPatientCannotReachAnyNativePatientReadOrView(Route route)throws Exception{
        locks();assertThatThrownBy(()->execute(route)).isInstanceOf(SecurityException.class);
        verifyNoInteractions(demographics, ticklers, attachments, enrollmentHistory, labelSettingAssembler);
        assertThat(response.getContentAsByteArray()).isEmpty();
        assertThat(model.get(PatientReadAccess.AUTHORIZED_PATIENT_ATTRIBUTE)).isNull();
    }
    @ParameterizedTest @EnumSource(Route.class)
    void headCannotBypassTheSamePatientReadGate(Route route)throws Exception{
        request.setMethod("HEAD");locks();assertThatThrownBy(()->execute(route)).isInstanceOf(SecurityException.class);
        verifyNoInteractions(demographics, ticklers, attachments, enrollmentHistory, labelSettingAssembler);
        assertThat(response.getContentAsByteArray()).isEmpty();
    }
    @ParameterizedTest @EnumSource(Route.class)
    void unlockedPatientRetainsNativeBillingJsonOrAuthorizedViewIdentity(Route route)throws Exception{
        selected("000008");Demographic patient=new Demographic();patient.setDemographicNo(8);patient.setLastName("FAKE-OPEN-PATIENT");
        when(demographics.getDemographic("8")).thenReturn(patient);
        String result=execute(route);verify(security).isAllowedAccessToPatientRecord(user,8);
        if(route==Route.BILLING){assertThat(result).isEqualTo(PageSupport.NONE);verify(demographics).getDemographic("8");
            assertThat(response.getContentAsString()).contains("FAKE-OPEN-PATIENT");assertThat(response.getContentType()).startsWith("application/json");}
        else{assertThat(result).startsWith("demographic/");assertThat(model.get(PatientReadAccess.AUTHORIZED_PATIENT_ATTRIBUTE)).isEqualTo("8");}
    }
    @ParameterizedTest @EnumSource(Route.class)
    void conflictingPatientAliasCannotAuthorizeOnePatientAndRenderAnother(Route route)throws Exception{
        request.setParameter("demographic_no","8");assertThat(execute(route)).isEqualTo(PageSupport.NONE);assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(demographics, enrollmentHistory, labelSettingAssembler);
        verify(security, never()).isAllowedAccessToPatientRecord(any(), anyInt());
    }
    @ParameterizedTest @EnumSource(Route.class)
    void globalDenialStillPrecedesInvalidPatientParsing(Route route){
        selected("not-a-patient");when(security.hasPrivilege(eq(user),anyString(),anyString(),(String)isNull())).thenReturn(false);
        assertThatThrownBy(()->execute(route)).isInstanceOf(SecurityException.class);
        verifyNoInteractions(demographics, enrollmentHistory, labelSettingAssembler);
        verify(security, never()).isAllowedAccessToPatientRecord(any(), anyInt());
    }
    @ParameterizedTest @EnumSource(Route.class)
    void overflowingPatientCannotReachTheDataLookupOrView(Route route)throws Exception{
        selected("2147483648");assertThat(execute(route)).isEqualTo(PageSupport.NONE);assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(demographics, enrollmentHistory, labelSettingAssembler);
        verify(security, never()).isAllowedAccessToPatientRecord(any(), anyInt());
    }
    @Test void forwardedNativeTicklerJspPreflightsBeforeReadingAnyPatient()throws Exception{
        java.nio.file.Path root=java.nio.file.Path.of(System.getProperty("user.dir"));
        String controller=java.nio.file.Files.readString(root.resolve(
                "src/main/java/io/github/carlos_emr/carlos/tickler/pageUtil/TicklerWindowController.java"));
        String assembler=java.nio.file.Files.readString(root.resolve(
                "src/main/java/io/github/carlos_emr/carlos/tickler/pageUtil/TicklerAddViewModelAssembler.java"));
        String jsp=java.nio.file.Files.readString(root.resolve(
                "src/main/webapp/WEB-INF/jsp/tickler/ticklerAdd.jsp"));
        int createAbout=controller.indexOf("public String createAbout(");
        int dropped=controller.indexOf("if (patientDropped)",createAbout);
        int elseBranch=controller.indexOf("} else {",dropped);
        int guard=controller.indexOf("PatientReadAccess.authorizedOptionalPatient(",elseBranch);
        int callAssembler=controller.indexOf("addPageModel(user, patientDropped, authorizedPatient, request, model);",guard);
        assertThat(createAbout).isPositive();
        assertThat(dropped).isGreaterThan(createAbout);
        assertThat(elseBranch).isGreaterThan(dropped);
        assertThat(guard).isGreaterThan(elseBranch);
        assertThat(callAssembler).isGreaterThan(guard);
        assertThat(controller).contains("String authorizedPatient = null;")
                .contains("addView.assemble(user, patientDropped, authorizedPatient, params,")
                .doesNotContain("demographicDao.getDemographic(");
        int cleared=assembler.indexOf("String requestDemographicNo = patientDroppedForDocument ? null : authorizedDemographicNo;");
        int read=assembler.indexOf("Demographic demographic = requestDemographicNo == null ? null : demographicDao.getDemographic(requestDemographicNo);");
        assertThat(cleared).isPositive();
        assertThat(read).isGreaterThan(cleared);
        assertThat(jsp).doesNotContain("demographicDao.getDemographic(");
    }

}
