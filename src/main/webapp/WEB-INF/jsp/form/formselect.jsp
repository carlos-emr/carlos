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



<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %> 
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<%@ taglib uri="jakarta.tags.functions" prefix="fn" %>



<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key="admin.admin.btnSelectForm"/></title>
    </head>

    <body>
    <h3><fmt:message key="admin.admin.btnSelectForm"/></h3>

    <div class="card card-body bg-body-tertiary">

        <form action="${pageContext.request.contextPath}/form/ShowForms" method="post" id="selectForm" name="selectForm">
            <input type="hidden" id="savedAddSelection" name="savedAddSelection" value="${carlos:forHtmlAttribute(param.savedAddSelection)}" />
            <input type="hidden" id="savedDeleteSelection" name="savedDeleteSelection" value="${carlos:forHtmlAttribute(param.savedDeleteSelection)}" />
            
            <table id="scrollNumber1" name="encounterTable">
                <tr>
                    <td class="MainTableLeftColumn"></td>
                    <td class="MainTableRightColumn">
                        <table border=0 cellspacing=4 width=400>
                            <tr>
                                <td>
                                    <table>
                                        <tr>
                                            <th align="left"><fmt:message key="encounter.form.msgAllAvailableForms"/></th>
                                            <th></th>
                                            <th align="left"><fmt:message key="encounter.form.msgSelectedForms"/></th>
                                        </tr>
                                        <td><select multiple="true" name="selectedAddTypes"
                                                         size="10" style="width:150">
                                            <c:forEach var="f" items="${formHiddenVector}">
                                                <c:set var="searchIn" value=",${param.savedAddSelection}," />
                                                <c:set var="searchFor" value=",${f.formName}," />
                                                <option value="${carlos:forHtmlAttribute(f.formName)}"
                                                        <c:if test="${not empty param.savedAddSelection and (param.savedAddSelection eq f.formName or fn:contains(searchIn, searchFor))}">selected</c:if>>
                                                        ${carlos:forHtmlContent(f.formName)}
                                                </option>
                                            </c:forEach>
                                        </select></td>
                                        <td>
                                            <table>
                                                <tr>
                                                    <%-- min-width, not width: these labels are localized, so a fixed box
                                                         clips the text (English "<< Delete" overflowed 80px by 18px) and
                                                         a longer translation would clip further. min-width keeps the
                                                         buttons aligned at their original size and lets them grow. --%>
                                                    <td><input type="submit" id="add" class="btn function"
                                                               formaction="${pageContext.request.contextPath}/form/ShowForms"
                                                               style="min-width:80px"
                                                               value="<fmt:message key="encounter.oscarMeasurements.MeasurementsAction.addBtn"/> >>"
                                                    /></td>
                                                </tr>
                                                <tr>
                                                    <td>
                                                        <input type="submit" class="btn function"
                                                               formaction="${pageContext.request.contextPath}/form/HideForms"
                                                               id="delete" style="min-width:80px"
                                                               value="<< <fmt:message key="encounter.oscarMeasurements.MeasurementsAction.deleteBtn"/>"/>
                                                    </td>
                                                </tr>
                                            </table>
                                        </td>
                                        <td><select multiple="true"
                                                         name="selectedDeleteTypes" size="10" style="width:150">
                                            <c:forEach var="f" items="${formShownVector}">
                                                <c:set var="searchIn" value=",${param.savedDeleteSelection}," />
                                                <c:set var="searchFor" value=",${f.formName}," />
                                                <option value="${carlos:forHtmlAttribute(f.formName)}"
                                                        <c:if test="${not empty param.savedDeleteSelection and (param.savedDeleteSelection eq f.formName or fn:contains(searchIn, searchFor))}">selected</c:if>>
                                                        ${carlos:forHtmlContent(f.formName)}
                                                </option>
                                            </c:forEach>
                                        </select></td>
                            </tr>
                            <tr>

                            </tr>
                            <tr>
                                <td></td>
                                <td></td>
                            </tr>
                        </table>
                    </td>
                    <td>
                        <%-- min-width for the same reason as the Add/Delete buttons above:
                             "Move Down" overflowed its 100px box by 7px. --%>
                        <input type="submit" class="btn function" value="Move Up" style="min-width:100px"
                               formaction="${pageContext.request.contextPath}/form/MoveFormsUp"
                               id="up"/> <br>
                        <input type="submit" class="btn function" value="Move Down" style="min-width:100px"
                               formaction="${pageContext.request.contextPath}/form/MoveFormsDown"
                               id="down"/></td>
                </tr>
            </table>
            </td>
            </tr>
            </table>

        </form>
    </div>

    <script>
        (function () {
            const form = document.getElementById('selectForm');
            const chosen = function (list) {
                return Array.from(form.elements[list].selectedOptions, option => option.value).join(',');
            };

            // Administration puts the answer into its own page. Opened by itself, the panel is an ordinary page.
            if (typeof registerFormSubmit === 'function') {
                registerFormSubmit('selectForm', 'dynamic-content');
            }
            form.querySelectorAll('.function').forEach(function (button) {
                button.addEventListener('click', function () {
                    // The next panel selects the same forms again.
                    form.elements.savedAddSelection.value = chosen('selectedAddTypes');
                    form.elements.savedDeleteSelection.value = chosen('selectedDeleteTypes');
                    form.action = button.formAction;
                });
            });
        }());
    </script>
    </body>
</html>
