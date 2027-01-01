/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Published under GPL v3 or later.
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.documentManager.actions;

import io.github.carlos_emr.carlos.app.mvc.DeclaredMethods;
import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.form.Forms;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.StoredDocumentLifecycleService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.junit.jupiter.api.*;
import org.mockito.*;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.registered;

/**
 * Unit tests for {@link DocumentUndeleteController}.
 *
 * @since 2026-04-14
 */
@DisplayName("DocumentUndeleteController Unit Tests")
@Tag("unit")
@Tag("documentManager")
class DocumentUndeleteControllerTest extends CarlosUnitTestBase {

    private MockedStatic<LoggedInInfo> loggedInInfoMock;

    @Mock private SecurityInfoManager mockSecurityInfoManager;
    @Mock private StoredDocumentLifecycleService mockLifecycleService;
    @Mock private LoggedInInfo mockLoggedInInfo;

    private MockHttpServletRequest mockRequest;
    private MockHttpServletResponse mockResponse;
    private TestDocumentUndeleteController action;
    private final Map<String, Object> form = new HashMap<>();

    /** Subclass that overrides EDocUtil and lifecycle service seams. */
    static class TestDocumentUndeleteController extends DocumentUndeleteController {
        TestDocumentUndeleteController() {
            super(registered(SecurityInfoManager.class), registered(StoredDocumentLifecycleService.class));
        }

