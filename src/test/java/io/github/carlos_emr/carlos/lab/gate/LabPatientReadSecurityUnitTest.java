/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.lab.gate;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import io.github.carlos_emr.carlos.commn.dao.*;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.lab.ca.all.Hl7textResultsData;
import io.github.carlos_emr.carlos.lab.ca.all.pageUtil.LabPDFCreator;
import io.github.carlos_emr.carlos.lab.ca.all.pageUtil.LabPrintoutComposer;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.Factory;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.MessageHandler;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.lab.pageUtil.LabDisplayController;
import io.github.carlos_emr.carlos.lab.pageUtil.LabValuesController;
import io.github.carlos_emr.carlos.lab.service.LabPatientAccess;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.mockito.MockedConstruction;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.server.ResponseStatusException;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

@Tag("unit") @Tag("lab") @Tag("security")
class LabPatientReadSecurityUnitTest extends CarlosUnitTestBase {
    enum Gate {
        DISPLAY("lab/CA/ALL/labDisplay"), AJAX("lab/CA/ALL/labDisplayAjax"), BC("lab/CA/BC/labDisplay"), PATIENT_LIST("lab/DemographicLab");

        final String page;

        Gate(String page) {
            this.page = page;
        }
    }
    private SecurityInfoManager security;
    private PatientLabRoutingDao routings;
    private LoggedInInfo login;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private MockedStatic<LoggedInInfo> sessions;
    private MockedStatic<Hl7textResultsData> versions;
    private MockedStatic<Factory> factory;
    private MockedStatic<LogAction> audit;

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldDisplaySelectedReport_whenCmlVersionEvidenceIsUnavailable(boolean showAll) throws Exception {
        owner(77, "HL7", 456);
        owner(88, "HL7", 456);
        if (showAll) {
            request.setParameter("all", "true");
            request.setParameter("multiID", "77,88");
        }
        versions.when(() -> Hl7textResultsData.getMatchingLabsForDisplay("77"))
                .thenReturn(new Hl7textResultsData.DisplayLabVersions("77", false));
        assertThat(execute(Gate.DISPLAY)).isEqualTo("lab/CA/ALL/labDisplay");
        assertThat(request.getAttribute("cmlVersionChainUnavailable")).isEqualTo(Boolean.TRUE);
        verify(routings, times(showAll ? 1 : 0)).findByLabNoAndLabType(88, "HL7");
    }

