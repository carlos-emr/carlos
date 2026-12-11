/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.app;

import io.github.carlos_emr.carlos.flowsheet.Flowsheet2Action;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import jakarta.servlet.FilterChain;
import jakarta.servlet.FilterConfig;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.util.Collections;

import io.github.carlos_emr.carlos.test.logging.LogCapture;

import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link HttpMethodGuardFilter}.
 *
 * <p>Validates that GET requests to mutator endpoints are blocked with 405,
 * while POST requests and GET requests to read-only endpoints pass through.</p>
 *
 * @since 2026-03-13
 */
@Tag("unit")
@Tag("security")
@DisplayName("HttpMethodGuardFilter")
class HttpMethodGuardFilterUnitTest {

    private HttpMethodGuardFilter filter;
    private HttpServletRequest request;
    private HttpServletResponse response;
    private FilterChain chain;

    @BeforeEach
    void setUp() throws Exception {
        filter = new HttpMethodGuardFilter();
        FilterConfig filterConfig = mock(FilterConfig.class);
        when(filterConfig.getInitParameter("allowList")).thenReturn(null);
        filter.init(filterConfig);

        request = mock(HttpServletRequest.class);
        response = mock(HttpServletResponse.class);
        chain = mock(FilterChain.class);
        when(request.getContextPath()).thenReturn("/carlos");
        when(request.getRemoteAddr()).thenReturn("127.0.0.1");
    }

    @Nested
    @DisplayName("Parameters the container cannot decode (issue #6991)")
    class UndecodableParameters {

        private static final String CONTAINER_MESSAGE =
                "Character decoding failed. Parameter [testName] with value [Lymphocytes %] has been ignored.";

        @Test
        @DisplayName("should answer 400 for an action route whose parameters cannot be decoded")
        void shouldAnswerBadRequest_whenActionParametersCannotBeDecoded() throws Exception {
            when(request.getMethod()).thenReturn("GET");
            when(request.getRequestURI()).thenReturn("/carlos/lab/CA/ON/ViewLabValues");
            when(request.getParameter("method"))
                    .thenThrow(new org.apache.tomcat.util.http.InvalidParameterException(CONTAINER_MESSAGE));

            filter.doFilter(request, response, chain);

            verify(response).sendError(HttpServletResponse.SC_BAD_REQUEST);
            verify(chain, never()).doFilter(request, response);
            verify(request, never()).getSession();
            verify(request, never()).getSession(org.mockito.ArgumentMatchers.anyBoolean());
        }

        @Test
        @DisplayName("should answer 400 for a JSP route whose parameters cannot be decoded")
        void shouldAnswerBadRequest_whenJspParametersCannotBeDecoded() throws Exception {
            when(request.getMethod()).thenReturn("HEAD");
            // A page that loads on GET and saves on POST: the filter reads its parameters to tell.
            when(request.getRequestURI()).thenReturn("/carlos/admin/providerRole.jsp");
            org.apache.tomcat.util.http.InvalidParameterException refusal =
                    new org.apache.tomcat.util.http.InvalidParameterException(CONTAINER_MESSAGE);
            when(request.getParameter(anyString())).thenThrow(refusal);
            when(request.getParameterNames()).thenThrow(refusal);

            filter.doFilter(request, response, chain);

            verify(response).sendError(HttpServletResponse.SC_BAD_REQUEST);
            verify(chain, never()).doFilter(request, response);
        }

        @Test
        @DisplayName("should pass a POST through without reading its parameters")
        void shouldPassThroughPost_withoutReadingParameters() throws Exception {
            when(request.getMethod()).thenReturn("POST");
            when(request.getRequestURI()).thenReturn("/carlos/rx/searchAllergy");
            when(request.getParameter(anyString()))
                    .thenThrow(new org.apache.tomcat.util.http.InvalidParameterException(CONTAINER_MESSAGE));

            filter.doFilter(request, response, chain);

            // A POST is not judged here; the login filter is the one that answers it.
            verify(chain).doFilter(request, response);
            verify(response, never()).sendError(anyInt());
        }
    }

    @Nested
    @DisplayName("POST requests")
    class PostRequests {

        @Test
        @DisplayName("should pass through POST to mutator action")
        void shouldPassThrough_forPostToMutatorAction() throws Exception {
            when(request.getMethod()).thenReturn("POST");
            when(request.getRequestURI()).thenReturn("/carlos/tickler/addTickler");

            filter.doFilter(request, response, chain);

            verify(chain).doFilter(request, response);
            verify(response, never()).sendError(anyInt(), anyString());
        }

