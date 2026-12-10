<%--

    Copyright (c) 2012- Centre de Medecine Integree
    Modifications by CARLOS Contributors, 2026.

    This software is published under the GPL GNU General Public License.
    This program is free software; you can redistribute it and/or
    modify it under the terms of the GNU General Public License
    as published by the Free Software Foundation; either version 2
    of the License, or (at your option) any later version. 

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
    GNU General Public License for more details.

    You should have received a copy of the GNU General Public License
    along with this program; if not, write to the Free Software
    Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.

    This software was written for
    Centre de Medecine Integree, Saint-Laurent, Quebec, Canada to be provided
    as part of the OSCAR McMaster EMR System


    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

--%>
<%--
    Purpose:
        The E-Chart's Note Browser: one patient's private documents and encounter notes side by
        side, opened from the chart's "Browse Notes" control (casemgmt/ViewNoteBrowser).

    Features:
        Document list with preview, Add Tickler, Edit, Delete / Undelete and Refile (the mutations
        POST the DisplayDoc form to the casemgmt/NoteBrowserDocument* actions); encounter-note
        list with preview and Print. The view-status, sort and doc-type filters re-open this
        GET-only gate with a GET built from the filter fields, never by POSTing the form.

    Parameters:
        demographic_no  the patient (required; _eChart r and the _eChart$<demo> lock apply).
        chartContext    optional authenticated chart-window program, retained through document mutations.
        view            document type filter, raw ("all" for every type).
        viewstatus      active | deleted | all.
        sortorder       Content | Observation | Update.
        FirstTime       "1" on the first open, to size and place the popup.

    @since 2012 (Centre de Medecine Integree); documented 2026-10 for issue #4131
--%>


<%@page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>
<%@page import="java.util.Hashtable" %>

<%@page import="java.util.Collections" %>
<%@page import="io.github.carlos_emr.MyDateFormat" %>
<%@page import="io.github.carlos_emr.carlos.util.DateUtils" %>
<%@page import="java.util.ArrayList" %>

<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>



<%@ taglib uri="/WEB-INF/oscar-tag.tld" prefix="oscar" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>

<%@ taglib uri="carlos" prefix="carlos" %>
<jsp:useBean id="oscarVariables" class="java.util.Properties" scope="page"/>

<%@page import="java.util.List" %>
<%@page import="io.github.carlos_emr.carlos.documentManager.EDocUtil,io.github.carlos_emr.carlos.documentManager.EDoc" %>
<%@page import="io.github.carlos_emr.carlos.casemgmt.web.NoteDisplay,io.github.carlos_emr.carlos.casemgmt.web.NoteDisplayLocal" %>
<%@page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@page import="io.github.carlos_emr.carlos.managers.SecurityInfoManager,io.github.carlos_emr.carlos.documentManager.DocumentListAccess" %>
<%@page import="io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager,io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote" %>
<%@page import="io.github.carlos_emr.carlos.commn.dao.QueueDao" %>
<%@page import="org.springframework.web.context.WebApplicationContext" %>
<%@page import="org.springframework.web.context.support.WebApplicationContextUtils" %>
<%-- nosemgrep: carlos.jsp-scriptlet-xss.variable-request -- demographicID is only passed raw as the demographicNo attribute of <oscar:nameage>, which parses it as an integer (skipping on failure) and SafeEncode-encodes its output; every HTML/URL output of it uses <carlos:encode>. --%>
<%
    if (session.getAttribute("userrole") == null) {
        response.sendRedirect(request.getContextPath() + "/logoutPage");
    }

    LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    String demographicID = request.getParameter("demographic_no");
    SecurityInfoManager documentSecurity = SpringUtils.getBean(SecurityInfoManager.class);
    int patientNumber;
    try {
        if (demographicID == null || !demographicID.matches("[0-9]+")) throw new NumberFormatException();
        patientNumber = Integer.parseInt(demographicID);
        if (patientNumber <= 0) throw new NumberFormatException();
    } catch (NumberFormatException invalid) {
        response.sendError(HttpServletResponse.SC_FORBIDDEN);
        return;
    }
    if (loggedInInfo == null || !documentSecurity.isAllowedAccessToPatientRecord(loggedInInfo, patientNumber)) {
        response.sendError(HttpServletResponse.SC_FORBIDDEN);
        return;
    }
    boolean canReadDocuments = DocumentListAccess.mayReadPatient(loggedInInfo, documentSecurity, demographicID);
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_eChart"
                   rights="r" reverse="<%=true%>">
    <fmt:message key="encounter.noteBrowser.accessDenied"/>
    <% response.sendRedirect(request.getContextPath() + "/noRights.html"); %>
