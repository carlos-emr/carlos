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
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="https://owasp.org/www-project-csrfguard/Owasp.CsrfGuard.tld" prefix="csrf" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="admin.admin.scheduleSettingTitle" var="scheduleSettingTitle"/>
<fmt:message key="admin.admin.baseURLSettingTitle" var="baseUrlSettingTitle"/>
<carlos:scriptPolicy/>
<!DOCTYPE html PUBLIC "-//W3C//DTD XHTML 1.0 Strict//EN"
"http://www.w3.org/TR/xhtml1/DTD/xhtml1-strict.dtd">
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="admin.admin.page.title"/> Start Time : <carlos:encode value="${page.startTime}"/></title>
    <carlos:stylesheet href="/share/css/OscarStandardLayout.css"/>
    <carlos:stylesheet href="/css/fontawesome-all.min.css"/>
    <carlos:stylesheet href="/css/admin/admin.css"/>
    <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery-compat.js" defer="defer"/>
    <carlos:script src="/js/global.js" defer="defer"/>
    <carlos:script src="/share/javascript/Oscar.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/admin/admin.js" defer="defer"/>
    <c:if test="${not empty page.customAdminScript}">
        <carlos:script src="${page.customAdminScript}" defer="defer"/>
    </c:if>
</head>

<body class="BodyStyle">

<div class="title"><fmt:message key="admin.admin.page.title"/></div>

<div class="logoutBox">
    <c:if test="${page.showLogout}">
        <a href="${pageContext.request.contextPath}/logoutPage"><fmt:message key="global.btnLogout"/></a>&nbsp;
    </c:if>
</div>

<!-- #USER MANAGEMENT -->
<c:if test="${page.showUserManagement}">
    <div class="adminBox">
        <h3>&nbsp;<fmt:message key="admin.admin.UserManagement"/></h3>
        <ul>
            <li><a href="${pageContext.request.contextPath}/admin/ViewProviderAddARecordHtm"><fmt:message key="admin.admin.btnAddProvider"/></a></li>
            <li><a href="${pageContext.request.contextPath}/admin/ViewProviderSearchRecordsHtm"><fmt:message key="admin.admin.btnSearchProvider"/></a></li>
            <li><a href="${pageContext.request.contextPath}/admin/ViewSecurityAddARecord"><fmt:message key="admin.admin.btnAddLogin"/></a></li>
            <li><a href="${pageContext.request.contextPath}/admin/ViewSecuritySearchRecordsHtm"><fmt:message key="admin.admin.btnSearchLogin"/></a></li>
            <li><a href="${pageContext.request.contextPath}/admin/ProviderRole" data-on-click="open-window" data-window="groupno" data-window-size="700x500"><fmt:message key="admin.admin.assignRole"/></a></li>
            <c:if test="${page.showUnlockAccount}">
                <li><a href="${pageContext.request.contextPath}/admin/UnLock" data-on-click="open-window" data-window="groupno" data-window-size="800x500"><fmt:message key="admin.admin.unlockAcct"/></a></li>
            </c:if>
        </ul>
    </div>
</c:if>
<!-- #USER MANAGEMENT END -->

