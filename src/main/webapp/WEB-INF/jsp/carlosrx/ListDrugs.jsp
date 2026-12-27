<%--
    SPDX-License-Identifier: GPL-3.0-or-later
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

<%@ taglib prefix="source" tagdir="/WEB-INF/tags" %>
<%@page import="io.github.carlos_emr.carlos.commn.model.PartialDate" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.data.UniqueMedicationList" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBeanResolver" %><%@ page import="io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess" %>

<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>


<%@ taglib uri="jakarta.tags.core" prefix="c" %>


<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ page import="io.github.carlos_emr.CarlosProperties" %>
<%@page import="io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager" %>
<%@page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@page import="io.github.carlos_emr.carlos.utility.LoggedInInfo,io.github.carlos_emr.carlos.commn.dao.DrugReasonDao,io.github.carlos_emr.carlos.commn.model.DrugReason" %>
<%@page import="io.github.carlos_emr.carlos.util.*,java.util.*,io.github.carlos_emr.carlos.commn.model.Drug,io.github.carlos_emr.carlos.commn.dao.*" %>
<%@page import="io.github.carlos_emr.carlos.managers.CodingSystemManager" %>

<%@ page import="io.github.carlos_emr.carlos.managers.SecurityInfoManager" %>
<%@ page import="io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBean" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.data.RxPatientData" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.PartialDateDao" %>
<%@ page import="static io.github.carlos_emr.carlos.prescript.util.RxUtil.DateToString" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>
<%
    RxPatientData.Patient patient = null;
    RxSessionBean bean = null;
%>
<%-- Rx state is per patient (#3875): expose this request's bean where the page's EL expects it. --%>
<%-- No bean for the request's patient (none named and none open, a patient whose Rx is not open,
     or a malformed/conflicting demographicNo): redirect and stop here, before any scriptlet below
     dereferences the bean (#3908). --%>
<% { RxSessionBean rxResolvedBean = RxRequestedPatientAccess.resolveAuthorised(request, "_rx", "r"); if (rxResolvedBean != null) { pageContext.setAttribute("RxSessionBean", rxResolvedBean); } else { response.sendRedirect("error.html"); return; } } %>
<c:if test="${empty pageScope.RxSessionBean}">
    <c:redirect url="error.html"/>
</c:if>
<c:if test="${not empty pageScope.RxSessionBean}">
    <%
        // Directly access the RxSessionBean from the session
        bean = RxRequestedPatientAccess.resolveAuthorised(request, "_rx", "r");
        if (bean != null && !bean.isValid()) {
            response.sendRedirect("error.html");
            return; // Ensure no further JSP processing
        }
        patient = RxSessionBeanResolver.resolvePatient(request);
    %>
</c:if>
<c:set var="ctx" value="${pageContext.request.contextPath}"/>

<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_rx" rights="r" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_rx");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>





