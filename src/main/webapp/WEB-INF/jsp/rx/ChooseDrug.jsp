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
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%
    RxSessionBean bean = null;
    String roleName2$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName2$%>" objectName="_rx" rights="r" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_rx");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>

<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<%-- Messages written into JavaScript strings. Each is captured here (var= writes nothing) and
     encoded where it is used: a translation may contain a quote (French "si c'est absolument"),
     which ended the string, so the script failed to parse in that language. --%>
<fmt:message key="ChooseDrug.msgCustomWarning" var="customDrugWarning"/>
<fmt:message key="ChooseDrug.js.stalePicker" var="stalePickerWarning"/>


<%@ taglib uri="/WEB-INF/oscar-tag.tld" prefix="oscar" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>

<%@ taglib uri="carlos" prefix="carlos" %>

<%@ page import="java.util.*, io.github.carlos_emr.CarlosProperties" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBeanResolver" %><%@ page import="io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBean" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.data.RxDrugData" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>
<%-- Rx state is per patient (#3875): expose this request's bean where the page's EL expects it. --%>
<%-- No bean for the request's patient (none named and none open, a patient whose Rx is not open,
     or a malformed/conflicting demographicNo): redirect and stop here, before any scriptlet below
     dereferences the bean (#3908). --%>
<% { RxSessionBean rxResolvedBean = RxRequestedPatientAccess.resolveAuthorised(request, "_rx", "r"); if (rxResolvedBean != null) { pageContext.setAttribute("RxSessionBean", rxResolvedBean); } else { response.sendRedirect("error.html"); return; } } %>
<c:if test="${empty RxSessionBean}">
    <% response.sendRedirect("error.html"); %>
</c:if>
<c:if test="${not empty pageScope.RxSessionBean}">
    <%
        // Directly access the RxSessionBean from the session
        bean = RxRequestedPatientAccess.resolveAuthorised(request, "_rx", "r");
        if (bean == null || !bean.isValid()) {
            response.sendRedirect("error.html");
            return; // Ensure no further JSP processing
        }
    %>
</c:if>
<c:set var="ctx" value="${pageContext.request.contextPath}"/>
<%-- Keep every search hop in the opener's card workflow, including generic and class lookups. --%>
<c:set var="rxPopup" value="${param.rx2 eq 'true'}"/>
<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key="ChooseDrug.title.DrugSearchResults"/></title>
        <base href="<%= io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlAttribute(request.getContextPath() + "/") %>">
        <script type="text/javascript" src="<%=request.getContextPath()%>/share/javascript/Oscar.js"></script>

        <%
            RxDrugData.DrugSearch drugSearch = (RxDrugData.DrugSearch) request.getAttribute("drugSearch");//set from searchdrugaction
            String demoNo = (String) request.getAttribute("demoNo");//set from searchdrugaction

            // Handle null drugSearch - can happen if drugref service is unavailable
            ArrayList brand = new ArrayList();
            ArrayList gen = new ArrayList();
            ArrayList afhcClass = new ArrayList();
            if (drugSearch != null) {
                brand = drugSearch.getBrand();
                gen = drugSearch.getGen();
                afhcClass = drugSearch.getAfhcClass();
            }
            int i;

            String drugref_route = CarlosProperties.getInstance().getProperty("drugref_route");
            if (drugref_route == null) drugref_route = "";
            String[] d_route = ("Oral," + drugref_route).split(",");
            String[] selRoute = new String[d_route.length];

            for (int j = 0; j < selRoute.length; j++) {
                selRoute[j] = request.getParameter("route" + j) != null ? "checked" : "";
            }
        %>


        <link rel="stylesheet" type="text/css" href="<%= request.getContextPath() %>/rx/styles.css">

        <script type="text/javascript">
            function ShowDrugInfoBN(drug) {
                window.open("<%= request.getContextPath() %>/rx/drugInfo?BN=" + encodeURIComponent(drug), "_blank",
                    "location=no, menubar=no, toolbar=no, scrollbars=yes, status=yes, resizable=yes");
            }

            function ShowDrugInfo(drug) {
                ShowDrugInfoBN(drug);
            }

            function ShowDrugInfoGN(drug) {
                window.open("<%= request.getContextPath() %>/rx/drugInfo?GN=" + encodeURIComponent(drug), "_blank",
                    "location=no, menubar=no, toolbar=no, scrollbars=yes, status=yes, resizable=yes");
            }
        </script>
        <script type="text/javascript">

            // The schedule can reuse the editor window for another patient or Rx module.
            function matchesDrugEditor(editor) {
                try {
                    const picker = window.RxPatientContext;
                    const current = editor && !editor.closed && editor.RxPatientContext;
                    const form = current && editor.document.getElementById('drugForm');
                    return !!(picker && picker.demographicNo && form
                        && current.demographicNo === picker.demographicNo
                        && current.chartContext === picker.chartContext
                        && form.getAttribute('action') === '${carlos:forJavaScript(ctx)}/rx/searchDrug'
                        && typeof editor.setSearchedDrug === 'function');
                } catch (unavailable) {
                    // The editor navigated away and its document is no longer accessible.
                    return false;
                }
            }

            function setDrugRx2(drugId, drugName) {
                const editor = window.opener;
                if (!matchesDrugEditor(editor)) {
                    alert('${carlos:forJavaScript(stalePickerWarning)}');
                    return;
                }
                editor.setSearchedDrug(drugId, drugName);
                window.close();
            }

            function popupDrugOfChoice(vheight, vwidth, varpage) { //open a new popup window
                var page = varpage;
                windowprops = "height=" + vheight + ",width=" + vwidth + ",location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=40,screenY=10,top=10,left=60";
                var popup = window.open(varpage, "oscarDoc", windowprops);
                if (popup != null) {
                    if (popup.opener == null) {
                        popup.opener = self;
                    }
                }
            }

            function goDOC() {
                if (document.RxSearchDrugForm.searchString.value.length == 0) {
                    popupDrugOfChoice(720, 700, 'http://resource.oscarmcmaster.org/oscarResource/DoC/')
                } else {
                    var docURL = "http://resource.oscarmcmaster.org/oscarResource/DoC/OSCAR_search/OSCAR_search_results?title=" + encodeURIComponent(document.RxSearchDrugForm.searchString.value) + "&SUBMIT=GO";
                    popupDrugOfChoice(720, 700, docURL);
                }
            }

            function isEmpty() {
                if (document.RxSearchDrugForm.searchString.value.length == 0) {
                    alert("Search Field is Empty");
                    document.RxSearchDrugForm.searchString.focus();
                    return false;
                }
                return true;
            }

            function buildRoute() {
                // With route filtering disabled, Search Again has no route controls.
                if (!document.RxSearchDrugForm.searchRoute) return;
                var pickRoute = "";
                <% for (int j=0; j<d_route.length; j++) { %>
                if (document.RxSearchDrugForm.route<%=j%>.checked) pickRoute += " " + document.RxSearchDrugForm.route<%=j%>.value;
                <% } %>
                document.RxSearchDrugForm.searchRoute.value = pickRoute;
            }

            function processData() {
                if (isEmpty()) buildRoute();
                else return false;
            }



        </script>

        <style>
            /* The drug name used to be a link; keep its look while it acts as a button. */
            button.ChooseDrugName { background: none; border: 0; padding: 0; margin: 0; font: inherit; color: inherit; text-decoration: underline; cursor: pointer; }
        </style>
    </head>
    <body topmargin="0" leftmargin="0" vlink="#0000FF">
    <% if (drugSearch != null && drugSearch.failed) {
        out.write(SafeEncode.forHtmlContent(drugSearch.errorMessage));
    } %>


    <table border="0" cellpadding="0" cellspacing="0" style="border-collapse: collapse" bordercolor="#111111"
           width="100%" id="AutoNumber1" height="100%">
        <jsp:include page="/rx/TopLinksFragment"/><!-- Row One included here-->
        <tr>
            <%@ include file="SideLinksNoEditFavorites.jsp" %><!-- <td></td>Side Bar File --->
            <td width="100%" style="border-left: 2px solid #A9A9A9; " height="100%" valign="top">
                <table cellpadding="0" cellspacing="2" style="border-collapse: collapse" bordercolor="#111111"
                       width="100%" height="100%">
                    <tr>
                        <td width="0%" valign="top">
                            <div class="DivCCBreadCrumbs">
                                <a href="<%= request.getContextPath() %>/rx/searchDrug?rx2=${rxPopup}&amp;demographicNo=<carlos:encode value='<%= String.valueOf(bean.getDemographicNo()) %>' context="uriComponent"/>">
                                    <fmt:message key="SearchDrug.title"/></a>
                                <b><fmt:message key="ChooseDrug.title"/></b>
                            </div>
                        </td>
                    </tr>
                    <!----Start new rows here-->
                    <tr>
                        <td>
                            <div class="DivContentTitle"><fmt:message key="ChooseDrug.title"/></div>
                        </td>
                    </tr>
                    <tr>
                        <td>
                            <div class="DivContentSectionHead"><fmt:message key="ChooseDrug.section1Title"/></div>
                        </td>
                    </tr>
                    <tr>
                        <td>
                            <form name="RxSearchDrugForm" action="${pageContext.request.contextPath}/rx/searchDrug" method="post" focus="searchString" onsubmit="processData();">
                                <c:if test="${rxPopup}">
                                    <input type="hidden" name="rx2" value="true"/>
                                </c:if>

                                <input type="hidden" name="demographicNo" id="demographicNo" value="<carlos:encode value='<%= demoNo %>' context="htmlAttribute"/>"/>
                                <table>
                                    <tr>
                                        <td>
                                            <fmt:message key="ChooseDrug.searchAgain"/><br>
                                            <input type="text" id="searchString" name="searchString" size="16"
                                                       maxlength="16"/>
                                            <!--<input type="hidden" name="otcExcluded" value="true"/>OTC Excluded-->
                                        </td>
                                        <td width=100>
                                        </td>
                                        <td>
                                            <oscar:oscarPropertiesCheck property="drugref_route_search" value="on">
                                                <fmt:message key="SearchDrug.drugSearchRouteLabel"/><br>
                                                <% for (int j = 0; j < d_route.length; j++) { %>
                                                <input type=checkbox <%=selRoute[j]%> name=route<%=j%>
                                                       value="<%=d_route[j].trim()%>"><%=d_route[j].trim()%> &nbsp;</input>
                                                <% } %>
                                                <input type="hidden" name="searchRoute" id="searchRoute"/>
                                            </oscar:oscarPropertiesCheck>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan=3>
                                            <input type="submit" name="submit" class="ControlPushButton"
                                                   value="<fmt:message key="ChooseDrug.msgSearch"/>" />
                                            &nbsp;&nbsp;&nbsp;
                                            <input type=button class="ControlPushButton"
                                                   onclick="javascript:document.forms.RxSearchDrugForm.searchString.value='';document.forms.RxSearchDrugForm.searchString.focus();"
                                                   value="<fmt:message key="ChooseDrug.msgReset"/>"/>
                                            <c:if test="${not rxPopup}">
                                                <input type=button class="ControlPushButton"
                                                       onclick="javascript:customWarning();"
                                                       value="<fmt:message key="ChooseDrug.msgCustomDrug"/>"/>
                                            </c:if>

                                        </td>
                                    </tr>
                                </table>
                            </form>
                        </td>
                    </tr>
                    <tr>
                        <td>
                            <div class="DivContentSectionHead"><fmt:message key="ChooseDrug.section2Title"/></div>
                        </td>
                    </tr>
                    <tr>
                        <td>
                            <%
                                if (brand.size() > 0 || gen.size() > 0) {
                            %>
                            <table width="100%" border=0>
                                <tr>
                                    <td width="50%">
                                        <div class="LeftMargin"><fmt:message key="ChooseDrug.genericDrugBox"/></div>
                                    </td>
                                    <td width="50%">
                                        <div class="LeftMargin"><fmt:message key="ChooseDrug.brandDrugBox"/></div>
                                    </td>
                                </tr>
                                <tr>
                                    <td>
                                        <div class="ChooseDrugBox">
                                            <table width="100%" border=0>
                                                <%
                                                    boolean grey = false;
                                                    String bgColor = "WHITE";
                                                    for (i = 0; i < gen.size(); i++) {
                                                        bgColor = getColor(grey);
                                                        RxDrugData.MinDrug t = (RxDrugData.MinDrug) gen.get(i);
                                                %>
                                                <tr>
                                                    <td bgcolor="<%=bgColor%>">
                                                        <a href="<%= request.getContextPath() %>/rx/searchDrug?genericSearch=<carlos:encode value='<%= t.pKey %>' context="uriComponent"/>&amp;rx2=${rxPopup}&amp;demographicNo=<carlos:encode value='<%= demoNo %>' context="uriComponent"/>"
                                                           title="<%= SafeEncode.forHtmlAttribute(t.name) %>">
                                                            <%= SafeEncode.forHtmlContent(getMaxVal(t.name)) %>
                                                        </a>
                                                        <span>&nbsp;&nbsp;(<a
                                                                href="${pageContext.request.contextPath}/rx/drugInfo?GN=<carlos:encode value='<%= t.name %>' context="uriComponent"/>" onclick="ShowDrugInfoGN('<carlos:encode value='<%= t.name %>' context="javaScriptAttribute"/>'); return false;"><fmt:message key="ChooseDrug.msgInfo"/></a>)</span>
                                                    </td>
                                                </tr>
                                                <%
                                                        grey = !grey;
                                                    }%>
                                            </table>
                                        </div>
                                    </td>
                                    <td>
                                        <div class="ChooseDrugBox">
                                            <table width="100%" border=0>
                                                <%
                                                    for (i = 0; i < brand.size(); i++) {
                                                        bgColor = getColor(grey);
                                                        RxDrugData.MinDrug t = (RxDrugData.MinDrug) brand.get(i);
                                                        String brandName = t.name;
                                                %>
                                                <tr>
                                                    <td bgcolor="<%=bgColor%>">
                                                        <c:choose>
                                                            <c:when test="${rxPopup}">
                                                                <a href="javascript: void(0);"
                                                                   onclick="setDrugRx2('<carlos:encode value='<%= t.pKey %>' context="javaScriptAttribute"/>','<carlos:encode value='<%= brandName %>' context="javaScriptAttribute"/>')"><carlos:encode value='<%= brandName %>'/></a>
                                                            </c:when>
                                                            <c:otherwise>
                                                                <%-- Choosing stages the drug (a POST), so the name is a button styled as the link it was. --%>
                                                                <button type="button" class="ChooseDrugName"
                                                                        onclick="chooseDrug('<carlos:encode value='<%= brandName %>' context="javaScriptAttribute"/>','<carlos:encode value='<%= t.pKey %>' context="javaScriptAttribute"/>')"
                                                                        title="<carlos:encode value='<%= brandName %>' context="htmlAttribute"/>"><carlos:encode value='<%= brandName %>'/></button>
                                                            </c:otherwise>
                                                        </c:choose>
                                                            <span>&nbsp;&nbsp;(<a
                                                                    href="${pageContext.request.contextPath}/rx/drugInfo?BN=<carlos:encode value='<%= t.pKey %>' context="uriComponent"/>" onclick="ShowDrugInfoBN('<carlos:encode value='<%= t.pKey %>' context="javaScriptAttribute"/>'); return false;"><fmt:message key="ChooseDrug.msgInfo"/></a>)</span>
                                                    </td>
                                                </tr>
                                                <%
                                                        grey = !grey;
                                                    }%>
                                            </table>
                                        </div>
                                    </td>
                                </tr>
                            </table>
                            <%
                            } else if (!Boolean.TRUE.equals(request.getAttribute("rxSearchNotSubmitted"))) {
                            %>
                            <div class="LeftMargin">
                                <fmt:message key="ChooseDrug.msgSearchNoResults"/>
                            </div>
                            <%
                                }
                            %>
                            <br/>
                            <script language="javascript">
                                function customWarning() {
                                    if (confirm("${carlos:forJavaScript(customDrugWarning)}") == true) {
                                        chooseDrug('', '');
                                    }
                                }
                                // Choosing a drug (or a custom drug) stages a card, so it is a POST:
                                // rx/chooseDrug refuses GET, and CSRFGuard fills this form's token (#3908).
                                function chooseDrug(brandName, drugId) {
                                    var form = document.getElementById('chooseDrugForm');
                                    form.elements['BN'].value = brandName;
                                    form.elements['drugId'].value = drugId;
                                    form.submit();
                                }
                            </script>
                            <form id="chooseDrugForm" method="post" action="<%= request.getContextPath() %>/rx/chooseDrug" style="display:none;">
                                <input type="hidden" name="BN" value=""/>
                                <input type="hidden" name="drugId" value=""/>
                                <input type="hidden" name="demographicNo" value="<carlos:encode value='<%= demoNo %>' context="htmlAttribute"/>"/>
                            </form>
                            <div class="LeftMargin">
                                <c:if test="${not rxPopup}">
                                    <a href="javascript:customWarning();">
                                        <fmt:message key="ChooseDrug.msgDrugNotFound"/>
                                    </a>
                                </c:if>
                            </div>
                        </td>
                    </tr>
                    <tr>
                        <td>
                            <div class="ChooseDrugBox">
                                <table width="100%" border=0>
                                    <%
                                        boolean grey2 = false;
                                        String bgColor = "WHITE";
                                        for (i = 0; i < afhcClass.size(); i++) {
                                            bgColor = getColor(grey2);
                                            RxDrugData.MinDrug t = (RxDrugData.MinDrug) afhcClass.get(i);
                                    %>
                                    <tr>
                                        <td bgcolor="<%=bgColor%>">
                                            <a href="<%= request.getContextPath() %>/rx/searchDrug?genericSearch=<carlos:encode value='<%= t.pKey %>' context="uriComponent"/>&amp;rx2=${rxPopup}&amp;demographicNo=<carlos:encode value='<%= demoNo %>' context="uriComponent"/>">
                                                <%= SafeEncode.forHtmlContent(t.name) %>
                                            </a>
                                            <span>&nbsp;&nbsp;(<a
                                                    href="${pageContext.request.contextPath}/rx/drugInfo?BN=<carlos:encode value='<%= t.pKey %>' context="uriComponent"/>" onclick="ShowDrugInfo('<carlos:encode value='<%= t.pKey %>' context="javaScriptAttribute"/>'); return false;"><fmt:message key="ChooseDrug.msgInfo"/></a>)</span>
                                        </td>
                                    </tr>
                                    <%
                                            grey2 = !grey2;
                                        } %>
                                </table>
                            </div>
                        </td>
                    </tr>
                    <!----End new rows here-->
                    <tr height="100%">
                        <td>
                        </td>
                    </tr>
                </table>
            </td>
        </tr>
        <tr>
            <td height="0%" style="border-bottom:2px solid #A9A9A9; border-top:2px solid #A9A9A9; "></td>
            <td height="0%" style="border-bottom:2px solid #A9A9A9; border-top:2px solid #A9A9A9; "></td>
        </tr>
        <tr>
            <td width="100%" height="0%" colspan="2">&nbsp;</td>
        </tr>
        <tr>
            <td width="100%" height="0%" style="padding: 5" bgcolor="#DCDCDC" colspan="2"></td>
        </tr>
    </table>



    </body>

</html>
<%!

    String getColor(boolean t) {
        String bgColor = "";
        if (t) {
            bgColor = "#F5F5F5";
        } else {
            bgColor = "WHITE";
        }
        return bgColor;
    }

    String getMaxVal(String name) {
        if (name.length() > 47) {
            name = name.substring(0, 47) + "...";
        }
        return name;
    }
%>
