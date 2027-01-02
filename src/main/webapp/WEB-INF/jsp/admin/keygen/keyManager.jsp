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
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<carlos:scriptPolicy/>
<%@include file="/WEB-INF/jsp/layouts/html_top.jspf" %>

<h2 class="oscarBlueHeader">
    Key Manager
</h2>

<br/>

<input type="button" value="Create New Key" data-on-click="admin.openCreateKey"
       data-url="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/admin/ViewKeygenCreateKey"/>

<br/>
<hr/>
<br/>
<div class="oscarBlueForeground">Example eData / Lab Upload url</div>
<%-- Shown on the origin the browser used: Tomcat's own view of the scheme, host and port is the front
     door's, which behind a port-forward is not the address anyone outside uses. --%>
<div id="labUploadUrl" data-start="admin.labUploadUrl" style="border:solid grey 1px;word-wrap:break-word;font-size:12px; width:95%"><carlos:encode value='${pageContext.request.contextPath}/lab/newLabUpload'/></div>
<div style="font-size:12px">
    (This is the address your browser is using. If the uploading system reaches this server by another name or port, use that instead.)
</div>
<br/>
<hr/>
<br/>
<div class="oscarBlueForeground">CARLOS Public Key (Base64 encoded)</div>
<div style="border:solid grey 1px;word-wrap:break-word;font-size:12px; width:95%">${carlos:forHtmlContent(page.carlosPublicKey)}</div>
<br/>
<hr/>
<br/>

<div class="oscarBlueForeground">Current Public Keys</div>
<table id="keyManagerTable"
       data-start="admin.keyManager"
       data-get-url="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/admin/keygen/getPublicKey"
       data-update-url="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/admin/ViewKeygenUpdateMatchingProfessionalSpecialist"
       style="border-collapse:collapse; width:95%; table-layout:fixed;word-wrap:break-word;font-size:12px">
    <tr style="border:solid grey 1px">
        <td class="oscarBlueHeader" style="width:13em">Service Name</td>
        <td>
            <select id="selectKeyList" data-on-change="admin.selectKeyService">
                <c:forEach items="${page.programs}" var="program">
                <option value="${carlos:forHtmlAttribute(program.name)}">${carlos:forHtmlContent(program.name)} (${carlos:forHtmlContent(program.type)})</option>
                </c:forEach>
            </select>
        </td>
    </tr>
    <tr style="border:solid grey 1px">
        <td class="oscarBlueHeader">Private Service Key (Base64 encoded)</td>
        <td id="privateKey"></td>
    </tr>
    <tr style="border:solid grey 1px">
        <td class="oscarBlueHeader">Matching Professional Specialist (optional)</td>
        <td>
            <select id="selectProfessionalSpecialistList">
                <option value="">-- none --</option>
                <c:forEach items="${page.specialists}" var="specialist">
                <option value="${carlos:forHtmlAttribute(specialist.number)}">${carlos:forHtmlContent(specialist.name)} (${carlos:forHtmlContent(specialist.number)})</option>
                </c:forEach>
            </select>
            <input type="button" value="Update Matching Professional Specialist"
                   data-on-click="admin.updateMatchingSpecialist"/>
        </td>
    </tr>
</table>

<carlos:script src="/js/carlosPage.js" defer="defer"/>
<carlos:script src="/js/admin/keyManager.js" defer="defer"/>

<%@include file="/WEB-INF/jsp/layouts/html_bottom.jspf" %>
