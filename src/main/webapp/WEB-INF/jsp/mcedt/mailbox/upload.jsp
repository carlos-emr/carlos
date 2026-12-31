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
<%@ taglib uri="carlos" prefix="carlos" %>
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
<form action="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/mcedt/uploadAndSubmitToMcedt" method="post"
      id="formUpload" onsubmit="listPicked();">
    <input type="hidden" id="fileName" name="fileName" value=""/>
    <input type="hidden" id="resourceType" name="resourceType" value=""/>
    * You may select a maximum of 5 files at a time to upload to MC-EDT
    <table width="100%" border="0" cellspacing="0" cellpadding="5" style="margin:5px 0 15px;" class="whiteBox">
        <tr class="greenBox">
            <td width="7%">Select</td>
            <td>File Name</td>
            <td>Type</td>
            <td>Created on</td>
        </tr>
        <c:forEach var="file" items="${files}">
            <tr>
                <td width="7%"><input type="checkbox" class="fileNames" value="${carlos:forHtmlAttribute(file.name)}"/></td>
                <td>${carlos:forHtml(file.name)}</td>
                <td><select class="fileTypes">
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
