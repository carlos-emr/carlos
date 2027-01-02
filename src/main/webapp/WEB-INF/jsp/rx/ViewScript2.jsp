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
    Displays the authorized prescription workspace, preview and print/fax controls.
    The action supplies prescription and patient context; pharmacyId selects the destination pharmacy.
    Drug information links pass the generic description (GN) and optional product DIN to the local DrugRef view.
    @since 2026-07-07
--%>
<%@ page
        import="io.github.carlos_emr.carlos.providers.data.*,io.github.carlos_emr.CarlosProperties, io.github.carlos_emr.carlos.clinic.ClinicData, java.util.*" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.pageUtil.RxReprintWorkspace" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.pageUtil.RxPreviewSnapshot" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>


<%@ taglib uri="jakarta.tags.core" prefix="c" %>

<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ page import="io.github.carlos_emr.carlos.utility.DigitalSignatureUtils" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.data.RxSatelliteClinicAddress" %>
<%@ page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%! boolean bMultisites = IsPropertiesOn.isMultisitesEnable(); %>


<%@page import="io.github.carlos_emr.carlos.commn.dao.SiteDao" %>
<%@page import="org.springframework.web.context.support.WebApplicationContextUtils" %>
<%@page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@page import="io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao" %>
<%@ page import="io.github.carlos_emr.carlos.encounter.pageUtil.EncounterPatientContext" %>
<%@ page import="io.github.carlos_emr.carlos.managers.FaxManager" %>
<%@ page import="io.github.carlos_emr.carlos.managers.PrescriptionSignatureStampService" %>
<%@ page import="io.github.carlos_emr.carlos.util.StringUtils" %>
<%@ page import="io.github.carlos_emr.carlos.PMmodule.service.ProviderManager" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.*" %>
<%@ page import="io.github.carlos_emr.carlos.providers.data.ProviderData" %>
<%@ page import="java.text.SimpleDateFormat" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.enumerator.ModuleType" %>
<%@ page import="io.github.carlos_emr.carlos.providers.data.ProSignatureData" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBean" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.data.RxProviderData" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.data.RxPharmacyData" %>
<%@ page import="io.github.carlos_emr.carlos.commn.IsPropertiesOn" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.*" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>

<%
    OscarAppointmentDao appointmentDao = SpringUtils.getBean(OscarAppointmentDao.class);
    LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
%>

<%
    String roleName$ = session.getAttribute("userrole") + "," + session.getAttribute("user");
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


<html>

    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
        <title><fmt:message key="ViewScript.title"/></title>

        <base href="<%= io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlAttribute(request.getContextPath() + "/") %>">
