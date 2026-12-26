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

<%@page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>

<%@page %>
<%@page import="io.github.carlos_emr.carlos.demographic.data.*,io.github.carlos_emr.carlos.commn.model.Demographic" %>
<%@page import="io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementsDataBeanHandler, java.util.*" %>
<%@page import="io.github.carlos_emr.carlos.lab.ca.on.*,io.github.carlos_emr.carlos.util.*" %>
<%@ page import="io.github.carlos_emr.carlos.demographic.data.DemographicData" %>
<%@ page import="io.github.carlos_emr.carlos.lab.ca.on.CommonLabTestValues" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.util.RxUtil" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.util.RenalDosingInput" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.util.RenalDosingFactory" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.util.DosingRecomendation" %>
<%@ page import="io.github.carlos_emr.carlos.util.UtilDateUtilities" %>
<%@ page import="io.github.carlos_emr.carlos.util.StringUtils" %>

<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>

<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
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

<%
    String atc = StringUtils.noNull(request.getParameter("atcCode"));
    String demographicNo = StringUtils.noNull(request.getParameter("demographicNo"));
    String divId = request.getParameter("divId");
    if (divId == null) {
        divId = "renalDosing";
    }

    DosingRecomendation rd;
    try { rd = RenalDosingFactory.getDosingInformation(atc); }
    catch (IllegalStateException unavailable) { response.setStatus(503); return; }
    if (rd == null) {  // Explicitly distinguish no guidance from an unusable response.
        response.setContentType("application/json");
        out.write("{\"renalState\":\"no-guidance\"}");
        return;
    }

    DemographicData demoData = new DemographicData();
    Demographic demographic = demoData.getDemographic(LoggedInInfo.getLoggedInInfoFromSession(request), demographicNo);

    int age = RenalDosingInput.validBirthDate(demographic.getYearOfBirth(),
            demographic.getMonthOfBirth(), demographic.getDateOfBirth()) ? demographic.getAgeInYears() : -1;
    boolean female = DemographicData.isFemale(demographic);
    double weight = -1;
    Hashtable measurementHash = EctMeasurementsDataBeanHandler.getLast(demographicNo, "WT");

    Date wtDate = null;
    boolean invalidInput = age < 0;
    boolean undatedCreatinine = false;
    if (measurementHash != null && measurementHash.get("value") != null) {
        weight = RenalDosingInput.weightKilograms((String) measurementHash.get("value"),
                (String) measurementHash.get("measuringInstruction"));
        wtDate = (Date) measurementHash.get("dateObserved_date");
        invalidInput |= !Double.isFinite(weight) || wtDate == null;
    }

    double measurementsCr = -1;
    Date measurementsCrDate = null;

    measurementHash = EctMeasurementsDataBeanHandler.getLast(demographicNo, "sCr");
    if (measurementHash != null && measurementHash.get("value") != null) {
        measurementsCr = RenalDosingInput.creatinineMicromoles((String) measurementHash.get("value"),
                (String) measurementHash.get("measuringInstruction"));
        measurementsCrDate = (Date) measurementHash.get("dateObserved_date");
        // An undated unusable reading cannot safely be ordered against a valid lab.
        invalidInput |= measurementsCrDate == null;
    }


    double sCr = -1;
    Date sCrDate = null;

    List labs = CommonLabTestValues.findValuesForTest("CML", Integer.valueOf(demographicNo), "CREATININE");
    if (labs != null && labs.size() > 0) {

        // CML rows are already ordered by their typed date, with unusable undated rows first.
        java.util.Map hash = (java.util.Map) labs.get(0);
        String sCrStr = (String) hash.get("result");
        sCrDate = (Date) hash.get("collDateDate");
        undatedCreatinine = sCrDate == null;
        invalidInput |= undatedCreatinine;
        sCr = RenalDosingInput.creatinineMicromoles(sCrStr, (String) hash.get("units"));
    }


//Use value with the latest Date
/////////
    if (sCrDate == null && measurementsCrDate != null) {  // If there is no lab value, go with measurement value
        sCr = measurementsCr;
        sCrDate = measurementsCrDate;
    } else if (sCrDate != null && measurementsCrDate != null && sCrDate.before(measurementsCrDate)) {  //if both measurement and lab are present go with later
        sCr = measurementsCr;
        sCrDate = measurementsCrDate;
    }


//////
    // Validate the selected source, retaining its date even when unusable: an older
    // valid lab must not silently override a newer invalid measurement.
    invalidInput |= sCrDate != null && !Double.isFinite(sCr);
    if (invalidInput) {
        // Keep the N/A panel and Refresh link in the refusal response so a correction
        // can be reread without retaining a previously highlighted recommendation.
        response.setHeader("X-Carlos-Renal-State", "unusable-observations");
    }

    boolean ageb, weightb, sCrb, equate;
    ageb = weightb = sCrb = equate = false;


    ageb = RenalDosingInput.supportsAge(age);
    weightb = RenalDosingInput.supportsWeight(weight);
    sCrb = RenalDosingInput.supportsCreatinine(sCr);
    boolean knownSex = "M".equalsIgnoreCase(demographic.getSex()) || "F".equalsIgnoreCase(demographic.getSex());
    double Clcr = 0;
    if (!invalidInput && knownSex && RenalDosingInput.supportsAutomaticHighlight(age, weight, sCr)) {
        equate = true;
        // Conservative integer bands avoid both upward rounding and gaps between adjacent table rows.
        Clcr = Math.floor(RxUtil.getClcrUnrounded(age, weight, sCr, female));
    }

    ArrayList list = rd.getDose();


