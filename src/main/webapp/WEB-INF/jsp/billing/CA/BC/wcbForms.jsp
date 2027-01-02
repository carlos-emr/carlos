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
    SPDX-License-Identifier: GPL-3.0-or-later

--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="oscar.billing.CA.BC.billingBC.wcb.noForms" var="noWcbFormsMsg"/>
<div>
    <div>
        <label>WCB Forms available to attach.</label>
        <a href="#"
           data-on-click="billing.wcbForms.newForm"
           data-form-url="${pageContext.request.contextPath}/billing/CA/BC/viewformwcb"
           data-demographic-no="${carlos:forHtmlAttribute(page.demographicNo())}"
           data-default-provider="${carlos:forHtmlAttribute(page.userProviderNo())}">New WCB Form</a>
        <br/>
    </div>
    <table class="table table-striped table-sm">
        <tr class="table-primary">
            <td>&nbsp;</td>
            <td>&nbsp;</td>
            <th>Date of Injury</th>
            <th>Created On</th>
            <th>Diagnosis</th>
            <th title="Verify Form Not Needed Errors">Verify FNN</th>
            <th title="Verify Form Needed Errors">Verify FN</th>
        </tr>
        <c:choose>
            <c:when test="${empty page.forms()}">
                <tr>
                    <td colspan="7"><carlos:encode value="${noWcbFormsMsg}"/></td>
                </tr>
            </c:when>
            <c:otherwise>
                <c:forEach var="entry" items="${page.forms()}">
                    <tr>
                        <td>
                            <input type="radio"
                                   name="WCBid"
                                   value="${carlos:forHtmlAttribute(entry.id())}"
                                   <c:if test="${entry.selected()}">checked="checked"</c:if>/>
                        </td>
                        <td>
                            <a href="#"
                               data-on-click="billing.wcbForms.populate"
                               data-icd9="${carlos:forHtmlAttribute(entry.icd9())}"
                               data-fee-item="${carlos:forHtmlAttribute(entry.feeItem())}"
                               data-extra-fee-item="${carlos:forHtmlAttribute(entry.extraFeeItem())}">Populate</a>
                        </td>
                        <td class="text-center">
                            <a href="${pageContext.request.contextPath}/billing/CA/BC/viewformwcb?demographic_no=${carlos:forUriComponent(page.demographicNo())}&amp;formId=${carlos:forUriComponent(entry.id())}&amp;provNo=${carlos:forUriComponent(page.userProviderNo())}&amp;parentAjaxId=forms&amp;billingcode=${carlos:forUriComponent(page.billingCode())}&amp;hideToBill=true"
                               data-on-click="billing.wcbForms.openForm"
                               data-window-name="${carlos:forHtmlAttribute(page.demographicNo())}NEWWCB">
                                <fmt:formatDate pattern="yyyy-MM-dd" value="${entry.dateOfInjury()}"/>
                            </a>
                        </td>
                        <td><fmt:formatDate pattern="yyyy-MM-dd HH:mm" value="${entry.formCreated()}"/></td>
                        <td><carlos:encode value="${entry.diagnosis()}"/>&nbsp;</td>
                        <c:choose>
                            <c:when test="${entry.formNotNeededCount() > 0}">
                                <td data-carlos-tooltip-header="To bill WCB without a form the following is needed"
                                    data-carlos-tooltip-body="${carlos:forHtmlAttribute(entry.formNotNeededTooltip())}">
                                    <carlos:encode value="${entry.formNotNeededCount()}"/>
                                </td>
                            </c:when>
                            <c:otherwise>
                                <td><carlos:encode value="${entry.formNotNeededCount()}"/></td>
                            </c:otherwise>
                        </c:choose>
                        <c:choose>
                            <c:when test="${entry.fullFormCount() > 0}">
                                <td data-carlos-tooltip-header="To bill WCB with a form the following is needed"
                                    data-carlos-tooltip-body="${carlos:forHtmlAttribute(entry.fullFormTooltip())}">
                                    <carlos:encode value="${entry.fullFormCount()}"/>
                                </td>
                            </c:when>
                            <c:otherwise>
                                <td><carlos:encode value="${entry.fullFormCount()}"/></td>
                            </c:otherwise>
                        </c:choose>
                    </tr>
                </c:forEach>
            </c:otherwise>
        </c:choose>
    </table>
</div>
<carlos:script src="/js/carlosPage.js" defer="defer"/>
<carlos:script src="/js/billing/CA/BC/wcbForms.js" defer="defer"/>
