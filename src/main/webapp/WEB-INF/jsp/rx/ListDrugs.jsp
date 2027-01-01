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

<%@ taglib prefix="source" tagdir="/WEB-INF/tags" %>
<%@page import="io.github.carlos_emr.carlos.commn.model.PartialDate" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBeanResolver" %><%@ page import="io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess" %>

<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>


<%@ taglib uri="jakarta.tags.core" prefix="c" %>


<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ page import="io.github.carlos_emr.CarlosProperties" %>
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
<%@ page import="io.github.carlos_emr.carlos.prescript.data.UniqueMedicationList" %>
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



<style>
    /* The saved neighbors in the move handlers only apply in position order. */
    .list-drugs:has(.sortarrow[sortdir]) .rx-reorder img { display: none; }

    /* Container for the drug-maintenance-switch */
    .drug-maintenance-switch {
        top: -2px;
        position: relative;
        width: 34px;
        height: 16px;
    }

    /* Hide the default checkbox */
    .drug-maintenance-switch-input {
        display: none;
    }

    /* Style the switch track */
    .drug-maintenance-switch-label {
        position: absolute;
        top: 0;
        left: 0;
        width: 100%;
        height: 100%;
        background-color: #dfdfdf;
        cursor: pointer;
        transition: background-color 0.3s;
        border-radius: 5%;
    }

    /* Style the toggle knob, default label to blank if unchecked */
    .drug-maintenance-switch-label::after {
        text-align: center;
        content: '';
        font-size: xx-small;
        font-stretch: extra-expanded;
        display: flex;
        justify-content: center;
        align-items: center;
        position: absolute;
        top: 2px;
        left: 2px;
        width: 12px;
        height: 12px;
        background-color: #FFFFFFAF;
        border-radius: 50%;
        transition: transform 0.3s, content 0.3s, width 0.3s, height 0.3s, border-radius 0.3s;
        box-shadow: 0 1px 6px rgba(0, 0, 0, 0.4);
    }

    /* Change Label to LT (long term) when checked */
    .drug-maintenance-switch-input:checked + .drug-maintenance-switch-label::after {
        content: 'LT'; /* Change label when checked */
        transform: translateX(14px);
        border-radius: 5%;
        width: 16px;
        height: 12px;
        color: white;
        background-color: #1e7e34AF;
    }

    /* Disabled State Styling */
    .drug-maintenance-switch-input:disabled + .drug-maintenance-switch-label {
        background-color: #e0e0e0;
        cursor: not-allowed;
    }

    /* Disabled State: Handle appearance */
    .drug-maintenance-switch-input:disabled:checked + .drug-maintenance-switch-label::after {
        background-color: #1e7e349F;
        transform: translateX(14px);
        content: 'LT';
        width: 16px;
        height: 12px;
        border-radius: 5%;
    }

    .list-drugs td:nth-child(5) {
        word-break: break-word;
        white-space: normal;
    }


</style>

