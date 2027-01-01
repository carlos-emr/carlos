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
    Provider usage report with patient demographics and activity counts for an inclusive date range.
    Parameters: providerNo, startDate, endDate. Access is restricted to administration.
    The Billing figure counts Ontario invoices and reads "n/a" on any other billing region.
    DAO-specific date boundaries include the entire selected end date; percentages use two decimals.
    @since 2026-10-02
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="admin.UsageReport.tip.billing" var="tipBilling"/>
<fmt:message key="admin.UsageReport.tip.billingNotAvailable" var="tipBillingNotAvailable"/>
<fmt:message key="admin.UsageReport.tip.encounterNote" var="tipEncounterNote"/>
<fmt:message key="admin.UsageReport.tip.problemList" var="tipProblemList"/>
<fmt:message key="admin.UsageReport.tip.storedDocuments" var="tipStoredDocuments"/>
<fmt:message key="admin.UsageReport.tip.useOfRemindersAlerts" var="tipRemindersAlerts"/>
<fmt:message key="admin.UsageReport.tip.labs" var="tipLabs"/>

<carlos:stylesheet href="/library/flatpickr/flatpickr.min.css"/>
<carlos:script src="/library/flatpickr/flatpickr.min.js" defer="defer"/>
<carlos:script src="/js/carlosPage.js" defer="defer"/>
<carlos:script src="/js/admin/usageReport.js" defer="defer"/>

<div data-start="admin.usageReport">
    <div class="pb-2 mt-4 mb-3 border-bottom">
        <h4><fmt:message key="admin.UsageReport.title"/></h4>
    </div>

    <form class="card card-body bg-body-tertiary" action="${pageContext.request.contextPath}/admin/ViewUsageReport"
          id="usageForm">
        <fieldset>
            <h4>
                <fmt:message key="admin.UsageReport.heading"/> <br> <small><fmt:message key="admin.UsageReport.instructions"/></small>
            </h4>
            <div class="mb-3">
                <label class="form-label" for="providerNo"><fmt:message key="admin.UsageReport.provider"/></label>
                <div>
                    <select id="providerNo" name="providerNo">
                        <c:forEach var="provider" items="${page.providers}">
                            <option value="${carlos:forHtmlAttribute(provider.providerNo)}"<c:if test="${provider.selected}"> selected="selected"</c:if>><carlos:encode value="${provider.formattedName}"/></option>
                        </c:forEach>
                    </select>
                </div>
            </div>
            <div class="mb-3">
                <label class="form-label" for="startDate"><fmt:message key="admin.UsageReport.startDate"/></label>
                <div>
                    <input type="text" id="startDate" name="startDate"
                           value="${carlos:forHtmlAttribute(page.startDate)}"/>
                </div>
            </div>
            <div class="mb-3">
                <label class="form-label" for="endDate"><fmt:message key="admin.UsageReport.endDate"/></label>
                <div>
                    <input type="text" id="endDate" name="endDate"
                           value="${carlos:forHtmlAttribute(page.endDate)}"/>
                </div>
            </div>
            <div class="mb-3">
                <hr>
                <div>
                    <button type="submit" class="btn btn-primary"><fmt:message key="admin.UsageReport.runReport"/></button>
                </div>
            </div>
        </fieldset>
    </form>

    <c:if test="${page.reportAvailable}">
        <fieldset>
            <legend><fmt:message key="admin.UsageReport.practiceProfile"/></legend>

            <dl class="row">
                <dt><fmt:message key="admin.UsageReport.practiceSize"/></dt>
                <dd>
                    <span class="badge text-bg-secondary"><carlos:encode value="${page.practiceSize}"/></span>
                </dd>
            </dl>

            <h5><fmt:message key="admin.UsageReport.ageGenderDistribution"/></h5>
            <table class="table table-bordered table-striped table-sm table-hover">
                <thead>
                <tr>
                    <th><fmt:message key="admin.UsageReport.ageGroupYears"/></th>
                    <th><fmt:message key="admin.UsageReport.percentage"/></th>
                    <th><fmt:message key="admin.UsageReport.male"/></th>
                    <th><fmt:message key="admin.UsageReport.female"/></th>
                </tr>
                </thead>
                <tbody>
                <c:forEach var="band" items="${page.ageBands}">
                    <tr>
                        <td><carlos:encode value="${band.label}"/></td>
                        <td><carlos:encode value="${band.totalPercent}"/>%</td>
                        <td><carlos:encode value="${band.malePercent}"/>%</td>
                        <td><carlos:encode value="${band.femalePercent}"/>%</td>
                    </tr>
                </c:forEach>
                </tbody>
            </table>

            <h5><fmt:message key="admin.UsageReport.scheduledAppts"/></h5>

            <table class="table table-bordered table-striped table-sm table-hover tooltips">
                <thead>
                <tr>
                    <th><fmt:message key="admin.UsageReport.scheduledAppts"/></th>
                    <th><a data-bs-toggle="tooltip"
                           data-bs-title="${carlos:forHtmlAttribute(tipBilling)}"><fmt:message key="admin.UsageReport.billing"/></a>
                    </th>
                    <th><a data-bs-toggle="tooltip"
                           data-bs-title="${carlos:forHtmlAttribute(tipEncounterNote)}"><fmt:message key="admin.UsageReport.encounterNote"/></a></th>
                    <th><a data-bs-toggle="tooltip"
                           data-bs-title="${carlos:forHtmlAttribute(tipProblemList)}"><fmt:message key="admin.UsageReport.problemList"/></a></th>
                    <th><a data-bs-toggle="tooltip"
                           data-bs-title="${carlos:forHtmlAttribute(tipStoredDocuments)}"><fmt:message key="admin.UsageReport.storedDocuments"/></a></th>
                    <th><fmt:message key="admin.UsageReport.rxNewRenewals"/></th>
                    <th><a data-bs-toggle="tooltip"
                           data-bs-title="${carlos:forHtmlAttribute(tipRemindersAlerts)}"><fmt:message key="admin.UsageReport.useOfRemindersAlerts"/></a></th>
                    <th><a data-bs-toggle="tooltip"
                           data-bs-title="${carlos:forHtmlAttribute(tipLabs)}"><fmt:message key="admin.UsageReport.labs"/></a>
                    </th>
                </tr>
                </thead>
                <tbody>
                <tr>
                    <td><carlos:encode value="${page.scheduledAppointments}"/></td>
                    <c:choose>
                        <c:when test="${page.billingCount != null}">
                            <td><carlos:encode value="${page.billingCount}"/></td>
                        </c:when>
                        <c:otherwise>
                            <td title="${carlos:forHtmlAttribute(tipBillingNotAvailable)}"><fmt:message key="admin.UsageReport.billingNotAvailable"/></td>
                        </c:otherwise>
                    </c:choose>
                    <td><carlos:encode value="${page.encounterNoteCount}"/></td>
                    <td><carlos:encode value="${page.problemListCount}"/></td>
                    <td><carlos:encode value="${page.storedDocumentsCount}"/></td>
                    <td><carlos:encode value="${page.rxNewRenewalsCount}"/></td>
                    <td><carlos:encode value="${page.remindersAlertsCount}"/></td>
                    <td><carlos:encode value="${page.labsCount}"/></td>
                </tr>
                </tbody>
            </table>
        </fieldset>
    </c:if>
</div>
