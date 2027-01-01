<%@ page import="io.github.carlos_emr.carlos.carlosrx.CarlosRxAllergyStatus" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBean" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBeanResolver" %><%@ page import="io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.data.RxPatientData" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.data.AllergyAtcClass" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.Allergy" %>
<%@ page import="jakarta.servlet.http.HttpServletResponse" %>
<%@ page import="java.util.Objects" %>
<%@ page import="java.util.UUID" %><%--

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
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>

<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="https://owasp.org/www-project-csrfguard/Owasp.CsrfGuard.tld" prefix="csrf" %>
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>

<%@ taglib uri="carlos" prefix="carlos" %>
<%
    String roleName2$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName2$%>" objectName="_allergy" rights="r" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_allergy");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>
<!DOCTYPE HTML>
<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
        <%-- Standalone page only: when this form is injected into the allergy page, that page loads
             the same script, since nothing from this head survives the injection (#3355, #3488). --%>
        <script type="text/javascript" src="<%= request.getContextPath() %>/share/javascript/rx-allergy-dialog.js"></script>
        <%@ include file="allergyDialog.jspf" %>
        <title><fmt:message key="AddReaction.title"/></title>
        <base href="<%= io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlAttribute(request.getContextPath() + "/") %>">

<%-- Rx state is per patient (#3875): expose this request's bean where the page's EL expects it. --%>
<%-- No bean for the request's patient (none named and none open, a patient whose Rx is not open,
     or a malformed/conflicting demographicNo): redirect and stop here, before any scriptlet below
     dereferences the bean (#3908). --%>
<% { RxSessionBean rxResolvedBean = RxRequestedPatientAccess.resolveAuthorised(request, "_allergy", "r"); if (rxResolvedBean != null) { pageContext.setAttribute("RxSessionBean", rxResolvedBean); } else { response.sendRedirect("error.html"); return; } } %>
        <c:if test="${empty RxSessionBean}">
            <% response.sendRedirect("error.html"); %>
        </c:if>
        <c:if test="${not empty RxSessionBean}">
            <c:set var="bean" value="${RxSessionBean}" scope="page"/>
            <c:if test="${bean.valid == false}">
                <% response.sendRedirect("error.html"); %>
            </c:if>
        </c:if>

        <%
            RxSessionBean bean = (RxSessionBean) pageContext.findAttribute("bean");
            RxPatientData.Patient patient = RxSessionBeanResolver.resolvePatient(request);
            if (patient == null) {
                response.sendError(HttpServletResponse.SC_FORBIDDEN);
                return;
            }
            String name = (String) request.getAttribute("name");
            int type = (Integer) request.getAttribute("type");
            String drugrefId = (String) request.getAttribute("drugrefId");
            Integer allergyToArchive = (Integer) request.getAttribute("allergyToArchive");
            // The ATC class an ATC class allergen is filed under (#4576): from the class shortcut
            // that opened this form, or, for an amendment, from the allergy being corrected.
            String atc = (String) request.getAttribute("atc");

            String reaction = "";
            String startDate = "";
            String ageOfOnset = "";
            String lifeStage = "";
            String severity = "";
            String onsetOfReaction = "";
            Boolean nonDrug = null;

            boolean isNKDA = type == 0 && CarlosRxAllergyStatus.isNkdaLabel(name);
            boolean editing = allergyToArchive != null;
            if (editing) {
                Allergy a = (Allergy) request.getAttribute("original");
                if (a != null) {
                    isNKDA = CarlosRxAllergyStatus.isNkda(a);
                    reaction = a.getReaction() != null ? a.getReaction() : "";
                    startDate = a.getStartDateFormatted() != null ? a.getStartDateFormatted() : "";
                    ageOfOnset = a.getAgeOfOnset() != null ? a.getAgeOfOnset() : "";
                    lifeStage = a.getLifeStage() != null ? a.getLifeStage() : "";
                    severity = a.getSeverityOfReaction() != null ? a.getSeverityOfReaction() : "";
                    onsetOfReaction = a.getOnsetOfReaction() != null ? a.getOnsetOfReaction() : "";
                    nonDrug = a.isNonDrug();
                    if (atc == null) atc = AllergyAtcClass.classCodeOf(a);
                }
            }

        %>

        <link rel="stylesheet" type="text/css" href="<%= request.getContextPath() %>/rx/styles.css">

    </head>
    <body topmargin="0" leftmargin="0" vlink="#0000FF">

    <table border="0" cellpadding="0" cellspacing="0"
           style="border-collapse: collapse" bordercolor="#111111" width="100%"
           id="AutoNumber1" height="100%">
        <jsp:include page="/rx/TopLinksFragment"/><!-- Row One included here-->
        <tr>
            <%@ include file="SideLinksNoEditFavorites2.jsp"%><!-- <td></td>Side Bar File --->
            <fmt:message key="carlosrx.nkdaConflict" var="nkdaConflict"/>
            <fmt:message key="carlosrx.replaceNkda" var="replaceNkda"/>
            <td width="100%" style="border-left: 2px solid #A9A9A9;" height="100%"
                valign="top">
                <table cellpadding="0" cellspacing="2"
                       style="border-collapse: collapse" bordercolor="#111111" width="100%"
                       height="100%">
                    <tr>
                        <td width="0%" valign="top">
                            <div class="DivCCBreadCrumbs"><a href="<%= request.getContextPath() %>/rx/searchDrug?demographicNo=${bean.demographicNo}"> <fmt:message key="SearchDrug.title"/></a>&nbsp;&gt;&nbsp; <a
                                    href="<%= request.getContextPath() %>/rx/showAllergy?demographicNo=<carlos:encode value='<%= String.valueOf(bean.getDemographicNo()) %>' context="uriComponent"/>"> <fmt:message key="EditAllergies.title"/></a>&nbsp;&gt;&nbsp; <b><fmt:message key="AddReaction.title"/></b></div>
                        </td>
                    </tr>
                    <!----Start new rows here-->

                    <tr>
                        <td>
                            <div class="DivContentSectionHead"><carlos:encode value='<%= name %>' context="html"/>
                            </div>
                        </td>
                    </tr>
                    <tr>
                        <td id="addAllergyDialogue">
                            <%
                                if (!rxSidebarComplete) {
                                    // Never build an amendment form with only a subset of the active records.
                                    %><p role="alert"><fmt:message key="WriteScript.allergyCheck.failed"/></p><%
                                } else {
                                // The merged list governs NKDA. Only this chart's own rows can be amended here.
                                int ownerNo = patient.getDemographicNo();
                                Allergy[] reviewEntries = allergies;
                                CarlosRxAllergyStatus allergyStatus = CarlosRxAllergyStatus.from(reviewEntries);
                                CarlosRxAllergyStatus localStatus = CarlosRxAllergyStatus.from(java.util.Arrays.stream(allergies)
                                        .filter(entry -> entry.getDemographicNo() == ownerNo).toArray(Allergy[]::new));
                            %>
                            <form action="<%=request.getContextPath()%>/rx/addAllergy" method="post"
                                                               name="RxAddAllergyForm" id="RxAddAllergyForm" focus="reactionDescription"
                                                               onsubmit="return doSubmit(this)"
                                                               data-edit-id="<carlos:encode value='<%= Objects.toString(allergyToArchive, null) %>' context="htmlAttribute"/>"
                                                               data-nkda-id="<carlos:encode value='<%= String.valueOf(localStatus.nkdaId()) %>' context="htmlAttribute"/>"
                                                               data-nkda-count="<carlos:encode value='<%= String.valueOf(localStatus.nkdaCount()) %>' context="htmlAttribute"/>"
                                                               data-nkda-conflict="<carlos:encode value='<%= String.valueOf(isNKDA && !allergyStatus.canRecordNkda(allergyToArchive)) %>' context="htmlAttribute"/>"
                                                               data-nkda-conflict-message="${carlos:forHtmlAttribute(nkdaConflict)}"
                                                               data-replace-nkda-message="${carlos:forHtmlAttribute(replaceNkda)}">
                            <% for (Allergy linked : reviewEntries) {
                                if (linked.getDemographicNo() != ownerNo && CarlosRxAllergyStatus.isNkda(linked)) { %>
                                <p class="caution"><fmt:message key="carlosrx.linkedNkda"/>
                                    <a target="_blank" rel="noopener" href="${pageContext.request.contextPath}/rx/showAllergy?demographicNo=<carlos:encode value='<%= String.valueOf(linked.getDemographicNo()) %>' context="uriComponent"/>&amp;view=All"><fmt:message key="carlosrx.reviewOwner"/></a>
                                </p>
                            <% } } %>
                            <input type="hidden" name="<csrf:tokenname/>" value="<csrf:tokenvalue/>"/>
                            <%-- One token per rendered dialogue, resent unchanged on every retry by
                                 rx-allergy-dialog.js (it posts the whole form). The server saves at most
                                 one allergy per token, so retrying after a failed or unconfirmed save
                                 cannot duplicate the record (#3488). --%>
                            <input type="hidden" name="saveToken" id="saveToken"
                                   value="<carlos:encode value='<%= UUID.randomUUID().toString() %>' context="htmlAttribute"/>"/>
                            <input type="hidden" name="formDemographicNo"
                                   value="<carlos:encode value='<%= String.valueOf(patient.getDemographicNo()) %>' context="htmlAttribute"/>"/>
                            <%-- The write target: RxAllergyController resolves the bean from this and
                                 requires formDemographicNo to name the same patient (#3875). --%>
                            <input type="hidden" name="demographicNo"
                                   value="<carlos:encode value='<%= String.valueOf(patient.getDemographicNo()) %>' context="htmlAttribute"/>"/>

                            <script type="text/javascript">
                                function checkStartDate() {
                                    var field = document.forms.RxAddAllergyForm.startDate;
                                    if (field.value.trim() != "") {
                                        if (!CarlosAllergyDialog.isStartDate(field.value.trim())) {
                                            alert("Invalid Start Date");
                                            setTimeout(function () {
                                                field.focus();
                                            }, 100);
                                        }
                                    }
                                }

                                function checkAgeOfOnset() {
                                    var field = document.forms.RxAddAllergyForm.ageOfOnset;
                                    // The server keeps an imported text that is left as it was.
                                    if (field.value.trim() !== "" && field.value !== field.defaultValue) {
                                        var t = /^\d{1,3}$/;
                                        if (!t.test(field.value.trim())) {
                                            alert("Invalid Age of Onset (3-digit integer only)");
                                            setTimeout(function () {
                                                field.focus();
                                            }, 100);
                                        }
                                    }
                                }

                            </script>
                            <%@ include file="/WEB-INF/jsp/common/rxAllergySubmit.jspf" %>

                            <table>
                                <tr id="addReactionSubheading">
                                    <td>
                                        <% if (editing) { %>Modify Allergy:<% } else { %>Adding Allergy:<% } %> <carlos:encode value='<%= name %>' context="html"/><% if (atc != null) { %> (ATC class <carlos:encode value='<%= atc %>' context="html"/>)<% } %>
                                    </td>
                                </tr>
                                <tr valign="center">
                                    <td>
                                        <label for="reactionDescription" class="label">Reaction: </label>
                                        <textarea name="reactionDescription" id="reactionDescription" placeholder="Leave blank if the reaction is unknown" cols="40" rows="3"><carlos:encode value='<%= reaction %>' context="html"/></textarea>
                                        <input type="hidden" name="ID" value="<carlos:encode value='<%= drugrefId %>' context="htmlAttribute"/>"/>
                                        <input type="hidden" name="name" id="name" value="<carlos:encode value='<%= name %>' context="htmlAttribute"/>"/>
                                        <input type="hidden" name="allergyToArchive" id="allergyToArchive" value="<carlos:encode value='<%= Objects.toString(allergyToArchive, null) %>' context="htmlAttribute"/>"/>
                                        <input type="hidden" name="atc" id="atc" value="<carlos:encode value='<%= atc %>' context="htmlAttribute"/>"/>
                                    </td>
                                </tr>

                                <input type="hidden" name="type" id="type" value="<carlos:encode value='<%= String.valueOf(type) %>' context="htmlAttribute"/>"/>

                                <tr valign="center">
                                    <td>
                                        <link rel="stylesheet" type="text/css" media="all"
                                              href="<%= request.getContextPath() %>/share/calendar/calendar.css"
                                              title="win2k-cold-1"/>
                                        <script type="text/javascript"
                                                src="<%= request.getContextPath() %>/share/calendar/calendar.js"></script>
                                        <script type="text/javascript"
                                                src="<%= request.getContextPath() %>/share/calendar/lang/<fmt:message key="global.javascript.calendar"/>"></script>
                                        <script type="text/javascript"
                                                src="<%= request.getContextPath() %>/share/calendar/calendar-setup.js"></script>
                                        <script type="text/javascript">
                                            Calendar.setup({
                                                inputField: "startDate",
                                                ifFormat: "%Y-%m-%d",
                                                showsTime: false,
                                                button: "startDateCal",
                                                singleClick: true,
                                                step: 1,
                                                partialDates: true // a year, or a year and month, as the hint beside the box says
                                            });
                                        </script>

                                        <span class="label">Start Date:</span>
                                        <input type="text" name="startDate" id="startDate" size="10" maxlength="10"
                                               value="<carlos:encode value='<%= startDate %>' context="htmlAttribute"/>" onblur="checkStartDate();"/>
                                        <img src="<%= request.getContextPath() %>/images/cal.gif" id="startDateCal">(yyyy-mm-dd OR yyyy-mm OR yyyy)
                                    </td>
                                </tr>

                                <tr valign="center">
                                    <td><span class="label">Age Of Onset:</span> <input type="text"
                                            name="ageOfOnset" size="4" maxlength="4" value="<carlos:encode value='<%= ageOfOnset %>' context="htmlAttribute"/>"
                                            onblur="checkAgeOfOnset();"/></td>

                                </tr>


                                <tr valign="center">
                                    <td><span class="label"><fmt:message key="encounter.lifestage.title"/>:</span>
                                        <select name="lifeStage">
                                            <option value="" <%="".equals(lifeStage) ? "selected" : ""%>><fmt:message key="encounter.lifestage.opt.notset"/></option>
                                            <option value="N" <%="N".equals(lifeStage) ? "selected" : ""%>><fmt:message key="encounter.lifestage.opt.newborn"/></option>
                                            <option value="I" <%="I".equals(lifeStage) ? "selected" : ""%>><fmt:message key="encounter.lifestage.opt.infant"/></option>
                                            <option value="C" <%="C".equals(lifeStage) ? "selected" : ""%>><fmt:message key="encounter.lifestage.opt.child"/></option>
                                            <option value="T" <%="T".equals(lifeStage) ? "selected" : ""%>><fmt:message key="encounter.lifestage.opt.adolescent"/></option>
                                            <option value="A" <%="A".equals(lifeStage) ? "selected" : ""%>><fmt:message key="encounter.lifestage.opt.adult"/></option>
                                        </select>
                                    </td>
                                </tr>

                                <% if (isNKDA) { %>
                                <input type="hidden" name="severityOfReaction" id="severityOfReaction" value="4"/>
                                <input type="hidden" name="onSetOfReaction" id="onSetOfReaction" value="4"/>
                                <% } else { %>
                                <tr valign="center">
                                    <td><span class="label">Severity Of Reaction:</span> <select
                                            name="severityOfReaction">
                                        <option value="4" <%="4".equals(severity) || "".equals(severity) ? "selected" : ""%>>Unknown</option>
                                        <option value="1" <%="1".equals(severity) ? "selected" : ""%>>Mild</option>
                                        <option value="2" <%="2".equals(severity) ? "selected" : ""%>>Moderate</option>
                                        <option value="3" <%="3".equals(severity) ? "selected" : ""%>>Severe</option>
                                        <option value="5" <%="5".equals(severity) ? "selected" : ""%>>No Reaction</option>
                                    </select></td>
                                </tr>

                                <tr valign="center">
                                    <td><span class="label">Onset Of Reaction:</span> <select
                                            name="onSetOfReaction">
                                        <option value="4" <%="4".equals(onsetOfReaction) || "".equals(onsetOfReaction) ? "selected" : ""%>>Unknown</option>
                                        <option value="1" <%="1".equals(onsetOfReaction) ? "selected" : ""%>>Immediate</option>
                                        <option value="2" <%="2".equals(onsetOfReaction) ? "selected" : ""%>>Gradual</option>
                                        <option value="3" <%="3".equals(onsetOfReaction) ? "selected" : ""%>>Slow</option>
                                    </select></td>
                                </tr>

                                <%-- Modify encodes a missing DrugRef id as an empty value. ATC shortcuts also
                                     have an empty id and remain drug allergens. --%>
                                <% if (atc == null && (drugrefId == null || drugrefId.isBlank()
                                        || "0".equals(drugrefId) || "null".equals(drugrefId))) { %>
                                <tr valign="center">
                                    <td><span class="label">Non Drug Indicator:</span>
                                        <select name="nonDrug" id="nonDrug">
                                            <% if (editing && nonDrug == null && (type == 0 || type == 8)) { %>
                                            <option value="unchanged">Keep unknown</option>
                                            <% } else { %>
                                            <option value="">Select Below</option>
                                            <% } %>
                                            <option value="on" <%=nonDrug != null && nonDrug.booleanValue() == true ? " selected=\"selected\" " : ""%>>
                                                Allergy to non-drug substance
                                            </option>
                                            <option value="off" <%=nonDrug != null && nonDrug.booleanValue() == false ? " selected=\"selected\" " : ""%>>
                                                Adverse reaction to drug
                                            </option>

                                        </select>
                                    </td>
                                </tr>
                                <% } else if (Boolean.TRUE.equals(nonDrug)) { %>
                                <%-- Preserve a coded non-drug classification for the shared NKDA check. --%>
                                <input type="hidden" name="nonDrug" value="on"/>
                                <% } %>
                                <% } %>

                                <tr>
                                    <td>
                                        <%-- A save the server does not confirm is reported here and the
                                             entered values stay in this form for a retry (#3488). --%>
                                        <div class="allergySaveStatus" role="alert" aria-live="assertive" style="display:none"></div>
                                    </td>
                                </tr>

                                <tr>
                                    <td>
                                        <input type="submit" name="submit" value="<carlos:encode value='<%= editing ? "Save Changes" : "Add Allergy" %>' context="htmlAttribute"/>" class="ControlPushButton"/>
                                        <input type=button class="ControlPushButton" id="cancelAddReactionButton"
                                               onclick="window.location='<%= request.getContextPath() %>/rx/showAllergy?demographicNo=<%=bean.getDemographicNo() %>'"
                                               value="Cancel"/>
                                    </td>
                                </tr>
                            </table>

                            </form>
                            <% } %>
                        </td>
                    </tr>

                    <tr>
                        <td>
                            <%
                                // The patient is an int, so appending it needs no encoding; showAllergy refuses a request
                                // that names no patient (#3908).
                                String sBack = request.getContextPath() + "/rx/showAllergy?demographicNo=" + bean.getDemographicNo();
                            %> <input type=button class="ControlPushButton"
                                      onclick="window.location.href='<%=sBack%>';"
                                      value="Back to View Allergies"/></td>
                    </tr>

                </table>
            </td>
        </tr>
        <tr>
            <td height="0%"
                style="border-bottom: 2px solid #A9A9A9; border-top: 2px solid #A9A9A9;"></td>
            <td height="0%"
                style="border-bottom: 2px solid #A9A9A9; border-top: 2px solid #A9A9A9;"></td>
        </tr>
        <tr>
            <td width="100%" height="0%" colspan="2">&nbsp;</td>
        </tr>
        <tr>
            <td width="100%" height="0%" style="padding: 5px" bgcolor="#DCDCDC"
                colspan="2"></td>
        </tr>
    </table>

    </body>

</html>
