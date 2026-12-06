
<!--
/*
*
* Copyright (c) 2001-2002. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved. *
* This software is published under the GPL GNU General Public License.
* This program is free software; you can redistribute it and/or
* modify it under the terms of the GNU General Public License
* as published by the Free Software Foundation; either version 2
* of the License, or (at your option) any later version. *
* This program is distributed in the hope that it will be useful,
* but WITHOUT ANY WARRANTY; without even the implied warranty of
* MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
* GNU General Public License for more details. * * You should have received a copy of the GNU General Public License
* along with this program; if not, write to the Free Software
* Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA. *
*
* <OSCAR TEAM>
*
* This software was written for
* Centre for Research on Inner City Health, St. Michael's Hospital,
* Toronto, Ontario, Canada
*/
-->

<%@ page import="java.util.*"%>
<%@ page import="io.github.carlos_emr.carlos.PMmodule.model.ProgramQueue"%>
<%@ page import="java.net.URLEncoder"%>
<%@page import="io.github.carlos_emr.carlos.utility.SpringUtils"%>
<%@page import="io.github.carlos_emr.carlos.PMmodule.dao.ProgramProviderDAO"%>
<%@page import="io.github.carlos_emr.carlos.PMmodule.model.Program"%>
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%@ taglib uri="/WEB-INF/caisi-tag.tld" prefix="caisi"%>
<%@ include file="/taglibs.jsp"%>
<%@ taglib uri="/WEB-INF/caisi-tag.tld" prefix="caisi"%>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>

<script>
    function do_admission() {
        var form = document.programManagerViewForm;
        form.elements['method'].value='admit';
        form.submit();

    }
    function do_rejection() {
        var form = document.programManagerViewForm;
        form.elements['method'].value='reject_from_queue';
        form.submit();

    }
    function refresh_queue() {
        var form = document.programManagerViewForm;
        form.elements['method'].value='view';
        form.submit();
    }
    
    function select_client(client_id,action,queue_id) {
        var form = document.programManagerViewForm;
        form.elements['clientId'].value=client_id;
        form.elements['queueId'].value=queue_id;
        if(action == 'admit') {
            form.elements['method'].value='select_client_for_admit';
        }
        if(action == 'reject') {
            if(!confirm('Are you sure you would like to reject admission for this client?')) {
                return;
            }
            form.elements['method'].value='select_client_for_reject';
			//form.elements['method'].value='reject_from_queue';
        }
        if(action == 'genderConflict') {
	    	alert("This gender not allowed in selected program.");
	    	return(false);
		}        
        if(action == 'ageConflict') {
	    	alert("A person of this age not allowed in selected program.");
	    	return(false);
		}        
        
        
        form.submit();

    }


    function popup(title, url) {
        window.open(url, title, 'width=800, height=800,resizable=yes, scrollbars=yes');
    }

    function cme_client(programId, clientId) {
        popup("caseManagement" + clientId, "../oscarEncounter/IncomingEncounter?case_program_id=" + programId + "&demographicNo=" + clientId + "&status=B");
    }

	function admitFromRemote(remoteReferralId)
	{
		window.location="<%=request.getContextPath()%>/PMmodule/GenericIntake/Search?method=searchFromRemoteAdmit&remoteReferralId="+remoteReferralId;
	}

	function removeFromRemoteQueue(remoteReferralId) {
        var form = document.programManagerViewForm;
        form.elements['remoteReferralId'].value = remoteReferralId;
        form.elements['method'].value='remove_remote_queue';
        form.submit();
	}
</script>
<input type="hidden" name="clientId" value="${carlos:forHtmlAttribute(param.clientId)}" />
<input type="hidden" name="queueId" value="${carlos:forHtmlAttribute(param.queueId)}" />

<%
	ProgramProviderDAO ppd =(ProgramProviderDAO)SpringUtils.getBean("programProviderDAO");
	boolean bShowEncounterLink = false; 
	String roleName$ = (String)session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_eChart" rights="r">
<% bShowEncounterLink = true; %>
</security:oscarSec>
<%
String curUser_no = (String) session.getAttribute("user");
String rsAppointNO="0";

String status = "T";
String userfirstname = (String) session.getAttribute("userfirstname");;
String userlastname = (String) session.getAttribute("userlastname");
String reason ="";
%>

<h3>Local Queue</h3>
<%
	HashSet<Long> genderConflict=(HashSet<Long>)request.getAttribute("genderConflict");
	HashSet<Long> ageConflict=(HashSet<Long>)request.getAttribute("ageConflict");