        @Test
        @DisplayName("should pass through POST to mutator JSP")
        void shouldPassThrough_forPostToMutatorJsp() throws Exception {
            when(request.getMethod()).thenReturn("POST");
            when(request.getRequestURI()).thenReturn("/carlos/admin/securitydelete.jsp");

            filter.doFilter(request, response, chain);

            verify(chain).doFilter(request, response);
            verify(response, never()).sendError(anyInt(), anyString());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD"})
    void shouldBlockEditorSave_forSafeMethods(String method) throws Exception {
        when(request.getMethod()).thenReturn(method);
        when(request.getRequestURI()).thenReturn("/carlos/eform/editForm");

        filter.doFilter(request, response, chain);

        verify(response).sendError(eq(HttpServletResponse.SC_METHOD_NOT_ALLOWED), anyString());
        verify(chain, never()).doFilter(request, response);
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD", "POST"})
    void shouldPreserveEditorAccess_forViewAndPost(String method) throws Exception {
        when(request.getMethod()).thenReturn(method);
        when(request.getRequestURI()).thenReturn("POST".equals(method)
                ? "/carlos/eform/editForm" : "/carlos/eform/efmformmanageredit");

        filter.doFilter(request, response, chain);

        verify(chain).doFilter(request, response);
        verify(response, never()).sendError(anyInt(), anyString());
    }

    @Nested
    @DisplayName("GET requests to read-only actions")
    class ReadOnlyActions {

        @Test
        @DisplayName("should pass through GET to display action")
        void shouldPassThrough_forGetToDisplayAction() throws Exception {
            when(request.getMethod()).thenReturn("GET");
            when(request.getRequestURI()).thenReturn("/carlos/web/dashboard/display/DashboardDisplay");
            when(request.getParameter("method")).thenReturn(null);

            filter.doFilter(request, response, chain);

            verify(chain).doFilter(request, response);
            verify(response, never()).sendError(anyInt(), anyString());
        }

        @ParameterizedTest
        @ValueSource(strings = {"/carlos/ws/rs/notes/deleteNote", "/carlos/servlet/addReport", "/carlos/images/deleteIcon.png"})
        @DisplayName("should pass through GET to a path Struts does not serve, whatever its last segment is called")
        void shouldPassThrough_forGetToPathStrutsDoesNotServe(String uri) throws Exception {
            when(request.getMethod()).thenReturn("GET");
            when(request.getRequestURI()).thenReturn(uri);

            filter.doFilter(request, response, chain);

            verify(chain).doFilter(request, response);
            verify(response, never()).sendError(anyInt(), anyString());
            // The route is not an action, so judging it reads no parameter.
            verify(request, never()).getParameter(anyString());
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = "view")
        @DisplayName("should pass through GET with no method or the view method")
        void shouldPassThrough_forGetWithNoMethodOrViewMethod(String method) throws Exception {
            when(request.getMethod()).thenReturn("GET");
            when(request.getRequestURI()).thenReturn("/carlos/SystemMessage");
            when(request.getParameter("method")).thenReturn(method);

            filter.doFilter(request, response, chain);

            verify(chain).doFilter(request, response);
            verify(response, never()).sendError(anyInt(), anyString());
        }

        @Test
        @DisplayName("should pass through GET to edit action (edit loads forms via GET)")
        void shouldPassThrough_forGetToEditAction() throws Exception {
            when(request.getMethod()).thenReturn("GET");
            when(request.getRequestURI()).thenReturn("/carlos/tickler/EditTickler");
            when(request.getParameter("method")).thenReturn(null);

            filter.doFilter(request, response, chain);

            verify(chain).doFilter(request, response);
            verify(response, never()).sendError(anyInt(), anyString());
        }

        @Test
        @DisplayName("should pass through GET to CreateDate (dual-purpose schedule action)")
        void shouldPassThrough_forGetToCreateDateAction() throws Exception {
            // CreateDate starts with "create" (a mutator prefix) but serves month-
            // navigation reloads on GET (bFirstDisp=0). ScheduleCreateDate2Action
            // enforces POST internally for real mutations (bFirstDisp=null|"1").
            when(request.getMethod()).thenReturn("GET");
            when(request.getRequestURI()).thenReturn("/carlos/schedule/CreateDate");
            when(request.getParameter("method")).thenReturn(null);

            filter.doFilter(request, response, chain);

            verify(chain).doFilter(request, response);
            verify(response, never()).sendError(anyInt(), anyString());
        }

        @Test
        @DisplayName("should pass through GET to report JSP")
        void shouldPassThrough_forGetToReportJsp() throws Exception {
            when(request.getMethod()).thenReturn("GET");
            when(request.getRequestURI()).thenReturn("/carlos/admin/logReport.jsp");
            when(request.getParameter("method")).thenReturn(null);

            filter.doFilter(request, response, chain);

            verify(chain).doFilter(request, response);
            verify(response, never()).sendError(anyInt(), anyString());
        }

        @Test
        @DisplayName("should pass through GET to search JSP")
        void shouldPassThrough_forGetToSearchJsp() throws Exception {
            when(request.getMethod()).thenReturn("GET");
            when(request.getRequestURI()).thenReturn("/carlos/demographic/demographicCohort.jsp");
            when(request.getParameter("method")).thenReturn(null);

            filter.doFilter(request, response, chain);

            verify(chain).doFilter(request, response);
            verify(response, never()).sendError(anyInt(), anyString());
        }

        @Test
        @DisplayName("should pass through GET to moveMOHFiles render action")
        void shouldPassThrough_forGetToMoveMohFilesRenderAction() throws Exception {
            when(request.getMethod()).thenReturn("GET");
            when(request.getRequestURI()).thenReturn("/carlos/billing/CA/ON/moveMOHFiles");
            when(request.getParameter("method")).thenReturn(null);

            filter.doFilter(request, response, chain);

            verify(chain).doFilter(request, response);
            verify(response, never()).sendError(anyInt(), anyString());
        }

        @Test
        @DisplayName("should pass through GET to the BC reprocessBill route, which opens Bill Status and the adjust bill page")
        void shouldPassThrough_forGetToBcReprocessBillOpenAction() throws Exception {
            // BillingReProcessBill2Action itself answers 405 to a GET carrying billCheck or billingmasterNo (#4343).
            when(request.getMethod()).thenReturn("GET");
            when(request.getRequestURI()).thenReturn("/carlos/billing/CA/BC/reprocessBill");
            when(request.getParameter("method")).thenReturn(null);

            filter.doFilter(request, response, chain);

            verify(chain).doFilter(request, response);
            verify(response, never()).sendError(anyInt(), anyString());
        }

        @Test
        @DisplayName("should pass through GET to AddRelation popup render action")
        void shouldPassThrough_forGetToAddRelationAction() throws Exception {
            // AddRelation starts with "add" (a mutator prefix) but the "Add Relation" popup
            // (edit-view.jsp) opens it via GET with only `demo` to render the contact-search
            // form. AddDemographicRelationship2Action only persists when linkingDemo+relation
            // are present, and rejects that case unless the request is POST.
            when(request.getMethod()).thenReturn("GET");
            when(request.getRequestURI()).thenReturn("/carlos/demographic/AddRelation");
            when(request.getParameter("method")).thenReturn(null);

            filter.doFilter(request, response, chain);

            verify(chain).doFilter(request, response);
            verify(response, never()).sendError(anyInt(), anyString());
        }

        @Test
        @DisplayName("should pass through GET to the RH form's injection editor view")
        void shouldPassThrough_forGetToRhInjectionEditor() throws Exception {
            // form/addRhInjection starts with "add" but is a ViewForm2Action wildcard view: the RH
            // form's Add Injection opens it with GET, and the injection is stored by the editor's
            // POST to prevention/AddPrevention (#4992).
            when(request.getMethod()).thenReturn("GET");
            when(request.getRequestURI()).thenReturn("/carlos/form/addRhInjection");
            when(request.getParameter("method")).thenReturn(null);

            filter.doFilter(request, response, chain);

            verify(chain).doFilter(request, response);
            verify(response, never()).sendError(anyInt(), anyString());
        }
    }

    @Nested
    @DisplayName("GET requests to mutator actions")
    class MutatorActions {

        @Test
        @DisplayName("should block GET to Add* action")
        void shouldBlock_forGetToAddAction() throws Exception {
            when(request.getMethod()).thenReturn("GET");
            when(request.getRequestURI()).thenReturn("/carlos/tickler/addTickler");
            when(request.getParameter("method")).thenReturn(null);

            filter.doFilter(request, response, chain);

            verify(response).sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED,
                    "GET requests are not allowed on this endpoint. Use POST.");
            verify(response).setHeader("Allow", "POST");
            verify(chain, never()).doFilter(request, response);
        }

        @Test
        @DisplayName("should block GET to a mutator action whose name is percent-encoded")
        void shouldBlockGet_whenMutatorActionNameIsPercentEncoded() throws Exception {
            // Tomcat leaves the raw URI encoded but maps (and Struts 7.5 dispatches, S2-086) the
            // decoded servlet path, so the guard must judge the path that will actually run.
            when(request.getMethod()).thenReturn("GET");
            when(request.getRequestURI()).thenReturn("/carlos/tickler/%61ddTickler");
            when(request.getServletPath()).thenReturn("/tickler/addTickler");
            when(request.getParameter("method")).thenReturn(null);

            filter.doFilter(request, response, chain);

            verify(response).sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED,
                    "GET requests are not allowed on this endpoint. Use POST.");
            verify(chain, never()).doFilter(request, response);
        }

        @Test
        @DisplayName("should block GET to Delete* action")
        void shouldBlock_forGetToDeleteAction() throws Exception {
            when(request.getMethod()).thenReturn("GET");
            when(request.getRequestURI()).thenReturn("/carlos/oscarRx/deleteRx");
            when(request.getParameter("method")).thenReturn(null);

            filter.doFilter(request, response, chain);

            verify(response).sendError(anyInt(), anyString());
            verify(chain, never()).doFilter(request, response);
        }

        @Test
        @DisplayName("should block GET to Save* action")
        void shouldBlock_forGetToSaveAction() throws Exception {
            when(request.getMethod()).thenReturn("GET");
            when(request.getRequestURI()).thenReturn("/carlos/SaveAssoc");
            when(request.getParameter("method")).thenReturn(null);

            filter.doFilter(request, response, chain);

            verify(response).sendError(anyInt(), anyString());
            verify(chain, never()).doFilter(request, response);
        }

        @Test
        @DisplayName("should block GET when path parameter appears before mutator action")
        void shouldBlock_whenPathParameterAppearsBeforeMutatorAction() throws Exception {
            when(request.getMethod()).thenReturn("GET");
            when(request.getRequestURI()).thenReturn("/carlos/billing;v=1/CA/ON/SaveBilling");
            when(request.getParameter("method")).thenReturn(null);

            filter.doFilter(request, response, chain);

            verify(response).sendError(anyInt(), anyString());
            verify(chain, never()).doFilter(request, response);
        }

        @Test
        @DisplayName("should block GET to Submit* action")
        void shouldBlock_forGetToSubmitAction() throws Exception {
            when(request.getMethod()).thenReturn("GET");
            when(request.getRequestURI()).thenReturn("/carlos/prevention/SubmitImmunization");
            when(request.getParameter("method")).thenReturn(null);

            filter.doFilter(request, response, chain);

            verify(response).sendError(anyInt(), anyString());
            verify(chain, never()).doFilter(request, response);
        }

        @Test
        @DisplayName("should block GET to Create* action")
        void shouldBlock_forGetToCreateAction() throws Exception {
            when(request.getMethod()).thenReturn("GET");
            when(request.getRequestURI()).thenReturn("/carlos/billing/CreateBillingReport");
            when(request.getParameter("method")).thenReturn(null);

            filter.doFilter(request, response, chain);

            verify(response).sendError(anyInt(), anyString());
            verify(chain, never()).doFilter(request, response);
        }

        @Test
        @DisplayName("should block GET to Remove* action")
        void shouldBlock_forGetToRemoveAction() throws Exception {
            when(request.getMethod()).thenReturn("GET");
            when(request.getRequestURI()).thenReturn("/carlos/RemoveFromGroup");
            when(request.getParameter("method")).thenReturn(null);

            filter.doFilter(request, response, chain);

            verify(response).sendError(anyInt(), anyString());
            verify(chain, never()).doFilter(request, response);
        }

        @Test
        @DisplayName("should block GET to Assign* action")
        void shouldBlock_forGetToAssignAction() throws Exception {
            when(request.getMethod()).thenReturn("GET");
            when(request.getRequestURI()).thenReturn("/carlos/web/dashboard/display/AssignTickler");
            when(request.getParameter("method")).thenReturn(null);

            filter.doFilter(request, response, chain);

            verify(response).sendError(anyInt(), anyString());
            verify(chain, never()).doFilter(request, response);
        }

        @Test
        @DisplayName("should block GET to DocumentErrorReportUpload")
        void shouldBlock_forGetToDocumentErrorReportUpload() throws Exception {
            when(request.getMethod()).thenReturn("GET");
            when(request.getRequestURI()).thenReturn("/carlos/oscarBilling/DocumentErrorReportUpload");
            when(request.getParameter("filename")).thenReturn("R1234567");
            when(request.getParameter("method")).thenReturn(null);

            filter.doFilter(request, response, chain);

            verify(response).sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED,
                    "GET requests are not allowed on this endpoint. Use POST.");
            verify(response).setHeader("Allow", "POST");
            verify(chain, never()).doFilter(request, response);
        }
    }

    @Nested
    @DisplayName("GET requests with mutator method parameter")
    class MutatorMethodParams {

