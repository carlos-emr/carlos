<%@ page import="io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBean" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess" %>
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
<%--
    Opens the clinic pharmacy editor for the current patient context. type=Add starts a new entry.
    type=Edit loads the specified ID before accepting changes to the shared clinic record.

    @since 2026-12-26
--%>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="RxPharmacy.js.updateIncomplete" var="msg_pharmacyIncomplete"/>
<fmt:message key="phone.required.fax" var="msg_faxRequired"/>
<fmt:message key="SearchDrug.js.requestRefused" var="msg_pharmacyRefused"/>


<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>

<%@ taglib uri="carlos" prefix="carlos" %>
<%
    RxSessionBean bean = null;
    String roleName2$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName2$%>" objectName="_rx" rights="w" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_rx");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }

    String type = request.getParameter("type");
%>
<!DOCTYPE HTML>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <link rel="stylesheet" type="text/css" href="<%=request.getContextPath()%>/carlosrx/styles.css">
        <script type="text/javascript"
                src="<%= request.getContextPath() %>/library/jquery/jquery-3.7.1.min.js"></script>
                <script src="<%= request.getContextPath() %>/library/jquery/jquery-compat.js"></script>
        <script type="text/javascript"
                src="<%= request.getContextPath() %>/library/jquery/jquery-ui-1.14.2.min.js"></script>

    <script type="text/javascript" src="${pageContext.request.contextPath}/js/validateTextInputs.js"></script>

<script type="text/javascript">
            function reportPharmacyFailure(event, transport, settings) {
                if (!settings || !/\/carlosrx\/\w*[Pp]harmac/.test(settings.url)) return;
                if (typeof HideSpin === 'function') HideSpin(true);
                if (transport?.status === 400 && transport.responseJSON?.errors
                        && showPharmacyPhoneErrors(transport.responseJSON.errors)) return;
                // The server may have failed after it stored a part of the change.
                const adding = /\/addPharmacy(?:\?|$)/.test(settings.url);
                const saving = /\/savePharmacy(?:\?|$)/.test(settings.url);
                if (adding || (saving && transport?.status >= 500)) {
                    alert('${carlos:forJavaScript(msg_pharmacyIncomplete)}');
                } else {
                    alert('${carlos:forJavaScript(msg_pharmacyRefused)}');
                }
            }
            function showPharmacyPhoneErrors(errors) {
                let first;
                for (const name of ['pharmacyPhone1', 'pharmacyPhone2', 'pharmacyFax']) {
                    const message = typeof errors[name] === 'string' ? errors[name] : '';
                    if (!message) continue;
                    const input = document.getElementById(name);
                    const notice = document.getElementById(name + 'Error');
                    if (!notice.textContent) {
                        const priorInvalid = input.getAttribute('aria-invalid');
                        input.addEventListener('input', () => {
                            notice.textContent = '';
                            if (priorInvalid === null) input.removeAttribute('aria-invalid');
                            else input.setAttribute('aria-invalid', priorInvalid);
                        }, {once: true});
                    }
                    notice.textContent = message;
                    input.setAttribute('aria-invalid', 'true');
                    if (!first) first = input;
                }
                if (first) first.focus();
                return Boolean(first);
            }

            // jQuery rejects HTTP failures and malformed JSON before its success callback.
            // Keep the current form/list visible and explain the failed request.
            jQuery(document).ajaxError(reportPharmacyFailure);

