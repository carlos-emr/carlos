/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 */
package io.github.carlos_emr.carlos.hospitalReportManager;

import io.github.carlos_emr.carlos.commn.dao.IncomingLabRulesDao;
import io.github.carlos_emr.carlos.commn.model.IncomingLabRules;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentCommentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentSubClassDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentComment;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentSubClass;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToProvider;
import io.github.carlos_emr.carlos.hospitalReportManager.service.HrmProviderRoutingService;
import io.github.carlos_emr.carlos.lab.service.MrpRoutingService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Contract coverage for the HRM report viewer's modify endpoint.
 *
 * <p>The reply shape is the point of these tests. The endpoint used to forward to a
 * {@code text/html} JSP fragment, which the response-decorating filters were free to append a
 * {@code <script>} block to; {@code hrmActions.js} wrote that body into the page, so a clinician
 * adding a comment saw JavaScript printed beside the comment box. Pinning
 * {@code application/json} plus {@link ActionSupport#NONE} keeps those filters off the body.
 */
@Tag("unit")
@Tag("security")
@DisplayName("HRMModifyDocument2Action")
class HRMModifyDocument2ActionUnitTest extends CarlosUnitTestBase {

    private HRMDocumentDao hrmDocumentDao;
    private HRMDocumentToDemographicDao hrmDocumentToDemographicDao;
    private HRMDocumentToProviderDao hrmDocumentToProviderDao;
    private HRMDocumentSubClassDao hrmDocumentSubClassDao;
    private HRMDocumentCommentDao hrmDocumentCommentDao;
    private IncomingLabRulesDao incomingLabRulesDao;
    private MrpRoutingService mrpRoutingService;
    private SecurityInfoManager securityInfoManager;
    private PlatformTransactionManager transactions;
    private TransactionStatus transactionStatus;

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private MockedStatic<ServletActionContext> servletActionContextMock;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private LoggedInInfo loggedInInfo;

    @BeforeEach
    void setUp() {
        var patients = createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.DemographicDao.class);
        when(patients.getDemographicById(anyInt())).thenReturn(new io.github.carlos_emr.carlos.commn.model.Demographic());
        hrmDocumentDao = mock(HRMDocumentDao.class);
        hrmDocumentToDemographicDao = mock(HRMDocumentToDemographicDao.class);
        hrmDocumentToProviderDao = mock(HRMDocumentToProviderDao.class);
        hrmDocumentSubClassDao = mock(HRMDocumentSubClassDao.class);
        hrmDocumentCommentDao = mock(HRMDocumentCommentDao.class);
        incomingLabRulesDao = mock(IncomingLabRulesDao.class);
        securityInfoManager = mock(SecurityInfoManager.class);
        transactions = mock(PlatformTransactionManager.class);
        transactionStatus = new SimpleTransactionStatus();
        when(transactions.getTransaction(any())).thenReturn(transactionStatus);
        when(hrmDocumentDao.findForUpdate(anyInt())).thenReturn(new HRMDocument());
        registerMock(PlatformTransactionManager.class, transactions);

        registerMock(HRMDocumentDao.class, hrmDocumentDao);
        registerMock(HRMDocumentToDemographicDao.class, hrmDocumentToDemographicDao);
        registerMock(HRMDocumentToProviderDao.class, hrmDocumentToProviderDao);
        registerMock(HRMDocumentSubClassDao.class, hrmDocumentSubClassDao);
        registerMock(HRMDocumentCommentDao.class, hrmDocumentCommentDao);
        registerMock(IncomingLabRulesDao.class, incomingLabRulesDao);
        // The real routing service over the mocked DAOs, so assignProvider is still verified at
        // the DAO level; Provider Linking Rules are stubbed per test.
        registerMock(HrmProviderRoutingService.class,
                new HrmProviderRoutingService(hrmDocumentToProviderDao, incomingLabRulesDao));
        mrpRoutingService = mock(MrpRoutingService.class);
        registerMock(MrpRoutingService.class, mrpRoutingService);
        registerMock(SecurityInfoManager.class, securityInfoManager);

        request = new MockHttpServletRequest("POST", "/hospitalReportManager/Modify");
        response = new MockHttpServletResponse();

        servletActionContextMock = mockStatic(ServletActionContext.class);
        servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(request);
        servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(response);

        loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(request))
                .thenReturn(loggedInInfo);
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_hrm"), eq("w"), isNull()))
                .thenReturn(true);
    }

    @AfterEach
    void tearDown() {
        if (loggedInInfoMock != null) {
            loggedInInfoMock.close();
        }
        if (servletActionContextMock != null) {
            servletActionContextMock.close();
        }
    }

    @Test
    @DisplayName("should reject GET before any DAO write")
    void shouldRejectGet_beforeAnyDaoWrite() throws Exception {
        request.setMethod("GET");
        request.addParameter("method", "addComment");
        request.addParameter("reportId", "7");
        request.addParameter("comment", "note");

        String result = new HRMModifyDocument2Action().execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        verifyNoInteractions(hrmDocumentCommentDao);
        verifyNoInteractions(securityInfoManager);
    }

    @Test
    @DisplayName("should reject HEAD before any DAO write")
    void shouldRejectHead_beforeAnyDaoWrite() throws Exception {
        request.setMethod("HEAD");
        request.addParameter("method", "signOff");
        request.addParameter("reportId", "7");
        request.addParameter("signedOff", "1");

        String result = new HRMModifyDocument2Action().execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        verifyNoInteractions(hrmDocumentToProviderDao);
    }

    @Test
    @DisplayName("should reply with JSON rather than an HTML fragment when a comment is added")
    void shouldReplyWithJson_whenCommentIsAdded() throws Exception {
        request.addParameter("method", "addComment");
        request.addParameter("reportId", "7");
        request.addParameter("comment", "follow up with patient");

        String result = new HRMModifyDocument2Action().execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getContentType()).startsWith("application/json");
        assertThat(response.getContentAsString()).isEqualTo("{\"success\":true,\"message\":\"Success\"}");
        verify(hrmDocumentCommentDao).merge(any(HRMDocumentComment.class));
    }

    @Test
    @DisplayName("should reply with a failure message when the comment cannot be persisted")
    void shouldReplyWithFailure_whenCommentCannotBePersisted() throws Exception {
        doThrow(new RuntimeException("boom")).when(hrmDocumentCommentDao).merge(any(HRMDocumentComment.class));
        request.addParameter("method", "addComment");
        request.addParameter("reportId", "7");
        request.addParameter("comment", "follow up with patient");

        String result = new HRMModifyDocument2Action().execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getContentAsString())
                .isEqualTo("{\"success\":false,\"message\":\"Error encountered\"}");
    }

    @Test
    @DisplayName("should reply with JSON when a description is set")
    void shouldReplyWithJson_whenDescriptionIsSet() throws Exception {
        when(hrmDocumentDao.find(7)).thenReturn(null);
        request.addParameter("method", "setDescription");
        request.addParameter("reportId", "7");
        request.addParameter("description", "CT chest");

        String result = new HRMModifyDocument2Action().execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getContentType()).startsWith("application/json");
        // No such document: the viewer must be told the description did NOT take.
        assertThat(response.getContentAsString())
                .isEqualTo("{\"success\":false,\"message\":\"Error encountered\"}");
    }

    /**
     * HRMDocument.description is a utf8mb4 VARCHAR(255), like document.docdesc: the packaged
     * database cut a longer description to 255 characters without a word. "😀" is one
     * character in the column and two Java chars.
     */
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"d", "😀"})
    @DisplayName("should refuse a description one character longer than the column, storing nothing")
    void shouldRefuseTheDescriptionWithoutWriting_whenItIsOneCharacterLongerThanTheColumn(String character) throws Exception {
        HRMDocument document = new HRMDocument();
        document.setDescription("Earlier description");
        when(hrmDocumentDao.find(7)).thenReturn(document);
        request.addParameter("method", "setDescription");
        request.addParameter("reportId", "7");
        request.addParameter("description", character.repeat(HRMDocument.DESCRIPTION_MAX_LENGTH + 1));

        String result = new HRMModifyDocument2Action().execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getContentType()).startsWith("application/json");
        String message = java.util.ResourceBundle.getBundle("oscarResources", request.getLocale())
                .getString("dms.error.descriptionTooLong");
        assertThat(new com.fasterxml.jackson.databind.ObjectMapper().readTree(response.getContentAsString()))
                .isEqualTo(new com.fasterxml.jackson.databind.ObjectMapper().createObjectNode()
                        .put("success", false).put("message", message));
        verify(hrmDocumentDao, never()).merge(any());
        assertThat(document.getDescription()).isEqualTo("Earlier description");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"d", "😀"})
    @DisplayName("should store a description that fills the column exactly")
    void shouldStoreTheWholeDescription_whenItFillsTheColumnExactly(String character) throws Exception {
        HRMDocument document = new HRMDocument();
        when(hrmDocumentDao.find(7)).thenReturn(document);
        String description = character.repeat(HRMDocument.DESCRIPTION_MAX_LENGTH);
        request.addParameter("method", "setDescription");
        request.addParameter("reportId", "7");
        request.addParameter("description", description);

        new HRMModifyDocument2Action().execute();

        assertThat(response.getContentAsString()).isEqualTo("{\"success\":true,\"message\":\"Success\"}");
        verify(hrmDocumentDao).merge(document);
        assertThat(document.getDescription()).isEqualTo(description);
    }

    @Test
    @DisplayName("should reject a sign-off that names no report")
    void shouldRejectSignOff_whenNoReportIsNamed() throws Exception {
        request.addParameter("method", "signOff");
        request.addParameter("signedOff", "1");

        String result = new HRMModifyDocument2Action().execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        assertThat(response.getContentAsString())
                .isEqualTo("{\"success\":false,\"message\":\"Error encountered\"}");
        verifyNoInteractions(hrmDocumentToProviderDao);
    }

    @Test
    @DisplayName("should reject a sign-off naming more than one report")
    void shouldRejectSignOff_whenMoreThanOneReportIsNamed() throws Exception {
        // One success flag and one clearedCount cannot honestly describe a partly-applied batch:
        // a first report that persisted and a second that threw would report failure, the viewer
        // would suppress the inbox notification, and the report already signed off in the database
        // would sit in the inbox until a full reload. Nothing is written at all instead.
        request.addParameter("method", "signOff");
        request.addParameter("reportId", new String[] {"7", "8"});
        request.addParameter("signedOff", new String[] {"1", "1"});

        String result = new HRMModifyDocument2Action().execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        assertThat(response.getContentAsString())
                .isEqualTo("{\"success\":false,\"message\":\"Error encountered\"}");
        verifyNoInteractions(hrmDocumentToProviderDao);
    }

    @Test
    @DisplayName("should report nothing cleared when the sign-off write throws")
    void shouldReportNothingCleared_whenSignOffWriteThrows() throws Exception {
        // success=false and clearedCount>0 together would let the viewer and the database
        // disagree, so a failed write reports zero.
        when(hrmDocumentToProviderDao.findByHrmDocumentIdAndProviderNoList(eq(7), anyString()))
                .thenThrow(new RuntimeException("boom"));
        stubReportExists(7);
        request.addParameter("method", "signOff");
        request.addParameter("reportId", "7");
        request.addParameter("signedOff", "1");

        new HRMModifyDocument2Action().execute();

        assertThat(response.getContentAsString())
                .isEqualTo("{\"success\":false,\"message\":\"Error encountered\",\"clearedCount\":0}");
    }

    @Test
    @DisplayName("should reject a sign-off whose signedOff flag is missing")
    void shouldRejectSignOff_whenSignedOffFlagIsMissing() throws Exception {
        request.addParameter("method", "signOff");
        request.addParameter("reportId", "7");

        new HRMModifyDocument2Action().execute();

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        verifyNoInteractions(hrmDocumentToProviderDao);
    }

    @Test
    @DisplayName("should report one cleared routing row when a sign-off takes")
    void shouldReportOneClearedRow_whenSignOffTakes() throws Exception {
        HRMDocumentToProvider mapping = new HRMDocumentToProvider();
        mapping.setHrmDocumentId(7);
        mapping.setProviderNo("999998");
        mapping.setSignedOff(0);
        when(hrmDocumentToProviderDao.findByHrmDocumentIdAndProviderNoList(eq(7), eq("999998")))
                .thenReturn(java.util.List.of(mapping));
        stubReportExists(7);
        request.addParameter("method", "signOff");
        request.addParameter("reportId", "7");
        request.addParameter("signedOff", "1");

        String result = new HRMModifyDocument2Action().execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getContentAsString())
                .isEqualTo("{\"success\":true,\"message\":\"Success\",\"clearedCount\":1}");
    }

    @Test
    @DisplayName("should report no cleared row when the report was already signed off")
    void shouldReportNoClearedRow_whenReportWasAlreadySignedOff() throws Exception {
        // The inbox badge counts routing rows and is adjusted client-side. Claiming a row was
        // cleared when it had already left the inbox walks that badge below the truth until the
        // clinician reloads the page.
        HRMDocumentToProvider mapping = new HRMDocumentToProvider();
        mapping.setHrmDocumentId(7);
        mapping.setProviderNo("999998");
        mapping.setSignedOff(1);
        when(hrmDocumentToProviderDao.findByHrmDocumentIdAndProviderNoList(eq(7), eq("999998")))
                .thenReturn(java.util.List.of(mapping));
        stubReportExists(7);
        request.addParameter("method", "signOff");
        request.addParameter("reportId", "7");
        request.addParameter("signedOff", "1");

        String result = new HRMModifyDocument2Action().execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getContentAsString()).contains("\"clearedCount\":0");
    }

    @Test
    @DisplayName("should report no cleared row when a sign-off is revoked")
    void shouldReportNoClearedRow_whenSignOffIsRevoked() throws Exception {
        HRMDocumentToProvider mapping = new HRMDocumentToProvider();
        mapping.setHrmDocumentId(7);
        mapping.setProviderNo("999998");
        mapping.setSignedOff(1);
        when(hrmDocumentToProviderDao.findByHrmDocumentIdAndProviderNoList(eq(7), eq("999998")))
                .thenReturn(java.util.List.of(mapping));
        stubReportExists(7);
        request.addParameter("method", "signOff");
        request.addParameter("reportId", "7");
        request.addParameter("signedOff", "0");

        new HRMModifyDocument2Action().execute();

        assertThat(response.getContentAsString()).contains("\"clearedCount\":0");
    }

    @Test
    @DisplayName("should report no cleared row when the routing row had to be created")
    void shouldReportNoClearedRow_whenRoutingRowHadToBeCreated() throws Exception {
        // No routing row for this provider and no unclaimed one either, so sign-off creates a row
        // that never sat in anybody's inbox. Counting it would decrement a badge for an item that
        // badge had never counted — signing off a standalone report does exactly this.
        when(hrmDocumentToProviderDao.findByHrmDocumentIdAndProviderNoList(eq(7), anyString()))
                .thenReturn(java.util.List.of());
        stubReportExists(7);
        request.addParameter("method", "signOff");
        request.addParameter("reportId", "7");
        request.addParameter("signedOff", "1");

        String result = new HRMModifyDocument2Action().execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getContentAsString()).contains("\"clearedCount\":0");
        verify(hrmDocumentToProviderDao).persist(any(HRMDocumentToProvider.class));
    }

    @Test
    @DisplayName("should reject a signedOff value the inbox cannot see")
    void shouldRejectSignedOffValue_thatInboxCannotSee() throws Exception {
        // 2 is the DAO's "any" sentinel, not a state: a row persisted as 2 matches neither the
        // unsigned (=0) nor the signed-off (=1) query, so the report vanishes from every view.
        request.addParameter("method", "signOff");
        request.addParameter("reportId", "7");
        request.addParameter("signedOff", "2");

        String result = new HRMModifyDocument2Action().execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        verifyNoInteractions(hrmDocumentToProviderDao);
    }

    @Test
    @DisplayName("should reject a signedOff value that is not a number")
    void shouldRejectSignedOffValue_thatIsNotANumber() throws Exception {
        request.addParameter("method", "signOff");
        request.addParameter("reportId", "7");
        request.addParameter("signedOff", "yes");

        new HRMModifyDocument2Action().execute();

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        verifyNoInteractions(hrmDocumentToProviderDao);
    }

    @Test
    @DisplayName("should report no cleared row when the previous signedOff was null")
    void shouldReportNoClearedRow_whenPreviousSignedOffWasNull() throws Exception {
        // signedOff is nullable (int(11) DEFAULT NULL) and the badge counts "signedOff=0"
        // exactly, which SQL does not match against NULL — so a legacy null row was never in the
        // count, and reporting it as cleared would walk the badge below the server's figure.
        HRMDocumentToProvider legacyRow = new HRMDocumentToProvider();
        legacyRow.setHrmDocumentId(7);
        legacyRow.setProviderNo("999998");
        legacyRow.setSignedOff(null);
        when(hrmDocumentToProviderDao.findByHrmDocumentIdAndProviderNoList(eq(7), eq("999998")))
                .thenReturn(java.util.List.of(legacyRow));
        stubReportExists(7);
        request.addParameter("method", "signOff");
        request.addParameter("reportId", "7");
        request.addParameter("signedOff", "1");

        new HRMModifyDocument2Action().execute();

        assertThat(response.getContentAsString()).contains("\"success\":true");
        assertThat(response.getContentAsString()).contains("\"clearedCount\":0");
        // The row is still signed off — only the badge arithmetic is withheld.
        assertThat(legacyRow.getSignedOff()).isEqualTo(1);
    }

    @Test
    @DisplayName("should refuse a sub-class that belongs to another report")
    void shouldRefuseSubClass_thatBelongsToAnotherReport() throws Exception {
        // No setId: the id is JPA-assigned, and the DAO stub below is what supplies this row.
        HRMDocumentSubClass otherReportsSubClass = new HRMDocumentSubClass();
        otherReportsSubClass.setHrmDocumentId(999);
        when(hrmDocumentSubClassDao.find(55)).thenReturn(otherReportsSubClass);
        request.addParameter("method", "makeActiveSubClass");
        request.addParameter("reportId", "7");
        request.addParameter("subClassId", "55");

        String result = new HRMModifyDocument2Action().execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getContentAsString())
                .isEqualTo("{\"success\":false,\"message\":\"Error encountered\"}");
        // The report's own sub-classes must be left alone: deactivating first would have stranded
        // it with none active while still reporting success.
        verify(hrmDocumentSubClassDao, never()).setAllSubClassesForDocumentAsInactive(anyInt());
        verify(hrmDocumentSubClassDao, never()).merge(any(HRMDocumentSubClass.class));
    }

    @Test
    @DisplayName("should refuse a sub-class id that no longer exists")
    void shouldRefuseSubClassId_thatNoLongerExists() throws Exception {
        when(hrmDocumentSubClassDao.find(55)).thenReturn(null);
        request.addParameter("method", "makeActiveSubClass");
        request.addParameter("reportId", "7");
        request.addParameter("subClassId", "55");

        new HRMModifyDocument2Action().execute();

        assertThat(response.getContentAsString()).contains("\"success\":false");
        verify(hrmDocumentSubClassDao, never()).setAllSubClassesForDocumentAsInactive(anyInt());
    }

    @Test
    @DisplayName("should activate a sub-class that belongs to the report")
    void shouldActivateSubClass_thatBelongsToTheReport() throws Exception {
        HRMDocumentSubClass ownSubClass = new HRMDocumentSubClass();
        ownSubClass.setHrmDocumentId(7);
        when(hrmDocumentSubClassDao.find(55)).thenReturn(ownSubClass);
        request.addParameter("method", "makeActiveSubClass");
        request.addParameter("reportId", "7");
        request.addParameter("subClassId", "55");

        new HRMModifyDocument2Action().execute();

        assertThat(response.getContentAsString()).contains("\"success\":true");
        verify(hrmDocumentSubClassDao).setAllSubClassesForDocumentAsInactive(7);
        verify(hrmDocumentSubClassDao).merge(ownSubClass);
        assertThat(ownSubClass.isActive()).isTrue();
    }

    @Test
    @DisplayName("should report failure when the category report cannot be found")
    void shouldReportFailure_whenCategoryReportCannotBeFound() throws Exception {
        when(hrmDocumentDao.find(7)).thenReturn(null);
        request.addParameter("method", "updateCategory");
        request.addParameter("reportId", "7");
        request.addParameter("categoryId", "3");

        String result = new HRMModifyDocument2Action().execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getContentAsString())
                .isEqualTo("{\"success\":false,\"message\":\"Error encountered\"}");
    }

    @Test
    @DisplayName("should report failure when the category id is not a number")
    void shouldReportFailure_whenCategoryIdIsNotANumber() throws Exception {
        request.addParameter("method", "updateCategory");
        request.addParameter("reportId", "7");
        request.addParameter("categoryId", "not-a-number");

        new HRMModifyDocument2Action().execute();

        // The old nested catch swallowed this and still answered "Success", so the viewer
        // relabelled the category for a change the database never took.
        assertThat(response.getContentAsString())
                .isEqualTo("{\"success\":false,\"message\":\"Error encountered\"}");
        verifyNoInteractions(hrmDocumentDao);
    }

    @Test
    @DisplayName("should reject an unrecognised dispatch rather than report success")
    void shouldRejectUnrecognisedDispatch_ratherThanReportSuccess() throws Exception {
        request.addParameter("method", "definitelyNotAMethod");

        String result = new HRMModifyDocument2Action().execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        assertThat(response.getContentAsString()).contains("\"success\":false");
    }

    @Test
    @DisplayName("should throw SecurityException when HRM write rights are missing")
    void shouldThrowSecurityException_whenHrmWriteRightsAreMissing() {
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_hrm"), eq("w"), isNull()))
                .thenReturn(false);
        request.addParameter("method", "addComment");
        request.addParameter("reportId", "7");

        HRMModifyDocument2Action action = new HRMModifyDocument2Action();

        assertThatThrownBy(action::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_hrm)");
        verifyNoInteractions(hrmDocumentCommentDao);
    }

    /**
     * Makes report 7 a real HRM document.
     *
     * <p>signOff refuses an id that names nothing, so every test that expects the routing row to
     * be reached has to say the report exists.</p>
     */
    private void stubReportExists(int reportId) {
        when(hrmDocumentDao.find(reportId)).thenReturn(new HRMDocument());
    }

    @Test
    @DisplayName("should reject sign-off when the report id names no document")
    void shouldRejectSignOff_whenReportIdNamesNoDocument() throws Exception {
        // Parsing used to be the only check. With no routing row to update, signOff PERSISTS one
        // pointing at a document that does not exist; HRMResultsData then walks every routing row
        // and calls hrmDocumentDao.findById(id).get(0) with no emptiness guard, so one forged
        // sign-off throws on every later inbox load for that provider.
        when(hrmDocumentDao.find(4242)).thenReturn(null);
        request.addParameter("method", "signOff");
        request.addParameter("reportId", "4242");
        request.addParameter("signedOff", "1");

        String result = new HRMModifyDocument2Action().execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        assertThat(response.getContentAsString()).contains("\"success\":false");
        verify(hrmDocumentToProviderDao, never()).persist(any(HRMDocumentToProvider.class));
        verify(hrmDocumentToProviderDao, never()).merge(any(HRMDocumentToProvider.class));
    }

    @Test
    @DisplayName("should answer JSON when the document lookup itself throws")
    void shouldAnswerJson_whenDocumentLookupThrows() throws Exception {
        // The lookup sat outside the try that turns handler failures into JSON, so a DAO
        // failure escaped the action, Struts resolved the document package's global `error`
        // result, and /Modify replied with an HTML error page — which hrmModify() requested as
        // dataType "json", so jQuery's parse threw into a catch the clinician never sees.
        when(hrmDocumentDao.find(7)).thenThrow(new RuntimeException("database down"));
        request.addParameter("method", "signOff");
        request.addParameter("reportId", "7");
        request.addParameter("signedOff", "1");

        String result = new HRMModifyDocument2Action().execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        assertThat(response.getContentType()).startsWith("application/json");
        assertThat(response.getContentAsString())
                .isEqualTo("{\"success\":false,\"message\":\"Error encountered\",\"clearedCount\":0}");
        verifyNoInteractions(hrmDocumentToProviderDao);
    }

    @Test
    @DisplayName("should reject sign-off when the report id is not a number")
    void shouldRejectSignOff_whenReportIdIsNotANumber() throws Exception {
        request.addParameter("method", "signOff");
        request.addParameter("reportId", "seven");
        request.addParameter("signedOff", "1");

        String result = new HRMModifyDocument2Action().execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        verifyNoInteractions(hrmDocumentToProviderDao);
    }

    @Test
    @DisplayName("should report failure when clearing the existing demographic link throws")
    void shouldReportFailure_whenClearingExistingDemographicLinkThrows() throws Exception {
        // Writing the new link after a failed cleanup leaves the report on the old chart AND the
        // new one while the reply says "Success" — an HRM report on two patients at once.
        when(hrmDocumentToDemographicDao.deleteByHrmDocumentId(7))
                .thenThrow(new RuntimeException("database down"));
        permitPatient(123);
        request.addParameter("method", "assignDemographic");
        request.addParameter("reportId", "7");
        request.addParameter("demographicNo", "123");

        String result = new HRMModifyDocument2Action().execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getContentAsString()).contains("\"success\":false");
        verify(hrmDocumentToDemographicDao, never()).merge(any(HRMDocumentToDemographic.class));
        verify(hrmDocumentToDemographicDao, never()).persist(any(HRMDocumentToDemographic.class));
    }

    @Test
    @DisplayName("should sign off every duplicate routing row, not just the last one")
    void shouldSignOffEveryDuplicateRoutingRow_notJustTheLastOne() throws Exception {
        // HRMDocumentToProvider has no unique constraint on (hrmDocumentId, providerNo), and
        // findByHrmDocumentIdAndProviderNo returns results.get(size - 1). Signing off only that
        // row left the other signedOff=0 row behind, so the server kept listing the report while
        // the viewer had already hidden it — the "sign-off does nothing" the tester reported.
        stubReportExists(7);
        HRMDocumentToProvider first = new HRMDocumentToProvider();
        first.setHrmDocumentId(7);
        first.setProviderNo("999998");
        first.setSignedOff(0);
        HRMDocumentToProvider duplicate = new HRMDocumentToProvider();
        duplicate.setHrmDocumentId(7);
        duplicate.setProviderNo("999998");
        duplicate.setSignedOff(0);
        when(hrmDocumentToProviderDao.findByHrmDocumentIdAndProviderNoList(eq(7), eq("999998")))
                .thenReturn(java.util.List.of(first, duplicate));
        request.addParameter("method", "signOff");
        request.addParameter("reportId", "7");
        request.addParameter("signedOff", "1");

        String result = new HRMModifyDocument2Action().execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(first.getSignedOff()).isEqualTo(1);
        assertThat(duplicate.getSignedOff()).isEqualTo(1);
        verify(hrmDocumentToProviderDao, times(2)).merge(any(HRMDocumentToProvider.class));
        // Both rows were in the badge, so both leaving it is a decrement of two.
        assertThat(response.getContentAsString()).contains("\"clearedCount\":2");
    }

    @Test
    @DisplayName("should claim every unclaimed routing row when the provider has none")
    void shouldClaimEveryUnclaimedRoutingRow_whenProviderHasNone() throws Exception {
        stubReportExists(7);
        HRMDocumentToProvider unclaimed = new HRMDocumentToProvider();
        unclaimed.setHrmDocumentId(7);
        unclaimed.setProviderNo("-1");
        unclaimed.setSignedOff(0);
        when(hrmDocumentToProviderDao.findByHrmDocumentIdAndProviderNoList(eq(7), eq("999998")))
                .thenReturn(java.util.List.of());
        when(hrmDocumentToProviderDao.findByHrmDocumentIdAndProviderNoList(eq(7), eq("-1")))
                .thenReturn(java.util.List.of(unclaimed));
        request.addParameter("method", "signOff");
        request.addParameter("reportId", "7");
        request.addParameter("signedOff", "1");

        String result = new HRMModifyDocument2Action().execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(unclaimed.getProviderNo()).isEqualTo("999998");
        assertThat(unclaimed.getSignedOff()).isEqualTo(1);
        assertThat(response.getContentAsString()).contains("\"clearedCount\":1");
    }

    @Test
    @DisplayName("should roll back the subclass switch when activation fails")
    void shouldRollBackSubclassSwitch_whenActivationFails() throws Exception {
        HRMDocumentSubClass target = new HRMDocumentSubClass();
        target.setHrmDocumentId(7);
        when(hrmDocumentSubClassDao.find(55)).thenReturn(target);
        doThrow(new RuntimeException("database down")).when(hrmDocumentSubClassDao).merge(same(target));
        request.addParameter("method", "makeActiveSubClass");
        request.addParameter("reportId", "7");
        request.addParameter("subClassId", "55");

        String result = new HRMModifyDocument2Action().execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getContentAsString()).contains("\"success\":false");
        verify(transactions).rollback(transactionStatus);
        verify(transactions, never()).commit(any());
        verify(hrmDocumentSubClassDao).setAllSubClassesForDocumentAsInactive(7);
        verify(hrmDocumentSubClassDao).refresh(target);
    }

    @Test
    @DisplayName("should reject provider assignment when the report id names no document")
    void shouldRejectProviderAssignment_whenReportIdNamesNoDocument() throws Exception {
        // assignProvider CREATES routing rows — its own and one per forwarding rule — and
        // HRMDocumentToProvider has no foreign key. A row pointing at nothing makes
        // HRMResultsData's unguarded findById(id).get(0) throw on every later inbox load for
        // each provider routed, so one call can deny several inboxes at once. signOff already
        // guarded this; this door was still open.
        when(hrmDocumentDao.find(4242)).thenReturn(null);
        request.addParameter("method", "assignProvider");
        request.addParameter("reportId", "4242");
        request.addParameter("providerNo", "123");

        String result = new HRMModifyDocument2Action().execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        assertThat(response.getContentAsString()).contains("\"success\":false");
        verifyNoInteractions(hrmDocumentToProviderDao);
    }

    @Test
    @DisplayName("should answer JSON when the lookup behind a provider assignment throws")
    void shouldAnswerJson_whenLookupBehindProviderAssignmentThrows() throws Exception {
        when(hrmDocumentDao.find(7)).thenThrow(new RuntimeException("database down"));
        request.addParameter("method", "assignProvider");
        request.addParameter("reportId", "7");
        request.addParameter("providerNo", "123");

        String result = new HRMModifyDocument2Action().execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        assertThat(response.getContentType()).startsWith("application/json");
        verifyNoInteractions(hrmDocumentToProviderDao);
    }

    @Test
    @DisplayName("should not add a second routing row when the provider is already assigned")
    void shouldNotAddSecondRoutingRow_whenProviderIsAlreadyAssigned() throws Exception {
        // merge() on an entity with a null id INSERTS, and nothing stopped a repeat assignment
        // from manufacturing the duplicate rows the sign-off path then had to cope with.
        HRMDocumentToProvider existing = new HRMDocumentToProvider();
        existing.setHrmDocumentId(7);
        existing.setProviderNo("123");
        existing.setSignedOff(0);
        when(hrmDocumentToProviderDao.findByHrmDocumentIdAndProviderNoList(eq(7), eq("123")))
                .thenReturn(java.util.List.of(existing));
        stubReportExists(7);
        request.addParameter("method", "assignProvider");
        request.addParameter("reportId", "7");
        request.addParameter("providerNo", "123");

        String result = new HRMModifyDocument2Action().execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getContentAsString()).contains("\"success\":true");
        verify(hrmDocumentToProviderDao, never()).merge(any(HRMDocumentToProvider.class));
    }

    @Test
    void shouldUnlinkWithNullAuditActor_whenActorLookupReturnsNullAfterAuthorization() throws Exception {
        // execute() and removeDemographic() each authorize the real identity; only the later
        // audit-actor lookup inside the report lock comes back empty.
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(request))
                .thenReturn(loggedInInfo, loggedInInfo, null);
        request.addParameter("method", "removeDemographic");
        request.addParameter("reportId", "7");

        assertThat(new HRMModifyDocument2Action().execute()).isEqualTo(ActionSupport.NONE);

        assertThat(response.getContentAsString()).contains("\"success\":true");
        verify(hrmDocumentToDemographicDao).deleteByHrmDocumentId(7);
        verify(mrpRoutingService).routeMatchedHrmToMrp(7, null, null);
        verify(transactions).commit(transactionStatus);
    }

    @Test
    void shouldRefuseUnlink_whenSessionHasNoLoggedInInfo() {
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(null);
        request.addParameter("method", "removeDemographic");
        request.addParameter("reportId", "7");

        assertThatThrownBy(() -> new HRMModifyDocument2Action().execute())
                .isInstanceOf(SecurityException.class);

        verify(hrmDocumentToDemographicDao, never()).deleteByHrmDocumentId(anyInt());
        verifyNoInteractions(mrpRoutingService);
    }

    @Test
    @DisplayName("should route a matched report to the patient's MRP when provider linking rules are on")
    void shouldReportMrpRouted_whenLinkingRulesRouteToMrp() throws Exception {
        when(mrpRoutingService.routeMatchedHrmToMrp(7, 123, "999998")).thenReturn(true);
        permitPatient(123);
        request.addParameter("method", "assignDemographic");
        request.addParameter("reportId", "7");
        request.addParameter("demographicNo", "123");

        String result = new HRMModifyDocument2Action().execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getContentAsString()).contains("\"success\":true").contains("\"mrpRouted\":true");
        verify(hrmDocumentToDemographicDao).merge(any(HRMDocumentToDemographic.class));
        verify(mrpRoutingService).routeMatchedHrmToMrp(7, 123, "999998");
    }

    @Test
    @DisplayName("should report no MRP routing when provider linking rules are off")
    void shouldReportMrpNotRouted_whenLinkingRulesAreOff() throws Exception {
        permitPatient(123);
        request.addParameter("method", "assignDemographic");
        request.addParameter("reportId", "7");
        request.addParameter("demographicNo", "123");

        new HRMModifyDocument2Action().execute();

        assertThat(response.getContentAsString()).contains("\"success\":true").contains("\"mrpRouted\":false");
    }

    @Test
    @DisplayName("should roll the patient match back when MRP routing fails")
    void shouldRollBackMatch_whenMrpRoutingFails() throws Exception {
        // One transaction: a report matched to a patient but half-routed to the MRP would be
        // reported as a success the clinician cannot see is incomplete.
        when(mrpRoutingService.routeMatchedHrmToMrp(7, 123, "999998"))
                .thenThrow(new RuntimeException("database down"));
        permitPatient(123);
        request.addParameter("method", "assignDemographic");
        request.addParameter("reportId", "7");
        request.addParameter("demographicNo", "123");

        new HRMModifyDocument2Action().execute();

        assertThat(response.getContentAsString()).contains("\"success\":false").contains("\"mrpRouted\":false");
        verify(transactions).rollback(transactionStatus);
        verify(transactions, never()).commit(any());
    }

    @Test
    @DisplayName("should apply forwarding rules and clear unclaimed rows when a provider is assigned")
    void shouldApplyForwardingAndClearUnclaimed_whenProviderIsAssigned() throws Exception {
        stubReportExists(7);
        IncomingLabRules rule = new IncomingLabRules();
        rule.setFrwdProviderNo("456");
        io.github.carlos_emr.carlos.commn.model.IncomingLabRulesType hrmType =
                new io.github.carlos_emr.carlos.commn.model.IncomingLabRulesType();
        hrmType.setType("HRM");
        rule.setForwardTypes(new java.util.ArrayList<>(java.util.List.of(hrmType)));
        when(incomingLabRulesDao.findCurrentByProviderNo("123")).thenReturn(java.util.List.of(rule));
        request.addParameter("method", "assignProvider");
        request.addParameter("reportId", "7");
        request.addParameter("providerNo", "123");

        new HRMModifyDocument2Action().execute();

        assertThat(response.getContentAsString()).contains("\"success\":true");
        verify(hrmDocumentToProviderDao).persist(org.mockito.ArgumentMatchers.<HRMDocumentToProvider>argThat(
                row -> "123".equals(row.getProviderNo())));
        verify(hrmDocumentToProviderDao).persist(org.mockito.ArgumentMatchers.<HRMDocumentToProvider>argThat(
                row -> "456".equals(row.getProviderNo())));
        verify(hrmDocumentToProviderDao).deleteByHrmDocumentIdAndProviderNo(7, "-1");
    }
    @Test
    void shouldPreserveCurrentPatient_whenReplacementPatientDoesNotExist() throws Exception {
        when(io.github.carlos_emr.carlos.utility.SpringUtils.getBean(
                io.github.carlos_emr.carlos.commn.dao.DemographicDao.class).getDemographicById(123)).thenReturn(null);
        permitPatient(123);
        request.addParameter("method", "assignDemographic");
        request.addParameter("reportId", "7");
        request.addParameter("demographicNo", "123");
        new HRMModifyDocument2Action().execute();
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentAsString()).contains("\"success\":false");
        verify(hrmDocumentToDemographicDao, never()).deleteByHrmDocumentId(anyInt());
        verifyNoInteractions(mrpRoutingService);
    }

    // ---- patient access (a report filed to a patient the provider is locked out of) ----------

    private static final int LOCKED_PATIENT = 4242;
    private static final String REFUSED = "{\"success\":false,\"message\":\"Error encountered\"}";

    private void fileReportTo(int reportId, int patient) {
        HRMDocumentToDemographic link = new HRMDocumentToDemographic();
        link.setHrmDocumentId(reportId);
        link.setDemographicNo(patient);
        when(hrmDocumentToDemographicDao.findByHrmDocumentId(reportId)).thenReturn(java.util.List.of(link));
    }

    private void permitPatient(int patient) {
        when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, patient)).thenReturn(true);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "r", Integer.toString(patient))).thenReturn(true);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", "r", Integer.toString(patient))).thenReturn(true);
    }

    private void assertRefusedWithoutAnyWrite() throws Exception {
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
        assertThat(response.getContentType()).startsWith("application/json");
        assertThat(response.getContentAsString()).isEqualTo(REFUSED);
        // No handler ran: no transaction was opened and no report row was locked for a change.
        verify(transactions, never()).getTransaction(any());
        verify(hrmDocumentDao, never()).findForUpdate(anyInt());
    }

    /**
     * The way round a read guard: unlink the patient, then open the now unfiled report. It also
     * answers with the report's provider routing, which is not this provider's to read.
     */
    @Test
    @DisplayName("should refuse to unlink a patient the provider is locked out of")
    void shouldRefuseRemoveDemographic_whenPatientIsLocked() throws Exception {
        fileReportTo(7, LOCKED_PATIENT);
        request.addParameter("method", "removeDemographic");
        request.addParameter("reportId", "7");

        assertThat(new HRMModifyDocument2Action().execute()).isEqualTo(ActionSupport.NONE);

        assertRefusedWithoutAnyWrite();
        verify(hrmDocumentToDemographicDao, never()).deleteByHrmDocumentId(anyInt());
        verifyNoInteractions(mrpRoutingService);
        assertThat(response.getContentAsString()).doesNotContain("providers");
    }

    @Test
    @DisplayName("should unlink a patient the provider may read")
    void shouldRemoveDemographic_whenPatientIsReadable() throws Exception {
        fileReportTo(7, LOCKED_PATIENT);
        permitPatient(LOCKED_PATIENT);
        request.addParameter("method", "removeDemographic");
        request.addParameter("reportId", "7");

        new HRMModifyDocument2Action().execute();

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        verify(hrmDocumentToDemographicDao).deleteByHrmDocumentId(7);
    }

    @Test
    @DisplayName("should refuse a comment on a report filed to a locked patient")
    void shouldRefuseAddComment_whenPatientIsLocked() throws Exception {
        fileReportTo(7, LOCKED_PATIENT);
        request.addParameter("method", "addComment");
        request.addParameter("reportId", "7");
        request.addParameter("comment", "FAKE comment");

        new HRMModifyDocument2Action().execute();

        assertRefusedWithoutAnyWrite();
        verify(hrmDocumentCommentDao, never()).merge(any(HRMDocumentComment.class));
    }

    @Test
    @DisplayName("should refuse a sign-off of a report filed to a locked patient")
    void shouldRefuseSignOff_whenPatientIsLocked() throws Exception {
        fileReportTo(7, LOCKED_PATIENT);
        request.addParameter("method", "signOff");
        request.addParameter("reportId", "7");
        request.addParameter("signedOff", "1");

        new HRMModifyDocument2Action().execute();

        assertRefusedWithoutAnyWrite();
        verifyNoInteractions(hrmDocumentToProviderDao);
    }

    @Test
    @DisplayName("should refuse to remove a provider from a report filed to a locked patient")
    void shouldRefuseRemoveProvider_whenPatientIsLocked() throws Exception {
        // The handler names the routing row, not the report: the row is resolved to its report first.
        HRMDocumentToProvider mapping = new HRMDocumentToProvider();
        mapping.setHrmDocumentId(7);
        when(hrmDocumentToProviderDao.find(55)).thenReturn(mapping);
        fileReportTo(7, LOCKED_PATIENT);
        request.addParameter("method", "removeProvider");
        request.addParameter("providerMappingId", "55");

        new HRMModifyDocument2Action().execute();

        assertRefusedWithoutAnyWrite();
        verify(hrmDocumentToProviderDao, never()).remove(anyInt());
    }

    @Test
    @DisplayName("should refuse to delete a comment from a report filed to a locked patient")
    void shouldRefuseDeleteComment_whenPatientIsLocked() throws Exception {
        HRMDocumentComment comment = new HRMDocumentComment();
        comment.setHrmDocumentId(7);
        when(hrmDocumentCommentDao.find(66)).thenReturn(comment);
        fileReportTo(7, LOCKED_PATIENT);
        request.addParameter("method", "deleteComment");
        request.addParameter("commentId", "66");

        new HRMModifyDocument2Action().execute();

        assertRefusedWithoutAnyWrite();
        verify(hrmDocumentCommentDao, never()).deleteComment(anyInt());
    }

    @Test
    @DisplayName("should still change a report filed to no patient")
    void shouldDeleteComment_whenReportIsFiledToNoPatient() throws Exception {
        HRMDocumentComment comment = new HRMDocumentComment();
        comment.setHrmDocumentId(7);
        when(hrmDocumentCommentDao.find(66)).thenReturn(comment);
        request.addParameter("method", "deleteComment");
        request.addParameter("commentId", "66");

        new HRMModifyDocument2Action().execute();

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        verify(hrmDocumentCommentDao).deleteComment(66);
        verify(securityInfoManager, never()).isAllowedAccessToPatientRecord(any(LoggedInInfo.class), anyInt());
    }

    @Test
    @DisplayName("should answer in JSON when the patient decision cannot be made")
    void shouldAnswerJsonError_whenPatientDecisionCannotBeMade() throws Exception {
        when(hrmDocumentToDemographicDao.findByHrmDocumentId(7)).thenThrow(new RuntimeException("FAKE lookup failure"));
        request.addParameter("method", "addComment");
        request.addParameter("reportId", "7");
        request.addParameter("comment", "FAKE comment");

        assertThat(new HRMModifyDocument2Action().execute()).isEqualTo(ActionSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        assertThat(response.getContentAsString()).isEqualTo(REFUSED);
        verify(hrmDocumentCommentDao, never()).merge(any(HRMDocumentComment.class));
    }


    @Test
    void shouldRejectReassignment_whenTheTargetChartIsLocked() throws Exception {
        org.mockito.Mockito.lenient().when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", "r", "123")).thenReturn(true);
        org.mockito.Mockito.lenient().when(securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "r", "123")).thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, 123)).thenReturn(false);
        request.addParameter("method", "assignDemographic");
        request.addParameter("reportId", "42");
        request.addParameter("demographicNo", "123");
        new HRMModifyDocument2Action().execute();
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
        verify(securityInfoManager).isAllowedAccessToPatientRecord(loggedInInfo, 123);
        verify(hrmDocumentToDemographicDao, never()).deleteByHrmDocumentId(anyInt());
        verify(hrmDocumentToDemographicDao, never()).merge(any(HRMDocumentToDemographic.class));
    }
}
