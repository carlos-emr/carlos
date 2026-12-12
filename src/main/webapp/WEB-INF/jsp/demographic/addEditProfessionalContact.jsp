<%--

    Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
    This software is published under the GPL GNU General Public License.
    This program is free software; you can redistribute it and/or
    modify it under the terms of the GNU General Public License
    as published by the Free Software Foundation; either version 2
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
    Add/edit form for a professional contact, shown in the search popup's window.
    Features: saves through Contact2Action saveProContact, then hands the saved
    contact back to the opener.
    Parameters: contactType is 2 for an external professional contact or 3 for a
    professional specialist; pcontact.id edits an existing contact. The hand-back
    goes to the opener's popUpData callback when it has one (Health Care Team panel,
    which links the contact to the patient). Otherwise (Contacts editor) it fills
    the opener's parentForm fields parentElementId and parentElementName, provided
    that row's type select still matches the saved contact; the Contacts editor
    links the patient when it is saved.
    @since 2026.08 (#4987)
--%>


<%@ include file="/taglibs.jsp" %>
<fmt:setBundle basename="oscarResources"/>




<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib uri="jakarta.tags.functions" prefix="fn" %>

<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
        <title><fmt:message key="demographic.profContactForm.title"/></title>
        <script type="text/javascript">

            //<!--
            function setfocus() {
                this.window.focus();
                captureParameters(this);
                forwardToParent();
                // document.forms[0].referral_no.focus();
                // document.forms[0].referral_no.select();
            }

            function captureParameters(id) {

                var keyword = '${carlos:forJavaScript(param.keyword)}';
                var keywordLastName = null;
                var keywordFirstName = null;
                var firstName = '${carlos:forJavaScript(pcontact.firstName)}';
                var lastName = '${carlos:forJavaScript(pcontact.lastName)}';

                if (keyword && keyword.includes(",")) {
                    keywordLastName = keyword.split(",")[0].trim();
                    keywordFirstName = keyword.split(",")[1].trim();
                } else if (keyword) {
                    keywordLastName = keyword;
                }

                if (!lastName) {
                    document.getElementById("pcontact.lastName").value = keywordLastName;
                }
                if (!firstName) {
                    document.getElementById("pcontact.firstName").value = keywordFirstName;
                }
            }

            function forwardToParent() {

                var contactId = '${carlos:forJavaScript(requestScope.contactId)}'; // server returns the id that was saved.
                var demographicContactId = '${carlos:forJavaScript(requestScope.demographicContactId)}';
                var contactRole = '${carlos:forJavaScript(requestScope.contactRole)}';
                var contactName = '${carlos:forJavaScript(requestScope.contactName)}';
                var contactType = '${carlos:forJavaScript(requestScope.contactType)}';

                if (contactId) {

                    var data = new Object();
                    data.contactId = contactId;
                    data.contactName = contactName;
                    data.contactRole = contactRole;
                    data.demographicContactId = demographicContactId;
                    data.method = "saveManage";
                    data.contactType = contactType;

                    try {
                        if (typeof opener.popUpData === 'function') {
                            // The Health Care Team panel takes the whole contact and links it to the patient.
                            if (opener.popUpData(JSON.stringify(data))) {
                                this.window.close()
                            }
                        } else if (fillParentFields(contactId, contactName, contactType)) {
                            // The Contacts editor only has an id and a name field on the row being filled: choose the
                            // saved contact there, the same as picking it from the search list (#4987).
                            this.window.close()
                        }
                    } catch (error) {
                        // do nothing
                    }

                }
            }

            /**
             * Puts the saved contact's id and name in the opener's row, as the search popup does for a picked result.
             * Returns false when the opener named no row to fill, or when the row's type was changed to something
             * other than the saved contact's type while this popup was open: the id would then be saved under the
             * wrong kind of contact.
             */
            function fillParentFields(contactId, contactName, contactType) {
                var parentForm = '${carlos:forJavaScript(param.parentForm)}';
                var parentElementId = '${carlos:forJavaScript(param.parentElementId)}';
                var parentElementName = '${carlos:forJavaScript(param.parentElementName)}';
                if (!parentForm || !parentElementId || !parentElementName) {
                    return false;
                }
                var elements = opener.document.forms[parentForm].elements;
                var rowType = elements[parentElementId.replace(/\.contactId$/, '.type')];
                if (rowType && rowType.value !== contactType) {
                    return false;
                }
                elements[parentElementId].value = contactId;
                elements[parentElementName].value = contactName;
                return true;
            }

            function onSearch() {
                //document.forms[0].submit.value="Search";
                var ret = checkreferral_no();
                return ret;
            }

            function onSave() {

                if ((!window.carlosPhoneInput || window.carlosPhoneInput.check(document.contactForm)) && checkAllFields()) {
                    document.contactForm.submit();
                }

                //document.forms[0].submit.value="Save";
                /*
                var ret = true;
                if(ret==true) {
                    ret = checkAllFields();
                }
                if(ret==true) {
                    ret = confirm("Are you sure you want to save?");
                }
                */
                // return true;
            }

            function checkAllFields() {

                var verified = true;
                var fields = document.forms[0].elements;
                var fieldname;
                var fieldvalue;
                var fieldobject;

                for (var i = 0; i < fields.length; i++) {

                    fieldobject = fields[i];
                    fieldname = fieldobject.id;
                    fieldvalue = fieldobject.value.trim();

                    if (fieldname == "pcontact.lastName" && fieldvalue.length == 0) {
                        verified = false;
                        paintErrorField(fieldobject);
                    }

                    if (fieldname == "pcontact.firstName" && fieldvalue.length == 0) {
                        verified = false;
                        paintErrorField(fieldobject);
                    }

                    if (fieldname == "pcontact.workPhone" && fieldvalue.length == 0) {
                        verified = false;
                        paintErrorField(fieldobject);
                    }

                }

                return verified;
            }

            function paintErrorField(fieldobject) {
                fieldobject.style.border = "medium solid red";
            }

            function isNumber(s) {
                var i;
                for (i = 0; i < s.length; i++) {
                    // Check that current character is number.
                    var c = s.charAt(i);
                    if (c == ".") continue;
                    if (((c < "0") || (c > "9"))) return false;
                }
                // All characters are numbers.
                return true;
            }

            //-->

        </script>
    </head>
    <body bgcolor="ivory" onLoad="setfocus()" topmargin="0" leftmargin="0" rightmargin="0">
        <%@ include file="/WEB-INF/jspf/carlos-phone-input.jspf" %>
    <table BORDER="0" CELLPADDING="0" CELLSPACING="0" WIDTH="100%">
        <tr>
            <td align="left">&nbsp;</td>
        </tr>
    </table>

        <table BORDER="1" CELLPADDING="0" CELLSPACING="0" WIDTH="100%">
            <tr BGCOLOR="#CCFFFF">
                <th style="text-align:center;">
                    <c:choose>
                        <c:when test="${ pcontact.id gt 0 }"><fmt:message key="demographic.profContactForm.edit"/></c:when>
                        <c:otherwise><fmt:message key="demographic.profContactForm.add"/></c:otherwise>
                    </c:choose>
                    <fmt:message key="demographic.profContactForm.titleSuffix"/>
            </th>
        </tr>
    </table>

    <form action="<%= request.getContextPath() %>/demographic/Contact" method="post" id="addEditProfessionalForm" name="contactForm">
        <c:if test="${requestScope.contactUnavailable}">
            <div class="alert alert-danger" role="alert"><fmt:message key="contact.directory.unavailable"/></div>
        </c:if>

        <c:if test="${specialistContactConflict}">
            <div class="alert alert-danger" role="alert"><fmt:message key="contact.specialist.editRefused"/></div>
        </c:if>
        <input type="hidden" name="specialistEditVersion" value="${carlos:forHtmlAttribute(requestScope.specialistEditVersion)}"/>
        <c:if test="${ pcontact.id gt 0 }">
            <input type="hidden" name="pcontact.id" value="${ pcontact.id }"/>
        </c:if>

        <input type="hidden" name="method" value="saveProContact"/>
        <input type="hidden" name="demographicContactId" value="${ demographicContactId }"/>
        <input type="hidden" name="keywordFirstName" id="keywordFirstName" value=""/>
        <input type="hidden" name="keywordLastName" id="keywordLastName" value=""/>
        <c:set var="phoneContactType" value="${not empty requestScope.contactType ? requestScope.contactType : param.contactType}"/>
        <input type="hidden" name="contactType" id="contactType" value="${carlos:forHtmlAttribute(phoneContactType)}"/>
        <input type="hidden" name="parentForm" value="${carlos:forHtmlAttribute(param.parentForm)}"/>
        <input type="hidden" name="parentElementId" value="${carlos:forHtmlAttribute(param.parentElementId)}"/>
        <input type="hidden" name="parentElementName" value="${carlos:forHtmlAttribute(param.parentElementName)}"/>

        <table width="100%" border="0" cellspacing="2" cellpadding="2">
            <tr>
                <td>&nbsp;</td>
            </tr>
            <tr>
                <td align="right"><b><fmt:message key="demographic.contactForm.lastName"/></b></td>
                <td>
                    <input type="text" name="pcontact.lastName" id="pcontact.lastName"
                           value="${carlos:forHtmlAttribute(pcontact.lastName)}" size="30">
                </td>
            </tr>
            <tr>
                <td align="right"><b><fmt:message key="demographic.contactForm.firstName"/></b></td>
                <td>
                    <input type="text" name="pcontact.firstName" id="pcontact.firstName"
                           value="${carlos:forHtmlAttribute(pcontact.firstName)}" size="30">
                </td>
            </tr>
            <tr>
                <td align="right"><b><label for="pcontact.address"><fmt:message key="demographic.contactForm.address"/></label></b></td>
                <td>
                    <textarea name="pcontact.address" id="pcontact.address" cols="50" rows="2">${carlos:forHtmlContent(pcontact.address)}</textarea>
                </td>
            </tr>
            <tr>
                <td align="right"><b><fmt:message key="demographic.contactForm.address2"/></b></td>
                <td>
                    <input type="text" name="pcontact.address2" id="pcontact.address2"
                           value="${carlos:forHtmlAttribute(pcontact.address2)}" size="50">
                </td>
            </tr>
            <tr>
                <td align="right"><b><fmt:message key="demographic.contactForm.city"/></b></td>
                <td>
                    <input type="text" name="pcontact.city" id="pcontact.city" value="${carlos:forHtmlAttribute(pcontact.city)}"
                           size="30">
                </td>
            </tr>
            <tr bgcolor="#EEEEFF">
                <td align="right"><b><fmt:message key="demographic.contactForm.province"/></b></td>
                <td>

                    <c:set var="select" value="${ region }" scope="page"/>
                    <c:if test="${ not empty pcontact.province }">
                        <c:set var="select" value="${ pcontact.province }"/>
                    </c:if>

                    <c:if test="${pcontact.id gt 0}"><c:set var="select" value="${pcontact.province}" scope="page"/></c:if>
                    <select name="pcontact.province" id="pcontact.province">
                        <c:set var="selectedProvinceToken" value="|${pageScope.select}|"/>
                        <c:if test="${empty pageScope.select or fn:contains(pageScope.select, '|') or not fn:contains('|AB|BC|MB|NB|NL|NT|NS|NU|ON|PE|QC|SK|YT|US|', selectedProvinceToken)}">
                            <option value="${carlos:forHtmlAttribute(pageScope.select)}" selected="selected">${carlos:forHtmlContent(pageScope.select)}</option>
                        </c:if>
                        <option value="AB" ${ pageScope.select eq 'AB' ? 'selected' : '' }><fmt:message key="admin.sitesAdminDetail.province.AB"/></option>
                        <option value="BC" ${ pageScope.select eq 'BC' ? 'selected' : '' }><fmt:message key="admin.sitesAdminDetail.province.BC"/></option>
                        <option value="MB" ${ pageScope.select eq 'MB' ? 'selected' : '' }><fmt:message key="admin.sitesAdminDetail.province.MB"/></option>
                        <option value="NB" ${ pageScope.select eq 'NB' ? 'selected' : '' }><fmt:message key="admin.sitesAdminDetail.province.NB"/></option>
                        <option value="NL" ${ pageScope.select eq 'NL' ? 'selected' : '' }><fmt:message key="admin.sitesAdminDetail.province.NL"/></option>
                        <option value="NT" ${ pageScope.select eq 'NT' ? 'selected' : '' }><fmt:message key="admin.sitesAdminDetail.province.NT"/></option>
                        <option value="NS" ${ pageScope.select eq 'NS' ? 'selected' : '' }><fmt:message key="admin.sitesAdminDetail.province.NS"/></option>
                        <option value="NU" ${ pageScope.select eq 'NU' ? 'selected' : '' }><fmt:message key="admin.sitesAdminDetail.province.NU"/></option>
                        <option value="ON" ${ pageScope.select eq 'ON' ? 'selected' : '' }><fmt:message key="admin.sitesAdminDetail.province.ON"/></option>
                        <option value="PE" ${ pageScope.select eq 'PE' ? 'selected' : '' }><fmt:message key="admin.sitesAdminDetail.province.PE"/></option>
                        <option value="QC" ${ pageScope.select eq 'QC' ? 'selected' : '' }><fmt:message key="admin.sitesAdminDetail.province.QC"/></option>
                        <option value="SK" ${ pageScope.select eq 'SK' ? 'selected' : '' }><fmt:message key="admin.sitesAdminDetail.province.SK"/></option>
                        <option value="YT" ${ pageScope.select eq 'YT' ? 'selected' : '' }><fmt:message key="admin.sitesAdminDetail.province.YT"/></option>
                        <option value="US" ${ pageScope.select eq 'US' ? 'selected' : '' }><fmt:message key="demographic.contactForm.usResident"/></option>
                    </select>

                    <label for="pcontact.country"><fmt:message key="demographic.contactForm.country"/> </label>
                    <input type="text" name="pcontact.country" id="pcontact.country"
                           value="${carlos:forHtmlAttribute(pcontact.country)}" size="2" maxlength="2">
                </td>
            </tr>
            <tr>
                <td align="right"><b><fmt:message key="demographic.contactForm.postal"/></b></td>
                <td>
                    <input type="text" name="pcontact.postal" id="pcontact.postal"
                           value="${carlos:forHtmlAttribute(pcontact.postal)}" size="30">
                </td>
            </tr>
            <tr>
                <td align="right"><b><label for="pcontact.residencePhone"><fmt:message key="demographic.contactForm.resPhone"/></label></b></td>
                <td>
                    <input data-carlos-phone="phone" data-carlos-phone-notes="contactNotes" type="text" name="pcontact.residencePhone" id="pcontact.residencePhone"
                           value="${carlos:forHtmlAttribute(pcontact.residencePhone)}" size="30">
                </td>
            </tr>
            <tr>
                <td align="right"><b><label for="pcontact.cellPhone"><fmt:message key="demographic.contactForm.cellPhone"/></label></b></td>
                <td>
                    <input data-carlos-phone="phone" data-carlos-phone-notes="contactNotes" type="text" name="pcontact.cellPhone" id="pcontact.cellPhone"
                           value="${carlos:forHtmlAttribute(pcontact.cellPhone)}" size="30">
                </td>
            </tr>
            <tr>
                <td align="right"><b><label for="pcontact.workPhone"><fmt:message key="demographic.contactForm.workPhone"/></label></b></td>
                <td>
                    <input data-carlos-phone="phone" data-carlos-phone-ext="pcontact.workPhoneExtension" data-carlos-phone-notes="contactNotes" type="text" name="pcontact.workPhone" id="pcontact.workPhone"
                           value="${carlos:forHtmlAttribute(pcontact.workPhone)}" size="15"/>
                    <label for="pcontact.workPhoneExtension"><fmt:message key="demographic.contactForm.ext"/></label> <input data-carlos-phone="ext" data-carlos-phone-notes="contactNotes" type="text" name="pcontact.workPhoneExtension" id="pcontact.workPhoneExtension"
                                data-carlos-phone-joined-base="${phoneContactType eq 3 ? 'pcontact.workPhone' : ''}"
                                value="${carlos:forHtmlAttribute(pcontact.workPhoneExtension)}" size="10"/>
                </td>
            </tr>
            <tr>
                <td align="right"><b><label for="pcontact.fax"><fmt:message key="demographic.contactForm.fax"/></label></b></td>
                <td>
                    <input data-carlos-phone="fax" data-carlos-phone-notes="contactNotes" type="text" name="pcontact.fax" id="pcontact.fax" value="${carlos:forHtmlAttribute(pcontact.fax)}"
                           size="30">
                </td>
            </tr>
            <tr>
                <td align="right"><b><fmt:message key="demographic.contactForm.email"/></b></td>
                <td>
                    <input type="text" name="pcontact.email" id="pcontact.email"
                           value="${carlos:forHtmlAttribute(pcontact.email)}" size="30">
                </td>
            </tr>
            <tr>
                <td align="right"><b><fmt:message key="demographic.contactForm.specialty"/></b></td>
                <td>
                    <oscar:oscarPropertiesCheck property="DEMOGRAPHIC_PATIENT_HEALTH_CARE_TEAM" value="true">
                        <%-- Determine which specialty value to use for selection: contactRole (from DemographicContact) or pcontact.specialty --%>
                        <c:set var="selectedSpecialty" value="${ not empty requestScope.contactRole ? requestScope.contactRole : pcontact.specialty }"/>
                        <select id="pcontact.specialty" name="pcontact.specialty">
                            <c:forEach items="${ specialties }" var="specialtyType">
                                <option value="${ specialtyType.id }" ${ specialtyType.id == selectedSpecialty ? 'selected' : '' } >
                                    ${carlos:forHtml(specialtyType.specialty)}
                                </option>
                            </c:forEach>
                        </select>
                    </oscar:oscarPropertiesCheck>
                    <oscar:oscarPropertiesCheck property="DEMOGRAPHIC_PATIENT_HEALTH_CARE_TEAM" value="false">
                        <input type="text" name="pcontact.specialty" value="${carlos:forHtmlAttribute(pcontact.specialty)}"
                               size="30">
                    </oscar:oscarPropertiesCheck>
                </td>
            </tr>
            <tr>
                <td style="text-align: right;"><b><label for="pcontactCpso"><fmt:message key="demographic.contactForm.cpso"/></label></b></td>
                <td>
                    <input type="text" name="pcontact.cpso" id="pcontactCpso" value="${carlos:forHtmlAttribute(pcontact.cpso)}" size="30"
                           aria-describedby="pcontactCpsoHint">
                    <%-- Issue #6202: the number is optional for a consultation request; say what it is used for. --%>
                    <div id="pcontactCpsoHint" style="font-size: smaller;"><fmt:message key="demographic.contactForm.cpsoHint"/></div>
                </td>
            </tr>
            <tr>
                <td align="right"><b><fmt:message key="demographic.contactForm.systemId"/></b></td>
                <td>
                    <input type="text" readonly="readonly"
                           name="pcontact.systemId" value="${carlos:forHtmlAttribute(pcontact.systemId)}" size="30">
                </td>
            </tr>
            <tr>
                <td align="right"><b><fmt:message key="demographic.contactForm.note"/></b></td>
                <td>
                    <input type="text" name="pcontact.note" value="${carlos:forHtmlAttribute(pcontact.note)}" size="30">
                </td>
            </tr>
            <tr>
                <td>&nbsp;</td>
                <td>&nbsp;</td>
            </tr>
            <tr>
                <td align="center" bgcolor="#CCCCFF" colspan="2">
                    <%-- Check before blur adds a message that can move this button out from under the pointer. --%>
                    <input type="button" name="submitbtn" value="<fmt:message key="admin.resourcebaseurl.btnSave"/>"
                           onpointerdown="return event.button !== 0 || !window.carlosPhoneInput || window.carlosPhoneInput.check(this.form)"
                           onclick="javascript: onSave();">
                    <input type="button" name="cancelbtn" value="<fmt:message key="admin.resourcebaseurl.btnExit"/>"
                           onClick="window.close()">
                </td>
            </tr>
        </table>
    </form>
    </body>
</html>