<%
    LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
    String rxDemoNo = (patient != null && patient.getDemographicNo() > 0)
            ? String.valueOf(patient.getDemographicNo()) : null;
    boolean hasRxWriteAccess = OscarRoleObjectPrivilege.hasPrivilegeWithOptionalOverride(
            loggedInInfo, roleName$, "_rx", null, SecurityInfoManager.WRITE, rxDemoNo);
    boolean hasRxUpdateAccess = OscarRoleObjectPrivilege.hasPrivilegeWithOptionalOverride(
            loggedInInfo, roleName$, "_rx", null, SecurityInfoManager.UPDATE, rxDemoNo);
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

        	<th ><b>Entered Date</b></th>
            <th ><b><fmt:message key="SearchDrug.msgRxDate"/></b></th>
            <th ><b>Days to Exp</b></th>
            <th ><b>LT Med</b></th>
            <th ><b><fmt:message key="SearchDrug.msgPrescription"/></b></th>
			<%if(hasRxWriteAccess) {%>
            <th ><b><fmt:message key="SearchDrug.msgReprescribe"/></b></th>
            <%if (hasRxUpdateAccess && !CarlosProperties.getInstance().getProperty("rx.delete_drug.hide","false").equals("true")) {%>
            	<th ><b><fmt:message key="SearchDrug.msgDelete"/></b></th>
            <% 	}	 
			}            
            %>
            <th ><b><fmt:message key="SearchDrug.msgDiscontinue"/></b></th>		
			<th  title="<fmt:message key="SearchDrug.msgReason_help"/>"><b><fmt:message key="SearchDrug.msgReason"/></b></th>    
            <th ><b><fmt:message key="SearchDrug.msgPastMed"/></b></th>
            <%if(hasRxWriteAccess) {%>
            	<th>&nbsp;</th>
            <% } %>
            <th ><fmt:message key="SearchDrug.msgLocationPrescribed"/></th>
            <th title="<fmt:message key="SearchDrug.msgHideCPP_help"/>"><fmt:message key="SearchDrug.msgHideCPP"/></th>
             <th ></th>

        </tr>

        <%
            List<Drug> prescriptDrugs = RxPatientData.getMedicationProfile(
                    loggedInInfo, patient.getDemographicNo(), showall, request.getParameter("status"),
                    request.getParameter("longTermOnly"), request.getParameter("drugLocation"));
            DrugReasonDao drugReasonDao = (DrugReasonDao) SpringUtils.getBean(DrugReasonDao.class);

            List<String> reRxDrugList = bean.getReRxDrugIdList();

            long now = System.currentTimeMillis();
            long month = 1000L * 60L * 60L * 24L * 30L;
            for (int x = 0; x < prescriptDrugs.size(); x++) {
                Drug prescriptDrug = prescriptDrugs.get(x);
                boolean active = UniqueMedicationList.isActive(prescriptDrug);
                boolean localRow = Integer.valueOf(patient.getDemographicNo()).equals(prescriptDrug.getDemographicId());
                boolean canWriteRow = localRow && hasRxWriteAccess;
                boolean canUpdateRow = localRow && hasRxUpdateAccess;
                boolean canRetireRow = canWriteRow && canUpdateRow && !prescriptDrug.isArchived();
                String precision = partialDateDao.getFormat(PartialDate.DRUGS, prescriptDrug.getId(), PartialDate.DRUGS_STARTDATE);
                boolean partial = UniqueMedicationList.partialDate(precision);
                boolean showExpiry = UniqueMedicationList.recordedEnd(prescriptDrug, partial) != null
                        && !prescriptDrug.isArchived() && !UniqueMedicationList.uncertainDuration(prescriptDrug);
                String styleColor = getClassColour(prescriptDrug, active, showExpiry, now, month);
                Integer prescriptIdInt = prescriptDrug.getId();
                String bn = prescriptDrug.getBrandName();

                boolean startDateUnknown = UniqueMedicationList.recordedStart(prescriptDrug, partial) == null;
                // A Note (Rx page ▸ Note) has no name, brand or identifier, so the static script the row's links
                // open would match nothing and show an empty page. Its three cells keep the same element, id and
                // colour (the page's scripts find them by id) but get no href.
                boolean noteRow = Boolean.TRUE.equals(prescriptDrug.isCustomNote());
                String importedStatus = prescriptDrug.getCdsCurrentness();
                pageContext.setAttribute("rxMedicationStatus", UniqueMedicationList.statusKey(prescriptDrug, partial, noteRow));
        %>
        <tr>

        <td><a id="createDate_<%=prescriptIdInt%>"   <%=styleColor%><% if (localRow && !noteRow) { %> href="<%= request.getContextPath() %>/rx/ViewStaticScript2?demographicNo=<carlos:encode value='<%= String.valueOf(prescriptDrug.getDemographicId()) %>' context="uriComponent"/>&amp;regionalIdentifier=<carlos:encode value='<%= prescriptDrug.getRegionalIdentifier() %>' context="uriComponent"/>&amp;cn=<carlos:encode value='<%= prescriptDrug.getCustomName() %>' context="uriComponent"/>&amp;bn=<carlos:encode value='<%= bn %>' context="uriComponent"/>&amp;atc=<carlos:encode value='<%= prescriptDrug.getAtc() %>' context="uriComponent"/>"<% } %>><%=DateToString(prescriptDrug.getCreateDate())%></a></td>
            <td>
                <% if (startDateUnknown) { %>
                    <span><fmt:message key="WriteScript.msgUnknown"/></span>
                <% } else {
                    String startDate = UtilDateUtilities.DateToString(prescriptDrug.getRxDate());
                    startDate = partialDateDao.getDatePartial(startDate, precision);
                %>
                <a id="rxDate_<%=prescriptIdInt%>"   <%=styleColor%><% if (localRow && !noteRow) { %>
                   href="<%= request.getContextPath() %>/rx/ViewStaticScript2?demographicNo=<carlos:encode value='<%= String.valueOf(prescriptDrug.getDemographicId()) %>' context="uriComponent"/>&amp;regionalIdentifier=<carlos:encode value='<%= prescriptDrug.getRegionalIdentifier() %>' context="uriComponent"/>&amp;cn=<carlos:encode value='<%= prescriptDrug.getCustomName() %>' context="uriComponent"/>&amp;bn=<carlos:encode value='<%= bn %>' context="uriComponent"/>"<% } %>><%=startDate%>
                </a>
                <% } %>
            </td>
            <td>
                <% if (showExpiry) { %>
                <%=prescriptDrug.daysToExpire()%>
                <% } %>
            </td>
            <td valign="top">
                <div class="drug-maintenance-switch" style="display: flex; align-items: baseline;">
                    <% String drugMaintenanceSwitch = "drugMaintenanceSwitch_" + prescriptIdInt + Math.abs(new Random().nextInt(10001)); %>
                    <input id="<%=drugMaintenanceSwitch%>" type="checkbox" name="checkBox_<%=prescriptIdInt%>"
                           class="drug-maintenance-switch-input" data-version="<%=java.util.Objects.toString(prescriptDrug.getRowVersion(), "")%>"
                           onclick="changeLt(this, '<%=prescriptIdInt%>');"
                            <% if (!canWriteRow || prescriptDrug.isArchived()) {%> disabled <%}%>
                            <% if (prescriptDrug.isLongTerm()) {%> checked <%}%> />
                    <label id="drugMaintenanceSwitchLbl_<%=prescriptIdInt%>" for="<%=drugMaintenanceSwitch%>" class="drug-maintenance-switch-label">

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
            <td ><a id="prescrip_<%=prescriptIdInt%>" <%=styleColor%><% if (localRow && !noteRow) { %> href="<%= request.getContextPath() %>/rx/ViewStaticScript2?demographicNo=<carlos:encode value='<%= String.valueOf(prescriptDrug.getDemographicId()) %>' context="uriComponent"/>&amp;regionalIdentifier=<carlos:encode value='<%= prescriptDrug.getRegionalIdentifier() %>' context="uriComponent"/>&amp;cn=<carlos:encode value='<%= prescriptDrug.getCustomName() %>' context="uriComponent"/>&amp;bn=<carlos:encode value='<%= bn %>' context="uriComponent"/>&amp;atc=<carlos:encode value='<%= prescriptDrug.getAtc() %>' context="uriComponent"/>"<% } %>   <%=tComment%>   ><carlos:encode value='<%= RxPrescriptionData.getFullOutLine(UniqueMedicationList.displayText(prescriptDrug)).replace(";", " ") %>'/></a>
                <% if (!localRow && prescriptDrug.getDemographicId() != null) { %>
                    <a target="_blank" rel="noopener"
                       href="${pageContext.request.contextPath}/rx/choosePatient?demographicNo=<carlos:encode value='<%= String.valueOf(prescriptDrug.getDemographicId()) %>' context="uriComponent"/>"><fmt:message key="carlosrx.reviewOwner"/></a>
                <% } %>
                <%@ include file="/WEB-INF/jspf/rx-medication-status.jspf" %>
            </td>
			<%            			
	           	if(hasRxWriteAccess) {            		
           	%>
            <td>

                <% if (canWriteRow) { %>
                <div style="display: flex; align-items: center;">
                    <% String cbxId = "reRxCheckBox_" + prescriptIdInt; %>
                    <input id="<%=cbxId%>" type=CHECKBOX
                           <% if (importedStatus != null && !"CURRENT".equals(importedStatus)) { %>disabled<% }
                              else if (io.github.carlos_emr.carlos.prescript.data.MedicationTimeline.isVoidedOrSuperseded(prescriptDrug)) { %>disabled<% } %>
                           onclick="updateReRxStatusForPrescribedDrug(this, <%=prescriptIdInt%>)"
                           <%if(reRxDrugList.contains(prescriptIdInt.toString())){%>checked<%}%>
                           name="checkBox_<%=prescriptIdInt%>">
                    <label id="reRx_<%=prescriptIdInt%>" for="<%=cbxId%>">ReRx</label>
                </div>
                <% } %>
            </td>

            <%if (hasRxUpdateAccess && !CarlosProperties.getInstance().getProperty("rx.delete_drug.hide","false").equals("true")) { %>
            <td>

                <% if (canRetireRow) { %>
                <a id="del_<%=prescriptIdInt%>" name="delete" <%=styleColor%> href="javascript:void(0);"
                   onclick="Delete2(this);">Del</a>
                <% } %>
            </td>

			<% } 
	         }
			%>
            <td>
                <%if(!prescriptDrug.isDiscontinued())
                {
					if(canRetireRow) {
                %>
                	<a id="discont_<%=prescriptIdInt%>" href="javascript:void(0);" onclick="Discontinue(event,this);" <%=styleColor%> >Discon</a>
                <% }
                }else{%>
                  <%=SafeEncode.forHtmlContent(prescriptDrug.getArchivedReason())%>
                <%}%>
            </td>
  <%-- DRUG REASON --%>          
            <td style="vertical-align:top;">
            	<% 	
            		List<DrugReason> drugReasons  = drugReasonDao.getReasonsForDrugID(prescriptDrug.getId(),true);            		            					        	
			
                if (canWriteRow)
            		{
            			%>
			           	 	<a href="javascript:void(0);"  onclick="popupRxReasonWindow(<%=patient.getDemographicNo()%>,<%=prescriptIdInt%>);"  title="<%=SafeEncode.forHtmlAttribute(displayDrugReason(codingSystemManager,drugReasons,true)) %>">
            			<%
            		}
            	%>
            	<%=SafeEncode.forHtmlContent(StringUtils.maxLenString(displayDrugReason(codingSystemManager,drugReasons,false), 4, 3, StringUtils.ELLIPSIS))%>
				<%
                if (canWriteRow)
		      		{
		      			%>
			            	</a>
            			<%
            		}
				%>
            </td>
  <%-- END DRUG REASON --%> 		
            <%
            Boolean past_med = prescriptDrug.getPastMed();
            %>
            
            <td >
               	<% if( past_med == null) { %>                        		
        			unk
        		<% } else if(past_med) { %>
        			yes                       		
        		<% } else { %>
        			no
        		<% } %>
            </td>

            <td width="10px" align="center">
                <% if (prescriptDrug.getOutsideProviderName() != null && !prescriptDrug.getOutsideProviderName().isBlank()) { %>
                <span class="external"><carlos:encode value='<%=prescriptDrug.getOutsideProviderName()%>' context="html"/></span>
                <% } else if (RxPatientData.hasOutsideProvider(prescriptDrug)) { %>
                <span class="external"><fmt:message key="chartspace.chartSpace.medExternal"/></span>
                <% } else { %>
                local
                <%}%>
            </td>

			<td >
				<%
					boolean hideCpp = prescriptDrug.getHideFromCpp();
					String checked="";
					if(hideCpp) {
						checked="checked=\"checked\"";
					}
				%>
				<input type="checkbox" id="hidecpp_<%=prescriptIdInt%>" <%=checked%> <% if (!canUpdateRow) { %>disabled<% } %>/>
			</td>
			
			<td nowrap="nowrap" class="rx-reorder">
				<% if (canUpdateRow && x + 1 < prescriptDrugs.size() && RxPatientData.canSwapPositions(patient.getDemographicNo(), prescriptDrug, prescriptDrugs.get(x + 1))) { %>
				<img border="0" src="<%=request.getContextPath()%>/images/icon_down_sort_arrow.png" onclick="moveDrugDown(<%=prescriptDrug.getId() %>,<%=prescriptDrugs.get(x+1).getId() %>,<%=prescriptDrug.getDemographicId()%>);return false;"/>
				<% } %>
				<% if (canUpdateRow && x > 0 && RxPatientData.canSwapPositions(patient.getDemographicNo(), prescriptDrug, prescriptDrugs.get(x - 1))) { %>
				<img border="0" src="<%=request.getContextPath()%>/images/icon_up_sort_arrow.png" onclick="moveDrugUp(<%=prescriptDrug.getId() %>,<%=prescriptDrugs.get(x-1).getId() %>,<%=prescriptDrug.getDemographicId()%>);return false;"/>
				<%} %>
			</td>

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
                            url: '${carlos:forJavaScript(ctx)}/rx/hideCpp',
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

</div>
<br>


<script type="text/javascript">
    sortables_init();
</script>
<%!

    String getClassColour(Drug drug, boolean active, boolean showExpiry, long referenceTime, long durationToSoon) {
        StringBuilder sb = new StringBuilder("class=\"");

        if (active) {
            if (!drug.isLongTerm() && showExpiry && drug.getEndDate().getTime() - referenceTime <= durationToSoon) {
                sb.append("expireInReference ");
            }
            sb.append("currentDrug ");
        } else if (drug.isArchived()) {
            sb.append("archivedDrug ");
        } else if (showExpiry && drug.isExpired()) {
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

        if (RxPatientData.hasOutsideProvider(drug)) {
            sb.append("external ");
        }
        String retval = sb.toString();

        if (retval.equals("class=\"")) {
            return "";
        }

        return retval.substring(0, retval.length()) + "\"";

    }
    

    /** The reasons a drug is taken for, as plain text: each place that writes it encodes it for that place. */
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