        final List<String> undeleted = new ArrayList<>();
        final Map<String, EDoc> docsByNo = new HashMap<>();
        @Override protected EDoc loadDoc(String docNo) { return docsByNo.get(docNo); }
        @Override protected void undeleteDocument(String docNo) { undeleted.add(docNo); }
    }

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);

        mockRequest = new MockHttpServletRequest();
        mockResponse = new MockHttpServletResponse();

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(jakarta.servlet.http.HttpServletRequest.class)))
            .thenReturn(mockLoggedInInfo);

        registerMock(SecurityInfoManager.class, mockSecurityInfoManager);
        registerMock(StoredDocumentLifecycleService.class, mockLifecycleService);

        mockRequest.setMethod("POST");
        action = new TestDocumentUndeleteController();
    }

    @AfterEach
    void tearDown() {
        if (loggedInInfoMock != null) loggedInInfoMock.close();
    }

    private void grantAdmin(boolean admin) {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin.edocdelete"), eq("w"), isNull()))
            .thenReturn(admin);
    }
    private void grantEdocWrite(boolean write) {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_edoc"), eq("w"), isNull()))
            .thenReturn(write);
    }

    @Test
    @DisplayName("should throw when neither admin nor edoc writer")
    void shouldThrow_whenNoPrivileges() {
        grantAdmin(false);
        grantEdocWrite(false);
        form.put("undelDocumentNo", "42");
        assertThatThrownBy(() -> action.execute(mockRequest, mockResponse, Forms.of(DocumentUndeleteForm.class, form)))
            .isInstanceOf(SecurityException.class);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"GET", "HEAD", "PUT", "PATCH", "DELETE", "OPTIONS", "TRACE", "post", "PoSt", "POſT"})
    @DisplayName("should return methodNotAllowed on every non-POST verb")
    void shouldReturnMethodNotAllowed_onNonPost(String verb) throws Exception {
        grantAdmin(true);
        grantEdocWrite(true);
        mockRequest.setMethod(verb);
        form.put("undelDocumentNo", "42");
        DeclaredMethods.refuse(action, "execute", mockRequest, mockResponse);
        assertThat(mockResponse.getHeader("Allow")).isEqualTo("POST");
        assertThat(action.undeleted).isEmpty();
    }

    @Test
    @DisplayName("should allow admin to undelete any document")
    void shouldAllowAdmin_toUndeleteAny() throws Exception {
        grantAdmin(true);
        grantEdocWrite(false);
        form.put("undelDocumentNo", "42");
        action.execute(mockRequest, mockResponse, Forms.of(DocumentUndeleteForm.class, form));
        assertThat(action.undeleted).containsExactly("42");
        assertThat(mockResponse.getRedirectedUrl()).contains("ViewDocumentReport");
    }

    @Test
    @DisplayName("should keep scheduleNav on the redirect when posted from the schedule shell")
    void shouldKeepScheduleNav_whenPostedFromScheduleShell() throws Exception {
        grantAdmin(true);
        grantEdocWrite(false);
        mockRequest.addParameter("scheduleNav", "1");
        form.put("undelDocumentNo", "42");
        action.execute(mockRequest, mockResponse, Forms.of(DocumentUndeleteForm.class, form));
        assertThat(mockResponse.getRedirectedUrl()).contains("scheduleNav=1");
    }

    @Test
    @DisplayName("should omit scheduleNav from the redirect outside the schedule shell")
    void shouldOmitScheduleNav_whenNotInScheduleShell() throws Exception {
        grantAdmin(true);
        grantEdocWrite(false);
        form.put("undelDocumentNo", "42");
        action.execute(mockRequest, mockResponse, Forms.of(DocumentUndeleteForm.class, form));
        assertThat(mockResponse.getRedirectedUrl()).doesNotContain("scheduleNav");
    }

    @Test
    @DisplayName("should allow creator with _edoc w to undelete own document")
    void shouldAllowCreator_toUndeleteOwnDoc() throws Exception {
        grantAdmin(false);
        grantEdocWrite(true);

        EDoc doc = mock(EDoc.class);
        when(doc.getCreatorId()).thenReturn("provA");
        action.docsByNo.put("42", doc);
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("provA");

        form.put("undelDocumentNo", "42");
        action.execute(mockRequest, mockResponse, Forms.of(DocumentUndeleteForm.class, form));
        assertThat(action.undeleted).containsExactly("42");
    }

    @Test
    @DisplayName("should reject non-creator with only _edoc w")
    void shouldReject_whenNonCreatorEdocWriter() {
        grantAdmin(false);
        grantEdocWrite(true);

        EDoc doc = mock(EDoc.class);
        when(doc.getCreatorId()).thenReturn("provOther");
        action.docsByNo.put("42", doc);
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("provA");

        form.put("undelDocumentNo", "42");
        assertThatThrownBy(() -> action.execute(mockRequest, mockResponse, Forms.of(DocumentUndeleteForm.class, form)))
            .isInstanceOf(SecurityException.class)
            .hasMessageContaining("creator");
        assertThat(action.undeleted).isEmpty();
    }

    @Test
    @DisplayName("should reject non-numeric, zero, overflow, and non-ASCII undelDocumentNo with 400")
    void shouldReject_whenDocNoNotNumeric() throws Exception {
        grantAdmin(true);
        for (String invalid : new String[]{"junk", "0", "2147483648", "99999999999999", "\u0661"}) {
            mockResponse = new MockHttpServletResponse();
            form.put("undelDocumentNo", invalid);
            action.execute(mockRequest, mockResponse, Forms.of(DocumentUndeleteForm.class, form));
            assertThat(mockResponse.getStatus()).as("status for %s", invalid).isEqualTo(400);
        }
        assertThat(action.undeleted).isEmpty();
    }

    @Test
    @DisplayName("should throw when loggedInInfo is null")
    void shouldThrow_whenNotLoggedIn() {
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(
                any(jakarta.servlet.http.HttpServletRequest.class))).thenReturn(null);
        form.put("undelDocumentNo", "42");
        assertThatThrownBy(() -> DeclaredRights.check(action, "execute", mockSecurityInfoManager, mockRequest))
            .isInstanceOf(SecurityException.class)
            .hasMessage("missing required sec object (_admin.edocdelete)");
    }

    @Test
    @DisplayName("should reject creator path when doc lookup returns null")
    void shouldReject_whenDocLookupNull() {
        grantAdmin(false);
        grantEdocWrite(true);
        // action.docsByNo has no mapping for "42" -> loadDoc returns null
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("provA");
        form.put("undelDocumentNo", "42");
        assertThatThrownBy(() -> action.execute(mockRequest, mockResponse, Forms.of(DocumentUndeleteForm.class, form)))
            .isInstanceOf(SecurityException.class)
            .hasMessageContaining("creator");
        assertThat(action.undeleted).isEmpty();
    }

    @Test
    @DisplayName("should reject creator path when doc creatorId is null")
    void shouldReject_whenDocCreatorIdNull() {
        grantAdmin(false);
        grantEdocWrite(true);
        EDoc doc = mock(EDoc.class);
        when(doc.getCreatorId()).thenReturn(null);
        action.docsByNo.put("42", doc);
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("provA");
        form.put("undelDocumentNo", "42");
        assertThatThrownBy(() -> action.execute(mockRequest, mockResponse, Forms.of(DocumentUndeleteForm.class, form)))
            .isInstanceOf(SecurityException.class)
            .hasMessageContaining("creator");
        assertThat(action.undeleted).isEmpty();
    }

    @Test
    @DisplayName("should delegate undeleteDocument to StoredDocumentLifecycleService")
    void shouldDelegateUndelete_toStoredDocumentLifecycleService() {
        DocumentUndeleteController controller = new DocumentUndeleteController(mockSecurityInfoManager, mockLifecycleService);

        controller.undeleteDocument("42");

        verify(mockLifecycleService).undeleteDocument(42);
    }
}