        @Test
        @DisplayName("should block GET with method=save on mixed action")
        void shouldBlock_forGetWithSaveMethodParam() throws Exception {
            when(request.getMethod()).thenReturn("GET");
            when(request.getRequestURI()).thenReturn("/carlos/SystemMessage");
            when(request.getParameter("method")).thenReturn("save");

            filter.doFilter(request, response, chain);

            verify(response).sendError(anyInt(), anyString());
            verify(chain, never()).doFilter(request, response);
        }

        @Test
        @DisplayName("should block GET with method=delete")
        void shouldBlock_forGetWithDeleteMethodParam() throws Exception {
            when(request.getMethod()).thenReturn("GET");
            when(request.getRequestURI()).thenReturn("/carlos/SomeAction");
            when(request.getParameter("method")).thenReturn("delete");

            filter.doFilter(request, response, chain);

            verify(response).sendError(anyInt(), anyString());
            verify(chain, never()).doFilter(request, response);
        }

        @Test
        @DisplayName("should block GET with method=update")
        void shouldBlock_forGetWithUpdateMethodParam() throws Exception {
            when(request.getMethod()).thenReturn("GET");
            when(request.getRequestURI()).thenReturn("/carlos/SomeAction");
            when(request.getParameter("method")).thenReturn("update");

            filter.doFilter(request, response, chain);

            verify(response).sendError(anyInt(), anyString());
            verify(chain, never()).doFilter(request, response);
        }

        @Test
        @DisplayName("should block GET cancel on the email action before Struts dispatch")
        void shouldBlockGetCancel_forEmailActionBeforeStrutsDispatch() throws Exception {
            when(request.getMethod()).thenReturn("GET");
            when(request.getRequestURI()).thenReturn("/carlos/email/emailSendAction");
            when(request.getParameter("method")).thenReturn("cancel");

            filter.doFilter(request, response, chain);

            verify(response)
                    .sendError(
                            HttpServletResponse.SC_METHOD_NOT_ALLOWED,
                            "GET requests are not allowed on this endpoint. Use POST.");
            verify(chain, never()).doFilter(request, response);
        }

        @Test
        @DisplayName("should block GET chart-note autosave with 405 and Allow: POST")
        void shouldBlock_forGetChartNoteAutosave() throws Exception {
            when(request.getMethod()).thenReturn("GET");
            when(request.getRequestURI()).thenReturn("/carlos/CaseManagementEntry");
            when(request.getParameter("method")).thenReturn("autosave");

            filter.doFilter(request, response, chain);

            verify(response).setHeader("Allow", "POST");
            verify(response)
                    .sendError(
                            HttpServletResponse.SC_METHOD_NOT_ALLOWED,
                            "GET requests are not allowed on this endpoint. Use POST.");
            verify(chain, never()).doFilter(request, response);
        }

        @Test
        @DisplayName("should block GET chart-note saveAndExit with 405 and Allow: POST")
        void shouldBlock_forGetChartNoteSaveAndExit() throws Exception {
            when(request.getMethod()).thenReturn("GET");
            when(request.getRequestURI()).thenReturn("/carlos/CaseManagementEntry");
            when(request.getParameter("method")).thenReturn("saveAndExit");

            filter.doFilter(request, response, chain);

            verify(response).setHeader("Allow", "POST");
            verify(response)
                    .sendError(
                            HttpServletResponse.SC_METHOD_NOT_ALLOWED,
                            "GET requests are not allowed on this endpoint. Use POST.");
            verify(chain, never()).doFilter(request, response);
        }

        @Test
        @DisplayName("should block HEAD chart-note saveAndExit")
        void shouldBlock_forHeadChartNoteSaveAndExit() throws Exception {
            when(request.getMethod()).thenReturn("HEAD");
            when(request.getRequestURI()).thenReturn("/carlos/CaseManagementEntry");
            when(request.getParameter("method")).thenReturn("saveAndExit");

            filter.doFilter(request, response, chain);

            verify(response).sendError(anyInt(), anyString());
            verify(chain, never()).doFilter(request, response);
        }

        @Test
        @DisplayName("should block GET saveAndExit on the CPP view action, whose save is already POST-only")
        void shouldBlock_forGetCaseManagementViewSaveAndExit() throws Exception {
            when(request.getMethod()).thenReturn("GET");
            when(request.getRequestURI()).thenReturn("/carlos/CaseManagementView");
            when(request.getParameter("method")).thenReturn("saveAndExit");

            filter.doFilter(request, response, chain);

            verify(response).sendError(anyInt(), anyString());
            verify(chain, never()).doFilter(request, response);
        }

        @Test
        @DisplayName("should pass through the editor's own POST autosave and saveAndExit")
        void shouldPassThrough_forPostChartNoteAutosaveAndSaveAndExit() throws Exception {
            when(request.getMethod()).thenReturn("POST");
            when(request.getRequestURI()).thenReturn("/carlos/CaseManagementEntry");
            when(request.getParameter("method")).thenReturn("autosave", "saveAndExit");

            filter.doFilter(request, response, chain);
            filter.doFilter(request, response, chain);

            verify(chain, times(2)).doFilter(request, response);
            verify(response, never()).sendError(anyInt(), anyString());
        }

        @Test
        @DisplayName("should pass through GET chart-note edit, which opens the note")
        void shouldPassThrough_forGetChartNoteEdit() throws Exception {
            when(request.getMethod()).thenReturn("GET");
            when(request.getRequestURI()).thenReturn("/carlos/CaseManagementEntry");
            when(request.getParameter("method")).thenReturn("edit");

            filter.doFilter(request, response, chain);

            verify(chain).doFilter(request, response);
            verify(response, never()).sendError(anyInt(), anyString());
        }

        @Test
        @DisplayName("should pass through GET with method=list (read operation)")
        void shouldPassThrough_forGetWithListMethodParam() throws Exception {
            when(request.getMethod()).thenReturn("GET");
            when(request.getRequestURI()).thenReturn("/carlos/SystemMessage");
            when(request.getParameter("method")).thenReturn("list");

            filter.doFilter(request, response, chain);

            verify(chain).doFilter(request, response);
            verify(response, never()).sendError(anyInt(), anyString());
        }

        @Test
        @DisplayName("should pass through GET with method=edit (loads form)")
        void shouldPassThrough_forGetWithEditMethodParam() throws Exception {
            when(request.getMethod()).thenReturn("GET");
            when(request.getRequestURI()).thenReturn("/carlos/SystemMessage");
            when(request.getParameter("method")).thenReturn("edit");

            filter.doFilter(request, response, chain);

            verify(chain).doFilter(request, response);
            verify(response, never()).sendError(anyInt(), anyString());
        }
    }

    /**
     * Mixed-method actions name most of their writes with a compound value (the provider preference
     * saves, the program and staff editors, the HRM report changes): each counts as the verb it starts
     * with. Every page that sends one of these sends it by POST, so only GET and HEAD are refused.
     */
    @Nested
    @DisplayName("GET requests with a compound mutator method parameter")
    class CompoundMutatorMethodParams {

        @ParameterizedTest
        @ValueSource(strings = {"saveRxPageSize", "deleteComment", "removeTarget", "updateCategory",
                "assign_role", "cancelStagedEFormFax", "SaveRxPageSize"})
        @DisplayName("should block GET with a method value that starts with a mutator verb")
        void shouldBlock_forGetWithCompoundMutatorMethod(String method) throws Exception {
            when(request.getMethod()).thenReturn("GET");
            when(request.getRequestURI()).thenReturn("/carlos/setProviderStaleDate");
            when(request.getParameter("method")).thenReturn(method);

            filter.doFilter(request, response, chain);

            verify(response).setHeader("Allow", "POST");
            verify(response).sendError(eq(405), anyString());
            verify(chain, never()).doFilter(request, response);
        }

        @Test
        @DisplayName("should block HEAD with a compound mutator method")
        void shouldBlock_forHeadWithCompoundMutatorMethod() throws Exception {
            when(request.getMethod()).thenReturn("HEAD");
            when(request.getRequestURI()).thenReturn("/carlos/hospitalReportManager/Modify");
            when(request.getParameter("method")).thenReturn("updateCategory");

            filter.doFilter(request, response, chain);

            verify(response).sendError(eq(405), anyString());
            verify(chain, never()).doFilter(request, response);
        }

        @ParameterizedTest
        @ValueSource(strings = {"viewRxPageSize", "editRemove", "ticklerGetNote", "list", "fetch"})
        @DisplayName("should pass through GET with a method value that does not start with a mutator verb")
        void shouldPassThrough_forGetWithReadMethod(String method) throws Exception {
            when(request.getMethod()).thenReturn("GET");
            when(request.getRequestURI()).thenReturn("/carlos/setProviderStaleDate");
            when(request.getParameter("method")).thenReturn(method);

            filter.doFilter(request, response, chain);

            verify(chain).doFilter(request, response);
            verify(response, never()).sendError(anyInt(), anyString());
        }

