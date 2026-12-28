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
    SearchDrug3.jsp — Prescription Drug Search and Rx Writing Interface

    Purpose:
    Provides the interactive drug search, Rx staging, and prescription writing UI for CARLOS EMR.
    Displays the patient's current and archived drug profile, supports ReRx (re-prescribing),
    allergy checking, inactive drug detection, and previewing/printing prescriptions via ViewScript2.jsp.

    Features:
    - Drug search by brand name, ingredient, or natural health product using jQuery UI autocomplete
    - ReRx (re-prescribe) checkbox selection with allergy and inactive drug warnings
    - Drug staging via AJAX (rePrescribeMulti, renderRxStage)
    - Rx script preview in a Bootstrap modal (iframe loading ViewScript2.jsp)
    - Discontinue and other medication management actions
    - i18n support for all visible UI text via JSTL fmt:message with OWASP JS-safe encoding

    Parameters (request):
    - demographic_no  : Patient demographic ID (required)
    - providerNo      : Provider number for session context
    - scriptId        : Prescription script ID for preview (used by popForm2)
    - pharmacyId      : Pharmacy ID for print/fax (optional, passed to ViewScript2.jsp)

    @since 2001-01-01 (original OSCAR/McMaster); CARLOS fork maintained 2026+
--%>
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>


<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="oscarRx.renal.unavailable" var="msg_renalUnavailable"/>
<fmt:message key="oscarRx.draftReviewRequired" var="msg_rxDraftReviewRequired"/>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>

<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib uri="/WEB-INF/oscar-tag.tld" prefix="oscar" %>

<%@page import="io.github.carlos_emr.carlos.utility.WebUtils" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBeanResolver" %><%@ page import="io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess" %>
<%@page import="io.github.carlos_emr.carlos.commn.model.PharmacyInfo" %>
<%@page import="io.github.carlos_emr.CarlosProperties" %>
<%@page import="io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager" %>
<%@page import="java.util.*" %>
<%@page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@page import="java.util.List"%>
<%@page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@page import="io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData" %>
<%@page import="io.github.carlos_emr.carlos.prescript.data.RxPatientData" %>
<%@page import="io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote" %>
<%@page import="io.github.carlos_emr.carlos.casemgmt.model.Issue" %>
<%@ page import="io.github.carlos_emr.carlos.managers.SecurityInfoManager" %>
<%@ page import="io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBean" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.data.RxPharmacyData" %>
<%
String rx_enhance = CarlosProperties.getInstance().getProperty("rx_enhance");

if (rx_enhance!=null && rx_enhance.equals("true")) {
	if (request.getParameter("ID") != null) {
%>
		<script>
			window.opener.location = window.opener.location;
			window.close();
		</script>
<%
	} 
}
    String roleName2$ = (String)session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed=true;
%>
<security:oscarSec roleName="<%=roleName2$%>" objectName="_rx" rights="r" reverse="<%=true%>">
	<%authed=false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_rx");%>
</security:oscarSec>
<%
	if(!authed) {
		return;
	}
%>