<!-- #BILLING -->
<c:if test="${page.showBillingSection}">
    <div class="adminBox">
        <h3>&nbsp;<fmt:message key="admin.admin.billing"/></h3>
        <ul>
            <c:if test="${page.showBillingAdmin}">
                <c:if test="${page.bcBilling}">
                    <c:if test="${page.canWriteAdminBilling}">
                        <li><a href="${pageContext.request.contextPath}/billing/CA/ON/ManageBillingform" data-on-click="open-window" data-window="groupno" data-window-size="1000x700"><fmt:message key="admin.admin.ManageBillFrm"/></a></li>
                    </c:if>
                    <c:if test="${page.canReadBilling}">
                        <li><a href="${pageContext.request.contextPath}/billing/CA/BC/ViewBillingPrivateCodeAdjust" data-on-click="open-window" data-window="groupno" data-window-size="900x600"><fmt:message key="admin.admin.ManagePrivFrm"/></a></li>
                        <li><a href="${pageContext.request.contextPath}/billing/CA/BC/privateBilling/Statements" data-on-click="open-window" data-window="groupno" data-window-size="1000x700"><fmt:message key="admin.admin.PrivateBillingStatement"/></a></li>
                        <c:if test="${page.bcBillingCodeManagement}">
                            <li><a href="${pageContext.request.contextPath}/billing/CA/BC/ViewBillingCodeAdjust" data-on-click="open-window" data-window="groupno" data-window-size="900x600"><fmt:message key="admin.admin.ManageBillCodes"/></a></li>
                        </c:if>
                        <li><a href="${pageContext.request.contextPath}/billing/CA/BC/showServiceCodeAssocs" data-on-click="open-window" data-window="groupno" data-window-size="600x600"><fmt:message key="admin.admin.ManageServiceDiagnosticCodeAssoc"/></a></li>
                    </c:if>
                    <c:if test="${page.canWriteBilling}">
                        <li><a href="${pageContext.request.contextPath}/billing/CA/BC/supServiceCodeAssocAction" data-on-click="open-window" data-window="groupno" data-window-size="500x600"><fmt:message key="admin.admin.ManageProcedureFeeCodeAssoc"/></a></li>
                    </c:if>
                    <c:if test="${page.canReadBilling}">
                        <li><a href="${pageContext.request.contextPath}/billing/CA/BC/ViewBillingManageReferralDoc" data-on-click="open-window" data-window="groupno" data-window-size="1000x700"><fmt:message key="admin.admin.ManageReferralDoc"/></a></li>
                    </c:if>
                    <li><a href="${pageContext.request.contextPath}/billing/CA/BC/GenerateTeleplanFile" data-on-click="open-window" data-window="groupno" data-window-size="1000x700"><fmt:message key="admin.admin.genTeleplanFile2"/></a></li>
                    <c:if test="${page.canReadBilling}">
                        <li><a href="${pageContext.request.contextPath}/billing/CA/BC/SimulateTeleplanFile" data-on-click="open-window" data-window="groupno" data-window-size="720x800"><fmt:message key="admin.admin.simulateSubFile2"/></a></li>
                    </c:if>
                    <li><a href="${pageContext.request.contextPath}/billing/CA/BC/ManageTeleplan" data-on-click="open-window" data-window="groupno" data-window-size="1000x800"><fmt:message key="admin.admin.manageTeleplan"/></a></li>
                    <li><a href="${pageContext.request.contextPath}/billing/CA/BC/ViewBillingTA" data-on-click="open-window" data-window="groupno" data-window-size="800x600"><fmt:message key="admin.admin.uploadRemittance"/></a></li>
                    <li><a href="${pageContext.request.contextPath}/billing/CA/BC/ViewReconcileReports" data-on-click="open-window" data-window="groupno" data-window-size="800x600"><fmt:message key="admin.admin.reconciliationReports"/></a></li>
                    <li><a href="${pageContext.request.contextPath}/billing/CA/BC/ViewBillingAccountReports" data-on-click="admin.openBillStatus" data-window="groupno" data-window-width="425" data-window-height="375"><fmt:message key="admin.admin.AccountingRpts"/></a></li>
                    <c:if test="${page.canWriteBilling}">
                        <li><a href="${pageContext.request.contextPath}/billing/CA/BC/reprocessBill" data-on-click="open-window" data-window="groupno" data-window-size="1000x800"><fmt:message key="admin.admin.editInvoices"/></a></li>
                        <li><a href="${pageContext.request.contextPath}/billing/CA/BC/ViewSettleBG" data-on-click="open-window" data-window="groupno" data-window-size="300x200"><fmt:message key="admin.admin.settlePaidClaims"/></a></li>
                        <li><a href="${pageContext.request.contextPath}/quickBillingBC" data-on-click="open-window" data-window="groupno" data-window-size="900x500">BC MSP Quick Billing</a></li>
                    </c:if>
                </c:if>
                <c:if test="${page.onBilling}">
                    <c:if test="${page.canWriteAdminBilling}">
                        <li><a href="${pageContext.request.contextPath}/billing/CA/ON/ViewBenefitScheduleUpload" data-on-click="open-window" data-window="groupno" data-window-size="1000x700"><fmt:message key="admin.admin.scheduleOfBenefits"/></a></li>
                        <li><a href="${pageContext.request.contextPath}/billing/CA/ON/AddEditServiceCode" data-on-click="open-window" data-window="groupno" data-window-size="600x300"><fmt:message key="admin.admin.manageBillingServiceCode"/></a></li>
                        <li><a href="${pageContext.request.contextPath}/billing/CA/ON/ViewBillingONEditPrivateCode" data-on-click="open-window" data-window="groupno" data-window-size="600x300"><fmt:message key="admin.admin.managePrivBillingCode"/></a></li>
                    </c:if>
                    <li><a href="${pageContext.request.contextPath}/admin/manageCSSStyles" data-on-click="open-window" data-window="groupno" data-window-size="1000x700"><fmt:message key="admin.admin.manageCodeStyles"/></a></li>
                    <c:if test="${page.canWriteAdminBilling}">
                        <li><a href="${pageContext.request.contextPath}/admin/GstControl"><fmt:message key="admin.admin.manageGSTControl"/></a></li>
                        <li><a href="${pageContext.request.contextPath}/admin/GstReport"><fmt:message key="admin.admin.gstReport"/></a></li>
                        <li><a href="${pageContext.request.contextPath}/billing/CA/ON/ManageBillingLocation" data-on-click="open-window" data-window="groupno" data-window-size="1000x700"><fmt:message key="admin.admin.btnAddBillingLocation"/></a></li>
                        <li><a href="${pageContext.request.contextPath}/billing/CA/ON/ManageBillingform" data-on-click="open-window" data-window="groupno" data-window-size="1000x700"><fmt:message key="admin.admin.btnManageBillingForm"/></a></li>
                    </c:if>
                    <c:if test="${page.canReadBilling}">
                        <li><a href="${pageContext.request.contextPath}/billing/CA/ON/ViewBillingOHIPsimulation" data-on-click="open-window" data-window="groupno" data-window-size="700x700"><fmt:message key="admin.admin.btnSimulationOHIPDiskette"/></a></li>
                        <li><a href="${pageContext.request.contextPath}/billing/CA/ON/ViewBillingONMRI" data-on-click="open-window" data-window="groupno" data-window-size="720x700"><fmt:message key="admin.admin.btnGenerateOHIPDiskette"/></a></li>
                    </c:if>
                    <c:if test="${page.canWriteBilling}">
                        <li><a href="${pageContext.request.contextPath}/billing/CA/ON/BillingONCorrection?billing_no=" data-on-click="open-window" data-window="groupno" data-window-size="640x700"><fmt:message key="admin.admin.btnBillingCorrection"/></a></li>
                        <li><a href="${pageContext.request.contextPath}/billing/CA/ON/BatchBill?service_code=all" data-on-click="open-window" data-window="groupno" data-window-size="820x700"><fmt:message key="admin.admin.btnBatchBilling"/></a></li>
                    </c:if>
                    <c:if test="${page.canReadBilling}">
                        <li><a href="${pageContext.request.contextPath}/billing/CA/ON/ViewInrReportINR?provider_no=all" data-on-click="open-window" data-window="groupno" data-window-size="640x700"><fmt:message key="admin.admin.btnINRBatchBilling"/></a></li>
                    </c:if>
                    <c:if test="${page.canWriteAdminBilling}">
                        <li><a href="${pageContext.request.contextPath}/billing/CA/ON/BillingONUpload" data-on-click="open-window" data-window="groupno" data-window-size="900x600"><fmt:message key="admin.admin.uploadMOHFile"/></a></li>
                        <c:if test="${page.mohFileManagementEnabled}">
                            <li><a href="${pageContext.request.contextPath}/billing/CA/ON/moveMOHFiles" data-on-click="open-window" data-window="groupno" data-window-size="900x600"><fmt:message key="admin.admin.viewMOHFiles"/></a></li>
                        </c:if>
                    </c:if>
                    <c:if test="${page.canReadBilling}">
                        <li><a href="${pageContext.request.contextPath}/billing/CA/ON/ViewGenRA" data-on-click="open-window" data-window="groupno" data-window-size="900x600"><fmt:message key="admin.admin.btnBillingReconciliation"/></a></li>
                    </c:if>
                    <li><a href="${pageContext.request.contextPath}/mcedt/kaimcedt" data-on-click="open-window" data-window="groupno" data-window-size="1000x800"><fmt:message key="admin.admin.mcedt.mailbox"/></a></li>
                    <c:if test="${page.canReadBilling}">
                        <li><a href="${pageContext.request.contextPath}/billing/CA/ON/ViewBillingONStatus" data-on-click="open-window" data-window="groupno" data-window-size="1000x800"><fmt:message key="admin.admin.invoiceRpts"/></a></li>
                        <li><a href="${pageContext.request.contextPath}/billing/CA/ON/endYearStatement" data-on-click="open-window" data-window="groupno" data-window-size="1000x700"><fmt:message key="admin.admin.endYearStatement"/></a></li>
                    </c:if>
                    <c:if test="${page.rmaEnabled}">
                        <li><a href="${pageContext.request.contextPath}/admin/ViewClinicNbrManage" data-on-click="open-window" data-window="groupno" data-window-size="750x300">Manage Clinic NBR Codes</a></li>
                    </c:if>
                    <c:if test="${page.canWriteBilling}">
                        <li><a href="${pageContext.request.contextPath}/billing/CA/ON/managePaymentType" data-on-click="open-window" data-window="groupno" data-window-size="750x300"><fmt:message key="admin.admin.managePaymentType"/></a></li>
                    </c:if>
                </c:if>
            </c:if>
            <c:if test="${page.onBilling}">
                <li><a href="${pageContext.request.contextPath}/billing/CA/ON/BillingONPayment" data-on-click="open-window" data-window="groupno" data-window-size="1000x800"><fmt:message key="admin.admin.paymentReceived"/></a></li>
            </c:if>
        </ul>
    </div>