//Todo: create Struts Action for above
%>
<!--
CIPRO : J01MA02 S01AX13 S03AA07

RENAL DOSING INFORMATION ATC: <carlos:encode value='<%= atc %>' context="html"/>  Demographic: <carlos:encode value='<%= demographicNo %>' context="html"/>
<br/>
Clcr = {(140 - age ) X weight[kg] )} / (sCr [umol/L] X 0.8) if female X 0.85
<br/>
Clcr = {(140 - <%=age%> ) X <%=weight%>[kg] )} / (sCr [umol/L] X 0.8)   <% if (female) {%> X 0.85 <%}%>
-->
<style type="text/css">
    table.sofT {
        float: left;
        text-align: center;
        font-family: Verdana;
        font-weight: normal;
        font-size: 11px;
        color: #404040;
        width: 400px;
        background-color: #fafafa;
        border: 1px #cfcfcf solid;
        border-collapse: collapse;
        border-spacing: 0px;
    }

    tr.selected {
        /*background-color: #BEC8D1;*/
        background-color: yellow;

        font-weight: bold;
        font-size: 11px;
        color: #404040;
    }

    tr.heading {
        border-bottom: 1px #cfcfcf solid;
    }

    table.equation {
        font-family: Verdana;
        font-weight: normal;
        font-size: 11px;
    }
</style>
<div data-renal-dosing-panel style="float:left; margin-left:10px; margin-right: 10px;">
    <h3>Dosing Information <small><button type="button" class="btn btn-link"
        onclick="getRenalDosingInformation('<carlos:encode value='<%= divId %>' context="javaScriptAttribute"/>','<carlos:encode value='<%= atc %>' context="javaScriptAttribute"/>');">Refresh</button></small></h3>
    <% if (!equate) { %>
    <p role="status"><fmt:message key="oscarRx.renal.unusableObservations"/> <fmt:message key="oscarRx.renal.highlightRange"/></p>
    <% } %>
    <details open><summary><fmt:message key="oscarRx.renal.details"/></summary>
    <% if (undatedCreatinine) { %><p role="status"><fmt:message key="oscarRx.renal.undated"/></p><% } %>
    <table class="sofT">
        <tr class="heading">
            <th>Clcr</th>
            <th>Recommendation</th>
        </tr>
        <%
            for (int i = 0; i < list.size(); i++) {
                Hashtable h = (Hashtable) list.get(i);
                String sel = "";
                if (equate && rd.valueInRangeOfDose(Clcr, h)) {
                    sel = "class=\"selected\" ";
                }

        %>
        <tr <%=sel%> >

            <td><carlos:encode value='<%= String.valueOf(h.get("clcrrange")) %>' context="html"/>
            </td>
            <td><carlos:encode value='<%= String.valueOf(h.get("recommendation")) %>' context="html"/>
            </td>
        </tr>
        <%}%>
    </table>


    <div style="width:410px; float:left;">

        <!--
        <div style="float:left; border: 1px yellow solid;" >Clcr <%=Clcr%> =</div> <div style="float:left;" > (140 - <%=age%>[age] ) X <%=weight%>[kg] ) <hr/> (<%=sCr%> sCr [umol/L] X 0.8)   <% if(female){%> X 0.85 <%}%> </div>
      -->
        <table class="equation">
            <tr>
                <th rowspan=2 valign="middle">Clcr <%=setNA(equate, Clcr)%> =</th>
                <td align="center">
                    (140 - <%=setNA(ageb, age)%>[age] ) X <%=setNA(weightb, weight)%>
                    <a href="javascript: function myFunction() {return false; }"
                       onclick="popup(500,1000,'<%= request.getContextPath() %>/encounter/oscarMeasurements/SetupMeasurements?groupName=Renal Dosing&amp;demographic_no=<carlos:encode value='<%= demographicNo %>' context="uriComponent"/>','dddsfds'); return false;">
                        [kg <carlos:encode value='<%= UtilDateUtilities.DateToString(wtDate, "yyyy-MMM-dd") %>' context="html"/>]
                    </a> X 1.25

                </td>
                <% if (female) {%>
                <td nowrap rowspan="2"> X 0.85</td>
                <%}%>
            </tr>
            <tr>
                <td align="center" style="border-top: 2px black solid;"><%=setNA(sCrb, sCr)%> sCr
                    <a href="javascript: function myFunction() {return false; }"
                       onclick="popup(500,1000,'<%= request.getContextPath() %>/encounter/oscarMeasurements/SetupMeasurements?groupName=Renal Dosing&amp;demographic_no=<carlos:encode value='<%= demographicNo %>' context="uriComponent"/>','dddsfds'); return false;">
                        [umol/L <carlos:encode value='<%= UtilDateUtilities.DateToString(sCrDate, "yyyy-MMM-dd") %>' context="html"/>]
                    </a>
                </td>
            </tr>
        </table>
    </div>

    <div style="clear:left"><carlos:encode value='<%= rd.getMoreinfo() %>' context="html"/>
    </div>
    </details>
</div>
<%--
  -Right now only works for CML
  -what to do if patient doesn't have a any creatine values?
  --%>
<%!

    String setNA(boolean valb, int value) {
        if (valb) {
            return "" + value;
        }
        return "<span style=\"color:orange\">N/A</span>";
    }

    String setNA(boolean valb, double value) {
        if (valb) {
            return java.math.BigDecimal.valueOf(value).setScale(2, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
        }
        return "<span style=\"color:orange\">N/A</span>";
    }

%>