<%
    LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
    String rxDemoNo = (patient != null && patient.getDemographicNo() > 0)
            ? String.valueOf(patient.getDemographicNo()) : null;
    boolean hasRxWriteAccess = OscarRoleObjectPrivilege.hasPrivilegeWithOptionalOverride(
            loggedInInfo, roleName$, "_rx", null, SecurityInfoManager.WRITE, rxDemoNo);
    boolean hasRxUpdateAccess = OscarRoleObjectPrivilege.hasPrivilegeWithOptionalOverride(
            loggedInInfo, roleName$, "_rx", null, SecurityInfoManager.UPDATE, rxDemoNo);
    if ("true".equals(request.getParameter("history"))) {
        if (!hasRxWriteAccess || patient == null) { response.sendError(403); return; }
        RxPrescriptionData.Prescription[] prescribedDrugs = patient.getPrescribedDrugScripts();
        // History includes linked charts. Reprinting requires a script owned by this chart.
        var historyIds = Arrays.stream(prescribedDrugs).map(RxPrescriptionData.Prescription::getDrugId).toList();
        var localIds = new HashSet<Integer>();
        for (Drug local : SpringUtils.getBean(DrugDao.class).findSelectedForPatient(patient.getDemographicNo(), historyIds)) {
            localIds.add(local.getId());
        }
        String script_no = "";
%>
        <div id="reprintHistory">
            <% if (prescribedDrugs.length == 0) { %><fmt:message key="carlosrx.none"/><% } %>
            <% for (int i = 0; i < prescribedDrugs.length; i++) {
                RxPrescriptionData.Prescription drug = prescribedDrugs[i];
                boolean localScript = localIds.contains(drug.getDrugId());
                if (drug.getScript_no() == null || !script_no.equals(drug.getScript_no())) {
                    if (i > 0) { %></div><% } %>
                    <div class="reprintRxItem">
                        <div class="reprintRxItemHeading">
                            <strong><carlos:encode value='<%= String.valueOf(drug.getRxDate()) %>'/></strong>
                            <button type="button" class="rx-link" <% if (!localScript) { %>disabled<% } %> data-script="<carlos:encode value='<%= drug.getScript_no() %>' context="htmlAttribute"/>" onclick="showPreviousPrints(this.dataset.script);return false;">
                                <fmt:message key="SearchDrug.Print"/> (<carlos:encode value='<%= String.valueOf(drug.getNumPrints()) %>'/>)
                            </button>
                        </div>
                <% } %>
                    <button type="button" class="rx-link" <% if (!localScript) { %>disabled<% } %> data-script="<carlos:encode value='<%= drug.getScript_no() %>' context="htmlAttribute"/>" onclick="reprint2(this.dataset.script);return false;"><carlos:encode value='<%= drug.getRxDisplay() %>'/></button>
                <% script_no = drug.getScript_no() == null ? "" : drug.getScript_no();
                   if (i + 1 == prescribedDrugs.length) { %></div><% }
            } %>
        </div>
<%
        return;
    }
    PartialDateDao partialDateDao = SpringUtils.getBean(PartialDateDao.class);

    boolean showall = false;
    if (request.getParameter("show") != null) {
        if (request.getParameter("show").equals("all")) {
            showall = true;
        }
    }

    CodingSystemManager codingSystemManager = SpringUtils.getBean(CodingSystemManager.class);

    String heading = request.getParameter("heading");

    if (heading != null) {
%>
<h4 style="margin-bottom:1px;margin-top:3px;"><carlos:encode value='<%= heading %>' context="html"/></h4>
<%}%>
<fmt:message key="SearchDrug.msgHideCPPSaveFailed" var="msg_hideCppSaveFailed"/>
<div><source:cdsSourceFields demographicNo="${pageScope.RxSessionBean.demographicNo}" category="MedicationsAndTreatments"/></div>
<div class="drugProfileText" style="">
    <table class="list-drugs sortable" id="Drug_table<carlos:encode value='<%= heading %>' context="htmlAttribute"/>">
        <tr>
            <th scope="col" class="rx-extra"><fmt:message key="carlosrx.entered"/></th>
            <th scope="col"><fmt:message key="SearchDrug.msgRxDate"/></th>
            <th scope="col" data-sort="number"><fmt:message key="carlosrx.daysToExpiry"/></th>
            <th scope="col" class="rx-action"><fmt:message key="carlosrx.shortLongTerm"/></th>
            <th scope="col"><fmt:message key="SearchDrug.msgPrescription"/></th>
            <% if (hasRxWriteAccess) { %>
                <th scope="col" class="rx-action"><fmt:message key="SearchDrug.msgReprescribe"/></th>
                <% if (!CarlosProperties.getInstance().getProperty("rx.delete_drug.hide","false").equals("true")) { %>
                    <th scope="col" class="rx-action"><fmt:message key="SearchDrug.msgDelete"/></th>
                <% } %>
            <% } %>
            <th scope="col" class="rx-action"><fmt:message key="SearchDrug.msgDiscontinue"/></th>
            <th scope="col" class="rx-extra" title="<fmt:message key="SearchDrug.msgReason_help"/>"><fmt:message key="SearchDrug.msgReason"/></th>
            <th scope="col" class="rx-extra"><fmt:message key="SearchDrug.msgPastMed"/></th>
            <th scope="col" class="rx-extra"><fmt:message key="SearchDrug.msgLocationPrescribed"/></th>
            <th scope="col" class="rx-extra rx-action" title="<fmt:message key="SearchDrug.msgHideCPP_help"/>"><fmt:message key="SearchDrug.msgHideCPP"/></th>
            <% if (hasRxUpdateAccess) { %>
                <th scope="col" class="rx-extra rx-action"><span class="visually-hidden"><fmt:message key="carlosrx.moveUp"/> / <fmt:message key="carlosrx.moveDown"/></span></th>
            <% } %>
        </tr>

        <%
            CaseManagementManager caseManagementManager = (CaseManagementManager) SpringUtils.getBean(CaseManagementManager.class);
            // Both queries return the saved position order. Filter before choosing neighbors
            // so the arrows only swap medications visible in this table.
            List<Drug> prescriptDrugs = new ArrayList<>(showall
                    ? caseManagementManager.getPrescriptions(loggedInInfo, patient.getDemographicNo(), true)
                    : caseManagementManager.getCurrentPrescriptions(patient.getDemographicNo()));
            String status = request.getParameter("status");
            String term = request.getParameter("longTermOnly");
            String location = request.getParameter("drugLocation");
            prescriptDrugs.removeIf(drug ->
                    ("active".equals(status) && !UniqueMedicationList.isActive(drug))
                    || ("inactive".equals(status) && UniqueMedicationList.isActive(drug))
                    || ("true".equals(term) && !drug.isLongTerm())
                    || ("acute".equals(term) && drug.isLongTerm())
                    || ("internal".equals(location) && hasOutsideProvider(drug))
                    || ("external".equals(location) && !hasOutsideProvider(drug)));

            DrugReasonDao drugReasonDao = (DrugReasonDao) SpringUtils.getBean(DrugReasonDao.class);

            List<String> reRxDrugList = bean.getReRxDrugIdList();

            long now = System.currentTimeMillis();
            long month = 1000L * 60L * 60L * 24L * 30L;
            for (int x = 0; x < prescriptDrugs.size(); x++) {
                Drug prescriptDrug = prescriptDrugs.get(x);
            // A merged profile also displays rows that only the linked chart can change.
            boolean localRow = Integer.valueOf(patient.getDemographicNo()).equals(prescriptDrug.getDemographicId());
            boolean canWriteRow = localRow && hasRxWriteAccess;
            boolean canUpdateRow = localRow && hasRxUpdateAccess;
                String styleColor = getClassColour(prescriptDrug, now, month);
                String outline = RxPrescriptionData.getFullOutLine(UniqueMedicationList.displayText(prescriptDrug));
                int firstLine = outline.indexOf(';');
                String headline = firstLine < 0 ? outline : outline.substring(0, firstLine);
                String instructions = firstLine < 0 ? "" : outline.substring(firstLine);
                Integer prescriptIdInt = prescriptDrug.getId();
                pageContext.setAttribute("profileDrugId", prescriptIdInt);
                String bn = prescriptDrug.getBrandName();

                // Imported partial dates have a storage anchor but no exact calendar day.
                String precision = partialDateDao.getFormat(PartialDate.DRUGS, prescriptIdInt, PartialDate.DRUGS_STARTDATE);
                boolean partial = PartialDate.YEARONLY.equals(precision) || PartialDate.YEARMONTH.equals(precision);
                boolean startDateUnknown = prescriptDrug.getRxDate() == null || (prescriptDrug.getStartDateUnknown() && !partial);
                // A Note (Rx page ▸ Note) has no name, brand or identifier, so the static script the row's links
                // open would match nothing and show an empty page. Its three cells keep the same element, id and
                // colour (the page's scripts find them by id) but get no href.
                boolean noteRow = Boolean.TRUE.equals(prescriptDrug.isCustomNote());
        %>
        <tr>

            <td class="rx-extra"><a id="createDate_${profileDrugId}"   class="<%= SafeEncode.forHtmlAttribute(styleColor) %>"<% if (localRow && !noteRow) { %> href="<%= request.getContextPath() %>/carlosrx/ViewStaticScript2?demographicNo=<carlos:encode value='<%= String.valueOf(prescriptDrug.getDemographicId()) %>' context="uriComponent"/>&amp;regionalIdentifier=<carlos:encode value='<%= prescriptDrug.getRegionalIdentifier() %>' context="uriComponent"/>&amp;cn=<carlos:encode value='<%= prescriptDrug.getCustomName() %>' context="uriComponent"/>&amp;bn=<carlos:encode value='<%= bn %>' context="uriComponent"/>&amp;atc=<carlos:encode value='<%= prescriptDrug.getAtc() %>' context="uriComponent"/>"<% } %>><%=DateToString(prescriptDrug.getCreateDate())%></a></td>
            <td class="rx-profile-date">
                <% if(startDateUnknown) { %>
                    <span><fmt:message key="WriteScript.msgUnknown"/></span>
                <% } else { %>
                <a class="<%= SafeEncode.forHtmlAttribute(styleColor) %>"<% if (localRow && !noteRow) { %>
                   href="<%= request.getContextPath() %>/carlosrx/ViewStaticScript2?demographicNo=<carlos:encode value='<%= String.valueOf(prescriptDrug.getDemographicId()) %>' context="uriComponent"/>&amp;regionalIdentifier=<carlos:encode value='<%= prescriptDrug.getRegionalIdentifier() %>' context="uriComponent"/>&amp;cn=<carlos:encode value='<%= prescriptDrug.getCustomName() %>' context="uriComponent"/>&amp;bn=<carlos:encode value='<%= bn %>' context="uriComponent"/>"<% } %>><carlos:encode value='<%= partialDateDao.getDatePartial(prescriptDrug.getRxDate(), precision) %>' context="html"/>
                </a>
                <% } %>
            </td>
            <td>
                <% if (startDateUnknown || prescriptDrug.getEndDate() == null) { %>
                    &mdash;
                <% } else { %>
                <%=prescriptDrug.daysToExpire()%>
                <% } %>
            </td>
            <td style="vertical-align: top">
                <div class="drug-maintenance-switch">
                    <% String drugMaintenanceSwitch = "drugMaintenanceSwitch_" + prescriptIdInt + Math.abs(new Random().nextInt(10001)); %>
                    <input id="<%=drugMaintenanceSwitch%>" type="checkbox" name="checkBox_${profileDrugId}"
                           aria-label="<fmt:message key="WriteScript.msgLongTermMedication"/>" class="drug-maintenance-switch-input" data-version="<%=java.util.Objects.toString(prescriptDrug.getRowVersion(), "")%>"
                           <% if (prescriptDrug.getCdsCurrentness() != null) { %>data-imported="true"<% } %>
                           onclick="changeLt(this, '${profileDrugId}');"
                            <% if (!canWriteRow) {%> disabled <%}%>
                            <% if (prescriptDrug.isLongTerm()) {%> checked <%}%> />
                    <label id="drugMaintenanceSwitchLbl_${profileDrugId}" for="<%=drugMaintenanceSwitch%>" class="drug-maintenance-switch-label">
                        <span class="rx-yes"><fmt:message key="WriteScript.msgYes"/></span><span class="rx-no"><fmt:message key="WriteScript.msgNo"/></span>
                    </label>
                </div>
            </td>
            <% String xComment = prescriptDrug.getComment(); %>
            <td class="rx-medication"><a id="prescrip_${profileDrugId}" class="<%= SafeEncode.forHtmlAttribute(styleColor) %>"<% if (localRow && !noteRow) { %> href="<%= request.getContextPath() %>/carlosrx/ViewStaticScript2?demographicNo=<carlos:encode value='<%= String.valueOf(prescriptDrug.getDemographicId()) %>' context="uriComponent"/>&amp;regionalIdentifier=<carlos:encode value='<%= prescriptDrug.getRegionalIdentifier() %>' context="uriComponent"/>&amp;cn=<carlos:encode value='<%= prescriptDrug.getCustomName() %>' context="uriComponent"/>&amp;bn=<carlos:encode value='<%= bn %>' context="uriComponent"/>&amp;atc=<carlos:encode value='<%= prescriptDrug.getAtc() %>' context="uriComponent"/>"<% } %> title="<%= SafeEncode.forHtmlAttribute(xComment) %>"><strong><carlos:encode value='<%= headline %>'/></strong><span><carlos:encode value='<%= instructions %>'/></span></a>
                <% if (!localRow && prescriptDrug.getDemographicId() != null) { %>
                    <a class="rx-external" target="_blank" rel="noopener"
                       href="${pageContext.request.contextPath}/carlosrx/prescribe?demographicNo=<carlos:encode value='<%= String.valueOf(prescriptDrug.getDemographicId()) %>' context="uriComponent"/>"><fmt:message key="carlosrx.reviewOwner"/></a>
                <% } %>
                <% String importedStatus = prescriptDrug.getCdsCurrentness();
                   if (importedStatus != null && !prescriptDrug.isArchived()) { %>
                    <strong class="rx-import-status">
                        <% if ("SUSPENDED".equals(importedStatus)) { %><fmt:message key="WriteScript.msgRxStatus.Suspended"/>
                        <% } else if ("NEW".equals(importedStatus)) { %><fmt:message key="WriteScript.msgRxStatus.New"/>
                        <% } else if ("CURRENT".equals(importedStatus)) { %><fmt:message key="SearchDrug.msgShowCurrent"/>
                        <% } else { %><fmt:message key="WriteScript.msgUnknown"/><% } %>
                    </strong>
                <% } else if (!noteRow && !prescriptDrug.isArchived() && !UniqueMedicationList.isActive(prescriptDrug)) { %>
                    <strong class="rx-import-status"><fmt:message key="SearchDrug.msgInactive"/></strong>
                <% } %>
                <% if (hasOutsideProvider(prescriptDrug)) { %>
                    <span class="rx-external"><fmt:message key="WriteScript.msgPrescribedByOutsideProvider"/> <carlos:encode value='<%= prescriptDrug.getOutsideProviderName() %>'/></span>
                <% } %>
                <% if (xComment != null && !xComment.isBlank()) { %>
                    <span class="rx-comment"><fmt:message key="WriteScript.msgComment"/> <carlos:encode value='<%= xComment %>'/></span>
                <% } %>
            </td>
            <%
                if(hasRxWriteAccess) {
            %>
            <td>
                <% if (canWriteRow) { %>
                    <div style="display: flex; align-items: center;">
                        <% String cbxId = "reRxCheckBox_" + prescriptIdInt; %>
                        <input id="<%=cbxId%>" type=CHECKBOX
                               onclick="updateReRxStatusForPrescribedDrug(this, ${profileDrugId})"
                               <%if(reRxDrugList.contains(prescriptIdInt.toString())){%>checked<%}%>
                               name="checkBox_${profileDrugId}">
                        <label id="reRx_${profileDrugId}" for="<%=cbxId%>">ReRx</label>
                    </div>
                <% } %>
            </td>

            <%if(!CarlosProperties.getInstance().getProperty("rx.delete_drug.hide","false").equals("true")) { %>
            <td>
                <% if (canWriteRow) { %>
                    <button type="button" id="del_${profileDrugId}" name="delete" class="rx-link <%= SafeEncode.forHtmlAttribute(styleColor) %>"
                       onclick="Delete2(this);">Del</button>
                <% } %>
            </td>

            <% }
             }
            %>
            <td>
                <%if(!prescriptDrug.isDiscontinued())
                {
                    if(canWriteRow) {
                %>
                    <button type="button" id="discont_${profileDrugId}" onclick="Discontinue(event,this);" class="rx-link <%= SafeEncode.forHtmlAttribute(styleColor) %>" >Discon</button>
                <% }
                }else{%>
                  <carlos:encode value='<%=prescriptDrug.getArchivedReason()%>'/>
                <%}%>
            </td>
            <td class="rx-extra">
                <% List<DrugReason> drugReasons = drugReasonDao.getReasonsForDrugID(prescriptDrug.getId(),true);
                   String reason = displayDrugReason(codingSystemManager, drugReasons, false);
                   if (canWriteRow) { %>
                    <button type="button" class="rx-link" onclick="popupRxReasonWindow(<%=patient.getDemographicNo()%>,${profileDrugId});return false;"
                       title="<carlos:encode value='<%= displayDrugReason(codingSystemManager, drugReasons, true) %>' context="htmlAttribute"/>"><carlos:encode value='<%=reason%>'/></button>
                <% } else if (!drugReasons.isEmpty()) { %>
                    <carlos:encode value='<%=reason%>'/>
                <% } %>
            </td>
            <td class="rx-extra">
                <% if (prescriptDrug.getPastMed() == null) { %>
                    <fmt:message key="WriteScript.msgUnknown"/>
                <% } else if (prescriptDrug.getPastMed()) { %>
                    <fmt:message key="WriteScript.msgYes"/>
                <% } else { %>
                    <fmt:message key="WriteScript.msgNo"/>
                <% } %>
            </td>
            <td class="rx-extra">
                <% if (prescriptDrug.getOutsideProviderName() != null && !prescriptDrug.getOutsideProviderName().isBlank()) { %>
                    <span class="external"><carlos:encode value='<%=prescriptDrug.getOutsideProviderName()%>'/></span>
                <% } else if (hasOutsideProvider(prescriptDrug)) { %>
                    <span class="external"><fmt:message key="chartspace.chartSpace.medExternal"/></span>
                <% } else { %>
                    local
                <% } %>
            </td>
            <td class="rx-extra">
                <input type="checkbox" id="hidecpp_${profileDrugId}" aria-label="<fmt:message key="SearchDrug.msgHideCPP"/>"
                       <% if (prescriptDrug.getHideFromCpp()) { %> checked <% } %>
                       <% if (!canUpdateRow) { %> disabled <% } %>/>
            </td>
            <% if (hasRxUpdateAccess) { %>
            <td class="rx-extra rx-reorder">
                <% if (canUpdateRow && x + 1 < prescriptDrugs.size() && canSwapPositions(prescriptDrug, prescriptDrugs.get(x + 1))) { %>
                    <button type="button" aria-label="<fmt:message key="carlosrx.moveDown"/>"
                            onclick="moveDrug('down',${profileDrugId},<%=prescriptDrugs.get(x+1).getId()%>,<%=prescriptDrug.getDemographicId()%>)">&darr;</button>
                <% } %>
                <% if (canUpdateRow && x > 0 && canSwapPositions(prescriptDrug, prescriptDrugs.get(x - 1))) { %>
                    <button type="button" aria-label="<fmt:message key="carlosrx.moveUp"/>"
                            onclick="moveDrug('up',${profileDrugId},<%=prescriptDrugs.get(x-1).getId()%>,<%=prescriptDrug.getDemographicId()%>)">&uarr;</button>
                <% } %>
            </td>
            <% } %>
        </tr>
        <script>
            (function() {
                var element = document.getElementById('hidecpp_${profileDrugId}');
                if (element && !element.disabled) {
                    const longTerm = element.closest('tr').querySelector('.drug-maintenance-switch-input');
                    if (RxHideCpp.isPending('${profileDrugId}')) {
                        element.disabled = true;
                        longTerm.disabled = true;
                    }
                    // RxHideCpp (carlosrx/js/rx-hide-cpp.js, loaded by SearchDrug.jsp) restores
                    // the stored state and says so when the save is refused or fails (#5001).
                    element.addEventListener('change', function () {
                        longTerm.disabled = true;
                        var csrfEl = document.querySelector('input[name="CSRF-TOKEN"]');
                        RxHideCpp.save({
                            checkbox: element,
                            url: '${carlos:forJavaScript(ctx)}/carlosrx/hideCpp',
                            prescriptId: '${profileDrugId}',
                            csrfToken: csrfEl ? csrfEl.value : '',
                            failureMessage: '${carlos:forJavaScript(msg_hideCppSaveFailed)}',
                            // The page's own fetch with the token it read above, so the CSRF
                            // bootstrap audit still sees this page as an AJAX sender.
                            fetch: function (url, init) { return fetch(url, init); },
                            alert: function (message) { window.alert(message); },
                            // SearchDrug.jsp's profile loader re-reads the stored flags.
                            reload: () => rxProfileLoader.refresh()
                        });
                    });
                }
            })();
        </script>
        <%}%>
    </table>
    <% if (prescriptDrugs.isEmpty()) { %><p class="rx-empty"><fmt:message key="carlosrx.emptyProfile"/></p><% } %>
