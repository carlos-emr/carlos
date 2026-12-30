<%--

    Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
    This software is published under the GPL GNU General Public License.
    This program is free software; you can redistribute it and/or
    modify it under the terms of the GNU General Public License
    as published by the Free Software Foundation; either version 3
    of the License, or (at your option) any later version.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
    GNU General Public License for more details.

    You should have received a copy of the GNU General Public License
    along with this program; if not, write to the Free Software
    Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.

    This software was written for the
    Department of Family Medicine
    McMaster University
    Hamilton
    Ontario, Canada


    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

--%>
<%--
    eForm Groups administration: lists the eForm groups and the forms in the selected group, and
    posts the group changes (add group, delete group, add form to group, remove form from group).

    Reached through the ViewEFormPageController gate (route eform/efmmanageformgroups, library write),
    either as a standalone page or as HTML inserted into the Administration panel. In the panel case
    (RequestNegotiation.isAjax) the host page already carries jQuery, so it is loaded only for the
    standalone page.

    Parameters:
      group_view  - group to show (request parameter, or request attribute from a forward); defaults
                    to the first group.
      orderby     - form_subject | form_name | file_name; absent or any other value sorts by date.
      scheduleNav - when canonical (ScheduleNav), keeps the schedule-navigation shell.

    Every group-changing form is a POST with groupListContextFields, so that the redirect back
    (EFormListRedirect.toGroup) preserves the sort order and navigation shell. The
    CSRF token reaches these forms, including when they arrive in inserted HTML, through the
    patched CSRFGuard client (issue #4130).

    @since 2026-08-04
--%>
<%@page import="java.net.URLEncoder" %>
<%@page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@ page import="io.github.carlos_emr.carlos.eform.*, java.util.*" %>
<%@ page import="io.github.carlos_emr.carlos.eform.EFormUtil" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>

<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<fmt:setBundle basename="oscarResources"/>

<%
    if (session.getAttribute("userrole") == null) response.sendRedirect(request.getContextPath() + "/logoutPage");
    LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

    ArrayList groups = EFormUtil.getEFormGroups();
    ArrayList<HashMap<String, ? extends Object>> forms = EFormUtil.listEForms(EFormUtil.NAME, EFormUtil.CURRENT);
    String groupView = request.getParameter("group_view");
    if (groupView == null) {
        groupView = (String) request.getAttribute("group_view");
    }
    if (groupView == null) {
        if (groups.size() > 0) {
            HashMap tmphash = (HashMap) groups.get(0);
            groupView = (String) tmphash.get("groupName");
        } else {
            groupView = "";
        }
    }

    String orderByRequest = request.getParameter("orderby");
    // Anything but the three recognised keys sorts by date: listEForms(..., group, ...) rejects an
    // unknown sort column with IllegalArgumentException, so an empty default would fail the page.
    String orderBy = EFormUtil.DATE;
    if ("form_subject".equals(orderByRequest)) orderBy = EFormUtil.SUBJECT;
    else if ("form_name".equals(orderByRequest)) orderBy = EFormUtil.NAME;
    else if ("file_name".equals(orderByRequest)) orderBy = EFormUtil.FILE_NAME;
    // Carried into every group-changing POST so the redirect back (EFormListRedirect.toGroup)
    // keeps this sort order and the schedule-navigation shell (issue #4130). Only the
    // recognised sort keys are echoed.
    StringBuilder groupListContextFields = new StringBuilder();
    if ("form_subject".equals(orderByRequest) || "form_name".equals(orderByRequest) || "file_name".equals(orderByRequest)) {
        groupListContextFields.append("<input type=\"hidden\" name=\"orderby\" value=\"")
                .append(io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlAttribute(orderByRequest)).append("\">");
    }
    if (io.github.carlos_emr.carlos.utility.ScheduleNav.isActive(request)) {
        groupListContextFields.append("<input type=\"hidden\" name=\"")
                .append(io.github.carlos_emr.carlos.utility.ScheduleNav.PARAM).append("\" value=\"")
                .append(io.github.carlos_emr.carlos.utility.ScheduleNav.ENABLED).append("\">");
    }
    // The group and sort links reload this page into the panel; they carry the flag
    // too, or the next mutator form would render without it.
    String scheduleNavQuery = io.github.carlos_emr.carlos.utility.ScheduleNav.isActive(request)
            ? "&scheduleNav=1" : "";
%>
<!DOCTYPE html>
<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key="admin.admin.frmGroups"/></title>

        <style>
            .contentLink {
                display: block;
                width: 100%;
            }

            #eformSelect {
                width: 400px;
                font-size: 18px;
                padding: 2px;
            }

        </style>

    <link rel="stylesheet" href="<%=request.getContextPath() %>/library/bootstrap/5.3.8/css/bootstrap.min.css">
    <link rel="stylesheet" href="<%=request.getContextPath() %>/css/fontawesome-all.min.css">
