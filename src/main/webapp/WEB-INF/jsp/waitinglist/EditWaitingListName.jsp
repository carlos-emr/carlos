<%--

    Copyright (c) 2007 Peter Hutten-Czapski based on OSCAR general requirements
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
    Purpose:
        Waiting-list name editor: create, rename and delete the waiting lists of the
        logged-in provider's schedule group.

    Features:
        Three forms, one for each change: waitinglist/WaitingListNameRename, WaitingListNameCreate
        and WaitingListNameRemove. All need _demographic write; showing this page needs read.
        Shows what became of the last change above the forms. What was typed for a change that
        was not possible stays in its field.
        Opened from the waiting-list manager's "Create List" link (Report > Waiting List).

    Parameters:
        Request attribute page (WaitingListNamesViewModel).

    @since 2026-04-15 at this WEB-INF path (#1674); the page predates CARLOS
        (its header is dated 2007).
--%>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="global.btnSave" var="btnSaveLabel"/>
<fmt:message key="global.btnDelete" var="btnDeleteLabel"/>
<fmt:message key="global.btnClose" var="btnCloseLabel"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>

        <title><fmt:message key='oscarwaitinglist.editWaitingListName.title'/></title>

    </head>
    <body>

        <h3>&nbsp;&nbsp;<fmt:message key='oscarwaitinglist.displayPatientWaitingList.waitinglist'/></h3>
        <c:if test="${not empty page.message}">
        <div class="alert" role="alert"><carlos:encode value="${page.message}"/></div>
        </c:if>
        <div class="container-fluid  col-md-12" id="editWrapper">
            <div class="row">
                <form class="col-md-6" action="${pageContext.request.contextPath}/waitinglist/WaitingListNameRename" method="post">
                    <fieldset>
                        <legend><fmt:message key='marc-hi.affinityDomains.manageExisting'/></legend>
                        <label class="form-label" for="selectedWL"><fmt:message key='oscarwaitinglist.editWaitingListName.rename'/></label>
                        <div>
                            <select name="waitingListId" id="selectedWL">
                                <option value=""><fmt:message key='demographic.demographicaddrecordhtm.cbselectwaitinglist'/></option>
                                <c:forEach var="list" items="${page.lists}">
                                <option value="${carlos:forHtmlAttribute(list.id)}"<c:if test="${list.id == page.selectedId}"> selected="selected"</c:if>><carlos:encode value="${list.name}"/>
                                </option>
                                </c:forEach>
                            </select>
                            <fmt:message key="oscarwaitinglist.editWaitingListName.newName" var="newNameLabel"/>
                            <input type="text" class="form-control d-inline-block w-auto" name="name" id="wlChangedName" aria-label="${carlos:forHtmlAttribute(newNameLabel)}" maxlength="${carlos:forHtmlAttribute(page.nameLimit)}" value="${carlos:forHtmlAttribute(page.otherName)}">
                            <input type="submit" class="btn btn-secondary" value="${carlos:forHtmlAttribute(btnSaveLabel)}">
                        </div>
                    </fieldset>
                </form>
                <form class="col-md-6" action="${pageContext.request.contextPath}/waitinglist/WaitingListNameCreate" method="post">
                    <fieldset>
                        <legend><fmt:message key='oscarMDS.search.formReportStatusNew'/></legend>
                        <label class="form-label" for="wlNewName"><fmt:message key='oscarwaitinglist.editWaitingListName.newName'/></label>
                        <div>
                            <input type="text" class="form-control d-inline-block w-auto" name="name" id="wlNewName" maxlength="${carlos:forHtmlAttribute(page.nameLimit)}" value="${carlos:forHtmlAttribute(page.newName)}">
                            <input type="submit" class="btn btn-secondary" value="${carlos:forHtmlAttribute(btnSaveLabel)}">
                        </div>
                    </fieldset>
                </form>
                <form class="col-md-6" action="${pageContext.request.contextPath}/waitinglist/WaitingListNameRemove" method="post">
                    <fieldset>
                        <legend><fmt:message key='global.btnDelete'/></legend>
                        <label class="form-label" for="selectedWL2"><fmt:message key='global.btnDeleteList'/></label>
                        <div>
                            <select name="waitingListId" id="selectedWL2">
                                <option value=""><fmt:message key='demographic.demographicaddrecordhtm.cbselectwaitinglist'/></option>
                                <c:forEach var="list" items="${page.lists}">
                                <option value="${carlos:forHtmlAttribute(list.id)}"><carlos:encode value="${list.name}"/>
                                </option>
                                </c:forEach>
                            </select>
                            <input type="submit" class="btn btn-warning" value="${carlos:forHtmlAttribute(btnDeleteLabel)}">
                        </div>
                    </fieldset>
                </form>
            </div> <!-- class="row" -->
        </div>
        <!-- end editWrapper -->
        <div>
            <input type="button" class="btn btn-link" value="${carlos:forHtmlAttribute(btnCloseLabel)}"
                   data-on-click="close-window">
        </div>

    </body>
</html>