</security:oscarSec>
<security:oscarSec roleName="<%=roleName$%>"
                   objectName='<%="_eChart$"+demographicID%>' rights="o"
                   reverse="<%=false%>">
    <fmt:message key="encounter.noteBrowser.accessDenied"/>
    <% response.sendRedirect(request.getContextPath() + "/noRights.html"); %>
</security:oscarSec>

<%
    String errorMessage = request.getParameter("errorMessage");
    if (errorMessage == null) errorMessage = "";

    WebApplicationContext ctx = WebApplicationContextUtils.getRequiredWebApplicationContext(getServletContext());
    QueueDao queueDao = (QueueDao) ctx.getBean(QueueDao.class);
    List<Hashtable> queues = canReadDocuments ? queueDao.getQueues() : Collections.emptyList();
    int queueId = 1;

    String viewstatus = request.getParameter("viewstatus");
    if (viewstatus == null) {
        viewstatus = "active";
    }
    String view = "all";
    if (request.getParameter("view") != null) {
        view = request.getParameter("view");
    }
    // No second URLDecoder pass: every caller (the doc-type links, the filter reload's
    // URLSearchParams GET and the mutation actions' redirects) sends the raw type once
    // encoded, and decoding again turned a literal "+" in a type name into a space.

    String module = "demographic";

    ArrayList doctypes = canReadDocuments ? EDocUtil.getDoctypes("demographic") : new ArrayList();
    ArrayList<ArrayList<EDoc>> categories = new ArrayList<ArrayList<EDoc>>();
    ArrayList<EDoc> docs = new ArrayList<EDoc>();

    String sortorder = "";
    EDocUtil.EDocSort sort = null;
    if (request.getParameter("sortorder") != null && request.getParameter("sortorder").equals("Observation")) {
        sort = EDocUtil.EDocSort.OBSERVATIONDATE;
        sortorder = "Observation";
    } else if (request.getParameter("sortorder") != null && request.getParameter("sortorder").equals("Update")) {
        sort = EDocUtil.EDocSort.DATE;
        sortorder = "Update";
    } else {
        sort = EDocUtil.EDocSort.CONTENTDATE;
        sortorder = "Content";
    }
    if (canReadDocuments) {
        docs = DocumentListAccess.readableDocuments(loggedInInfo, documentSecurity,
                EDocUtil.listDocs(loggedInInfo, module, demographicID, view, EDocUtil.PRIVATE, sort, viewstatus));
    }


%>