<%
    // Loaded into the Administration panel this is an AJAX fragment and the shell
    // already provides jQuery. Rendered standalone -- where every group change now
    // redirects (issue #4130) -- the page and efmFooter.jspf need their own copy.
    // Same split as efmformmanager.jsp.
    if (!io.github.carlos_emr.carlos.utility.RequestNegotiation.isAjax(request)) {
%>
        <script type="text/javascript" src="<%= io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlAttribute(request.getContextPath()) %>/library/jquery/jquery-3.7.1.min.js"></script>
        <script type="text/javascript" src="<%= io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlAttribute(request.getContextPath()) %>/library/jquery/jquery-compat.js"></script>
<% } %>
<%@ include file="eformBootstrapScript.jspf" %>
    </head>

    <body>
    <%@ include file="efmTopNav.jspf" %>

    <h3><fmt:message key="admin.admin.frmGroups"/></h3>
    <div class="row">
        <div class="card card-body bg-body-tertiary col-md-6">

            <!--ADD GROUP-->
            <c:set var="groupNameLimit" value="20"/>
            <form action="<%= request.getContextPath() %>/eform/addGroup" method="post" id="addGroupForm"
                  class="d-flex flex-wrap align-items-center gap-2"><%= groupListContextFields %>
                <div>
                    <div class="input-group">
                        <input type="text" name="groupName" class="check"
                               aria-describedby="groupNameRequired groupNameTooLong" data-max-codepoints="${groupNameLimit}"
                               placeholder="<fmt:message key="eform.groups.addGroup"/>">
                        <input type="submit" name="subm" class="btn btn-primary groupAdd"
                               value="<fmt:message key="eform.groups.addGroup"/>" disabled>
                    </div>
                    <div id="groupNameRequired" role="alert" class="text-danger" style="display:none">
                        <fmt:message key="eform.groups.errors.blankGroupName"/>
                    </div>
                    <div id="groupNameTooLong" role="alert" class="text-danger" style="display:none">
                        <fmt:message key="admin.securityupdate.msgMaximumCharacters">
                            <fmt:param value="${groupNameLimit}"/>
                        </fmt:message>
                    </div>
                </div>
            </form>


            <div class="alert alert-danger textExists" style="display:none;">
                <button type="button" class="btn-close" data-bs-dismiss="alert" aria-label="Close"></button>
                <strong>Error!</strong> the group name you selected already exists.
            </div>

            <!--GROUP LIST-->
            <table class="table table-sm table-striped" id="groupListTbl">
                <thead>
                <tr>
                    <th></th>
                    <th>Group Name</th>
                    <th>eForms</th>
                </tr>
                </thead>

                <tbody>
                <%

                    String groupName = "";

                    for (int i = 0; i < groups.size(); i++) {
                        HashMap curhash = (HashMap) groups.get(i);
                        groupName = curhash.get("groupName").toString();

                        if (groupName.equals(groupView)) {
                %>
                <tr class="table-success">
                            <%}else{%>
                <tr>
                    <%}%>
                    <td>
                        <form method="post" action="<%= request.getContextPath() %>/eforms/delGroup" style="display:inline;"><%= groupListContextFields %>
                            <input type="hidden" name="group_name" value="<carlos:encode value='<%= groupName %>' context="htmlAttribute"/>"/>
                            <%-- data-confirm holds markup that efmFooter.jspf renders with .html(): the browser
                                 decodes the attribute first, so the group name is HTML-encoded and then
                                 attribute-encoded, or .html() would parse a stored name as markup (#4184). --%>
                            <a href="javascript:void(0);"
                               class="btn btn-sm btn-secondary" title="delete this group"
                               data-confirm="<i class='fa-solid fa-triangle-exclamation fa-lg'></i> Are you sure you would like to delete group: <strong><carlos:encode value='<%= io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlContent(groupName) %>' context="htmlAttribute"/></strong>?"
><i
                                    class="fa-solid fa-trash"></i></a>
                        </form></td>
                    <td title="<carlos:encode value='<%= groupName %>' context="htmlAttribute"/>"><a
                            href='<%= request.getContextPath() %>/eform/efmmanageformgroups?orderby=form_name&group_view=<%=URLEncoder.encode(groupName, "UTF-8")%><%= scheduleNavQuery %>'
                            class="contentLink"><carlos:encode value='<%= groupName %>' context="html"/>
                    </a></td>
                    <td><carlos:encode value='<%= (String) curhash.get("count") %>' context="html"/>
                    </td>

                </tr>

                <% } %>
                </tbody>
            </table>
        </div>


        <!--EFORMS IN GROUP-->

        <div class="card card-body bg-body-tertiary col-md-6">
            <h4><fmt:message key="eform.groups.contents"/>: <carlos:encode value='<%= groupView %>' context="html"/>
            </h4>

            <table class="table table-sm table-striped">
                <thead>
                <tr>
                    <th>
                    </th>

                    <th>
                        <a href="<%= request.getContextPath() %>/eform/efmmanageformgroups?orderby=form_name&group_view=<carlos:encode value='<%= groupView %>' context="uriComponent"/><%= scheduleNavQuery %>"
                           class="contentLink">
                            <fmt:message key="eform.uploadhtml.btnFormName"/>
                        </a>
                    </th>

                    <th>
                        <a href="<%= request.getContextPath() %>/eform/efmmanageformgroups?group_view=<carlos:encode value='<%= groupView %>' context="uriComponent"/><%= scheduleNavQuery %>"
                           class="contentLink">
                            <fmt:message key="eform.uploadhtml.btnDate"/>
                        </a>
                    </th>

                </tr>
                </thead>

                <tbody>
                <%
                    if (!groupView.equals("")) {
                        ArrayList<HashMap<String, ? extends Object>> eForms = EFormUtil.listEFormsForLogin(loggedInInfo, orderBy, EFormUtil.CURRENT, groupView);
                        if (eForms.size() > 0) {
                            for (int i = 0; i < eForms.size(); i++) {
                                HashMap<String, ? extends Object> curForm = eForms.get(i);
                %>
                <c:set var="__enc_1"><carlos:encode value='<%= (String) curForm.get("formName") %>' context="html"/></c:set>
                <c:set var="__enc_2"><carlos:encode value='<%= (String) curForm.get("formSubject") %>' context="html"/></c:set>
                <c:set var="__enc_3"><carlos:encode value='<%= (String) curForm.get("formFileName") %>' context="html"/></c:set>
                <tr data-bs-toggle="popover" data-bs-html="true" data-bs-title="<carlos:encode value='${__enc_1}' context="htmlAttribute"/>"
                    data-bs-content="<strong><fmt:message key="eform.uploadhtml.btnSubject"/>:</strong><br> <carlos:encode value='${__enc_2}' context="htmlAttribute"/> <br> <small><fmt:message key="eform.uploadhtml.btnFile"/>: <carlos:encode value='${__enc_3}' context="htmlAttribute"/></small>"
                    data-bs-trigger="hover" data-bs-placement="bottom">

                    <td>
                        <form method="post" action="<%= request.getContextPath() %>/eforms/removeFromGroup" style="display:inline;"><%= groupListContextFields %>
                            <input type="hidden" name="fid" value="<carlos:encode value='<%= (String) curForm.get("fid") %>' context="htmlAttribute"/>"/>
                            <input type="hidden" name="groupName" value="<carlos:encode value='<%= groupView %>' context="htmlAttribute"/>"/>
                            <a href="javascript:void(0);"
                               title="remove from group" class="btn btn-sm btn-secondary"
                               data-confirm="<i class='fa-solid fa-triangle-exclamation fa-lg'></i> Are you sure you would like to remove this eform from this group?"
><i
                                    class="fa-solid fa-trash"></i></a>
                        </form>
                    </td>

                    <td><a href="#"
                           onclick="newWindow('<%= request.getContextPath() %>/eform/efmshowform_data?fid=<carlos:encode value='<%= (String) curForm.get("fid") %>' context="uriComponent"/>', '<%="FormG" + i%>'); return false;"><carlos:encode value='<%= (String) curForm.get("formName") %>' context="html"/>
                    </a></td>

                    <td align='center'><carlos:encode value='<%= (String) curForm.get("formDate") %>' context="html"/>
                    </td>


                </tr>
                <% }
                } else { %>
                <tr align="center">
                    <td colspan="5"><fmt:message key="eform.groups.noFormsInGroup"/></td>
                </tr>
                <% }
                } else {%>
                <tr align="center">
                    <td colspan="5"><fmt:message key="eform.groups.noGroupMsg"/></td>
                </tr>
                <% } %>
                </tbody>
            </table>

            <div class="row">
                <button type="button" name="addEform-btn" id="addEform-btn" title="add eform to this group"
                        class="btn btn-primary modalShow float-end">Add eForm
                </button>
            </div>
        </div>
        <!--modal-->
                <% if (!groupView.equals("")) { %>
        <form action="${pageContext.request.contextPath}/eform/addToGroup" method="post" id="eformToGroupForm"><%= groupListContextFields %>
        <div id="myModal" class="modal fade" tabindex="-1" aria-labelledby="myModalLabel"
             aria-hidden="true">
            <div class="modal-dialog"><div class="modal-content">
            <div class="modal-header">
                <h3 id="myModalLabel"><fmt:message key="eform.groups.addToGroup"/> <carlos:encode value='<%= groupView %>' context="html"/>
                </h3>
                <button type="button" class="btn-close" data-bs-dismiss="modal" aria-label="Close"></button>
            </div>
            <div class="modal-body">

                <div style="text-align:center">

                    <select name="fid" id="eformSelect">
                        <%
                            for (int i = 0; i < forms.size(); i++) {
                                HashMap<String, ? extends Object> curhash = forms.get(i);
                        %>
                        <option
                                value="<carlos:encode value='<%= (String) curhash.get("fid") %>' context="htmlAttribute"/>"><carlos:encode value='<%= (String) curhash.get("formName") %>' context="html"/> | <carlos:encode value='<%= (String) curhash.get("formDate") %>' context="html"/>
                        </option>
                        <% } %>
                    </select>


                    <input type="hidden" name="groupName" value="<carlos:encode value='<%= groupView %>' context="htmlAttribute"/>">

                </div>


            </div>
            <div class="modal-footer">
                <button class="btn btn-secondary" data-bs-dismiss="modal" aria-hidden="true">Cancel</button>

                <input type="submit" name="subm" id="eformToGroup-btn" class="btn btn-primary"
                       value="Add eForm to Group">
            </div>
        </div></div></div>
        </form>
                <% } %>

            <%@ include file="efmFooter.jspf" %>

        <script>
            // newWindow lives on the Administration shell too. Standalone (the
            // redirect after a group POST, #4130) the form links and the eForm
            // Generator link would throw without it, so define it only when absent,
            // with the popup settings efmformmanager.jsp uses.
            if (typeof window.newWindow !== 'function') {
                window.newWindow = function (url, id) {
                    window.open(url, id, 'toolbar=no,location=no,status=yes,menubar=no,scrollbars=yes,resizable=yes,width=900,height=600,left=200,top=0');
                };
            }

            // registerFormSubmit lives on the Administration shell. This page is
            // also reached standalone: delGroup / removeFromGroup now redirect here
            // after a POST (#4130), and the unguarded call threw a ReferenceError.
            if (typeof registerFormSubmit === 'function') {
                registerFormSubmit('addGroupForm', 'dynamic-content');
                registerFormSubmit('eformToGroupForm', 'dynamic-content');
            }


            // Guarded like efmFooter.jspf: if jQuery could not be loaded the page
            // degrades to its plain forms instead of stopping at a ReferenceError.
            if (window.jQuery) {
            $(function () {
                document.querySelectorAll('[data-bs-toggle="popover"]').forEach(function(el) { new bootstrap.Popover(el); });
            });

            $(document).ready(function () {

                $("#eformToGroupForm").submit(function () {
                    bootstrap.Modal.getOrCreateInstance(document.getElementById('myModal')).hide();
                });

                $(".modalShow").click(function () {
                    bootstrap.Modal.getOrCreateInstance(document.getElementById('myModal')).toggle();
                });

                $("#addGroupForm .check").on("input change keyup", validate);

                // The Administration shell answers a failed "Add group" request and fires this; the name
                // may have changed while the request was out, so the button follows it again (#5842).
                $("#addGroupForm").on("carlos:admin-request-failed", function () {
                    $(this).find(".check").each(validate);
                });

            });
            }

            function validate() {
                var v = $(this).val();
                // A supplementary character counts once, as on the server. Do not trim the posted name.
                // Java also recognizes the four information separators. Both checks include next line.
                var blank = /^[\s\u001c-\u001f\u0085]*$/u.test(v);
                var tooLong = Array.from(v).length > Number(this.dataset.maxCodepoints);
                $("#groupNameRequired").toggle(blank && v !== "");
                $("#groupNameTooLong").toggle(!blank && tooLong);
                var inputCheck = blank || tooLong ? "" : checkRow(v);

                if (!blank && !tooLong && inputCheck == "") {
                    $('.groupAdd').removeAttr("disabled");
                    $('.groupAdd').addClass("btn-success");
                    $('.textExists').hide();
                } else if (inputCheck == "exists") {
                    $('.groupAdd').attr("disabled", "disabled");
                    $('.groupAdd').removeClass("btn-success");
                    $('.textExists').show();
                } else {
                    $('.groupAdd').attr("disabled", "disabled");
                    $('.groupAdd').removeClass("btn-success");
                    $('.textExists').hide();
                }
            }

            function checkRow(textInput) {
                var result = "";
                $('#groupListTbl tbody').find('tr').each(function () {

                    if ($('td:eq(1)', $(this)).attr("title") === textInput) {
                        result = "exists";
                        return false;
                    }
                });

                return result
            }
        </script>
    </body>
</html>
