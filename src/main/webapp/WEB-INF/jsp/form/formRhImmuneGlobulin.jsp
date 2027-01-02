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
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="global.javascript.calendar" var="calendarTexts"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title>Rh Immune Globulin Injection Reporting Form</title>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
        <carlos:stylesheet href="/share/calendar/calendar.css"/>
        <carlos:stylesheet href="/share/css/extractedFromPages.css"/>
        <style>
            /* The injection panel's Delete acts rather than navigates, so it is a button drawn as the former link. */
            .rh-injection-delete { background: none; border: 0; padding: 0; color: blue; text-decoration: underline; cursor: pointer; font: inherit; }
        </style>
        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/share/calendar/calendar.js" defer="defer"/>
        <carlos:script src="/share/calendar/lang/${calendarTexts}" defer="defer"/>
        <carlos:script src="/share/calendar/calendar-setup.js" defer="defer"/>
        <carlos:script src="/share/javascript/Oscar.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/form/formScripts.js" defer="defer"/>
        <carlos:script src="/js/form/carlosRhForm.js" defer="defer"/>
    </head>
    <body>
    <div data-start="rh.form" data-settings="${carlos:forJsonAttribute(page.settings)}">
    <div class="title">Rh Immune Globulin Injection Reporting Form</div>
    <div>
        <form action="${pageContext.request.contextPath}/form/RHPrevention" method="post">
        <fieldset>
            <legend>Current Pregnancy</legend>
            <c:choose>
                <c:when test="${page.hasWorkflow}">
                    <span style="margin-right: 20px;">EDD: <carlos:encode value="${page.completionDate}"/></span>
                    <span style="margin-right: 20px;">Current State:<carlos:encode value="${page.currentStateName}"/></span>
                    <span style="margin-right: 20px;">Weeks: <carlos:encode value="${page.gestAge}"/></span>
                </c:when>
                <c:otherwise>
                    <span style="margin-right: 20px;">No Current Pregnancy</span>
                </c:otherwise>
            </c:choose>
            <br/>

            <input type="hidden" name="formCreated" value="${carlos:forHtmlAttribute(page.values.formCreated)}"/>
            <input type="hidden" name="form_class" value="RhImmuneGlobulin"/>
            <input type="hidden" name="form_link" value="${carlos:forHtmlAttribute(page.link)}"/>
            <input type="hidden" name="formId" value="${carlos:forHtmlAttribute(page.formId)}"/>
            <input type="hidden" name="submit" value="exit"/>
            <input type="hidden" name="demographic_no" value="${carlos:forHtmlAttribute(page.demographicNo)}"/>

            <c:choose>
                <c:when test="${page.hasWorkflow}">
                    <input type="hidden" name="workflowId" value="${carlos:forHtmlAttribute(page.activeWorkflowId)}"/>
                    <label>Change State:</label>
                    <select name="state">
                        <c:forEach items="${page.states}" var="state">
                            <option value="${carlos:forHtmlAttribute(state.key)}"${state.key eq page.currentState ? ' selected="selected"' : ''}><carlos:encode value="${state.name}"/></option>
                        </c:forEach>
                    </select>
                </c:when>
                <c:when test="${page.requestedWorkflowId ne null}">
                    <%-- The named workflow is no longer active. It is still posted, so form/RHPrevention refuses the save
                         instead of filing this pregnancy's form under another active one or a new one. --%>
                    <input type="hidden" name="workflowId" value="${carlos:forHtmlAttribute(page.requestedWorkflowId)}"/>
                </c:when>
            </c:choose>
        </fieldset>

        <fieldset>
            <legend>Mother's Information</legend>
            <label>Date of Referral:</label>
            <input type="text" name="dateOfReferral" id="dateOfReferral" size="9" value="${carlos:forHtmlAttribute(page.values.dateOfReferral)}"/>
            <a id="dateOfRefButton"><img title="Calendar" src="${pageContext.request.contextPath}/images/cal.gif" alt="Calendar" border="0"/></a>
            <label>EDD:</label>
            <input type="text" name="edd" id="end_date" size="9" value="${carlos:forHtmlAttribute(page.values.edd)}"/>
            <a id="date"><img title="Calendar" src="${pageContext.request.contextPath}/images/cal.gif" alt="Calendar" border="0"/></a>
            <br/>

            <label>Last Name:</label>
            <input type="text" name="motherSurname" value="${carlos:forHtmlAttribute(page.values.motherSurname)}"/>
            <label>First Name:</label>
            <input type="text" name="motherFirstname" value="${carlos:forHtmlAttribute(page.values.motherFirstname)}"/>
            <br/>
            <label>Date of Birth:</label>
            <input type="text" name="dob" size="9" id="dob" value="${carlos:forHtmlAttribute(page.values.dob)}"/>
            <a id="dateOB"><img title="Calendar" src="${pageContext.request.contextPath}/images/cal.gif" alt="Calendar" border="0"/></a>
            <br/>

            <label>Health Card #:</label>
            <input type="text" name="motherHIN" value="${carlos:forHtmlAttribute(page.values.motherHIN)}"/>
            <label>VC:</label>
            <input type="text" name="motherVC" size="3" value="${carlos:forHtmlAttribute(page.values.motherVC)}"/>
            <br/>
            <label>Address:</label>
            <input type="text" name="motherAddress" value="${carlos:forHtmlAttribute(page.values.motherAddress)}"/>
            <label>City:</label>
            <input type="text" name="motherCity" value="${carlos:forHtmlAttribute(page.values.motherCity)}"/>
            <br/>
            <label>Province:</label>
            <input type="text" name="motherProvince" value="${carlos:forHtmlAttribute(page.values.motherProvince)}"/>
            <label>Postal Code:</label>
            <input type="text" name="motherPostalCode" value="${carlos:forHtmlAttribute(page.values.motherPostalCode)}"/>
            <br/>
            <label>ABO:</label>
            <select name="motherABO">
                <option>Not Set</option>
                <option value="A"${page.matchesOption('motherABO', 'A') ? ' selected="selected"' : ''}>A</option>
                <option value="B"${page.matchesOption('motherABO', 'B') ? ' selected="selected"' : ''}>B</option>
                <option value="o"${page.matchesOption('motherABO', 'o') ? ' selected="selected"' : ''}>O</option>
                <option value="AB"${page.matchesOption('motherABO', 'AB') ? ' selected="selected"' : ''}>AB</option>
            </select>
            <label class="smallmargin">Rh type:</label>
            <select name="motherRHtype">
                <option>Not Set</option>
                <option value="N"${page.matchesOption('motherRHtype', 'N') ? ' selected="selected"' : ''}>Neg</option>
                <option value="P"${page.matchesOption('motherRHtype', 'P') ? ' selected="selected"' : ''}>Pos</option>
            </select>
            <label class="smallmargin">Antibodies Detected:</label>
            <select name="motherAntibodies">
                <option>Not Set</option>
                <option value="Y"${page.matchesOption('motherAntibodies', 'Y') ? ' selected="selected"' : ''}>Yes</option>
                <option value="N"${page.matchesOption('motherAntibodies', 'N') ? ' selected="selected"' : ''}>No</option>
            </select>
            <br/>
            <label>Hospital for Delivery:</label>
            <input type="text" name="hospitalForDelivery" value="${carlos:forHtmlAttribute(page.values.hospitalForDelivery)}"/>
        </fieldset>

        <fieldset>
            <legend>Physician (OB) / Midwife</legend>
            <label>Last Name:</label>
            <input type="text" name="refPhySurname" value="${carlos:forHtmlAttribute(page.values.refPhySurname)}"/>
            <label>First Name:</label>
            <input type="text" name="refPhyFirstname" value="${carlos:forHtmlAttribute(page.values.refPhyFirstname)}"/>
            <br/>
            <label>Address:</label>
            <input type="text" name="refPhyAddress" size="20" value="${carlos:forHtmlAttribute(page.values.refPhyAddress)}"/>
            <label>City:</label>
            <input type="text" name="refPhyCity" value="${carlos:forHtmlAttribute(page.values.refPhyCity)}"/>
            <br/>
            <label>Province:</label>
            <input type="text" name="refPhyProvince" value="${carlos:forHtmlAttribute(page.values.refPhyProvince)}"/>
            <label>Postal Code:</label>
            <input type="text" name="refPhyPostalCode" value="${carlos:forHtmlAttribute(page.values.refPhyPostalCode)}"/>
            <br/>
            <label>Telephone:</label>
            <input type="text" name="refPhyPhone" value="${carlos:forHtmlAttribute(page.values.refPhyPhone)}"/>
            <label>Fax:</label>
            <input type="text" name="refPhyFax" value="${carlos:forHtmlAttribute(page.values.refPhyFax)}"/>
            <br/>
        </fieldset>

        <fieldset>
            <legend>Family Doctor</legend>
            <label>Last Name:</label>
            <input type="text" name="famPhySurname" value="${carlos:forHtmlAttribute(page.values.famPhySurname)}"/>
            <label>First Name:</label>
            <input type="text" name="famPhyFirstname" value="${carlos:forHtmlAttribute(page.values.famPhyFirstname)}"/>
            <br/>
            <label>Address:</label>
            <input type="text" name="famPhyAddress" size="20" value="${carlos:forHtmlAttribute(page.values.famPhyAddress)}"/>
            <label>City:</label>
            <input type="text" name="famPhyCity" value="${carlos:forHtmlAttribute(page.values.famPhyCity)}"/>
            <br/>
            <label>Province:</label>
            <input type="text" name="famPhyProvince" value="${carlos:forHtmlAttribute(page.values.famPhyProvince)}"/>
            <label>Postal Code:</label>
            <input type="text" name="famPhyPostalCode" value="${carlos:forHtmlAttribute(page.values.famPhyPostalCode)}"/>
            <br/>
            <label>Telephone:</label>
            <input type="text" name="famPhyPhone" value="${carlos:forHtmlAttribute(page.values.famPhyPhone)}"/>
            <label>Fax:</label>
            <input type="text" name="famPhyFax" value="${carlos:forHtmlAttribute(page.values.famPhyFax)}"/>
            <br/>
        </fieldset>

        <fieldset class="obsHist">
            <legend>Obstetrical History</legend>
            <label>G</label>
            <input type="text" name="obsHisG" size="2" value="${carlos:forHtmlAttribute(page.values.obsHisG)}"/>
            <label>P</label>
            <input type="text" name="obsHisP" size="2" value="${carlos:forHtmlAttribute(page.values.obsHisP)}"/>
            <label>T</label>
            <input type="text" name="obsHisT" size="2" value="${carlos:forHtmlAttribute(page.values.obsHisT)}"/>
            <label>A</label>
            <input type="text" name="obsHisA" size="2" value="${carlos:forHtmlAttribute(page.values.obsHisA)}"/>
            <label>L</label>
            <input type="text" name="obsHisL" size="2" value="${carlos:forHtmlAttribute(page.values.obsHisL)}"/>
            <br/>

            <input type="checkbox" name="obsHisTubMolPregYes" ${page.checked('obsHisTubMolPregYes')}/>Yes
            <input type="checkbox" name="obsHisTubMolPregNo" ${page.checked('obsHisTubMolPregNo')}/>No
            <label>Any previous tubal or molar pregnancy?</label>
            <br/>
            <input type="checkbox" name="obsHisMisAbortionYes" ${page.checked('obsHisMisAbortionYes')}/>Yes
            <input type="checkbox" name="obsHisMisAbortionNo" ${page.checked('obsHisMisAbortionNo')}/>No
            <label style="float: none;">Any previous miscarriage, pregnancy loss, or therapeutic abortions?</label>
            <br/>
            <input type="checkbox" name="obsHisReceiveAntiDYes" ${page.checked('obsHisReceiveAntiDYes')}/>Yes
            <input type="checkbox" name="obsHisReceiveAntiDNo" ${page.checked('obsHisReceiveAntiDNo')}/>No
            <label>Did you receive Anti-D during each of these pregnancies or following the pregnancy loss?</label>
            <br/>
        </fieldset>

        <fieldset class="obsHist">
            <legend>Past Medical History</legend>
            <input type="checkbox" name="pmHisBlClDisordersYes" ${page.checked('pmHisBlClDisordersYes')}/>Yes
            <input type="checkbox" name="pmHisBlClDisordersNo" ${page.checked('pmHisBlClDisordersNo')}/>No
            <label>Do you have any bleeding or clotting disorders?</label>
            If yes, describe<input type="text" name="pmHisBlClDisordersComment" value="${carlos:forHtmlAttribute(page.values.pmHisBlClDisordersComment)}"/>
            <br/>
            <input type="checkbox" name="pmHisBlPlTransfusYes" ${page.checked('pmHisBlPlTransfusYes')}/>Yes
            <input type="checkbox" name="pmHisBlPlTransfusNo" ${page.checked('pmHisBlPlTransfusNo')}/>No
            <label>Have you had any blood or platelet transfusions?</label>
            If yes, when<input type="text" name="pmHisBlPlTransfusComment" value="${carlos:forHtmlAttribute(page.values.pmHisBlPlTransfusComment)}"/>
        </fieldset>

        <fieldset class="obsHist">
            <legend>Allergies</legend>
            <input type="checkbox" name="allReactionsYes" ${page.checked('allReactionsYes')}/>Yes
            <input type="checkbox" name="allReactionsNo" ${page.checked('allReactionsNo')}/>No
            <label>Any adverse reactions to previous immune globulin or other blood products?</label>
            If yes, describe<input type="text" name="allReactionsComment" value="${carlos:forHtmlAttribute(page.values.allReactionsComment)}"/>
            <br/>
        </fieldset>

        <fieldset class="obsHist">
            <legend>Current Pregnancy</legend>

            <label>Father's ABO:</label>
            <select style="float: none;" name="fatherABO">
                <option>Not Set</option>
                <option value="A"${page.matchesOption('fatherABO', 'A') ? ' selected="selected"' : ''}>A</option>
                <option value="B"${page.matchesOption('fatherABO', 'B') ? ' selected="selected"' : ''}>B</option>
                <option value="o"${page.matchesOption('fatherABO', 'o') ? ' selected="selected"' : ''}>O</option>
                <option value="AB"${page.matchesOption('fatherABO', 'AB') ? ' selected="selected"' : ''}>AB</option>
                <option value="U"${page.matchesOption('fatherABO', 'U') ? ' selected="selected"' : ''}>Unknown</option>
            </select>
            <label class="smallmargin">Father's Rh type:</label>
            <select style="float: none;" name="fatherRHtype">
                <option>Not Set</option>
                <option value="N"${page.matchesOption('fatherRHtype', 'N') ? ' selected="selected"' : ''}>Neg</option>
                <option value="P"${page.matchesOption('fatherRHtype', 'P') ? ' selected="selected"' : ''}>Pos</option>
            </select>
            <br/>

            <input type="checkbox" name="curPregDueDateChangeYes" ${page.checked('curPregDueDateChangeYes')}/>Yes
            <input type="checkbox" name="curPregDueDateChangeNo" ${page.checked('curPregDueDateChangeNo')}/>No
            <label>Has your due date changed during this pregnancy?</label>
            Comment<input type="text" name="curPregDueDateChangeComment" value="${carlos:forHtmlAttribute(page.values.curPregDueDateChangeComment)}"/>
            <br/>

            <input type="checkbox" name="curPregProceduresYes" ${page.checked('curPregProceduresYes')}/>Yes
            <input type="checkbox" name="curPregProceduresNo" ${page.checked('curPregProceduresNo')}/>No
            <label>Any procedures during this pregnancy such as amniocentesis, chorionic villous sampling, cordocentesis, or external cephalic version?</label>
            If yes, when<input type="text" name="curPregProceduresComment" value="${carlos:forHtmlAttribute(page.values.curPregProceduresComment)}"/>
            <br/>

            <input type="checkbox" name="curPregBleedingYes" ${page.checked('curPregBleedingYes')}/>Yes
            <input type="checkbox" name="curPregBleedingNo" ${page.checked('curPregBleedingNo')}/>No
            <label>Any bleeding or threatened miscarriage during this pregnancy?</label>
            <br/>
            If yes, when<input type="text" name="curPregBleedingComment" value="${carlos:forHtmlAttribute(page.values.curPregBleedingComment)}"/>
            <br/>

            <input type="checkbox" name="curPregBleedingContYes" ${page.checked('curPregBleedingContYes')}/>Yes
            <input type="checkbox" name="curPregBleedingContNo" ${page.checked('curPregBleedingContNo')}/>No
            <label>Has the bleeding continued?</label>
            <br/>

            <input type="checkbox" name="curPregTraumaYes" ${page.checked('curPregTraumaYes')}/>Yes
            <input type="checkbox" name="curPregTraumaNo" ${page.checked('curPregTraumaNo')}/>No
            <label>Any abdominal trauma, serious fall or car accident?</label>
            <br/>

            <input type="checkbox" name="curPregAntiDYes" ${page.checked('curPregAntiDYes')}/>Yes
            <input type="checkbox" name="curPregAntiDNo" ${page.checked('curPregAntiDNo')}/>No
            <label>Have you received any Anti-D during this pregnancy?</label>
            If yes, when<input type="text" name="curPregAntiDComment" value="${carlos:forHtmlAttribute(page.values.curPregAntiDComment)}"/>
            <br/>

            <input type="checkbox" name="curPregAntiDReactionYes" ${page.checked('curPregAntiDReactionYes')}/>Yes
            <input type="checkbox" name="curPregAntiDReactionNo" ${page.checked('curPregAntiDReactionNo')}/>No
            <label>Any adverse reaction?</label>
            <br/>

            <input type="checkbox" name="curPregBloodDrawnYes" ${page.checked('curPregBloodDrawnYes')}/>Yes
            <input type="checkbox" name="curPregBloodDrawnNo" ${page.checked('curPregBloodDrawnNo')}/>No
            <label>Blood sample drawn?</label>
        </fieldset>

        <fieldset>
            <legend>Comments</legend>
            <textarea name="comments" style="width: 45em;"><carlos:encode value="${page.values.comments}"/></textarea>
        </fieldset>

        <input type="submit" value="<fmt:message key='global.save'/>"/>
        <c:if test="${page.hasWorkflow and not empty page.activeWorkflowId}">
            <input type="button" data-on-click="rh.add-injection" value="Add Injection"/>
        </c:if>
        </form>

        <div id="injectionInfo"></div>

        <form action="${pageContext.request.contextPath}/prevention/DeletePrevention" id="deleteForm" method="post" target="_blank">
            <input type="hidden" name="id" id="deleteId"/>
            <input type="hidden" name="demographic_no" value="${carlos:forHtmlAttribute(page.demographicNo)}"/>
            <%-- An injection is deleted only by a request that names it as one (#4992). --%>
            <input type="hidden" name="prevention" value="RH"/>
        </form>
    </div>
    </div>
    </body>
</html>