</div>


<script type="text/javascript">
    sortables_init();
</script>
<!-- carlosrx-profile-complete -->
<%!
    private static boolean canSwapPositions(Drug current, Drug neighbor) {
        return java.util.Objects.equals(current.getDemographicId(), neighbor.getDemographicId())
                && current.getPosition() != null && neighbor.getPosition() != null
                && !current.getPosition().equals(neighbor.getPosition());
    }


    private static boolean hasOutsideProvider(Drug drug) {
        return org.apache.commons.lang3.StringUtils.isNotBlank(drug.getOutsideProviderName())
                || org.apache.commons.lang3.StringUtils.isNotBlank(drug.getOutsideProviderOhip());
    }

    String getClassColour(Drug drug, long referenceTime, long durationToSoon) {
        StringBuilder sb = new StringBuilder();

        if (UniqueMedicationList.isActive(drug)) {
            if (!drug.isLongTerm() && drug.getEndDate() != null && drug.getEndDate().getTime() - referenceTime <= durationToSoon) {
                sb.append("expireInReference ");
            }
            sb.append("currentDrug ");
        } else if (drug.isArchived()) {
            sb.append("archivedDrug ");
        } else if (drug.isExpired()) {
            sb.append("expiredDrug ");
        }

        if (drug.isLongTerm()) {
            sb.append("longTermMed ");
        }

        if (drug.isDiscontinued()) {
            sb.append("discontinued ");
        }

        if (drug.isDeleted()) {
            sb.append("deleted ");

        }

        if (hasOutsideProvider(drug)) {
            sb.append("external ");
        }
        return sb.toString().strip();
    }

    String displayDrugReason(CodingSystemManager codingSystemManager, List<DrugReason> drugReasons, boolean title) {
        StringBuilder sb = new StringBuilder();
        boolean multiLoop = false;

        for (DrugReason drugReason : drugReasons) {
            if (multiLoop) {
                sb.append(", ");
            }
            String codeDescr = null;
            if (drugReason.getCodingSystem() != null && !drugReason.getCodingSystem().isEmpty()) {
                codeDescr = codingSystemManager.getCodeDescription(drugReason.getCodingSystem(), drugReason.getCode());
            }
            if (codeDescr != null) {
                sb.append(codeDescr);
            } else {
                sb.append(drugReason.getCode());
            }
            multiLoop = true;
        }
        if (sb.toString().equals("")) {
            if (title) {
                return "No diseases are associated with this medication";
            }
            return "+";
        }

        return sb.toString();
    }

%>