</c:if>
<!-- #BILLING END -->

<!-- #LABS/INBOX -->
<c:if test="${page.showLabsInbox}">
    <div class="adminBox">
        <h3>&nbsp;<fmt:message key="admin.admin.LabsInbox"/></h3>
        <ul>
            <li><a href="${pageContext.request.contextPath}/lab/CA/ALL/ViewInsideLabUpload" data-on-click="open-window" data-window="groupno" data-window-size="1000x800"><fmt:message key="admin.admin.hl7LabUpload"/></a></li>
            <c:if test="${page.oldLabUpload}">
                <li><a href="${pageContext.request.contextPath}/lab/labUpload" data-on-click="open-window" data-window="groupno" data-window-size="1000x800"><fmt:message key="admin.admin.oldLabUpload"/></a></li>
            </c:if>
            <c:if test="${page.pathnetLabs and page.canWriteLab}">
                <li><a href="${pageContext.request.contextPath}/lab/CA/BC/ViewIndex">PathNet Patient Linking</a></li>
            </c:if>
            <c:if test="${page.canWriteLab}">
                <li><a href="${pageContext.request.contextPath}/admin/labForwardingRules" data-on-click="open-window" data-window="groupno" data-window-size="1000x800"><fmt:message key="admin.admin.labFwdRules"/></a></li>
            </c:if>
            <li><a href="${pageContext.request.contextPath}/admin/ViewAddQueue" data-on-click="open-window" data-window="groupno" data-window-size="800x550"><fmt:message key="admin.admin.AddNewQueue"/></a></li>
        </ul>
    </div>
