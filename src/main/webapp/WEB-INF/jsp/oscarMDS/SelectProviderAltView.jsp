<%--

    Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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

    This software was written for the
    Department of Family Medicine
    McMaster University
    Hamilton
    Ontario, Canada


    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

--%>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>


<%@ taglib uri="jakarta.tags.core" prefix="c" %>

<%@ taglib uri="carlos" prefix="carlos" %>
<%@ page import="io.github.carlos_emr.carlos.mds.data.ProviderData, java.util.ArrayList" %>
<link rel="stylesheet" type="text/css" href="encounterStyles.css">
<link rel="stylesheet" type="text/css" media="all" href="<%= request.getContextPath() %>/share/css/extractedFromPages.css"/>
<c:set var="ctx" value="${pageContext.request.contextPath}"/>
<html>
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
    <script type="text/javascript" src="<%= request.getContextPath() %>/share/javascript/carlos-ajax.js"></script>
    <script type="text/javascript" src="${carlos:forHtmlAttribute(ctx)}/share/javascript/screen.js"></script>
    <script type="text/javascript" src="${carlos:forHtmlAttribute(ctx)}/share/javascript/rx.js"></script>
    <script type="text/javascript" src="${carlos:forHtmlAttribute(ctx)}/share/javascript/Oscar.js"></script>
    <fmt:message key="oscarMDS.selectProvider.msgChooseProvider" var="msgChooseProvider"/>
    <fmt:message key="oscarMDS.selectProvider.msgOpenerGone" var="msgOpenerGone"/>
    <fmt:message key="oscarMDS.selectProvider.forwardFailed" var="msgFailed"/>
    <title><fmt:message key="oscarMDS.selectProvider.title"/></title>
</head>
<%String docId = request.getParameter("doc_no");%>
<script language='JavaScript'>

    function forwardSelectedLab(form) {
        const providerIds = Array.from(form.selectedProviders.selectedOptions, option => option.value);
        if (!providerIds.length) {
            alert('<carlos:encode value='${msgChooseProvider}' context="javaScriptBlock"/>');
            return false;
        }
        const labId = '<carlos:encode value='<%= docId %>' context="javaScriptBlock"/>';
        const source = window.opener && !window.opener.closed && window.opener.document.forms['reassignForm_' + labId];
        if (!source) {
            alert('<carlos:encode value='${msgOpenerGone}' context="javaScriptBlock"/>');
            return false;
        }
        const expected = labId + ":HL7";
        const data = new URLSearchParams(new FormData(source));
        data.set("flaggedLabs", JSON.stringify({files: [expected]}));
        data.set("selectedProviders", JSON.stringify({providers: providerIds}));
        data.set("ajax", "yes");
        const submit = form.querySelector('[type=submit]');
        if (submit.disabled) return false;
        submit.disabled = true;
        const failed = () => {
            submit.disabled = false;
            alert('<carlos:encode value='${msgFailed}' context="javaScriptBlock"/>');
        };
        CarlosAjax.request('<%=request.getContextPath()%>/oscarMDS/Forward', {
            method: 'post', postBody: data.toString(), onFailure: failed,
            onSuccess: function (transport) {
                let receipt;
                try { receipt = JSON.parse(transport.responseText); } catch (error) { failed(); return; }
                if (!receipt || receipt.success !== true || !Array.isArray(receipt.files)
                        || !receipt.files.includes(expected)) {
                    failed();
                    return;
                }
                window.close();
            }
        });
        return false;
    }
</script>

<body>
<form name="providerSelectForm" method="post" onsubmit="return forwardSelectedLab(this)">
    <center>
        <p><font size="-1"><fmt:message key="oscarMDS.selectProvider.msgSelectProvider"/>:</font></p>
        <select name="selectedProviders" size="10" multiple>
            <% ArrayList providers = ProviderData.getProviderList();
                for (int i = 0; i < providers.size(); i++) { %>
            <option value="<%= (String) ((ArrayList) providers.get(i)).get(0) %>"
                    <%= (((String) ((ArrayList) providers.get(i)).get(0)).equals(request.getParameter("providerNo")) ? " selected" : "") %>><%= (String) ((ArrayList) providers.get(i)).get(1) %>
                <%= (String) ((ArrayList) providers.get(i)).get(2) %>
            </option>
            <% } %>
        </select>
        <p><input type="submit" class="button"
                  value="<fmt:message key="oscarMDS.selectProvider.btnOk"/>"
                  > <input type="button" class="button"
                                              value="<fmt:message key="oscarMDS.selectProvider.btnCancel"/>"
                                              onclick="window.close()"></p>
    </center>
</form>
</body>
</html>