        @Test
        @DisplayName("should pass through POST with a compound mutator method")
        void shouldPassThrough_forPostWithCompoundMutatorMethod() throws Exception {
            when(request.getMethod()).thenReturn("POST");
            when(request.getRequestURI()).thenReturn("/carlos/setProviderStaleDate");
            when(request.getParameter("method")).thenReturn("saveRxPageSize");

            filter.doFilter(request, response, chain);

            verify(chain).doFilter(request, response);
            verify(response, never()).sendError(anyInt(), anyString());
        }

        @Test
        @DisplayName("should label the refusal of a compound method name in its one log line")
        void shouldLabelRefusal_forCompoundMutatorMethod() throws Exception {
            when(request.getMethod()).thenReturn("GET");
            when(request.getRequestURI()).thenReturn("/carlos/setProviderStaleDate");
            when(request.getParameter("method")).thenReturn("saveRxPageSize");

            try (LogCapture logs = LogCapture.forLogger(HttpMethodGuardFilter.class)) {
                filter.doFilter(request, response, chain);

                assertThat(logs.messages()).hasSize(1);
                assertThat(logs.messages().get(0))
                        .contains("/setProviderStaleDate?method=saveRxPageSize")
                        .contains("(compound method name)");
            }
        }

        @Test
        @DisplayName("should not label the refusal of an exact method name")
        void shouldNotLabelRefusal_forExactMutatorMethod() throws Exception {
            when(request.getMethod()).thenReturn("GET");
            when(request.getRequestURI()).thenReturn("/carlos/SystemMessage");
            when(request.getParameter("method")).thenReturn("save");

            try (LogCapture logs = LogCapture.forLogger(HttpMethodGuardFilter.class)) {
                filter.doFilter(request, response, chain);

                assertThat(logs.messages()).hasSize(1);
                assertThat(logs.messages().get(0)).doesNotContain("compound");
            }
        }
    }

    /**
     * Satellite-sites Admin (issue #4700): the site list opens a site with a GET link, so that link uses the
     * read-only method=edit; method=update and method=save stay refused on GET.
     */
    @Nested
    @DisplayName("Satellite-sites Admin (admin/ManageSites)")
    class ManageSites {

        @Test
        @DisplayName("should pass through the list's GET link with method=edit")
        void shouldPassThrough_forGetWithEditMethodOnManageSites() throws Exception {
            when(request.getMethod()).thenReturn("GET");
            when(request.getRequestURI()).thenReturn("/carlos/admin/ManageSites");
            when(request.getParameter("method")).thenReturn("edit");

            filter.doFilter(request, response, chain);

            verify(chain).doFilter(request, response);
            verify(response, never()).sendError(anyInt(), anyString());
        }

        @ParameterizedTest
        @ValueSource(strings = {"update", "save"})
        @DisplayName("should block GET with method=update or method=save")
        void shouldBlock_forGetWithWriteMethodOnManageSites(String method) throws Exception {
            when(request.getMethod()).thenReturn("GET");
            when(request.getRequestURI()).thenReturn("/carlos/admin/ManageSites");
            when(request.getParameter("method")).thenReturn(method);

            filter.doFilter(request, response, chain);

            verify(response).sendError(anyInt(), anyString());
            verify(chain, never()).doFilter(request, response);
        }
    }

    @Nested
    @DisplayName("GET requests to mutator JSPs")
    class MutatorJsps {

        @Test
        @DisplayName("should block GET to securitydelete.jsp")
        void shouldBlock_forGetToSecurityDeleteJsp() throws Exception {
            when(request.getMethod()).thenReturn("GET");
            when(request.getRequestURI()).thenReturn("/carlos/admin/securitydelete.jsp");

            filter.doFilter(request, response, chain);

            verify(response).sendError(anyInt(), anyString());
            verify(chain, never()).doFilter(request, response);
        }

        @Test
        @DisplayName("should block GET to providerupdate.jsp")
        void shouldBlock_forGetToProviderUpdateJsp() throws Exception {
            when(request.getMethod()).thenReturn("GET");
            when(request.getRequestURI()).thenReturn("/carlos/admin/providerupdate.jsp");

            filter.doFilter(request, response, chain);

            verify(response).sendError(anyInt(), anyString());
            verify(chain, never()).doFilter(request, response);
        }

        @Test
        @DisplayName("should block GET to billingONSave.jsp")
        void shouldBlock_forGetToBillingSaveJsp() throws Exception {
            when(request.getMethod()).thenReturn("GET");
            when(request.getRequestURI()).thenReturn("/carlos/billing/CA/ON/billingONSave.jsp");

            filter.doFilter(request, response, chain);

            verify(response).sendError(anyInt(), anyString());
            verify(chain, never()).doFilter(request, response);
        }

        // Note: the former appointmentcontrol dispatcher route has been removed.
        // Edit/add appointment flows now target their final action endpoints directly.
        // (ViewAppointment2Action gate). The public JSP path returns 404 at the
        // servlet layer before this filter ever sees it, so the prior test was
        // exercising a dead URL. End-to-end coverage of the gated action path lives in
        // ViewAppointment2ActionUnitTest.

        @Test
        @DisplayName("should block GET to PreventionManager.jsp with formAction=update")
        void shouldBlock_forGetToPreventionManagerWithUpdate() throws Exception {
            when(request.getMethod()).thenReturn("GET");
            when(request.getRequestURI()).thenReturn("/carlos/prevention/PreventionManager.jsp");
            when(request.getParameter("formAction")).thenReturn("update");
            when(request.getParameterNames()).thenReturn(
                    Collections.enumeration(Collections.singletonList("formAction")));

            filter.doFilter(request, response, chain);

            verify(response).sendError(anyInt(), anyString());
            verify(chain, never()).doFilter(request, response);
        }

        @Test
        @DisplayName("should pass through GET to PreventionManager.jsp without formAction")
        void shouldPassThrough_forGetToPreventionManagerWithoutFormAction() throws Exception {
            when(request.getMethod()).thenReturn("GET");
            when(request.getRequestURI()).thenReturn("/carlos/prevention/PreventionManager.jsp");
            when(request.getParameter("formAction")).thenReturn(null);
            when(request.getParameterNames()).thenReturn(
                    Collections.enumeration(Collections.emptyList()));

            filter.doFilter(request, response, chain);

            verify(chain).doFilter(request, response);
            verify(response, never()).sendError(anyInt(), anyString());
        }

        @Test
        @DisplayName("should block GET to lotnrdeleterecord.jsp (explicit mutator JSP)")
        void shouldBlock_forGetToLotnrDeleteRecordJsp() throws Exception {
            when(request.getMethod()).thenReturn("GET");
            when(request.getRequestURI()).thenReturn("/carlos/admin/lotnrdeleterecord.jsp");

            filter.doFilter(request, response, chain);

            verify(response).sendError(anyInt(), anyString());
            verify(chain, never()).doFilter(request, response);
        }

        @Test
        @DisplayName("should block GET to Add2WaitingList.jsp (unconditional mutator)")
        void shouldBlock_forGetToAdd2WaitingListJsp() throws Exception {
            when(request.getMethod()).thenReturn("GET");
            when(request.getRequestURI()).thenReturn("/carlos/waitinglist/Add2WaitingList.jsp");

            filter.doFilter(request, response, chain);

            verify(response).sendError(anyInt(), anyString());
            verify(chain, never()).doFilter(request, response);
        }

        @Test
        @DisplayName("should block GET to admin JSP with submit=save")
        void shouldBlock_forGetToAdminJspWithSave() throws Exception {
            when(request.getMethod()).thenReturn("GET");
            when(request.getRequestURI()).thenReturn("/carlos/admin/demographicmergerecord.jsp");
            when(request.getParameterNames()).thenReturn(
                    Collections.enumeration(Collections.singletonList("submit")));

            filter.doFilter(request, response, chain);

            verify(response).sendError(anyInt(), anyString());
            verify(chain, never()).doFilter(request, response);
        }

        @Test
        @DisplayName("should pass through GET to admin JSP without mutator params")
        void shouldPassThrough_forGetToAdminJspWithoutSave() throws Exception {
            when(request.getMethod()).thenReturn("GET");
            when(request.getRequestURI()).thenReturn("/carlos/admin/demographicmergerecord.jsp");
            when(request.getParameterNames()).thenReturn(
                    Collections.enumeration(Collections.emptyList()));

            filter.doFilter(request, response, chain);

            verify(chain).doFilter(request, response);
            verify(response, never()).sendError(anyInt(), anyString());
        }
    }

    @Nested
    @DisplayName("GET requests to actions with mismatched URL/class names")
    class MismatchedActionNames {

        @Test
        @DisplayName("should block GET to billingAddCode (BillingAddCode2Action)")
        void shouldBlock_forGetToBillingAddCode() throws Exception {
            when(request.getMethod()).thenReturn("GET");
            when(request.getRequestURI()).thenReturn("/carlos/billing/CA/BC/billingAddCode");
            when(request.getParameter("method")).thenReturn(null);

            filter.doFilter(request, response, chain);

            verify(response).sendError(anyInt(), anyString());
            verify(chain, never()).doFilter(request, response);
        }