</c:if>
<!-- #LABS/INBOX END -->

<!-- #FORMS/EFORMS -->
<c:if test="${page.showFormsEforms}">
    <div class="adminBox">
        <h3>&nbsp;<fmt:message key="admin.admin.FormsEforms"/></h3>
        <ul>
            <li><a href="${pageContext.request.contextPath}/form/setupSelect" data-on-click="open-window" data-window="groupno" data-window-size="1000x500"><fmt:message key="admin.admin.btnSelectForm"/></a></li>
            <li><a href="${pageContext.request.contextPath}/form/nativeHandlers" data-on-click="open-window" data-window="groupno" data-window-size="1200x700"><fmt:message key="form.engine.report.title"/></a></li>
            <c:if test="${page.canWriteFormsEforms}">
                <li><a href="${pageContext.request.contextPath}/form/formXmlUpload" data-on-click="open-window" data-window="groupno" data-window-size="1000x500"><fmt:message key="admin.admin.btnImportFormData"/></a></li>
            </c:if>
            <c:if test="${page.canWriteEFormLibrary}">
                <li><a href="${pageContext.request.contextPath}/eform/efmformmanager"><fmt:message key="admin.admin.btnUploadForm"/></a></li>
                <li><a href="${pageContext.request.contextPath}/eform/efmimagemanager"><fmt:message key="admin.admin.btnUploadImage"/></a></li>
                <li><a href="${pageContext.request.contextPath}/eform/efmmanageformgroups"><fmt:message key="admin.admin.frmGroups"/></a></li>
            </c:if>
            <li><a href="${pageContext.request.contextPath}/eform/efmmanageindependent"><fmt:message key="admin.admin.frmIndependent"/></a></li>
            <c:if test="${page.canReadFieldNote}">
                <li><a href="${pageContext.request.contextPath}/eform/fieldNoteReport/fieldnotereport" data-on-click="open-window" data-window="groupno" data-window-size="900x600"><fmt:message key="admin.admin.fieldNoteReport"/></a></li>
            </c:if>
        </ul>
    </div>
</c:if>
<!-- #FORMS/EFORMS END -->

