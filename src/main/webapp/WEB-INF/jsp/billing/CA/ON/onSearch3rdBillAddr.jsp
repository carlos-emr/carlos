<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
    Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.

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

    CARLOS EMR Project
    https://github.com/carlos-emr/carlos
--%>
<%-- The window in which a bill picks an address of the bill-to address book. --%>
<%@ page errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <script type="text/javascript" src="${pageContext.request.contextPath}/js/global.js"></script>
        <title>Add/Edit 3rd Bill Address</title>
        <link rel="stylesheet" type="text/css" href="billingON.css"/>
        <script language="JavaScript">

            function setfocus() {
                this.focus();
                document.forms[0].keyword.focus();
                document.forms[0].keyword.select();
            }

            function setOpenerProperty(path, value) {
                var tokens = path.match(/[^.\[\]'"]+/g);
                if (!tokens || tokens.length === 0) return;
                var obj = opener;
                for (var i = 0; i < tokens.length - 1; i++) {
                    if (obj == null) return;
                    obj = obj[tokens[i]];
                }
                if (obj != null) obj[tokens[tokens.length - 1]] = value;
            }

            // Writes the address into the field of the bill that opened this window.
            function pickAddress(data) {
                if (opener.updateElement != undefined) {
                    opener.updateElement('<carlos:encode value="${searchAddrModel.param}" context="javaScriptBlock"/>', data);
                } else {
                    setOpenerProperty('<carlos:encode value="${searchAddrModel.param}" context="javaScriptBlock"/>', data);
                }

                self.close();
            }
        </script>
    </head>
    <body bgcolor="white" bgproperties="fixed" onload="setfocus()" topmargin="0" leftmargin="0" rightmargin="0">

    <form method="post" name="titlesearch" action="${pageContext.request.contextPath}/billing/CA/ON/ViewOnSearch3rdBillAddr">
        <table border="0" cellpadding="1" cellspacing="0" width="100%" class="myDarkGreen">
            <tr>
                <td class="searchTitle" colspan="4"><font color="white">Search
                    Address</font></td>
            </tr>
            <tr class="myYellow">
                <td class="blueText" width="10%" nowrap><input type="radio"
                                                               name="search_mode" value="search_name" checked> Name
                </td>
                <td class="blueText" nowrap><input type="radio"
                                                   name="search_mode" value="postcode"> Postcode
                </td>
                <td class="blueText" nowrap><input type="radio"
                                                   name="search_mode" value="telephone"> Tel.
                </td>
                <td valign="middle" rowspan="2" align="left"><input type="text"
                                                                    name="keyword" value="" size="17" maxlength="100">
                    <input type="submit" value='Search'>
                </td>
            </tr>
        </table>
        <input type='hidden' name='param'
               value="<carlos:encode value='${searchAddrModel.param}' context='htmlAttribute'/>">
        <c:if test="${searchAddrModel.keyword != null}">
        <table width="95%" border="0">
            <tr>
                <td align="left">Results based on keyword(s): <carlos:encode value='${searchAddrModel.keyword}' context='html'/>
                </td>
            </tr>
        </table>
        </c:if>
    </form>
    <center>
        <table width="100%" border="0" cellpadding="0" cellspacing="2" class="myYellow">
            <tr class="title">
                <th width="20%">Attention</th>
                <th width="20%">Company name</th>
                <th width="25%">Address</th>
                <th width="10%">City</th>
                <th width="10%">Postcode</th>
                <th>Phone</th>
                <!--  >th width="20%">Fax</b></th-->
            </tr>

            <c:forEach var="addr" items="${searchAddrModel.addresses}" varStatus="ctr">
                <c:set var="bgColor" value="${ctr.index % 2 == 0 ? '#EEEEFF' : 'ivory'}"/>
                <tr align="center" bgcolor="${bgColor}"
                    onMouseOver="this.style.cursor='pointer';this.style.backgroundColor='pink';"
                    onMouseout="this.style.backgroundColor='<carlos:encode value="${bgColor}" context="javaScriptAttribute"/>';"
                    onClick="pickAddress('<carlos:encode value='${addr.billTo}' context='javaScriptAttribute'/>');">
                    <td><carlos:encode value='${addr.attention}' context='html'/>
                    </td>
                    <td><carlos:encode value='${addr.companyName}' context='html'/>
                    </td>
                    <td><carlos:encode value='${addr.address}' context='html'/>
                    </td>
                    <td><carlos:encode value='${addr.city}' context='html'/>
                    </td>
                    <td><carlos:encode value='${addr.postcode}' context='html'/>
                    </td>
                    <td><carlos:encode value='${addr.telephone}' context='html'/>
                    </td>
                </tr>
            </c:forEach>
        </table>

        <c:if test="${searchAddrModel.keyword != null && empty searchAddrModel.addresses}"><fmt:message key="demographic.search.noResultsWereFound"/></c:if>

        <form method="post" name="nextform" action="${pageContext.request.contextPath}/billing/CA/ON/ViewOnSearch3rdBillAddr">
            <input type="hidden" name="param" value="<carlos:encode value='${searchAddrModel.param}' context='htmlAttribute'/>">
            <input type="hidden" name="keyword" value="<carlos:encode value='${searchAddrModel.keyword}' context='htmlAttribute'/>">
            <input type="hidden" name="search_mode" value="<carlos:encode value='${searchAddrModel.searchMode}' context='htmlAttribute'/>">
            <c:if test="${searchAddrModel.previousOffset != null}">
                <button type="submit" class="mbttn" name="limit1" value="${searchAddrModel.previousOffset}"><fmt:message key="demographic.demographicsearch2apptresults.btnPrevPage"/></button>
            </c:if>
            <c:if test="${searchAddrModel.nextOffset != null}">
                <button type="submit" class="mbttn" name="limit1" value="${searchAddrModel.nextOffset}"><fmt:message key="demographic.demographicsearch2apptresults.btnNextPage"/></button>
            </c:if>
        </form>
        <br>
        <form method="post" action="${pageContext.request.contextPath}/billing/CA/ON/OnAddEdit3rdAddr"
              style="display:inline">
            <button type="submit" class="link-button"
                    style="background:none;border:none;color:#0066cc;text-decoration:underline;cursor:pointer;padding:0;font:inherit;">
                Add/Edit Address
            </button>
        </form></center>
    </body>
</html>