        @Test
        @DisplayName("should block GET to rbtAddToGroup (RBTAddToGroup2Action)")
        void shouldBlock_forGetToRbtAddToGroup() throws Exception {
            when(request.getMethod()).thenReturn("GET");
            when(request.getRequestURI()).thenReturn("/carlos/oscarReport/reportByTemplate/actions/rbtAddToGroup");
            when(request.getParameter("method")).thenReturn(null);

            filter.doFilter(request, response, chain);

            verify(response).sendError(anyInt(), anyString());
            verify(chain, never()).doFilter(request, response);
        }

        @Test
        @DisplayName("should block GET to ReportReassign (ReportReassign2Action)")
        void shouldBlock_forGetToReportReassign() throws Exception {
            when(request.getMethod()).thenReturn("GET");
            when(request.getRequestURI()).thenReturn("/carlos/oscarMDS/ReportReassign");
            when(request.getParameter("method")).thenReturn(null);

            filter.doFilter(request, response, chain);

            verify(response).sendError(anyInt(), anyString());
            verify(chain, never()).doFilter(request, response);
        }

        @Test
        @DisplayName("should block GET to Forward (ReportReassign2Action lab forwarding)")
        void shouldBlock_forGetToForward() throws Exception {
            when(request.getMethod()).thenReturn("GET");
            when(request.getRequestURI()).thenReturn("/carlos/lab/CA/ALL/Forward");
            when(request.getParameter("method")).thenReturn(null);

            filter.doFilter(request, response, chain);

            verify(response).sendError(anyInt(), anyString());
            verify(chain, never()).doFilter(request, response);
        }
    }

    @Nested
    @DisplayName("GET requests with abbreviated prefixes (del/rem)")
    class AbbreviatedPrefixes {

        @Test
        @DisplayName("should block GET to delGroup (DeleteGroup2Action)")
        void shouldBlock_forGetToDelGroup() throws Exception {
            when(request.getMethod()).thenReturn("GET");
            when(request.getRequestURI()).thenReturn("/carlos/eforms/delGroup");
            when(request.getParameter("method")).thenReturn(null);

            filter.doFilter(request, response, chain);

            verify(response).sendError(anyInt(), anyString());
            verify(chain, never()).doFilter(request, response);
        }

        @Test
        @DisplayName("should block GET to DelService (EctConDeleteServices2Action)")
        void shouldBlock_forGetToDelService() throws Exception {
            when(request.getMethod()).thenReturn("GET");
            when(request.getRequestURI()).thenReturn("/carlos/encounter/DelService");
            when(request.getParameter("method")).thenReturn(null);

            filter.doFilter(request, response, chain);

            verify(response).sendError(anyInt(), anyString());
            verify(chain, never()).doFilter(request, response);
        }

        @Test
        @DisplayName("should block GET to remFromGroup (RBTRemoveFromGroup2Action)")
        void shouldBlock_forGetToRemFromGroup() throws Exception {
            when(request.getMethod()).thenReturn("GET");
            when(request.getRequestURI()).thenReturn("/carlos/oscarReport/reportByTemplate/actions/remFromGroup");
            when(request.getParameter("method")).thenReturn(null);

            filter.doFilter(request, response, chain);

            verify(response).sendError(anyInt(), anyString());
            verify(chain, never()).doFilter(request, response);
        }
    }

    @Nested
    @DisplayName("HEAD requests (blocked same as GET)")
    class HeadRequests {

        @Test
        @DisplayName("should block HEAD to mutator action")
        void shouldBlock_forHeadToMutatorAction() throws Exception {
            when(request.getMethod()).thenReturn("HEAD");
            when(request.getRequestURI()).thenReturn("/carlos/tickler/addTickler");
            when(request.getParameter("method")).thenReturn(null);

            filter.doFilter(request, response, chain);

            verify(response).sendError(anyInt(), anyString());
            verify(chain, never()).doFilter(request, response);
        }

        @Test
        @DisplayName("should pass through GET to the Report by Template download, a read of a kept result")
        void shouldPassThrough_forGetToReportByTemplateDownload() throws Exception {
            // GenerateOutFiles2Action only reads the result kept for the session (registered as a read gate in
            // MutatorActionGetRejectionContractUnitTest); it answers 405 itself to methods other than GET/POST.
            when(request.getMethod()).thenReturn("GET");
            when(request.getRequestURI()).thenReturn("/carlos/oscarReport/reportByTemplate/generateOutFilesAction");
            when(request.getParameter("method")).thenReturn(null);

            filter.doFilter(request, response, chain);

            verify(chain).doFilter(request, response);
            verify(response, never()).sendError(anyInt(), anyString());
        }

        @Test
        @DisplayName("should pass through HEAD to read-only action")
        void shouldPassThrough_forHeadToReadOnlyAction() throws Exception {
            when(request.getMethod()).thenReturn("HEAD");
            when(request.getRequestURI()).thenReturn("/carlos/web/dashboard/display/DashboardDisplay");
            when(request.getParameter("method")).thenReturn(null);

            filter.doFilter(request, response, chain);

            verify(chain).doFilter(request, response);
            verify(response, never()).sendError(anyInt(), anyString());
        }
    }

    @Nested
    @DisplayName("Confirmation pages (past-tense names should NOT be blocked)")
    class ConfirmationPages {

        @Test
        @DisplayName("should pass through GET to batchsaved.jsp (confirmation page)")
        void shouldPassThrough_forGetToBatchSavedJsp() throws Exception {
            when(request.getMethod()).thenReturn("GET");
            when(request.getRequestURI()).thenReturn("/carlos/admin/batchsaved.jsp");

            filter.doFilter(request, response, chain);

            verify(chain).doFilter(request, response);
            verify(response, never()).sendError(anyInt(), anyString());
        }

        @Test
        @DisplayName("should pass through GET to billingcreated.jsp (confirmation page)")
        void shouldPassThrough_forGetToBillingCreatedJsp() throws Exception {
            when(request.getMethod()).thenReturn("GET");
            when(request.getRequestURI()).thenReturn("/carlos/billing/billingcreated.jsp");

            filter.doFilter(request, response, chain);

            verify(chain).doFilter(request, response);
            verify(response, never()).sendError(anyInt(), anyString());
        }

        @Test
        @DisplayName("should pass through GET to efmformmanagerdeleted (confirmation page)")
        void shouldPassThrough_forGetToDeletedConfirmationAction() throws Exception {
            when(request.getMethod()).thenReturn("GET");
            when(request.getRequestURI()).thenReturn("/carlos/eform/efmformmanagerdeleted");

            filter.doFilter(request, response, chain);

            verify(chain).doFilter(request, response);
            verify(response, never()).sendError(anyInt(), anyString());
        }
    }

    @Nested
    @DisplayName("Allow-list overrides")
    class AllowList {

        @Test
        @DisplayName("should pass through GET to allow-listed mutator action")
        void shouldPassThrough_forAllowListedAction() throws Exception {
            // Re-initialize with an allow-list
            FilterConfig filterConfig = mock(FilterConfig.class);
            when(filterConfig.getInitParameter("allowList")).thenReturn("addticklerview");
            filter.init(filterConfig);

            when(request.getMethod()).thenReturn("GET");
            when(request.getRequestURI()).thenReturn("/carlos/tickler/AddTicklerView");
            when(request.getParameter("method")).thenReturn(null);

            filter.doFilter(request, response, chain);

            verify(chain).doFilter(request, response);
            verify(response, never()).sendError(anyInt(), anyString());
        }

        @Test
        @DisplayName("should pass through GET to allow-listed mutator JSP")
        void shouldPassThrough_forAllowListedJsp() throws Exception {
            FilterConfig filterConfig = mock(FilterConfig.class);
            when(filterConfig.getInitParameter("allowList")).thenReturn("editDocument.jsp");
            filter.init(filterConfig);

            when(request.getMethod()).thenReturn("GET");
            when(request.getRequestURI()).thenReturn("/carlos/documentManager/editDocument.jsp");

            filter.doFilter(request, response, chain);

            verify(chain).doFilter(request, response);
            verify(response, never()).sendError(anyInt(), anyString());
        }
    }

    @Nested
    @DisplayName("Prevention form view gate")
    class PreventionFormViewGate {

        @Test
        @DisplayName("should pass through GET to prevention/ViewAddPreventionData")
        void shouldPassThrough_forGetToViewAddPreventionData() throws Exception {
            when(request.getMethod()).thenReturn("GET");
            when(request.getRequestURI()).thenReturn("/carlos/prevention/ViewAddPreventionData");
            when(request.getParameter("method")).thenReturn(null);

            filter.doFilter(request, response, chain);

            verify(chain).doFilter(request, response);
            verify(response, never()).sendError(anyInt(), anyString());
            verify(response, never()).sendError(anyInt());
        }