<!-- #REPORTS -->
<c:if test="${page.showReports}">
    <div class="adminBox">
        <h3>&nbsp;<fmt:message key="admin.admin.oscarReport"/></h3>
        <ul>
            <li><a href="${pageContext.request.contextPath}/oscarReport/RptByExample" data-on-click="open-window" data-window="groupno" data-window-size="900x600"><fmt:message key="admin.admin.btnQueryByExample"/></a></li>
            <li><a href="${pageContext.request.contextPath}/oscarReport/reportByTemplate/ViewHomePage"><fmt:message key="admin.admin.rptbyTemplate"/></a></li>
            <li>
                <a href="${pageContext.request.contextPath}/oscarReport/DbReportAgeSex" data-on-click="admin.postToPopup" data-form-id="ageSexForm" data-window-size="900x600"><fmt:message key="admin.admin.btnAgeSexReport"/></a>
                <form id="ageSexForm" method="post" action="${pageContext.request.contextPath}/oscarReport/DbReportAgeSex" target="groupno" class="admin-hidden-form">
                    <input type="hidden" name="<csrf:tokenname/>" value="<csrf:tokenvalue/>">
                </form>
            </li>
            <c:if test="${page.onBilling}">
                <li><a href="${pageContext.request.contextPath}/oscarReport/ViewOscarReportVisitControl" data-on-click="open-window" data-window="groupno" data-window-size="900x600"><fmt:message key="admin.admin.btnVisitReport"/></a></li>
                <li><a href="${pageContext.request.contextPath}/oscarReport/ViewOscarReportCatchment" data-on-click="open-window" data-window="groupno" data-window-size="900x600"><fmt:message key="admin.admin.btnPCNCatchmentReport"/></a></li>
                <li><a href="${pageContext.request.contextPath}/oscarReport/FluBilling?orderby=" data-on-click="open-window" data-window="groupno" data-window-size="900x600"><fmt:message key="admin.admin.btnFluBillingReport"/></a></li>
                <li><a href="${pageContext.request.contextPath}/oscarReport/obec" data-on-click="open-window" data-window="groupno" data-window-size="1000x600"><fmt:message key="admin.admin.btnOvernightChecking"/></a></li>
            </c:if>
            <li><a href="${pageContext.request.contextPath}/oscarReport/ViewPatientlist" data-on-click="open-window" data-window="groupno" data-window-size="900x600"><fmt:message key="admin.admin.exportPatientbyAppt"/></a></li>
            <li><a href="${pageContext.request.contextPath}/oscarReport/ViewProviderServiceReportForm"><fmt:message key="admin.admin.providerServiceRpt"/></a></li>
            <li><a href="${pageContext.request.contextPath}/programs/ProgramReport" data-on-click="open-window" data-window="groupno" data-window-size="1000x700">Program Activity &amp; Waitlist Report</a></li>
            <li><a href="${pageContext.request.contextPath}/admin/ViewUsageReport"><fmt:message key="admin.admin.usageRpt"/></a></li>
            <c:if test="${page.serverLogging}">
                <li><a href="${pageContext.request.contextPath}/admin/ViewOscarLogging" data-on-click="open-window" data-window="groupno" data-window-size="900x600"><fmt:message key="admin.admin.serverLog"/></a></li>
            </c:if>
            <li><a href="${pageContext.request.contextPath}/report/DxresearchReport" data-on-click="open-window" data-window="groupno" data-window-size="900x600"><fmt:message key="admin.admin.diseaseRegister"/></a></li>
            <c:if test="${page.onBilling}">
                <li><a href="${pageContext.request.contextPath}/report/ViewReportonbilledphcp" data-on-click="open-window" data-window="groupno" data-window-size="1000x660"><fmt:message key="admin.admin.PHCP"/></a>
                    <span class="admin-phcp-setting"> (Setting: <a href="${pageContext.request.contextPath}/report/ViewReportonbilledvisitprovider" data-on-click="open-window" data-window="groupno" data-window-size="1000x660"><fmt:message key="admin.admin.provider"/></a>,
                    ) </span></li>
            </c:if>
        </ul>
    </div>
</c:if>
<!-- #REPORTS END -->

<!-- #ECHART -->
<c:if test="${page.showEChart}">
    <div class="adminBox">
        <h3>&nbsp;<fmt:message key="admin.admin.eChart"/></h3>
        <ul>
            <c:if test="${page.canWriteTemplates}">
                <li><a href="${pageContext.request.contextPath}/admin/ProviderTemplate" data-on-click="open-window" data-window="groupno" data-window-size="800x550"><fmt:message key="admin.admin.btnInsertTemplate"/></a></li>
            </c:if>
            <c:if test="${page.canReadIssueEditor}">
                <li><a href="${pageContext.request.contextPath}/issueAdmin" data-on-click="open-window" data-window="groupno" data-window-size="900x600"><fmt:message key="admin.admin.issueEditor"/></a></li>
            </c:if>
        </ul>
    </div>
</c:if>
<!-- #ECHART END -->