<%
 if (request.getParameter("ID") != null && "Edit".equalsIgnoreCase(type)){ %>
    $(function() {
        const data = {pharmacyId: requestedPharmacy};
        $.post("<%=request.getContextPath()%>/carlosrx/pharmacyDetails",
                  data, function( data ) {
            if(data.name) {
              $('#pharmacyId').val(requestedPharmacy);
              $('#pharmacyName').val(data.name);
              $('#pharmacyAddress').val(data.address);
              $('#pharmacyCity').val(data.city);
              $('#pharmacyProvince').val(data.province);
              $('#pharmacyPostalCode').val(data.postalCode);
              $('#pharmacyPhone1').val(data.phone1);
              $('#pharmacyPhone2').val(data.phone2);
              $('#pharmacyFax').val(data.fax);
              $('#pharmacyEmail').val(data.email);
              $('#pharmacyServiceLocationId').val(data.serviceLocationIdentifier);
              $('#pharmacyNotes').val(data.notes);
              document.getElementById('savePharmacyButton').disabled = false;
            }
            else {
                alert("Unable to retrieve pharmacy information");
            }
        },"json");
    });
<% } %>
            const editingPharmacy = ${param.type eq 'Add' ? 'false' : 'true'};
            const requestedPharmacy = '${carlos:forJavaScript(param.ID)}';
            let pharmacySaving = false;
            function savePharmacy() {
                const form = document.getElementById('pharmacyForm');
                const submit = document.getElementById('savePharmacyButton');
                if (pharmacySaving || submit.disabled) return false;
                if (editingPharmacy && (!requestedPharmacy || form.elements.pharmacyId.value !== requestedPharmacy)) {
                    alert('${carlos:forJavaScript(msg_pharmacyRefused)}');
                    return false;
                }
                if (window.carlosPhoneInput && !window.carlosPhoneInput.check(form)) return false;
                sanitizeAllElements();
                if (!form.elements.pharmacyFax.value.trim()) {
                    alert('${carlos:forJavaScript(msg_faxRequired)}');
                    form.elements.pharmacyFax.focus();
                    return false;
                }
                if (editingPharmacy) {
                    const saveWarningStr = "WARNING - you are about to edit a pharmacy's entry in the clinic's database. Any changes will automatically apply to all patients who already have this pharmacy as a preferred pharmacy.\n\nOnly proceed if you are absolutely sure. Type \"yes\" in the box below to proceed.";
                    const userInput = prompt(saveWarningStr);
                    if (userInput == null || userInput.toLowerCase() !== "yes") {
                        alert("This pharmacy's entry has not been edited because you did not type \"yes\" in the previous box.");
                        return false;
                    }
                }

                if (!$("#pharmacyName").val().trim()) {
                    alert("Please fill in the name of a pharmacy");
                    return false;
                }

                const data = $("#pharmacyForm").serialize();
                pharmacySaving = true;
                submit.disabled = true;
                function allowRetry() {
                    pharmacySaving = false;
                    submit.disabled = false;
                }
                const path = editingPharmacy ? "/carlosrx/savePharmacy" : "/carlosrx/addPharmacy";
                $.post("<%= request.getContextPath() %>" + path,
                    data, function (result) {
                        if (result?.id) {
                            window.top.location.reload();
                        } else if (editingPharmacy || (result?.success === false && result.errors)) {
                            allowRetry();
                            alert('${carlos:forJavaScript(msg_pharmacyRefused)}');
                        } else {
                            alert('${carlos:forJavaScript(msg_pharmacyIncomplete)}');
                        }
                    }, "json").fail(function (transport) {
                        // An add may already have committed. Only a validation refusal is safe
                        // to resubmit without closing the form and checking the pharmacy list.
                        if (editingPharmacy || (transport?.status === 400 && transport.responseJSON?.errors)) {
                            allowRetry();
                        }
                    });
                return false;
            }
        </script>
        <title><fmt:message key="ManagePharmacy.title"/></title>
        <base href="<%= io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlAttribute(request.getContextPath() + "/") %>">

