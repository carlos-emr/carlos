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
Liberated by Dennis Warren @ Colcamex 
Created by RJ
Required Parameters to plug-in: 

	disabled : returns true or false.
	quickList : default quick list name by parameter

 --%>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>

<%@ taglib uri="jakarta.tags.core" prefix="c" %>



<%@ taglib uri="carlos" prefix="carlos" %>
<table id="dxCodeQuicklist">
    <tr>
        <td class="heading">
            ${carlos:forHtml(quickList)}
            <div class="card">
                <div class="card-body">
                    <fmt:message key="oscarResearch.oscarDxResearch.quickList"/>
                    <small class="float-end">
                        <button type="button" class="btn btn-link p-0 align-baseline" id="dxQuickListOpen"
                                aria-haspopup="dialog" aria-controls="dxQuickListDialog"
                                data-url="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/oscarResearch/oscarDxResearch/ViewDxResearchCustomization">
                            <fmt:message key="global.btnAdd"/>/<fmt:message key="global.btnEdit"/>
                        </button>
                    </small>
                </div>
            </div>
        </td>
    </tr>
    <tr>
        <td class="quickList">
            <select class="form-select" style="overflow:auto" name="quickList"
                         onchange="javascript:changeList(this,'${carlos:forJavaScriptAttribute(demographicNo)}','${carlos:forJavaScriptAttribute(providerNo)}');">
                <c:forEach var="quickLists" items="${allQuickLists.dxQuickListBeanVector}">
                    <option value="${carlos:forHtmlAttribute(quickLists.quickListName)}" ${ (not empty param.quickList and quickLists.quickListName eq param.quickList) or (empty param.quickList and quickLists.lastUsed eq 'Selected') ? 'selected' : '' } >
                        ${carlos:forHtml(quickLists.quickListName)}
                    </option>
                </c:forEach>
            </select>
            <ul class="list-group">
                <c:forEach var="item" items="${allQuickListItems.dxQuickListItemsVector}">
                    <li class="list-group-item">
  					<span class="float-end">
 						<a href="#" title="${ item.dxSearchCode }"
                                   onclick="javascript:submitform( '${ item.dxSearchCode }', '${ item.type }' )">
                            add
                        </a>
					</span>
                        ${carlos:forHtml(item.type)}:
                        ${carlos:forHtml(item.description)}
                    </li>
                </c:forEach>
            </ul>
        </td>
    </tr>
</table>

<fmt:message key="oscarResearch.oscarDxResearch.dxCustomization.title" var="customizationTitle"/>
<dialog id="dxQuickListDialog" aria-label="${carlos:forHtmlAttribute(customizationTitle)}"
        class="border-0 rounded shadow p-3">
    <iframe class="d-block w-100" title="${carlos:forHtmlAttribute(customizationTitle)}"></iframe>
    <div class="text-end mt-3">
        <button type="button" class="btn btn-secondary" autofocus>
            <fmt:message key="global.btnClose"/>
        </button>
    </div>
</dialog>

<script type="text/javascript">
    (function () {
        const trigger = document.getElementById('dxQuickListOpen');
        const dialog = document.getElementById('dxQuickListDialog');
        const frame = dialog.querySelector('iframe');

        // Key events inside the menu do not bubble to the parent dialog.
        function handleMenuKey(event) {
            if (event.key === 'Escape' && !event.defaultPrevented && dialog.open) {
                event.preventDefault();
                dialog.close();
            }
        }

        frame.addEventListener('load', function () {
            if (frame.contentDocument) {
                frame.contentDocument.addEventListener('keydown', handleMenuKey);
            }
        });
        trigger.addEventListener('click', function () {
            if (typeof dialog.showModal !== 'function') {
                window.open(trigger.dataset.url, '_blank', 'noopener');
                return;
            }
            // Load the permission-checked standalone page only when requested.
            if (!frame.hasAttribute('src')) {
                frame.src = trigger.dataset.url;
            }
            dialog.showModal();
        });
        dialog.querySelector('button').addEventListener('click', function () {
            dialog.close();
        });
        dialog.addEventListener('close', function () {
            trigger.focus();
        });
    })();

    function changeList(quickList, demographicNo, providerNo) {
        location.href = 'setupDxResearch?demographicNo='
            + encodeURIComponent(demographicNo)
            + '&quickList='
            + encodeURIComponent(quickList.value)
            + '&providerNo='
            + encodeURIComponent(providerNo);
    }
</script>
