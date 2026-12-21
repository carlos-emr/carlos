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

<%@page import="io.github.carlos_emr.carlos.commn.model.TicklerTextSuggest, io.github.carlos_emr.carlos.commn.dao.TicklerTextSuggestDao" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>

<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>


<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_tickler" rights="w" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_tickler");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
    if (session.getAttribute("user") == null)
        response.sendRedirect(request.getContextPath() + "/logoutPage");
%>
<%!
    TicklerTextSuggestDao ticklerTextSuggestDao = SpringUtils.getBean(TicklerTextSuggestDao.class);
%>
<!DOCTYPE html>
<html>
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="global.tickler"/> - <fmt:message key="tickler.ticklerTextSuggest.textSuggestTitle"/></title>
    <meta http-equiv="Content-Type" content="text/html; charset=UTF-8">

    <script type="application/javascript">
        function setEmpty(selectbox) {
            var emptyTxt = "<fmt:message key="encounter.oscarConsultationRequest.AttachDocPopup.empty"/>";
            var emptyVal = "";
            var op = document.createElement("option");
            try {
                selectbox.add(op);
            } catch (e) {
                selectbox.add(op, null);
            }
            selectbox.options[0].text = emptyTxt;
            selectbox.options[0].value = emptyVal;
        }

        function swap(srcName, dstName) {
            var src = document.getElementsByName(srcName)[0];
            var dst = document.getElementsByName(dstName)[0];
            var opt;

            //if nothing or dummy is being transfered do nothing
            if (src.selectedIndex == -1 || src.options[0].value == "")
                return;

            //if dst has dummy clobber it with new options
            if (dst.options[0].value == "")
                dst.remove(0);

            for (var idx = src.options.length - 1; idx >= 0; --idx) {

                if (src.options[idx].selected) {
                    opt = document.createElement("option");
                    try {  //ie method of adding option
                        dst.add(opt);
                        dst.options[dst.options.length - 1].text = src.options[idx].text;
                        dst.options[dst.options.length - 1].value = src.options[idx].value;
                        dst.options[dst.options.length - 1].className = src.options[idx].className;
                        src.remove(idx);
                    } catch (e) { //firefox method of adding option
                        dst.add(src.options[idx], null);
                        dst.options[dst.options.length - 1].selected = false;
                    }

                }

            } //end for

            if (src.options.length == 0)
                setEmpty(src);

        }

        function addToList(listName, srcId) {
            var dst = document.getElementsByName(listName)[0];
            var src = document.getElementById(srcId);
            if (src.value.trim() === "") {
                src.focus();
                return;
            }
            var optionClass = dst.options.length ? dst.options[dst.options.length - 1].className : "";
            //if dst has dummy clobber it with new options
            if (dst.options[0].value == "")
                dst.remove(0);
            var opt = document.createElement("option");
            try {  //ie method of adding option
                dst.add(opt);
                dst.options[dst.options.length - 1].text = src.value;
                dst.options[dst.options.length - 1].value = "text:" + src.value;
                dst.options[dst.options.length - 1].className = optionClass;
            } catch (e) { //firefox method of adding option
                opt.text = src.value;
                opt.value = "text:" + src.value;
                opt.className = optionClass;
                dst.add(opt, null);
                dst.options[dst.options.length - 1].selected = false;
            }
            src.value = "";
        }

        function doSelect(listName) {
            var lst = document.getElementsByName(listName)[0];
            for (var idx = lst.options.length - 1; idx >= 0; --idx) {
                lst.options[idx].selected = true;
            }
        }
    </script>
    <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
    <style>
        .text-selection {
            width: 300px;
        }
    </style>
</head>
<body>
<div class="container">
    <h3><fmt:message key="global.tickler"/> <fmt:message key="tickler.ticklerTextSuggest.textSuggestTitle"/></h3>
    <form action="${pageContext.request.contextPath}/tickler/EditTicklerTextSuggest" method="post"
          onsubmit="doSelect('activeText'); doSelect('inactiveText');">
        <input type="hidden" name="method" value="updateTextSuggest">
        <input type="hidden" name="suggestionValueFormat" value="prefixed">
        <table style="display: flex;justify-content: space-evenly;align-items: stretch;">

            <tr>
                <th><fmt:message key="tickler.ticklerTextSuggest.activeText"/></th>
                <th></th>
                <th><fmt:message key="tickler.ticklerTextSuggest.inactiveText"/></th>
            </tr>
            <tr>
                <td style="vertical-align: top">
                    <select class="form-select text-selection" name="activeText" multiple="true"
                                 size="10">
                        <% java.util.List<TicklerTextSuggest> activeTexts = ticklerTextSuggestDao.getActiveTicklerTextSuggests();
                            if (activeTexts.isEmpty()) {
                        %>
                        <option value=""></option>
                        <% } else {

                            for (TicklerTextSuggest tTextSuggestActive : activeTexts) {
                        %>
                        <option
                                value="<%=tTextSuggestActive.getId().toString()%>"><carlos:encode value='<%= tTextSuggestActive.getSuggestedText() %>' context="html"/>
                        </option>
                        <% }
                        }
                        %>
                    </select>
                </td>
                <td>
                    <input type="button" class="btn btn-outline-secondary" name="movetoInactive" value=">>"
                           onclick="swap('activeText','inactiveText')"/>
                    <br/>
                    <input type="button" class="btn btn-outline-secondary" name="movetoActive" value="<<"
                           onclick="swap('inactiveText','activeText')"/>
                </td>
                <td style="vertical-align: top">
                    <select class="form-select text-selection" name="inactiveText" multiple="true"
                                 size="10">
                        <%
                            java.util.List<TicklerTextSuggest> inactiveTexts = ticklerTextSuggestDao.getInactiveTicklerTextSuggests();
                            if (inactiveTexts.isEmpty()) {
                        %>
                        <option value=""></option>
                        <%
                        } else {
                            for (TicklerTextSuggest tTextSuggestInactive : inactiveTexts) {
                        %>
                        <option
                                value="<%=tTextSuggestInactive.getId().toString()%>"><carlos:encode value='<%= tTextSuggestInactive.getSuggestedText() %>' context="html"/>
                        </option>
                        <% }
                        }
                        %>
                    </select>
                </td>
            </tr>
            <tr>
                <td colspan="3">
                    <label for="newTextSuggest"><fmt:message key="tickler.ticklerTextSuggest.enterText"/>:</label>
                    <div class="input-group">
                        <input id="newTextSuggest" class="form-control" name="newTextSuggest" type="text"
                               onkeydown="if (event.key === 'Enter' &amp;&amp; !event.isComposing) { event.preventDefault(); this.form.elements.addNewTextSuggest.click(); }"
                               maxlength="100"/>
                        <div class="input-group">
                            <input type="button" class="btn btn-secondary" name="addNewTextSuggest"
                                   value="<fmt:message key="tickler.ticklerTextSuggest.addText"/>"
                                   onclick="addToList('activeText','newTextSuggest')"/>
                        </div>
                    </div>
                </td>
            </tr>
            <tr>
                <td colspan="3">
                    <div class="mb-3 float-end">
                        <input type="submit" class="btn btn-primary" name="saveTextChanges"
                               value="<fmt:message key="tickler.ticklerTextSuggest.save"/>"/>
                        <input type="button" class="btn btn-secondary" name="cancelTextChanges"
                               value="<fmt:message key="global.btnBack"/>"
                               onclick="window.close()"/>
                    </div>
                </td>
            </tr>
        </table>
    </form>
</div>
</body>
</html>