<!-- #Schedule Management -->
<c:if test="${page.showScheduleManagement}">
    <div class="adminBox">
        <h3>&nbsp;<fmt:message key="admin.admin.ScheduleManagement"/></h3>
        <ul>
            <li><a href="${pageContext.request.contextPath}/schedule/TemplateSetting" data-on-click="open-window" data-window="groupno" data-window-size="800x550" title="${carlos:forHtmlAttribute(scheduleSettingTitle)}"><fmt:message key="admin.admin.scheduleSetting"/></a></li>
            <c:if test="${page.showFullScheduleManagement}">
                <c:if test="${page.appointmentStatusEditingEnabled}">
                    <li><a href="${pageContext.request.contextPath}/appointment/apptStatusSetting" data-on-click="open-window" data-window="groupno" data-window-size="600x500" title="${carlos:forHtmlAttribute(scheduleSettingTitle)}"><fmt:message key="admin.admin.appointmentStatusSetting"/></a></li>
                </c:if>
                <c:if test="${page.canEditAppointmentTypes}">
                    <li><a href="${pageContext.request.contextPath}/appointment/appointmentTypeAction" data-on-click="admin.openFullWidthWindow" data-window="groupno" data-window-height="500"><fmt:message key="admin.admin.appointmentTypeList"/></a></li>
                </c:if>
                <c:if test="${page.canCreateGroup}">
                    <li><a href="${pageContext.request.contextPath}/admin/AdminNewGroup" data-on-click="open-window" data-window="groupno" data-window-size="600x360"><fmt:message key="admin.admin.btnAddGroupNoRecord"/></a></li>
                </c:if>
                <li><a href="${pageContext.request.contextPath}/admin/ViewAdminDisplayMyGroup" data-on-click="open-window" data-window="groupno" data-window-size="600x360"><fmt:message key="admin.admin.btnSearchGroupNoRecords"/></a></li>
                <li><a href="${pageContext.request.contextPath}/admin/GroupNoAcl" data-on-click="open-window" data-window="groupno" data-window-size="600x360"><fmt:message key="admin.admin.btnGroupNoAcl"/></a></li>
                <c:if test="${page.canWriteAdmin}">
                    <li><a href="${pageContext.request.contextPath}/admin/GroupPreference" data-on-click="open-window" data-window="groupno" data-window-size="600x360"><fmt:message key="admin.admin.btnGroupPreference"/></a></li>
                </c:if>
                <li><a href="${pageContext.request.contextPath}/prevention/ViewPreventionManager" data-on-click="open-window" data-window="groupno" data-window-size="700x800" title="Customize prevention notifications."><fmt:message key="admin.admin.preventionNotification.title"/></a></li>
            </c:if>
        </ul>
    </div>
</c:if>
<!-- #Schedule Management END -->

<!-- #FLOWSHEET & DOCUMENT MANAGEMENT -->
<c:if test="${page.showFlowsheetManagement}">
    <div class="adminBox">
        <h3>&nbsp;<fmt:message key="admin.admin.flowsheetManagement"/></h3>
        <ul>
            <c:if test="${page.canReadFlowsheet}">
                <li><a href="${pageContext.request.contextPath}/admin/ManageFlowsheets" data-on-click="open-window" data-window="groupno" data-window-size="1000x800"><fmt:message key="admin.admin.flowsheetManager"/></a></li>
            </c:if>
            <c:if test="${page.canReadDocument}">
                <li><a href="${pageContext.request.contextPath}/admin/DisplayDocumentDescriptionTemplate?setDefault=true" data-on-click="open-window" data-window="groupno" data-window-size="800x550"><fmt:message key="admin.admin.DocumentDescriptionTemplate"/></a></li>
            </c:if>
        </ul>
    </div>
</c:if>
<!-- #FLOWSHEET & DOCUMENT MANAGEMENT END -->