<html>
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="encounter.noteBrowser.title"/> - <oscar:nameage
            demographicNo="<%= String.valueOf(patientNumber) %>"/></title>
    <fmt:message key="encounter.noteBrowser.confirmDeleteDocument" var="deleteDocumentPrompt"/>
    <script type="text/javascript">
        var noteBrowserPatient = '<%= SafeEncode.forJavaScript(demographicID) %>';
        var noteBrowserChartContext = '<%= SafeEncode.forJavaScript(io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext.token(request)) %>';

        function noteBrowserActionUrl(operation, encList) {
            return '<%= SafeEncode.forJavaScript(request.getContextPath()) %>/CaseManagementEntry?method='
                + encodeURIComponent(operation) + '&demographicNo=' + encodeURIComponent(noteBrowserPatient)
                + (noteBrowserChartContext ? '&chartContext=' + encodeURIComponent(noteBrowserChartContext) : '')
                + encList + '&printCPP=false&printRx=false';
        }

        function popup(vheight, vwidth, varpage) { //open a new popup window
            var page = "" + varpage;
            windowprops = "height=" + vheight + ",width=" + vwidth + ",location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=0,screenY=0,top=0,left=0";
            var popup = window.open(page, "popup1", windowprops);
            if (popup != null) {
                if (popup.opener == null) {
                    popup.opener = self;
                }
                popup.focus();
            }
        }

        // casemgmt/ViewNoteBrowser is a GET/HEAD-only view gate (ViewClinical2Action answers 405
        // to anything else), so the view/status/sort filters re-open the page with a GET built
        // from the filter fields only. Submitting the DisplayDoc form would POST, and its
        // CSRFGuard token must never be copied into a GET URL. The form itself stays POST for
        // the delete/undelete/refile mutation actions.
        function reloadNoteBrowser() {
            var form = document.DisplayDoc;
            var params = new URLSearchParams();
            params.set('demographic_no', form.demographic_no.value);
            params.set('view', form.view.value);
            params.set('viewstatus', form.viewstatus.value);
            params.set('sortorder', form.sortorder.value);
            if (noteBrowserChartContext) params.set('chartContext', noteBrowserChartContext);
            window.location.href = '<%= request.getContextPath() %>/casemgmt/ViewNoteBrowser?' + params.toString();
        }

        function ReLoadDoc() {
            document.DisplayDoc.viewstatus.value = document.DisplayDoc.selviewstatus.options[document.DisplayDoc.selviewstatus.selectedIndex].value;
            document.DisplayDoc.sortorder.value = document.DisplayDoc.selsortorder.options[document.DisplayDoc.selsortorder.selectedIndex].value;
            reloadNoteBrowser();
        }

        function LoadView(viewstr) {
            document.DisplayDoc.view.value = viewstr;
            document.DisplayDoc.viewstatus.value = document.DisplayDoc.selviewstatus.options[document.DisplayDoc.selviewstatus.selectedIndex].value;
            reloadNoteBrowser();
        }

        function DeleteDoc() {
            var selected = getSelected(document.getElementById('doclist'));
            if (selected.length !== 1 || !confirm('<%= SafeEncode.forJavaScript((String)pageContext.getAttribute("deleteDocumentPrompt")) %>'.replace('{0}', function () { return selected[0].title; }))) {
                return;
            }
            document.DisplayDoc.action = '<%= request.getContextPath() %>/casemgmt/NoteBrowserDocumentDelete';
            document.DisplayDoc.delDocumentNo.value = docid;
            document.DisplayDoc.viewstatus.value = document.DisplayDoc.selviewstatus.options[document.DisplayDoc.selviewstatus.selectedIndex].value;
            document.DisplayDoc.submit();
        }

        function UnDeleteDoc() {
            document.DisplayDoc.action = '<%= request.getContextPath() %>/casemgmt/NoteBrowserDocumentUndelete';
            document.DisplayDoc.undelDocumentNo.value = docid;
            document.DisplayDoc.viewstatus.value = document.DisplayDoc.selviewstatus.options[document.DisplayDoc.selviewstatus.selectedIndex].value;
            document.DisplayDoc.submit();
        }

        function RefileDoc() {
            document.DisplayDoc.action = '<%= request.getContextPath() %>/casemgmt/NoteBrowserDocumentRefile';
            document.DisplayDoc.refileDocumentNo.value = docid;
            document.DisplayDoc.viewstatus.value = document.DisplayDoc.selviewstatus.options[document.DisplayDoc.selviewstatus.selectedIndex].value;
            document.DisplayDoc.submit();
        }

        function setQueue() {
            document.DisplayDoc.queueId.value = document.getElementById('queueList').options[document.getElementById('queueList').selectedIndex].value;
        }

        function getWidth() {
            var myWidth = 0;
            if (typeof (window.innerWidth) == 'number') {
                //Non-IE
                myWidth = window.innerWidth;
            } else if (document.documentElement && document.documentElement.clientWidth) {
                //IE 6+ in 'standards compliant mode'
                myWidth = document.documentElement.clientWidth;
            } else if (document.body && document.body.clientHeight) {
                //IE 4 compatible
                myWidth = document.body.clientWidth;
            }
            return myWidth;
        }


        function getHeight() {
            var myHeight = 0;
            if (typeof (window.innerHeight) == 'number') {
                //Non-IE
                myHeight = window.innerHeight;
            } else if (document.documentElement && document.documentElement.clientHeight) {
                //IE 6+ in 'standards compliant mode'
                myHeight = document.documentElement.clientHeight;
            } else if (document.body && (document.body.clientHeight)) {
                //IE 4 compatible
                myHeight = document.body.clientHeight;
            }
            return myHeight;
        }


        function buildPreviewIframe(src, attrs) {
            var iframe = document.createElement('iframe');
            iframe.src = src;
            if (attrs.width !== undefined) iframe.width = String(attrs.width);
            if (attrs.height !== undefined) iframe.height = String(attrs.height);
            if (attrs.style !== undefined) iframe.setAttribute('style', attrs.style);
            if (attrs.title !== undefined) iframe.title = attrs.title;
            return iframe;
        }

        showPageImg = function (curdocid, doctype) {
            var docdisp = document.getElementById('docdisp');
            var docextrainfo = document.getElementById('docextrainfo');
            var docinfo = document.getElementById('docinfo');
            if (curdocid != "0") {
                var encodedId = encodeURIComponent(curdocid);
                var url2 = '<%=request.getContextPath()%>' + '/documentManager/ManageDocument?method=display&doc_no=' + encodedId;
                docdisp.replaceChildren(buildPreviewIframe(url2, {
                    width: getWidth() - 40,
                    height: getHeight() - 50,
                    title: 'Document preview'
                }));

                var url4 = '<%=request.getContextPath()%>' + '/documentManager/ManageDocument?method=viewDocumentDescription&doc_no=' + encodedId;
                docextrainfo.replaceChildren(buildPreviewIframe(url4, {
                    style: 'height:250px;width:100%;border:0;',
                    title: 'Document details'
                }));

                var url5 = '<%=request.getContextPath()%>' + '/documentManager/ManageDocument?method=viewAnnotationAcknowledgementTickler&doc_no=' + encodedId;
                docinfo.replaceChildren(buildPreviewIframe(url5, {
                    style: 'height:100px;width:100%;border:0;',
                    title: 'Document annotations, acknowledgements and ticklers'
                }));

                document.getElementById('printnotesbutton').style.visibility = 'hidden';
            } else {
                docdisp.replaceChildren();
                docinfo.replaceChildren();
                docextrainfo.replaceChildren();
            }

        }
        showPageCombineImg = function (doclist) {
            var url2 = '<%=request.getContextPath()%>' + '/documentManager/combinePDFs?ContentDisposition=inline' + doclist;
            document.getElementById('docdisp').replaceChildren(buildPreviewIframe(url2, {
                style: 'width:' + (getWidth() - 40) + 'px;height:' + (getHeight() - 50) + 'px;border:0;',
                title: 'Document preview'
            }));
            document.getElementById('docinfo').replaceChildren();
            document.getElementById('docextrainfo').replaceChildren();
            document.getElementById('printnotesbutton').style.visibility = 'hidden';

        }

        function showEncounter(encList) {
            var url2 = noteBrowserActionUrl('displayNotes', encList);
            var iframe = document.createElement('iframe');
            iframe.src = url2;
            iframe.width = (getWidth() - 40);
            iframe.height = (getHeight() - 300);
            iframe.addEventListener('load', function() {
                if (document.activeElement && document.activeElement.tagName === 'IFRAME') {
                    var encListEl = document.getElementById('encounterlist');
                    if (encListEl) {
                        encListEl.focus();
                    }
                }
            });
            var docdisp = document.getElementById('docdisp');
            docdisp.replaceChildren(iframe);
            document.getElementById('docinfo').replaceChildren();
            document.getElementById('docextrainfo').replaceChildren();
            document.getElementById('printnotesbutton').style.visibility = 'visible';
        }

        function getSelected(opt) {
            var selected = new Array();
            var index = 0;
            for (var intLoop = 0; intLoop < opt.length; intLoop++) {
                if (opt[intLoop].selected) {
                    index = selected.length;
                    selected[index] = new Object;
                    selected[index].value = opt[intLoop].value;
                    selected[index].title = opt[intLoop].title;
                    selected[index].index = intLoop;
                }
            }
            return selected;
        }

        function getDoc() {
            var th = document.getElementById('doclist');
            var selected = new Array();
            selected = getSelected(th);

            if (selected.length == 0) {

                var div_ref = document.getElementById("docbuttons");
                div_ref.style.visibility = "hidden";
                docid = "0";
                showPageImg(docid, "");

            } else {
                var th1 = document.getElementById('encounterlist');
                th1.selectedIndex = -1;
            }
            if (selected.length >= 2) {
                var div_ref = document.getElementById("docbuttons");
                div_ref.style.visibility = "hidden";

                var docList = '';
                var combinePdf = true;
                for (k = 0; k < selected.length; k++) {
                    var docnoindexend = selected[k].value.indexOf('-');


                    var docno = selected[k].value.substring(0, docnoindexend);
                    var doctype = selected[k].value.substring(docnoindexend + 1, selected[k].value.length);
                    if (doctype == "text/html") combinePdf = false;
                    docList = docList + '&docNo=' + encodeURIComponent(docno);
                }

                if (combinePdf == true) {
                    showPageCombineImg(docList);
                } else {
                    alert("<fmt:message key="encounter.noteBrowser.msgOnlyPDFCanBeCombined"/>");
                    setdefaultdoc();
                }

            } else if (selected.length == 1) {
                var docidindexend = selected[0].value.indexOf('-');
                docid = selected[0].value.substring(0, docidindexend);
                doctype = selected[0].value.substring(docidindexend + 1, selected[0].value.length);

                showPageImg(docid, doctype);
                var div_ref = document.getElementById("docbuttons");
                div_ref.style.visibility = "visible";
                // The Refile control is only rendered in the published view; the deleted view
                // offers Undelete instead, so there may be nothing to show or hide.
                var refile = document.getElementById("refilebutton");
                if (refile) {
                    refile.style.visibility = (doctype == "text/html") ? "hidden" : "visible";
                }
            }
        }

        function setdefaultencounter() {
            var enclistObj = document.getElementById('encounterlist');
            if (enclistObj.length >= 1) {
                enclistObj.selectedIndex = 0;
                enclistObj.focus();

                getEncounter();
                enclistObj.focus();
            }
        }

        function setdefaultdoc() {

            var doclistObj = document.getElementById('doclist');
            if (doclistObj.length >= 1) {
                doclistObj.selectedIndex = 0;
                doclistObj.focus();

                getDoc();
                doclistObj.focus();
            } else if (doclistObj.length == 0) {
                div_ref = document.getElementById("docbuttons");
                div_ref.style.visibility = "hidden";

            }

        }

        function getEncounter() {
            var th = document.getElementById('encounterlist');
            var selected = new Array();
            selected = getSelected(th);

            var encList = '';
            if (selected.length >= 1) {
                var th1 = document.getElementById('doclist');
                th1.selectedIndex = -1;
                getDoc();

                for (k = 0; k < selected.length; k++) {

                    if (encList == '') {
                        encList = '&notes2print=' + selected[k].value;
                    } else {
                        encList = encList + ',' + selected[k].value;
                    }
                }
            }
            showEncounter(encList);
        }

        function PrintEncounter() {

            var th = document.getElementById('encounterlist');
            var selected = new Array();
            selected = getSelected(th);
            var encList = '';
            if (selected.length >= 1) {
                var th1 = document.getElementById('doclist');
                th1.selectedIndex = -1;
                getDoc();

                for (k = 0; k < selected.length; k++) {
                    if (encList == '') {
                        encList = '&notes2print=' + selected[k].value;
                    } else {
                        encList = encList + ',' + selected[k].value;
                    }
                }

                popup(700, 960, noteBrowserActionUrl('print', encList), 'PrintEncounter');
            }
        }

        function AddTickler() {
            <c:set var="__enc_3"><carlos:encode value='<%= demographicID %>' context="uriComponent"/></c:set>
            popup(450, 600, '<%=request.getContextPath()%>/tickler/ForwardDemographicTickler?docType=DOC&docId=' + docid + '&demographic_no=<carlos:encode value='${__enc_3}' context="javaScript"/>', 'tickler');
        }


        function DocEdit() {
            var th = document.getElementById('doclist');
            var selected = new Array();
            selected = getSelected(th);
            var docidindexend = selected[0].value.indexOf('-');
            docid = selected[0].value.substring(0, docidindexend);
            var doctype = selected[0].value.substring(docidindexend + 1, selected[0].value.length);

            if (doctype == 'text/html') {
                <c:set var="__enc_4"><carlos:encode value='<%= demographicID %>' context="uriComponent"/></c:set>
                popup(450, 600, '<%= request.getContextPath() %>/documentManager/ViewAddEditHtml?editDocumentNo=' + docid + '&function=<%=module%>&functionid=<carlos:encode value='${__enc_4}' context="javaScript"/>', 'EditDoc');
            } else {

                <c:set var="__enc_5"><carlos:encode value='<%= demographicID %>' context="uriComponent"/></c:set>
                popup(350, 500, '<%= request.getContextPath() %>/documentManager/ViewEditDocument?editDocumentNo=' + docid + '&function=<%=module%>&functionid=<carlos:encode value='${__enc_5}' context="javaScript"/>', 'EditDoc');
            }
        }

        function getParameter(paramName) {
            var searchString = window.location.search.substring(1);
            var i, val;
            var params = searchString.split("&");

            for (i = 0; i < params.length; i++) {
                val = params[i].split("=");
                if (val[0] == paramName) {
                    return val[1];
                }
            }
            return null;
        }

        function OnLoad() {

            var FirstTime = getParameter("FirstTime");
            if (FirstTime != null && FirstTime == "1") {
                window.resizeTo(screen.width - 1045, screen.height - 40);
                window.moveTo(1045, 0);
            }
            setdefaultencounter();
        }
    </script>