        @Test
        @DisplayName("should pass through GET to prevention/ViewAddPreventionData with the exact failing URL parameters")
        void shouldPassThrough_forGetToViewAddPreventionDataWithParams() throws Exception {
            // Reproduces the original failing popup URL, now routed through the
            // dedicated view gate instead of the POST-only AddPrevention action:
            // /carlos/prevention/ViewAddPreventionData?4=4&prevention=Tuberculosis&demographic_no=1&prevResultDesc=
            when(request.getMethod()).thenReturn("GET");
            when(request.getRequestURI()).thenReturn("/carlos/prevention/ViewAddPreventionData");
            when(request.getParameter("method")).thenReturn(null);
            when(request.getParameter("4")).thenReturn("4");
            when(request.getParameter("prevention")).thenReturn("Tuberculosis");
            when(request.getParameter("demographic_no")).thenReturn("1");
            when(request.getParameter("prevResultDesc")).thenReturn("");

            filter.doFilter(request, response, chain);

            verify(chain).doFilter(request, response);
            verify(response, never()).sendError(anyInt(), anyString());
            verify(response, never()).sendError(anyInt());
        }
    }

    @Nested
    @DisplayName("Action name extraction")
    class ActionNameExtraction {

        @Test
        @DisplayName("should extract simple action name from path")
        void shouldExtractSimpleActionName_fromPath() {
            assertThat(HttpMethodGuardFilter.extractActionName("/tickler/addTickler"))
                    .isEqualTo("addTickler");
        }

        @Test
        @DisplayName("should extract nested action name from deep path")
        void shouldExtractNestedActionName_fromDeepPath() {
            assertThat(HttpMethodGuardFilter.extractActionName("/web/dashboard/display/AssignTickler"))
                    .isEqualTo("AssignTickler");
        }

        @Test
        @DisplayName("should extract action name without leading slash")
        void shouldExtractActionName_withoutLeadingSlash() {
            assertThat(HttpMethodGuardFilter.extractActionName("logout"))
                    .isEqualTo("logout");
        }

        @Test
        @DisplayName("should return null for non- path")
        void shouldReturnNull_forNonDoPath() {
            assertThat(HttpMethodGuardFilter.extractActionName("/some/page.jsp"))
                    .isNull();
        }

        @Test
        @DisplayName("should return null for null path")
        void shouldReturnNull_forNullPath() {
            assertThat(HttpMethodGuardFilter.extractActionName(null))
                    .isNull();
        }

        @Test
        @DisplayName("should keep action segment when earlier path segment has parameters")
        void shouldKeepActionSegment_whenEarlierPathSegmentHasParameters() {
            assertThat(HttpMethodGuardFilter.extractActionName("/billing;v=1/CA/ON/SaveBilling"))
                    .isEqualTo("SaveBilling");
        }

        @Test
        @DisplayName("should strip path parameters from mutator action segment")
        void shouldStripPathParameters_fromMutatorActionSegment() {
            assertThat(HttpMethodGuardFilter.extractActionName("/admin/ProviderDelete;jsessionid=secret"))
                    .isEqualTo("ProviderDelete");
        }
    }

    /**
     * Customize Measurements (issue #3335). The Setup* routes only load lists into the
     * session and render a form, so GET must reach them. AddMeasurementMap and
     * RemoveMeasurementMap render their page on a GET without write parameters and reject a
     * non-POST write themselves; the other write routes stay POST-only here.
     */
    @Nested
    @DisplayName("Customize Measurements routes")
    class MeasurementCustomization {

        @ParameterizedTest(name = "GET {0} renders its form")
        @ValueSource(strings = {
                "SetupAddMeasurementType",
                "SetupAddMeasuringInstruction",
                "SetupAddMeasurementGroup",
                "SetupStyleSheetList",
                "SetupGroupList",
                "SetupEditMeasurementGroup",
                "AddMeasurementMap",
                "RemoveMeasurementMap",
                "ViewAddMeasurementMap",
                "ViewRemoveMeasurementMap",
                "ViewViewMeasurementMap"
        })
        void shouldPassThrough_forGetToMeasurementFormRoute(String route) throws Exception {
            when(request.getMethod()).thenReturn("GET");
            when(request.getRequestURI()).thenReturn("/carlos/encounter/oscarMeasurements/" + route);
            when(request.getParameter("method")).thenReturn(null);

            filter.doFilter(request, response, chain);

            verify(chain).doFilter(request, response);
            verify(response, never()).sendError(anyInt(), anyString());
        }

        @ParameterizedTest(name = "GET {0} is refused")
        @ValueSource(strings = {
                "NewMeasurementMap",
                "RemapMeasurementMap",
                "AddMeasurementType",
                "AddMeasuringInstruction",
                "AddMeasurementGroup",
                "DeleteMeasurementTypes"
        })
        void shouldBlock_forGetToMeasurementWriteRoute(String route) throws Exception {
            when(request.getMethod()).thenReturn("GET");
            when(request.getRequestURI()).thenReturn("/carlos/encounter/oscarMeasurements/" + route);
            when(request.getParameter("method")).thenReturn(null);

            filter.doFilter(request, response, chain);

            verify(response).sendError(anyInt(), anyString());
            verify(chain, never()).doFilter(request, response);
        }
    }

    @Nested
    @DisplayName("Other HTTP methods")
    class OtherMethods {

        @Test
        @DisplayName("should pass through PUT requests")
        void shouldPassThrough_forPutRequests() throws Exception {
            when(request.getMethod()).thenReturn("PUT");
            when(request.getRequestURI()).thenReturn("/carlos/tickler/addTickler");

            filter.doFilter(request, response, chain);

            verify(chain).doFilter(request, response);
            verify(response, never()).sendError(anyInt(), anyString());
        }

        @Test
        @DisplayName("should pass through DELETE requests")
        void shouldPassThrough_forDeleteRequests() throws Exception {
            when(request.getMethod()).thenReturn("DELETE");
            when(request.getRequestURI()).thenReturn("/carlos/tickler/addTickler");

            filter.doFilter(request, response, chain);

            verify(chain).doFilter(request, response);
            verify(response, never()).sendError(anyInt(), anyString());
        }
    }

    /**
     * Routes that take their write from a parameter other than {@code method} (issue #3394): neither the
     * route name nor {@code method} gives the write away, so the filter keys on the parameter per route.
     * Real Spring mock requests, so parameter names enumerate as the container would.
     */
    @Nested
    @DisplayName("GET requests carrying a route's own write parameter")
    class RouteWriteParameters {

        private MockHttpServletResponse doFilter(String httpMethod, String route, String... nameValuePairs)
                throws Exception {
            MockHttpServletRequest req = new MockHttpServletRequest(httpMethod, "/carlos" + route);
            req.setContextPath("/carlos");
            for (int i = 0; i < nameValuePairs.length; i += 2) {
                req.addParameter(nameValuePairs[i], nameValuePairs[i + 1]);
            }
            MockHttpServletResponse res = new MockHttpServletResponse();
            filter.doFilter(req, res, chain);
            return res;
        }

        @ParameterizedTest
        @ValueSource(strings = {"numerator", "denominator", "numerator10"})
        void shouldRequirePost_whenClinicalReportIsSelected(String parameter) throws Exception {
            for (String method : java.util.List.of("GET", "HEAD")) {
                var response = doFilter(method, "/RunClinicalReport", parameter, "measurementReport");
                assertThat(response.getStatus()).isEqualTo(405);
                assertThat(response.getHeader("Allow")).isEqualTo("POST");
            }
            verify(chain, never()).doFilter(any(), any());
        }

        @Test
        void shouldAllowGet_whenOpeningTheClinicalReportForm() throws Exception {
            assertThat(doFilter("GET", "/RunClinicalReport").getStatus()).isEqualTo(200);
            verify(chain).doFilter(any(), any());
        }

        static java.util.stream.Stream<String> flowsheetWrites() {
            return Flowsheet2Action.MUTATING_METHODS.stream().sorted();
        }

        @ParameterizedTest
        @MethodSource("flowsheetWrites")
        void shouldRequirePost_forFlowsheetAdminWrites(String method) throws Exception {
            var response = doFilter("GET", "/admin/Flowsheet", "method", method);
            assertThat(response.getStatus()).isEqualTo(405);
            assertThat(response.getHeader("Allow")).isEqualTo("POST");
            verify(chain, never()).doFilter(any(), any());
        }

        @ParameterizedTest
        @ValueSource(strings = {"list", "getTemplateDetails", "getWarnings"})
        void shouldAllowGet_forFlowsheetAdminReads(String method) throws Exception {
            assertThat(doFilter("GET", "/admin/Flowsheet", "method", method).getStatus()).isEqualTo(200);
            verify(chain).doFilter(any(), any());
        }

        @ParameterizedTest
        @CsvSource({
                "/oscarMDS/ForwardingRules, operation, update",
                "/oscarMDS/ForwardingRules, operation, clear",
                "/admin/ForwardingRules, operation, remove",
                "/admin/ForwardingRules, operation, ''",
                "/EditAddress, address, line",
                "/EditAddress, city, city",
                "/EditAddress, province, BC",
                "/EditAddress, postal, postal"
        })
        void shouldBlockGetAndHead_forForwardingRulesOrAddressWrites(String route, String name, String value)
                throws Exception {
            for (String verb : new String[] {"GET", "HEAD"}) {
                MockHttpServletResponse res = doFilter(verb, route, name, value);
                assertThat(res.getStatus()).isEqualTo(405);
                assertThat(res.getHeader("Allow")).isEqualTo("POST");
            }
            verify(chain, never()).doFilter(any(), any());
        }

