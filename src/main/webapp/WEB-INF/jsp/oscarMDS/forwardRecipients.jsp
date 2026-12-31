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
    The choice of the providers to whom a lab or document is forwarded: a search for the Forward List, and the favourites of
    the user, which are kept as they are shown. SelectProvider.jsp includes this part into its window, and the Forward dialog
    of the Inbox and the document viewers loads it (oscarMDSIndex.js, ForwardSelectedRows). That dialog brings jQuery UI and
    has a Forward button of its own, which reads both lists.

    @since 2026-08-04
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:script src="/js/carlosPage.js" defer="defer"/>
<carlos:script src="/js/demographicProviderAutocomplete.js" defer="defer"/>
<carlos:script src="/js/carlosAutocomplete.js" defer="defer"/>
<carlos:script src="/js/mds/forwardRecipients.js" defer="defer"/>
<input type="hidden" id="forwardList" value="${carlos:forHtmlAttribute(param.forwardList)}"/>
<form name="providerSelectForm" class="mx-1" data-start="mds.recipients" data-context-path="${carlos:forHtmlAttribute(pageContext.request.contextPath)}">
    <p id="forwardInstruction" style="font-weight:bold;">
        <fmt:message key="oscarMDS.forward.msgInstruction1"/>
    </p>

    <div>
		<input id="autocompleteprov" aria-labelledby="forwardInstruction" data-start="focus" class="form-control" type="text" style="width:100%;" placeholder="lastname, firstname">
        <div id="autocomplete_choicesprov" class="autocomplete"></div>
    </div>

	<div id="transferDialog" style="display: flex; justify-content: space-between; margin-top: 20px;">
		<div>
			<label for="fwdProviders">Forward List</label><br>
			<select id="fwdProviders" class="form-select" size="5" style="width:250px;height:100px;overflow:auto;" multiple="multiple" data-on-dblclick="mds.recipients.remove"></select>
        </div>

		<div style="margin: 30px;">
			<input type="button" class="btn btn-secondary btn-sm" value=">>" data-on-click="mds.recipients.copy" data-from="fwdProviders" data-to="favorites"><br><br>
			<input type="button" class="btn btn-secondary btn-sm" value="<<" data-on-click="mds.recipients.copy" data-from="favorites" data-to="fwdProviders">
        </div>

        <div>
			<label for="favorites">Favorites</label><br>
			<select id="favorites" class="form-select" size="5" style="width: 250px; height: 100px; overflow: auto;" multiple="multiple" data-on-dblclick="mds.recipients.remove">
                <c:forEach items="${page.favourites}" var="favourite">
                <option id="${carlos:forHtmlAttribute(favourite.providerNo)}" value="${carlos:forHtmlAttribute(favourite.providerNo)}"><carlos:encode value="${favourite.name}"/>
                </option>
                </c:forEach>
            </select>
        </div>
    </div>
    <div>
        <p><fmt:message key="oscarMDS.forward.msgInstruction2"/></p>
        <c:if test="${page.window}">
        <fmt:message key="oscarMDS.selectProvider.msgOpenerGone" var="msgOpenerGone"/>
        <fmt:message key="oscarMDS.selectProvider.msgChooseProvider" var="msgChooseProvider"/>
        <fmt:message key="oscarMDS.index.msgSelectOneLab" var="msgSelectOneLab"/>
        <button type="button" id="submitButton" class="btn btn-primary btn-sm" data-on-click="mds.recipients.forward"
                data-opener-gone="${carlos:forHtmlAttribute(msgOpenerGone)}" data-choose-provider="${carlos:forHtmlAttribute(msgChooseProvider)}"
                data-select-one-lab="${carlos:forHtmlAttribute(msgSelectOneLab)}"><fmt:message key="oscarMDS.index.btnForward"/></button>
        </c:if>
    </div>
</form>