<%-- Rx state is per patient (#3875): expose this request's bean where the page's EL expects it. --%>
<%-- No bean for the request's patient (none named and none open, a patient whose Rx is not open,
     or a malformed/conflicting demographicNo): redirect and stop here, before any scriptlet below
     dereferences the bean (#3908). --%>
<% { RxSessionBean rxResolvedBean = RxRequestedPatientAccess.resolveAuthorised(request, "_rx", "r"); if (rxResolvedBean != null) { pageContext.setAttribute("RxSessionBean", rxResolvedBean); } else { response.sendRedirect("error.html"); return; } } %>
        <c:if test="${empty RxSessionBean}">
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
    %>
        </c:if>
    <link rel="stylesheet" href="<%= request.getContextPath() %>/carlosrx/forms.css">
</head>
    <body>
        <%@ include file="/WEB-INF/jspf/carlos-phone-input.jspf" %>

    <table role="presentation"
           style="height: 100%; border-collapse: collapse"
           id="AutoNumber1" class="rx-layout">
        <tr>
            <td colspan="2" style="width: 100%; height: 100%">
                <table role="presentation"
                       style="height: 100%; border-collapse: collapse" class="rx-layout">
                    <!----Start new rows here-->
                    <tr>
                        <td>
                            <div class="DivContentSectionHead" style="height:8px; text-indent: 10px">
                                <% if (request.getParameter("ID") == null) { %> <fmt:message key="ManagePharmacy.subTitle.add"/> <%} else {%> <fmt:message key="ManagePharmacy.subTitle.update"/> <%}%>
                            </div>
                        </td>
                    </tr>
                    <tr>
                        <td>
                            <form id="pharmacyForm">
                                <table role="presentation">
                                    <tr>
                                        <td>
                                            <input type="hidden" id="pharmacyId" name="pharmacyId"/>
                                            <input type="hidden" id="demographicNo" name="demographicNo"
                                                   value="<%=bean.getDemographicNo()%>"/>
                                            <label for="pharmacyName"><fmt:message key="ManagePharmacy.txtfld.label.pharmacyName"/></label> :
                                        </td>
                                        <td><input type="text" id="pharmacyName" name="pharmacyName"/></td>
                                    </tr>
                                    <tr>
                                        <td><label for="pharmacyAddress"><fmt:message key="ManagePharmacy.txtfld.label.address"/></label>
                                            :
                                        </td>
                                        <td><input type="text" id="pharmacyAddress" name="pharmacyAddress"/></td>
                                    </tr>
                                    <tr>
                                        <td><label for="pharmacyCity"><fmt:message key="ManagePharmacy.txtfld.label.city"/></label>
                                            :
                                        </td>
                                        <td><input type="text" id="pharmacyCity" name="pharmacyCity"/></td>
                                    </tr>
                                    <tr>
                                        <td><label for="pharmacyProvince"><fmt:message key="ManagePharmacy.txtfld.label.province"/></label>
                                            :
                                        </td>
                                        <td><input type="text" id="pharmacyProvince" name="pharmacyProvince"/></td>
                                    </tr>
                                    <tr>
                                        <td><label for="pharmacyPostalCode"><fmt:message key="ManagePharmacy.txtfld.label.postalCode"/></label></td>
                                        <td><input type="text" id="pharmacyPostalCode" name="pharmacyPostalCode"/></td>
                                    </tr>
                                    <tr>
                                        <td><label for="pharmacyPhone1"><fmt:message key="ManagePharmacy.txtfld.label.phone1"/></label>
                                            :
                                        </td>
                                        <td><input data-carlos-phone="phone" data-carlos-phone-notes="pharmacyNotes" type="text" id="pharmacyPhone1" name="pharmacyPhone1" aria-describedby="pharmacyPhone1Error"/>
                                            <span id="pharmacyPhone1Error" role="alert"></span></td>
                                    </tr>
                                    <tr>
                                        <td><label for="pharmacyPhone2"><fmt:message key="ManagePharmacy.txtfld.label.phone2"/></label>
                                            :
                                        </td>
                                        <td><input data-carlos-phone="phone" data-carlos-phone-notes="pharmacyNotes" type="text" id="pharmacyPhone2" name="pharmacyPhone2" aria-describedby="pharmacyPhone2Error"/>
                                            <span id="pharmacyPhone2Error" role="alert"></span></td>
                                    </tr>
                                    <tr>
                                        <td><label for="pharmacyFax"><fmt:message key="ManagePharmacy.txtfld.label.fax"/></label> :
                                        </td>
                                        <td><input data-carlos-phone="fax" data-carlos-phone-notes="pharmacyNotes" type="text" id="pharmacyFax" name="pharmacyFax" aria-describedby="pharmacyFaxError"/>
                                            <span id="pharmacyFaxError" role="alert"></span></td>
                                    </tr>
                                    <tr>
                                        <td><label for="pharmacyEmail"><fmt:message key="ManagePharmacy.txtfld.label.email"/></label>
                                            :
                                        </td>
                                        <td><input type="text" id="pharmacyEmail" name="pharmacyEmail"/></td>
                                    </tr>
                                    <tr>
                                        <td><label for="pharmacyServiceLocationId"><fmt:message key="ManagePharmacy.txtfld.label.serviceLocationIdentifier"/></label>
                                            :
                                        </td>
                                        <td><input type="text" id="pharmacyServiceLocationId"
                                                   name="pharmacyServiceLocationId"/></td>
                                    </tr>

                                    <tr>
                                        <td><label for="pharmacyNotes"><fmt:message key="ManagePharmacy.txtfld.label.notes"/></label></td>
                                        <td><textarea id="pharmacyNotes" name="pharmacyNotes" rows="4"></textarea></td>
                                    </tr>

                                    <tr>
                                        <td><input type="button" id="savePharmacyButton" onclick="savePharmacy();"
                                                   <% if (!"Add".equals(type)) { %>disabled<% } %>
                                                   value="<fmt:message key="ManagePharmacy.submitBtn.label.submit"/>"/>
                                        </td>
                                    </tr>
                                </table>
                            </form>
                        </td>
                    </tr>
                    <!----End new rows here-->
                    <tr style="height: 100%">
                        <td></td>
                    </tr>
                </table>
            </td>
        </tr>
    </table>

    </body>

</html>