</head>
<body onload="OnLoad();">
<form name="DisplayDoc" method="post" action="<%= request.getContextPath() %>/casemgmt/ViewNoteBrowser">
    <% String mutationChartContext = io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext.token(request);
       if (mutationChartContext != null) { %>
    <input type="hidden" name="chartContext" value="<%= SafeEncode.forHtmlAttribute(mutationChartContext) %>">
    <% } %>

    <table>
        <%if (errorMessage.length() > 0) {%>
        <tr>
            <td><b><font color="red">An error occurred while processing your request in CARLOS EMR. Please try again or contact your system administrator if the problem persists.
            </font></b></td>
        </tr>
        <%}%>
        <tr>
            <td align="left" valign="top" width="50%">
                <oscar:nameage demographicNo="<%= demographicID %>"/><br>

                <input type="hidden" name="viewstatus" value="<carlos:encode value='<%= viewstatus %>' context="htmlAttribute"/>">
                <input type="hidden" name="sortorder" value="<carlos:encode value='<%= sortorder %>' context="htmlAttribute"/>">

                <fmt:message key="encounter.noteBrowser.msgViewStatus"/> <select id="selviewstatus"
                                                                                       name="selviewstatus"
                                                                                       onchange="ReLoadDoc()">
                <option value="all"
                        <%=viewstatus.equalsIgnoreCase("all") ? "selected" : ""%>><fmt:message key="encounter.noteBrowser.msgAll"/></option>
                <option value="deleted"
                        <%=viewstatus.equalsIgnoreCase("deleted") ? "selected" : ""%>><fmt:message key="encounter.noteBrowser.msgDeleted"/></option>
                <option value="active"
                        <%=viewstatus.equalsIgnoreCase("active") ? "selected" : ""%>><fmt:message key="encounter.noteBrowser.msgPublished"/></option>
            </select>

                <fmt:message key="encounter.noteBrowser.msgSortDate"/>
                <select id="selsortorder" name="selsortorder" onchange="ReLoadDoc()">
                    <option value="Content"
                            <%=sortorder.equalsIgnoreCase("Content") ? "selected" : ""%>><fmt:message key="encounter.noteBrowser.msgContent"/></option>
                    <option value="Observation"
                            <%=sortorder.equalsIgnoreCase("Observation") ? "selected" : ""%>><fmt:message key="encounter.noteBrowser.msgObservation"/></option>
                    <option value="Update"
                            <%=sortorder.equalsIgnoreCase("Update") ? "selected" : ""%>><fmt:message key="encounter.noteBrowser.msgUpdate"/></option>

                </select>
                <fieldset>
                    <legend><fmt:message key="encounter.noteBrowser.msgView"/>:</legend>
                    <input type="hidden" name="view" value="<carlos:encode value='<%= view %>' context="htmlAttribute"/>">
                    <input type="hidden" name="demographic_no" value="<carlos:encode value='<%= demographicID %>' context="htmlAttribute"/>">
                    <input type="hidden" name="demographicNo" value="<carlos:encode value='<%= demographicID %>' context="htmlAttribute"/>">
                    <input type="hidden" name="undelDocumentNo" value="">
                    <input type="hidden" name="delDocumentNo" value="">
                    <input type="hidden" name="refileDocumentNo" value="">
                    <input type="hidden" name="queueId" value="<%=queueId%>">

                    <a
                            href="#" onclick="LoadView('all'); return false;"><%=view.equals("all") ? "<b>" : ""%>
                        All<%=view.equals("all") ? "</b>" : ""%>
                    </a> <% for (int i3 = 0; i3 < doctypes.size(); i3++) {%>
                    | <a
                        href="#"
                        onclick="LoadView('<carlos:encode value='<%= (String) doctypes.get(i3) %>' context="javaScriptAttribute"/>'); return false;"><%=view.equals(doctypes.get(i3)) ? "<b>" : ""%><carlos:encode value='<%= (String) doctypes.get(i3) %>' context="html"/><%=view.equals(doctypes.get(i3)) ? "</b>" : ""%>
                </a>
                    <%}%>
                </fieldset>
                <div id="docbuttons">
                    <% if (viewstatus.equalsIgnoreCase("active")) {%>
                    <% if (module.equalsIgnoreCase("demographic")) {%>
                    <input type="button" value="<fmt:message key="encounter.noteBrowser.msgAddTickler"/>"
                           onclick="AddTickler();"> <%}%>
                    <input type="button" value="<fmt:message key="encounter.noteBrowser.msgEdit"/>"
                           onclick="DocEdit();">
                    <input type="button" value="<fmt:message key="encounter.noteBrowser.msgDelete"/>"
                           onclick="DeleteDoc();">
                    <div id="refilebutton">
                        <input type="button" value="<fmt:message key="encounter.noteBrowser.msgRefile"/>"
                               onclick="RefileDoc();">
                        <select id="queueList" name="queueList" onchange="setQueue();">
                            <%
                                for (Hashtable ht : queues) {
                                    int id = (Integer) ht.get("id");
                                    String qName = (String) ht.get("queue");
                            %>
                            <option value="<%=id%>" <%=((id == queueId) ? " selected" : "")%>><carlos:encode value='<%= qName %>' context="html"/>
                            </option>
                            <%}%>
                        </select>
                    </div>
                    <%} else if (viewstatus.equalsIgnoreCase("deleted")) {%>
                    <input type="button" value="<fmt:message key="encounter.noteBrowser.msgUndelete"/>"
                           onclick="UnDeleteDoc();">
                    <%}%>
                </div>


                <div id="docinfo"></div>
                <%-- Print must not be a submit control (issue #4368). It used to be an image
                     input, a submit control that inside DisplayDoc also POSTed the form to the
                     GET/HEAD-only ViewNoteBrowser gate, replacing the note browser with a 405.
                     A "return false" in onclick only helped while PrintEncounter() ran without
                     throwing, so it is a type="button" control now: it can never submit the
                     form, and DisplayDoc is left with no submit control at all (its only POSTs
                     are the explicit document.DisplayDoc.submit() calls of the mutations). --%>
                <div id="printnotesbutton"><button type="button" id="imgPrintEncounter"
                                                   onclick="PrintEncounter();"
                                                   title='<fmt:message key="encounter.Index.btnPrint"/>'
                                                   style="border:0;background:none;padding:0;cursor:pointer;"><img
                        src="<%= request.getContextPath() %>/encounter/graphics/document-print.png"
                        alt='<fmt:message key="encounter.Index.btnPrint"/>'></button></div>
            </td>
            <td valign="top">
                <fieldset>
                    <legend><%
                        if (sortorder.equals("Content")) { %>
                        <fmt:message key="encounter.noteBrowser.msgContent"/><%} else {%>
                        <fmt:message key="encounter.noteBrowser.msgUpdate"/> <%}%>
                        <fmt:message key="encounter.noteBrowser.ObservationTypeDescription"/></legend>
                    <SELECT MULTIPLE SIZE=5 id="doclist" onchange="getDoc();">
                        <%
                            for (int i2 = 0; i2 < docs.size(); i2++) {
                                EDoc cmicurdoc = docs.get(i2);
                        %>
                        <option VALUE="<carlos:encode value='<%= cmicurdoc.getDocId() %>' context="htmlAttribute"/>-<carlos:encode value='<%= cmicurdoc.getContentType() %>' context="htmlAttribute"/>"
                                title="<carlos:encode value='<%= cmicurdoc.getDescription() %>' context="htmlAttribute"/>"><carlos:encode value='<%= sortorder.equals("Content") ? cmicurdoc.getContentDateTimeDisplay("yyyy-MM-dd") : cmicurdoc.getDateTimeStamp() %>' context="html"/>&nbsp;&nbsp; <carlos:encode value='<%= cmicurdoc.getObservationDate() %>' context="html"/>
                            [<carlos:encode value='<%= cmicurdoc.getType() %>' context="html"/>
                            ] <carlos:encode value='<%= cmicurdoc.getDescription().length() < 30 ? cmicurdoc.getDescription() : cmicurdoc.getDescription().substring(0, 30) + "..." %>' context="html"/>
                        </option>
                        <%}%>
                    </SELECT>
                </fieldset>

                <fieldset>
                    <legend><fmt:message key="encounter.noteBrowser.encounterNote"/></legend>
                    <select MULTIPLE SIZE=5 id="encounterlist" onchange="getEncounter();">
                        <%
                            CaseManagementManager caseManagementManager = (CaseManagementManager) SpringUtils.getBean(CaseManagementManager.class);
                            List<CaseManagementNote> notes = caseManagementManager.getNotes(demographicID);

                            ArrayList<NoteDisplay> notesToDisplay = new ArrayList<NoteDisplay>();
                            for (CaseManagementNote noteTemp : notes)
                                notesToDisplay.add(new NoteDisplayLocal(loggedInInfo, noteTemp));
                            Collections.sort(notesToDisplay, NoteDisplay.noteObservationDateComparator);
                            int noteSize = notes.size();
                            int idx = 0;
                            for (idx = 0; idx < noteSize; ++idx) {
                                NoteDisplay curNote = notesToDisplay.get(idx);
                                if (!(curNote.isDocument()) && !(curNote.isEformData()) && !(curNote.isRxAnnotation()) && !(curNote.isCpp())) {
                        %>
                        <option value="<carlos:encode value='<%= String.valueOf(curNote.getNoteId()) %>' context="htmlAttribute"/>"><%=DateUtils.getDate(MyDateFormat.getCalendar(curNote.getObservationDate()).getTime(), "yyyy-MM-dd  HH:mm ", request.getLocale())%> <carlos:encode value='<%= curNote.getProviderName() %>' context="html"/>
                        </option>
                        <%
                            }

                            if (curNote.isExternalNote()) {
                        %>
                        <option value="<carlos:encode value='<%= String.valueOf(curNote.getNoteId()) %>' context="htmlAttribute"/>"><%=DateUtils.getDate(MyDateFormat.getCalendar(curNote.getObservationDate()).getTime(), "yyyy-MM-dd  HH:mm ", request.getLocale())%> <carlos:encode value='<%= curNote.getProviderName() %>' context="html"/>
                        </option>
                        <%
                                }
                            }
                        %>
                    </select>
                </fieldset>
            </td>
        </tr>
    </table>

    <table>
        <tr>
            <td>
                <div id="docdisp"></div>
            </td>
        </tr>
        <tr>
            <td>
                <div id="docextrainfo"></div>
            </td>
        </tr>
    </table>
</form>
</body>
</html>