%>
<!--  show current clients -->
<c:if test="${not empty queue}">
<table class="carlos-table-spaced simple" id="queue_entry" data-carlos-table data-page-size="0" data-default-sort="0" data-default-order="ascending">
<thead><tr>


    <th scope="col"></th>
    <th scope="col"></th>

    <!-- disabled by rwd because visibility of link and permissions in CME are a problem -->
    <%--<th scope="col"></th>--%>
    <th scope="col"><span data-table-sort>Client name</span></th>

    <th scope="col"></th>

    <th scope="col"><span data-table-sort>Referral Date</span></th>
    <th scope="col"><span data-table-sort>Referring Provider</span></th>
    <th scope="col"><span data-table-sort>Reason for referral</span></th>
    <th scope="col"><span data-table-sort>Presenting problems</span></th>
    <th scope="col"><span data-table-sort>Family Id</span></th>
</tr></thead>
<tbody><c:forEach var="queue_entry" items="${queue}" varStatus="tableRowStatus"><tr class="${tableRowStatus.count % 2 == 0 ? 'even' : 'odd'}">


    <td>
		<%
			String action="admit";
    		long clientId=((ProgramQueue)pageContext.getAttribute("queue_entry")).getClientId();
    		if (genderConflict.contains(clientId)) action="genderConflict";	
    		if (ageConflict.contains(clientId)) action="ageConflict";	
    	%>
		<caisi:isModuleLoad moduleName="TORONTO_RFQ" reverse="true">
			<input type="button" value="Admit"
				<c:if test="${queue_entry.headClientId != null || requestScope.userIsProgramProvider != 'true'}">disabled</c:if>
				onclick="select_client('${carlos:forJavaScriptAttribute(queue_entry.clientId)}','<carlos:encode value='<%= action %>' context="javaScriptAttribute"/>','${carlos:forJavaScriptAttribute(queue_entry.id)}')" />
		</caisi:isModuleLoad>

		<caisi:isModuleLoad moduleName="TORONTO_RFQ" reverse="false">
			<input type="button" value="Admit"
				<c:if test="${queue_entry.headClientId != null || sessionScope.performAdmissions !='true' || requestScope.userIsProgramProvider != 'true'}">disabled</c:if>
				onclick="select_client('${carlos:forJavaScriptAttribute(queue_entry.clientId)}','<carlos:encode value='<%= action %>' context="javaScriptAttribute"/>','${carlos:forJavaScriptAttribute(queue_entry.id)}')" />
		</caisi:isModuleLoad>

    </td>
    <td>
		<caisi:isModuleLoad moduleName="TORONTO_RFQ" reverse="true">
			<input type="button" value="Reject"
				<c:if test="${queue_entry.headClientId != null || requestScope.userIsProgramProvider != 'true'}">disabled</c:if>
				onclick="select_client('${carlos:forJavaScriptAttribute(queue_entry.clientId)}','reject','${carlos:forJavaScriptAttribute(queue_entry.id)}')" />
		</caisi:isModuleLoad>

		<caisi:isModuleLoad moduleName="TORONTO_RFQ" reverse="false">
			<input type="button" value="Reject"
				<c:if test="${queue_entry.headClientId != null || sessionScope.performAdmissions !='true' || requestScope.userIsProgramProvider != 'true'}">disabled</c:if>
				onclick="select_client('${carlos:forJavaScriptAttribute(queue_entry.clientId)}','reject','${carlos:forJavaScriptAttribute(queue_entry.id)}')" />
		</caisi:isModuleLoad>
    </td>

	<!-- disabled by rwd because visibility of link and permissions in CME are a problem -->
    <%--<td>--%>
	<!--<a href="javascript:void(0)" title="Case management" onclick="cme_client('${carlos:forHtml(queue_entry.programId)}', '${carlos:forHtml(queue_entry.clientId)}')">-->
	<!--Case Management Encounter-->
	<!--</a>-->
    <%--</td>--%>
    <td data-sort-value="${carlos:forHtmlAttribute(carlos:tableSortValue(queue_entry.clientFormattedName))}" data-sort-type="${carlos:tableSortType(queue_entry.clientFormattedName)}">${carlos:forHtml(queue_entry.clientFormattedName)}</td>
		
    <td>
		<% 
			if(bShowEncounterLink) {
				Program program = (Program) request.getAttribute("program");
				if(!"community".equalsIgnoreCase(program.getType())) {
				HttpSession se = request.getSession();			
				ProgramQueue temp=(ProgramQueue)pageContext.getAttribute("queue_entry");
				String programId = String.valueOf(temp.getProgramId());
				int demographic_no = temp.getClientId().intValue();
				if(ppd.isThisProgramInProgramDomain(curUser_no,Integer.valueOf(programId))) {				
					
					String eURL = "../oscarEncounter/IncomingEncounter?programId="+programId+"&providerNo="+curUser_no+"&appointmentNo="+rsAppointNO+"&demographicNo="+demographic_no+"&curProviderNo="+curUser_no+"&reason="+java.net.URLEncoder.encode(reason)+"&encType="+java.net.URLEncoder.encode("face to face encounter with client","UTF-8")+"&userName="+java.net.URLEncoder.encode( userfirstname+" "+userlastname)+"&curDate=null&appointmentDate=null&startTime=0:0"+"&status="+status+"&source=cm";
		%>	
		<a href=#
			onClick="popupPage(710, 1024,'../oscarSurveillance/CheckSurveillance?demographicNo=<%=demographic_no%>&proceed=<%=java.net.URLEncoder.encode(eURL)%>');return false;"
			title="<fmt:message key="global.encounter"/>"> <fmt:message
			key="provider.appointmentProviderAdminDay.btnE" /></a> 
		
		
    <%  }   }
		}
	%>
    </td>
	
    <td data-sort-value="${carlos:forHtmlAttribute(carlos:tableSortValue(queue_entry.referralDate))}" data-sort-type="${carlos:tableSortType(queue_entry.referralDate)}">${carlos:forHtml(queue_entry.referralDate)}</td>
    <td data-sort-value="${carlos:forHtmlAttribute(carlos:tableSortValue(queue_entry.providerFormattedName))}" data-sort-type="${carlos:tableSortType(queue_entry.providerFormattedName)}">${carlos:forHtml(queue_entry.providerFormattedName)}</td>
    <td data-sort-value="${carlos:forHtmlAttribute(carlos:tableSortValue(queue_entry.notes))}" data-sort-type="${carlos:tableSortType(queue_entry.notes)}">${carlos:forHtml(queue_entry.notes)}</td>
    <td data-sort-value="${carlos:forHtmlAttribute(carlos:tableSortValue(queue_entry.presentProblems))}" data-sort-type="${carlos:tableSortType(queue_entry.presentProblems)}">${carlos:forHtml(queue_entry.presentProblems)}</td>
    <td data-sort-value="${carlos:forHtmlAttribute(carlos:tableSortValue(queue_entry.headRecord))}" data-sort-type="${carlos:tableSortType(queue_entry.headRecord)}">${carlos:forHtml(queue_entry.headRecord)}</td>