<%-- Rx state is per patient (#3875): expose this request's bean where the page's EL expects it. --%>
<%-- No bean for the request's patient (none named and none open, a patient whose Rx is not open,
     or a malformed/conflicting demographicNo): redirect and stop here, before any scriptlet below
     dereferences the bean (#3908). --%>
<% { RxSessionBean rxResolvedBean = RxRequestedPatientAccess.resolveAuthorised(request, "_rx", "r"); if (rxResolvedBean != null) { pageContext.setAttribute("RxSessionBean", rxResolvedBean); } else { response.sendRedirect("error.html"); return; } } %>
<c:if test="${empty pageScope.RxSessionBean}">
  <% response.sendRedirect("error.html"); %>
</c:if>
<c:if test="${not empty pageScope.RxSessionBean}">
  <c:set var="bean" value="${pageScope.RxSessionBean}" scope="page" />
  <c:if test="${not bean.valid}">
    <% response.sendRedirect("error.html"); %>
  </c:if>
</c:if>
<c:set var="ctx" value="${pageContext.request.contextPath}" />
<%
	RxSessionBean rxSessionBean = (RxSessionBean) pageContext.findAttribute("bean");
    // Resolve clinical data only after the patient-level authorization guard has returned.
    RxPatientData.Patient patient = RxSessionBeanResolver.resolvePatient(request);

	String usefav = request.getParameter("usefav");
	String favid = request.getParameter("favid");
	int demoNo = rxSessionBean.getDemographicNo();

%>
<security:oscarSec roleName="<%=roleName2$%>"
	objectName='<%="_rx$"+demoNo%>' rights="o"
	reverse="<%=false%>">
    <fmt:message key="demographic.demographiceditdemographic.accessDenied"/>
    <% response.sendRedirect(request.getContextPath() + "/acctLocked.html"); %>
</security:oscarSec>

<%         
	LoggedInInfo loggedInInfo=LoggedInInfo.getLoggedInInfoFromSession(request);
    boolean hasRxWriteAccess = OscarRoleObjectPrivilege.hasPrivilegeWithOptionalOverride(
            loggedInInfo, roleName2$, "_rx", null, SecurityInfoManager.WRITE, String.valueOf(demoNo));
    String providerNo = rxSessionBean.getProviderNo();
            //String reRxDrugId=request.getParameter("reRxDrugId");
            HashMap hm=(HashMap)session.getAttribute("profileViewSpec");
            boolean show_current=true;
            boolean show_all=true;
            boolean active=true;
            boolean inactive=true;
            //boolean all=true;
            boolean longterm_acute=true;
            boolean longterm_acute_inactive_external=true;
            if(hm!=null) {
             if(hm.get("show_current")!=null)
                show_current=(Boolean)hm.get("show_current");
             else
                show_current=false;
             if(hm.get("show_all")!=null)
                show_all=(Boolean)hm.get("show_all");
             else
                 show_all=false;
             if(hm.get("active")!=null)
                active=(Boolean)hm.get("active");
             else
                 active=false ;
             if(hm.get("inactive")!=null)
                inactive=(Boolean)hm.get("inactive");
             else
                 inactive=false;
             //if(hm.get("all")!=null)
             //   all=(Boolean)hm.get("all");
             //else
             //    all=false;
             if(hm.get("longterm_acute")!=null)
                longterm_acute=(Boolean)hm.get("longterm_acute");
             else
                longterm_acute=false;
             if(hm.get("longterm_acute_inactive_external")!=null)
                longterm_acute_inactive_external=(Boolean)hm.get("longterm_acute_inactive_external");
             else
                longterm_acute_inactive_external=false;
            }

            RxPharmacyData pharmacyData = new RxPharmacyData();
            List<PharmacyInfo> pharmacyList = pharmacyData.getPharmacyFromDemographic(Integer.toString(demoNo));

            String drugref_route = CarlosProperties.getInstance().getProperty("drugref_route");
            if (drugref_route == null) {
                drugref_route = "";
            }
            String[] d_route = ("Oral," + drugref_route).split(",");

            RxPrescriptionData.Prescription[] prescribedDrugs;

  prescribedDrugs = patient.getPrescribedDrugScripts(); //this function only returns drugs which have an entry in prescription and drugs table
                        String script_no = "";
                        
            CaseManagementManager cmgmtMgr = SpringUtils.getBean(CaseManagementManager.class);
            List<Issue> issues = cmgmtMgr.getIssueInfoByCode(loggedInInfo.getLoggedInProviderNo(),"OMeds");
            String[] issueIds = new String[issues.size()];
	    int idx = 0;
	    for (Issue issue : issues) {
		issueIds[idx] = String.valueOf(issue.getId());
	    }
	   List<CaseManagementNote> notes = cmgmtMgr.getNotes(demoNo+"", issueIds);

%>

<!DOCTYPE html>
    <html lang="${pageContext.request.locale.language}">
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>


        <base href="<%= io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlAttribute(request.getContextPath() + "/") %>">
        
        <script type="text/javascript" >
        	var ctx = '${ ctx }';
        </script>
<script type="text/javascript" src="${ ctx }/library/jquery/jquery-3.7.1.min.js" ></script>
<script src="${ ctx }/library/jquery/jquery-compat.js"></script>
<script type="text/javascript" src="${ ctx }/library/jquery/jquery-ui-1.14.2.min.js" ></script>

		<link href="${ ctx }/css/searchDrug3.css" rel="stylesheet" type="text/css"/>

        <link rel="stylesheet" href="${ctx}/share/css/transitions.css" type="text/css" />
        <script type="text/javascript" src="${ctx}/js/global.js"></script>
        <script type="text/javascript" src="${ctx}/share/javascript/carlos-ajax.js"></script>
        <script type="text/javascript" src="${ctx}/share/javascript/rx-profile-loader.js"></script>
        <script type="text/javascript" src="${ctx}/share/javascript/rx.js"></script>
        <%-- Tags every Rx request from this page with its patient (per-patient Rx state, #3875). --%>
        <script type="text/javascript" src="${ctx}/share/javascript/rx-patient-context.js" data-demographic-no="<%= rxSessionBean.getDemographicNo() %>"
                data-chart-context="<carlos:encode value='<%= io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext.token(request) %>' context="htmlAttribute"/>"></script>
        <%-- Ontario DHDR, ODB Formulary and EAP links beside "Timeline Drug Profile" (#3983); after rx-patient-context.js. --%>
        <script src="${ctx}/share/javascript/dhdr/dhdr-rx-links.js" defer></script>
        <script src="${ctx}/share/javascript/allergy-alerts.js"></script>
        <script src="${ctx}/share/javascript/rx-interaction-warnings.js"></script>
        <script src="${ctx}/share/javascript/rx-save-checks.js"></script>
        <script type="text/javascript" src="${ctx}/share/javascript/Oscar.js"></script>
        <script type="text/javascript" src="${ctx}/js/checkDate.js"></script>
        <script type="text/javascript" src="${ctx}/share/javascript/rx-input-validation.js"></script>
        <script type="text/javascript" src="${ctx}/share/javascript/rx-hide-cpp.js"></script>


        <%-- UI library includes (Bootstrap, jQuery UI) --%>
		<link rel="stylesheet" type="text/css" href="${ctx}/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
		<script type="text/javascript" src="${ctx}/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js"></script>
		<link rel="stylesheet" type="text/css" href="${ctx}/library/jquery/jquery-ui-1.14.2.min.css"/>

        <%-- Pre-declare all i18n messages used in JavaScript so they can be safely embedded
             in JavaScript string literals using OWASP forJavaScript() encoding --%>
        <fmt:message key="SearchDrug.js.handlerNotRemoved"         var="msg_handlerNotRemoved"/>
        <fmt:message key="SearchDrug.js.confirmMedRecComplete"     var="msg_confirmMedRecComplete"/>
        <fmt:message key="SearchDrug.js.medRecCompleted"           var="msg_medRecCompleted"/>
        <fmt:message key="SearchDrug.js.confirmChangeDrugName"     var="msg_confirmChangeDrugName"/>
        <fmt:message key="SearchDrug.js.confirmDeletePrescriptions" var="msg_confirmDeletePrescriptions"/>
        <fmt:message key="SearchDrug.js.confirmCustomNote"         var="msg_confirmCustomNote"/>
        <fmt:message key="SearchDrug.js.confirmCustomDrug"         var="msg_confirmCustomDrug"/>
        <fmt:message key="SearchDrug.js.startDateWrongFormat"      var="msg_startDateWrongFormat"/>
        <fmt:message key="SearchDrug.js.startDateInvalidYear"      var="msg_startDateInvalidYear"/>
        <fmt:message key="SearchDrug.js.startDateInvalidMonth"     var="msg_startDateInvalidMonth"/>
        <fmt:message key="SearchDrug.js.startDateInvalidDay"       var="msg_startDateInvalidDay"/>
        <fmt:message key="SearchDrug.js.startDateFuture"           var="msg_startDateFuture"/>
        <fmt:message key="SearchDrug.js.writtenDateWrongFormat"    var="msg_writtenDateWrongFormat"/>
        <fmt:message key="SearchDrug.js.writtenDateInvalidYear"    var="msg_writtenDateInvalidYear"/>
        <fmt:message key="SearchDrug.js.writtenDateInvalidMonth"   var="msg_writtenDateInvalidMonth"/>
        <fmt:message key="SearchDrug.js.writtenDateInvalidDay"     var="msg_writtenDateInvalidDay"/>
        <fmt:message key="SearchDrug.js.writtenDateFuture"         var="msg_writtenDateFuture"/>
        <fmt:message key="SearchDrug.js.pleaseAddDrugFirst"        var="msg_pleaseAddDrugFirst"/>
        <fmt:message key="SearchDrug.js.reviewDrugSpecifyTerm"     var="msg_reviewDrugSpecifyTerm"/>
        <fmt:message key="SearchDrug.js.unstagedReRxSingle"        var="msg_unstagedReRxSingle"/>
        <fmt:message key="SearchDrug.js.unstagedReRxMultiple"      var="msg_unstagedReRxMultiple"/>
        <fmt:message key="SearchDrug.js.saveWarning"               var="msg_saveWarning"/>
        <fmt:message key="SearchDrug.js.savePrompt"                var="msg_savePrompt"/>
        <fmt:message key="SearchDrug.js.saveRefused"               var="msg_saveRefused"/>
        <fmt:message key="oscarRx.reorderStaged" var="msg_reorderStaged"/>
        <fmt:message key="oscarRx.stagedSourceChanged" var="msg_sourceChanged"/>
        <fmt:message key="SearchDrug.js.longTermConflict" var="msg_longTermConflict"/>
        <fmt:message key="oscarRx.saveAlreadySaved" var="msg_saveAlreadySaved"/>
        <fmt:message key="oscarRx.saveEarlierVersionSaved" var="msg_saveEarlierVersionSaved"/>
        <fmt:message key="SearchDrug.js.reopenToContinue"          var="msg_reopenToContinue"/>
<fmt:message key="SearchDrug.js.saveIncomplete"            var="msg_saveIncomplete"/>
        <fmt:message key="SearchDrug.js.saveUncertain"             var="msg_saveUncertain"/>
        <fmt:message key="SearchDrug.js.discontinueFailed"         var="msg_discontinueFailed"/>
        <fmt:message key="SearchDrug.js.staleDraft"                var="msg_staleDraft"/>
        <fmt:message key="SearchDrug.js.removeRefused"             var="msg_removeRefused"/>
        <fmt:message key="SearchDrug.js.requestRefused"            var="msg_requestRefused"/>
        <fmt:message key="SearchDrug.js.dispensingReviewRequired" var="msg_dispensingReviewRequired"/>
        <fmt:message key="WriteScript.favoriteCourseEndDate" var="msg_favoriteCourseEndDate"/>
        <fmt:message key="SearchDrug.js.cdsReviewRequired" var="msg_cdsReviewRequired"/>
        <fmt:message key="SearchDrug.js.limitedUseLookupFailed"    var="msg_limitedUseLookupFailed"/>
        <fmt:message key="SearchDrug.js.costLookupFailed"          var="msg_costLookupFailed"/>
        <fmt:message key="SearchDrug.js.quantityUpdateFailed"      var="msg_quantityUpdateFailed"/>
        <fmt:message key="SearchDrug.js.deleteRefused"             var="msg_deleteRefused"/>
        <fmt:message key="SearchDrug.js.previewUnavailable"        var="msg_previewUnavailable"/>
        <fmt:message key="SearchDrug.js.dateNotOnCalendar"         var="msg_dateNotOnCalendar"/>
        <fmt:message key="SearchDrug.js.pickupDateInvalid"         var="msg_pickupDateInvalid"/>
        <fmt:message key="SearchDrug.js.pickupTimeInvalid"         var="msg_pickupTimeInvalid"/>
        <fmt:message key="SearchDrug.js.doseInvalid"               var="msg_doseInvalid"/>
        <fmt:message key="SearchDrug.js.doseRangeInvalid"          var="msg_doseRangeInvalid"/>
        <fmt:message key="SearchDrug.js.invalidDraft"             var="msg_invalidDraft"/>
        <fmt:message key="SearchDrug.js.durationInvalid" var="msg_durationInvalid"/>
        <fmt:message key="SearchDrug.js.repeatsInvalid"            var="msg_repeatsInvalid"/>
        <fmt:message key="oscarRx.Preview.EditRx"                  var="msg_editRx"/>

        <fmt:message key="SearchDrug.js.profileLoadFailed" var="msg_profileLoadFailed"/>
        <fmt:message key="SearchDrug.js.favoriteLoadFailed" var="msg_favoriteLoadFailed"/>
        <fmt:message key="SearchDrug.js.drugSearchNoMatch" var="msg_drugSearchNoMatch"/>
        <fmt:message key="oscarRx.favoriteNameLength" var="msg_favoriteNameLength"/>
        <script type="text/javascript">
            let selectedReRxIDs = [];
            // i18n message strings for JavaScript alerts and confirm dialogs
            var jsMsg = {
                favoriteNameTooLong: '${carlos:forJavaScript(msg_favoriteNameLength)}',
                profileLoadFailed: '${carlos:forJavaScript(msg_profileLoadFailed)}',
                favoriteLoadFailed: '${carlos:forJavaScript(msg_favoriteLoadFailed)}',
                drugSearchNoMatch: '${carlos:forJavaScript(msg_drugSearchNoMatch)}',
                handlerNotRemoved: '${carlos:forJavaScript(msg_handlerNotRemoved)}',
                confirmMedRecComplete: '${carlos:forJavaScript(msg_confirmMedRecComplete)}',
                medRecCompleted: '${carlos:forJavaScript(msg_medRecCompleted)}',
                confirmChangeDrugName: '${carlos:forJavaScript(msg_confirmChangeDrugName)}',
                confirmDeletePrescriptions: '${carlos:forJavaScript(msg_confirmDeletePrescriptions)}',
                confirmCustomNote: '${carlos:forJavaScript(msg_confirmCustomNote)}',
                confirmCustomDrug: '${carlos:forJavaScript(msg_confirmCustomDrug)}',
                startDateWrongFormat: '${carlos:forJavaScript(msg_startDateWrongFormat)}',
                startDateInvalidYear: '${carlos:forJavaScript(msg_startDateInvalidYear)}',
                startDateInvalidMonth: '${carlos:forJavaScript(msg_startDateInvalidMonth)}',
                startDateInvalidDay: '${carlos:forJavaScript(msg_startDateInvalidDay)}',
                startDateFuture: '${carlos:forJavaScript(msg_startDateFuture)}',
                writtenDateWrongFormat: '${carlos:forJavaScript(msg_writtenDateWrongFormat)}',
                writtenDateInvalidYear: '${carlos:forJavaScript(msg_writtenDateInvalidYear)}',
                writtenDateInvalidMonth: '${carlos:forJavaScript(msg_writtenDateInvalidMonth)}',
                writtenDateInvalidDay: '${carlos:forJavaScript(msg_writtenDateInvalidDay)}',
                writtenDateFuture: '${carlos:forJavaScript(msg_writtenDateFuture)}',
                pleaseAddDrugFirst: '${carlos:forJavaScript(msg_pleaseAddDrugFirst)}',
                reviewDrugSpecifyTerm: '${carlos:forJavaScript(msg_reviewDrugSpecifyTerm)}',
                unstagedReRxSingle: '${carlos:forJavaScript(msg_unstagedReRxSingle)}',
                unstagedReRxMultiple: '${carlos:forJavaScript(msg_unstagedReRxMultiple)}',
                saveWarning: '${carlos:forJavaScript(msg_saveWarning)}',
                savePrompt: '${carlos:forJavaScript(msg_savePrompt)}',
                saveRefused: '${carlos:forJavaScript(msg_saveRefused)}',
                reorderStaged: '${carlos:forJavaScript(msg_reorderStaged)}',
                sourceChanged: '${carlos:forJavaScript(msg_sourceChanged)}',
                longTermConflict: '${carlos:forJavaScript(msg_longTermConflict)}',
                alreadySaved: '${carlos:forJavaScript(msg_saveAlreadySaved)}',
                earlierVersionSaved: '${carlos:forJavaScript(msg_saveEarlierVersionSaved)}',
                reopenToContinue: '${carlos:forJavaScript(msg_reopenToContinue)}',
                saveIncomplete: '${carlos:forJavaScript(msg_saveIncomplete)}',
                saveUncertain: '${carlos:forJavaScript(msg_saveUncertain)}',
                discontinueFailed: '${carlos:forJavaScript(msg_discontinueFailed)}',
                staleDraft: '${carlos:forJavaScript(msg_staleDraft)}',
                removeRefused: '${carlos:forJavaScript(msg_removeRefused)}',
                requestRefused: '${carlos:forJavaScript(msg_requestRefused)}',
                dispensingReviewRequired: '${carlos:forJavaScript(msg_dispensingReviewRequired)}',
                favoriteCourseEndDate: '${carlos:forJavaScript(msg_favoriteCourseEndDate)}',
                cdsReviewRequired: '${carlos:forJavaScript(msg_cdsReviewRequired)}',
                limitedUseLookupFailed: '${carlos:forJavaScript(msg_limitedUseLookupFailed)}',
                costLookupFailed: '${carlos:forJavaScript(msg_costLookupFailed)}',
                quantityUpdateFailed: '${carlos:forJavaScript(msg_quantityUpdateFailed)}',
                deleteRefused: '${carlos:forJavaScript(msg_deleteRefused)}',
                previewUnavailable: '${carlos:forJavaScript(msg_previewUnavailable)}',
                dateNotOnCalendar: '${carlos:forJavaScript(msg_dateNotOnCalendar)}',
                pickupDateInvalid: '${carlos:forJavaScript(msg_pickupDateInvalid)}',
                pickupTimeInvalid: '${carlos:forJavaScript(msg_pickupTimeInvalid)}',
                doseInvalid: '${carlos:forJavaScript(msg_doseInvalid)}',
                doseRangeInvalid: '${carlos:forJavaScript(msg_doseRangeInvalid)}',
                invalidDraft: '${carlos:forJavaScript(msg_invalidDraft)}',
                durationInvalid: '${carlos:forJavaScript(msg_durationInvalid)}',
                repeatsInvalid: '${carlos:forJavaScript(msg_repeatsInvalid)}'
            };
	        function saveLinks(randNumber) {
	            document.getElementById('method_'+randNumber).onblur();
	            document.getElementById('route_'+randNumber).onblur();
	            document.getElementById('frequency_'+randNumber).onblur();
	            document.getElementById('minimum_'+randNumber).onblur();
	            document.getElementById('maximum_'+randNumber).onblur();
	            document.getElementById('duration_'+randNumber).onblur();
	            document.getElementById('durationUnit_'+randNumber).onblur();
	        }


	        function handleEnter(inField, ev){
	            var charCode;
	            if(ev && ev.which) {
	                charCode=ev.which;
	            }else if(window.event){
	                ev=window.event;
	                charCode=ev.keyCode;
	            }
	            var id=inField.id.split("_")[1];
	            if(charCode===13) {
	                showHideSpecInst('siAutoComplete_'+id);
	            }
	        }

        //has to be in here, not prescribe.jsp for it to work in IE 6/7 and probably 8.
        function showHideSpecInst(elementId){
            var el = document.getElementById(elementId);
            if(el.style.display === 'none' || getComputedStyle(el).display === 'none'){
                el.style.display = '';
                el.classList.remove('carlos-collapsed');
            }else{
                el.classList.add('carlos-collapsed');
                el.style.display = 'none';
            }
          }

			function onPrint(cfgPage) {
				var docF = document.getElementById('printFormDD');

                docF.action = "<%= request.getContextPath() %>/form/createpdf?__title=Rx&__cfgfile=" + cfgPage + "&__template=a6blank";
                docF.target="_blank";
                docF.submit();
               return true;
            }

            function buildRoute() {

                pickRoute = "";
            }



           function popupRxSearchWindow(){
               var winX = (document.all)?window.screenLeft:window.screenX;
               var winY = (document.all)?window.screenTop:window.screenY;

               var top = winY+70;
               var left = winX+110;
               var url = ctx + "/rx/searchDrug?rx2=true&demographicNo="
                   + encodeURIComponent(RxPatientContext.demographicNo) + "&searchString="
                   + encodeURIComponent(document.getElementById('searchString').value);
               popup2(600, 800, top, left, url, 'windowNameRxSearch<%=demoNo%>');

           }


           function popupRxReasonWindow(demographic,id){
               var winX = (document.all)?window.screenLeft:window.screenX;
               var winY = (document.all)?window.screenTop:window.screenY;

               var top = winY+70;
               var left = winX+110;
                var url = ctx + "/rx/RxReason?demographicNo=" + demographic + "&drugId=" + encodeURIComponent(id);
               popup2(575, 650, top, left, url, 'windowNameRxReason<%=demoNo%>');

           }


           var highlightMatch = function(full, snippet, matchindex) {
                return "<a title='"+full+"'>"+full.substring(0, matchindex) +
                "<span class=match>" +full.substr(matchindex, snippet.length) + "</span>" + full.substring(matchindex + snippet.length)+"</a>";
           };

           var highlightMatchInactiveMatchWord = function(full, snippet, matchindex) {
               //oscarLog(full+"--"+snippet+"--"+matchindex);
                return "<a title='"+full+"'>"+"<span class=matchInactive>"+full.substring(0, matchindex) +
                "<span class=match>" +full.substr(matchindex, snippet.length) +"</span>" + full.substring(matchindex + snippet.length)+"</span>"+"</a>";
           };
           var highlightMatchInactive = function(full, snippet, matchindex) {
               /* oscarLog(full+"--"+snippet+"--"+matchindex);
                oscarLog(" aa "+full.substring(0, matchindex) );
                oscarLog(" bb "+full.substr(matchindex, snippet.length) );
                oscarLog(" cc "+ full.substring(matchindex + snippet.length));*/
               /*return "<a title='"+full+"'>"+"<span class=matchInactive>"+full.substring(0, matchindex) +
                full.substr(matchindex, snippet.length) +full.substring(matchindex + snippet.length)+"</span>"+"</a>";*/
                return "<a title='"+full+"'>"+"<span class=matchInactive>"+full+"</span>"+"</a>";
           };
           var resultFormatter = function(oResultData, sQuery, sResultMatch) {
               //oscarLog("oResultData, sQuery, sResultMatch="+oResultData+"--"+sQuery+"--"+sResultMatch);
               //oscarLog("oResultData[0]="+oResultData[0]);
               //oscarLog("oResultData.name="+oResultData.name);
               //oscarLog("oResultData.name="+oResultData.id);
               var query = sQuery.toUpperCase();
               var drugName = oResultData[0];

               var mIndex = drugName.toUpperCase().indexOf(query);
               var display = '';

               if(mIndex > -1){
                   display = highlightMatch(drugName,query,mIndex);
               }else{
                   display = drugName;
               }
               return  display;
           };
            var resultFormatter2 = function(oResultData, sQuery, sResultMatch) {
               /*oscarLog("oResultData, sQuery, sResultMatch="+oResultData+"--"+sQuery+"--"+sResultMatch);
               oscarLog("oResultData[0]="+oResultData[0]);
               oscarLog("oResultData.name="+oResultData.name);
               oscarLog("oResultData.name="+oResultData.id);*/
               var query = sQuery.toUpperCase();
               var drugName = oResultData.name;
               var isInactive=oResultData.isInactive;
               //oscarLog("isInactive="+isInactive);

               var mIndex = drugName.toUpperCase().indexOf(query);
               var display = '';
               if(mIndex>-1 && (isInactive=='true'||isInactive==true)){ //match and inactive
                   display=highlightMatchInactiveMatchWord(drugName,query,mIndex);
               }
               else if(mIndex > -1 && (isInactive=='false'||isInactive==false || isInactive==undefined || isInactive==null)){ //match and active
                   display = highlightMatch(drugName,query,mIndex);
               }else if(mIndex<=-1 && (isInactive=='true'||isInactive==true)){//no match and inactive
                   display=highlightMatchInactive(drugName,query,mIndex);
               }
               else{//active and no match
                   display = drugName;
               }
               
               
               return  display;
           };
        </script>

        <script type="text/javascript">
addEvent(window, "load", sortables_init);

var SORT_COLUMN_INDEX;
var ARROW;

function sortables_init() {
    // Find all tables with class sortable and make them sortable

    if (!document.getElementsByTagName) return;

    tbls = document.getElementsByTagName("table");

    for (ti=0;ti<tbls.length;ti++) {
        thisTbl = tbls[ti];

        if (((' '+thisTbl.className+' ').indexOf("sortable") != -1) && (thisTbl.id)) {
            //initTable(thisTbl.id);
            ts_makeSortable(thisTbl);
        }
    }
}

function ts_makeSortable(table) {
    oscarLog('making '+table+' sortable');
    if (table.rows && table.rows.length > 0) {
        var firstRow = table.rows[0];
    }
    if (!firstRow) return;
    oscarLog('Gets past here');

    // We have a first row: assume it's the header, and make its contents clickable links
    for (var i=0;i<firstRow.cells.length;i++) {
        var cell = firstRow.cells[i];
        var txt = ts_getInnerText(cell);
        var link = document.createElement('a');
        link.href = '#';
        link.className = 'sortheader';
        link.setAttribute('onclick', 'ts_resortTable(this, '+i+');return false;');
        link.textContent = txt;
        var span = document.createElement('span');
        span.className = 'sortarrow';
        link.appendChild(span);
        cell.textContent = '';
        cell.appendChild(link);
    }
}

function ts_getInnerText(el) {
	if (typeof el == "string") return el;
	if (typeof el == "undefined") { return el };
	if (el.innerText) return el.innerText;	//Not needed but it is faster
	var str = "";

	var cs = el.childNodes;
	var l = cs.length;
	for (var i = 0; i < l; i++) {
		switch (cs[i].nodeType) {
			case 1: //ELEMENT_NODE
				str += ts_getInnerText(cs[i]);
				break;
			case 3:	//TEXT_NODE
				str += cs[i].nodeValue;
				break;
		}
	}
	return str;
}

function ts_resortTable(lnk,clid) {
    // get the span
    var span;
    for (var ci=0;ci<lnk.childNodes.length;ci++) {
        if (lnk.childNodes[ci].tagName && lnk.childNodes[ci].tagName.toLowerCase() == 'span') span = lnk.childNodes[ci];
    }
    var spantext = ts_getInnerText(span);
    var td = lnk.parentNode;
    var column = clid;
    var table = getParent(td,'TABLE');

    // Work out a type for the column
    if (table.rows.length <= 1) return;


    var itm = ts_getInnerText(table.rows[1].cells[column]).trim();
    sortfn = ts_sort_caseinsensitive;
    if (itm.match(/^\d\d[\/-]\d\d[\/-]\d\d\d\d$/)) sortfn = ts_sort_date;
    if (itm.match(/^\d\d[\/-]\d\d[\/-]\d\d$/)) sortfn = ts_sort_date;
    if (itm.match(/^[\Uffffffff$]/)) sortfn = ts_sort_currency;
    if (itm.match(/^[\d\.]+$/)) sortfn = ts_sort_numeric;
    SORT_COLUMN_INDEX = column;
    var firstRow = new Array();
    var newRows = new Array();
    for (i=0;i<table.rows[0].length;i++) { firstRow[i] = table.rows[0][i]; }
    for (j=1;j<table.rows.length;j++) { newRows[j-1] = table.rows[j]; }

    newRows.sort(sortfn);

    if (span.getAttribute("sortdir") == 'down') {
        ARROW = '\u00a0\u00a0\u2191';
        newRows.reverse();
        span.setAttribute('sortdir','up');
    } else {
        ARROW = '\u00a0\u00a0\u2193';
        span.setAttribute('sortdir','down');
    }

    // We appendChild rows that already exist to the tbody, so it moves them rather than creating new ones
    // don't do sortbottom rows
    for (i=0;i<newRows.length;i++) { if (!newRows[i].className || (newRows[i].className && (newRows[i].className.indexOf('sortbottom') == -1))) table.tBodies[0].appendChild(newRows[i]);}
    // do sortbottom rows only
    for (i=0;i<newRows.length;i++) { if (newRows[i].className && (newRows[i].className.indexOf('sortbottom') != -1)) table.tBodies[0].appendChild(newRows[i]);}

    // Delete any other arrows there may be showing
    var allspans = document.getElementsByTagName("span");
    for (var ci=0;ci<allspans.length;ci++) {
        if (allspans[ci].className == 'sortarrow') {
            if (getParent(allspans[ci],"table") == getParent(lnk,"table")) { // in the same table as us?
                allspans[ci].textContent = '';
            }
        }
    }

    span.textContent = ARROW;
}

function getParent(el, pTagName) {
	if (el == null) return null;
	else if (el.nodeType == 1 && el.tagName.toLowerCase() == pTagName.toLowerCase())	// Gecko bug, supposed to be uppercase
		return el;
	else
		return getParent(el.parentNode, pTagName);
}
function ts_sort_date(a,b) {
    // y2k notes: two digit years less than 50 are treated as 20XX, greater than 50 are treated as 19XX
    aa = ts_getInnerText(a.cells[SORT_COLUMN_INDEX]);
    bb = ts_getInnerText(b.cells[SORT_COLUMN_INDEX]);
    if (aa.length == 10) {
        dt1 = aa.substr(6,4)+aa.substr(3,2)+aa.substr(0,2);
    } else {
        yr = aa.substr(6,2);
        if (parseInt(yr) < 50) { yr = '20'+yr; } else { yr = '19'+yr; }
        dt1 = yr+aa.substr(3,2)+aa.substr(0,2);
    }
    if (bb.length == 10) {
        dt2 = bb.substr(6,4)+bb.substr(3,2)+bb.substr(0,2);
    } else {
        yr = bb.substr(6,2);
        if (parseInt(yr) < 50) { yr = '20'+yr; } else { yr = '19'+yr; }
        dt2 = yr+bb.substr(3,2)+bb.substr(0,2);
    }
    if (dt1==dt2) return 0;
    if (dt1<dt2) return -1;
    return 1;
}

function ts_sort_currency(a,b) {
    aa = ts_getInnerText(a.cells[SORT_COLUMN_INDEX]).replace(/[^0-9.]/g,'');
    bb = ts_getInnerText(b.cells[SORT_COLUMN_INDEX]).replace(/[^0-9.]/g,'');
    return parseFloat(aa) - parseFloat(bb);
}

function ts_sort_numeric(a,b) {
    aa = parseFloat(ts_getInnerText(a.cells[SORT_COLUMN_INDEX]));
    if (isNaN(aa)) aa = 0;
    bb = parseFloat(ts_getInnerText(b.cells[SORT_COLUMN_INDEX]));
    if (isNaN(bb)) bb = 0;
    return aa-bb;
}

function ts_sort_caseinsensitive(a,b) {
    aa = ts_getInnerText(a.cells[SORT_COLUMN_INDEX]).toLowerCase();
    bb = ts_getInnerText(b.cells[SORT_COLUMN_INDEX]).toLowerCase();
    if (aa==bb) return 0;
    if (aa<bb) return -1;
    return 1;
}

function ts_sort_default(a,b) {
    aa = ts_getInnerText(a.cells[SORT_COLUMN_INDEX]);
    bb = ts_getInnerText(b.cells[SORT_COLUMN_INDEX]);
    if (aa==bb) return 0;
    if (aa<bb) return -1;
    return 1;
}


function addEvent(elm, evType, fn, useCapture)
// addEvent and removeEvent
// cross-browser event handling for IE5+,  NS6 and Mozilla
// By Scott Andrew
{
  if (elm.addEventListener){
    elm.addEventListener(evType, fn, useCapture);
    return true;
  } else if (elm.attachEvent){
    var r = elm.attachEvent("on"+evType, fn);
    return r;
  } else {
    alert(jsMsg.handlerNotRemoved);
  }
}
function checkFav(){
    //oscarLog("****** in checkFav");
    var usefav='<carlos:encode value='<%= usefav %>' context="javaScriptBlock"/>';
    var favid='<carlos:encode value='<%= favid %>' context="javaScriptBlock"/>';
    if(usefav=="true" && favid!=null && favid!='null'){
        //oscarLog("****** favid "+favid);
        useFav2(favid);
    }else{}
}

function renderRxStage() {
	document.getElementById('rxText').style.display = '';
	document.getElementById('prescriptionStageSet').style.display = '';
}

     //not used , represcribe a drug
    function represcribeOnLoad(drugId){
        var data="method=saveReRxDrugIdToStash&drugId="+encodeURIComponent(drugId) + "&rand=" + Math.floor(Math.random()*10001);
        var url= ctx + "/rx/rePrescribe2";
        CarlosAjax.updater({success: 'rxText'}, url, {onFailure: reportRefusedRequest, method:'POST',parameters:data,
          requestHeaders: { 'Accept': 'application/json' },
          evalScripts:true,insertion: 'bottom',
            onSuccess:function(transport){
	            renderRxStage();
					}
				});

    }


    function moveDrug(direction, drugId, swapDrugId, demographicNo) {
        CarlosAjax.request('${carlos:forJavaScript(ctx)}/rx/reorderDrug', {
            method: 'post',
            parameters: {method: 'update', direction, drugId, swapDrugId, demographicNo},
            onSuccess: function (transport) {
                if (transport.responseText?.trim() === 'ok') refreshDrugProfile();
                else reportRefusedRequest(transport);
            },
            onFailure: reportRefusedRequest
        });
    }

    function moveDrugDown(drugId, swapDrugId, demographicNo) {
        moveDrug('down', drugId, swapDrugId, demographicNo);
    }

    function moveDrugUp(drugId, swapDrugId, demographicNo) {
        moveDrug('up', drugId, swapDrugId, demographicNo);
    }

	function showPreviousPrints(scriptNo) {
                popupWindow(720, 700, ctx + '/rx/ViewShowPreviousPrints?scriptNo=' + scriptNo, 'ShowPreviousPrints')
	}

    var Lst;

    function CngClass(obj){
        var current = document.getElementById("selected_default");
        if (current) current.removeAttribute("style");
     if (Lst) Lst.className='';
     obj.className='selected';
     Lst=obj;
    }

    function toggleStartDateUnknown(rand) {
    	var cb = document.getElementById('startDateUnknown_'+rand);
    	var txt = document.getElementById('rxDate_'+rand);
    	if(cb.checked) {
    		<%
    			java.text.SimpleDateFormat formatter = new java.text.SimpleDateFormat("yyyy-MM-dd");
    			String today = formatter.format(new java.util.Date());
    		%>
    		txt.disabled=true;
    		txt.value='<%=today%>';
    	} else {
    		txt.disabled=false;
    	}
    }


    //this is a SJHH specific feature
    function completeMedRec() {
   	 var ok = confirm(jsMsg.confirmMedRecComplete);
   	 if(ok) {
					var url = ctx + "/rx/ViewCompleteMedRec";
   		 var data="demographicNo=<%=rxSessionBean.getDemographicNo()%>";
   		 CarlosAjax.request(url,{method: 'post',parameters:data,onSuccess:function(transport){
                alert(jsMsg.medRecCompleted)
            }});
   	 }
    }

    function printDrugProfile() {
    	var ids=[];
    	jQuery("input[type='checkbox'][id ^= 'reRxCheckBox']").each(function(){
    		if(jQuery(this).is(":checked")) {
    			var name = jQuery(this).attr('name').substring(9);
    			ids.push(name);
    		}
    	});
    	if(ids.length>0) {
                    popupWindow(720, 700, ctx + '/rx/ViewPrintDrugProfile2?ids=' + ids.join(','), 'PrintDrugProfile');
    	} else {
                    popupWindow(720, 700, ctx + '/rx/ViewPrintDrugProfile2', 'PrintDrugProfile');
    	}
    }
    
</script>
      <style media="screen">
        #Layer1 {
          position: absolute;
          left: 130px;
          top: 50px;
          width: 350px;
          height: auto;
          visibility: hidden;
          z-index: 1;
          background-color: white;
          border: 2px solid grey;
          box-shadow: 0 0 10px rgba(0, 0, 0, 0.1);
        }

        .hiddenLayer {
          width: 100%;
          padding: 2px 10px 10px 10px;
          box-sizing: border-box;
        }

        .wcblayerTitle {
          width: 40%;
          padding-left: 20px;
          font-weight: bold;
          background-color: #f2f2f2;
          text-align: center;
        }

        .wcblayerContent {
          padding-left: 20px;

        }
        #statusDisplay, #drugrefHeaderMetadata:not([hidden]) {
          font-size: x-small;
          display: flex;
          flex-direction: row;
          justify-content: flex-end;
          gap:5px;

        }
        #statusDisplay label{
          font-weight: bold;
        }

      </style>
        <style media="print">
                   noprint{
                       display:none;
                   }
                   justforprint{
                       float:left;
                   }
        </style>
      <title>Rx-<carlos:encode value='<%= patient.getSurname() %>' context="html"/></title>
    </head>

    <%
        boolean showall = false;

		if (request.getParameter("show") != null) if (request.getParameter("show").equals("all")) showall = true;
    %>



    <body onload="iterateStash();rxPageSizeSelect();checkReRxLongTerm();load()" class="yui-skin-sam">

    <div id="searchDrug3Wrapper">
    <%=WebUtils.popErrorAndInfoMessagesAsHtml(session)%>
        <table id="AutoNumber1">
            <%@ include file="TopLinks2.jspf" %><!-- Row On included here-->
            <tr>
                <td height="100%" ><%@ include file="SideLinksEditFavorites2.jsp"%></td>
                <td style="padding-right:15px;"><!--Column Two Row Two-->

                    <div class="floatingWindow" id="reRxConfirmBox">
                        <p style="margin-bottom: 12px; font-size: 11px; text-align: end">
                            <fmt:message key="SearchDrug.msgReRxConfirmPrefix"/> <span style="font-weight: bold" id="selectedCount">0</span> <fmt:message key="SearchDrug.msgReRxConfirmSuffix"/>
                        </p>
                        <div style="display: flex; gap: 10px; justify-content: flex-end;">
                            <input type="button" name="cancel" class="ControlPushButton" value="<fmt:message key="SearchDrug.msgCancel"/>"
                                   onclick="cancelAndClearSelection()" title="<fmt:message key="SearchDrug.msgCancel"/>">
                            <input type="button" name="stage" class="ControlPushButton" value="<fmt:message key="SearchDrug.msgStageMedication"/>"
                                   onclick="stageSelectedReRxMedications()" title="<fmt:message key="SearchDrug.msgStageMedications"/>">
                        </div>
                    </div>

                    <table style="border-collapse: collapse">
                        <tr id="medicationManagementRow">
                            <td>
							<%if(hasRxWriteAccess) {%>
                                <form action="${pageContext.request.contextPath}/rx/searchDrug"  onsubmit="return checkEnterSendRx();" style="display: inline; margin-bottom:0;" id="drugForm" name="drugForm" method="post">
                                    <input type="hidden" property="demographicNo" value="<%=Integer.toString(patient.getDemographicNo())%>" />
                                    <table>
                                        <tr id="prescriptionStageRow">
                                            <td colspan="2">

                                                <%-- Standing recovery notice, filled by showRxRecoveryNotice(): after a save
                                                     this page can no longer settle, it says what happened and offers the way on
                                                     (reopen the page, or open the saved prescription) instead of leaving every
                                                     further Save and Remove refused. Outside the stage set, which hides when empty. --%>
                                                <div id="rxRecoveryNotice" class="alert alert-warning" role="alert" style="display:none">
                                                    <button type="button" class="btn-close float-end" aria-label="<fmt:message key="global.btnClose"/>" onclick="document.getElementById('rxRecoveryNotice').style.display='none';"></button>
                                                    <p id="rxRecoveryMessage" style="margin-bottom:.5rem;"></p>
                                                    <button type="button" id="rxRecoveryOpenSaved" class="btn btn-secondary btn-sm" style="display:none"><fmt:message key="SearchDrug.recovery.btnOpenSaved"/></button>
                                                    <button type="button" id="rxRecoveryReopen" class="btn btn-primary btn-sm" onclick="reopenRxPage();"><fmt:message key="SearchDrug.recovery.btnReopen"/></button>
                                                </div>

                                                <div id="prescriptionStageSet" style="display:none">
                                                    <fmt:message key="SearchDrug.checks.timeout" var="checks_timeout"/>
                                                    <fmt:message key="SearchDrug.checks.changed" var="checks_changed"/>
                                                    <fmt:message key="SearchDrug.checks.review" var="checks_review"/>
                                                    <fmt:message key="SearchDrug.checks.waiting" var="checks_waiting"/>
                                                    <output id="rxSaveStatus" hidden aria-live="polite" class="fw-bold text-dark"
                                                        data-waiting="${carlos:forHtmlAttribute(checks_waiting)}"
                                                        data-review="${carlos:forHtmlAttribute(checks_review)}"
                                                        data-changed="${carlos:forHtmlAttribute(checks_changed)}"
                                                        data-timeout="${carlos:forHtmlAttribute(checks_timeout)}"></output>

                                                    <fmt:message key="SearchDrug.interactions.pending" var="interaction_pending"/>
                                                    <fmt:message key="SearchDrug.interactions.off" var="interaction_off"/>
                                                    <fmt:message key="SearchDrug.interactions.medium" var="interaction_medium"/>
                                                    <fmt:message key="SearchDrug.interactions.high" var="interaction_high"/>
                                                    <fmt:message key="SearchDrug.interactions.clinic" var="interaction_clinic"/>
                                                    <fmt:message key="SearchDrug.interactions.prescriber" var="interaction_prescriber"/>
                                                    <fmt:message key="SearchDrug.interactions.patient" var="interaction_patient"/>
                                                    <fmt:message key="SearchDrug.interactions.uncheckedCurrent" var="interaction_uncheckedCurrent"/>
                                                    <fmt:message key="SearchDrug.interactions.unnamed" var="interaction_unnamed"/>
                                                    <output id="interactingDrugErrorMsg" style="display:none;color:#856404;font-weight:bold;"
                                                            data-pending="${carlos:forHtmlAttribute(interaction_pending)}"
                                                            data-off="${carlos:forHtmlAttribute(interaction_off)}"
                                                            data-medium="${carlos:forHtmlAttribute(interaction_medium)}"
                                                            data-high="${carlos:forHtmlAttribute(interaction_high)}"
                                                            data-clinic="${carlos:forHtmlAttribute(interaction_clinic)}"
                                                            data-prescriber="${carlos:forHtmlAttribute(interaction_prescriber)}"
                                                            data-patient="${carlos:forHtmlAttribute(interaction_patient)}"
                                                            data-unchecked-current="${carlos:forHtmlAttribute(interaction_uncheckedCurrent)}"
                                                            data-unnamed="${carlos:forHtmlAttribute(interaction_unnamed)}"></output>

                                                    <div id="rxText"></div>
                                                        <%-- Prescriptions are staged here via the prescribe.jsp widget --%>

                                                    <%-- Named so the save posts its patient: the server refuses a save that does not name the window's patient (#3875). --%>
                                                    <input type="hidden" name="demographicNo" value="<%=patient.getDemographicNo()%>"/>

                                                </div>
                                                <input type="hidden" id="rxPharmacyId" name="rxPharmacyId" value="" />

                                            </td>
                                        </tr>
                                        <tr id="searchPrescriptionRow">
                                            <td>
                                                <div id="searchDrugSet">
                                                    <div id="searchDrugAutocompleteSet" style="display: flex; align-items: center; gap: 8px; margin-bottom: 8px;">
                                                        <label for="searchString" style="white-space: nowrap; margin: 0;"><fmt:message key="SearchDrug.drugSearchTextBox"  /></label>
                                                        <input type="text" class="ui-widget-content" id="searchString" name="searchString" autocomplete="off" style="border: 1px solid #000;">
                                                        <div id="autocomplete_choices"></div>
                                                    </div>
                                                    <div id="advanceSearchParameters">
                                                        <fieldset id="drugCategorySet">
                                                            <input type="radio" id="allCategories" name="method"
                                                                   value="searchAllCategories" class="trigger"
                                                                   checked="checked"/>
                                                            <label for="allCategories"><fmt:message key="SearchDrug.drugCategory.all"/></label>

                                                            <input type="radio" id="brandName" name="method"
                                                                   value="searchBrandName" class="trigger" disabled/>
                                                            <label for="brandName"><fmt:message key="SearchDrug.drugCategory.brand"/></label>

                                                            <input type="radio" id="genericName" name="method"
                                                                   value="searchGenericName" class="trigger" disabled/>
                                                            <label for="genericName"><fmt:message key="SearchDrug.drugCategory.ingredient"/></label>

                                                            <input type="radio" id="naturalRemedy" name="method"
                                                                   disabled="disabled"
                                                                   value="searchNaturalRemedy" class="trigger" />
                                                            <label for="naturalRemedy"><fmt:message key="SearchDrug.drugCategory.natural"/></label>
                                                        </fieldset>
                                                        <fieldset id="searchParamSet">
                                                            <%-- The default is deliberately "Any" (wildcard=false: each word matched
                                                                 anywhere, so "ramip 10" finds RAMIPRIL 10MG). "Exact" (wildcard=true)
                                                                 anchors the query to the start of the drug name. A prior label/i18n
                                                                 rework left checked on the Exact radio, regressing partial-name
                                                                 searches. --%>
                                                            <input type="radio" id="wildCardRight" name="wildcard"
                                                                   value="true" />
                                                            <label title="<fmt:message key="SearchDrug.searchParam.exactTitle"/>"
                                                                   for="wildCardRight"><fmt:message key="SearchDrug.searchParam.exact"/></label>

                                                            <input type="radio" id="wildCardBoth" name="wildcard"
                                                                   value="false" checked="checked" />
                                                            <label title="<fmt:message key="SearchDrug.searchParam.anyTitle"/>"
                                                                   for="wildCardBoth"><fmt:message key="SearchDrug.searchParam.any"/></label>
                                                        </fieldset>
                                                    </div>
                                                </div>
                                                <span id="indicator1" style="display: none"> <!--img src="/images/spinner.gif" alt="Working..." --></span>
                                            </td>
                                            <td>
                                                <div id="searchDrugsButtonSet">
                                                    <input type="button" name="search" class="btn btn-secondary btn-sm"  value="<fmt:message key="SearchDrug.msgSearch"/>" onclick="popupRxSearchWindow();" title="<fmt:message key="SearchDrug.help.Search"/>">
                                                    <input id="customDrug" type="button" class="btn btn-secondary btn-sm" onclick="customWarning2();" value="<fmt:message key="SearchDrug.msgCustomDrugRx3"/>" title="<fmt:message key="SearchDrug.help.CustomDrug"/>" />
                                                    <input id="customNote" type="button" class="btn btn-secondary btn-sm"  onclick="customNoteWarning();" value="<fmt:message key="SearchDrug.msgNoteRx3"/>" title="<fmt:message key="SearchDrug.help.CustomNote"/>"/>
                                                    <input id="reset" type="button" class="btn btn-secondary btn-sm" title="<fmt:message key="SearchDrug.help.clearPending"/>"   onclick="resetStash();" value="<fmt:message key="SearchDrug.msgResetPrescriptionRx3"/>"/>
                                                    <%if (CarlosProperties.getInstance().hasProperty("ONTARIO_MD_INCOMINGREQUESTOR")) {%>
                                                    <a href="javascript:goOMD();" title="<fmt:message key="SearchDrug.help.OMD"/>"><fmt:message key="SearchDrug.msgOMDLookup"/></a>
                                                    <%}%>
                                                    <security:oscarSec roleName="<%=roleName2$%>" objectName="_rx" rights="x">
                                                    <input id="saveButton" type="button"  class="btn btn-primary btn-sm" onpointerdown="keepQuantityFocusedUntilSaveClick(event)" onclick="this.focus(); updateSaveAllDrugsPrintCheckContinue();" value="<fmt:message key="SearchDrug.msgSaveAndPrint"/>" title="<fmt:message key="SearchDrug.help.SaveAndPrint"/>" />
                                                    </security:oscarSec>
                                                    <input id="saveOnlyButton" type="button"  class="btn btn-secondary btn-sm" onpointerdown="keepQuantityFocusedUntilSaveClick(event)" onclick="this.focus(); updateSaveAllDrugsCheckContinue();" value="<fmt:message key="SearchDrug.msgSaveOnly"/>" title="<fmt:message key="SearchDrug.help.Save"/>"/>
                                                </div>
                                            </td>

                                        </tr>
                                    </table>

                                </form>
                                <div id="previewForm" style="display:none;"></div>
                                <%} %>
                            </td>
                        </tr>
						<tr id="patientDrugListRow"><!--put this left-->
                            <td>
                                    <table><!--drug profile, view and listdrugs.jsp-->
                                        <tr>
                                            <td>
                                                <div class="DivContentSectionHead">
                                                    <fmt:message key="SearchDrug.section2Title" />
                                                    &nbsp;
                                                    <a href="javascript:void(0)" onClick="printDrugProfile();"><fmt:message key="SearchDrug.Print"/></a>
                                                    &nbsp;
													<%if(hasRxWriteAccess) {%>
                                                    <a href="#" onclick="var rp=document.getElementById('reprint');rp.style.display=(rp.style.display==='none')?'':'none';return false;"><fmt:message key="SearchDrug.Reprint"/></a>
                                                    &nbsp;
                                                    <a href="javascript:void(0);" id="cmdRePrescribe" onclick="RePrescribeLongTerm();" style="width: 200px" ><fmt:message key="SearchDrug.msgReprescribeLongTermMed"/></a>
                                                    &nbsp;
													<% } %>
                                                    <a href="javascript:popupWindow(720,920, ctx + '/rx/ViewChartDrugProfile?demographic_no=<%=demoNo%>','PrintDrugProfile2')"><fmt:message key="SearchDrug.timelineDrugProfile"/></a>
                                                    <oscar:oscarPropertiesCheck property="billregion" value="ON"><span id="dhdrRxLinks" hidden></span></oscar:oscarPropertiesCheck>
                                                    &nbsp;
                                                    &nbsp;&nbsp;
                                                </div>

                                            </td>
                                        </tr>
                                        <tr>
                                            <td style="height: 150px; overflow: auto; border: thin solid #DCDCDC; display: none;" id="reprint">


                        <% for (int i = 0; prescribedDrugs.length > i; i++) {
                            RxPrescriptionData.Prescription drug =  prescribedDrugs[i];
                        %>

                                                    <%
                            if (drug.getScript_no() != null && script_no.equals(drug.getScript_no())) {
                                                    %>


                                                    <div style="text-indent: 5px">
                                                    <a href="javascript:void(0);" onclick="reprint2('<%=drug.getScript_no()%>')">
                                                        <carlos:encode value='<%= drug.getRxDisplay() %>'/>
                                                    </a>
                                                    </div>

                                                    <%
                            } else {

                                         if(i != 0) { %>
                                            </div> <!-- closes the reprintRxItem wrapper -->
                                        <%}%>
                                                    <div class="reprintRxItem">
                                                        <div class="reprintRxItemHeading">
                                                            <div>
                                                            <%@ include file="/WEB-INF/jspf/rx-script-entered-date.jspf" %>
                                                            </div>
                                                            <div>
                                                            <a href="javascript:void(0)" onclick="showPreviousPrints(<%=drug.getScript_no() %>);return false;">
                                                            <%=drug.getNumPrints()%>&nbsp;Print(s)
                                                            </a>
                                                            </div>
                                                        </div>
                                                        <div style="text-indent: 5px">
                                                        <a href="javascript:void(0);" onclick="reprint2('<%=drug.getScript_no()%>')"><carlos:encode value='<%= drug.getRxDisplay() %>'/></a>
                                                        </div>


                            <%} %>

                            <% script_no = drug.getScript_no() == null ? "" : drug.getScript_no();
							if(prescribedDrugs.length == i+1) { %>
                                    </div> <!-- closes the LAST reprintRxItem wrapper -->
                            <%}}%>


                                            </td>
                                        </tr>
                                        <tr><!--move this left-->
                                            <td>
                                                <table>
                                                    <tr>
                                                        <td>
                                                            <table class="legend">
                                                                    <tr>
                                                                        <td style="text-align: left; width:100px;">
                                                                            <a href="#"  title="<fmt:message key="provider.rxChangeProfileViewMessage"/>"
                                                                            	onclick="popupPage(230,860,'${carlos:forJavaScriptAttribute(ctx)}/setProviderStaleDate?method=viewRxProfileView'); return false;" style="color:red;text-decoration:none" >
                                                                            	<fmt:message key="provider.rxChangeProfileView"/>
                                                                            </a>
                                                                        </td>

																	    <td>

																	       <table class="legend_items" align="left">
																			<tr>
																				<%if(show_current){%>
																				<td >
                                                                                    <a href="javascript:void(0);" onclick="selectDrugProfile('current', this);"
		                                                                            	id="selected_default" style="color:#000000; text-decoration: none;"
		                                                                            	TITLE="<fmt:message key='SearchDrug.msgShowCurrentDesc'/>">
		                                                                            	<fmt:message key="SearchDrug.msgShowCurrent"/>
		                                                                            </a>
	                                                                            </td>
																				<%}if(show_all){%>
	                                                                            <td >
                                                                                    <a href="javascript:void(0);" onclick="selectDrugProfile('all', this);"
																						Title="<fmt:message key='SearchDrug.msgShowAllDesc'/>">
																						<fmt:message key="SearchDrug.msgShowAll"/>
																					</a>
	                                                                            </td>
																				<%}if(active){%>
																				<td >
                                                                                    <a href="javascript:void(0);" onclick="selectDrugProfile('active', this);"
																						TITLE="<fmt:message key='SearchDrug.msgActiveDesc'/>">
																						<fmt:message key="SearchDrug.msgActive"/>
																					</a>
	                                                                            </td>
																				<%}if(inactive){%>
																				<td >
                                                                                    <a href="javascript:void(0);" onclick="selectDrugProfile('inactive', this);"
																						TITLE="<fmt:message key='SearchDrug.msgInactiveDesc'/>">
																						<fmt:message key="SearchDrug.msgInactive"/>
																					</a>
	                                                                            </td>
																				<%} if(!CarlosProperties.getInstance().getProperty("rx.profile_legend.hide","false").equals("true")) {

																				if(longterm_acute){%>
																				<td >
                                                                                    <a href="javascript:void(0);" onclick="selectDrugProfile('longTermAcute', this);"
                                                                                   TITLE="<fmt:message key='SearchDrug.msgLongTermAcuteDesc'/>">
                                                                                    <fmt:message key="SearchDrug.msgLongTermAcute"/>
																					</a>
	                                                                            </td>
																				<%}if(longterm_acute_inactive_external){%>
																				<td >
                                                                                    <a href="javascript:void(0);" onclick="selectDrugProfile('combined', this);"
                                                                                   TITLE="<fmt:message key='SearchDrug.msgLongTermAcuteInactiveExternalDesc'/>">
                                                                                    <fmt:message key="SearchDrug.msgLongTermAcuteInactiveExternal"/>
																					</a>
	                                                                            </td>
																				<%}
																				}
																				%>
																			</tr>
																			</table>

																			</td>

                                                                    </tr>
                                                                </table>

                                                            <div id="drugProfile" ></div>

                                                            <div id="themeLegend">
                                                                <a href="javascript:void(0);" class="currentDrug"><fmt:message key="SearchDrug.legend.currentDrug"/></a> |
                                                                <%if(!CarlosProperties.getInstance().getProperty("rx.delete_drug.hide","false").equals("true")) {%>
                                                                <a href="javascript:void(0);" class="archivedDrug"><fmt:message key="SearchDrug.legend.archivedDrug"/></a> |
                                                                <%} %>
                                                                <a href="javascript:void(0);" class="expireInReference"><fmt:message key="SearchDrug.legend.expireInReference"/></a> |
                                                                <a href="javascript:void(0);" class="expiredDrug"><fmt:message key="SearchDrug.legend.expiredDrug"/></a> |
                                                                <a href="javascript:void(0);" class="longTermMed"><fmt:message key="SearchDrug.legend.longTermMed"/></a> |
                                                                <a href="javascript:void(0);" class="discontinued"><fmt:message key="SearchDrug.legend.discontinued"/></a> |
                                                                <a href="javascript:void(0);" class="external"><fmt:message key="SearchDrug.legend.external"/></a>
                                                            </div>

                                                            <%-- Re-prescribing stages drugs, so rx/rePrescribe is POST-only (#3908); the input needs a
                                                                     name to be submitted at all. --%>
                                                            <form action="${pageContext.request.contextPath}/rx/rePrescribe" method="post">
                                                                <input type="hidden" name="drugList" />
                                                                <input type="hidden" name="method">
                                                        </form> <br>
                                                        <form action="${pageContext.request.contextPath}/rx/deleteRx" method="post">
                                                            <input type="hidden" name="drugList" id="drugList"/>
                                                            <%-- rx.js Delete() submits this form programmatically, which the
                                                                 rx-patient-context submit listener never sees; archiving
                                                                 requires the explicitly named patient (#3875). --%>
                                                            <input type="hidden" name="demographicNo" value="<%= demoNo %>"/>
                                                        </form></td>

                                                    </tr>
                                                </table>
                                            </td>
                                        </tr>
                                    </table>
                                    <table><!--drug profile, view and listdrugs.jsp-->
                                        <tr>
                                            <td>
                                                <div class="DivContentSectionHead">
                                                <fmt:message key="SearchDrug.otherMedications"/>
                                             </div>
                                            </td>
                                        </tr>
                                        <tr>
                                        	<td>
                                        	<table class="sortable" id="OMedsTabls" width="50%" border="0" cellpadding="3">
                                        		<tr>
                                        			<th align="left"><fmt:message key="SearchDrug.OMeds.dateEntered"/></th>
                                        			<th align="left"><fmt:message key="SearchDrug.OMeds.medication"/></th>
                                        		</tr>
                                        		 <%
                                        		// java.text.SimpleDateFormat formatter = new java.text.SimpleDateFormat("yyyy-MM-dd");
                                     			
                                			for(CaseManagementNote note:notes) {
                            				if (!note.isLocked() && !note.isArchived()) {
                            					String str = note.getNote();
                            					%>
                            						<tr>
                            							<td><%=formatter.format(note.getCreate_date()) %></td>
                                                    <td><carlos:encode value='<%= str %>' context="html"/>
                                                    </td>
                            						</tr>
                            					<% 
                            				}
                            			}
                            			 %>
                            			 
                                        	</table>
                                        	</td>
                                        </tr>
                                    </table>

                            </div>
                            </td>
                        </tr>
                    </table>
                    <%-- End List Drugs Prescribed --%>

            </td>
            </tr>
        </table>




<div id="dragifm" style="top:0px;left:0px;"></div>
    <div id="discontinueUI" style="display:none" role="dialog" aria-labelledby="discontinueHeading">
        <h3 id="discontinueHeading"><fmt:message key="SearchDrug.discontinue.heading"/> <span id="disDrug"></span></h3>
        <input type="hidden" name="disDrugId" id="disDrugId"/>
        <label for="disReason"><fmt:message key="oscarRx.discontinuedReason.msgReason"/>
            <span id="disReasonRequired" role="alert" class="text-danger ms-2" hidden><fmt:message key="SearchDrug.discontinue.reasonRequired"/></span>
        </label>
        <select name="disReason" id="disReason" required onchange="document.getElementById('disReasonRequired').hidden=true;">
            <option value=""><fmt:message key="SearchDrug.discontinue.chooseReason"/></option>
            <option value="adverseReaction"><fmt:message key="oscarRx.discontinuedReason.AdverseReaction"/></option>
            <option value="allergy"><fmt:message key="oscarRx.discontinuedReason.Allergy"/></option>
            <option value="cost"><fmt:message key="oscarRx.discontinuedReason.Cost"/></option>
            <option value="discontinuedByAnotherPhysician"><fmt:message key="oscarRx.discontinuedReason.DiscontinuedByAnotherPhysician"/></option>
            <option value="doseChange"><fmt:message key="oscarRx.discontinuedReason.DoseChange"/></option>
            <option value="drugInteraction"><fmt:message key="oscarRx.discontinuedReason.DrugInteraction"/></option>
            <option value="increasedRiskBenefitRatio"><fmt:message key="oscarRx.discontinuedReason.IncreasedRiskBenefitRatio"/></option>
            <option value="ineffectiveTreatment"><fmt:message key="oscarRx.discontinuedReason.IneffectiveTreatment"/></option>
            <option value="newScientificEvidence"><fmt:message key="oscarRx.discontinuedReason.NewScientificEvidence"/></option>
            <option value="noLongerNecessary"><fmt:message key="oscarRx.discontinuedReason.NoLongerNecessary"/></option>
            <option value="enteredInError"><fmt:message key="oscarRx.discontinuedReason.EnteredInError"/></option>
            <option value="patientRequest"><fmt:message key="oscarRx.discontinuedReason.PatientRequest"/></option>
            <option value="prescribingError"><fmt:message key="oscarRx.discontinuedReason.PrescribingError"/></option>
            <option value="simplifyingTreatment"><fmt:message key="oscarRx.discontinuedReason.SimplifyingTreatment"/></option>
            <option value="unknown"><fmt:message key="oscarRx.discontinuedReason.Unknown"/></option>

            <option value="other"><fmt:message key="oscarRx.discontinuedReason.Other"/></option>
        </select>
        <label for="disComment"><fmt:message key="oscarRx.discontinuedReason.msgComment"/></label>
        <textarea id="disComment" rows="3" cols="45"></textarea>
        <p id="discontinueChanged" role="alert" hidden><fmt:message key="SearchDrug.discontinue.changed"/></p>
        <input type="button" onclick="document.getElementById('discontinueUI').style.display='none';" value="<fmt:message key="SearchDrug.discontinue.cancel"/>"/>
        <input type="button" onclick="Discontinue2(document.getElementById('disDrugId').value,document.getElementById('disReason').value,document.getElementById('disComment').value,document.getElementById('disDrug').textContent);" value="<fmt:message key="SearchDrug.discontinue.action"/>"/>

    </div>

<%
                        if (pharmacyList != null) {
%>

<div id="Layer1"><!--  This should be changed to automagically fill if this changes often -->

    <table class="hiddenLayer">
        <tr>
            <td>&nbsp;</td>
            <td align="right"><a href="javascript: function myFunction() {return false; }" onclick="hidepic('Layer1');" style="text-decoration: none;"><img src='${carlos:forHtmlAttribute(ctx)}/images/close.png' border="0"></a></td>
        </tr>

        <tr>
                <td class="wcblayerTitle"><fmt:message key="SearchDrug.pharmacy.msgName"/></td>
            <td class="wcblayerContent" id="pharmacyName"></td>
        </tr>

        <tr>
                <td class="wcblayerTitle"><fmt:message key="SearchDrug.pharmacy.msgAddress"/></td>
            <td class="wcblayerContent" id="pharmacyAddress"></td>
        </tr>
        <tr>
                <td class="wcblayerTitle"><fmt:message key="SearchDrug.pharmacy.msgCity"/></td>
            <td class="wcblayerContent" id="pharmacyCity"></td>
        </tr>

        <tr>
                <td class="wcblayerTitle"><fmt:message key="SearchDrug.pharmacy.msgProvince"/></td>
            <td class="wcblayerContent" id="pharmacyProvince"></td>
        </tr>
        <tr>
                <td class="wcblayerTitle"><fmt:message key="SearchDrug.pharmacy.msgPostalCode"/></td>
            <td class="wcblayerContent" id="pharmacyPostalCode"></td>
        </tr>
        <tr>
                <td class="wcblayerTitle"><fmt:message key="SearchDrug.pharmacy.msgPhone1"/></td>
            <td class="wcblayerContent"  id="pharmacyPhone1"></td>
        </tr>
        <tr>
                <td class="wcblayerTitle"><fmt:message key="SearchDrug.pharmacy.msgPhone2"/></td>
            <td class="wcblayerContent" id="pharmacyPhone2"></td>
        </tr>
        <tr>
                <td class="wcblayerTitle"><fmt:message key="SearchDrug.pharmacy.msgFax"/></td>
            <td class="wcblayerContent" id="pharmacyFax"></td>
        </tr>
        <tr>
                <td class="wcblayerTitle"><fmt:message key="SearchDrug.pharmacy.msgEmail"/></td>
            <td class="wcblayerContent"  id="pharmacyEmail"></td>
        </tr>
        <tr>
                <td class="wcblayerTitle"><fmt:message key="SearchDrug.pharmacy.msgNotes"/></td>
            <td class="wcblayerContent"  id="pharmacyNotes"></td>
        </tr>
    </table>

</div>

<%
                        }
%>

<%-- Bootstrap 5 Modal (replaces LightWindow) --%>
<div class="modal fade" id="carlosModal" tabindex="-1" aria-labelledby="carlosModalLabel" aria-hidden="true">
    <div class="modal-dialog modal-lg">
        <div class="modal-content">
            <div class="modal-header">
                <h5 class="modal-title" id="carlosModalLabel">Prescription</h5>
                <button type="button" class="btn-close" data-bs-dismiss="modal" aria-label="Close"></button>
            </div>
            <div class="modal-body" id="carlosModalBody"></div>
            <div class="modal-footer">
                <button type="button" id="carlosModalCloseBtn" class="btn btn-sm btn-secondary" data-bs-dismiss="modal">Close</button>
            </div>
        </div>
    </div>
</div>

<script type="text/javascript">
        <fmt:message key="SearchDrug.js.reviewTreatmentType" var="msg_reviewTreatmentType"/>
        function changeLt(element, drugId) {
            if (confirm('<fmt:message key="oscarRx.Prescription.changeDrugLongTermConfirm"/>') === true) {
            const data = "ltDrugId=" + encodeURIComponent(drugId) + "&isLongTerm=" + element.checked
                + "&originalVersion=" + encodeURIComponent(element.dataset.version) + "&rand=" + Math.floor(Math.random() * 10001);
            const url = ctx + "/rx/WriteScript?parameterValue=updateLongTermStatus";
            CarlosAjax.request(url, {
                method: 'post',
                parameters: data,
                ...(typeof afterRxChecks === 'function' && afterRxChecks.profileChangeOptions()),
                onSuccess: function (transport) {
                    var json = null;
                    try { json = JSON.parse(transport.responseText); } catch(e) { checkboxRevertStatus(element); return; }
                    if (json != null && (json.success === 'true' || json.success === true)) {
                        refreshDrugProfile();
                    } else {
                        checkboxRevertStatus(element);
                        if (json?.error === 'TREATMENT_TYPE_REQUIRES_REVIEW') alert('${carlos:forJavaScript(msg_reviewTreatmentType)}');
                    }
                },
                onFailure: function (transport) {
                    checkboxRevertStatus(element);
                    if (transport && transport.status === 409) {
                        refreshDrugProfile();
                        alert(jsMsg.longTermConflict);
                    }
                }
            });
            } else {
                checkboxRevertStatus(element);
            }
        }

    function checkboxRevertStatus(checkbox) {
        setTimeout(function () {
            checkbox.checked = !checkbox.checked;
        }, 500);
    }

    function checkReRxLongTerm(){
        var url=window.location.href;
        var match=url.indexOf('ltm=true');
        if(match>-1){
            RePrescribeLongTerm();
        }
    }
    function changeContainerHeight(ele){
        var ss=document.getElementById('searchString').value;
        ss=ss.trim();
        if(ss.length==0)
            document.getElementById('autocomplete_choices').style.height='0%';
        else
            document.getElementById('autocomplete_choices').style.height='100%';
    }
    function addInstruction(content,randomId){
        var instrEl = document.getElementById('instructions_'+randomId);
        instrEl.value=content;
        if (typeof RxInputValidation !== 'undefined' && typeof RxInputValidation.showDoseNotation === 'function') {
            RxInputValidation.showDoseNotation(instrEl, 'rxDoseNotation_' + randomId);
        }
        parseIntr(instrEl);
    }
    function addSpecialInstruction(content,randomId){
                var siEl = document.getElementById('siAutoComplete_'+randomId);
                if(siEl.style.display === 'none' || getComputedStyle(siEl).display === 'none'){
                  siEl.style.display = '';
                  siEl.classList.remove('carlos-collapsed');
                }
                document.getElementById('siInput_'+randomId).value=content;
                updateProperty('siInput_' + randomId);
   }
   function hideMedHistory(){
       mb.hide();
   }
   var modalBox=function(){
       this.show=function(randomId, displaySRC, H){
           if(!document.getElementById("xmaskframe")){
               var divFram=document.createElement('iframe');
               divFram.setAttribute("id","xmaskframe");
               divFram.setAttribute("name","xmaskframe");
               //divFram.setAttribute("src","/rx/ViewDisplayMedHistory?randomId="+randomId);
               divFram.setAttribute("allowtransparency","false");
               document.body.appendChild(divFram);
               var divSty=document.getElementById("xmaskframe").style;
               divSty.position="fixed";
               divSty.top="0px";
               divSty.right="0px";
               divSty.width="390px"
               //divSty.border="solid";
               divSty.backgroundColor="#F5F5F5";
               divSty.zIndex="45";
               //divSty.cursor="move";
           }
           this.waitifrm=document.getElementById("xmaskframe");

           // An iframe src is not tagged by rx-patient-context.js, so name the patient here (#3908).
           this.waitifrm.setAttribute("src",RxPatientContext.withPatient(displaySRC+"?randomId="+encodeURIComponent(randomId)));
           this.waitifrm.style.display="block";
           this.waitifrm.style.height=H;

           document.getElementById("dragifm").appendChild(this.waitifrm);
           document.getElementById('xmaskframe').style.display = '';
           document.getElementById('xmaskframe').classList.remove('carlos-fade-out');
       };
        this.hide=function()
            {
                var frame = document.getElementById('xmaskframe');
                if (frame) { frame.classList.add('carlos-fade-out'); setTimeout(function(){ frame.style.display = 'none'; }, 300); }

            };
    }
    var mb=new modalBox();
    function displayMedHistory(randomId){
           var data="randomId="+randomId;
           CarlosAjax.request(ctx + "/rx/WriteScript?parameterValue=listPreviousInstructions",
           {method: 'post',parameters:data,synchronous:true,onSuccess:function(transport){
                 mb.show(randomId, ctx + '/rx/ViewDisplayMedHistory', '200px');
                }});
    }

    function displayInstructions(randomId){
        // Reuse the existing previous-instructions modal because the old displayInstructions endpoint no longer exists.
        displayMedHistory(randomId);
    }

    function updateProperty(elementId){
         var randomId=elementId.split("_")[1];
         if(randomId!=null){
             var special = elementId === 'siInput_' + randomId;
             var url = ctx + "/rx/WriteScript" + (special ? "" : "?parameterValue=updateProperty");
             var el=document.getElementById(elementId);
             var data="";
             var value = el.value;
             // Only the field's latest edit decides its invalid state: a late answer to an older
             // request must not clear or set it over a newer edit, including one refused here.
             var version = (el.carlosPropertyVersion || 0) + 1;
             el.carlosPropertyVersion = version;
             var card = document.getElementById('set_' + randomId);
             if (card && card._rxCalculationConflict) return;
             if (/^(minimum|maximum)_/.test(elementId)) el._rxUnsentDose = false;
             if (card?._rxTypingProperties?.delete(elementId)) showRxCalculationState(card, randomId);
             var affectsCalculation = /^(method|route|frequency|minimum|maximum|duration|durationUnit|prnVal)_/.test(elementId);
             var startedDuringCalculation = Boolean(card && card._rxCalculationPending);
             if (card) {
                 card._rxPropertyVersions = card._rxPropertyVersions || {};
                 var propName = elementId.split('_')[0];
                 card._rxPropertyVersions[propName] = (card._rxPropertyVersions[propName] || 0) + 1;
                 if (startedDuringCalculation && affectsCalculation) {
                     card._rxNeedsReconciliation = true;
                 }
             }
             var hasPendingCalculationEdit = function () {
                 if (!card || !card._rxPendingPropertyEdits) return false;
                 return Object.keys(card._rxPendingPropertyEdits).some(function (id) {
                     return /^(method|route|frequency|minimum|maximum|duration|durationUnit|prnVal)_/.test(id);
                 });
             };
             // A Min/Max that is not a number is refused here, on the field, and the card keeps
             // its staged dose; the server refuses it too (400, never the old HTTP 500) (#5003).
             if (/^(minimum|maximum)_/.test(elementId) && !RxInputValidation.isDoseAmount(value, el.dataset.storedDose,
                        document.getElementById(elementId.replace(/^(minimum|maximum)/, bound => bound === 'minimum' ? 'maximum' : 'minimum'))?.dataset?.storedDose)) {
                 if (card && card._rxPendingPropertyEdits) delete card._rxPendingPropertyEdits[elementId];
                 if (card) {
                     card._rxFailedPropertyEdits = card._rxFailedPropertyEdits || {};
                     card._rxFailedPropertyEdits[propName] = true;
                 }
                 if (card && card._rxNeedsReconciliation && !card._rxBatchAcceptedCalculationEdit && !hasPendingCalculationEdit()) {
                     card._rxNeedsReconciliation = false;
                     if (typeof showRxCalculationState === 'function' && card._rxCalculationErrors) {
                         showRxCalculationState(card, randomId);
                     }
                 }
                 reportInvalidProperty(el, RxInputValidation.format(jsMsg.doseInvalid, value));
                 return;
             }
             if (startedDuringCalculation) {
                 // Wait for this window's calculation acknowledgement before sending a
                 // conditional edit; a synchronous XHR cannot run the pending callback.
                 card._rxPendingPropertyEdits = card._rxPendingPropertyEdits || {};
                 card._rxPendingPropertyEdits[elementId] = function () { updateProperty(elementId); };
                 return;
             }
             var revision = document.getElementById('draftRevision_' + randomId);
             var acknowledgement = document.getElementById('calculationAck_' + randomId);
             var ackValue = acknowledgement ? acknowledgement.value : '';
             if (card && Number.isInteger(card._rxObservedSequence)) {
                 var domAck = /^\d+$/.test(String(ackValue)) ? Number(ackValue) : -1;
                 if (card._rxObservedSequence > domAck) {
                     ackValue = String(card._rxObservedSequence);
                 }
             }
             data = special
                 ? "parameterValue=updateSpecialInstruction&randomId=" + encodeURIComponent(randomId) + "&specialInstruction=" + encodeURIComponent(value)
                 : "elementId=" + elementId + "&propertyValue=" + encodeURIComponent(value);
             data += "&draftRevision=" + encodeURIComponent(revision ? revision.value : '')
                 + "&calculationAck=" + encodeURIComponent(ackValue);
             data = data + "&rand="+Math.floor(Math.random()*10001);
             // Finish the card update before a Save click can submit the previous staged dose.
             CarlosAjax.request(url, {method: 'post',parameters:data,synchronous:true,
                 onSuccess: function (transport) {
                     var parsed = null;
                     if (transport && transport.responseJSON) {
                         parsed = transport.responseJSON;
                     } else if (transport && typeof transport.responseText === 'string' && transport.responseText.trim()) {
                         try {
                             parsed = JSON.parse(transport.responseText);
                         } catch (ignore) {}
                     }
                     // A corrected value was accepted: the field is no longer invalid.
                     if (el.carlosPropertyVersion === version && !el._rxUnsentDose && !card?._rxTypingProperties?.has(elementId)) {
                         if (special) el.defaultValue = value;
                         if (parsed && typeof parsed.restoredValue === 'string') {
                             el.value = parsed.restoredValue;
                             if (typeof RxInputValidation !== 'undefined' && typeof RxInputValidation.showDoseNotation === 'function') {
                                 RxInputValidation.showDoseNotation(el, 'rxDoseNotation_' + randomId);
                             }
                         }
                         if (/^(minimum|maximum)_/.test(elementId)) el.dataset.storedDose = el.value.trim();
                         el.removeAttribute('aria-invalid');
                         if (card && card._rxFailedPropertyEdits) delete card._rxFailedPropertyEdits[propName];
                         delete el._rxInvalidMessage;
                     }
                     // Apply server-clamped dose values (for example Min raising Max) before
                     // accepting the acknowledgement so Save matches the displayed card.
                     var syncDoseField = function (fieldName, doseText) {
                         if (typeof doseText !== 'string') return;
                         var fieldId = fieldName + '_' + randomId;
                         var targetEl = document.getElementById(fieldId);
                         if (!targetEl || targetEl._rxUnsentDose || card?._rxTypingProperties?.has(fieldId)) return;
                         if (targetEl === el && el.carlosPropertyVersion !== version) return;
                         if (targetEl !== el && (fieldName === 'duration' || fieldName === 'durationUnit')
                                 && card?._rxFailedPropertyEdits?.[fieldName]) return;
                         if (targetEl !== el && card && card._rxPendingPropertyEdits
                                 && Object.prototype.hasOwnProperty.call(card._rxPendingPropertyEdits, fieldId)) {
                             return;
                         }
                         targetEl.value = doseText;
                         if (fieldName === 'minimum' || fieldName === 'maximum') targetEl.dataset.storedDose = doseText;
                         if (typeof targetEl.removeAttribute === 'function') targetEl.removeAttribute('aria-invalid');
                         if (card && card._rxFailedPropertyEdits) delete card._rxFailedPropertyEdits[fieldName];
                         delete targetEl._rxInvalidMessage;
                         if ((fieldName === 'minimum' || fieldName === 'maximum') && typeof RxInputValidation !== 'undefined'
                                 && typeof RxInputValidation.showDoseNotation === 'function') {
                             RxInputValidation.showDoseNotation(targetEl, 'rxDoseNotation_' + randomId);
                         }
                     };
                     if (parsed) {
                         syncDoseField('minimum', parsed.takeMin);
                         syncDoseField('maximum', parsed.takeMax);
                         syncDoseField('duration', parsed.duration);
                         syncDoseField('durationUnit', parsed.durationUnit);
                         const courseEnd = document.getElementById('favoriteCourseEnd_' + randomId);
                         if (courseEnd && typeof parsed.favoriteEndDateRequired === 'boolean') {
                             courseEnd.hidden = !parsed.favoriteEndDateRequired;
                         }
                     }
                     var serverSequence = parsed && Number.isInteger(parsed.calculationSequence) ? parsed.calculationSequence : null;
                     if (serverSequence !== null) {
                         if (card) {
                             card._rxObservedSequence = Math.max(card._rxObservedSequence ?? -1, serverSequence);
                             card._rxSequence = Math.max(card._rxSequence ?? Number(card.dataset?.calculationSequence || 0), serverSequence);
                             if (card.dataset) card.dataset.calculationSequence = String(card._rxSequence);
                         }
                         if (!card || (!card._rxCalculationPending && !card._rxNeedsReconciliation && !card._rxDrainingPropertyEdits)) {
                             var ackEl = document.getElementById('calculationAck_' + randomId);
                             if (ackEl) ackEl.value = String(serverSequence);
                         }
                     }
                     // If an async calculation was already in flight, supersede it so its stale
                     // response cannot overwrite this newer edit and dependent fields stay aligned.
                     if (affectsCalculation && card && (card._rxCalculationPending || card._rxNeedsReconciliation)) {
                         if (card._rxDrainingPropertyEdits) {
                             card._rxBatchAcceptedCalculationEdit = true;
                         } else {
                             var qtyEl = document.getElementById('quantity_' + randomId);
                             card._rxNeedsReconciliation = false;
                             if (typeof updateQty === 'function' && qtyEl) {
                                 updateQty(qtyEl);
                             } else {
                                 var fallbackAck = document.getElementById('calculationAck_' + randomId);
                                 if (fallbackAck && Number.isInteger(card._rxObservedSequence)) {
                                     fallbackAck.value = String(card._rxObservedSequence);
                                 }
                                 if (typeof showRxCalculationState === 'function' && card._rxCalculationErrors) {
                                     showRxCalculationState(card, randomId);
                                 }
                             }
                         }
                     }
                 },
                 onFailure: function (transport) {
                     if (isStaleRxCalculationConflict(transport)) {
                         if (card) {
                             card._rxCalculation = null;
                             card._rxCalculationPending = false;
                             card._rxNeedsReconciliation = false;
                             card._rxDrainingPropertyEdits = false;
                             card._rxBatchAcceptedCalculationEdit = false;
                             card._rxPendingPropertyEdits = {};
                             card._rxFailedPropertyEdits = {};
                             card._rxCalculationConflict = true;
                             card._rxCalculationErrors = {};
                             showRxCalculationState(card, randomId);
                         }
                         return;
                     }
                     var error = transport && transport.responseJSON ? transport.responseJSON.error : null;
                     if (!error && transport && typeof transport.responseText === 'string' && transport.responseText.trim()) {
                         try {
                             error = JSON.parse(transport.responseText).error || null;
                         } catch (ignore) {}
                     }
                     var isValidationError = error === 'INVALID_RX_DOSE' || error === 'INVALID_RX_DOSE_RANGE'
                         || error === 'INVALID_RX_REPEATS' || error === 'INVALID_RX_DURATION';
                     if (el.carlosPropertyVersion === version) {
                         if (card) {
                             card._rxFailedPropertyEdits = card._rxFailedPropertyEdits || {};
                             card._rxFailedPropertyEdits[propName] = true;
                         }
                         if (!isValidationError) {
                             delete el._rxInvalidMessage;
                             el.setAttribute('aria-invalid', 'true');
                         }
                     }
                     if (affectsCalculation && card && card._rxNeedsReconciliation && !card._rxBatchAcceptedCalculationEdit && !hasPendingCalculationEdit()) {
                         card._rxNeedsReconciliation = false;
                         if (!isValidationError && !card._rxDrainingPropertyEdits
                                 && !card._rxCalculationPending && typeof updateQty === 'function') {
                             var retryQtyEl = document.getElementById('quantity_' + randomId);
                             if (retryQtyEl) updateQty(retryQtyEl);
                         } else if (typeof showRxCalculationState === 'function' && card._rxCalculationErrors) {
                             showRxCalculationState(card, randomId);
                         }
                     }
                     if (el.carlosPropertyVersion !== version && isValidationError) {
                         return;
                     }
                     if (error === 'INVALID_RX_DOSE') {
                         reportInvalidProperty(el, RxInputValidation.format(jsMsg.doseInvalid, value));
                     } else if (error === 'INVALID_RX_DOSE_RANGE') {
                         reportInvalidProperty(el, jsMsg.doseRangeInvalid);
                     } else if (error === 'INVALID_RX_DURATION') {
                         reportInvalidProperty(el, RxInputValidation.format(jsMsg.durationInvalid, value));
                     } else if (error === 'INVALID_RX_REPEATS') {
                         reportInvalidProperty(el, RxInputValidation.format(jsMsg.repeatsInvalid, value));
                     } else {
                         if (el.carlosPropertyVersion === version) {
                             delete el._rxInvalidMessage;
                             el.setAttribute('aria-invalid', 'true');
                         }
                         reportRefusedRequest(transport);
                     }
                 }});
         }
    }

    /**
     * The card's optional pick-up date/time (#5002). Clearing either is a valid choice and saves
     * as no pick-up, so a blank value raises nothing; checkDate.js's isValidDate/isValidTime
     * alerted on it, and quoted a regular expression instead of the entry. A non-blank value
     * that is not a real yyyy-mm-dd day / HH:MM time is named in the message and cleared, as
     * before, so it cannot be saved.
     */
    function checkPickupField(el, kind) {
        var result = kind === 'time' ? RxInputValidation.pickupTime(el.value) : RxInputValidation.pickupDate(el.value);
        el.value = result.value;
        if (!result.ok) {
            alert(RxInputValidation.format(kind === 'time' ? jsMsg.pickupTimeInvalid : jsMsg.pickupDateInvalid, result.value));
            el.value = '';
        }
    }

    /** Marks a card field whose value was refused and tells the prescriber how to correct it. */
    function reportInvalidProperty(el, message) {
        el._rxInvalidMessage = message;
        el.className = 'highlight';
        el.setAttribute('aria-invalid', 'true');
        alert(message);
    }

    /** A refused inline edit must be corrected before saving the older staged value. */
    function validateCardProperties() {
        // Enter or a programmatic Save can submit while this clinical text box still has focus.
        // Persist the edit through its dedicated POST before submitting the rest of the card.
        for (const input of document.querySelectorAll('#drugForm textarea[id^="siInput_"]')) {
            if (typeof input.defaultValue === 'string' && input.value !== input.defaultValue
                    && input.getAttribute('aria-invalid') !== 'true') updateProperty(input.id);
        }
        for (const input of document.querySelectorAll('#drugForm input[data-custom-note]')) {
            if (input.value !== (input._rxAcceptedName ?? input.defaultValue)) saveCustomName(input);
        }
        var calculating = document.querySelector('#drugForm [data-calculation-blocked]');
        if (calculating) {
            var status = calculating.querySelector('[data-calculation-status]');
            if (status && status.textContent) alert(status.textContent);
            return false;
        }
        var invalid = document.querySelector('#drugForm [aria-invalid="true"]');
        if (invalid) {
            var message = invalid._rxInvalidMessage;
            if (!message) {
                var value = invalid.value;
                if (/^(minimum|maximum)_/.test(invalid.id) && !RxInputValidation.isDoseAmount(value, invalid.dataset.storedDose,
                        document.getElementById(invalid.id.replace(/^(minimum|maximum)/, bound => bound === 'minimum' ? 'maximum' : 'minimum'))?.dataset?.storedDose)) {
                    message = RxInputValidation.format(jsMsg.doseInvalid, value);
                } else if (/^duration_/.test(invalid.id) && !/^\d{0,9}$/.test((value || '').trim())) {
                    message = RxInputValidation.format(jsMsg.durationInvalid, value);
                } else if (/^repeats_/.test(invalid.id) && !/^\d{0,9}$/.test((value || '').trim())) {
                    message = RxInputValidation.format(jsMsg.repeatsInvalid, value);
                } else {
                    message = jsMsg.requestRefused;
                }
            }
            reportInvalidProperty(invalid, message);
            if (typeof invalid.focus === 'function') invalid.focus();
            return false;
        }
        if (typeof document.querySelectorAll === 'function') {
            var cards = document.querySelectorAll('#drugForm [id^="set_"]');
            for (var i = 0; i < cards.length; i++) {
                var failed = cards[i]._rxFailedPropertyEdits;
                if (failed && Object.keys(failed).length > 0) {
                    alert(jsMsg.requestRefused);
                    return false;
                }
            }
        }
        return true;
    }
    function finishDoseOnEnter(event, field) {
        if (event.key === 'Enter' && !event.isComposing) {
            event.preventDefault();
            field.blur();
        }
    }
    function lookNonEdittable(elementId){
        document.getElementById(elementId).className='';
    }
    function lookEdittable(elementId){
        document.getElementById(elementId).className='highlight';
    }
    function setPrn(randomId){
        var prnEl=document.getElementById('prn_'+randomId);
        var prnStr=prnEl.textContent.trim();
        var prnStyle=prnEl.style.textDecoration || getComputedStyle(prnEl).textDecoration;
        if(prnStr=='prn' || prnStr=='PRN'|| prnStr=='Prn'){
            if(prnStyle.match("line-through")!=null){
                prnEl.style.textDecoration='none';
                document.getElementById('prnVal_'+randomId).value=true;
            }else{
                prnEl.style.textDecoration='line-through';
                document.getElementById('prnVal_'+randomId).value=false;
            }
        }
    }
    function updateMoreLess(elementId){
        var el=document.getElementById(elementId);
        if(el.textContent==='more')
            el.textContent='less';
        else
            el.textContent='more';
    }

    function changeDrugName(randomId, origDrugName) {
        const card = document.getElementById('set_' + randomId);
        const input = document.getElementById('drugName_' + randomId);
        if (!card || !input || card._rxCalculationConflict) return;
        if (card._rxCalculationPending) {
            card._rxPendingPropertyEdits = card._rxPendingPropertyEdits || {};
            card._rxPendingPropertyEdits[input.id] = () => changeDrugName(randomId, origDrugName);
            return;
        }
        if (!input.value.trim() || Array.from(input.value).length > 120 || !confirm(jsMsg.confirmChangeDrugName)) {
            input.value = origDrugName;
            return;
        }
        const ack = document.getElementById('calculationAck_' + randomId);
        const revision = document.getElementById('draftRevision_' + randomId);
        const sequence = Math.max(Number(ack.value), card._rxObservedSequence ?? -1);
        const data = new URLSearchParams({parameterValue: 'normalDrugSetCustom', randomId,
            customDrugName: input.value, draftRevision: revision.value, calculationAck: String(sequence)});
        const parent = card.parentNode;
        const next = card.nextSibling;
        card._rxCalculationPending = true;
        card._rxCalculationErrors = card._rxCalculationErrors || {};
        card.inert = true;
        showRxCalculationState(card, randomId);
        input.disabled = true;
        function restore(failure, stale) {
            if (!card.isConnected) parent.insertBefore(card, next?.isConnected ? next : null);
            card._rxCalculationPending = false;
            card.inert = false;
            input.disabled = false;
            input.value = origDrugName;
            if (stale) card._rxCalculationConflict = true;
            showRxCalculationState(card, randomId);
            reportRefusedRequest(failure);
        }
        CarlosAjax.updater({success: 'rxText'}, ctx + '/rx/WriteScript', {method: 'post',
            parameters: data.toString(), evalScripts: true, insertion: 'bottom',
            onFailure(transport) { restore(transport, isStaleRxCalculationConflict(transport)); },
            onSuccess(transport) {
                const fragment = new DOMParser().parseFromString(transport.responseText || '', 'text/html');
                const accepted = fragment.getElementById('calculationAck_' + randomId);
                const draft = fragment.getElementById('draftRevision_' + randomId);
                if (!fragment.getElementById(card.id) || !accepted || Number(accepted.value) !== sequence + 1
                        || !draft || draft.value !== revision.value) {
                    restore(transport, true);
                    throw new Error('Prescription card response could not be verified');
                }
                card.remove();
            },
            onComplete(transport) {
                if (transport.updateSucceeded) renderRxStage();
                else if (!card.isConnected) restore(transport, true);
            }
        });
    }
    function clearStashDisplay() {
        document.getElementById('rxText').textContent = '';
        document.querySelectorAll('input[id^="reRxCheckBox_"]').forEach(function (checkbox) {
            checkbox.checked = false;
        });
        selectedReRxIDs = [];
        updateReRxStageConfirmBoxVisibility();
        renderRxStage();
        document.getElementById('searchString').focus();
    }

    function resetStash() {
        var url = ctx + "/rx/deleteRx?parameterValue=clearStash";
        var data = "rand=" + Math.floor(Math.random()*10001);
        CarlosAjax.request(url, {
            method: 'post', parameters: data,
            onSuccess: clearStashDisplay,
            failureTimeoutMs: 15000, onComplete: afterRxChecks.beginRemoval(),
            onFailure: reportRefusedRemoval
        });
    }

			/*
			 * Re-iterates the medication stack on postback and load through a session rxSessionBean
			 * and action class. A portion of this code also persists parts of the medication in a local stack.
			 */
    function iterateStash(){
        var url=ctx + "/rx/WriteScript";
        var data="parameterValue=iterateStash&rand="+ Math.floor(Math.random()*10001);
        CarlosAjax.updater({success: 'rxText'},url, {method:'POST',parameters:data,
          requestHeaders: { 'Accept': 'application/json' },
          evalScripts:true,
					insertion: 'bottom', onSuccess: function (data) {
						// detect postback or page load.
						if (data.responseText) {
							renderRxStage();
						}

          },
          onFailure: reportRefusedRequest,
          onComplete: function (transport) {
              // Updater completes after inserting the existing cards. Starting favorite staging
              // earlier lets this response also include the new card and render it twice.
              if (transport.status >= 200 && transport.status < 300) checkFav();
          }
				});

			}

    function rxPageSizeSelect(){
               var ran_number=Math.round(Math.random()*1000000);
               var url=ctx + "/rx/GetRxPageSizeInfo?method=view";
               var params = "demographicNo=<%=demoNo%>&rand="+ran_number;  //hack to get around ie caching the page
               CarlosAjax.request(url, {method: 'post',parameters:params});
    }

    function reprint2(scriptNo){
        var data="scriptNo="+scriptNo + "&rand=" + Math.floor(Math.random()*10001);
        var url= ctx + "/rx/rePrescribe2?method=reprint2";
       CarlosAjax.request(url,
        {method: 'post',postBody:data,
            onSuccess:function(transport){
                popForm2(scriptNo);
            }, onFailure: reportRefusedRequest});
        return false;
    }


    /**
     * Removes one staged card from the server-side stash.
     *
     * @param randomId the card's stash random id (the <rand> in set_<rand>), NOT a drug id.
     *                 rx/rxStashDelete is POST-only; CarlosAjax adds the CSRF token.
     * @param draftRevision the rendered version that must still own this numeric stash key.
     */
    function deletePrescribe(randomId, draftRevision, onRemoved){
        var card = document.getElementById('set_' + randomId);
        var data="randomId="+encodeURIComponent(randomId)
            + "&draftRevision=" + encodeURIComponent(draftRevision);
        var url=ctx + "/rx/rxStashDelete";
        data += "&parameterValue=deletePrescribe";
        CarlosAjax.request(url, {method: 'post', parameters: data, onSuccess: function () {
            // The response can arrive after this page has rendered a newer draft with the same
            // key. Only remove the original element and run its ReRx callback for that version.
            if (!card || document.getElementById('set_' + randomId) !== card) return;
            var revision = card.querySelector('input[name="draftRevision_' + randomId + '"]');
            if (!revision || revision.value !== draftRevision) return;
            card.remove();
            if (onRemoved) onRemoved();
        }, onFailure: reportRefusedRemoval, failureTimeoutMs: 15000, onComplete: afterRxChecks.beginRemoval()});
    }

    function useFav2(favoriteId){
        var randomId=Math.round(Math.random()*1000000);
        var data="favoriteId="+favoriteId+"&randomId="+randomId;
        var url= ctx + "/rx/useFavorite";
        data += "&parameterValue=useFav2";
        CarlosAjax.updater({success: 'rxText'},url, {method:'post',parameters:data,evalScripts:true,insertion: 'bottom',
            onComplete: function(transport) {
                if (transport.status >= 200 && transport.status < 300) {
                    renderRxStage();
                }
            },
            onFailure: reportRefusedRequest
        });
    }

    function calculateRxData(randomId, initialPriceQuantity, carriedDirections){
	    if (carriedDirections) {
            refreshDrugPrice(randomId, initialPriceQuantity);
		    return false;
	    }
        // The staging update will quote the acknowledged quantity after parsing the directions.
        if (parseIntr(document.getElementById('instructions_'+randomId), true)) {
            updateQty(document.getElementById('quantity_'+randomId));
        }
    }
   function Delete2(element){

				if (confirm(jsMsg.confirmDeletePrescriptions)) {
             var id_str=(element.id).split("_");
             var id=id_str[1];
             //var id=element.id;
             var rxDate="rxDate_"+ id;
             var reRx="reRx_"+ id;
             var del="del_"+ id;
             var discont="discont_"+ id;
             var prescrip="prescrip_"+id;

             var url=ctx + "/rx/deleteRx?parameterValue=Delete2"  ;
             var data="deleteRxId="+element.id + "&rand=" +  Math.floor(Math.random()*10001);
            CarlosAjax.request(url, {method: 'post', postBody: data,
                ...(typeof afterRxChecks === 'function' && afterRxChecks.profileChangeOptions()),
                onSuccess: function(transport) {
                  document.getElementById(rxDate).style.textDecoration='line-through';
                  document.getElementById(reRx).style.textDecoration='line-through';
                  document.getElementById(del).style.textDecoration='line-through';
                  document.getElementById(discont).style.textDecoration='line-through';
                  document.getElementById(prescrip).style.textDecoration='line-through';
							reopenRxPage();

						},
						// A refused or failed delete leaves the drug on the profile; say so (no reload).
						onFailure: reportRefusedDelete
					});
        }
        return false;
    }

   function checkAllergy(id,atcCode,din){
     // A catalogue-to-custom rename replaces the table but reuses the card ID.
     // Only the latest check on this exact table may release a waiting save.
     const tableId = 'alleg_tbl_' + id;
     const table = document.getElementById(tableId);
     if (!table) return;
     function finish(result) {
       if (document.getElementById(tableId) !== table || table._rxAllergyCheck !== finish) return;
       delete table._rxAllergyCheck;
       CarlosAllergyAlert.render(document, id, result);
     }
     table._rxAllergyCheck = finish;
     const url = ctx + "/rx/showAllergy";
     const data="method=allergyData&demographicNo=<%=demoNo%>&atcCode="+encodeURIComponent(atcCode)+"&din="+encodeURIComponent(din || '')+"&id="+ encodeURIComponent(id) +"&rand="+ Math.floor(Math.random()*10001);
     CarlosAllergyAlert.render(document, id, {pending: true});
     const probe = CarlosAjax.request(url, {method: 'post', postBody: data,
       requestHeaders: {'Accept': 'application/json'},
       onSuccess: function(transport) {
         var result = null;
         try { result = JSON.parse(transport.responseText); } catch (error) { /* show unavailable below */ }
         finish(result);
       },
       onFailure: () => finish(null)
     });
     // A stalled transport must eventually settle as unavailable for manual review.
     probe.onabort = probe.ontimeout = () => finish(null);
     probe.timeout = 15000;
   }
   function checkIfInactive(id,dinNumber){
        var target = document.getElementById('inactive_' + id);
        if (!target) return;
        target.setAttribute('role', 'status');
        target.textContent = 'Checking drug status\u2026';
        var unavailable = function() { target.textContent = 'Drug status could not be checked. Please verify before prescribing.'; };
        var data = 'method=inactiveDate&din=' + encodeURIComponent(dinNumber) + '&id=' + encodeURIComponent(id);
        CarlosAjax.request(ctx + '/rx/searchDrug', {method: 'post', postBody: data,
            onSuccess: function(transport) {
                var result;
                try { result = JSON.parse(transport.responseText); } catch (error) { unavailable(); return; }
                if (!result || result.checked !== true) { unavailable(); return; }
                if (result.inactiveDate === null) { target.textContent = ''; return; }
                // A database DATE is a calendar date, not a browser-local instant.
                var parts = typeof result.inactiveDate === 'string'
                    ? /^(\d{4})-(\d{2})-(\d{2})$/.exec(result.inactiveDate) : null;
                if (!parts) { unavailable(); return; }
                var year = Number(parts[1]);
                var month = Number(parts[2]);
                var day = Number(parts[3]);
                var leapYear = year % 4 === 0 && (year % 100 !== 0 || year % 400 === 0);
                var monthDays = [31, leapYear ? 29 : 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31];
                if (month < 1 || month > 12 || day < 1 || day > monthDays[month - 1]) {
                    unavailable(); return;
                }
                target.textContent = 'Inactive Drug Since: ' + result.inactiveDate;
            },
            onFailure: unavailable
        });
   }



    function Discontinue(event, element) {
        const id = element.id.split('_')[1];
        const panel = document.getElementById('discontinueUI');
        const reason = document.getElementById('disReason');
        document.getElementById('disDrugId').value = id;
        document.getElementById('disDrug').textContent = document.getElementById('prescrip_' + id).textContent;
        reason.value = '';
        document.getElementById('disComment').value = '';
        document.getElementById('disReasonRequired').hidden = true;
        document.getElementById('discontinueChanged').hidden = true;

        // Measure the visible dialog in the same viewport coordinates as the Discon link.
        panel.style.display = '';
        const link = element.getBoundingClientRect();
        const gap = 8;
        const left = link.left - panel.offsetWidth - gap;
        const top = link.top + (link.height - panel.offsetHeight) / 2;
        panel.style.left = Math.max(gap, Math.min(left, document.documentElement.clientWidth - panel.offsetWidth - gap)) + 'px';
        panel.style.top = Math.max(gap, Math.min(top, window.innerHeight - panel.offsetHeight - gap)) + 'px';
        reason.focus();
    }

    function Discontinue2(id,reason,comment,drugSpecial){
        if (!reason || !reason.trim()) {
            document.getElementById('disReasonRequired').hidden = false;
            document.getElementById('disReason').focus();
            return;
        }
        // The same dialog may already be open for another medication when this request returns.
        const stillSelected = () => document.getElementById('disDrugId').value === String(id);
        var url=ctx + "/rx/deleteRx?parameterValue=Discontinue"  ;
        var demoNo='<%=patient.getDemographicNo()%>';
        var data="drugId="+encodeURIComponent(id)+"&reason="+encodeURIComponent(reason)+"&comment="+encodeURIComponent(comment)+"&demoNo="+demoNo+"&drugSpecial="+encodeURIComponent(drugSpecial)+"&rand="+ Math.floor(Math.random()*10001);
            CarlosAjax.request(url, {method: 'post', postBody: data,
                ...(typeof afterRxChecks === 'function' && afterRxChecks.profileChangeOptions()),
                onSuccess: function(transport) {
                  var json = null;
                  try { json = JSON.parse(transport.responseText); } catch(e) { reportRefusedRequest(); return; }
                  if (!json || String(json.id) !== String(id)) { reportRefusedRequest(); return; }
                  if (stillSelected()) document.getElementById('discontinueUI').style.display="none";
                  document.getElementById('rxDate_'+json.id).style.textDecoration='line-through';
                  document.getElementById('reRx_'+json.id).style.textDecoration='line-through';
                  document.getElementById('del_'+json.id).style.textDecoration='line-through';
                  document.getElementById('discont_'+json.id).textContent = json.reason;
                  document.getElementById('prescrip_'+json.id).style.textDecoration='line-through';
                  // A read-only pad has no save coordinator.
                  if (typeof afterRxChecks !== 'function') updateCurrentInteractions();
                    }, onFailure: function (transport) {
                        if (transport && transport.status === 409 && transport.responseJSON
                                && transport.responseJSON.error === 'STALE_RX_DISCONTINUE') {
                            if (stillSelected()) document.getElementById('discontinueChanged').hidden=false;
                        } else if (transport && transport.responseJSON
                                && transport.responseJSON.error === 'RX_DISCONTINUE_FAILED') {
                            alert(jsMsg.discontinueFailed);
                        } else {
                            reportRefusedRequest();
                        }
                    }});

    }

//represcribe long term meds
    function RePrescribeLongTerm(){
       var demoNo='<%=patient.getDemographicNo()%>';
        var data="demoNo="+demoNo+"&showall=<%=showall%>&rand=" +  Math.floor(Math.random()*10001);
        var url= ctx + "/rx/rePrescribe2";
        data += "&method=repcbAllLongTerm";
        CarlosAjax.updater({success: 'rxText'}, url, {
            onFailure: reportRefusedRequest, method: 'post', parameters: data, insertion: 'bottom',
            evalScripts: true, onSuccess: renderRxStage
        });
        return false;
    }

function customNoteWarning(){
    if (confirm(jsMsg.confirmCustomNote)) {
        var randomId=Math.round(Math.random()*1000000);
        var url=ctx+ "/rx/WriteScript";
        var data="parameterValue=newCustomNote&randomId="+randomId;
					CarlosAjax.updater({success: 'rxText'}, url, {onFailure: reportRefusedRequest,
						method: 'post',
						parameters: data,
						evalScripts: true,
						insertion: 'bottom',
						onSuccess: function() {
							renderRxStage();
						}
					});
    }
}

function customWarning2(){
    if (confirm(jsMsg.confirmCustomDrug)) {
	//call another function to bring up prescribe.jsp
        var randomId=Math.round(Math.random()*1000000);
		var searchString = document.getElementById("searchString").value;
        var url=ctx+ "/rx/WriteScript";
        var data="parameterValue=newCustomDrug&name=" + encodeURIComponent(searchString) + "&randomId="+randomId;
        CarlosAjax.updater({success: 'rxText'}, url, {onFailure: reportRefusedRequest, method:'post',parameters:data,evalScripts:true,
            insertion: 'bottom', onComplete:function(transport){
                if (transport.updateSucceeded) renderRxStage();
						}
					});

    }

}
function saveCustomName(element) {
    if (!validateCustomName(element)) return;
    const cardId = element.id.substring('drugName_'.length);
    const card = document.getElementById('set_' + cardId);
    if (!card || card._rxCalculationConflict) return;
    if (card._rxCalculationPending) {
        card._rxPendingPropertyEdits = card._rxPendingPropertyEdits || {};
        card._rxPendingPropertyEdits[element.id] = () => saveCustomName(element);
        return;
    }
    if (element._rxAcceptedName === element.value) return;
    const acknowledgement = document.getElementById('calculationAck_' + cardId);
    const observed = Number.isInteger(card._rxObservedSequence) ? card._rxObservedSequence : -1;
    const sequence = Math.max(observed, Number(acknowledgement.value));
    const data = 'parameterValue=saveCustomName&customName=' + encodeURIComponent(element.value)
        + '&randomId=' + encodeURIComponent(cardId)
        + '&draftRevision=' + encodeURIComponent(document.getElementById('draftRevision_' + cardId)?.value || '')
        + '&calculationAck=' + encodeURIComponent(sequence);
    CarlosAjax.request(ctx + '/rx/WriteScript', {method: 'post', synchronous: true, parameters: data,
        onFailure(transport) {
            element.setAttribute('aria-invalid', 'true');
            if (isStaleRxCalculationConflict(transport)) {
                card._rxCalculationConflict = true;
                showRxCalculationState(card, cardId);
            } else {
                reportRefusedRequest(transport);
            }
        },
        onSuccess(transport) {
            let accepted;
            try {
                accepted = JSON.parse(transport.responseText)?.calculationSequence;
            } catch {
                accepted = null;
            }
            if (!Number.isSafeInteger(accepted) || accepted < sequence) {
                element.setAttribute('aria-invalid', 'true');
                reportRefusedRequest(transport);
                return;
            }
            element.removeAttribute('aria-invalid');
            element._rxAcceptedName = element.value;
            card._rxObservedSequence = accepted;
            card._rxSequence = accepted;
            acknowledgement.value = String(accepted);
        }});
}
function validateCustomName(element) {
    const valid = Array.from(element.value).length <= 120 && !/^[Nn][Uu][Ll][Ll]$/.test(element.value.trim());
    if (valid) element.removeAttribute('aria-invalid');
    else element.setAttribute('aria-invalid', 'true');
    return valid;
}

function openSavedPrescriptionPreview(transport) {
    var saved;
    try {
        saved = JSON.parse(transport.responseText);
    } catch (error) {
        saved = null;
    }
    if (!saved || !/^[1-9]\d*$/.test(String(saved.scriptId))) {
        reportRefusedSave(transport);
        return;
    }
    refreshDrugProfile();
    // Only the window whose save succeeded receives the new card versions. Another window's
    // stale form remains invalid; Edit Rx in this window can submit its acknowledged version.
    rxSaveNeedsReconciliation = false;
    if (saved.draftRevisions) {
        Object.keys(saved.draftRevisions).forEach(function(key) {
            if (!/^[0-9]+$/.test(key)) return;
            var field = document.getElementById('drugForm').elements.namedItem('draftRevision_' + key);
            if (field) field.value = saved.draftRevisions[key];
            var acknowledgement = document.getElementById('calculationAck_' + key);
            if (acknowledgement) acknowledgement.value = '0';
            var card = document.getElementById('set_' + key);
            if (card) {
                card._rxSequence = 0;
                card._rxObservedSequence = 0;
                if (card.dataset) card.dataset.calculationSequence = '0';
            }
        });
    }
    popForm2(saved.scriptId, true);
}

function popForm2(scriptId, saveAndPrint){
        try{
            var url = RxPatientContext.withPatient(ctx + "/rx/viewScript?scriptId="+scriptId);
            var calcs = jQuery("#Calcs").val();
            if( calcs != null && calcs != "" ) {
                try {
                    var pharmacy = JSON.parse(calcs);
                    if( pharmacy != null && pharmacy.id != null ) {
                        url= RxPatientContext.withPatient(ctx + "/rx/viewScript?scriptId="+scriptId+"&pharmacyId="+encodeURIComponent(pharmacy.id));
                    }
                } catch (e) {
                    oscarLog(e);
                }
            }
            if (saveAndPrint === true) url += '&saveAndPrint=true';
            var modalBody = document.getElementById('carlosModalBody');
            var csrfToken = document.querySelector('input[name="CSRF-TOKEN"]');
            if (!csrfToken || !csrfToken.value) {
                throw new Error('Prescription preview requires a valid CSRF token; reload the prescription page.');
            }
            modalBody.textContent = '';
            var iframe = document.createElement('iframe');
            iframe.style.cssText = 'width:100%;height:890px;border:none;display:block;';
            iframe.name = 'carlosPrescriptionPreview';
            modalBody.appendChild(iframe);
            // The explicit save/print action may apply a signature stamp. Submit it as
            // POST with this session's token; ordinary GET preview/reload stays read-only.
            var previewRequest = document.createElement('form');
            previewRequest.method = 'post';
            previewRequest.action = url;
            previewRequest.target = iframe.name;
            previewRequest.hidden = true;
            var previewToken = document.createElement('input');
            previewToken.type = 'hidden';
            previewToken.name = 'CSRF-TOKEN';
            previewToken.value = csrfToken.value;
            previewRequest.appendChild(previewToken);
            modalBody.appendChild(previewRequest);
            try {
                previewRequest.submit();
            } finally {
                previewRequest.remove();
            }
            var modalDialog = document.querySelector('#carlosModal .modal-dialog');
            modalDialog.style.maxWidth = '980px';
            var editRxMsg = '${carlos:forJavaScript(msg_editRx)}';
            var closeBtn = document.getElementById('carlosModalCloseBtn');
            closeBtn.textContent = editRxMsg;
            // "Edit Rx" only closes the preview. It used to arm an archive-on-close flag that
            // archived whichever saved drug the next closed card's random id mapped to (#3871).
            closeBtn.onclick = null;
            var modalEl = document.getElementById('carlosModal');
            var existingModal = bootstrap.Modal.getInstance(modalEl);
            if (existingModal) existingModal.dispose();
            new bootstrap.Modal(modalEl).show();
        }
        catch(er){
            oscarLog(er);
        }
    }

    var drugProfile = document.getElementById('drugProfile');
    var rxProfileLoader = RxProfileLoader.create({
        updater: CarlosAjax.updater,
        url: '${carlos:forJavaScript(ctx)}/rx/ViewListDrugs',
        demographicNo: '<%=demoNo%>',
        loading: function (loading) {
            drugProfile.hidden = loading;
            drugProfile.setAttribute('aria-busy', String(loading));
        },
        failed: function () { drugProfile.textContent = jsMsg.profileLoadFailed; }
    });

    function selectDrugProfile(view, link) {
        CngClass(link);
        rxProfileLoader.select(view);
    }

    function refreshDrugProfile() {
        rxProfileLoader.refresh();
    }

    refreshDrugProfile();

    // Drug-drug interaction markers on the staged cards (#4506). Every way a card is staged or
    // removed changes #rxText, so one observer re-checks after each of them; the check runs
    // against the cards the server holds for this patient and their current medications.
    var rxInteractionCheck = RxInteractionWarnings.create({
        document: document,
        url: ctx + '/rx/interactionWarnings?demographicNo=<%=demoNo%>',
        fetch: window.fetch.bind(window),
        setTimeout: window.setTimeout.bind(window),
        clearTimeout: window.clearTimeout.bind(window)
    });

    function updateCurrentInteractions() {
        if (afterRxChecks && countStagedMedications() === 0) afterRxChecks.clearNotice();
        rxInteractionCheck.schedule();
    }

    RxInteractionWarnings.watch(document.getElementById('rxText'), updateCurrentInteractions, window.MutationObserver);


			// DrugRef answers a search with no match with one placeholder row, "None found", whose id is 0.
			// It becomes a translated note that cannot be picked; every other row is a product.
			function toDrugSearchItem(item, keyword) {
				if (String(item.id) === '0') {
					return {label: jsMsg.drugSearchNoMatch, value: '', id: null, noMatch: true, keyword: keyword};
				}
				return {
					label: item.name,
					value: item.description,
					id: item.id,
					active: item.isInactive,
					keyword: keyword
				};
			}

			function searchResultsHandler(type, args) {

				var url = ctx + "/rx/WriteScript";
				var ran_number = Math.round(Math.random() * 1000000);
				// This page's own patient (the bean authorised for this request). The EL name
				// demographicNo used here before resolved from session scope on routes that set no
				// attribute of that name, i.e. to the patient of the last waiting-list, registry or
				// allergy page in any window, and the drug was then staged for that patient (#4673).
				var params = "parameterValue=createNewRx"
					+ "&demographicNo="
					+ "<%= demoNo %>"
					+ "&drugId="
					+ encodeURIComponent(args.id)
					+ "&text="
					+ encodeURIComponent(args.label)
					+ "&randomId="
					+ ran_number;

				CarlosAjax.updater({success: 'rxText'}, url, {onFailure: reportRefusedRequest,
					method: 'POST', parameters: params, evalScripts: true,
          requestHeaders: { 'Accept': 'application/json' },
					insertion: 'top', onSuccess: function (transport) {
						renderRxStage();
					}
				});

			}

			function replaceAll(str, keyword) {
				var matcher;
				var lastkeyword;
				if (keyword !== lastkeyword) {
					matcher = new RegExp("(" + keyword + ")", "ig");
					lastkeyword = keyword;
				}
				return str.replace(matcher, "<span class='drugKeyword' >$1</span>");
			}

			jQuery(document).ready(function () {

				// block the enter key
				jQuery("#searchString").keypress(function(e) {
					let code = (e.keyCode ? e.keyCode : e.which);
					if(code === 13) {
						return false;
					}
				});

				// Show or clear a drug-search failure notice.
				//
				// #statusDisplay is the CONTAINER of the DrugRef name/version/date
				// spans (TopLinks2.jspf), so assigning to its innerHTML deletes all
				// three -- and since getDrugRefStatus() only runs on DOMContentLoaded,
				// nothing ever puts them back short of a full page reload. Append a
				// dedicated node instead, reuse it on repeated failures, and remove it
				// once a search succeeds.
				function setDrugSearchAlert(text) {
					var panel = document.getElementById('statusDisplay');
					if (!panel) {
						return;
					}
					var alertNode = document.getElementById('drugSearchAlert');
					if (!text) {
						if (alertNode) {
							alertNode.remove();
						}
						return;
					}
					if (!alertNode) {
						alertNode = document.createElement('div');
						alertNode.id = 'drugSearchAlert';
						alertNode.style.color = 'red';
						alertNode.style.fontWeight = 'bold';
						// #statusDisplay is a right-aligned flex ROW holding the
						// database/version/date items. Without a full-width basis the
						// message becomes a fourth column and squeezes them; this makes
						// it wrap onto its own line and read as an alert.
						alertNode.style.flexBasis = '100%';
						alertNode.style.textAlign = 'right';
						panel.appendChild(alertNode);
					}
					alertNode.textContent = text;
				}

				let drugSearchSequence = 0;
				let pendingDrugSearch = null;

				function cancelDrugSearch() {
					drugSearchSequence++;
					if (pendingDrugSearch) {
						pendingDrugSearch.abort();
						pendingDrugSearch = null;
					}
				}

				const drugSearchBox = jQuery("#searchString");
				function closePreviousDrugSuggestions() {
					cancelDrugSearch();
					drugSearchBox.autocomplete("close");
				}
				drugSearchBox.on("input", closePreviousDrugSuggestions);
				jQuery("#searchParamSet, #drugCategorySet").on("change", function () {
					closePreviousDrugSuggestions();
					drugSearchBox.autocomplete("search");
				});
				drugSearchBox.autocomplete({
					source: function (request, respond) {
						cancelDrugSearch();
						const sequence = drugSearchSequence;
						const parameters = jQuery("#drugCategorySet").serialize()
							+ "&" + jQuery("#searchParamSet").serialize()
							+ "&query=" + encodeURIComponent(request.term.toUpperCase());
						const search = jQuery.ajax({
							url: "${ctx}/rx/searchDrug",
							type: "POST",
							timeout: 30000,
							data: parameters,
							dataType: "json",
							success: function (data) {
								if (sequence !== drugSearchSequence) {
									respond([]);
									return;
								}
								if (!data || !Array.isArray(data.results) || !data.results.length
										|| data.results.some(item => !item || item.id == null)) {
									setDrugSearchAlert(msgDrugrefUnavailableContact);
									respond([]);
									return;
								}
								setDrugSearchAlert(null);
								respond(jQuery.map(data.results, function (item) {
									return toDrugSearchItem(item, request.term);
								}));
							},
							error: function (xhr, status) {
								respond([]);
								if (sequence === drugSearchSequence && status !== "abort" && xhr.statusText !== "abort") {
									setDrugSearchAlert(msgDrugrefUnavailableContact);
								}
							}
						});
						pendingDrugSearch = search;
						search.always(function () {
							if (pendingDrugSearch === search) pendingDrugSearch = null;
						});
					},
					delay: 400,
					minLength: 3,
					search: function (event, ui) {
						jQuery(ui).empty();
					},
					focus: function (event, ui) {
						event.preventDefault();
					},
					select: function (event, ui) {
						event.preventDefault();
						// The arrow keys can highlight the no-match note and Enter selects it, so refuse it here:
						// it stages nothing and keeps the typed text.
						if (ui.item.noMatch) {
							return;
						}
						searchResultsHandler(null, ui.item);
						jQuery('#searchString').val("");
					},
					open: function () {
						jQuery(this).removeClass("ui-corner-all").addClass("ui-corner-top");
						jQuery(this).autocomplete("widget").css({"width": (jQuery(this).width() + "px")});
						jQuery(".ui-autocomplete").css("z-index", 1000);
					},
					close: function () {
						jQuery(this).removeClass("ui-corner-top").addClass("ui-corner-all");
					}

				}).data("ui-autocomplete")._renderItem = function (ul, item) {
					if (item.noMatch) {
						// ui-state-disabled: the menu ignores a click on it. No link, so nothing looks pickable.
						return jQuery("<li class='ui-state-disabled'></li>")
							.data("item.autocomplete", item)
							.append(jQuery("<div></div>").text(item.label))
							.appendTo(ul);
					}
					var inactivedrug = item.active ? " inactiveDrug" : "";
					return jQuery("<li></li>")
						.data("item.autocomplete", item)
						.append("<a href='#' id='" + item.id + "'"
							+ " class='drugitem"
							+ inactivedrug
							+ "' >"
							+ replaceAll(item.label, jQuery.ui.autocomplete.escapeRegex(item.keyword))
							+ "</a>")
						.appendTo(ul);
				};

			})

function addFav(randomId, brandName) {
    const field = document.getElementById('drugName_' + randomId);
    if (field?.dataset.customNote !== undefined && !validateCustomName(field)) return;
    const suggested = Array.from(field?.value ?? brandName ?? '').slice(0, 50).join('');
    const name = window.prompt('Please enter a name for the Favorite:', suggested);
    if (name == null || !name.trim()) return;
    if (Array.from(name).length > 50) {
        window.alert(jsMsg.favoriteNameTooLong);
        return;
    }
    const card = document.getElementById('set_' + randomId);
    const revision = document.getElementById('draftRevision_' + randomId)?.value;
    if (!card || !revision) { reportRefusedRequest({status: 409}); return; }
    const noSubs = document.getElementById('nosubs_' + randomId);
    const favoriteNoSubstitutions = noSubs?.checked;
    if (card._rxSavingFavorite) return;
    const formChoice = card.querySelector('select[name^="drugForm_"]');
    const favoriteDrugForm = formChoice?.value;
    card._rxSavingFavorite = true;
    function saveReviewedCard() {
        if (document.getElementById('set_' + randomId) !== card
                || noSubs?.checked !== favoriteNoSubstitutions
                || formChoice?.value !== favoriteDrugForm
                || document.getElementById('draftRevision_' + randomId)?.value !== revision || card._rxCalculationConflict
                || Object.keys(card._rxCalculationErrors || {}).length || Object.keys(card._rxFailedPropertyEdits || {}).length
                || card._rxPolicy?.length || card.querySelector('[aria-invalid="true"]')) {
            card._rxSavingFavorite = false;
            reportRefusedRequest({status: 409});
            return;
        }
        if (card._rxCalculationPending || card._rxNeedsReconciliation || card._rxDrainingPropertyEdits || card._rxTypingProperties?.size
                || Object.keys(card._rxPendingPropertyEdits || {}).length) {
            window.setTimeout(saveReviewedCard, 50);
            return;
        }
        const acknowledgement = document.getElementById('calculationAck_' + randomId)?.value;
        const data = new URLSearchParams({parameterValue: 'addFav2', randomId, favoriteName: name,
            draftRevision: revision, calculationAck: acknowledgement ?? ''});
        if (noSubs) data.set('favoriteNoSubstitutions', String(favoriteNoSubstitutions));
        if (formChoice) data.set('favoriteDrugForm', favoriteDrugForm);
        CarlosAjax.request(ctx + "/rx/addFavorite2", {method: 'post', parameters: data.toString(),
            onFailure(transport) { card._rxSavingFavorite = false; reportRefusedRequest(transport); },
            onSuccess() { window.location.href = RxPatientContext.withPatient(ctx + "/rx/choosePatient"); }
        });
    }
    saveReviewedCard();
}
    var resHidden2 = 0;
    function showHiddenRes(){
        var list = document.querySelectorAll('div.hiddenResource');
        if(resHidden2 == 0){
          list.forEach(function(el) { el.style.display = ''; });
          resHidden2 = 1;
          document.getElementById('showHiddenResWord').textContent='hide';
          var url = ctx + "/rx/ViewUpdateHiddenResources";
          var params="hiddenResources=&rand="+ Math.floor(Math.random()*10001);
          CarlosAjax.request(url, {method: 'post',parameters:params});
        }else{
            document.getElementById('showHiddenResWord').textContent='show';
            list.forEach(function(el) { el.style.display = 'none'; });
            resHidden2 = 0;
        }
    }
    var showOrHide=0;
    function showOrHideRes(hiddenRes){
        hiddenRes=hiddenRes.replace(/\{/g,"");
        hiddenRes=hiddenRes.replace(/\}/g,"");
        hiddenRes=hiddenRes.replace(/\s/g,"");
        var arr=hiddenRes.split(",");
        var numberOfHiddenResources=0;
        if(showOrHide==0){
            numberOfHiddenResources=0;
            for(var i=0;i<arr.length;i++){
                var element=arr[i];
                element=element.replace("mydrugref","");
                var elementArr=element.split("=");
                var resId=elementArr[0];
                var resUpdated=elementArr[1];
                var id=resId+"."+resUpdated;
                document.getElementById(id).style.display="";
                document.getElementById('show_'+id).style.display="none";
                document.getElementById('showHideWord').textContent='hide';

                showOrHide=1;
                numberOfHiddenResources++;
            }
        }else{
            numberOfHiddenResources=0
            for(var i=0;i<arr.length;i++){
                var element=arr[i];
                element=element.replace("mydrugref","");
                var elementArr=element.split("=");
                var resId=elementArr[0];
                var resUpdated=elementArr[1];
                var id=resId+"."+resUpdated;
                oscarLog("id="+id);
                document.getElementById(id).style.display="none";
                document.getElementById('show_'+id).style.display="";
                document.getElementById('showHideWord').textContent='show';
                showOrHide=0;
                numberOfHiddenResources++;
            }
        }
        document.getElementById('showHideNumber').textContent=numberOfHiddenResources;

    }
   // var totalHiddenResources=0;


    var addTextView=0;
    function showAddText(randId){
        var addTextId="addText_"+randId;
        var addTextWordId="addTextWord_"+randId;
        if(addTextView==0){
            document.getElementById(addTextId).style.display="";
            addTextView=1;
            document.getElementById(addTextWordId).textContent="less"
        }
        else{
            document.getElementById(addTextId).style.display="none";
            addTextView=0;
            document.getElementById(addTextWordId).textContent="more"
        }
    }

			function setSearchedDrug(drugId, name) {

				var url = ctx + "/rx/WriteScript";
				var ran_number = Math.round(Math.random() * 1000000);
				var params = "parameterValue=createNewRx"
          + "&demographicNo=" + <%=demoNo%>
          + "&drugId=" + encodeURIComponent(drugId)
          + "&text=" + encodeURIComponent(name)
          + "&randomId="
          + ran_number;
				CarlosAjax.updater({success: 'rxText'}, url, {onFailure: reportRefusedRequest,
					method: 'POST',
					parameters: params,
					evalScripts: true,
          requestHeaders: { 'Accept': 'application/json' },
					insertion: 'bottom',
					onSuccess: function (transport) {
						renderRxStage();
					}
				});

				document.getElementById('searchString').value = "";
			}

			var counterRx = 0;

			function updateReRxDrugId(elementId) {
				var ar = elementId.split("_");
				var drugId = ar[1];
				if (drugId != null && document.getElementById(elementId).checked == true) {
					var data = "reRxDrugId=" + encodeURIComponent(drugId) + "&action=addToReRxDrugIdList&parameterValue=updateReRxDrug&rand=" + Math.floor(Math.random() * 10001);
					var url = ctx + "/rx/WriteScript";
					CarlosAjax.request(url, {method: 'post', parameters: data});
				} else if (drugId != null) {
					var data = "reRxDrugId=" + encodeURIComponent(drugId) + "&action=removeFromReRxDrugIdList&parameterValue=updateReRxDrug&rand=" + Math.floor(Math.random() * 10001);
					var url = ctx + "/rx/WriteScript";
					CarlosAjax.request(url, {method: 'post', parameters: data});
				}
			}


function removeReRxDrugId(drugId, onRemoved, onFailure, onComplete) {
    if (drugId != null) {
        const data = "reRxDrugId=" + encodeURIComponent(drugId) + "&action=removeFromReRxDrugIdList&parameterValue=updateReRxDrug&rand=" + Math.floor(Math.random() * 10001);
        const url = ctx + "/rx/WriteScript";
        CarlosAjax.request(url, {method: 'post', parameters: data,
            onSuccess: onRemoved, onComplete, failureTimeoutMs: 15000, onFailure: onFailure || reportRefusedRemoval});
    }
}

function reportRefusedRemoval(transport) {
    // After a save this page could not settle, its cards carry versions the server has already
    // consumed: "please try again" can never work, so say that the page has to be reopened. While
    // the outcome is merely unconfirmed, only a conflict shows that the cards are spent.
    // Read as properties of the page: the save state is declared with the save functions below.
    var conflict = transport && Number(transport.status) === 409;
    if (globalThis.rxPageNeedsReopen || (globalThis.rxSaveNeedsReconciliation && conflict)) {
        alert(jsMsg.reopenToContinue);
        showRxRecoveryNotice(jsMsg.reopenToContinue);
        return;
    }
    alert(jsMsg.removeRefused);
}

function reportRefusedRequest(transport) {
    const review = transport?.status === 409 && typeof transport.getResponseHeader === 'function'
        ? transport.getResponseHeader('X-Carlos-Rx-Review') : null;
    if (review === 'dose-range') alert(jsMsg.doseRangeInvalid);
    else if (review === 'staged-renewal') alert(jsMsg.reorderStaged);
    else if (review === 'dispensing') alert(jsMsg.dispensingReviewRequired);
    else if (review === 'cds-reconciliation') alert(jsMsg.cdsReviewRequired);
    else alert(jsMsg.requestRefused);
}

function reportRefusedDelete() {
    alert(jsMsg.deleteRefused);
}

//represcribe a drug
function represcribe(element, toArchive){

    var elemId=element.id;
    var ar=elemId.split("_");
    var drugId=ar[1];
    if(drugId!=null && document.getElementById("reRxCheckBox_"+drugId).checked === true){

        var url= ctx + "/rx/rePrescribe2";
        var data = "method=represcribeMultiple&rand="+Math.floor(Math.random()*10001);
        CarlosAjax.updater({success: 'rxText'}, url, {onFailure: reportRefusedRequest, method:'post',parameters:data,synchronous:true,evalScripts:true,
            insertion: 'bottom',onSuccess:function(transport){
		        renderRxStage();
            }
        });
    } else if(drugId!=null) {
        var dataUpdateId="reRxDrugId="+encodeURIComponent(toArchive)+"&action=addToReRxDrugIdList&parameterValue=updateReRxDrug&rand="+Math.floor(Math.random()*10001);
        var urlUpdateId= ctx + "/rx/WriteScript";
        CarlosAjax.request(urlUpdateId, {method: 'post',parameters:dataUpdateId});

        var data="drugId="+encodeURIComponent(drugId);
        var url= ctx + "/rx/rePrescribe2";
        data += "&method=represcribe2&rand="+Math.floor(Math.random()*10001);
        CarlosAjax.updater({success: 'rxText'}, url, {onFailure: reportRefusedRequest, method:'post',parameters:data,evalScripts:true,
            insertion: 'bottom'});

   }
}

/**
 * Updates the re-prescribing status of a prescribed drug in the UI and session.
 *
 * @param element The checkbox element that triggered the update.
 * @param drugId The ID of the drug being updated.
 */
function updateReRxStatusForPrescribedDrug(element, drugId) {
    const uiRefId = element.id.split('_')[1];
    if (drugId == null || uiRefId == null) {
        return;
    }

    if (element.checked === true) {
        addDrugToReRxList(uiRefId, drugId);
        selectedReRxIDs.push(drugId);
    } else {
        removeDrugFromReRxList(drugId);
    }
    updateReRxStageConfirmBoxVisibility();
}

    function updateReRxStageConfirmBoxVisibility() {
        const count = selectedReRxIDs.length;
        document.getElementById("selectedCount").innerText = count;

        const confirmBox = document.getElementById("reRxConfirmBox");
        if (count > 0) {
            confirmBox.classList.add("show");
        } else {
            confirmBox.classList.remove("show");
        }
    }

    function cancelAndClearSelection(onCleared) {
        const selected = selectedReRxIDs.slice();
        if (selected.length === 0) {
            if (typeof onCleared === 'function') onCleared();
            return;
        }
        let remaining = selected.length;
        let failed = false;
        selected.forEach(function (drugId) {
            removeReRxDrugId(drugId, function () {
                const checkbox = getReRxCheckboxByUiRefId(drugId);
                if (checkbox) checkbox.checked = false;
                selectedReRxIDs = selectedReRxIDs.filter(id => id !== drugId);
                updateReRxStageConfirmBoxVisibility();
                remaining--;
                if (remaining === 0 && !failed && typeof onCleared === 'function') onCleared();
            }, function () {
                failed = true;
                remaining--;
                reportRefusedRemoval();
            });
        });
    }

    function stageSelectedReRxMedications() {
        const selected = selectedReRxIDs.slice();
        if (selected.length === 0) return;
        rePrescribeMulti(selected, function () {
            selectedReRxIDs = selectedReRxIDs.filter(id => !selected.includes(id));
            updateReRxStageConfirmBoxVisibility();
        });
}

/**
 * Sets off instruction parsing and adds a drug to the re-prescribe list in the UI and session.
 *
 * @param uiRefId The unique ID used in the UI to reference this drug.
 * @param drugId The ID of the drug to add.
 */
function addDrugToReRxList(uiRefId, drugId) {

    addDrugToReRxListInSession(uiRefId, drugId);
}

/**
 * Add ReRx drug to UI by making an AJAX request to update the 'rxText' element.
 *
 * @param uiRefId The unique ID used in the UI to reference this drug.
 * @param drugId The ID of the drug to re-prescribe.
 */
function rePrescribe2(uiRefId, drugId) {
    const data = "drugId=" + encodeURIComponent(drugId) + "&method=represcribe2&rand=" + uiRefId;
    const url = ctx + "/rx/rePrescribe2";
        CarlosAjax.updater({success: 'rxText'}, url, {onFailure: reportRefusedRequest,
            method: 'post', parameters: data, evalScripts: true,
            insertion: 'bottom', onSuccess: function (transport) {
		        renderRxStage();
            }
        });
    }

    function rePrescribeMulti(drugIds, onStaged) {
        const url = ctx + "/rx/rePrescribe2";
        let rePrescribeMultiData = "method=represcribeMultiple&rand=" + Math.floor(Math.random() * 10001);
        // Pass drug IDs directly to avoid race condition with async session update
        if (drugIds && drugIds.length > 0) {
            rePrescribeMultiData += "&drugIds=" + encodeURIComponent(drugIds.join(','));
        }
        CarlosAjax.updater({success: 'rxText'}, url, {
            method: 'post', parameters: rePrescribeMultiData, synchronous: true, evalScripts: true,
            insertion: 'bottom', onFailure: reportRefusedRequest,
            onSuccess: function (transport) {
                // XHR follows an expired-session redirect and reports the login page as 200.
                // Updater invokes this callback before insertion, so suppress that response.
                var accepted = false;
                try {
                    var expected = new URL(url, window.location.href);
                    var actual = new URL(transport.responseURL);
                    accepted = actual.origin === expected.origin && actual.pathname === expected.pathname
                            && !/<(?:!doctype|html)\b/i.test(transport.responseText || '');
                } catch (error) { accepted = false; }
                if (!accepted) {
                    transport.responseText = null;
                    transport.status = 403;
                    reportRefusedRequest();
                }
            },
            onComplete: function (transport) {
                if (transport.status >= 200 && transport.status < 300) {
                    renderRxStage();
                    if (onStaged) onStaged();
                }
            }
        });
    }

/**
 * Adds a drug to the re-prescribe list in the session.
 *
 * @param uiRefId The unique ID used in the UI to reference this drug.
 * @param drugId The ID of the drug to add.
 */
function addDrugToReRxListInSession(uiRefId, drugId) {
    const dataUpdateId = "reRxDrugId=" + encodeURIComponent(drugId) + "&action=addToReRxDrugIdList&parameterValue=updateReRxDrug&rand=" + uiRefId;
    const urlUpdateId = ctx + "/rx/WriteScript";
    CarlosAjax.request(urlUpdateId, {method: 'post', parameters: dataUpdateId,
        onFailure: function () {
            const checkbox = getReRxCheckboxByUiRefId(drugId);
            if (checkbox) checkbox.checked = false;
            selectedReRxIDs = selectedReRxIDs.filter(id => id !== drugId);
            updateReRxStageConfirmBoxVisibility();
            reportRefusedRequest();
        }});
}

/**
 * Removes a drug from the re-prescribe list and updates the UI.
 *
 * The staged card is set_<rand>, keyed by its stash random id, while the ReRx checkbox knows only
 * the source drug id. Looking the card up as set_<drugId> never matched, so unticking ReRx left a
 * ghost card on screen whose stash entry the server had already dropped (#3872). prescribe.jsp
 * stamps each card with data-drug-ref-id so the two can be linked; the lookup is scoped to the
 * staging pane so no other element can match.
 *
 * @param drugId The database ID of the source drug to remove.
 */
function removeDrugFromReRxList(drugId) {
    removeReRxDrugId(drugId, function () {
        selectedReRxIDs = selectedReRxIDs.filter(id => id !== drugId);
        updateReRxStageConfirmBoxVisibility();
        const stagingPane = document.getElementById('rxText');
        if (stagingPane) {
            stagingPane.querySelectorAll('fieldset[data-drug-ref-id]').forEach(function (card) {
                if (card.getAttribute('data-drug-ref-id') === String(drugId)) {
                    removeElementFromUI(card);
                }
            });
        }
    }, function () {
        const checkbox = getReRxCheckboxByUiRefId(drugId);
        if (checkbox) checkbox.checked = true;
        reportRefusedRemoval();
    }, afterRxChecks.beginRemoval());
}

/**
 * Removes a prescribing drug entry from both the UI and the backend.
 * @param cardId The card element (set_<rand>) whose X button was clicked
 * @param drugId The database id of the source drug for a ReRx card, or 0 for a new drug
 */
function removePrescribingDrug(cardId, drugId) {
    const uiRefId = cardId.id.split('_')[1];
    const revision = cardId.querySelector('input[name="draftRevision_' + uiRefId + '"]');
    if (!revision || !revision.value) {
        reportRefusedRemoval();
        return;
    }
    // One server call only: deletePrescribe removes exactly this card by its stash key and, for a
    // re-prescribed card, also drops the source from the ReRx list. Sending
    // removeFromReRxDrugIdList as well (as this used to) made a second, unordered request that
    // removes the first stash entry for the source and could drop a different draft (#3908).
    // Bind removal to the rendered draft, since a later card can reuse this numeric key.
    deletePrescribe(uiRefId, revision.value, function () {
        if (drugId) {
            const checkbox = getReRxCheckboxByUiRefId(drugId);
            if (checkbox) checkbox.checked = false;
        }
    });
}

/**
 * Removes a DOM element from the UI.
 * @param {HTMLElement} element The element to remove.
 */
function removeElementFromUI(element) {
    if (element)
        element.remove();
}

/**
 * Unchecks the "re-prescribe" checkbox for an existing prescribed drug and removes its ID from the re-prescribe list.
 * @param drugId The database ID of the prescribed drug.
 */
function uncheckReRxForExistingPrescribedDrug(drugId) {
    const checkbox = getReRxCheckboxByUiRefId(drugId);
    if (checkbox)
        checkbox.checked = false;
    removeReRxDrugId(drugId);
}

/**
 * Gets the prescribing/staged drug container element by its UI reference ID.
 * @param uiRefId The UI reference ID.
 * @returns {HTMLElement|null} The drug container element, or null if not found.
 */
function getPrescribingDrugCardByUiRefId(uiRefId) {
    return document.getElementById('set_' + uiRefId);
}

/**
 * Gets the re-prescribe checkbox element by its UI reference ID.
 * @param uiRefId The UI reference ID.
 * @returns {HTMLElement|null} The checkbox element, or null if not found.
 */
function getReRxCheckboxByUiRefId(uiRefId) {
    return document.getElementById('reRxCheckBox_' + uiRefId);
}

// Quantity blur displays a calculation status above the buttons. Keep the pressed
// button under the pointer until a real click (including touch) has completed.
function keepQuantityFocusedUntilSaveClick(event) {
    if (event.isPrimary && event.button === 0 && document.activeElement?.matches('#drugForm input[id^="quantity_"]')) {
        event.preventDefault();
    }
}

function updateQty(element, nextFocus) {
    // The button's click focuses it and commits the edit before the existing save
    // validation runs. A refused calculation still blocks both saving and printing.
    const movingToSave = nextFocus?.id === 'saveButton' || nextFocus?.id === 'saveOnlyButton';
    return requestRxCalculation(element, 'updateQty', false, movingToSave);
}

function parseIntr(element, deferPrice) {
    return requestRxCalculation(element, 'parseInstructions', deferPrice);
}

function formatPlainDose(value) {
    if (typeof value !== 'number' || !Number.isFinite(value)) return value == null ? '' : String(value);
    const text = String(value);
    const match = /^(-?)(\d+)(?:\.(\d+))?[eE]([+-]?\d+)$/.exec(text);
    if (!match) return text;
    const sign = match[1];
    const digits = match[2] + (match[3] || '');
    const pos = match[2].length + Number(match[4]);
    if (pos <= 0) return sign + '0.' + '0'.repeat(-pos) + digits;
    if (pos >= digits.length) return sign + digits + '0'.repeat(pos - digits.length);
    return sign + digits.slice(0, pos) + '.' + digits.slice(pos);
}

function isStaleRxCalculationConflict(transport) {
    if (!transport || Number(transport.status) !== 409) return false;
    if (transport.responseJSON && transport.responseJSON.error === 'STALE_RX_STASH') return true;
    try {
        return JSON.parse(transport.responseText || '{}').error === 'STALE_RX_STASH';
    } catch (error) {
        return false;
    }
}

function markRxDoseInput(field) {
    field._rxUnsentDose = field.value !== (field.dataset.storedDose || '');
    RxInputValidation.showDoseNotation(field, 'rxDoseNotation_' + field.id.split('_')[1]);
}

function markRxTextInput(field) {
    const rand = field.id.split('_')[1];
    const card = document.getElementById('set_' + rand);
    if (!card) return;
    card._rxTypingProperties ??= new Set();
    card._rxTypingProperties.add(field.id);
    if (card._rxCalculationPending) card._rxNeedsReconciliation = true;
    showRxCalculationState(card, rand);
}

function requestRxCalculation(element, action, deferPrice, finishBeforeSave = false) {
    if (!element) return false;
    const rand = element.id.split('_')[1];
    const card = document.getElementById('set_' + rand);
    if (!card || card._rxCalculationConflict) return false;

    const instructions = action === 'parseInstructions';
    const revision = document.getElementById('draftRevision_' + rand);
    const acknowledged = card._rxObservedSequence ?? Number(document.getElementById('calculationAck_' + rand).value);
    // Windows can share a draft, but only this page may supersede its unacknowledged calculations.
    requestRxCalculation.windowId ??= Array.from(crypto.getRandomValues(new Uint8Array(16)),
        value => value.toString(16).padStart(2, '0')).join('');
    const sequence = (card._rxSequence ?? Number(card.dataset?.calculationSequence || 0)) + 1;
    const submittedValue = element.value;
    const quantityAtSubmit = card.querySelector?.('#quantity_' + rand)?.value;
    const calculation = {};
    const propertyVersions = Object.assign({}, card._rxPropertyVersions);
    card._rxSequence = sequence;
    card._rxCalculation = calculation;
    card._rxCalculationPending = true;
    card._rxCalculationConflict = false;
    card._rxCalculationErrors ??= {};
    showRxCalculationState(card, rand);
    const current = () => document.getElementById('set_' + rand) === card && card._rxCalculation === calculation;
    const fail = transport => {
        if (!current()) return;
        card._rxCalculationPending = false;
        if (isStaleRxCalculationConflict(transport)) {
            card._rxCalculationConflict = true;
            card._rxNeedsReconciliation = false;
            card._rxPendingPropertyEdits = {};
            card._rxFailedPropertyEdits = {};
            delete card._rxCalculationErrors[action];
        } else {
            card._rxCalculationErrors[action] = element;
            if (!instructions && element.value === submittedValue) {
                const panel = clearDrugPrice('cost_' + rand);
                if (panel) showRxLookupError(panel, jsMsg.quantityUpdateFailed, transport?.status);
            }
        }
        showRxCalculationState(card, rand);
    };
    const data = 'parameterValue=updateDrug&randomId=' + rand + '&action=' + action
        + '&' + (instructions ? 'instruction' : 'quantity') + '=' + encodeURIComponent(submittedValue)
        + '&draftRevision=' + encodeURIComponent(revision.value) + '&calculationSequence=' + sequence
        + '&calculationAck=' + acknowledged + '&calculationWindow=' + requestRxCalculation.windowId;

    CarlosAjax.request(ctx + (instructions ? '/rx/UpdateScript' : '/rx/WriteScript'), {
        method: 'POST', parameters: data, synchronous: instructions || finishBeforeSave,
        requestHeaders: {Accept: 'application/json'},
        onFailure: fail,
        onSuccess(transport) {
            if (!current()) return;
            let result;
            try { result = JSON.parse(transport.responseText); } catch (error) { fail(); return; }
            if (!validRxCalculation(result, sequence)) {
                fail();
                return;
            }
            card._rxCalculationPending = false;
            card._rxCalculationConflict = false;
            card._rxObservedSequence = sequence;
            delete card._rxCalculationErrors[action];
            // A successful full directions edit supersedes a refused LU annotation.
            if (instructions && card._rxFailedPropertyEdits?.instructions) {
                delete card._rxFailedPropertyEdits.instructions;
                element.removeAttribute('aria-invalid');
                delete element._rxInvalidMessage;
            }
            const acknowledgement = document.getElementById('calculationAck_' + rand);
            if (acknowledgement) acknowledgement.value = sequence;
            card._rxPolicy = result.policyViolations;
            const field = name => document.getElementById(name + '_' + rand);
            const hasPendingEdit = name => Boolean(card._rxPendingPropertyEdits
                && (Object.prototype.hasOwnProperty.call(card._rxPendingPropertyEdits, name + '_' + rand)
                    || Object.prototype.hasOwnProperty.call(card._rxPendingPropertyEdits, name)));
            const hasFailedEdit = name => Boolean(!instructions && card._rxFailedPropertyEdits
                && Object.prototype.hasOwnProperty.call(card._rxFailedPropertyEdits, name));
            const isSuperseded = name => field(name)?._rxUnsentDose || card._rxTypingProperties?.has(name + '_' + rand) || hasPendingEdit(name)
                || hasFailedEdit(name)
                || (card._rxPropertyVersions?.[name] || 0) !== (propertyVersions[name] || 0);
            const updateQuantity = !instructions || ((result.clearCalculatedQuantity === true || !['', '0'].includes(result.calQuantity))
                && (quantityAtSubmit === undefined || field('quantity')?.value === quantityAtSubmit) && !isSuperseded('quantity'));
            for (const [property, name] of Object.entries({
                method: 'method', route: 'route', frequency: 'frequency', takeMin: 'minimum', takeMax: 'maximum',
                duration: 'duration', durationUnit: 'durationUnit'
            })) {
                if (isSuperseded(name)) continue;
                if (instructions && card._rxFailedPropertyEdits) delete card._rxFailedPropertyEdits[name];
                const value = result[property];
                const formatted = property === 'takeMin' || property === 'takeMax' ? formatPlainDose(value) : value;
                const el = field(name);
                const display = formatted == null || String(formatted).toLowerCase() === 'null' ? '' : formatted;
                el.value = display;
                if (name === 'minimum' || name === 'maximum') el.dataset.storedDose = display;
                if (typeof el.removeAttribute === 'function') el.removeAttribute('aria-invalid');
                delete el._rxInvalidMessage;
            }
            if (updateQuantity) {
                for (const [property, name] of Object.entries({calQuantity: 'quantityStr', unitName: 'unitName'})) {
                    const value = result[property];
                    field(name).textContent = value == null || String(value).toLowerCase() === 'null' ? '' : value;
                }
            }
            if (!isSuperseded('minimum')) {
                field('minimum').removeAttribute('aria-invalid');
                if (typeof RxInputValidation !== 'undefined' && typeof RxInputValidation.showDoseNotation === 'function') {
                    RxInputValidation.showDoseNotation(field('minimum'), 'rxDoseNotation_' + rand);
                }
            }
            if (!isSuperseded('maximum')) {
                field('maximum').removeAttribute('aria-invalid');
                if (typeof RxInputValidation !== 'undefined' && typeof RxInputValidation.showDoseNotation === 'function') {
                    RxInputValidation.showDoseNotation(field('maximum'), 'rxDoseNotation_' + rand);
                }
            }
            if (!isSuperseded('prnVal')) {
                if (instructions && card._rxFailedPropertyEdits) delete card._rxFailedPropertyEdits['prnVal'];
                field('prn').textContent = result.prn ? 'prn' : '';
                field('prn').style.textDecoration = 'none';
                const prnValEl = field('prnVal');
                prnValEl.value = result.prn;
                if (typeof prnValEl.removeAttribute === 'function') prnValEl.removeAttribute('aria-invalid');
                delete prnValEl._rxInvalidMessage;
            }
            if (instructions && updateQuantity) {
                delete card._rxCalculationErrors.updateQty;
                field('quantity').value = [result.calQuantity, field('unitName').textContent].filter(Boolean).join(' ');
            }
            showRxCalculationState(card, rand);
            if (!deferPrice && (instructions ? updateQuantity : element.value === submittedValue)) {
                refreshDrugPrice(rand, result.priceQuantity);
            }
            // A normal-to-custom rename replaces the card. Apply its other queued edits first.
            const pendingEntries = Object.entries(card._rxPendingPropertyEdits || {}).sort(([a], [b]) =>
                Number(a.startsWith('drugName_')) - Number(b.startsWith('drugName_')));
            if (pendingEntries.length > 0) {
                const hadCalculationPending = pendingEntries.some(([id]) =>
                    /^(method|route|frequency|minimum|maximum|duration|durationUnit|prnVal)_/.test(id));
                card._rxDrainingPropertyEdits = true;
                card._rxBatchAcceptedCalculationEdit = false;
                try {
                    for (const [pendingId, resume] of pendingEntries) {
                        if (card._rxCalculationConflict) break;
                        if (!card._rxPendingPropertyEdits || card._rxPendingPropertyEdits[pendingId] !== resume) continue;
                        delete card._rxPendingPropertyEdits[pendingId];
                        resume();
                    }
                } finally {
                    card._rxDrainingPropertyEdits = false;
                    card._rxBatchAcceptedCalculationEdit = false;
                }
                if (hadCalculationPending && card._rxNeedsReconciliation && !card._rxCalculationConflict && !card._rxCalculationPending) {
                    const qtyEl = document.getElementById('quantity_' + rand);
                    card._rxNeedsReconciliation = false;
                    if (typeof updateQty === 'function' && qtyEl) {
                        updateQty(qtyEl);
                    } else {
                        if (acknowledgement && Number.isInteger(card._rxObservedSequence)) {
                            acknowledgement.value = String(card._rxObservedSequence);
                        }
                        showRxCalculationState(card, rand);
                    }
                } else if (!card._rxCalculationConflict && !card._rxCalculationPending && !card._rxNeedsReconciliation
                        && acknowledgement && Number.isInteger(card._rxObservedSequence)) {
                    acknowledgement.value = String(card._rxObservedSequence);
                }
            }
        }
    });
    return true;
}

function validRxCalculation(result, sequence) {
    return result && result.calculationSequence === sequence
        && ['takeMin', 'takeMax'].every(key => result[key] === null || Number.isFinite(result[key]))
        && typeof result.prn === 'boolean' && typeof result.calQuantity === 'string'
        && Array.isArray(result.policyViolations)
        && result.policyViolations.every(message => typeof message === 'string')
        && ['method', 'route', 'frequency', 'duration', 'durationUnit', 'unitName', 'priceQuantity']
            .every(key => result[key] === null || typeof result[key] === 'string');
}

function showRxCalculationState(card, rand) {
    const errors = Object.keys(card._rxCalculationErrors || {});
    const conflict = Boolean(card._rxCalculationConflict);
    const pending = Boolean(card._rxCalculationPending || card._rxNeedsReconciliation || card._rxTypingProperties?.size);
    const blocked = pending || conflict || errors.length > 0 || card._rxPolicy?.length;
    if (blocked) card.setAttribute('data-calculation-blocked', 'true');
    else card.removeAttribute('data-calculation-blocked');
    const status = document.getElementById('rxCalculationStatus_' + rand);
    status.textContent = conflict ? (status.dataset.conflict || status.dataset.failure)
        : (errors.length ? status.dataset.failure
            : (pending ? status.dataset.pending : (card._rxPolicy || []).join(' ')));
    document.getElementById('rxCalculationRetry_' + rand).hidden = conflict || !errors.length || Boolean(card._rxCalculationPending);
    if (conflict || card._rxCalculationReopenShown) {
        const reopen = document.getElementById('rxCalculationReopen_' + rand);
        if (reopen) reopen.hidden = !conflict;
        card._rxCalculationReopenShown = conflict;
    }
}

function retryRxCalculation(button) {
    const card = button.closest('fieldset');
    const errors = card._rxCalculationErrors || {};
    const action = errors.parseInstructions ? 'parseInstructions' : 'updateQty';
    if (errors[action]) requestRxCalculation(errors[action], action, false);
}

    function addLuCode(eleId,luCode){
        const instructions = document.getElementById(eleId);
        if (!instructions) return;
        instructions.value += " LU Code: " + luCode;
        // Append the annotation without recalculating a reviewed dose or dispense quantity.
        // updateProperty queues it behind any quantity change still awaiting acknowledgement.
        updateProperty(eleId);
    }

         function getRenalDosingInformation(divId,atcCode){
               var panel = document.getElementById(divId);
               if (!panel) return;
               var requestNumber = (panel.renalDosingRequest || 0) + 1;
               panel.renalDosingRequest = requestNumber;
               var url = "<%= request.getContextPath() %>/rx/ViewRenalDosing";
               var ran_number=Math.round(Math.random()*1000000);
               var params = "demographicNo=<%=demoNo%>&atcCode="+encodeURIComponent(atcCode)+"&divId="+encodeURIComponent(divId)+"&rand="+ran_number;
               CarlosAjax.request(url, {method:'get',parameters:params,onComplete:function(transport) {
                   // A slow earlier response must not replace more recently requested guidance.
                   if (panel.renalDosingRequest === requestNumber && document.getElementById(divId) === panel) {
                       if (transport.status === 200 && transport.responseJSON
                               && transport.responseJSON.renalState === 'no-guidance') {
                           panel.innerHTML = '';
                           return;
                       }
                       var renderable = false;
                       if ((transport.status >= 200 && transport.status < 300) || transport.status === 400) {
                           var fragment = document.createElement('template');
                           fragment.innerHTML = transport.responseText || '';
                           renderable = !!fragment.content.querySelector('[data-renal-dosing-panel]');
                       }
                       if (renderable) {
                           panel.innerHTML = transport.responseText;
                       } else {
                           // Clear stale guidance, including on an initial failure, and keep a retry.
                           panel.innerHTML = '<div data-renal-dosing-unavailable><details open><summary>${carlos:forJavaScript(msg_renalUnavailable)}</summary><h3>Dosing Information <small><button type="button" class="btn btn-link">Refresh</button></small></h3><output>N/A</output></details></div>';
                           panel.querySelector('button').onclick = function() {
                               getRenalDosingInformation(divId, atcCode);
                           };
                       }
                   }
               }});
         }
         function getLUC(divId, randomId, din) {
             var panel = document.getElementById(divId);
             if (!panel) return;
             var url = ctx + "/rx/ViewLimitedUseCode";
             var params = "randomId=" + randomId + "&din=" + encodeURIComponent(din);
             CarlosAjax.updater({success: panel}, url, {
                 method: 'get',
                 parameters: params,
                 onSuccess: function (response) {
                     checkRxLookupFragment(panel, jsMsg.limitedUseLookupFailed, url, response);
                 },
                 onFailure: function (response) {
                     showRxLookupError(panel, jsMsg.limitedUseLookupFailed, response.status);
                 }
             });
         }

         function refreshDrugPrice(randomId, quantity) {
            var panel = document.getElementById('cost_' + randomId);
            if (!panel) return;
            if (/^[0-9]{8}$/.test(panel.dataset.din)) {
                getCost(panel.id, randomId, panel.dataset.din, quantity == null ? '' : quantity);
            } else {
                clearDrugPrice(panel.id);
            }
         }

         function clearDrugPrice(divId) {
            var costElement = document.getElementById(divId);
            if (!costElement) return null;
            var previousRequest = costElement._priceRequest;
            costElement._priceRequest = null;
            if (previousRequest) previousRequest.abort();
            costElement.textContent = '';
            return costElement;
         }

         function getCost(divId, randomId, din, qty) {
            var costElement = clearDrugPrice(divId);
            if (!costElement) return;
            var url = ctx + "/rx/ViewDrugPrice";
            var params = "randomId=" + randomId + "&din=" + encodeURIComponent(din) + "&qty=" + encodeURIComponent(qty);
            var request = CarlosAjax.updater({success: costElement}, url, {
                method: 'get',
                parameters: params,
                onSuccess: function (response) {
                    if (costElement._priceRequest !== request) {
                        response.responseText = null;
                        return;
                    }
                    checkRxLookupFragment(costElement, jsMsg.costLookupFailed, url, response);
                },
                onFailure: function (response) {
                    if (costElement._priceRequest === request) {
                        showRxLookupError(costElement, jsMsg.costLookupFailed, response.status);
                    }
                },
                onComplete: function () {
                    if (costElement._priceRequest === request) costElement._priceRequest = null;
                }
            });
            costElement._priceRequest = request;
         }

         function checkRxLookupFragment(panel, message, url, response) {
             // An expired session can return an HTTP 200 sign-in page. The updater
             // calls onSuccess before insertion, and skips a null response body.
             try {
                 var expected = new URL(url, window.location.href);
                 var actual = new URL(response.responseURL, window.location.href);
                 if (response.responseURL && actual.origin === expected.origin && actual.pathname === expected.pathname
                         && !/<(?:!doctype\s+html|html)\b/i.test(response.responseText || '')) return;
             } catch (invalidUrl) { /* An unrecognizable landing cannot confirm this lookup. */ }
             response.responseText = null;
             showRxLookupError(panel, message);
         }

         function showRxLookupError(panel, message, status) {
             var notice = document.createElement('span');
             notice.setAttribute('role', 'alert');
             notice.textContent = status > 0 ? message + ' (HTTP ' + status + ')' : message;
             panel.replaceChildren(notice);
         }

         function validateRxDate() {
         	var x = true;
             jQuery('input[name^="rxDate_"]:enabled').each(function(){
                 var str1  = jQuery(this).val();

                 var dt = str1.split("-");
                 if (dt.length>3) {
                 	jQuery(this).focus();
                     alert(jsMsg.startDateWrongFormat);
                     x = false;
                     return;
                 }

                 var dt1=1, mon1=0, yr1=parseInt(dt[0],10);
                 if (isNaN(yr1) || yr1<0 || yr1>9999) {
                 	jQuery(this).focus();
                     alert(jsMsg.startDateInvalidYear);
                     x = false;
                     return;
                 }
                 if (dt.length>1) {
                 	mon1 = parseInt(dt[1],10)-1;
                 	if (isNaN(mon1) || mon1<0 || mon1>11) {
                 		jQuery(this).focus();
                 		alert(jsMsg.startDateInvalidMonth);
                         x = false;
                         return;
                 	}
                 }
                 if (dt.length>2) {
                 	dt1 = parseInt(dt[2],10);
                     if (isNaN(dt1) || dt1<1 || dt1>31) {
                     	jQuery(this).focus();
                         alert(jsMsg.startDateInvalidDay);
                         x = false;
                         return;
                     }
                 }
                 if (dt.length === 3 && !RxInputValidation.fullDateIsReal(str1)) {
                     jQuery(this).focus();
                     alert(RxInputValidation.format(jsMsg.dateNotOnCalendar, str1));
                     x = false;
                     return;
                 }
                 var date1 = new Date(yr1, mon1, dt1);
                 var now  = new Date();

                 if(date1 > now) {
                 	jQuery(this).focus();
                     alert(jsMsg.startDateFuture + ' (' + str1 +')');
                     x = false;
                     return;
     	        }
             });
             return x;
         }

         


    function validateWrittenDate() {
    	var x = true;
        jQuery('input[name^="writtenDate_"]').each(function(){
            var str1  = jQuery(this).val();

            var dt = str1.split("-");
            if (dt.length>3) {
            	jQuery(this).focus();
                alert(jsMsg.writtenDateWrongFormat);
                x = false;
                return;
            }

            var dt1=1, mon1=0, yr1=parseInt(dt[0],10);
            if (isNaN(yr1) || yr1<0 || yr1>9999) {
            	jQuery(this).focus();
                alert(jsMsg.writtenDateInvalidYear);
                x = false;
                return;
            }
            if (dt.length>1) {
            	mon1 = parseInt(dt[1],10)-1;
            	if (isNaN(mon1) || mon1<0 || mon1>11) {
            		jQuery(this).focus();
            		alert(jsMsg.writtenDateInvalidMonth);
                    x = false;
                    return;
            	}
            }
            if (dt.length>2) {
            	dt1 = parseInt(dt[2],10);
                if (isNaN(dt1) || dt1<1 || dt1>31) {
                	jQuery(this).focus();
                    alert(jsMsg.writtenDateInvalidDay);
                    x = false;
                    return;
                }
                // The day-range check let 2026-02-31 through; the save then stored 2026-03-03,
                // a date the prescriber never entered (#5003). Refuse it and keep the card.
                if (!RxInputValidation.fullDateIsReal(str1)) {
                    jQuery(this).focus();
                    alert(RxInputValidation.format(jsMsg.dateNotOnCalendar, str1));
                    x = false;
                    return;
                }
            }
            var date1 = new Date(yr1, mon1, dt1);
            var now  = new Date();

            if(date1 > now) {
            	jQuery(this).focus();
                alert(jsMsg.writtenDateFuture + ' (' + str1 +')');
                x = false;
                return;
	        }
        });
        return x;
    }


    /**
     * Counts the medications staged on this page.
     *
     * Each staged card renders a drugName_<rand> input inside #drugForm; a ReRx box that was
     * only ticked produces none. This keys on the same drugName_ marker the server uses to
     * find staged drugs in RxWriteScript2Action.updateSaveAllDrugs(), so keep the two in sync.
     *
     * @returns {number} the number of staged medications
     */
    function countStagedMedications() {
        const form = document.getElementById('drugForm');
        return form ? form.querySelectorAll('input[name^="drugName_"]').length : 0;
    }

    // The prescription form and save controls are absent for read-only users.
    const rxSaveForm = document.getElementById('drugForm');
    const afterRxChecks = rxSaveForm && RxSaveChecks.create(rxSaveForm,
        document.getElementById('rxSaveStatus'), () => rxInteractionCheck.refresh(), checkAllergy);

    // Nothing staged: warn instead of posting an empty save (#3869). The ReRx selection is left
    // intact so the prescriber can still stage it; the server also refuses an empty save, and
    // only archives a ReRx source once its replacement is actually saved.
    // A ticked ReRx selection that was never staged is not part of the save: ask before saving
    // without it (the confirmation existed but no save path called it).
    function updateSaveAllDrugsPrintCheckContinue() {
        if (countStagedMedications() === 0) {
            alert(jsMsg.pleaseAddDrugFirst);
            return false;
        }
        afterRxChecks(updateSaveAllDrugsPrintContinue, showUnstagedReRxConfirmation);
    }

    function updateSaveAllDrugsCheckContinue() {
        if (countStagedMedications() === 0) {
            alert(jsMsg.pleaseAddDrugFirst);
            return false;
        }
        afterRxChecks(updateSaveAllDrugsContinue, showUnstagedReRxConfirmation);
    }

    const CONFIRMATION_MESSAGE = {
        SINGLE: jsMsg.unstagedReRxSingle,
        MULTIPLE: (count) => jsMsg.unstagedReRxMultiple.replace('{0}', count)
    };

    const SAVE_WARNING = jsMsg.saveWarning;
    const SAVE_PROMPT = jsMsg.savePrompt;

    function showUnstagedReRxConfirmation(onConfirm) {
        if (selectedReRxIDs.length === 0) {
            onConfirm();
            return;
        }

        const message = buildConfirmationMessage(selectedReRxIDs.length);
        if (confirm(message)) {
            cancelAndClearSelection(onConfirm);
        }
    }

    function buildConfirmationMessage(count) {
        const statusMessage = count === 1
            ? CONFIRMATION_MESSAGE.SINGLE
            : CONFIRMATION_MESSAGE.MULTIPLE(count);
        // Each locale's key is the whole first sentence; a word added here would stay in English.
        return statusMessage + "\n" + SAVE_WARNING + "\n" + SAVE_PROMPT;
    }

<%--	<%--%>
<%--		ArrayList<Object> args = new ArrayList<Object>();--%>
<%--		args.add(String.valueOf(demoNo));--%>
<%--		args.add(providerNo);--%>

<%--		Study myMeds = StudyFactory.getFactoryInstance().makeStudy(Study.MYMEDS, args);--%>
<%--		out.write(myMeds.printInitcode());--%>
<%--	%>--%>


    function updateSaveAllDrugsPrintContinue(){
        if (!validateCardProperties()) return false;
    	if(!validateWrittenDate()) {
    		return false;
    	}
		if(!validateRxDate()) {
    		return false;
    	}

		<%if (CarlosProperties.getInstance().isPropertyActive("rx_strict_med_term")) {%>
		if(!checkMedTerm()){
			return false;
		}
		<%}%>
		setPharmacyId();
        // The search box is not prescription data; submitting it again can trigger
        // WAF signatures even though the staged drug's name has a prose exclusion.
        var saveFields = new FormData(document.getElementById('drugForm'));
        saveFields.delete('searchString');
        var data=new URLSearchParams(saveFields).toString();
        var url= ctx + "/rx/WriteScript?parameterValue=updateSaveAllDrugs&rand="+ Math.floor(Math.random()*10001);
        CarlosAjax.request(url,
        {method: 'post',postBody:data,synchronous:true,
          requestHeaders: { 'Accept': 'application/json' },
            onSuccess:function(transport){
                const hasDrugs = jQuery("[id^='drugName_']").length > 0;
                if (hasDrugs) {
                    openSavedPrescriptionPreview(transport);
                } else {
                    alert(jsMsg.pleaseAddDrugFirst);
                }
            },
            // The server refuses (409) a save that does not name an open Rx window's patient, e.g.
            // after the session's per-patient state was dropped. Say so: failing silently leaves
            // the prescriber believing the prescription was saved (#3875).
            onFailure: reportRefusedSave});
        return false;
    }
    
    function updateSaveAllDrugsContinue(){
        if (!validateCardProperties()) return false;
    	if(!validateWrittenDate()) {
    		return false;
    	}
		if(!validateRxDate()) {
    		return false;
    	}
		
		<%if (CarlosProperties.getInstance().isPropertyActive("rx_strict_med_term")) {%>
		if(!checkMedTerm()){
			return false;
		}
		<%}%>		
		setPharmacyId();
        // The search box is not prescription data; submitting it again can trigger
        // WAF signatures even though the staged drug's name has a prose exclusion.
        var saveFields = new FormData(document.getElementById('drugForm'));
        saveFields.delete('searchString');
        var data=new URLSearchParams(saveFields).toString() + '&clearSaved=true';
        var url= ctx + "/rx/WriteScript?parameterValue=updateSaveAllDrugs&rand="+ Math.floor(Math.random()*10001);
        CarlosAjax.request(url,
        {method: 'post',postBody:data,synchronous:true,
            requestHeaders: { 'Accept': 'application/json' },
            onSuccess:function(transport){
                // The save removes its persisted cards while holding the workspace lock. A
                // separate clearStash request could delete a draft staged by another window.
                var saved;
                try { saved = JSON.parse(transport.responseText); } catch (error) { saved = null; }
                if (!saved || !/^[1-9]\d*$/.test(String(saved.scriptId))) {
                    reportRefusedSave(transport);
                    return;
                }
                rxSaveNeedsReconciliation = false;
                refreshDrugProfile();
                clearStashDisplay();
            },
            onFailure: reportRefusedSave});
        return false;
    }

    /**
     * Error codes updateSaveAllDrugs sends with a 5xx status only when it refuses a save before
     * writing anything. Any other 5xx may follow a commit (#5686).
     */
    var RX_SAVE_PRE_WRITE_ERRORS = ['RX_DRAFT_VALIDATION_FAILED'];
    var rxSaveNeedsReconciliation = false;
    /**
     * Set once this page shows cards whose rendered versions the server has consumed and will not
     * give back: an earlier version of them was saved, or their save cannot be settled from here.
     * Nothing this page sends for those cards can succeed any more.
     */
    var rxPageNeedsReopen = false;

    /**
     * Shows the standing recovery notice: what happened and the way on. An alert alone left the
     * page where every further Save or Remove was refused, with a manual reload the only way out.
     *
     * @param {string} message the translated explanation
     * @param {(string|number)} [scriptId] a prescription this page saved, offered for printing
     */
    function showRxRecoveryNotice(message, scriptId) {
        if (typeof document === 'undefined') return;
        var notice = document.getElementById('rxRecoveryNotice');
        if (!notice) return;
        document.getElementById('rxRecoveryMessage').textContent = message;
        var openSaved = document.getElementById('rxRecoveryOpenSaved');
        var canOpen = /^[1-9]\d*$/.test(String(scriptId));
        // Offered, never opened unasked: opening for print can sign the prescription.
        openSaved.onclick = canOpen ? function () { popForm2(scriptId, true); } : null;
        openSaved.style.display = canOpen ? '' : 'none';
        notice.style.display = '';
    }

    /** Reopens prescribing for this patient: the server drops saved cards and renders current drafts. */
    function reopenRxPage() {
        window.location.href = RxPatientContext.withPatient(ctx + "/rx/choosePatient");
    }

    /**
     * Brings the page in line with a save the server confirms it already stored unchanged, as the
     * lost reply would have. Cards the server still keeps staged (Save And Print keeps them for
     * correction) take their acknowledged versions, so they can be saved or removed again; any
     * other spent cards leave the page. Nothing unsaved is lost: the server answers "already saved"
     * only when this page posted exactly what was stored.
     *
     * @param {Object} saved the RX_ALREADY_SAVED answer: scriptId and, optionally, draftRevisions
     */
    function acknowledgeSavedCards(saved) {
        if (typeof document === 'undefined') return;
        var form = document.getElementById('drugForm');
        var revisions = saved && saved.draftRevisions ? saved.draftRevisions : {};
        var keys = Object.keys(revisions).filter(function (key) { return /^[0-9]+$/.test(key); });
        if (form && keys.length) {
            keys.forEach(function (key) {
                var field = form.elements.namedItem('draftRevision_' + key);
                if (field) field.value = revisions[key];
                var acknowledgement = document.getElementById('calculationAck_' + key);
                if (acknowledgement) acknowledgement.value = '0';
                var card = document.getElementById('set_' + key);
                if (card) {
                    card._rxSequence = 0;
                    card._rxObservedSequence = 0;
                    if (card.dataset) card.dataset.calculationSequence = '0';
                }
            });
        } else {
            clearStashDisplay();
        }
        showRxRecoveryNotice(jsMsg.alreadySaved, saved ? saved.scriptId : null);
    }

    /**
     * Whether a save the server did not confirm may still have committed (#5686). Only a refusal
     * proves nothing was written, so only a refusal may be reported as NOT saved:
     * - a 4xx: the action, a filter (login, CSRFGuard, method guard), the WAF or the proxy refused
     *   the request before the action wrote anything;
     * - a 5xx naming one of RX_SAVE_PRE_WRITE_ERRORS;
     * - a 2xx from another page: a login or facility-selection redirect, followed by the XHR,
     *   means the request never reached the save action.
     * Everything else may follow a commit, and a retry can then issue a duplicate prescription:
     * no response at all (status 0: a lost or aborted reply, a timeout, a network failure), any
     * other 5xx (the action can fail after its transaction commits, and a proxy can time out while
     * Tomcat completes the save) and a 2xx from the save action without the saved script id.
     *
     * @param {Object} transport the CarlosAjax transport of the request, or nothing
     * @return {boolean} true when the prescriber must check the medication profile before retrying
     */
    function isUncertainSaveOutcome(transport) {
        var status = transport ? Number(transport.status) : 0;
        if (!(status > 0)) return true;
        if (status >= 400 && status < 500) return false;
        if (status >= 500) {
            var error = transport.responseJSON ? transport.responseJSON.error : null;
            return RX_SAVE_PRE_WRITE_ERRORS.indexOf(error) === -1;
        }
        var landed = String(transport.responseURL || '').split(/[?#]/)[0];
        return !(status < 300 && landed && !/\/rx\/WriteScript$/.test(landed));
    }

    /**
     * Tells the prescriber a save was not confirmed. A definite refusal says the prescription was
     * NOT saved: updateSaveAllDrugs answers 409 when the request does not name the patient of an
     * open Rx window (per-patient Rx state, #3875). An outcome that may follow a commit says so
     * instead and reloads the medication profile to check against (#5686).
     *
     * @param {Object} transport the CarlosAjax transport of the failed or unconfirmed request
     */
    function reportRefusedSave(transport) {
        if (transport && transport.responseJSON && transport.responseJSON.error === 'RX_DRAFT_REVIEW_REQUIRED') {
            rxSaveNeedsReconciliation = false;
            alert('${carlos:forJavaScript(msg_rxDraftReviewRequired)}');
            reopenRxPage();
        } else if (transport && transport.responseJSON
                && /^RX_(ALREADY_SAVED|SAVED_EARLIER_VERSION)$/.test(transport.responseJSON.error)) {
            // The draft these cards were rendered from is saved, so the outcome is known. Whether
            // this request is that save again or an edit of it is the server's call, from what was
            // posted: an edit is neither "already saved" (it is not) nor "may be saved".
            var editedSinceSaved = transport.responseJSON.error === 'RX_SAVED_EARLIER_VERSION';
            alert(editedSinceSaved ? jsMsg.earlierVersionSaved : jsMsg.alreadySaved);
            rxSaveNeedsReconciliation = false;
            refreshDrugProfile();
            if (editedSinceSaved) {
                // The edited cards stay on screen to read from; they cannot be saved from here.
                rxPageNeedsReopen = true;
                showRxRecoveryNotice(jsMsg.earlierVersionSaved);
            } else {
                acknowledgeSavedCards(transport.responseJSON);
            }
        } else if (rxSaveNeedsReconciliation) {
            // A later CSRF/login/stale refusal cannot establish the outcome of the earlier attempt.
            alert(jsMsg.saveUncertain);
            refreshDrugProfile();
            // A conflict on top of it means the server no longer accepts these cards from here.
            if (transport && transport.status === 409) showRxRecoveryNotice(jsMsg.reopenToContinue);
        } else if (transport && transport.responseJSON && transport.responseJSON.error === 'RX_SOURCE_CHANGED') {
            alert(jsMsg.sourceChanged);
            refreshDrugProfile();
        } else if (transport && transport.responseJSON && transport.responseJSON.error === 'RX_SAVE_OUTCOME_UNKNOWN') {
            // The server holds these cards locked under versions this page was never given.
            rxSaveNeedsReconciliation = true;
            rxPageNeedsReopen = true;
            alert(jsMsg.saveUncertain);
            refreshDrugProfile();
            showRxRecoveryNotice(jsMsg.reopenToContinue);
        } else if (transport && transport.responseJSON && transport.responseJSON.error === 'INCOMPLETE_RX_SAVE') {
            alert(jsMsg.saveIncomplete);
        } else if (transport && transport.status === 409 && transport.responseJSON
                && transport.responseJSON.error === 'STALE_RX_STASH') {
            alert(jsMsg.staleDraft);
        } else if (transport && transport.status === 409) {
            var dispensing = typeof transport.getResponseHeader === 'function'
                && transport.getResponseHeader('X-Carlos-Rx-Review') === 'dispensing';
            alert(dispensing ? jsMsg.dispensingReviewRequired : jsMsg.saveRefused);
        } else if (transport && transport.responseJSON && /^INVALID_RX_PICKUP_(DATE|TIME)$/.test(transport.responseJSON.error)) {
            var kind = transport.responseJSON.error === 'INVALID_RX_PICKUP_TIME' ? 'time' : 'date';
            var badPickup = jQuery('input[name^="' + (kind === 'time' ? 'pickupTime_' : 'pickupDate_') + '"]').filter(function () {
                return !(kind === 'time' ? RxInputValidation.pickupTime(this.value) : RxInputValidation.pickupDate(this.value)).ok;
            }).first();
            alert(RxInputValidation.format(kind === 'time' ? jsMsg.pickupTimeInvalid : jsMsg.pickupDateInvalid,
                badPickup.length ? badPickup.val() : ''));
            if (badPickup.length) badPickup.focus();
        } else if (transport && transport.responseJSON && transport.responseJSON.error === 'INVALID_RX_DOSE_RANGE') {
            alert(jsMsg.doseRangeInvalid);
        } else if (transport?.responseJSON?.error === 'AMBIGUOUS_RX_DIRECTIONS') {
            alert(transport.responseJSON.message);
        } else if (transport && transport.responseJSON && transport.responseJSON.error === 'INVALID_RX_DRAFT') {
            alert(jsMsg.invalidDraft);
        } else if (transport && transport.responseJSON && transport.responseJSON.error === 'INVALID_FAVORITE_END_DATE') {
            var cardId = transport.responseJSON.cardId;
            var courseEnd = document.getElementById('favoriteCourseEnd_' + cardId);
            var endDate = document.getElementById('favoriteEndDate_' + cardId);
            if (courseEnd) courseEnd.hidden = false;
            alert(jsMsg.favoriteCourseEndDate);
            if (endDate) endDate.focus();
        } else if (transport && transport.responseJSON && transport.responseJSON.error === 'INVALID_RX_DATE') {
            // The server refused a written/start date that is not a real day (#5003); the cards
            // stay staged, so point at the field to correct.
            var badDate = jQuery('input[name^="writtenDate_"], input[name^="rxDate_"]').filter(function () {
                return !RxInputValidation.fullDateIsReal(this.value);
            }).first();
            alert(RxInputValidation.format(jsMsg.dateNotOnCalendar, badDate.length ? badDate.val() : ''));
            if (badDate.length) badDate.focus();
        } else if (isUncertainSaveOutcome(transport)) {
            // The staged cards stay as they are: an unsaved draft must survive, and the server
            // refuses a replay of cards a committed save consumed. The profile is reloaded after
            // the alert, which blocks the page, so it shows what the server now holds.
            var status = transport ? Number(transport.status) : 0;
            rxSaveNeedsReconciliation = true;
            alert(jsMsg.saveUncertain + (status > 0 ? ' (HTTP ' + status + ')' : ''));
            refreshDrugProfile();
        } else {
            alert(jsMsg.saveRefused + ' (HTTP ' + (transport ? transport.status : '?') + ')');
        }
    }
    
    /**
    * Gets the selected preferred pharmacy id and then sets it into the 
    * rxPharmacyId hidden input for submission with each drug in 
    * a prescription. 
    */
    function setPharmacyId() {
    	var selectedPharmacy = jQuery("#Calcs option:selected").val();
    	var selectedPharmacyId = "";
    	if(selectedPharmacy) {
    		selectedPharmacyId = JSON.parse(selectedPharmacy).id;
    	}
    	jQuery("#rxPharmacyId").val(selectedPharmacyId);	
    }

function checkEnterSendRx(){
        popupRxSearchWindow();
        return false;
}


<%if (CarlosProperties.getInstance().isPropertyActive("rx_strict_med_term")) {%>
function checkMedTerm(){
	
	var firstUnanswered = null;
	jQuery("fieldset[id^='set_']").each(function() {
	    var randId = jQuery( this ).attr("id").replace('set_','');
	    // Every card is asked, so that each one without an answer is marked.
	    if (!isMedTermChecked(randId) && firstUnanswered === null) {
	        firstUnanswered = randId;
	    }
	});
	
	if(firstUnanswered === null){
		return true;
	}
	alert(jsMsg.reviewDrugSpecifyTerm);
	jQuery("#longTermY_" + firstUnanswered).focus();
	return false;
}// end checkMedTerm

function isMedTermChecked(rnd){
	var termChecked = false;
	var longTermY = jQuery("#longTermY_" + rnd);
	var longTermN = jQuery("#longTermN_" + rnd);
	
	var shortTerm = jQuery("#shortTerm_" + rnd);
	var medTermWrap = jQuery("#medTerm_" + rnd);
		
	if(longTermY.is(":checked") || longTermN.is(":checked")) {
		termChecked = true;
		medTermWrap.css('color', 'black');	
	} else {
		termChecked = false; 
		medTermWrap.css('color', 'red');
	}
	
	return termChecked;
}

<%} //end rx_strict_med_term check %>


function medTermCheckOne(rnd, el){
	var longTerm = jQuery("#longTerm_" + rnd);
	var shortTerm = jQuery("#shortTerm_" + rnd);

	if(el.prop( "checked" )){
		if(el.attr("id")=="longTerm_" + rnd){
			shortTerm.attr("checked",false);
		}else{
			longTerm.attr("checked",false);
		}
	}	
}


jQuery( document ).ready(function() {
	jQuery( document ).on( 'change', '.med-term', function() {
	    var randId = jQuery( this ).attr("id").split("_").pop();
 	   
	    <%if (CarlosProperties.getInstance().isPropertyActive("rx_strict_med_term")) {%>   
	    isMedTermChecked(randId);
	    <%}%>
    });
});

function updateShortTerm(rand,val) {
	if(val) {
		jQuery("#shortTerm_" + rand).prop("checked",true);
	} else {
		jQuery("#shortTerm_" + rand).prop("checked",false);
	}
	
}

function updateLongTerm(rand,repeatEl) {
	<% if("true".equals(CarlosProperties.getInstance().getProperty("rx_select_long_term_when_repeat", "true"))) { %>
	let repeats = jQuery('#repeats_' + rand).val().trim();
	if(!isNaN(repeats) && repeats > 0) {
		jQuery("#longTermY_" + rand).prop("checked",true);
	}
	<% } %>
}


</script>
    <script language="javascript" src="<%= request.getContextPath() %>/commons/scripts/sort_table/css.js"></script>
    <script language="javascript" src="<%= request.getContextPath() %>/commons/scripts/sort_table/common.js"></script>
    <script language="javascript" src="<%= request.getContextPath() %>/commons/scripts/sort_table/standardista-table-sorting.js"></script>
</body>
</html>