<!-- #SYSTEM Management -->
<c:if test="${page.showSystemManagement}">
    <div class="adminBox">
        <h3>&nbsp;<fmt:message key="admin.admin.SystemManagement"/></h3>
        <ul>
            <c:if test="${page.canReadAdmin}">
                <li><a href="${pageContext.request.contextPath}/lookupListManagerSingle?listName=consultApptInst" data-on-click="open-window" data-window="groupno" data-window-size="800x550"><fmt:message key="admin.admin.encounter.consult.appointmentIntructions"/></a></li>
                <li><a href="${pageContext.request.contextPath}/lookupListManagerAll" data-on-click="open-window" data-window="groupno" data-window-size="800x550"><fmt:message key="admin.admin.lookUpLists"/></a></li>
                <c:if test="${page.canReadAdminOrUserAdmin}">
                    <li><a href="${pageContext.request.contextPath}/admin/ProviderAddRole" data-on-click="open-window" data-window="groupno" data-window-size="600x300"><fmt:message key="admin.admin.addRole"/></a></li>
                </c:if>
                <li><a href="${pageContext.request.contextPath}/admin/ProviderPrivilege" data-on-click="open-window" data-window="groupno" data-window-size="800x500"><fmt:message key="admin.admin.assignRightsObject"/></a></li>
                <li><a href="${pageContext.request.contextPath}/admin/DisplayDocumentDescriptionTemplate?setDefault=true" data-on-click="open-window" data-window="groupno" data-window-size="800x550"><fmt:message key="admin.admin.DocumentDescriptionTemplate"/></a></li>
                <li><a href="${pageContext.request.contextPath}/admin/ManageClinic" data-on-click="open-window" data-window="groupno" data-window-size="900x720"><fmt:message key="admin.admin.clinicAdmin"/></a></li>
            </c:if>
            <c:if test="${page.canReadSystemMessage}">
                <li><a href="${pageContext.request.contextPath}/ClinicMessage" data-on-click="open-window" data-window="groupno" data-window-size="900x600">Clinic Messages</a></li>
            </c:if>
            <c:if test="${page.canReadPrograms}">
                <li><a href="${pageContext.request.contextPath}/programs/ProgramAdmin" data-on-click="open-window" data-window="groupno" data-window-size="1000x700">Clinical Programs</a></li>
            </c:if>
            <c:if test="${page.canReadAdmin}">
                <c:if test="${page.multisitesEnabled}">
                    <li><a href="${pageContext.request.contextPath}/admin/ManageSites" data-on-click="open-window" data-window="groupno" data-window-size="800x550"><fmt:message key="admin.admin.sitesAdmin"/></a></li>
                </c:if>
                <li><a href="${pageContext.request.contextPath}/encounter/oscarConsultationRequest/config/ViewEditSpecialists" data-on-click="open-window" data-window="groupno" data-window-size="800x550"><fmt:message key="admin.admin.professionalSpecialistAdmin"/></a></li>
                <li><a href="${pageContext.request.contextPath}/oscarResearch/oscarDxResearch/ViewDxResearchCustomization" data-on-click="open-window" data-window="groupno" data-window-size="450x400"><fmt:message key="encounter.Index.btnCustomize"/> <fmt:message key="oscar.admin.diseaseRegistryQuickList"/></a></li>
                <li><a href="${pageContext.request.contextPath}/encounter/oscarMeasurements/ViewCustomization" data-on-click="open-window" data-window="groupno" data-window-size="450x250"><fmt:message key="encounter.Index.btnCustomize"/> <fmt:message key="admin.admin.oscarMeasurements"/></a></li>
                <li><a href="${pageContext.request.contextPath}/admin/ResourceBaseUrl" data-on-click="open-window" data-window="groupno" data-window-size="300x200" title="${carlos:forHtmlAttribute(baseUrlSettingTitle)}"><fmt:message key="admin.admin.btnBaseURLSetting"/></a></li>
                <c:if test="${page.canReadMessenger}">
                    <li><a href="${pageContext.request.contextPath}/messenger/DisplayMessages?providerNo=${carlos:forUriComponent(page.currentProviderNo)}" data-on-click="open-window" data-window="rx" data-window-size="1024x600"><fmt:message key="admin.admin.messages"/></a></li>
                    <li><a href="${pageContext.request.contextPath}/messenger" data-on-click="open-window" data-window="rx" data-window-size="900x600"><fmt:message key="admin.admin.btnMessengerAdmin"/></a></li>
                </c:if>
                <li><a href="${pageContext.request.contextPath}/admin/ViewKeygenKeyManager" data-on-click="open-window" data-window="groupno" data-window-size="1000x800"><fmt:message key="admin.admin.keyPairGen"/></a></li>
                <li><a href="${pageContext.request.contextPath}/encounter/oscarMeasurements/adminFlowsheet/ViewNewFlowsheet" data-on-click="open-window" data-window="groupno" data-window-size="1000x800">Create New Flowsheet</a></li>
                <li><a href="${pageContext.request.contextPath}/admin/ManageFlowsheets" data-on-click="open-window" data-window="groupno" data-window-size="1000x800"><fmt:message key="admin.admin.flowsheetManager"/></a></li>
                <li><a href="${pageContext.request.contextPath}/admin/ViewLotNrAddRecordHtm" data-on-click="open-window" data-window="groupno" data-window-size="1000x800"><fmt:message key="admin.admin.add_lot_nr.title"/></a></li>
                <li><a href="${pageContext.request.contextPath}/admin/ViewLotNrSearchRecordsHtm" data-on-click="open-window" data-window="groupno" data-window-size="1000x800"><fmt:message key="admin.lotnrsearchrecordshtm.title"/></a></li>
                <c:if test="${page.loginTest}">
                    <li><a href="${pageContext.request.contextPath}/admin/uploadEntryText" data-on-click="open-window" data-window="groupno" data-window-size="1000x800"><fmt:message key="admin.admin.uploadEntryTxt"/></a></li>
                </c:if>
            </c:if>
        </ul>
    </div>