</tr></c:forEach></tbody>
</table>
</c:if>
<c:if test="${empty queue}">Queue is empty.</c:if>
<br />
<br />

<c:if test="${requestScope.do_admit != null}">
	<table width="100%" border="1" cellspacing="2" cellpadding="3">
		<c:if test="${requestScope.current_admission != null}">
			<tr>
				<td colspan="2"><b style="color: red">Warning:<br />
				<c:choose>
					<c:when test="${requestScope.sameFacility}">
		                    This client is currently admitted to a bed program (${carlos:forHtml(current_program.name)}).<br />
		                    By completing this admission, you will be discharging them from this current program.
			        	</c:when>
					<c:otherwise>
		                    This client is currently admitted to a bed program in another facility.<br />
		                    By completing this admission, you will be discharging them from this other<br />
		                    facility. Please check with the other facility before processing this <br />
		                    automatic discharge and admission.
			        	</c:otherwise>
				</c:choose> </b></td>
			</tr>
			<tr class="b">
				<td width="20%">Discharge Notes:</td>
				<td><textarea cols="50" rows="7"
					name="admission.dischargeNotes"></textarea></td>
			</tr>
		</c:if>
		<tr class="b">
			<td width="20%">Admission Notes:</td>
			<td><textarea cols="50" rows="7" name="admission.admissionNotes"></textarea></td>
		</tr>
		<tr class="b">
			<td colspan="2"><input type="button" value="Process Admission"
				onclick="do_admission()" /> <input type="button" value="Cancel"
				onclick="refresh_queue()" /></td>
		</tr>
	</table>
