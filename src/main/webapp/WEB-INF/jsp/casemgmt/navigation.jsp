<%--

    SPDX-License-Identifier: GPL-3.0-or-later
    Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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

    This software was written for
    Centre for Research on Inner City Health, St. Michael's Hospital,
    Toronto, Ontario, Canada


    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

--%>

<%--
    Left column of the legacy case-management chart (encounterLayout.jsp) and the
    casemgmt/ViewNavigation fragment: links to the patient's master record, billing,
    prescriptions, consultations, immunizations, forms, messages, ticklers and labs. Parameter:
    demographicNo (required; demographic_no is accepted as an alias) names the patient every link
    is built for. It used to copy the login-wide EctSessionBean into a session-wide casemgmt_bean,
    so a navigation rendered for one patient after another chart was entered linked to the other
    patient. Requires the authenticated session and _demographic read for the patient; a request
    without a valid patient renders nothing.
    @since 2026-10-16 (request-owned patient, issue #4673)
--%>

<%-- Updated by Eugene Petruhin on 11 dec 2008 while fixing #2356548 & #2393547 --%>

<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<carlos:script src="/share/javascript/carlosCsrfForm.js" defer="defer"/>
<carlos:script src="/js/carlosPage.js" defer="defer"/>
<carlos:script src="/js/casemgmt/classicChart.js" defer="defer"/>
<c:set var="nav" value="${page.navigation()}"/>
<c:if test="${not empty nav}">
<style type="text/css">
    .ControlSelect {
        font-family: Verdana, Tahoma, Arial, sans-serif;
        font-size: 80%;
        width: 100%;
    }
</style>
<div id="noprint" name="noprint">
    <form name="navigationForm" method="get">
    <table style="font:bold small-caps 10pt/12pt">
        <tr style="background-color:#BBBBBB;">
            <td>Clinical Modules</td>
        </tr>

        <c:if test="${nav.canMaster()}">
            <tr>
                <td><a href="#" data-on-click="casemgmt.nav.popup" data-url="${carlos:forHtmlAttribute(nav.masterUrl())}">Master</a></td>
            </tr>
        </c:if>

        <c:if test="${nav.canBilling()}">
            <c:choose>
                <c:when test="${not nav.billed()}">
                    <tr>
                        <td><a href="#" data-on-click="casemgmt.nav.popup" data-url="${carlos:forHtmlAttribute(nav.billingUrl())}">Billing</a></td>
                    </tr>
                </c:when>
                <c:otherwise>
                    <tr>
                        <td><a href="#" data-on-click="casemgmt.nav.unbill" data-url="${carlos:forHtmlAttribute(nav.unbillUrl())}">Billing</a></td>
                    </tr>
                </c:otherwise>
            </c:choose>
        </c:if>

        <c:if test="${nav.canPrescribe()}">
            <tr>
                <td><a href="#" data-on-click="casemgmt.nav.popup" data-url="${carlos:forHtmlAttribute(nav.prescribeUrl())}">Prescriptions</a></td>
            </tr>
        </c:if>

        <tr>
            <td><a href="#" data-on-click="casemgmt.nav.popup" data-url="${carlos:forHtmlAttribute(nav.consultationsUrl())}">Consultations</a></td>
        </tr>

        <c:if test="${nav.canImmunization()}">
            <tr>
                <td><a href="#"${nav.hasImmunizations() ? ' style="color:red"' : ''} data-on-click="casemgmt.nav.popup" data-url="${carlos:forHtmlAttribute(nav.immunizationUrl())}">Immunizations</a></td>
            </tr>
        </c:if>

        <c:if test="${nav.canPrevention()}">
            <tr>
                <td><a href="#" data-on-click="casemgmt.nav.popup" data-url="${carlos:forHtmlAttribute(nav.preventionUrl())}">
                    <c:choose>
                        <c:when test="${nav.preventionUnavailable()}">
                            <span class="text-danger"><strong role="alert"><carlos:encode value="${nav.preventionUnavailableMessage()}"/></strong> prevention</span>
                        </c:when>
                        <c:when test="${nav.preventionHasWarnings()}">
                            <span style="color:red;" title="${carlos:forHtmlAttribute(nav.preventionWarningTitle())}">prevention</span>
                        </c:when>
                        <c:otherwise>
                            <span>prevention</span>
                        </c:otherwise>
                    </c:choose>
                </a></td>
            </tr>
        </c:if>

        <c:if test="${nav.canDiseaseRegistry()}">
            <tr>
                <td><a href="#" data-on-click="casemgmt.nav.popup" data-url="${carlos:forHtmlAttribute(nav.diseaseRegistryUrl())}">Disease Registry</a></td>
            </tr>
        </c:if>

        <c:if test="${nav.canWriteTickler()}">
            <tr>
                <td><a href="#" data-on-click="casemgmt.nav.popup" data-url="${carlos:forHtmlAttribute(nav.addTicklerUrl())}">Add Tickler</a></td>
            </tr>
        </c:if>

        <c:if test="${nav.canMedicalForm()}">
            <tr style="background-color:#BBBBBB;">
                <td>Forms</td>
            </tr>
            <tr>
                <td>
                    <select name="selectCurrentForms" class="ControlSelect" data-on-change="casemgmt.nav.selectBox">
                        <option value="null" selected>-current forms-</option>
                        <c:forEach var="cf" items="${nav.currentForms()}">
                            <option value="${carlos:forHtmlAttribute(cf.value())}"><carlos:encode value="${cf.label()}"/></option>
                        </c:forEach>
                    </select>
                </td>
            </tr>
            <tr>
                <td>
                    <select name="selectNewForms" class="ControlSelect" data-on-change="casemgmt.nav.selectBox">
                        <option value="null" selected>-add new form-</option>
                        <c:forEach var="cf" items="${nav.newForms()}">
                            <option value="${carlos:forHtmlAttribute(cf.value())}"><carlos:encode value="${cf.label()}"/></option>
                        </c:forEach>
                    </select>
                </td>
            </tr>
            <tr>
                <td><a href="#" data-on-click="casemgmt.nav.popup" data-url="${carlos:forHtmlAttribute(nav.oldFormsUrl())}">-old forms-</a></td>
            </tr>
        </c:if>

        <tr style="background-color:#BBBBBB;">
            <td>messenger</td>
        </tr>
        <tr>
            <td>
                <select name="msgSelect" class="ControlSelect"
                        data-on-change="casemgmt.nav.message"
                        data-base-url="${carlos:forHtmlAttribute(nav.baseUrl())}"
                        data-patient="${carlos:forHtmlAttribute(nav.demographicNo())}">
                    <option value="null" selected>-Select Message-</option>
                    <c:forEach var="cmb" items="${nav.messageOptions()}">
                        <option value="${carlos:forHtmlAttribute(cmb.value())}"><carlos:encode value="${cmb.label()}"/></option>
                    </c:forEach>
                </select>
            </td>
        </tr>
        <tr>
            <td><a href="#" data-on-click="casemgmt.nav.popup" data-url="${carlos:forHtmlAttribute(nav.newMessageUrl())}">New Messages</a></td>
        </tr>
        <tr>
            <td><a href="#" data-on-click="casemgmt.nav.popup" data-url="${carlos:forHtmlAttribute(nav.allMessagesUrl())}">-All Messages-</a></td>
        </tr>

        <c:if test="${nav.canMeasurements()}">
            <tr style="background-color:#BBBBBB;">
                <td>Case Management Flowsheets</td>
            </tr>
            <tr>
                <td>
                    <c:forEach var="flowsheet" items="${nav.universalFlowsheets()}">
                        <c:if test="${flowsheet.requiresWork()}">* </c:if>
                        <a href="#" data-on-click="casemgmt.nav.popup" data-url="${carlos:forHtmlAttribute(flowsheet.url())}"><carlos:encode value="${flowsheet.displayName()}"/></a><br/>
                    </c:forEach>
                </td>
            </tr>

            <tr style="background-color:#BBBBBB;">
                <td>Measurements</td>
            </tr>
            <tr>
                <td>
                    <c:forEach var="flowsheet" items="${nav.dxFlowsheets()}">
                        <a href="#" data-on-click="casemgmt.nav.popup" data-url="${carlos:forHtmlAttribute(flowsheet.url())}"><carlos:encode value="${flowsheet.displayName()}"/></a>
                    </c:forEach>
                    <select name="measurementGroupSelect" class="ControlSelect"
                            data-on-change="casemgmt.nav.measurement"
                            data-base-url="${carlos:forHtmlAttribute(nav.baseUrl())}"
                            data-patient="${carlos:forHtmlAttribute(nav.demographicNo())}">
                        <option value="null" selected>-select group-</option>
                        <c:forEach var="group" items="${nav.measurementGroups()}">
                            <option value="${carlos:forHtmlAttribute(group.value())}"><carlos:encode value="${group.label()}"/></option>
                        </c:forEach>
                    </select>
                </td>
            </tr>
            <tr>
                <td><a href="#" data-on-click="casemgmt.nav.popup" data-url="${carlos:forHtmlAttribute(nav.oldMeasurementsUrl())}">-Old Measurements--</a></td>
            </tr>
        </c:if>

        <tr style="background-color:#BBBBBB;">
            <td>Clinical Resources</td>
        </tr>

        <tr>
            <td><a href="#" data-on-click="casemgmt.nav.popup" data-url="http://resource.oscarmcmaster.org/oscarResource/">resource</a><br></td>
        </tr>
        <tr>
            <td><a href="#" data-on-click="casemgmt.nav.popup" data-url="${carlos:forHtmlAttribute(nav.documentsUrl())}">documents</a><br></td>
        </tr>

        <c:if test="${nav.canEform()}">
            <tr>
                <td><a href="#" data-on-click="casemgmt.nav.popup" data-url="${carlos:forHtmlAttribute(nav.eformsUrl())}">E-Forms</a><br></td>
            </tr>
        </c:if>

        <c:if test="${nav.canReadTickler()}">
            <tr>
                <td><a href="#" data-on-click="casemgmt.nav.popup" data-url="${carlos:forHtmlAttribute(nav.viewTicklersUrl())}">View Tickler</a><br></td>
            </tr>
        </c:if>

        <tr>
            <td><a href="#" data-on-click="casemgmt.nav.popup" data-url="${carlos:forHtmlAttribute(nav.calculatorsUrl())}">calculators</a><br></td>
        </tr>

        <c:if test="${nav.canLab()}">
            <tr>
                <td>
                    <select name="selectCurrentForms" class="ControlSelect" data-on-change="casemgmt.nav.selectBox">
                        <option value="null" selected>-lab results-</option>
                    </select>
                </td>
            </tr>
        </c:if>
    </table>
    </form>

    <form name="ksearch" method="get">
        <table style="font:bold small-caps 10pt/12pt">
            <tr style="background-color:#BBBBBB;">
                <td>Internet Resources</td>
            </tr>
            <tr>
                <td>
                    search for ...
                    <br>
                    <input type="text" name="keyword" value="" data-on-keypress="casemgmt.nav.searchEnter"/>
                    <br>
                    using ...
                    <br>
                    <select name="channel" class="ControlSelect">
                        <option value="http://resource.oscarmcmaster.org/oscarResource/OSCAR_search/OSCAR_search_results?title=">OSCAR search</option>
                        <option value="http://www.google.com/search?q=">Google</option>
                        <option value="http://www.ncbi.nlm.nih.gov/entrez/query.fcgi?SUBMIT=y&amp;CDM=Search&amp;DB=PubMed&amp;term=">Pubmed</option>
                        <option value="http://search.nlm.nih.gov/medlineplus/query?DISAMBIGUATION=true&amp;FUNCTION=search&amp;SERVER2=server2&amp;SERVER1=server1&amp;PARAMETER=">Medline Plus</option>
                        <option value="http://www.bnf.org/bnf/bnf/current/noframes/search.htm?n=50&amp;searchButton=Search&amp;q=">BNF.org</option>
                    </select>
                    <input type="button" name="button" value="Go" data-on-click="casemgmt.nav.searchGo">
                </td>
            </tr>
        </table>
    </form>
</div>
</c:if>
