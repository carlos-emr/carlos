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
            <th scope="col"><fmt:message key="carlosrx.daysToExpiry"/></th>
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
            <% if (hasRxWriteAccess) { %>
                <th scope="col" class="rx-extra rx-action"><span class="visually-hidden"><fmt:message key="carlosrx.moveUp"/> / <fmt:message key="carlosrx.moveDown"/></span></th>
            <% } %>
        </tr>

        <%
            List<Drug> prescriptDrugs = null;
            CaseManagementManager caseManagementManager = (CaseManagementManager) SpringUtils.getBean(CaseManagementManager.class);

            if (showall) {
                prescriptDrugs = caseManagementManager.getPrescriptions(loggedInInfo, patient.getDemographicNo(), showall);
            } else {
                prescriptDrugs = caseManagementManager.getCurrentPrescriptions(patient.getDemographicNo());
            }

            DrugReasonDao drugReasonDao = (DrugReasonDao) SpringUtils.getBean(DrugReasonDao.class);

            List<String> reRxDrugList = bean.getReRxDrugIdList();
            Collections.sort(prescriptDrugs, Drug.START_DATE_COMPARATOR);

            long now = System.currentTimeMillis();
            long month = 1000L * 60L * 60L * 24L * 30L;
            int displayed = 0;
            for (int x = 0; x < prescriptDrugs.size(); x++) {
                Drug prescriptDrug = prescriptDrugs.get(x);
                String styleColor = "";

                if (request.getParameter("status") != null) { //TODO: Redo this in a better way
                    String stat = request.getParameter("status");
                    if (stat.equals("active") && !prescriptDrug.isLongTerm() && !prescriptDrug.isCurrent()) {
                        continue;
                    } else if (stat.equals("inactive") && prescriptDrug.isCurrent()) {
                        continue;
                    }
                }
                if (request.getParameter("longTermOnly") != null && request.getParameter("longTermOnly").equals("true")) {
                    if (!prescriptDrug.isLongTerm()) {
                        continue;
                    }
                }

                if (request.getParameter("longTermOnly") != null && request.getParameter("longTermOnly").equals("acute")) {
                    if (prescriptDrug.isLongTerm()) {
                        continue;
                    }
                }
                if (request.getParameter("drugLocation") != null && request.getParameter("drugLocation").equals("external")) {
                    if (!prescriptDrug.isExternal())
                        continue;
                }
                displayed++;
                styleColor = getClassColour(prescriptDrug, now, month);
                String outline = RxPrescriptionData.getFullOutLine(prescriptDrug.getSpecial());
                int firstLine = outline.indexOf(';');
                String headline = firstLine < 0 ? outline : outline.substring(0, firstLine);
                String instructions = firstLine < 0 ? "" : outline.substring(firstLine);
                Integer prescriptIdInt = prescriptDrug.getId();
                String bn = prescriptDrug.getBrandName();

                boolean startDateUnknown = prescriptDrug.getStartDateUnknown();
                // A Note (Rx page ▸ Note) has no name, brand or identifier, so the static script the row's links
                // open would match nothing and show an empty page. Its three cells keep the same element, id and
                // colour (the page's scripts find them by id) but get no href.
                boolean noteRow = Boolean.TRUE.equals(prescriptDrug.isCustomNote());
        %>
        <tr>

            <td class="rx-extra"><a id="createDate_<%=prescriptIdInt%>"   <%=styleColor%><% if (!noteRow) { %> href="<%= request.getContextPath() %>/carlosrx/ViewStaticScript2?demographicNo=<carlos:encode value='<%= String.valueOf(prescriptDrug.getDemographicId()) %>' context="uriComponent"/>&amp;regionalIdentifier=<carlos:encode value='<%= prescriptDrug.getRegionalIdentifier() %>' context="uriComponent"/>&amp;cn=<carlos:encode value='<%= prescriptDrug.getCustomName() %>' context="uriComponent"/>&amp;bn=<carlos:encode value='<%= bn %>' context="uriComponent"/>&amp;atc=<carlos:encode value='<%= prescriptDrug.getAtc() %>' context="uriComponent"/>"<% } %>><%=DateToString(prescriptDrug.getCreateDate())%></a></td>
            <td>
                <% if(startDateUnknown) { %>
                    <span id="rxDate_<%=prescriptIdInt%>"><fmt:message key="WriteScript.msgUnknown"/></span>
                <% } else {
                    String startDate = UtilDateUtilities.DateToString(prescriptDrug.getRxDate());
                    startDate = partialDateDao.getDatePartial(startDate, PartialDate.DRUGS, prescriptDrug.getId(), PartialDate.DRUGS_STARTDATE);
                %>
                <a id="rxDate_<%=prescriptIdInt%>"   <%=styleColor%><% if (!noteRow) { %>
                   href="<%= request.getContextPath() %>/carlosrx/ViewStaticScript2?demographicNo=<carlos:encode value='<%= String.valueOf(prescriptDrug.getDemographicId()) %>' context="uriComponent"/>&amp;regionalIdentifier=<carlos:encode value='<%= prescriptDrug.getRegionalIdentifier() %>' context="uriComponent"/>&amp;cn=<carlos:encode value='<%= prescriptDrug.getCustomName() %>' context="uriComponent"/>&amp;bn=<carlos:encode value='<%= bn %>' context="uriComponent"/>"<% } %>><%=startDate%>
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
            <td valign="top">
                <div class="drug-maintenance-switch">
                    <% String drugMaintenanceSwitch = "drugMaintenanceSwitch_" + prescriptIdInt + Math.abs(new Random().nextInt(10001)); %>
                    <input id="<%=drugMaintenanceSwitch%>" type="checkbox" name="checkBox_<%=prescriptIdInt%>"
                           aria-label="<fmt:message key="WriteScript.msgLongTermMedication"/>" class="drug-maintenance-switch-input" data-version="<%=java.util.Objects.toString(prescriptDrug.getRowVersion(), "")%>"
                           onclick="changeLt(this, '<%=prescriptIdInt%>');"
                            <% if (!hasRxWriteAccess) {%> disabled <%}%>
                            <% if (prescriptDrug.isLongTerm()) {%> checked <%}%> />
                    <label id="drugMaintenanceSwitchLbl_<%=prescriptIdInt%>" for="<%=drugMaintenanceSwitch%>" class="drug-maintenance-switch-label">
                        <span class="rx-yes"><fmt:message key="WriteScript.msgYes"/></span><span class="rx-no"><fmt:message key="WriteScript.msgNo"/></span>
                    </label>
                </div>
            </td>
            <%
            //display comment as tooltip if not null - simply using the TITLE attr
            String xComment=prescriptDrug.getComment();
            String tComment="";
            if(xComment!=null ){
                tComment="TITLE='" + SafeEncode.forHtmlAttribute(xComment) + " '";
            }

            %>
            <td class="rx-medication"><a id="prescrip_<%=prescriptIdInt%>" <%=styleColor%><% if (!noteRow) { %> href="<%= request.getContextPath() %>/carlosrx/ViewStaticScript2?demographicNo=<carlos:encode value='<%= String.valueOf(prescriptDrug.getDemographicId()) %>' context="uriComponent"/>&amp;regionalIdentifier=<carlos:encode value='<%= prescriptDrug.getRegionalIdentifier() %>' context="uriComponent"/>&amp;cn=<carlos:encode value='<%= prescriptDrug.getCustomName() %>' context="uriComponent"/>&amp;bn=<carlos:encode value='<%= bn %>' context="uriComponent"/>&amp;atc=<carlos:encode value='<%= prescriptDrug.getAtc() %>' context="uriComponent"/>"<% } %>   <%=tComment%>   ><strong><carlos:encode value='<%= headline %>'/></strong><span><carlos:encode value='<%= instructions %>'/></span></a>
                <% if (prescriptDrug.getOutsideProviderName() != null && !prescriptDrug.getOutsideProviderName().isBlank()) { %>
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

                <div style="display: flex; align-items: center;">
                    <% String cbxId = "reRxCheckBox_" + prescriptIdInt; %>
                    <input id="<%=cbxId%>" type=CHECKBOX
                           onclick="updateReRxStatusForPrescribedDrug(this, <%=prescriptIdInt%>)"
                           <%if(reRxDrugList.contains(prescriptIdInt.toString())){%>checked<%}%>
                           name="checkBox_<%=prescriptIdInt%>">
                    <label id="reRx_<%=prescriptIdInt%>" for="<%=cbxId%>">ReRx</label>
                </div>
            </td>

            <%if(!CarlosProperties.getInstance().getProperty("rx.delete_drug.hide","false").equals("true")) { %>
            <td>

                <a id="del_<%=prescriptIdInt%>" name="delete" <%=styleColor%> href="javascript:void(0);"
                   onclick="Delete2(this);">Del</a>
            </td>

            <% }
             }
            %>
            <td>
                <%if(!prescriptDrug.isDiscontinued())
                {
                    if(hasRxWriteAccess) {
                %>
                    <a id="discont_<%=prescriptIdInt%>" href="javascript:void(0);" onclick="Discontinue(event,this);" <%=styleColor%> >Discon</a>
                <% }
                }else{%>
                  <carlos:encode value='<%=prescriptDrug.getArchivedReason()%>'/>
                <%}%>
            </td>
            <td class="rx-extra">
                <% List<DrugReason> drugReasons = drugReasonDao.getReasonsForDrugID(prescriptDrug.getId(),true);
                   String reason = displayDrugReason(codingSystemManager, drugReasons, false);
                   if (hasRxWriteAccess) { %>
                    <a href="#" onclick="popupRxReasonWindow(<%=patient.getDemographicNo()%>,<%=prescriptIdInt%>);return false;"
                       title="<carlos:encode value='<%= displayDrugReason(codingSystemManager, drugReasons, true) %>' context="htmlAttribute"/>"><carlos:encode value='<%=reason%>'/></a>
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
                <% } else { %>
                    local
                <% } %>
            </td>
            <td class="rx-extra">
                <input type="checkbox" id="hidecpp_<%=prescriptIdInt%>" aria-label="<fmt:message key="SearchDrug.msgHideCPP"/>"
                       <% if (prescriptDrug.getHideFromCpp()) { %> checked <% } %>
                       <% if (!hasRxWriteAccess) { %> disabled <% } %>/>
            </td>
            <% if (hasRxWriteAccess) { %>
            <td class="rx-extra rx-reorder">
                <% if (x + 1 < prescriptDrugs.size()) { %>
                    <button type="button" aria-label="<fmt:message key="carlosrx.moveDown"/>"
                            onclick="moveDrugDown(<%=prescriptIdInt%>,<%=prescriptDrugs.get(x+1).getId()%>,<%=prescriptDrug.getDemographicId()%>)">&darr;</button>
                <% } %>
                <% if (x > 0) { %>
                    <button type="button" aria-label="<fmt:message key="carlosrx.moveUp"/>"
                            onclick="moveDrugUp(<%=prescriptIdInt%>,<%=prescriptDrugs.get(x-1).getId()%>,<%=prescriptDrug.getDemographicId()%>)">&uarr;</button>
                <% } %>
            </td>
            <% } %>
        </tr>
        <script>
            (function() {
                var element = document.getElementById('hidecpp_<%=prescriptIdInt%>');
                if (element) {
                    // RxHideCpp (share/javascript/rx-hide-cpp.js, loaded by SearchDrug3.jsp) restores
                    // the stored state and says so when the save is refused or fails (#5001).
                    element.addEventListener('change', function () {
                        var csrfEl = document.querySelector('input[name="CSRF-TOKEN"]');
                        RxHideCpp.save({
                            checkbox: element,
                            url: '${carlos:forJavaScript(ctx)}/carlosrx/hideCpp',
                            prescriptId: '<%=prescriptIdInt%>',
                            csrfToken: csrfEl ? csrfEl.value : '',
                            failureMessage: '${carlos:forJavaScript(msg_hideCppSaveFailed)}',
                            // The page's own fetch with the token it read above, so the CSRF
                            // bootstrap audit still sees this page as an AJAX sender.
                            fetch: function (url, init) { return fetch(url, init); },
                            alert: function (message) { window.alert(message); },
                            // SearchDrug3.jsp's profile loader re-reads the stored flags.
                            reload: typeof refreshDrugProfile === 'function' ? refreshDrugProfile : null
                        });
                    });
                }
            })();
        </script>
        <%}%>
    </table>
    <% if (displayed == 0) { %><p class="rx-empty"><fmt:message key="carlosrx.emptyProfile"/></p><% } %>
</div>


<script type="text/javascript">
    sortables_init();
</script>
<%!

    String getClassColour(Drug drug, long referenceTime, long durationToSoon) {
        StringBuilder sb = new StringBuilder("class=\"");

        if (!drug.isLongTerm() && (drug.isCurrent() && drug.getEndDate() != null && (drug.getEndDate().getTime() - referenceTime <= durationToSoon))) {
            sb.append("expireInReference ");
        }

        if ((drug.isCurrent() && !drug.isArchived()) || drug.isLongTerm()) {
            sb.append("currentDrug ");
        }

        if (drug.isArchived()) {
            sb.append("archivedDrug ");
        }

        if (!drug.isLongTerm() && !drug.isCurrent()) {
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

        if (drug.getOutsideProviderName() != null && !drug.getOutsideProviderName().equals("")) {
            sb.append("external ");
        }
        String retval = sb.toString();

        if (retval.equals("class=\"")) {
            return "";
        }

        return retval.substring(0, retval.length()) + "\"";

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