        @ParameterizedTest
        @CsvSource({
                "/oscarMDS/ForwardingRules, operation, update",
                "/admin/ForwardingRules, operation, update",
                "/EditAddress, address, line"
        })
        void shouldPass_forBareViewOrLegitimatePost(String route, String name, String value) throws Exception {
            assertThat(doFilter("GET", route).getStatus()).isEqualTo(200);
            assertThat(doFilter("POST", route, name, value).getStatus()).isEqualTo(200);
            verify(chain, times(2)).doFilter(any(), any());
        }

        @ParameterizedTest
        @ValueSource(strings = {
                "/provider/rxInteractionWarningLevel", "/DemographicExtService", "/messenger/ReDisplayMessages"
        })
        void shouldBlockGetAndHead_forUnconditionalWrites(String route) throws Exception {
            assertThat(doFilter("GET", route).getStatus()).isEqualTo(405);
            assertThat(doFilter("HEAD", route).getStatus()).isEqualTo(405);
            verify(chain, never()).doFilter(any(), any());
        }

        @ParameterizedTest
        @CsvSource({
                "/PMmodule/StaffManager, add_to_facility",
                "/PMmodule/ProgramManager, disable_restriction",
                "/PMmodule/ProgramManager, enable_restriction",
                "/PMmodule/ProgramManager, activeTmplStatus",
                "/PMmodule/ProgramManager, inactiveTmplStatus"
        })
        void shouldBlockGetAndHead_forPmmWriteDispatch(String route, String dispatch) throws Exception {
            assertThat(doFilter("GET", route, "method", dispatch).getStatus()).isEqualTo(405);
            assertThat(doFilter("HEAD", route, "method", dispatch).getStatus()).isEqualTo(405);
            verify(chain, never()).doFilter(any(), any());
        }

        @ParameterizedTest
        @ValueSource(strings = {"add", "edit", "edit_access", "list", "search"})
        void shouldPassGet_forPmmViewDispatch(String dispatch) throws Exception {
            assertThat(doFilter("GET", "/PMmodule/ProgramManager", "method", dispatch).getStatus()).isEqualTo(200);
            verify(chain).doFilter(any(), any());
        }

        @ParameterizedTest
        @ValueSource(strings = {"GET", "HEAD"})
        @DisplayName("should block the privilege-row Update when it is not posted")
        void shouldBlock_forProviderPrivilegeButtonUpdate(String httpMethod) throws Exception {
            // The working exploit recorded in #2862: privilege bits rewritten from a link.
            MockHttpServletResponse res = doFilter(httpMethod, "/admin/ProviderPrivilege",
                    "buttonUpdate", "Update", "roleUserGroup", "doctor", "objectName", "_casemgmt",
                    "privileger", "on", "privilegew", "on", "priority", "5");

            assertThat(res.getStatus()).isEqualTo(405);
            assertThat(res.getHeader("Allow")).isEqualTo("POST");
            verify(chain, never()).doFilter(any(), any());
        }

        @ParameterizedTest
        @ValueSource(strings = {"submit", "buttonUpdate", "buttonSetPrimaryRole"})
        @DisplayName("should block each Provider Role write parameter, whatever its localized value")
        void shouldBlock_forProviderRoleWriteParameter(String param) throws Exception {
            MockHttpServletResponse res = doFilter("GET", "/admin/ProviderRole", param, "Ajouter");

            assertThat(res.getStatus()).isEqualTo(405);
            verify(chain, never()).doFilter(any(), any());
        }

        @Test
        @DisplayName("should block a message delete sent by GET")
        void shouldBlock_forHandleMessagesDelete() throws Exception {
            MockHttpServletResponse res = doFilter("GET", "/messenger/HandleMessages",
                    "messageNo", "1", "delete", "Delete");

            assertThat(res.getStatus()).isEqualTo(405);
            verify(chain, never()).doFilter(any(), any());
        }

        @Test
        @DisplayName("should block a Select Forms reorder sent by GET")
        void shouldBlock_forFormSelectForward() throws Exception {
            MockHttpServletResponse res = doFilter("GET", "/form/select",
                    "forward", "add", "selectedAddTypes", "2 Minute Walk");

            assertThat(res.getStatus()).isEqualTo(405);
            verify(chain, never()).doFilter(any(), any());
        }

        @ParameterizedTest
        @ValueSource(strings = {"GET", "HEAD"})
        @DisplayName("should block a Teleplan file generation that is not posted")
        void shouldBlock_forGenerateTeleplanFileProviders(String httpMethod) throws Exception {
            // #4439 D3: the generation wrote an MSP batch; only its Create Report form, a POST, may.
            MockHttpServletResponse res = doFilter(httpMethod, "/billing/CA/BC/GenerateTeleplanFile", "providers", "all");

            assertThat(res.getStatus()).isEqualTo(405);
            assertThat(res.getHeader("Allow")).isEqualTo("POST");
            verify(chain, never()).doFilter(any(), any());
        }

        @ParameterizedTest
        @ValueSource(strings = {"GET", "HEAD"})
        @DisplayName("should block an appointment location change that is not posted")
        void shouldBlock_forAppointmentLocationDispatch(String httpMethod) throws Exception {
            // #3982: the Locations tab opens without a dispatch; every dispatch is a change.
            MockHttpServletResponse res = doFilter(httpMethod, "/appointment/apptLocationSetting", "dispatch", "view");

            assertThat(res.getStatus()).isEqualTo(405);
            assertThat(res.getHeader("Allow")).isEqualTo("POST");
            verify(chain, never()).doFilter(any(), any());
        }

        @ParameterizedTest
        @ValueSource(strings = {"GET", "HEAD"})
        @DisplayName("should block a key pair creation that is not posted")
        void shouldBlock_forKeygenCreateKeyName(String httpMethod) throws Exception {
            // #6055: a cross-site GET naming a service stored a key pair; only the page's form, a POST, may.
            MockHttpServletResponse res = doFilter(httpMethod, "/admin/ViewKeygenCreateKey",
                    "name", "FAKE-service", "type", "FAKEPW");

            assertThat(res.getStatus()).isEqualTo(405);
            assertThat(res.getHeader("Allow")).isEqualTo("POST");
            verify(chain, never()).doFilter(any(), any());
        }

        @ParameterizedTest
        @ValueSource(strings = {"view", "modify"})
        @DisplayName("should pass the Statuses tab opened by its menu link or an old bookmark")
        void shouldPassThrough_forAppointmentStatusViewDispatch(String dispatch) throws Exception {
            MockHttpServletResponse res = doFilter("GET", "/appointment/apptStatusSetting", "dispatch", dispatch);

            assertThat(res.getStatus()).isEqualTo(200);
            verify(chain).doFilter(any(), any());
        }

        @ParameterizedTest
        @ValueSource(strings = {"GET", "HEAD"})
        @DisplayName("should block a Key Manager Create Key that names a service and is not posted")
        void shouldBlock_forCreateKeyWithServiceName(String httpMethod) throws Exception {
            // #6321: createKey.jsp stores a key pair for any request that names a service.
            MockHttpServletResponse res = doFilter(httpMethod, "/admin/ViewKeygenCreateKey", "name", "probe-get");

            assertThat(res.getStatus()).isEqualTo(405);
            assertThat(res.getHeader("Allow")).isEqualTo("POST");
            verify(chain, never()).doFilter(any(), any());
        }

        @Test
        @DisplayName("should pass the Teleplan Activity List's year archive, which writes nothing")
        void shouldPassThrough_forGenerateTeleplanFileYearArchive() throws Exception {
            MockHttpServletResponse res = doFilter("GET", "/billing/CA/BC/GenerateTeleplanFile", "year", "2025");

            assertThat(res.getStatus()).isEqualTo(200);
            verify(chain).doFilter(any(), any());
        }

        @Test
        @DisplayName("should match the route and the parameter name case-insensitively")
        void shouldBlock_forDifferentlyCasedRouteAndParameter() throws Exception {
            MockHttpServletResponse res = doFilter("GET", "/admin/providerprivilege", "BUTTONUPDATE", "x");

            assertThat(res.getStatus()).isEqualTo(405);
        }

        @Test
        @DisplayName("should block the write parameter even when its value is empty")
        void shouldBlock_forEmptyWriteParameter() throws Exception {
            MockHttpServletResponse res = doFilter("GET", "/admin/ProviderRole", "submit", "");

            assertThat(res.getStatus()).isEqualTo(405);
        }

        @Test
        @DisplayName("should block the write parameter on a path that needs normalizing")
        void shouldBlock_forWriteParameterOnUnnormalizedPath() throws Exception {
            MockHttpServletResponse res = doFilter("GET", "/x/../admin//ProviderPrivilege;jsessionid=1",
                    "buttonUpdate", "Update");

            assertThat(res.getStatus()).isEqualTo(405);
        }