</c:if>
<c:if test="${requestScope.do_reject != null}">
	<table width="100%" border="1" cellspacing="2" cellpadding="3">
		<tr>
			<td style="width: 5%;"><input type="radio" name="radioRejectionReason" id="rejection-acute-care" value="1" /></td>
			<td><label for="rejection-acute-care">Client requires acute care</label></td>
		</tr>
		<tr>
			<td style="width: 5%;"><input type="radio" name="radioRejectionReason" id="rejection-not-interested" value="2" /></td>
			<td><label for="rejection-not-interested">Client not interested</label></td>
		</tr>
		<tr>
			<td style="width: 5%;"><input type="radio" name="radioRejectionReason" id="rejection-criteria" value="3" /></td>
			<td><label for="rejection-criteria">Client does not fit program criteria</label></td>
		</tr>
		<tr>
			<td style="width: 5%;"><input type="radio" name="radioRejectionReason" id="rejection-no-space" value="4" /></td>
			<td><label for="rejection-no-space">Program does not have space available</label></td>
		</tr>
		<tr>
			<td style="width: 5%;"><input type="radio" name="radioRejectionReason" id="rejection-other" value="5" /></td>
			<td><label for="rejection-other">Other</label></td>
		</tr>
		<tr class="b">
			<td width="20%">Rejection Note:</td>
			<td><textarea cols="50" rows="7" name="admission.admissionNotes"></textarea></td>
		</tr>
		<tr class="b">
			<td colspan="2"><input type="button" value="Process"
				onclick="do_rejection()" /> <input type="button" value="Cancel"
				onclick="refresh_queue()" /></td>
		</tr>
	</table>
</c:if>

<c:if test="${remoteQueue!=null}">
	<br />
	<br />

	<input type="hidden" name="remoteReferralId" />

	<div class="tabs" id="tabs">
	<table cellpadding="3" cellspacing="0" border="0">
		<tr>
			<th title="Programs">Remote Queue</th>
		</tr>
	</table>
	</div>
	<!--  show current clients -->
    <c:if test="${not empty remoteQueue}">
    <table class="carlos-table-spaced simple" id="remote_queue_entry" data-carlos-table data-page-size="0" data-default-sort="0" data-default-order="ascending">
<thead><tr>


        <th scope="col"></th>
        <th scope="col"></th>
        <th scope="col"><span data-table-sort>Client Name</span></th>
        <th scope="col"><span data-table-sort>Referral Date</span></th>
        <th scope="col"><span data-table-sort>Referring Provider</span></th>
        <th scope="col"><span data-table-sort>Reason for referral</span></th>
        <th scope="col"><span data-table-sort>Presenting problems</span></th>
    </tr></thead>
<tbody><c:forEach var="queue_entry" items="${remoteQueue}" varStatus="tableRowStatus"><tr class="${tableRowStatus.count % 2 == 0 ? 'even' : 'odd'}">


        <td>
			<input type="button" value="Admit" onclick="admitFromRemote('${carlos:forJavaScriptAttribute(queue_entry.referral.referralId)}')" />
        </td>
        <td>
			<input type="button" value="Reject" onclick="removeFromRemoteQueue('${carlos:forJavaScriptAttribute(queue_entry.referral.referralId)}')" />
        </td>
        <td data-sort-value="${carlos:forHtmlAttribute(carlos:tableSortValue(queue_entry.clientName))}" data-sort-type="${carlos:tableSortType(queue_entry.clientName)}">${carlos:forHtml(queue_entry.clientName)}</td>
        <td data-sort-value="${carlos:forHtmlAttribute(carlos:tableSortValue(queue_entry.referral.referralDate))}" data-sort-type="${carlos:tableSortType(queue_entry.referral.referralDate)}">${carlos:forHtml(queue_entry.referral.referralDate)}</td>
        <td data-sort-value="${carlos:forHtmlAttribute(carlos:tableSortValue(queue_entry.providerName))}" data-sort-type="${carlos:tableSortType(queue_entry.providerName)}">${carlos:forHtml(queue_entry.providerName)}</td>
        <td data-sort-value="${carlos:forHtmlAttribute(carlos:tableSortValue(queue_entry.referral.reasonForReferral))}" data-sort-type="${carlos:tableSortType(queue_entry.referral.reasonForReferral)}">${carlos:forHtml(queue_entry.referral.reasonForReferral)}</td>
        <td data-sort-value="${carlos:forHtmlAttribute(carlos:tableSortValue(queue_entry.referral.presentingProblem))}" data-sort-type="${carlos:tableSortType(queue_entry.referral.presentingProblem)}">${carlos:forHtml(queue_entry.referral.presentingProblem)}</td>
    </tr></c:forEach></tbody>
</table>
    </c:if>
<c:if test="${empty remoteQueue}">Queue is empty.</c:if>
</c:if>
