<%--

    Copyright (c) 2014-2015. KAI Innovations Inc. All Rights Reserved.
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
<%@ page import="java.util.Date" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<script type="text/javascript">
    function listPicked() {
        var names = [];
        var types = [];
        $('input.fileNames:checked').each(function () {
            names.push(this.value);
            types.push($(this).closest('tr').find('select.fileTypes').val());
        });
        $('#fileName').val(names.join(','));
        $('#resourceType').val(types.join(','));
        ShowSpin(true);
    }
</script>
<jsp:include page="/WEB-INF/jsp/mcedt/messages.jsp"/>
<%-- Enter on a box would press Submit, which sends the ticked files to the Ministry. --%>
<form action="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/mcedt/uploadAndSubmitToMcedt" method="post"
      id="formUpload" onsubmit="listPicked();"
      onkeydown="if (event.key === 'Enter' && event.target.tagName === 'INPUT' && !['submit', 'button', 'image', 'reset', 'file'].includes(event.target.type)) event.preventDefault();">
    <input type="hidden" id="fileName" name="fileName" value=""/>
    <input type="hidden" id="resourceType" name="resourceType" value=""/>
    * You may select a maximum of 5 files at a time to upload to MC-EDT
    <table width="100%" border="0" cellspacing="0" cellpadding="5" style="margin:5px 0 15px;" class="whiteBox">
        <tr class="greenBox">
            <th scope="col" width="7%">Select</th>
            <th scope="col">File Name</th>
            <th scope="col">Type</th>
            <th scope="col">Created on</th>
        </tr>
        <c:forEach var="file" items="${files}">
            <tr>
                <fmt:message key="mcedt.mailbox.selectFile" var="selectFile"><fmt:param value="${file.name}"/></fmt:message>
                <fmt:message key="mcedt.mailbox.typeOfFile" var="typeOfFile"><fmt:param value="${file.name}"/></fmt:message>
                <td width="7%"><input type="checkbox" class="fileNames" aria-label="${carlos:forHtmlAttribute(selectFile)}" value="${carlos:forHtmlAttribute(file.name)}"/></td>
                <td>${carlos:forHtml(file.name)}</td>
                <td><select class="fileTypes" aria-label="${carlos:forHtmlAttribute(typeOfFile)}">
                    <option value="CL">Claims</option>
                    <option value="OB" ${file.name.startsWith('OBEC') ? 'selected' : ''}>OBEC</option>
                    <option value="SDC">Stale Dated Claim</option>
                </select></td>
                <td>${carlos:forHtml(Date(file.lastModified()))}</td>
            </tr>
        </c:forEach>
    </table>
    <button type="button" id="unselect" class="noBorder blackBox flatLink font12 rightMargin5 needsFile" disabled>
        Un-Select All
    </button>
    <button type="submit" id="submitUpload" class="noBorder blackBox flatLink font12 rightMargin5 needsFile" disabled>
        Submit
    </button>
    <button type="submit" id="deleteUpload" class="noBorder blackBox flatLink font12 rightMargin5 needsFile" disabled
            formaction="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/mcedt/uploadDelete"
            onclick="return confirm('Please confirm that you would like to delete the selected files');">
        Delete Selected
    </button>
    <button type="button" class="noBorder blackBox flatLink font12"
            onclick="window.location.href = '${carlos:forJavaScriptAttribute(pageContext.request.contextPath)}/mcedt/openAddUploadMailbox';">
        Add
    </button>
</form>