        @ParameterizedTest
        @ValueSource(strings = {"/admin/ProviderPrivilege", "/admin/ProviderRole", "/messenger/HandleMessages",
                "/billing/CA/BC/GenerateTeleplanFile", "/appointment/apptLocationSetting",
                "/admin/ViewKeygenCreateKey"})
        @DisplayName("should pass a bare GET that only opens the page")
        void shouldPassThrough_forBareGet(String route) throws Exception {
            MockHttpServletResponse res = doFilter("GET", route);

            assertThat(res.getStatus()).isEqualTo(200);
            verify(chain).doFilter(any(), any());
        }

        @Test
        @DisplayName("should pass the Provider Role filter search, which writes nothing")
        void shouldPassThrough_forProviderRoleSearch() throws Exception {
            MockHttpServletResponse res = doFilter("GET", "/admin/ProviderRole",
                    "keyword", "FAKE", "search", "Filter");

            assertThat(res.getStatus()).isEqualTo(200);
            verify(chain).doFilter(any(), any());
        }

        @ParameterizedTest
        @ValueSource(strings = {"reply", "replyAll", "forward"})
        @DisplayName("should pass Reply, Reply All and Forward, which only open the compose page")
        void shouldPassThrough_forHandleMessagesComposeButtons(String button) throws Exception {
            MockHttpServletResponse res = doFilter("GET", "/messenger/HandleMessages",
                    "messageNo", "1", button, "x");

            assertThat(res.getStatus()).isEqualTo(200);
            verify(chain).doFilter(any(), any());
        }

        @Test
        @DisplayName("should pass a POST that carries a write parameter")
        void shouldPassThrough_forPostedWrite() throws Exception {
            MockHttpServletResponse res = doFilter("POST", "/admin/ProviderPrivilege", "buttonUpdate", "Update");

            assertThat(res.getStatus()).isEqualTo(200);
            verify(chain).doFilter(any(), any());
        }

        @Test
        @DisplayName("should not apply a route's write parameters to another route")
        void shouldPassThrough_forWriteParameterNameOnUnlistedRoute() throws Exception {
            // Log Admin's report form sends submit, and it only reads.
            MockHttpServletResponse res = doFilter("GET", "/admin/LogReport", "submit", "Search",
                    "buttonUpdate", "x", "delete", "x");

            assertThat(res.getStatus()).isEqualTo(200);
            verify(chain).doFilter(any(), any());
        }

        @Test
        @DisplayName("should label the refusal with the parameter's name and never its value")
        void shouldLabelRefusal_withWriteParameterNameOnly() throws Exception {
            try (LogCapture logs = LogCapture.forLogger(HttpMethodGuardFilter.class)) {
                doFilter("GET", "/admin/ProviderPrivilege", "buttonUpdate", "FAKE-VALUE-NOT-LOGGED");

                assertThat(logs.messages()).hasSize(1);
                assertThat(logs.messages().get(0))
                        .contains("/admin/ProviderPrivilege")
                        .contains("(write parameter buttonUpdate)")
                        .doesNotContain("FAKE-VALUE-NOT-LOGGED");
            }
        }

        @ParameterizedTest
        @ValueSource(strings = {"GET", "HEAD"})
        @DisplayName("should block the Dx registry's code-description write sent without POST")
        void shouldBlock_forDxresearchEditDesc(String httpMethod) throws Exception {
            MockHttpServletResponse res = doFilter(httpMethod, "/report/DxresearchReport",
                    "method", "editDesc", "editingCodeType", "icd9", "editingCodeCode", "250",
                    "editingCodeDesc", "FAKE");

            assertThat(res.getStatus()).isEqualTo(405);
            verify(chain, never()).doFilter(any(), any());
        }

        @ParameterizedTest
        @ValueSource(strings = {"patientRegistedAll", "patientExcelReport", "addSearchCode", "clearSearchCode"})
        @DisplayName("should pass the Dx registry's report dispatches")
        void shouldPassThrough_forDxresearchReportMethods(String method) throws Exception {
            MockHttpServletResponse res = doFilter("GET", "/report/DxresearchReport", "method", method);

            assertThat(res.getStatus()).isEqualTo(200);
            verify(chain).doFilter(any(), any());
        }

        @ParameterizedTest(name = "{0} rejects GET and HEAD with 405")
        @ValueSource(strings = {
                "/encounter/EnableConRequestResponse",
                "/encounter/UpdateServiceSpecialists",
                "/encounter/UpdateInstitutionDepartment",
                "/eform/uploadHtml",
                "/eform/imageUpload",
                "/eform/restoreEForm",
                "/eform/unRemoveEForm",
                "/admin/MergeRecords",
                "/lab/CA/ALL/UnlinkDemographic",
                "/ClientImage"
        })
        @DisplayName("should block newly enrolled unconditional mutator routes on GET and HEAD")
        void shouldBlockNewlyEnrolledMutatorRoutes_onGetAndHead(String route) throws Exception {
            for (String verb : java.util.List.of("GET", "HEAD")) {
                MockHttpServletResponse res = doFilter(verb, route);
                assertThat(res.getStatus()).isEqualTo(405);
                assertThat(res.getHeader("Allow")).isEqualTo("POST");
                verify(chain, never()).doFilter(any(), any());
            }
        }

        @ParameterizedTest
        @ValueSource(strings = {
                "/admin/UpdateDemographicProvider?update=UpdateMrp",
                "/encounter/EditSpecialists?delete=Delete",
                "/encounter/EditInstitutions?delete=Delete",
                "/encounter/EditDepartments?delete=Delete",
                "/lookupListManagerAction?method=order",
                "/lookupListManagerAction?method=add",
                "/lookupListManagerAction?method=remove",
                "/eform/manageEForm?method=importEForm"
        })
        @DisplayName("should block newly enrolled write parameters and mutator method values on GET and HEAD")
        void shouldBlockNewlyEnrolledWriteParamsAndMethodValues_onGetAndHead(String routeWithQuery) throws Exception {
            String[] parts = routeWithQuery.split("\\?");
            String[] kv = parts[1].split("=");
            for (String verb : java.util.List.of("GET", "HEAD")) {
                MockHttpServletResponse res = doFilter(verb, parts[0], kv[0], kv[1]);
                assertThat(res.getStatus()).isEqualTo(405);
                assertThat(res.getHeader("Allow")).isEqualTo("POST");
                verify(chain, never()).doFilter(any(), any());
            }
        }

        @ParameterizedTest
        @ValueSource(strings = {
                "/admin/UpdateDemographicProvider",
                "/encounter/EditSpecialists",
                "/encounter/EditInstitutions",
                "/encounter/EditDepartments"
        })
        @DisplayName("should pass through bare GET on conditional editor routes without Allow header")
        void shouldPassThrough_onBareGetForConditionalEditors(String route) throws Exception {
            MockHttpServletResponse res = doFilter("GET", route);

            assertThat(res.getStatus()).isEqualTo(200);
            assertThat(res.getHeader("Allow")).isNull();
            verify(chain).doFilter(any(), any());
        }

        @ParameterizedTest
        @ValueSource(strings = {
                "/lookupListManagerAction?method=manage",
                "/eform/manageEForm?method=exportEForm"
        })
        @DisplayName("should pass through read-only method dispatches on GET")
        void shouldPassThrough_forReadOnlyMethodDispatches(String routeWithQuery) throws Exception {
            String[] parts = routeWithQuery.split("\\?");
            String[] kv = parts[1].split("=");
            MockHttpServletResponse res = doFilter("GET", parts[0], kv[0], kv[1]);

            assertThat(res.getStatus()).isEqualTo(200);
            verify(chain).doFilter(any(), any());
        }
    }

    @Nested
    @DisplayName("Null bytes in the request path")
    class NullBytes {

        @Test
        @DisplayName("should refuse a GET whose raw URI carries a null byte")
        void shouldRefuseWithBadRequest_whenRawUriHasNullByte() throws Exception {
            when(request.getMethod()).thenReturn("GET");
            when(request.getRequestURI()).thenReturn("/carlos/provider/providercontrol\0.jsp");
            when(request.getServletPath()).thenReturn("/provider/providercontrol");

            filter.doFilter(request, response, chain);

            verify(response).sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid request URI");
            verify(chain, never()).doFilter(request, response);
        }

        @Test
        @DisplayName("should refuse a GET whose decoded container path carries a null byte")
        void shouldRefuseWithBadRequest_whenContainerPathHasNullByte() throws Exception {
            // The raw URI keeps %00 encoded; only the decoded container path holds the byte.
            when(request.getMethod()).thenReturn("GET");
            when(request.getRequestURI()).thenReturn("/carlos/provider/providercontrol%00.jsp");
            when(request.getServletPath()).thenReturn("/provider/providercontrol\0.jsp");

            filter.doFilter(request, response, chain);

            verify(response).sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid request URI");
            verify(chain, never()).doFilter(request, response);
        }

        @Test
        @DisplayName("should judge the container path when a request double reports no raw URI")
        void shouldPassThrough_whenRawUriIsNullAndPathIsReadOnly() throws Exception {
            when(request.getMethod()).thenReturn("GET");
            when(request.getRequestURI()).thenReturn(null);
            when(request.getServletPath()).thenReturn("/provider/providercontrol");

            filter.doFilter(request, response, chain);

            verify(response, never()).sendError(anyInt(), anyString());
            verify(chain).doFilter(request, response);
        }
    }
}
