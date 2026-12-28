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

<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>

<%@ page import="io.github.carlos_emr.carlos.providers.data.*" %>
<%@ page import="io.github.carlos_emr.carlos.providers.data.ProviderColourUpdater" %>


<%
    if (session.getAttribute("user") == null)
        response.sendRedirect(request.getContextPath() + "/logout.htm");
    String curUser_no = (String) session.getAttribute("user");

%>
<!DOCTYPE HTML PUBLIC "-//W3C//DTD HTML 4.01 Transitional//EN"
"http://www.w3.org/TR/html4/loose.dtd">

<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
        <base href="<%= io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlAttribute(request.getContextPath() + "/") %>">
        <title><fmt:message key="provider.setColour.title"/></title>

        <link rel="stylesheet" type="text/css"
              href="<%= request.getContextPath() %>/encounter/encounterStyles.css">
        <script type="text/javascript" src="<%= request.getContextPath() %>/share/javascript/carlos-colour-picker.js"></script>
        <script type="text/javascript">
            document.addEventListener('DOMContentLoaded', function () {
                CarlosColourPicker.bind({
                    swatch: document.getElementById('colourSwatch'),
                    field: document.getElementById('colour'),
                    preview: document.getElementById('cdisp'),
                    fallbackSwatch: '#ffffff',
                    fallbackPreview: ''
                });
            });
        </script>

    </head>

    <body class="BodyStyle" vlink="#0000FF">

    <table class="MainTable" id="scrollNumber1" name="encounterTable">
        <tr class="MainTableTopRow">
            <td class="MainTableTopRowLeftColumn"><fmt:message key="provider.setColour.msgPrefs"/></td>
            <td style="color: white" class="MainTableTopRowRightColumn"><fmt:message key="provider.setColour.msgProviderColour"/></td>
        </tr>
        <tr>
            <td class="MainTableLeftColumn">&nbsp;</td>
            <td class="MainTableRightColumn">
                <%
                    ProviderColourUpdater colourUpdater = new ProviderColourUpdater(curUser_no);
                    String colour = colourUpdater.getColour();

                    if (request.getAttribute("status") == null) {

                %>
                <form action="${pageContext.request.contextPath}/setProviderColour" method="post">
                <input type="hidden" name="colour" id="colour" value="<carlos:encode value='<%= colour %>' context="htmlAttribute"/>"/>
                <label for="colourSwatch"><fmt:message key="provider.setColour.msgEdit"/></label>
                <input type="color" id="colourSwatch" aria-label="<fmt:message key="provider.setColour.msgProviderColour"/>"/>
                <p><fmt:message key="provider.setColour.msgSatus"/>
                <div id='cdisp' style='width: 33%'>&nbsp;</div>
                </p>
                <p><input type="submit"
                          value="<fmt:message key="provider.setColour.btnSubmit"/>"/>
                    </form> <%
               }
               else if( ((String)request.getAttribute("status")).equals("complete") ) {
            %>
                        <fmt:message key="provider.setColour.msgSuccess"/> <br>

                            <%
               }
            %>
            </td>
        </tr>
        <tr>
            <td class="MainTableBottomRowLeftColumn"></td>
            <td class="MainTableBottomRowRightColumn"></td>
        </tr>
    </table>
    </body>
</html>