<%-- Rx state is per patient (#3875): expose this request's bean where the page's EL expects it. --%>
<%-- No bean for the request's patient (none named and none open, a patient whose Rx is not open,
     or a malformed/conflicting demographicNo): redirect and stop here, before any scriptlet below
     dereferences the bean (#3908). --%>
<% { RxSessionBean rxResolvedBean = RxRequestedPatientAccess.resolveAuthorised(request, "_rx", "r"); if (rxResolvedBean != null) { pageContext.setAttribute("RxSessionBean", rxResolvedBean); } else { response.sendRedirect("error.html"); return; } } %>
        <c:if test="${empty pageScope.RxSessionBean}">
            <c:redirect url="error.html"/>
        </c:if>
        <c:if test="${not empty pageScope.RxSessionBean}">
            <c:set var="bean" value="${pageScope.RxSessionBean}" scope="page"/>
            <c:if test="${bean.valid == false}">
                <c:redirect url="error.html"/>
            </c:if>
        </c:if>
        <c:set var="ctx" value="${pageContext.request.contextPath}"/>
        <%!
            ProviderManager providerManager = SpringUtils.getBean(ProviderManager.class);

            /**
             * The first candidate the fax/print servlet would accept as a script id, or "" when none
             * qualify. This mirrors FrmCustomedPDFServlet.parsePositiveInt EXACTLY — 1-10 digits that
             * parse to a positive {@code int} — so a value the servlet rejects (0, or a 10-digit value
             * above Integer.MAX_VALUE such as 9999999999) can never "win" over a later valid source
             * and reintroduce the unsigned-fax failure this helper prevents. Used to resolve the
             * scriptId across the server-resolved request attribute and displayed stash.
             */
            private static String firstValidScriptId(String... candidates) {
                for (String candidate : candidates) {
                    if (candidate != null && candidate.matches("\\d{1,10}")) {
                        try {
                            if (Integer.parseInt(candidate) > 0) {
                                return candidate;
                            }
                        } catch (NumberFormatException ignored) {
                            // > Integer.MAX_VALUE: the servlet would reject it, so skip to the next.
                        }
                    }
                }
                return "";
            }
        %>
        <%
            RxSessionBean bean = (RxSessionBean) pageContext.findAttribute("bean");
            // The patient of the window that opened this preview. Every Rx request from this page
            // names it so the server resolves that patient's bean, not the most recently opened
            // chart's (per-patient Rx state, #3875).
            int viewScriptDemographicNo = bean.getDemographicNo();
            String viewScriptChartContext = java.util.Objects.toString(
                    io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext.token(request), "");
            Provider provider = providerManager.getProvider(bean.getProviderNo());
            String preferredSenderPhone = provider.getWorkPhone();

            Vector vecPageSizes = new Vector();
            vecPageSizes.add("A4 page");
            vecPageSizes.add("A6 page");
            vecPageSizes.add("Letter page");
            Vector vecPageSizeValues = new Vector();
            vecPageSizeValues.add("PageSize.A4");
            vecPageSizeValues.add("PageSize.A6");
            vecPageSizeValues.add("PageSize.Letter");
//are we printing in the past?

            // Reprint state is per patient (#3908): only a reprint loaded for THIS window's patient
            // switches the page into reprint mode, and only that patient's reprinted script renders.
            RxReprintWorkspace.Entry reprintEntry = RxReprintWorkspace.findForRequest(request, session, viewScriptDemographicNo);
            String reprint = reprintEntry != null ? "true" : "false";

            if (reprintEntry != null) {
                bean = reprintEntry.bean();
            }
            // Use the prescription resolved by the action, falling back to the displayed stash
            // for direct reprints. A caller-supplied scriptId must not override this identity:
            // otherwise the page can show/save notes for A while faxing signed prescription B.
            // Resolve once before rendering any client code; notes, preview, signature and fax
            // all use this same server-selected target.
            String scriptIdForFax = firstValidScriptId(
                    request.getAttribute("scriptId") == null ? "" : String.valueOf(request.getAttribute("scriptId")),
                    (reprintEntry != null && bean.getStashSize() > 0 && bean.getStashItem(0).getScript_no() != null)
                            ? bean.getStashItem(0).getScript_no() : "");
            RxPreviewSnapshot previewSnapshot = null;
            if (!scriptIdForFax.isEmpty()) {
                previewSnapshot = (RxPreviewSnapshot) request.getAttribute(RxPreviewSnapshot.REQUEST_ATTRIBUTE);
                if (previewSnapshot == null) {
                    previewSnapshot = RxPreviewSnapshot.load(viewScriptDemographicNo, scriptIdForFax);
                }
                if (previewSnapshot == null) {
                    response.sendError(404);
                    return;
                }
                bean = previewSnapshot.bean();
            } else {
                // An empty action result must stay empty if another request stages a drug
                // before this JSP renders. The action alone selects ordinary saved scripts.
                RxSessionBean emptyPreview = new RxSessionBean();
                emptyPreview.setDemographicNo(viewScriptDemographicNo);
                emptyPreview.setProviderNo(bean.getProviderNo());
                bean = emptyPreview;
            }
// for satellite clinics
            Vector vecAddressName = null;
            Vector vecAddress = null;
            Vector vecAddressPhone = null;
            Vector vecAddressFax = null;
            // The clinic site of this patient's current visit, preselected in the address list. It
            // stays on this page: the session's RX_ADDR holds only the address the prescriber last
            // chose by hand (rx/ViewSetDefaultAddr), so one patient's visit site cannot become the
            // default for another patient's prescription (issue #4673).
            String appointmentAddressIndex = null;
            CarlosProperties props = CarlosProperties.getInstance();
            if (bMultisites) {
                // The appointment this patient was opened for from the day sheet, never the one last
                // opened for another patient.
                Appointment currentAppointment = EncounterPatientContext.currentAppointment(request,
                        String.valueOf(viewScriptDemographicNo), appointmentDao);
                String location = currentAppointment == null ? null : currentAppointment.getLocation();

                RxProviderData.Provider rxprovider = new RxProviderData().getProvider(bean.getProviderNo());
                ProSignatureData sig = new ProSignatureData();
                boolean hasSig = sig.hasSignature(bean.getProviderNo());
                String doctorName = "";
                if (hasSig) {
                    doctorName = sig.getSignature(bean.getProviderNo());
                } else {
                    doctorName = (rxprovider.getFirstName() + ' ' + rxprovider.getSurname());
                }

                vecAddressName = new Vector();
                vecAddress = new Vector();
                vecAddressPhone = new Vector();
                vecAddressFax = new Vector();

                java.util.ResourceBundle rb = io.github.carlos_emr.carlos.utility.LocaleUtils.getBundle(io.github.carlos_emr.carlos.utility.LocaleUtils.resolveBundleLocale(request));

                SiteDao siteDao = (SiteDao) WebApplicationContextUtils.getWebApplicationContext(application).getBean(SiteDao.class);
                // A cross-provider reprint still shows and faxes the persisted prescriber's clinic
                // identity. Offer that prescriber's sites so the preview and server-bound fax
                // cannot diverge when a covering clinician sends it.
                List<Site> sites = siteDao.getActiveSitesByProviderNo(bean.getProviderNo());

                String encodedDoctorName = SafeEncode.forHtml(doctorName);
                String encodedTelLabel = SafeEncode.forHtml(rb.getString("RxPreview.msgTel"));
                String encodedFaxLabel = SafeEncode.forHtml(rb.getString("RxPreview.msgFax"));

                for (int i = 0; i < sites.size(); i++) {
                    Site s = sites.get(i);
                    vecAddressName.add(s.getName());
                    // One composer for this block on both ends: FrmCustomedPDFServlet parses the
                    // chosen block back out of scAddress AND recomputes the blocks this prescriber was
                    // offered, so a fax cannot carry a clinic header the request made up.
                    String addressHtml = RxSatelliteClinicAddress.html(encodedDoctorName, s.getName(), s.getAddress(),
                            s.getCity(), s.getProvince(), s.getPostal(), s.getPhone(), s.getFax(), encodedTelLabel, encodedFaxLabel);
                    vecAddress.add(addressHtml);
                    if (s.getName().equals(location))
                        appointmentAddressIndex = String.valueOf(i);
                }


            } else if (props.getProperty("clinicSatelliteName") != null) {
                RxProviderData.Provider rxprovider = new RxProviderData().getProvider(bean.getProviderNo());
                ProSignatureData sig = new ProSignatureData();
                boolean hasSig = sig.hasSignature(bean.getProviderNo());
                String doctorName = "";
                if (hasSig) {
                    doctorName = sig.getSignature(bean.getProviderNo());
                } else {
                    doctorName = (rxprovider.getFirstName() + ' ' + rxprovider.getSurname());
                }

                ClinicData clinic = new ClinicData();
                vecAddressName = new Vector();
                vecAddress = new Vector();
                vecAddressPhone = new Vector();
                vecAddressFax = new Vector();
                String[] temp0 = props.getProperty("clinicSatelliteName", "").split("\\|");
                String[] temp1 = props.getProperty("clinicSatelliteAddress", "").split("\\|");
                String[] temp2 = props.getProperty("clinicSatelliteCity", "").split("\\|");
                String[] temp3 = props.getProperty("clinicSatelliteProvince", "").split("\\|");
                String[] temp4 = props.getProperty("clinicSatellitePostal", "").split("\\|");
                String[] temp5 = props.getProperty("clinicSatellitePhone", "").split("\\|");
                String[] temp6 = props.getProperty("clinicSatelliteFax", "").split("\\|");
                java.util.ResourceBundle rb = io.github.carlos_emr.carlos.utility.LocaleUtils.getBundle(io.github.carlos_emr.carlos.utility.LocaleUtils.resolveBundleLocale(request));

                String encodedDoctorName = SafeEncode.forHtml(doctorName);
                String encodedTelLabel = SafeEncode.forHtml(rb.getString("RxPreview.msgTel"));
                String encodedFaxLabel = SafeEncode.forHtml(rb.getString("RxPreview.msgFax"));

                for (int i = 0; i < temp0.length; i++) {
                    vecAddressName.add(temp0[i]);
                    // Every list is indexed by the name list; a shorter one reads as blank (RxSatelliteClinicAddress.at).
                    String addressHtml = RxSatelliteClinicAddress.html(encodedDoctorName, temp0[i],
                            RxSatelliteClinicAddress.at(temp1, i), RxSatelliteClinicAddress.at(temp2, i),
                            RxSatelliteClinicAddress.at(temp3, i), RxSatelliteClinicAddress.at(temp4, i),
                            RxSatelliteClinicAddress.at(temp5, i), RxSatelliteClinicAddress.at(temp6, i),
                            encodedTelLabel, encodedFaxLabel);
                    vecAddress.add(addressHtml);
                }
            }
            // The script comment belongs to this patient's reprint, never to another window's.
            String comment = reprintEntry != null ? reprintEntry.comment()
                    : previewSnapshot != null ? previewSnapshot.comment() : "";
            String pharmacyId = request.getParameter("pharmacyId");
            RxPharmacyData pharmacyData = new RxPharmacyData();
            PharmacyInfo pharmacy = null;

            String prefPharmacy = "";
            String prefPharmacyId = "";
            if (pharmacyId != null && !"null".equalsIgnoreCase(pharmacyId)) {
                pharmacy = pharmacyData.getPharmacy(pharmacyId);
                if (pharmacy != null) {
                    prefPharmacy = pharmacy.getName();
                    prefPharmacyId = String.valueOf(pharmacy.getId());
                    prefPharmacy = prefPharmacy.trim();
                    prefPharmacyId = prefPharmacyId.trim();
                }
            }
            // " Tel: <phone1 phone2>" for the "Rx faxed to" encounter note, or "" when no phone is on
            // file so that note is unchanged for pharmacies without one (issue #3974).
            String pharmacyPhone = RxPharmacyData.composePharmacyPhone(pharmacy);
            String pharmacyPhoneSegment = pharmacyPhone.isEmpty() ? "" : " Tel: " + pharmacyPhone;
            // The selected pharmacy is already loaded above. Send its snapshot with the page:
            // a second asynchronous lookup can finish after a fast print/fax submission.
            String pharmacyPreviewJson = pharmacy == null ? "null" : new com.fasterxml.jackson.databind.ObjectMapper().createObjectNode()
                    .put("id", prefPharmacyId).put("name", pharmacy.getName()).put("address", pharmacy.getAddress())
                    .put("city", pharmacy.getCity()).put("province", pharmacy.getProvince()).put("postalCode", pharmacy.getPostalCode())
                    .put("phone1", pharmacy.getPhone1()).put("phone2", pharmacy.getPhone2()).put("fax", pharmacy.getFax())
                    .put("email", pharmacy.getEmail()).put("notes", pharmacy.getNotes()).toString();

            String userAgent = request.getHeader("User-Agent");
            String browserType = "";
            if (userAgent != null) {
                if (userAgent.toLowerCase().indexOf("ipad") > -1) {
                    browserType = "IPAD";
                } else {
                    browserType = "ALL";
                }
            }
        %>
        <meta name="viewport" content="width=device-width, initial-scale=1">
        <link rel="stylesheet" type="text/css" href="<%= request.getContextPath() %>/library/bootstrap/5.3.8/css/bootstrap.min.css">
        <script src="<%= request.getContextPath() %>/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js"></script>

        <script type="text/javascript" src="<%= request.getContextPath() %>/share/javascript/Oscar.js"></script>
        <script src="${pageContext.request.contextPath}/share/javascript/rx-patient-context.js"
                data-demographic-no="<%= viewScriptDemographicNo %>"
                data-chart-context="<%= SafeEncode.forHtmlAttribute(viewScriptChartContext) %>"></script>

        <%-- Pre-declare i18n messages used in JavaScript so they can be safely embedded
             in JavaScript string literals using OWASP forJavaScript() encoding --%>
                <fmt:message key="ViewScript.js.msieNotPermitted"  var="msg_msieNotPermitted"/>
        <fmt:message key="ViewScript.js.signatureSent"     var="msg_signatureSent"/>
        <fmt:message key="ViewScript.js.signatureDirty"    var="msg_signatureDirty"/>
        <fmt:message key="ViewScript.msgRemovePharmacyInfo" var="msg_removePharmacyInfo"/>
        <fmt:message key="carlosrx.print.noteRefused" var="msg_noteRefused"/>
        <fmt:message key="carlosrx.print.noteDraft" var="msg_noteDraft"/>
        <fmt:message key="tickler.ticklerMain.errorNoteSaveFailed" var="msg_noteSaveFailed"/>
        <fmt:message key="SearchDrug.js.removeRefused" var="msg_removeRefused"/>

        <script type="text/javascript">
            /*
             * CSRFGuard's client script populates the hidden CSRF-TOKEN input on
             * DOMContentLoaded, after this block has already executed — a parse-time
             * capture is therefore always empty/stale and every fetch() below gets
             * rejected with 403. Read the token at call time instead (same pattern
             * as labDisplay.jsp's getCsrfToken()).
             */
            function getCsrfToken() {
                var el = document.querySelector('input[name="CSRF-TOKEN"]');
                if (!el) {
                    console.warn('CSRF-TOKEN hidden input not found. POST requests will be rejected.');
                    return '';
                }
                return el.value;
            }

            function resetStash() {
                cancelPendingFax();
                var url = "${carlos:forJavaScript(ctx)}" + "/rx/deleteRx?parameterValue=clearStash";
                return fetch(url, {
                    method: 'POST',
                    headers: {'Content-Type': 'application/x-www-form-urlencoded', 'X-Requested-With': 'XMLHttpRequest', 'CSRF-TOKEN': getCsrfToken()},
                    credentials: 'same-origin',
                    body: 'demographicNo=<%= viewScriptDemographicNo %>'
                }).then(function(response) {
                    if (!response.ok || response.redirected) throw new Error('Prescription reset was refused');
                    if (typeof parent.clearStashDisplay === 'function') {
                        parent.clearStashDisplay();
                        var modalElement = parent.document.getElementById('carlosModal');
                        var modalApi = parent.bootstrap || (typeof bootstrap !== 'undefined' ? bootstrap : null);
                        var modal = modalElement && modalApi && modalApi.Modal
                            ? modalApi.Modal.getInstance(modalElement) : null;
                        if (modal && modalElement.classList.contains('show')) {
                            // Bootstrap ignores hide() while its opening transition runs. Retry
                            // after shown, and discard the retry when hidden so it cannot close
                            // the next prescription opened in this same modal element.
                            var hideAfterOpening = function () { modal.hide(); };
                            modalElement.addEventListener('shown.bs.modal', hideAfterOpening, { once: true });
                            modalElement.addEventListener('hidden.bs.modal', function () {
                                modalElement.removeEventListener('shown.bs.modal', hideAfterOpening);
                            }, { once: true });
                            modal.hide();
                        }
                    } else {
                        window.location.href = RxPatientContext.withPatient("${carlos:forJavaScript(ctx)}/rx/choosePatient?demographicNo=<%= viewScriptDemographicNo %>");
                    }
                    return true;
                }).catch(function() {
                    alert('${carlos:forJavaScript(msg_removeRefused)}');
                    return false;
                });
            }


            /*
             * The most recent Additional Notes save, so a fax can wait for it. A fax renders
             * additNotes from the STORED prescription row (FrmCustomedPDFServlet.bindFaxContentToRecord
             * replaces the posted value, deliberately, so a caller cannot print arbitrary text above
             * another prescriber's signature). addNotes() saves that row with a fire-and-forget
             * fetch, and the textarea's own onchange fires as focus leaves it for the Fax button --
             * so without this the fax POST races the save, and a note the clinician just typed, and
             * can still see in the preview, is silently absent from the outgoing fax.
             */
            var pendingNotesSave = Promise.resolve();
            var printSequence = 0;
            var pendingFaxCancellation = null;

            function cancelPendingFax() {
                if (pendingFaxCancellation) {
                    var cancel = pendingFaxCancellation;
                    pendingFaxCancellation = null;
                    cancel();
                }
            }

            function bindFaxModalCancellation() {
                var modal;
                try { modal = parent.document.getElementById('carlosModal'); } catch (error) { return; }
                if (!modal) return;
                modal.addEventListener('hide.bs.modal', cancelPendingFax);
                window.addEventListener('pagehide', function (event) {
                    cancelPendingFax();
                    if (!event.persisted) {
                        modal.removeEventListener('hide.bs.modal', cancelPendingFax);
                    }
                });
            }
            bindFaxModalCancellation();

            function printHalfLetter(method, scriptId) {
                if (typeof hasPreview === 'undefined' || !hasPreview || !frames['preview']
                        || signatureAssociationPending || signatureAssociationFailed) return;
                onPrint2(method, scriptId, null, false, null, null, 'PageSize.HALFLETTER');
            }

            function onPrint2(method, scriptId, faxDocumentId, pasteAfterSuccess, capturedPasteText,
                              previousUnloadHandler, pageSizeOverride) {
                if (method === 'oscarRxFax' && (faxQueued || faxSubmissionUncertain || faxPreviewReloading
                        || signatureAssociationPending || signatureAssociationFailed)) return false;
                var useSC = false;
                var scAddress = "";
                var rxPageSize = pageSizeOverride || document.getElementById('printPageSize').value;
                console.log("rxPagesize  " + rxPageSize);

                <% if(vecAddressName != null) { %>
                <%for(int i=0; i<vecAddressName.size(); i++) {%>
                if (document.getElementById("addressSel").value == "<%=i%>") {
                    useSC = true;
                    scAddress = "<carlos:encode value='<%= (String)vecAddress.get(i) %>' context="uriComponent"/>";
                }
                <%}
            }%>
                let action = "<%= request.getContextPath() %>/form/createcustomedpdf?__title=Rx&__method=" + method + "&useSC=" + useSC + "&scAddress=" + scAddress + "&rxPageSize=" + rxPageSize + "&scriptId=" + scriptId;
                var previewForm;
                try {
                    var frame = document.getElementById("preview");
                    previewForm = frame && frame.contentWindow.document.getElementById("preview2Form");
                } catch (previewAccessError) { previewForm = null; }
                if (!previewForm) {
                    if (method === 'oscarRxFax') resetFailedFaxSubmission(previousUnloadHandler);
                    var notice = document.getElementById('rxPreviewLoading');
                    if (notice) notice.hidden = false;
                    return false;
                }
                if (method === "oscarRxFax") {
                    if (!matchesFaxPreview(previewForm)) {
                        hasPreview = false;
                        resetFailedFaxSubmission(previousUnloadHandler);
                        document.getElementById('faxPreviewChanged').hidden = false;
                        return false;
                    }
                    var faxPostStarted = false;
                    var cancelled = false;
                    var cancelDeferred = function () {
                        cancelled = true;
                        resetFailedFaxSubmission(previousUnloadHandler);
                    };
                    pendingFaxCancellation = cancelDeferred;
                    var stopFaxResultWait = function () {};
                    pendingNotesSave.then(function () {
                        if (cancelled) return;
                        // Once transport starts, dismissal cannot establish that a fax
                        // was cancelled. Only the deferred pre-POST phase is cancellable.
                        if (pendingFaxCancellation === cancelDeferred) pendingFaxCancellation = null;
                        // Set the target at submit time, not click time: a print in the same modal
                        // leaves target="_blank" on this shared form, and the fax must post back into
                        // the modal, never open a tab. Doing it here also covers a print that lands
                        // while this fax is still waiting on the notes save.
                        previewForm.target = "";
                        previewForm.action = action;
                        previewForm.querySelector('#pdfId').value = faxDocumentId;
                        var previewFrame = document.getElementById('preview');
                        var confirmationTimeout;
                        stopFaxResultWait = function () {
                            clearTimeout(confirmationTimeout);
                            previewFrame.removeEventListener('load', faxResultHandler);
                        };
                        var faxResultHandler = function () {
                            try {
                                var faxSucceeded = frames['preview'].document.getElementById('fax-success');
                                var faxFailed = frames['preview'].document.getElementById('fax-failure');
                                // Access to #preview2Form can become possible just before the
                                // iframe's initial load event. Ignore that unrelated event; only a
                                // response from the fax POST carries one of these result markers.
                                if (!faxSucceeded && !faxFailed) {
                                    // A container-generated 4xx/5xx page has no fax marker, but it
                                    // also cannot contain the prescription preview form. Treat that
                                    // as inconclusive: the job may already have committed. The real preview document contains
                                    // the form, including its possible late baseline load event.
                                    if (!frames['preview'].document.getElementById('preview2Form')) {
                                        stopFaxResultWait();
                                        markFaxSubmissionUncertain(capturedPasteText);
                                    }
                                    return;
                                }
                                stopFaxResultWait();
                                if (faxSucceeded) {
                                    // The server accepted the fax. Nothing on this page may queue it
                                    // a second time from here on, whatever the encounter write does.
                                    faxQueued = true;
                                    if (pasteAfterSuccess) {
                                        // The fax is already queued. Keep this page alive until the
                                        // encounter write confirms success; closing earlier can abort
                                        // the fetch and leave a fax with no chart note.
                                        printPaste2Parent(false, true, true, capturedPasteText)
                                                .then(function (pasted) {
                                                    if (pasted) {
                                                        setTimeout(function () { window.top.close(); }, 3000);
                                                    } else {
                                                        // The pharmacy has the prescription but the chart
                                                        // note does not. Leaving the page frozen here was
                                                        // a dead end: only a reload cleared it, and the
                                                        // reload lost the exact faxed text.
                                                        enterFaxPasteRecovery(lastFaxPasteText || capturedPasteText);
                                                    }
                                                }, function (e) {
                                                    console.error('Encounter paste failed after the fax was queued', e);
                                                    enterFaxPasteRecovery(lastFaxPasteText || capturedPasteText);
                                                });
                                    } else {
                                        setTimeout(function () { window.top.close(); }, 3000);
                                    }
                                } else {
                                    // Keep a permanent refusal (for example a voided order) visible.
                                    // Rebuilding this preview would offer a retry that cannot succeed.
                                    if (faxFailed.dataset?.stalePreview === 'true') {
                                        hasPreview = false;
                                        resetFailedFaxSubmission(previousUnloadHandler);
                                        document.getElementById('faxPreviewChanged').hidden = false;
                                        return;
                                    }
                                    resetFailedFaxSubmission(previousUnloadHandler);
                                    restoreFaxPreviewAfterFailure();
                                }
                            } catch (e) {
                                stopFaxResultWait();
                                markFaxSubmissionUncertain(capturedPasteText);
                                console.error('Could not confirm fax result', e);
                            }
                        };
                        previewFrame.addEventListener('load', faxResultHandler);
                        confirmationTimeout = setTimeout(function () {
                            stopFaxResultWait();
                            markFaxSubmissionUncertain(capturedPasteText);
                        }, 120000);
                        faxPostStarted = true;
                        previewForm.submit();
                    }).catch(function (e) {
                        if (pendingFaxCancellation === cancelDeferred) pendingFaxCancellation = null;
                        if (cancelled) return;
                        stopFaxResultWait();
                        if (faxPostStarted) {
                            markFaxSubmissionUncertain(capturedPasteText);
                            console.error('Fax submission outcome is unknown', e);
                            return;
                        }
                        console.error('Additional notes save failed; fax cancelled', e);
                        alert('${carlos:forJavaScript(msg_noteSaveFailed)}');
                        resetFailedFaxSubmission(previousUnloadHandler);
                    });
                } else {
                    const target = "rxPrint" + Date.now() + "_" + (++printSequence);
                    const tab = window.open("", target);
                    if (!tab) return false;
                    async function printSavedNotes() {
                        let save;
                        do {
                            save = pendingNotesSave;
                            await save;
                        } while (save !== pendingNotesSave);
                        if (notesConflict || !previewForm.isConnected || tab.closed) {
                            tab.close();
                            return;
                        }
                        previewForm.action = action;
                        previewForm.target = target;
                        previewForm.submit();
                    }
                    printSavedNotes().catch(function () {
                        tab.close();
                        document.getElementById('additionalNotesSaveError').hidden = false;
                    });
                }

                return true;
            }

            function setComment() {
                if (typeof hasPreview === 'undefined' || !hasPreview || !frames['preview']) return;
                var previewDocument;
                try {
                    previewDocument = frames['preview'].document;
                } catch (previewAccessError) {
                    return;
                }
                if (!previewDocument) return;
                // Reloads must use the current edit, not the value rendered when this window opened.
                var editor = document.getElementById('additionalNotes');
                var initialComment = editor ? editor.value : '<%=SafeEncode.forJavaScript(comment)%>';
                var notes = previewDocument.getElementById('additNotes');
                if (notes) {
                    notes.style.whiteSpace = 'pre-wrap';
                    notes.textContent = initialComment;
                }
                var notesInput = previewDocument.getElementsByName('additNotes')[0];
                if (notesInput) notesInput.value = initialComment.replace(/\n/g, "\r\n");
            }

            function setDefaultAddr() {
                var url = '${carlos:forJavaScript(ctx)}/rx/ViewSetDefaultAddr';
                var ran_number = Math.round(Math.random() * 1000000);
                var addr = encodeURIComponent(document.getElementById('addressSel').value);
                var params = "addr=" + addr + "&rand=" + ran_number;
                fetch(url, {
                    method: 'POST',
                    headers: {'Content-Type': 'application/x-www-form-urlencoded', 'X-Requested-With': 'XMLHttpRequest', 'CSRF-TOKEN': getCsrfToken()},
                    credentials: 'same-origin',
                    body: params
                });
            }



            function addNotes() {
                // A later blur/button event must not enqueue a write after the fax has frozen
                // its note. The server renders the stored note, so that write could otherwise
                // overtake the fax request and disagree with the captured encounter-paste text.
                // Once a fax has been queued the same holds permanently: the stored note is the
                // record of what the pharmacy received.
                if (faxSubmissionPending || faxQueued || faxSubmissionUncertain || faxPreviewReloading) {
                    if (faxNotesState) faxNotesState.notes.value = faxNotesState.value;
                    return false;
                }
                var url = '${carlos:forJavaScript(ctx)}/rx/ViewAddRxComment';
                var ran_number = Math.round(Math.random() * 1000000);
                var rawComment = document.getElementById('additionalNotes').value;
                var comment = encodeURIComponent(rawComment);
                var params = "scriptNo=" + encodeURIComponent(faxScriptNo) + "&comment=" + comment + "&rand=" + ran_number;  //]
                var saveWarning = document.getElementById('additionalNotesSaveError');
                if (saveWarning) saveWarning.hidden = true;
                // CHAIN onto the previous save, never replace it. Two edits in quick succession
                // (type, blur, type, blur) would otherwise leave pendingNotesSave holding only the
                // second request: if that one resolved first the fax would submit while the first
                // was still in flight, and the first committing afterwards would overwrite the row
                // with the older note -- the same stale-note fax this is meant to prevent, just
                // harder to see. Chaining serializes the writes AND makes the fax await all of them.
                //
                // A non-2xx is a failed save: fetch() only rejects on network errors, so a CSRF
                // rejection or a 500 would otherwise resolve and let the fax race ahead silently.
                // Recover a previous rejected save only when a later edit actually retries it. If
                // this save fails and the clinician clicks Fax, keep the rejection visible to
                // onPrint2 so it cancels instead of sending the previously stored note.
                pendingNotesSave = pendingNotesSave.catch(function () {
                    return undefined;
                }).then(function () {
                    return fetch(url, {
                        method: 'POST',
                        headers: {'Content-Type': 'application/x-www-form-urlencoded', 'X-Requested-With': 'XMLHttpRequest', 'CSRF-TOKEN': getCsrfToken()},
                        credentials: 'same-origin',
                        body: params + '&originalCommentHash=' + encodeURIComponent(savedAdditionalNotesHash)
                    }).then(function (response) {
                        if (response.status === 409) notesConflict = true;
                        if (!response.ok || response.redirected || (!response.headers || response.headers.get('X-Carlos-Rx-Comment') !== 'written'
                                || !/^[a-f0-9]{64}$/.test(response.headers.get('X-Carlos-Rx-Comment-Hash')))) {
                            throw new Error('ViewAddRxComment returned HTTP ' + response.status);
                        }
                        savedAdditionalNotesHash = response.headers.get('X-Carlos-Rx-Comment-Hash');
                        notesConflict = false;
                    });
                });
                // Observe rejection immediately: a blur save can fail before the later Fax
                // click attaches its handler. Keep the ORIGINAL rejected promise so faxing
                // still fails closed, but do not raise an unhandled rejection on the page.
                var currentNotesSave = pendingNotesSave;
                currentNotesSave.then(function () {
                    if (pendingNotesSave === currentNotesSave && saveWarning) saveWarning.hidden = true;
                }, function () {
                    if (pendingNotesSave === currentNotesSave) { notesConflict = true; if (saveWarning) saveWarning.hidden = false; }
                });
                // The persisted save is independent of an omitted, loading or inaccessible
                // preview. Updating the preview is best effort; fax submission still awaits
                // pendingNotesSave and independently validates the preview's record binding.
                try {
                    var previewFrame = frames['preview'];
                    var previewDocument = previewFrame && previewFrame.document;
                    if (previewDocument) {
                        var additNotesEl = previewDocument.getElementById('additNotes');
                        if (additNotesEl) {
                            additNotesEl.style.whiteSpace = 'pre-wrap';
                            additNotesEl.textContent = document.getElementById('additionalNotes').value;
                        }
                        var additNotesInput = previewDocument.getElementsByName('additNotes')[0];
                        if (additNotesInput) {
                            additNotesInput.value = document.getElementById('additionalNotes').value.replace(/\n/g, "\r\n");
                        }
                    }
                } catch (previewError) {
                    // Do not turn a preview access failure into a failed or duplicated save.
                }
            }


            function printIframe() {
                if (notesConflict) { document.getElementById('additionalNotesSaveError').hidden = false; return false; }
                // Empty/new prescriptions have no preview. Programmatic callers must
                // obey the same boundary as the disabled ordinary Print control.
                if (typeof hasPreview === 'undefined' || !hasPreview || !frames['preview']) return;
                var previewFrame = frames['preview'];
                try {
                    if (!previewFrame.document || !previewFrame.document.getElementById('preview2Form')) {
                        var notice = document.getElementById('rxPreviewLoading');
                        if (notice) notice.hidden = false;
                        return false;
                    }
                } catch (previewAccessError) {
                    var inaccessibleNotice = document.getElementById('rxPreviewLoading');
                    if (inaccessibleNotice) inaccessibleNotice.hidden = false;
                    return false;
                }
                var browserName = navigator.appName;
                if (browserName == "Microsoft Internet Explorer") {
                    alert('${carlos:forJavaScript(msg_msieNotPermitted)}')
                } else {
                    if ('function' === typeof window.onbeforeunload) {
                        window.onbeforeunload = null;
                    }

                    previewFrame.focus();
                    previewFrame.print();

                    self.onfocus = function () {
                        self.setTimeout(
                            function () {
                                self.parent.close();
                            }, 1000);
                    };
                    self.focus();
                }
            }

            function printPaste2Parent(print, fax, pasteRx, capturedPasteText, useCapturedPasteTextAsIs) {
                if (notesConflict) { document.getElementById('additionalNotesSaveError').hidden = false; return Promise.resolve(false); }
                //console.log("in printPaste2Parent");
                if (faxSubmissionUncertain || faxPreviewReloading || ((isReprint || !hasPreview || faxQueued || faxSubmissionPending) && !fax)) return Promise.resolve(false);
                try {
                    if (!fax && (!frames['preview'] || !frames['preview'].document
                            || !frames['preview'].document.getElementById('preview2Form'))) {
                        var loadingNotice = document.getElementById('rxPreviewLoading');
                        if (loadingNotice) loadingNotice.hidden = false;
                        return Promise.resolve(false);
                    }
                } catch (previewAccessError) {
                    document.getElementById('rxPreviewLoading').hidden = false;
                    return Promise.resolve(false);
                }
                // A retry is safe only until an insertion or request may have written text.
                // Network failures and editor callbacks can fail AFTER their side effect.
                faxPasteCanRetry = true;
                try {
                    var text = "";
                    if (fax && pasteRx && useCapturedPasteTextAsIs && typeof capturedPasteText === 'string') {
                        text = capturedPasteText;
                    } else {
                        <% if (props.isPropertyActive("rx_paste_asterisk")) { %>
                        text += "**********************************************************************************\n";
                        <% } %>

                        if (print) {
                            text += "Prescribed and printed by <carlos:encode value='<%= loggedInInfo.getLoggedInProvider().getFormattedName() %>' context="javaScript"/>\n";
                        } else if (fax) {
                            <%--    	 <% if(echartPreferencesMap.getOrDefault("echart_paste_fax_note", false)) {--%>
                            <% String timeStamp = new SimpleDateFormat("dd-MMM-yyyy hh:mm a").format(Calendar.getInstance().getTime()); %>
                            // %>
                            text = "[Rx faxed to " + '<%= pharmacy!=null?SafeEncode.forJavaScript(pharmacy.getName()):""%>' + " Fax#: " + '<%= pharmacy!=null?SafeEncode.forJavaScript(pharmacy.getFax()):""%>';
                            // Built here, before the fax is sent, so the text captured for a paste retry
                            // already carries it and useCapturedPasteTextAsIs never appends it twice.
                            text += '<%= SafeEncode.forJavaScript(pharmacyPhoneSegment) %>';

                            <%--    	 <% if (rxPreferencesMap.getOrDefault("rx_paste_provider_to_echart", false)) { %>--%>
                            text += " prescribed by <carlos:encode value='<%= loggedInInfo.getLoggedInProvider().getFormattedName() %>' context="javaScript"/>";
                            <%--    	 <% } %>--%>
                            text += ", <%= timeStamp %>]\n";
                            <%--   		 <%--%>
                            <%--    	 }--%>
                            <%--    	 %>    	--%>
                        }

                        if (pasteRx) {
                            if (typeof capturedPasteText === 'string') {
                                text += capturedPasteText;
                            } else if (document.all) {
                                text += preview.document.forms[0].rx_no_newlines.value
                            } else {
                                text += preview.document.forms[0].rx_no_newlines.value + "\n";
                            }

                            if (typeof capturedPasteText !== 'string' && document.getElementById('additionalNotes') !== null) {
                                var additionalNotes = document.getElementById('additionalNotes').value.trim();
                                if (additionalNotes) {
                                    text += additionalNotes + "\n";
                                }
                            }
                        }
                        <% if (props.isPropertyActive("rx_paste_asterisk")) {
                                if(prefPharmacy!=null && prefPharmacy.trim()!=""){ %>
                        text += "<carlos:encode value='<%= prefPharmacy %>' context="javaScript"/>\n"
                        <% } %>
                        text += "****<carlos:encode value='<%= ProviderData.getProviderName(bean.getProviderNo()) %>' context="javaScript"/>********************************************************************************\n";
                        <% } %>
                    }

                    if (fax && pasteRx && typeof text === 'string' && text.length > 0) {
                        lastFaxPasteText = text;
                    }

                    //we support pasting into orig encounter and new casemanagement
                    demographicNo = <%=bean.getDemographicNo()%>;
                    noteEditor = "noteEditor" + demographicNo;
                    var pasteResult = Promise.resolve(true);
                    if (window.parent.opener) {
                        var opener = window.parent.opener;
                        var chartSpace = opener.ChartSpace;
                        if (chartSpace || matchesRxChart(opener.document.forms["caseManagementEntryForm"])) {
                            faxPasteCanRetry = false;
                            var inserted = chartSpace
                                ? typeof chartSpace.pasteRxToEncounter === 'function' && chartSpace.pasteRxToEncounter(text, matchesRxChart)
                                : opener.pasteToEncounterNote(text, null, null, null, true);
                            if (inserted === false) {
                                faxPasteCanRetry = true; // editor explicitly reported no insertion
                                if (print) alert('${carlos:forJavaScript(msg_noteRefused)}');
                                return Promise.resolve(false);
                            }
                            // A live editor has the text in its draft. Only the clinician can save that note.
                            if (fax && pasteRx && inserted === true) {
                                alert('${carlos:forJavaScript(msg_noteDraft)}');
                            }
                            if (print) {
                                printIframe();
                            }
                        } else if (matchesRxChart(window.parent.opener.document.encForm)) {
                            //oscarLog("4");
                            faxPasteCanRetry = false;
                            window.parent.opener.document.encForm.enTextarea.value = window.parent.opener.document.encForm.enTextarea.value + text;
                            if (print) {
                                printIframe();
                            }
                        } else if (<%= viewScriptChartContext.isEmpty() %> && window.parent.opener.document.getElementById(noteEditor) != undefined) {
                            faxPasteCanRetry = false;
                            window.parent.opener.document.getElementById(noteEditor).value = window.parent.opener.document.getElementById(noteEditor).value + text;
                            if (print) {
                                printIframe();
                            }
                        } else if (pasteRx) {
                            pasteResult = writeToEncounter(print, text);
                        }
                    } else {
                        pasteResult = writeToEncounter(print, text);
                    }
                    return pasteResult;
                } catch (e) {
                    alert("ERROR: could not paste to EMR" + e);
                    if (print) {
                        printIframe();
                    }
                    return Promise.resolve(false);
                }

            }

    function matchesRxChart(form) {
        return form && form.elements.demographicNo
            && form.elements.demographicNo.value === '<%= viewScriptDemographicNo %>'
            && ((form.elements.chartContext && form.elements.chartContext.value) || '')
                === '<%= SafeEncode.forJavaScript(viewScriptChartContext) %>';
    }
	function writeToEncounter(print, text) {
    	try {
			var url = "<%=request.getContextPath() %>/rx/WriteToEncounter";
			var prefPharmacy = "<%=prefPharmacy != null ? SafeEncode.forJavaScriptBlock(prefPharmacy) : ""%>";
			var options = {
				method: 'POST',
				headers: {'Content-Type': 'application/x-www-form-urlencoded', 'X-Requested-With': 'XMLHttpRequest', 'CSRF-TOKEN': getCsrfToken()},
				credentials: 'same-origin',
				body: "prefPharmacy=" + encodeURIComponent(prefPharmacy) +
						"&expectedDemographicNo=<%= bean.getDemographicNo() %>" +
						"&demographicNo=<%= bean.getDemographicNo() %>" +
						"<%= viewScriptChartContext.isEmpty() ? "" : "&chartContext=" + SafeEncode.forUriComponent(viewScriptChartContext) %>" +
						"&additionalNotes=" +
						"&body="+ encodeURIComponent(text)
			};
			faxPasteCanRetry = false;
			return fetch(url, options).then(function(ret){
				// Only this action's explicit pre-write rejection permits another append.
				// A 500, lost response or login redirect is not proof that nothing committed.
				var outcome = ret.headers.get('X-Carlos-Encounter-Write');
				if (!ret.ok || ret.redirected || outcome !== 'written') {
					faxPasteCanRetry = !ret.redirected && outcome === 'not-written';
					throw new Error('WriteToEncounter returned HTTP ' + ret.status);
				}
				try {
					if (print) printIframe();
					openEncounter(ret.headers.get('X-Carlos-Encounter-Note-Id'));
				} catch (e) {
					// The append is acknowledged. A window/layout error must not retry it.
					console.error('Encounter note saved; could not open encounter', e);
				}
				return true;
			}).catch(function(e) {
				alert("ERROR: could not paste to EMR" + e);
				if (print) {
					printIframe();
				}
				return false;
			});
		} catch (e) {
			alert("ERROR: could not paste to EMR" + e);
			return Promise.resolve(false);
		}
	}

            function openEncounter(savedNoteId) {
                var windowprops = "height=710,width=1024,location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=50,screenY=50,top=20,left=20";
                var currentDate = new Date().toISOString().substring(0, 10);
                var url = "<%= request.getContextPath() %>/encounter/IncomingEncounter?providerNo=<%= bean.getProviderNo() %>&demographicNo=<%= bean.getDemographicNo() %>&curProviderNo=<%= bean.getProviderNo() %>&userName=<carlos:encode value='<%= ProviderData.getProviderName(bean.getProviderNo()) %>' context="uriComponent"/>&curDate=" + currentDate;
                if (/^[1-9][0-9]*$/.test(savedNoteId)) url += '&noteId=' + savedNoteId;
                <% if (!viewScriptChartContext.isEmpty()) { %>
                url += '&chartContext=<%= SafeEncode.forJavaScript(SafeEncode.forUriComponent(viewScriptChartContext)) %>';
                <% } %>

                if (window.parent.opener && matchesRxChart(window.parent.opener.document.forms["caseManagementEntryForm"])) {
                    // redirect if encounter window open
                    window.parent.opener.location = url;
                    return window.parent.opener;
                }

                return window.open(url, 'encounter<%= viewScriptDemographicNo %>_<%= SafeEncode.forJavaScript(viewScriptChartContext) %>', windowprops);
            }

            var rxToPaste = null;

            function pasteRxToEchart() {
                var encounterWindow = openEncounter();
                encounterWindow.rxToPaste = rxToPaste;
            }

            // rememberChoice is true only when the prescriber picks an address. The page-load call
            // passes false so the address preselected for this patient's visit site is shown
            // without becoming the remembered default for other patients (issue #4673).
            function addressSelect(rememberChoice) {
                if (typeof hasPreview === 'undefined' || !hasPreview || !frames['preview']) return;
                <% if(vecAddressName != null) {
                 %>
                if (rememberChoice) setDefaultAddr();
                <%      for(int i=0; i<vecAddressName.size(); i++) {%>
                var clinicAddress = frames['preview'].document.getElementById("clinicAddress");
                if (clinicAddress && document.getElementById("addressSel").value == "<%=i%>") {
                    clinicAddress.innerHTML = "<%=SafeEncode.forJavaScript((String) vecAddress.get(i))%>";
                }
                <%       }
                      }%>

                <%if (comment != null){ %>
                setComment();
                <%}%>


            }


            function popupPrint(vheight, vwidth, varpage) { //open a new popup window
                var page = "" + varpage;
                windowprops = "height=" + vheight + ",width=" + vwidth + ",location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=0,screenY=0,top=0,left=0";//360,680
                var popup = window.open(page, "groupno", windowprops);
                if (popup != null) {
                    if (popup.opener == null) {
                        popup.opener = self;
                    }
                    popup.focus();
                }
            }

            function resizeFrame(height) {
                document.getElementById("preview").height = (parseInt(height) + 10) + "px";
            }

        </script>
        <%
            String signatureRequestId = "";
            signatureRequestId = DigitalSignatureUtils.issue(session, loggedInInfo.getLoggedInProviderNo(),
                    ModuleType.PRESCRIPTION, bean.getDemographicNo());

            // Faxing persists a FaxJob, so FrmCustomedPDFServlet requires _rx WRITE for the script's
            // patient; gate the Fax buttons on the same right so the page never offers a fax the
            // server will refuse (a read-only reprint of a signed script would otherwise show an
            // enabled Fax button and then a refusal).
            //
            // The gate MUST resolve the same target the server authorizes: the persisted prescription
            // named by scriptIdForFax, NOT the session bean's demographic. The persisted row is the
            // authority for patient-scoped authorization even if the session chart has changed.
            // No id, or an id that resolves to nothing or to a
            // row with no patient, means there is nothing faxable — closed, not open.
            //
            // Nothing in here may throw. hasPrivilege rethrows PatientDirectiveException
            // (SecurityInfoManagerImpl) and the DAO lookup can fail on its own; from a JSP either is a
            // 500 on the whole print/fax page rather than a disabled button. Any failure leaves the
            // gate false: Fax off, page still renders.
            // BOTH halves of the gate — may-I-fax and is-it-signed — must describe the SAME
            // prescription, the one scriptIdForFax names, because that is the row the servlet signs
            // from. Reading the permission from the persisted row and the signature from the session
            // stash would let a stash holding a different script decide whether Fax lights up.
            boolean canFaxScript = false;
            boolean faxTargetSigned = false;
            try {
                if (!scriptIdForFax.isEmpty()) {
                    io.github.carlos_emr.carlos.commn.model.Prescription faxTarget =
                            SpringUtils.getBean(io.github.carlos_emr.carlos.commn.dao.PrescriptionDao.class)
                                    .find(Integer.parseInt(scriptIdForFax));
                    if (faxTarget != null && faxTarget.getDemographicId() != null) {
                        io.github.carlos_emr.carlos.managers.SecurityInfoManager faxSecurityManager =
                                SpringUtils.getBean(io.github.carlos_emr.carlos.managers.SecurityInfoManager.class);
                        io.github.carlos_emr.carlos.utility.LoggedInInfo faxLoggedInInfo =
                                io.github.carlos_emr.carlos.utility.LoggedInInfo.getLoggedInInfoFromSession(request);
                        canFaxScript = faxSecurityManager.hasPrivilege(faxLoggedInInfo,
                                        "_rx", "w", String.valueOf(faxTarget.getDemographicId()))
                                && faxSecurityManager.hasPrivilege(faxLoggedInInfo,
                                        "_demographic", "r", String.valueOf(faxTarget.getDemographicId()))
                                && faxSecurityManager.hasPrivilege(faxLoggedInInfo, "_fax", "w", null);
                        faxTargetSigned = faxTarget.getDigitalSignatureId() != null;
                    }
                }
            } catch (RuntimeException e) {
                io.github.carlos_emr.carlos.utility.MiscUtils.getLogger()
                        .warn("Fax gate could not be resolved; leaving Fax disabled", e);
                canFaxScript = false;
                faxTargetSigned = false;
            }
            // The third condition on the Fax buttons: the servlet refuses a fax whose destination is
            // not usable ("Valid fax number not found!"). Computed once here so the server-rendered
            // disabled state and the JavaScript gate cannot drift apart — the initial markup must
            // already reflect it, or the buttons render live until the first signature-pad event
            // fires and a click in that window submits a fax the servlet rejects.
            //
            // Only accounts eligible for the destination are offered.
            java.util.Set<String> usableFaxSenderNumbers = new java.util.HashSet<>();
            List<FaxConfig> faxConfigs = java.util.Collections.emptyList();
            if (CarlosProperties.getInstance().isRxFaxEnabled()) {
                try {
                    faxConfigs = SpringUtils.getBean(FaxManager.class).getFaxGatewayAccounts(loggedInInfo);
                } catch (RuntimeException e) {
                    io.github.carlos_emr.carlos.utility.MiscUtils.getLogger()
                            .warn("Fax sender accounts could not be loaded; leaving Fax disabled", e);
                }
            }
            boolean hasFaxSenderAccount = faxConfigs != null && !faxConfigs.isEmpty();
            if (faxConfigs == null) faxConfigs = java.util.Collections.emptyList();
            for (FaxConfig account : faxConfigs) {
                if (account.getFaxNumber() == null || account.getFaxNumber().isBlank()) continue;
                try {
                    io.github.carlos_emr.carlos.fax.provider.FaxDestination.forQueue(
                            pharmacy == null ? null : pharmacy.faxAsNumber(), account.getProviderType());
                    usableFaxSenderNumbers.add(account.getFaxNumber());
                } catch (io.github.carlos_emr.carlos.fax.provider.FaxProviderException invalidDestination) {
                    // Leave this account disabled; the server repeats validation at submission.
                }
            }
            boolean hasPharmacyFax = !usableFaxSenderNumbers.isEmpty();
            String selectedFaxSenderNumber = io.github.carlos_emr.carlos.fax.provider.FaxDestination.selectContactSender(
                    faxConfigs, usableFaxSenderNumbers, preferredSenderPhone);
            // The fourth condition, and the reason it is a variable both halves of the gate read:
            // sendFax() reads frames['preview'].document, and the #preview iframe is only emitted
            // inside `if (bean.getStashSize() > 0)` further down. With an empty stash the buttons
            // would look live and the click would die on an undefined frame with nothing shown to
            // the user. The signature pad, by contrast, IS rendered when the stash is empty, so a
            // pad event can reach signatureHandler there — the JavaScript gate must carry this
            // term too, or it re-enables buttons the server deliberately rendered disabled.
            boolean previewAvailable = bean.getStashSize() > 0;
        %>
        <script type="text/javascript">
            var POLL_TIME = 1500;
            var counter = 0;
            var isRxFaxEnabled = "<%=CarlosProperties.getInstance().isRxFaxEnabled()%>";
            var savedAdditionalNotesHash = '<%= io.github.carlos_emr.carlos.managers.RxSourceVersionValidator.commentDigest(comment) %>';
            var notesConflict = false;
            var faxScriptNo = "<carlos:encode value='<%= scriptIdForFax %>' context="javaScriptBlock"/>";
            // Ordinary Print and Paste also needs these, even when Rx faxing is disabled.
            var hasPreview = <%= previewAvailable ? "true" : "false" %>;
            var isReprint = <%= "true".equals(reprint) ? "true" : "false" %>;
            var faxSubmissionPending = false;
            var faxSubmissionUncertain = false;
            var faxPreviewReloading = false;
            var faxNotesState = null;
            // A fax the server has accepted for this script. The prescription is with the
            // pharmacy from that point on, so no later step -- including recovery from a failed
            // encounter paste -- may re-open Fax or Fax & Paste, or let the frozen note that was
            // faxed be rewritten on the stored record.
            var faxQueued = false;
            // The exact text the queued fax carried, held so a failed encounter paste can be
            // retried with that text rather than whatever the page shows afterwards.
            var faxPasteRetryText = null;
            // The fully composed encounter note text for the in-flight fax. Retry must reuse this
            // exact string, including the original header/footer lines, rather than rebuilding
            // them with a later timestamp or changed page state.
            var lastFaxPasteText = null;
            var faxPasteCanRetry = false;
            var faxPasteRetryPending = false;

            function lockFaxNotes() {
                var notes = document.getElementById('additionalNotes');
                if (!notes || faxNotesState) return;
                var saveButton = document.getElementById('saveAdditionalNotes');
                faxNotesState = {
                    notes: notes,
                    value: notes.value,
                    readOnly: notes.readOnly,
                    disabled: notes.disabled,
                    saveButton: saveButton,
                    saveDisabled: saveButton ? saveButton.disabled : false
                };
                // Read-only keeps the frozen note selectable for copying after a paste error.
                notes.readOnly = true;
                if (saveButton) saveButton.disabled = true;
            }

            function unlockFaxNotes() {
                if (!faxNotesState) return;
                faxNotesState.notes.value = faxNotesState.value;
                faxNotesState.notes.readOnly = faxNotesState.readOnly;
                faxNotesState.notes.disabled = faxNotesState.disabled;
                if (faxNotesState.saveButton) {
                    faxNotesState.saveButton.disabled = faxNotesState.saveDisabled;
                }
                faxNotesState = null;
            }

            function setFaxControlsDisabled(disabled) {
                ['faxButton', 'faxPasteButton'].forEach(function (id) {
                    var control = document.getElementById(id);
                    if (control) control.disabled = disabled;
                });
                // Printing/pasting needs neither a fax account nor a signature.
                var printPasteButton = document.getElementById('printPasteButton');
                if (printPasteButton) {
                    printPasteButton.disabled = isReprint || !hasPreview || faxSubmissionPending || faxQueued
                            || faxSubmissionUncertain || faxPreviewReloading;
                }
            }

            function shouldDisableFaxControls() {
                return faxSubmissionPending
                        || faxQueued
                        || faxSubmissionUncertain
                        || faxPreviewReloading
                        || signatureAssociationPending
                        || signatureAssociationFailed
                        || typeof hasPreview === 'undefined'
                        || !hasPreview
                        || !hasFaxNumber
                        || !hasFaxSenderAccount
                        || !canFaxScript
                        || !(isSignatureSaved || hasStoredSignature);
            }

            function resetFailedFaxSubmission(previousUnloadHandler) {
                faxSubmissionPending = false;
                lastFaxPasteText = null;
                unlockFaxNotes();
                setFaxControlsDisabled(shouldDisableFaxControls());
                window.onbeforeunload = previousUnloadHandler;
            }

            function matchesFaxPreview(form) {
                return Boolean(form && form.getAttribute('data-script-id') === faxScriptNo
                        && form.elements.demographic_no
                        && form.elements.demographic_no.value === '<%= bean.getDemographicNo() %>');
            }

            function restoreFaxPreviewAfterFailure() {
                // The explicit rejection replaced preview2Form with a result page.
                // Rebuild the saved preview before offering a retry; otherwise the
                // next Fax click dereferences missing fields and cannot submit.
                faxPreviewReloading = true;
                lockFaxNotes();
                setFaxControlsDisabled(true);
                var frame = document.getElementById('preview');
                var ready = function () {
                    frame.removeEventListener('load', ready);
                    try {
                        faxPreviewReloading = !matchesFaxPreview(frame.contentWindow.document.getElementById('preview2Form'));
                        if (!faxPreviewReloading) unlockFaxNotes();
                        else document.getElementById('faxPreviewChanged').hidden = false;
                    } catch (error) {
                        console.error('Could not reload the rejected fax preview', error);
                    }
                    setFaxControlsDisabled(shouldDisableFaxControls());
                };
                frame.addEventListener('load', ready);
                frame.src = frame.getAttribute('src');
            }

            function markFaxSubmissionUncertain(capturedPasteText) {
                faxSubmissionPending = false;
                faxSubmissionUncertain = true;
                faxPasteCanRetry = false;
                // Neither resubmit nor paste an assertion that the fax was queued.
                // Keep notes frozen until the clinician verifies the fax outbox.
                setFaxControlsDisabled(shouldDisableFaxControls());
                var message = document.getElementById('faxSubmissionUncertain');
                if (message) message.hidden = false;
                var recoveryText = document.getElementById('faxSubmissionRecoveryText');
                if (recoveryText && capturedPasteText) {
                    recoveryText.value = capturedPasteText;
                    recoveryText.hidden = false;
                }
                window.onbeforeunload = null;
            }

            function enterFaxPasteRecovery(capturedPasteText) {
                // Fax & Paste queued the fax and then failed to write the encounter note.
                // The submission is over, so the page must stop behaving as if one were in
                // flight, but the fax itself must not become repeatable: shouldDisableFaxControls()
                // keeps both fax buttons disabled through faxQueued.
                faxSubmissionPending = false;
                faxQueued = true;
                setFaxControlsDisabled(shouldDisableFaxControls());
                // The note stays frozen on purpose -- read-only, and still holding exactly what
                // the fax carried, so it can be selected and copied if every retry fails.
                faxPasteRetryText = capturedPasteText;
                var retryRow = document.getElementById('faxPasteRetryRow');
                if (retryRow) retryRow.style.display = '';
                var retryButton = document.getElementById('faxPasteRetryButton');
                if (retryButton) retryButton.disabled = !faxPasteCanRetry;
                var uncertain = document.getElementById('faxPasteUncertain');
                if (uncertain) uncertain.hidden = faxPasteCanRetry;
                var recoveryText = document.getElementById('faxPasteRecoveryText');
                if (recoveryText) recoveryText.value = capturedPasteText;
                // The fax was sent, so the unload guard's "fax has not been sent" warning would
                // now be false. Leave it cleared and let the clinician close the window.
            }

            function retryFaxPaste() {
                if (typeof faxPasteRetryText !== 'string' || !faxPasteCanRetry || faxPasteRetryPending || faxSubmissionUncertain) return false;
                faxPasteRetryPending = true;
                var retryButton = document.getElementById('faxPasteRetryButton');
                if (retryButton) retryButton.disabled = true;
                // Repeat the exact encounter note text the fax already carried, including its
                // original header/footer, never a later recomposition from current page state.
                printPaste2Parent(false, true, true, faxPasteRetryText, true).then(function (pasted) {
                    faxPasteRetryPending = false;
                    if (pasted) {
                        faxPasteRetryText = null;
                        lastFaxPasteText = null;
                        var retryRow = document.getElementById('faxPasteRetryRow');
                        if (retryRow) retryRow.style.display = 'none';
                        setTimeout(function () { window.top.close(); }, 3000);
                    } else {
                        enterFaxPasteRecovery(faxPasteRetryText);
                    }
                }, function (e) {
                    console.error('Encounter paste retry failed', e);
                    faxPasteRetryPending = false;
                    faxPasteCanRetry = false;
                    enterFaxPasteRecovery(faxPasteRetryText);
                });
                return true;
            }

            function refreshImage(storedId) {
                if (storedId && /^[1-9][0-9]*$/.test(storedId)) refreshImage.confirmedId = storedId;
                if (!refreshImage.confirmedId) return;
                // An empty/new prescription has no preview frame. A cosmetic refresh must
                // not turn a confirmed server-side signature association into a failed save.
                if (!hasPreview || !frames["preview"]) return;
                let previewDocument;
                try {
                    previewDocument = frames["preview"].document;
                } catch (unavailablePreview) {
                    return;
                }
                if (!previewDocument) return;
                counter = counter + 1;
                const signatureImage = previewDocument.getElementById("signature");
                if (signatureImage) {
                    signatureImage.src = "<%=SafeEncode.forJavaScript(request.getContextPath())%>/imageRenderingServlet"
                        + "?source=signature_stored&digitalSignatureId=" + refreshImage.confirmedId + "&rand=" + counter;
                }
                const imageField = previewDocument.getElementById('imgFile');
                if (imageField) imageField.value = '';
            }

            function sendFax(pasteAfterSuccess) {
                if (faxSubmissionPending || faxQueued || faxSubmissionUncertain || faxPreviewReloading
                        || signatureAssociationPending || signatureAssociationFailed) {
                    return false;
                }
                let faxNumber = document.getElementById('faxNumber');
                if (!faxNumber || faxNumber.selectedIndex < 0) {
                    return false;
                }
                // First load and error pages may not contain the preview inputs yet.
                // Leave submission state untouched until the actual form is usable.
                try {
                    if (!frames['preview'] || !frames['preview'].document
                            || !frames['preview'].document.getElementById('finalFax')) {
                        document.getElementById('rxPreviewLoading').hidden = false;
                        return false;
                    }
                } catch (previewAccessError) {
                    document.getElementById('rxPreviewLoading').hidden = false;
                    return false;
                }
                var previousUnloadHandler = window.onbeforeunload;
                window.onbeforeunload = null;
                frames['preview'].document.getElementById('finalFax').value = faxNumber.options[faxNumber.selectedIndex].value;
                // A signature-pad request id identifies a signature capture, not a fax attempt.
                // Reusing it made a second click collide with the first attempt's clinical PDF.
                // Give every fax submission a fresh path-safe identifier instead.
                var faxDocumentId = '<%=signatureRequestId%>-' + Date.now() + '-' + Math.random().toString(36).slice(2, 12);
                // Bind Fax & Paste to the exact text visible at the click. Freeze notes until
                // this attempt finishes so a subsequent edit cannot overtake the fax's stored
                // record read while the first notes save is still in flight.
                var capturedPasteText = null;
                if (pasteAfterSuccess) {
                    var previewForm = document.getElementById('preview').contentWindow.document.getElementById('preview2Form');
                    capturedPasteText = previewForm.elements['rx_no_newlines'].value +
                            (document.all ? '' : '\n');
                    if (document.getElementById('additionalNotes') !== null) {
                        var additionalNotes = document.getElementById('additionalNotes').value.trim();
                        if (additionalNotes) {
                            capturedPasteText += additionalNotes + '\n';
                        }
                    }
                }
                lastFaxPasteText = null;
                faxSubmissionPending = true;
                setFaxControlsDisabled(true);
                try {
                    lockFaxNotes();
                    onPrint2('oscarRxFax', faxScriptNo,
                            faxDocumentId, Boolean(pasteAfterSuccess), capturedPasteText,
                            previousUnloadHandler);
                } catch (e) {
                    resetFailedFaxSubmission(previousUnloadHandler);
                    throw e;
                }
                return true;

            }

            function unloadMess() {
                mess = '${carlos:forJavaScript(msg_signatureSent)}';
                if (isSignatureDirty) {
                    mess = '${carlos:forJavaScript(msg_signatureDirty)}';
                }
                return mess;
            }

            var isSignatureDirty = false;
            var isSignatureSaved = false;
            var signatureAssociationPending = false;
            var signatureAssociationFailed = false;
            var signatureAssociationSequence = 0;
            var signatureAssociationQueue = Promise.resolve();
            <% if (CarlosProperties.getInstance().isRxFaxEnabled()) { %>
            var hasFaxNumber = <%= hasPharmacyFax ? "true" : "false" %>;
            var hasFaxSenderAccount = <%= hasFaxSenderAccount ? "true" : "false" %>;
            var canFaxScript = <%= canFaxScript ? "true" : "false" %>;
            // The script already carries a stored signature (the prescriber's stamp applied on write,
            // or a signature saved earlier). The fax servlet signs from it whenever no fresh pad
            // capture is present, so pad strokes or Clear must not grey out Fax for such a script.
            var hasStoredSignature = <%= faxTargetSigned ? "true" : "false" %>;
            <% } %>

            function signatureHandler(e) {
                isSignatureDirty = e.isDirty;
                isSignatureSaved = false;
                e.target.onbeforeunload = null;
                <% if (CarlosProperties.getInstance().isRxFaxEnabled()) { //%>
                setFaxControlsDisabled(shouldDisableFaxControls());
                <% } %>
                if (e.isSave) {
                    <% if (CarlosProperties.getInstance().isRxFaxEnabled()) { //%>
                    if (hasFaxNumber) {
                        e.target.onbeforeunload = unloadMess;
                    }
		<% }

		// Link the drawn signature to the same server-resolved prescription used by the
		// preview, Additional Notes and fax. Only the digits-validated target is emitted.
		if (!scriptIdForFax.isEmpty()) {
		%>
                    associateSavedSignature(e, '<%= scriptIdForFax %>');
                    <% } %>

                }
            }

function updateSignatureAssociationControls() {
    const warning = document.getElementById('signatureAssociationError');
    if (warning) warning.hidden = !signatureAssociationFailed;
    updateHalfLetterPrintControls();
    if (typeof canFaxScript !== 'undefined') {
        setFaxControlsDisabled(shouldDisableFaxControls());
    }
}

function updateHalfLetterPrintControls() {
    let button;
    try {
        const previewFrame = frames['preview'];
        button = previewFrame && previewFrame.document
                ? previewFrame.document.getElementById('halfLetterPrint') : null;
    } catch (unavailablePreview) {
        // Navigation can temporarily hide the preview document. Its load handler resynchronizes
        // the button, and the click guard still prevents printing during the signature save.
        return;
    }
    if (!button) return;
    const blocked = signatureAssociationPending || signatureAssociationFailed;
    button.disabled = blocked;
    button.style.opacity = blocked ? '0.5' : '';
    button.style.cursor = signatureAssociationPending ? 'wait' : (signatureAssociationFailed ? 'not-allowed' : 'pointer');
}

function associateSavedSignature(event, scriptId) {
    cancelPendingFax();
    if (faxSubmissionPending || faxQueued || faxSubmissionUncertain) {
        return Promise.resolve(false);
    }
    const sequence = ++signatureAssociationSequence;
    const storedImageUrl = event.storedImageUrl;
    signatureAssociationPending = true;
    signatureAssociationFailed = false;
    isSignatureSaved = false;
    updateSignatureAssociationControls();
    // Serialize repeated pad saves: an older, slower POST must not overwrite a newer link.
    const attempt = signatureAssociationQueue.catch(function () {}).then(function () {
        const signId = new URL(storedImageUrl, window.location.href).searchParams.get('digitalSignatureId');
        if (!/^[1-9][0-9]*$/.test(signId || '')) throw new Error('Invalid signature identifier');
        return setDigitalSignatureToRx(signId, scriptId);
    });
    signatureAssociationQueue = attempt;
    return attempt.then(function () {
        if (sequence !== signatureAssociationSequence) return;
        isSignatureSaved = true;
        if (typeof hasStoredSignature !== 'undefined') hasStoredSignature = true;
        refreshImage(new URL(storedImageUrl, window.location.href).searchParams.get('digitalSignatureId'));
    }).catch(function () {
        if (sequence !== signatureAssociationSequence) return;
        isSignatureSaved = false;
        signatureAssociationFailed = true;
    }).finally(function () {
        if (sequence !== signatureAssociationSequence) return;
        signatureAssociationPending = false;
        updateSignatureAssociationControls();
    });
}

function setDigitalSignatureToRx(digitalSignatureId, scriptId) {
	return fetch('<%=request.getContextPath() %>/rx/saveDigitalSignature', {
		method: 'POST',
		headers: {'Content-Type': 'application/x-www-form-urlencoded', 'X-Requested-With': 'XMLHttpRequest', 'CSRF-TOKEN': getCsrfToken()},
		credentials: 'same-origin',
		// Names the window's patient: the server refuses a script of any other patient (#3908).
		body: 'method=saveDigitalSignature&digitalSignatureId=' + encodeURIComponent(digitalSignatureId) + '&scriptId=' + encodeURIComponent(scriptId)
			+ '&demographicNo=<%= viewScriptDemographicNo %>'
	}).then(function (response) {
		if (!response.ok || response.redirected || response.headers.get('X-Carlos-Signature-Write') !== 'written') {
            throw new Error('Signature association was not confirmed');
        }
	});
}

            function toggleFaxButtons(disabled) {
                document.getElementById("faxButton").disabled = disabled;
                document.getElementById("faxPasteButton").disabled = disabled;
            }

            function enableExistingSignature() {
                toggleFaxButtons(false);
                frames["preview"].document.onreadystatechange = function (event, readystate) {
                    if (frames["preview"].document.readyState === "complete") {
                        refreshImage();
                    }
                }
            }

            function showFaxWarning() {
                if (typeof hasFaxNumber !== 'undefined' && !hasFaxNumber) {
                    document.getElementById("faxWarningNote").style.display = "block";
                }
            }

            var requestIdKey = "<%=signatureRequestId %>";

        </script>
        <style media="all">
            * {
                font: 13px/1.231 arial, helvetica, clean, sans-serif;
            }

            .warning-note {
                background-color: #ffffcc;
                color: #cc6600;
                padding: 20px;
                border: 1px solid #cc6600;
                border-radius: 5px;
                display: none;
            }
        </style>

    </head>

<body topmargin="0" leftmargin="0" vlink="#0000FF"
	onload="addressSelect(false);showFaxWarning();">

    <div id="bodyView">
        <p id="signatureAssociationError" class="alert alert-danger" role="alert" hidden><fmt:message key="ViewScript.js.signatureAssociationFailed"/></p>


            <table border="0" cellpadding="0" cellspacing="0"
                   style="border-collapse: collapse" bordercolor="#111111" width="100%"
                   id="AutoNumber1" height="100%">
                <tr>
                    <td width="100%"
                        style="padding-left: 3px; padding-right: 3px; padding-top: 2px; padding-bottom: 2px"
                        height="0%" colspan="2">

                    </td>
                </tr>

                <tr>
                    <td width="100%" class="leftGreyLine" height="100%" valign="top">
                        <table style="border-collapse: collapse" bordercolor="#111111"
                               width="100%" height="100%">

                            <tr>
				<td>
                                    <div class="DivContentPadding">
					<% if (bean.getStashSize() > 0) { %>
                                        <iframe id='preview' name='preview' width=420px height=890px title="<fmt:message key="RxPreview.title"/>"
							src="<%= request.getContextPath() %>/rx/ViewPreview2?scriptId=<%= scriptIdForFax %>&demographicNo=<%= viewScriptDemographicNo %>&rePrint=<%=reprint%>&pharmacyId=<carlos:encode value='<%= StringUtils.noNull(request.getParameter("pharmacyId")) %>' context="uriComponent"/><%= viewScriptChartContext.isEmpty() ? "" : "&amp;chartContext=" + SafeEncode.forHtmlAttribute(SafeEncode.forUriComponent(viewScriptChartContext)) %>"
							align=center border=0 frameborder=0></iframe>
                                        <script type="text/javascript">
                                            document.getElementById('preview').addEventListener('load', function () {
                                                setComment(); updateHalfLetterPrintControls(); var notice = document.getElementById('rxPreviewLoading'); if (notice) notice.hidden = true;
                                            });
                                        </script></div>
					<% } %>
                                    <p id="selectedPharmacy" role="status" hidden><fmt:message key="oscarRx.printPharmacyInfo.paperSizeWarning"/></p>
                                </td>

                                <td valign=top><form name="RxClearPendingForm" action="${pageContext.request.contextPath}/rx/clearPending" method="post">
                                    <input type="hidden" name="action" id="action" value=""/>
                                    <input type="hidden" name="demographicNo" value="<%= viewScriptDemographicNo %>"/>
                                    <div class="warning-note" id="faxWarningNote">
                                        <strong><fmt:message key="ViewScript.msgWarning"/></strong> <fmt:message key="ViewScript.msgFaxWarning"/><br/><br/><fmt:message key="ViewScript.msgFaxWarningHelp"/>
                                    </div>
                                </form>
                                    <script type="text/javascript">
                                        function clearPending(actionValue) {
                                            cancelPendingFax();
                                            var form = document.forms["RxClearPendingForm"];
                                            if (form && form.elements["action"]) {
                                                form.elements["action"].value = actionValue;
                                                form.submit();
                                            } else {
                                                console.warn("RxClearPendingForm not found, skipping clearPending()");
                                            }
                                        }

                                        function clearPendingFax() {
                                            parent.window.location = "<%= request.getContextPath() %>/rx/close.html";
                                            try { var m = parent.document.getElementById('carlosModal'); if (m) { var bs = (typeof parent.bootstrap !== 'undefined') ? parent.bootstrap : (typeof bootstrap !== 'undefined' ? bootstrap : null); if (bs) { var modal = bs.Modal.getInstance(m); if (modal) { modal.hide(); } } } } catch(e) { parent.window.location = '<%= request.getContextPath() %>/rx/close.html'; }
                                        }

                                        function ShowDrugInfo(drug, din) {
                                            window.open('${carlos:forJavaScript(ctx)}/rx/drugInfo?GN=' + encodeURIComponent(drug)
                                                + (din && din !== "null" && din !== "0" ? "&DIN=" + encodeURIComponent(din) : ""), "_blank",
                                                "location=no, menubar=no, toolbar=no, scrollbars=yes, status=yes, resizable=yes");
                                        }


                                var initialPharmacy = JSON.parse('<carlos:encode value="<%= pharmacyPreviewJson %>" context="javaScript"/>');
                                function printPharmacy(id) {
                                    var json = initialPharmacy;
                                    if (!json || String(json.id) !== String(id)) return;
                                    var lines = [];
                                    function addLine(label, values, separator) {
                                        var value = values.map(function (item) {
                                            return item == null ? '' : String(item).trim();
                                        }).filter(function (item) { return item !== ''; }).join(separator);
                                        if (value) lines.push(label + pharmacyText(value));
                                    }
                                    addLine('', [json.name], '');
                                    addLine('', [json.address], '');
                                    addLine('', [json.city, json.province, json.postalCode], ', ');
                                    addLine('Tel:', [json.phone1, json.phone2], ' ');
                                    addLine('Fax:', [json.fax], '');
                                    addLine('Email:', [json.email], '');
                                    addLine('Note:', [json.notes], '');
                                    var text = lines.join('<br>');

                                    text += '<br><br><a class="noprint" style="text-align:center;" onclick="parent.reducePreview();" href="javascript:void(0);">${carlos:forJavaScript(msg_removePharmacyInfo)}</a>';
                                    text += "<input type='hidden' name='pharmacyInfo' value='" + pharmacyText(id) + "' />";
                                    expandPreview(text);
                                }

                                        function pharmacyText(value) {
                                            return String(value == null ? '' : value).replace(/[&<>"']/g, function (character) {
                                                return {'&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;'}[character];
                                            });
                                        }

                                        var pharmacyPreviewHtml = '';
                                        function applyPharmacyPreview() {
                                            var frame = document.getElementById('preview');
                                            var target;
                                            try {
                                                target = frame && frame.contentWindow.document.getElementById('pharmInfo');
                                            } catch (error) {
                                                return false;
                                            }
                                            if (!target) return false;
                                            target.innerHTML = pharmacyPreviewHtml;
                                            return true;
                                        }

                                        function expandPreview(text) {
                                            pharmacyPreviewHtml = text;
                                            try { var dlg = parent.document.querySelector('#carlosModal .modal-dialog'); if (dlg) dlg.classList.add('modal-xl'); } catch(e) {}
                                            var frame = document.getElementById('preview');
                                            if (frame) frame.style.width = "600px";
                                            applyPharmacyPreview();
                                            var warning = document.getElementById('selectedPharmacy');
                                            if (warning) warning.hidden = !frame;
                                        }

                                        function reducePreview() {
                                            pharmacyPreviewHtml = '';
                                            try { var dlg = parent.document.querySelector('#carlosModal .modal-dialog'); if (dlg) dlg.classList.remove('modal-xl'); } catch(e) {}
                                            var frame = document.getElementById('preview');
                                            if (frame) frame.style.width = "460px";
                                            applyPharmacyPreview();
                                            var warning = document.getElementById('selectedPharmacy');
                                            if (warning) warning.hidden = true;
                                        }
                                        var pharmacyPreviewFrame = document.getElementById('preview');
                                        if (pharmacyPreviewFrame) {
                                            pharmacyPreviewFrame.addEventListener('load', applyPharmacyPreview);
                                            printPharmacy(initialPharmacy ? initialPharmacy.id : '');
                                        }
                                    </script>

                                    <table cellpadding=10 cellspacingp=0>
                                        <% //vecAddress=null;
                                            if (vecAddress != null) { %>
                                        <tr>
                                            <td align="left" colspan=2><label for="addressSel"><fmt:message key="ViewScript.msgAddress"/></label>
                                                <select name="addressSel" id="addressSel" onChange="addressSelect(true)"
                                                        style="width:200px;">
                                                    <% String rxAddr = appointmentAddressIndex != null
                                                            ? appointmentAddressIndex : (String) session.getAttribute("RX_ADDR");
                                                        for (int i = 0; i < vecAddressName.size(); i++) {
                                                            String te = (String) vecAddressName.get(i);
                                                            String tf = (String) vecAddress.get(i);%>

                                                    <option value="<%=i%>"
                                                            <% if ( rxAddr != null && rxAddr.equals(""+i)){ %>SELECTED<%}%>
                                                    ><carlos:encode value='<%= te %>'/>
                                                    </option>
                                                    <% }%>

                                                </select>
                                            </td>
                                        </tr>
                                        <% } %>
                                        <tr>
                                            <td colspan=2 style="font-weight: bold;"><span><fmt:message key="ViewScript.msgActions"/></span>
                                            </td>
                                        </tr>

                                        <tr>
                                            <!--td width=10px></td-->
                                            <td><fmt:message key="ViewScript.msgPageSize"/>
                                                <select name="printPageSize" id="printPageSize"
                                                        style="height:20px;font-size:10px">
                                                    <%
                                                        String rxPageSize = (String) request.getSession().getAttribute("rxPageSize");
                                                        for (int i = 0; i < vecPageSizes.size(); i++) {
                                                            String te = (String) vecPageSizes.get(i);
                                                            String tf = (String) vecPageSizeValues.get(i);%>
                                                    <option value="<%=tf%>"
                                                            <%if(rxPageSize!=null && rxPageSize.equals(tf)){%>SELECTED<%}%>
                                                    ><%=te%>
                                                    </option>
                                                    <% }%>
                                                </select>
                                            </td>
                                        </tr>
                                        <tr>
                                            <td style="padding-bottom: 0"><span><input type=button
                                                                                       id="printButton"
                                                                                       <%= !previewAvailable ? "disabled='true'" : "" %>
                                                                                       value="<fmt:message key="ViewScript.msgPrint"/>"
                                                                                       class="btn btn-outline-secondary"
                                                                                       style="width: 210px"
                                                                                       onClick="javascript:printIframe();"/></span>
                                            </td>
                                        </tr>
                                        <tr>
                                            <td style="padding-top: 0"><span><input type=button
                                                    <%=reprint.equals("true") || !previewAvailable ? "disabled='true'" : ""%>
                                                                                    value="<fmt:message key="ViewScript.msgPrintAndPaste"/>"
                                                                                    class="btn btn-outline-primary"
                                                                                    style="width: 210px"
                                                                                    id="printPasteButton" onClick="printPaste2Parent(true, false, true);"/></span>
                                            </td>
                                        </tr>
                                        <% if (CarlosProperties.getInstance().isRxFaxEnabled()) { %>
                                        <tr>
                                            <td style="padding-bottom: 0">
                                                <% if (pharmacy != null && !io.github.carlos_emr.carlos.fax.provider.FaxDestination
                                                        .storedContact(pharmacy.getFax()).extension().isEmpty()) { %>
                                                    <p class="alert alert-warning" role="alert"><fmt:message key="phone.faxExtensionNotDialled"/></p>
                                                <% } %>
                                                <span><fmt:message key="ViewScript.msgFromFaxNumber"/></span>
                                                <select id="faxNumber" name="faxNumber">
                                                    <%
                                                        for (FaxConfig faxConfig : faxConfigs) {
                                                    %>
                                                    <option value="<carlos:encode value='<%= faxConfig.getFaxNumber() %>' context="htmlAttribute"/>"
                                                            <%= usableFaxSenderNumbers.contains(faxConfig.getFaxNumber()) ? "" : "disabled" %>
                                                            <%= usableFaxSenderNumbers.contains(faxConfig.getFaxNumber()) && java.util.Objects.equals(selectedFaxSenderNumber, faxConfig.getFaxNumber()) ? "selected" : "" %>><carlos:encode value='<%= faxConfig.getAccountName() %>' context="html"/>
                                                    </option>
                                                    <%
                                                        }
                                                    %>
                                                </select>
                                            </td>
                                        </tr>

					<%
						// Exactly the conditions the JavaScript gate applies, from the same values:
						// same prescription for both halves (the persisted row scriptIdForFax names,
						// never the session stash), and the same pharmacy-fax requirement.
						//
						// previewAvailable is declared once with the other gate terms above and
						// read by both halves: enabling Fax requires BOTH a faxable record and the
						// preview sendFax() depends on.
						String isFaxDisabled =
								(!canFaxScript || !faxTargetSigned || !hasPharmacyFax
										|| !hasFaxSenderAccount || !previewAvailable)
										? "disabled" : "";
					%>
                                        <tr>
						<td style="padding-top: 0; padding-bottom: 0"><span><input type=button value="<fmt:message key="ViewScript.msgFax"/>"
										 class="btn btn-outline-secondary" id="faxButton" style="width: 210px"
										 onClick="sendFax(false);" <%=isFaxDisabled%>/></span>
                                            </td>
                                        </tr>
                                        <tr>
                            <td style="padding-top: 0"><span><input type=button value="<fmt:message key="ViewScript.msgFaxAndPaste"/>"
                                    class="btn btn-outline-primary" id="faxPasteButton" style="width: 210px"
                                    onClick="sendFax(true);" <%=isFaxDisabled%>/></span>

                                            </td>
                                        </tr>
                                        <%-- Shown only by enterFaxPasteRecovery(), when the fax was queued
                                             but the encounter note could not be written. It repeats the
                                             encounter paste with the text the fax carried; the fax itself
                                             stays disabled so the pharmacy cannot receive it twice. --%>
                                        <tr id="faxSubmissionUncertain" hidden>
                                            <td><p role="alert"><fmt:message key="ViewScript.msgFaxUncertain"/></p>
                                                <textarea id="faxSubmissionRecoveryText" hidden readonly rows="6" style="width: 100%"
                                                          aria-label="<fmt:message key="ViewScript.msgFaxRecoveryText"/>"></textarea>
                                            </td>
                                        </tr>
                                        <tr id="rxPreviewLoading" hidden><td colspan="4"><p role="status"><fmt:message key="oscarRx.previewLoading"/></p></td></tr>
                                        <tr id="faxPreviewChanged" hidden>
                                            <td><p role="alert"><fmt:message key="ViewScript.msgFaxPreviewChanged"/></p></td>
                                        </tr>
                                        <tr id="faxPasteRetryRow" style="display: none">
                                            <td style="padding-top: 0"><span><input type=button
                                                    value="<fmt:message key="ViewScript.msgRetryPaste"/>"
                                                    class="btn btn-outline-danger" id="faxPasteRetryButton"
                                                    style="width: 210px" onClick="retryFaxPaste();"/></span>
                                                <p id="faxPasteUncertain" hidden role="alert"><fmt:message key="ViewScript.msgPasteUncertain"/></p>
                                                <textarea id="faxPasteRecoveryText" readonly rows="6" style="width: 100%"
                                                          aria-label="<fmt:message key="ViewScript.msgFaxRecoveryText"/>"></textarea>
                                            </td>
                                        </tr>

                                        <% } %>
                                        <tr>
                                            <td><span><input type=button
                                                             value="<fmt:message key="ViewScript.msgCreateNewRx"/>"
                                                             class="btn btn-outline-secondary"
                                                             style="width: 210px"
                                                             onClick="resetStash();"/></span>
                                            </td>
                                        </tr>
                                        <tr>
                                            <td><span><input type=button
                                                             value="<fmt:message key="ViewScript.msgBackToOscar"/>"
                                                             class="btn btn-outline-secondary" style="width: 210px"
                                                             onClick="javascript:clearPending('close');parent.window.close();"/></span>
                                            </td>
                                        </tr>
                                        <%
                                            if (reprintEntry == null) {%>

                                        <tr>
                                            <td colspan=2 style="font-weight: bold"><span><fmt:message key="ViewScript.msgAddNotesRx"/></span></td>
                                        </tr>
                                        <tr>
                                            <!--td width=10px></td-->
                                            <td>
                                                <textarea id="additionalNotes" style="width: 200px"
                                                          onchange="javascript:addNotes();"><carlos:encode value='<%= comment %>'/></textarea>
                                                <input type="button" id="saveAdditionalNotes" value="<fmt:message key="ViewScript.msgAdditionalRxNotes"/>"
                                                       class="btn btn-outline-secondary" onclick="javascript:addNotes();"/>
                                                <p id="additionalNotesSaveError" class="alert alert-danger" role="alert" hidden><fmt:message key="oscarRx.notesUnconfirmed"/> <button type="button" onclick="location.reload()"><fmt:message key="oscarRx.reloadCurrentForm"/></button></p>
                                            </td>
                                        </tr>

                                        <%}%>
                                        <% if (CarlosProperties.getInstance().isRxSignatureEnabled()) { %>
                                        <%-- Topaz signature pad check removed - HTML5 signature is now standard --%>
                                        <%-- The pad is hidden once the script carries a stored signature, EXCEPT when that
                                             signature is the prescriber's stamp applied automatically on write: the stamp is
                                             a default, and drawing a signature here replaces it (saveDigitalSignature). --%>
						<% boolean stampApplied = Boolean.TRUE.equals(request.getAttribute(PrescriptionSignatureStampService.RX_STAMP_SIGNATURE_APPLIED));
						   if (bean.getStashSize() == 0 || Objects.isNull(bean.getStashItem(0).getDigitalSignatureId()) || stampApplied) { %>
                                        <tr>
                                            <td colspan=2 style="font-weight: bold"><span><fmt:message key="ViewScript.msgSignature"/></span></td>
                                        </tr>
                                        <tr>
                                            <td>
									<input type="hidden" name="<%=DigitalSignatureUtils.SIGNATURE_REQUEST_ID_KEY%>"
										   value="<%=signatureRequestId%>"/>
									<iframe style="width:500px; height:132px;" id="signatureFrame"
											src="<%= request.getContextPath() %>/signature_pad/tabletSignature?inWindow=true&<%=DigitalSignatureUtils.SIGNATURE_REQUEST_ID_KEY%>=<%=signatureRequestId%>&saveToDB=true&demographicNo=<%=bean.getDemographicNo()%>&<%=ModuleType.class.getSimpleName()%>=<%=ModuleType.PRESCRIPTION%>"></iframe>
                                            </td>
                                        </tr>
						<% } %>
                                        <%}%>
                                        <tr>
                                            <td colspan=2 style="font-weight: bold"><span><fmt:message key="ViewScript.msgDrugInfo"/></span></td>
                                        </tr>
                                        <%
                                            for (int i = 0; i < bean.getStashSize(); i++) {
                                                RxPrescriptionData.Prescription rx
                                                        = bean.getStashItem(i);

                                                if (!rx.isCustom()) {
                                        %>
                                        <tr>
                                            <td><span><a
                                                    href="${pageContext.request.contextPath}/rx/drugInfo?GN=<carlos:encode value='<%= rx.getGenericName() %>' context="uriComponent"/><% if (rx.getRegionalIdentifier() != null && !rx.getRegionalIdentifier().isEmpty() && !"null".equals(rx.getRegionalIdentifier()) && !"0".equals(rx.getRegionalIdentifier())) { %>&amp;DIN=<carlos:encode value='<%= rx.getRegionalIdentifier() %>' context="uriComponent"/><% } %>" onclick="ShowDrugInfo('<carlos:encode value='<%= rx.getGenericName() %>' context="javaScriptAttribute"/>', '<carlos:encode value='<%= rx.getRegionalIdentifier() %>' context="javaScriptAttribute"/>'); return false;">
						<carlos:encode value="<%= rx.getGenericName() %>" context="html"/> (<carlos:encode value="<%= rx.getBrandName() %>" context="html"/>) </a></span></td>
                                        </tr>
                                        <%
                                                }
                                            }
                                        %>
                                    </table>
                                </td>
                            </tr>
                            <tr height="100%">
                                <td></td>
                            </tr>
                        </table>
                    </td>
                </tr>
                <tr>
                    <td height="0%" class="leftBottomGreyLine"></td>
                    <td height="0%" class="leftBottomGreyLine"></td>
                </tr>
                <tr>
                    <td width="100%" height="0%" colspan="2">&nbsp;</td>
                </tr>
            </table>

        </div>
    </body>
</html>