    @BeforeEach void setup() {
        security=mock(SecurityInfoManager.class);routings=mock(PatientLabRoutingDao.class);login=mock(LoggedInInfo.class);
        when(login.getLoggedInProviderNo()).thenReturn("test-provider");
        when(security.hasPrivilege(eq(login),eq("_lab"),eq("r"),isNull())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(eq(login),anyInt())).thenReturn(true);
        when(routings.findByLabNoAndLabType(anyInt(),anyString())).thenReturn(List.of());
        registerMock(SecurityInfoManager.class,security);registerMock(PatientLabRoutingDao.class,routings);
        registerMock(MeasurementsDeletedDao.class,mock(MeasurementsDeletedDao.class));registerMock(MeasurementDao.class,mock(MeasurementDao.class));
        registerMock(MeasurementsExtDao.class,mock(MeasurementsExtDao.class));registerMock(MeasurementMapDao.class,mock(MeasurementMapDao.class));
        registerMock(ConsultDocsDao.class,mock(ConsultDocsDao.class));registerMock(ConsultResponseDocDao.class,mock(ConsultResponseDocDao.class));
        registerMock(Hl7TextInfoDao.class,mock(Hl7TextInfoDao.class));registerMock(Hl7TextMessageDao.class,mock(Hl7TextMessageDao.class));
        registerMock(EFormDocsDao.class,mock(EFormDocsDao.class));
        request=new MockHttpServletRequest("GET","/lab/read");response=new MockHttpServletResponse();
        request.setParameter("segmentID","77");request.setParameter("demographicNo","123");
        sessions=mockStatic(LoggedInInfo.class);sessions.when(()->LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(login);
        versions=mockStatic(Hl7textResultsData.class);versions.when(()->Hl7textResultsData.getMatchingLabsForDisplay(anyString()))
                .thenAnswer(call -> new Hl7textResultsData.DisplayLabVersions(call.getArgument(0), true));
        factory=mockStatic(Factory.class);audit=logActionMock;
    }
    @AfterEach void closeMocks(){factory.close();versions.close();sessions.close();}
    private LabDisplayController reports() {
        return new LabDisplayController(security, routings,
                new LabPrintoutComposer(mock(io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao.class)),
                mock(io.github.carlos_emr.carlos.commn.dao.ConsultDocsDao.class),
                mock(io.github.carlos_emr.carlos.commn.dao.ConsultResponseDocDao.class),
                mock(io.github.carlos_emr.carlos.commn.dao.LabPatientPhysicianInfoDao.class),
                mock(io.github.carlos_emr.carlos.commn.dao.EFormDocsDao.class),
                mock(io.github.carlos_emr.carlos.commn.dao.LabTestResultsDao.class),
                mock(io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao.class),
                mock(io.github.carlos_emr.carlos.commn.dao.MdsMSHDao.class),
                mock(io.github.carlos_emr.carlos.lab.pageUtil.LabDisplayViewModelAssembler.class),
                mock(io.github.carlos_emr.carlos.lab.pageUtil.LabDisplayAjaxViewModelAssembler.class),
                mock(io.github.carlos_emr.carlos.lab.pageUtil.CmlLabDisplayViewModelAssembler.class),
                mock(io.github.carlos_emr.carlos.lab.pageUtil.PathNetLabDisplayViewModelAssembler.class),
                mock(io.github.carlos_emr.carlos.mds.web.MdsSegmentDisplayViewModelAssembler.class));
    }
    private String print() throws Exception {
        return PageRequests.answer(reports(), "print", security, request, response);
    }
    private String execute(Gate gate) throws Exception {
        LabDisplayController reports = reports();
        return switch (gate) {
            case DISPLAY -> PageRequests.answer(reports, "show", security, request, response);
            case AJAX -> PageRequests.answer(reports, "showInInbox", security, request, response);
            case BC -> PageRequests.answer(reports, "showPathNet", security, request, response);
            case PATIENT_LIST -> PageRequests.answer(new LabValuesController(security,
                    mock(io.github.carlos_emr.carlos.lab.pageUtil.DemographicLabViewModelAssembler.class),
                    mock(io.github.carlos_emr.carlos.lab.pageUtil.LabValuesViewModelAssembler.class),
                    mock(io.github.carlos_emr.carlos.lab.pageUtil.LabValuesGraphViewModelAssembler.class),
                    mock(io.github.carlos_emr.carlos.lab.pageUtil.CumulativeLabValuesViewModelAssembler.class),
                    mock(io.github.carlos_emr.carlos.lab.pageUtil.DisplayLabValueViewModelAssembler.class),
                    mock(io.github.carlos_emr.carlos.lab.pageUtil.CumulativeLabValuesGridViewModelAssembler.class)), "showReports", security, request, response);
        };
    }
    private void assertBadRequest(Gate gate) {
        assertThatThrownBy(() -> execute(gate)).isInstanceOfSatisfying(ResponseStatusException.class,
                refusal -> assertThat(refusal.getStatusCode().value()).isEqualTo(400));
    }
    private String type(Gate gate){return gate==Gate.BC?"BCP":"HL7";}
    private void owner(int lab,String type,int patient){when(routings.findByLabNoAndLabType(lab,type)).thenReturn(List.of(new PatientLabRouting(lab,type,patient)));}
    private void locked(int patient){when(security.isAllowedAccessToPatientRecord(login,patient)).thenReturn(false);}

    @ParameterizedTest @EnumSource(Gate.class)
    void refusesLockedActualPatientBeforeAnyViewOrContentRead(Gate gate){owner(77,type(gate),123);locked(123);
        assertThatThrownBy(()->execute(gate)).isInstanceOf(SecurityException.class);factory.verifyNoInteractions();audit.verifyNoInteractions();assertThat(response.getContentAsByteArray()).isEmpty();}
    @ParameterizedTest @EnumSource(Gate.class)
    void preservesAnUnlockedPatientView(Gate gate)throws Exception{owner(77,type(gate),123);assertThat(execute(gate)).isEqualTo(gate.page);verify(security).isAllowedAccessToPatientRecord(login,123);}
    @ParameterizedTest @EnumSource(Gate.class)
    void deniesGlobalPrivilegeBeforeRoutingOrPatientParsing(Gate gate){request.setParameter("segmentID","bad");request.setParameter("demographicNo","bad");when(security.hasPrivilege(login,"_lab","r",null)).thenReturn(false);
        assertThatThrownBy(()->execute(gate)).isInstanceOf(SecurityException.class);verifyNoInteractions(routings);verify(security,never()).isAllowedAccessToPatientRecord(any(),anyInt());versions.verifyNoInteractions();}
    @ParameterizedTest @EnumSource(value=Gate.class,names={"DISPLAY","AJAX","BC"})
    void ignoresForgedOpenPatientAndProviderUrlWhenTheLabOwnerIsLocked(Gate gate){owner(77,type(gate),123);locked(123);request.setParameter("demographicNo","456");request.setParameter("demographicId","456");request.setParameter("providerNo","someone-else");
        assertThatThrownBy(()->execute(gate)).isInstanceOf(SecurityException.class);verify(security,never()).isAllowedAccessToPatientRecord(login,456);}
    @ParameterizedTest @EnumSource(value=Gate.class,names={"DISPLAY","AJAX","BC"})
    void preservesUnassignedLabsBehindTheirGlobalPrivilege(Gate gate)throws Exception{when(routings.findByLabNoAndLabType(77,type(gate))).thenReturn(List.of(new PatientLabRouting(77,type(gate),0),new PatientLabRouting(77,type(gate),null)));
        assertThat(execute(gate)).isEqualTo(gate.page);verify(security,never()).isAllowedAccessToPatientRecord(any(),anyInt());}
    @ParameterizedTest @ValueSource(strings={"GET","HEAD"})
    void refusesEveryOwnerWhenTheSameLabHasMultiplePatientRoutings(String method){request.setMethod(method);when(routings.findByLabNoAndLabType(77,"HL7")).thenReturn(List.of(new PatientLabRouting(77,"HL7",456),new PatientLabRouting(77,"HL7",123)));locked(123);
        assertThatThrownBy(()->execute(Gate.DISPLAY)).isInstanceOf(SecurityException.class);verify(security).isAllowedAccessToPatientRecord(login,456);verify(security).isAllowedAccessToPatientRecord(login,123);}
    @Test void sourceTypedRoutingCannotBeReplacedByANumericIdCollision()throws Exception{owner(77,"HL7",123);owner(77,"BCP",456);locked(123);assertThat(execute(Gate.BC)).isEqualTo(Gate.BC.page);verify(routings).findByLabNoAndLabType(77,"BCP");verify(routings,never()).findByLabNoAndLabType(77,"HL7");}
    @ParameterizedTest @ValueSource(strings={"true","false"})
    void refusesLockedServerSelectedVersionIncludingShowLatestAndComparison(String showLatest){owner(77,"HL7",456);owner(88,"HL7",123);locked(123);request.setParameter("showLatest",showLatest);versions.when(()->Hl7textResultsData.getMatchingLabsForDisplay("77")).thenReturn(new Hl7textResultsData.DisplayLabVersions("77,88", true));
        assertThatThrownBy(()->execute(Gate.DISPLAY)).isInstanceOf(SecurityException.class);factory.verifyNoInteractions();}
    @Test void refusesLockedExplicitAllVersionsEvenWithOpenRequestedAndForgedDemographic(){owner(77,"HL7",456);owner(88,"HL7",123);locked(123);request.setParameter("all","true");request.setParameter("multiID","77,88");request.setParameter("demographicId","456");
        assertThatThrownBy(()->execute(Gate.DISPLAY)).isInstanceOf(SecurityException.class);versions.verifyNoInteractions();factory.verifyNoInteractions();}
    @Test void acceptsUnlockedVersionsAndDeduplicatesChecksWithoutDroppingTheSelectedLab()throws Exception{owner(77,"HL7",123);owner(88,"HL7",456);request.setParameter("all","true");request.setParameter("multiID","88,77,88");assertThat(execute(Gate.DISPLAY)).isEqualTo(Gate.DISPLAY.page);verify(routings,times(1)).findByLabNoAndLabType(77,"HL7");verify(routings,times(1)).findByLabNoAndLabType(88,"HL7");}
    @ParameterizedTest @ValueSource(strings={"0","-1","2147483648","1x","","999999999999999999999"})
    void refusesInvalidLabIdentityWithoutDaoOrPdfReads(String identity){request.setParameter("segmentID",identity);assertBadRequest(Gate.DISPLAY);verifyNoInteractions(routings);versions.verifyNoInteractions();factory.verifyNoInteractions();}
    @Test void acceptsFullSignedIntegerLabIdentity()throws Exception{request.setParameter("segmentID","2147483647");request.setParameter("all","true");request.setParameter("multiID","2147483647");assertThat(execute(Gate.DISPLAY)).isEqualTo(Gate.DISPLAY.page);verify(routings).findByLabNoAndLabType(Integer.MAX_VALUE,"HL7");}
    @ParameterizedTest @ValueSource(strings={"77,","77,bad","77,2147483648"})
    void malformedVersionCannotReachTheJsp(String ids){request.setParameter("all","true");request.setParameter("multiID",ids);assertBadRequest(Gate.DISPLAY);factory.verifyNoInteractions();}
    @Test void globalPatientLabListStillOpensWithoutAFabricatedPatient()throws Exception{request.removeParameter("demographicNo");assertThat(execute(Gate.PATIENT_LIST)).isEqualTo(Gate.PATIENT_LIST.page);verify(security,never()).isAllowedAccessToPatientRecord(any(),anyInt());}
    @Test
    void filtersGlobalListByActualTypedOwnersWhilePreservingOrderAndUnassignedRows() {
        var open = result("77", "HL7");
        var locked = result("88", "HL7");
        var unassigned = result("99", "HL7");
        var otherSource = result("88", "BCP");
        var original = List.of(open, locked, unassigned, otherSource);
        when(routings.findDemographicNosByLabTypeAndLabNos("HL7", Set.of(77, 88, 99)))
                .thenReturn(Map.of(77, Set.of(456), 88, Set.of(123)));
        when(routings.findDemographicNosByLabTypeAndLabNos("BCP", Set.of(88)))
                .thenReturn(Map.of(88, Set.of(456)));
        var snapshot = mock(SecurityInfoManager.PrivilegeSnapshot.class);
        when(security.readOnlySnapshot(login, Set.of("_demographic$123", "_eChart$123",
                "_demographic$456", "_eChart$456"))).thenReturn(snapshot);
        when(snapshot.isAllowedAccessToPatientRecord(456)).thenReturn(true);
        when(snapshot.isAllowedAccessToPatientRecord(123)).thenReturn(false);

        assertThat(LabPatientAccess.visibleResults(original, security, routings, login))
                .containsExactly(open, unassigned, otherSource);
        assertThat(original).containsExactly(open, locked, unassigned, otherSource);
        verify(snapshot).isAllowedAccessToPatientRecord(123);
    }

    @Test
    void shouldPreserveOrderAndUnassignedRows_whenFilteringLockedOwnersBySource() {
        var open = result("77", "HL7");
        var shared = result("88", "HL7");
        var unassigned = result("99", "HL7");
        var otherSource = result("88", "BCP");
        var noRoutes = result("100", "HL7");
        var mixed = result("101", "HL7");
        var original = List.of(open, shared, unassigned, otherSource, noRoutes, mixed, open);
        when(routings.findDemographicNosByLabTypeAndLabNos("HL7", Set.of(77, 88, 99, 100, 101)))
                .thenReturn(Map.of(77, Set.of(456, 789), 88, Set.of(456, 123, 0), 99, Set.of(0), 101, Set.of(456, 0)));
        when(routings.findDemographicNosByLabTypeAndLabNos("BCP", Set.of(88)))
                .thenReturn(Map.of(88, Set.of(456)));
        var snapshot = mock(SecurityInfoManager.PrivilegeSnapshot.class);
        when(security.readOnlySnapshot(login, Set.of("_demographic$123", "_eChart$123",
                "_demographic$456", "_eChart$456", "_demographic$789", "_eChart$789"))).thenReturn(snapshot);
        when(snapshot.isAllowedAccessToPatientRecord(456)).thenReturn(true);
        when(snapshot.isAllowedAccessToPatientRecord(789)).thenReturn(true);

        assertThat(LabPatientAccess.visibleResults(original, security, routings, login))
                .containsExactly(open, unassigned, otherSource, noRoutes, mixed, open);
        assertThat(original).containsExactly(open, shared, unassigned, otherSource, noRoutes, mixed, open);
        assertThat(open.isMatchedToPatient()).isTrue();
        assertThat(otherSource.isMatchedToPatient()).isTrue();
        assertThat(unassigned.isMatchedToPatient()).isFalse();
        assertThat(noRoutes.isMatchedToPatient()).isFalse();
        assertThat(mixed.isMatchedToPatient).isNull();
        verify(snapshot).isAllowedAccessToPatientRecord(123);
        verify(snapshot).isAllowedAccessToPatientRecord(456);
        verify(snapshot).isAllowedAccessToPatientRecord(789);
        verifyNoMoreInteractions(snapshot);
        verify(routings, times(2)).findDemographicNosByLabTypeAndLabNos(anyString(), anyCollection());
        verifyNoMoreInteractions(routings);
    }

    @Test
    void shouldSkipMalformedIdentitiesAndPreserveSpecialRowColours_whenNoReportHasAPatient() {
        var unrouted = result("77", "HL7");
        var previouslyMatched = result("88", "HL7");
        previouslyMatched.isMatchedToPatient = true;
        var hospital = result("99", "HRM");
        var document = result("99", "DOC");
        var rows = List.of(result("0", "HL7"), result("42", null), result("2147483648", "HL7"),
                unrouted, previouslyMatched, hospital, document);
        when(routings.findDemographicNosByLabTypeAndLabNos("HL7", Set.of(77, 88)))
                .thenReturn(Map.of(77, java.util.Collections.singleton(null), 88, Set.of(0)));

        assertThat(LabPatientAccess.visibleResults(rows, security, routings, login))
                .containsExactly(unrouted, previouslyMatched, hospital, document);
        assertThat(unrouted.isMatchedToPatient()).isFalse();
        assertThat(previouslyMatched.isMatchedToPatient()).isTrue();
        assertThat(hospital.isMatchedToPatient).isNull();
        assertThat(document.isMatchedToPatient).isNull();
        verify(routings).findDemographicNosByLabTypeAndLabNos("HL7", Set.of(77, 88));
        verify(routings).findDemographicNosByLabTypeAndLabNos("HRM", Set.of(99));
        verify(routings).findDemographicNosByLabTypeAndLabNos("DOC", Set.of(99));
        verifyNoMoreInteractions(routings);
        verify(security, never()).readOnlySnapshot(any(), anyCollection());
    }

    @Test
    void shouldFailClosed_whenBatchOwnershipCannotBeRead() {
        when(routings.findDemographicNosByLabTypeAndLabNos("HL7", Set.of(77))).thenReturn(null);
        assertThatThrownBy(() -> LabPatientAccess.visibleResults(List.of(result("77", "HL7")), security, routings, login))
                .isInstanceOf(SecurityException.class);
    }

    private LabResultData result(String id, String source) {
        var value = new LabResultData();
        value.labType = source;
        value.segmentID = id;
        return value;
    }

    @ParameterizedTest @ValueSource(strings={"GET","HEAD"})
    void printRefusesTheActualLockedPatientBeforeAuditHeadersFactoryOrTemporaryFiles(String method){request.setMethod(method);owner(77,"HL7",123);locked(123);request.setParameter("demographicNo","456");request.setParameter("providerNo","foreign");
        try(MockedConstruction<LabPDFCreator> pdf=mockConstruction(LabPDFCreator.class)){
            assertThatThrownBy(this::print).isInstanceOf(SecurityException.class);assertThat(pdf.constructed()).isEmpty();factory.verifyNoInteractions();audit.verifyNoInteractions();assertThat(response.getContentType()).isNull();assertThat(response.getHeader("Content-Disposition")).isNull();assertThat(response.getContentAsByteArray()).isEmpty();}}
    @ParameterizedTest @ValueSource(ints={0,123})
    void printPreservesNativePdfRenderingForAnUnlockedOrUnassignedLab(int patient)throws Exception{owner(77,"HL7",patient);MessageHandler handler=mock(MessageHandler.class);when(handler.getPatientName()).thenReturn("Allowed Patient");when(handler.getHeaders()).thenReturn(new ArrayList<>(List.of("LAB")));factory.when(()->Factory.getHandler("77")).thenReturn(handler);
        try(MockedConstruction<LabPDFCreator> pdf=mockConstruction(LabPDFCreator.class,(mock,context)->{
            OutputStream output=(OutputStream)context.arguments().get(0);doAnswer(call->{output.write("%PDF-allowed-lab %%EOF".getBytes(StandardCharsets.UTF_8));return null;}).when(mock).printPdf();doAnswer(call->{Files.copy(((File)call.getArgument(0)).toPath(),(OutputStream)call.getArgument(1));return null;}).when(mock).addEmbeddedDocuments(any(File.class),any(OutputStream.class));})){
            assertThat(print()).isNull();assertThat(response.getContentType()).isEqualTo("application/pdf");assertThat(response.getContentAsString()).isEqualTo("%PDF-allowed-lab %%EOF");assertThat(pdf.constructed()).hasSize(1);if(patient>0)verify(security).isAllowedAccessToPatientRecord(login,patient);else verify(security,never()).isAllowedAccessToPatientRecord(any(),anyInt());}}
    @Test void unresolvedOwnershipLookupCannotSilentlyTreatKnownLabAsUnassigned(){when(routings.findByLabNoAndLabType(77,"HL7")).thenReturn(null);assertThatThrownBy(()->execute(Gate.DISPLAY)).isInstanceOf(SecurityException.class);factory.verifyNoInteractions();}
    @Test void forwardedJspSelectionPreflightRefusesEveryLockedVersionBeforeAnyParser(){
        owner(77,"HL7",456);owner(88,"HL7",123);locked(123);
        assertThatThrownBy(()->LabPatientAccess.requireLabs(security,routings,login,new String[]{"77","88"},"HL7")).isInstanceOf(SecurityException.class);
        verify(security).isAllowedAccessToPatientRecord(login,456);verify(security).isAllowedAccessToPatientRecord(login,123);factory.verifyNoInteractions();
    }
    @Test void forwardedJspSelectionKeepsUnassignedAndDeduplicatesItsCompleteSet(){
        LabPatientAccess.requireLabs(security,routings,login,new String[]{"77","77","88"},"HL7");
        verify(routings,times(1)).findByLabNoAndLabType(77,"HL7");verify(routings,times(1)).findByLabNoAndLabType(88,"HL7");
    }
    private String javaSource(String relative)throws Exception{
        String configured=System.getenv("LAB_PATIENT_READ_SOURCE_ROOT");
        java.nio.file.Path root=java.nio.file.Path.of(configured==null?System.getProperty("user.dir"):configured);
        return Files.readString(root.resolve("src/main/java/io/github/carlos_emr/carlos/lab/pageUtil/"+relative));
    }
    @Test void nativeLabListFiltersActualRowsBeforeGroupingAndRendering()throws Exception{
        String assembler=javaSource("DemographicLabViewModelAssembler.java");
        int populate=assembler.indexOf("ArrayList<LabResultData> labs = comLab.populateLabResultsData");
        int filter=assembler.indexOf("labs = LabPatientAccess.visibleResults(");
        int group=assembler.indexOf("labs = CommonLabResultData.latestVisibleVersions(labs);");
        assertThat(populate).isNotNegative();assertThat(filter).isGreaterThan(populate);assertThat(group).isGreaterThan(filter);
    }
    @Test void forwardedNativeLabDisplayPreflightsEachSelectedSetBeforeEitherHl7Parser()throws Exception{
        String assembler=javaSource("LabDisplayViewModelAssembler.java");
        int all=assembler.indexOf("if (showAll) {", assembler.indexOf("versionChainReliable = display.reliable();"));
        int first=assembler.indexOf("LabPatientAccess.requireLabs(",all);
        int firstParser=assembler.indexOf("handlers.add(Factory.getHandler(",all);
        assertThat(all).isPositive();assertThat(first).isBetween(all,firstParser-1);
        int singleBranch=assembler.indexOf("multiLabId = resolvedLabIds;",all);
        assertThat(singleBranch).isPositive();
        assertThat(assembler.indexOf("LabPatientAccess.requireLabs(", assembler.indexOf("if (remoteFacilityId == null) {")))
                .isBetween(assembler.indexOf("if (remoteFacilityId == null) {"), firstParser-1);
    }

    private void printableReport(String kind) {
        owner(77, "HL7", 456);
        MessageHandler handler = mock(MessageHandler.class);
        when(handler.getPatientName()).thenReturn("FAKE Patient");
        when(handler.getHeaders()).thenReturn(new ArrayList<>(List.of(kind)));
        factory.when(() -> Factory.getHandler("77")).thenReturn(handler);
    }

    /** The error page must not reach the user as a file that carries the name of the patient. */
    @ParameterizedTest
    @ValueSource(strings = {"LAB", "CELLPATHR"})
    void shouldShowTheReportWithTheReason_whenItCannotBePrinted(String kind) throws Exception {
        printableReport(kind);

        try (MockedConstruction<LabPDFCreator> pdf = mockConstruction(LabPDFCreator.class, (creator, context) -> {
            doThrow(new IOException("FAKE failure")).when(creator).printPdf();
            doThrow(new IOException("FAKE failure")).when(creator).printRtf();
        })) {
            assertThat(print()).isEqualTo("lab/CA/ALL/labDisplay");
            assertThat(pdf.constructed()).hasSize(1);
        }

        assertThat(response.getContentType()).isNull();
        assertThat(response.getHeader("Content-Disposition")).isNull();
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @Test
    void shouldSendRtf_whenTheLaboratorySentRtf() throws Exception {
        printableReport("CELLPATHR");

        try (MockedConstruction<LabPDFCreator> pdf = mockConstruction(LabPDFCreator.class, (creator, context) -> {
            OutputStream file = (OutputStream) context.arguments().get(0);
            doAnswer(call -> {
                file.write("{\\rtf1 FAKE}".getBytes(StandardCharsets.UTF_8));
                return null;
            }).when(creator).printRtf();
        })) {
            assertThat(print()).isNull();
            assertThat(pdf.constructed()).hasSize(1);
        }

        assertThat(response.getContentAsString()).isEqualTo("{\\rtf1 FAKE}");
        assertThat(response.getContentType()).startsWith("text/rtf");
        assertThat(response.getHeader("Content-Disposition"))
                .isEqualTo("attachment; filename=\"FAKE_Patient_LabReport.rtf\"");
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
    }

    /** The patient of a printed lab is the one it is filed under, never the one the request names. */
    @ParameterizedTest
    @CsvSource(value = {"456, 456", "0, NULL"}, nullValues = "NULL")
    void shouldLogTheRoutedPatient_whenALabIsPrinted(int routed, String logged) throws Exception {
        owner(77, "HL7", routed);
        request.setParameter("demographicNo", "123");
        LabPrintoutComposer printouts = mock(LabPrintoutComposer.class);

        PageRequests.answer(new LabDisplayController(security, routings, printouts,
                mock(io.github.carlos_emr.carlos.commn.dao.ConsultDocsDao.class),
                mock(io.github.carlos_emr.carlos.commn.dao.ConsultResponseDocDao.class),
                mock(io.github.carlos_emr.carlos.commn.dao.LabPatientPhysicianInfoDao.class),
                mock(io.github.carlos_emr.carlos.commn.dao.EFormDocsDao.class),
                mock(io.github.carlos_emr.carlos.commn.dao.LabTestResultsDao.class),
                mock(io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao.class),
                mock(io.github.carlos_emr.carlos.commn.dao.MdsMSHDao.class),
                mock(io.github.carlos_emr.carlos.lab.pageUtil.LabDisplayViewModelAssembler.class),
                mock(io.github.carlos_emr.carlos.lab.pageUtil.LabDisplayAjaxViewModelAssembler.class),
                mock(io.github.carlos_emr.carlos.lab.pageUtil.CmlLabDisplayViewModelAssembler.class),
                mock(io.github.carlos_emr.carlos.lab.pageUtil.PathNetLabDisplayViewModelAssembler.class),
                mock(io.github.carlos_emr.carlos.mds.web.MdsSegmentDisplayViewModelAssembler.class)), "print", security, request, response);

        verify(printouts).write(77, response);

        audit.verify(() -> LogAction.addLog("test-provider", LogConst.READ, LogConst.CON_HL7_LAB, "77",
                request.getRemoteAddr(), logged));
        audit.verifyNoMoreInteractions();
    }
}