</c:if>
<!-- #SYSTEM Management END -->

<!-- #SYSTEM REPORTS -->
<c:if test="${page.showSystemReports}">
    <div class="adminBox">
        <h3>&nbsp;<fmt:message key="admin.admin.SystemReports"/></h3>
        <ul>
            <%-- DEF-030 / DEF-300 (owner-deferred): keep existing _admin / _admin.securityLogReport gating. --%>
            <c:if test="${page.showSecurityLogReport}">
                <li><a href="${pageContext.request.contextPath}/admin/LogReport" data-on-click="open-window" data-window="groupno" data-window-size="800x500"><fmt:message key="admin.admin.securityLogReport"/></a></li>
            </c:if>
        </ul>
    </div>
</c:if>
<!-- #SYSTEM REPORTS END -->

<!-- #INTEGRATION -->
<c:if test="${page.showIntegration}">
    <div class="adminBox">
        <h3>&nbsp;<fmt:message key="admin.admin.Integration"/></h3>
        <ul>
            <li>&nbsp;<a href="${pageContext.request.contextPath}/admin/ViewApiClients" data-on-click="open-window" data-window="groupno" data-window-size="800x500">REST Clients</a></li>
            <li><a href="${pageContext.request.contextPath}/admin/ViewUpdateDrugref" data-on-click="open-window" data-window="groupno" data-window-size="800x550"><fmt:message key="admin.admin.UpdateDrugref"/></a></li>
        </ul>
    </div>
</c:if>
<!-- #INTEGRATION END -->

<!-- #STATUS -->
<c:if test="${page.showStatus}">
    <div class="adminBox">
        <h3>&nbsp;<fmt:message key="admin.admin.Status"/></h3>
        <ul>
            <c:if test="${page.faxEnabled}">
                <li><a href="${pageContext.request.contextPath}/admin/ViewManageFaxes" data-on-click="open-window" data-window="groupno" data-window-size="800x600"><fmt:message key="admin.faxStatus.faxStatus"/></a></li>
            </c:if>
        </ul>
    </div>
</c:if>
<!-- #STATUS END -->

<!-- #Data Management -->
<c:if test="${page.showDataManagement}">
    <div class="adminBox">
        <h3>&nbsp;<fmt:message key="admin.admin.DataManagement"/></h3>
        <ul>
            <li><a href="${pageContext.request.contextPath}/admin/ViewAdminBackupDownload" data-on-click="open-window" data-window="groupno" data-window-size="600x500"><fmt:message key="admin.admin.btnAdminBackupDownload"/></a></li>
            <c:if test="${page.canOpenCdsExport}">
                <li><a href="${pageContext.request.contextPath}/form/cdsExport" data-on-click="open-window" data-window="groupno" data-window-size="1000x800"><fmt:message key="demographic.demographicexport.cdsExportLink"/></a></li>
                <li><a href="${pageContext.request.contextPath}/form/exportForms" data-on-click="open-window" data-window="groupno" data-window-size="1000x800"><fmt:message key="admin.admin.ExportForms"/></a></li>
            </c:if>
            <li><a href="${pageContext.request.contextPath}/form/importUpload" data-on-click="open-window" data-window="groupno" data-window-size="800x550"><fmt:message key="admin.admin.DemoImport"/></a></li>
            <li><a href="${pageContext.request.contextPath}/admin/DemographicMergeRecord" data-on-click="open-window" data-window="groupno" data-window-size="800x550"><fmt:message key="admin.admin.mergeRec"/></a></li>
            <li><a href="${pageContext.request.contextPath}/admin/UpdateDemographicProvider" data-on-click="open-window" data-window="groupno" data-window-size="800x550"><fmt:message key="admin.admin.btnUpdatePatientProvider"/></a></li>
        </ul>
    </div>
</c:if>
<!-- #Data Management END -->

<hr class="admin-footer-rule"/>
<div class="logoutBox">
    <c:if test="${page.showLogout}">
        <a href="${pageContext.request.contextPath}/logoutPage"><fmt:message key="global.btnLogout"/></a>&nbsp;
    </c:if>
</div>

</body>
</html>
