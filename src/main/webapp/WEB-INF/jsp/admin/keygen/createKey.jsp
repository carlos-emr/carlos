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

<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="/WEB-INF/oscar-tag.tld" prefix="oscar" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<!DOCTYPE HTML PUBLIC "-//W3C//DTD HTML 4.01 Transitional//EN" "http://www.w3.org/TR/html4/loose.dtd">
<html>
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <script type="text/javascript" src="${pageContext.request.contextPath}/js/global.js"></script>
    <title>CARLOS - Key Pair Creation</title>
    <link rel="stylesheet" type="text/css" href="${pageContext.request.contextPath}/share/css/OscarStandardLayout.css">
    <script type="text/javascript">
        function selectOther() {
            if (document.getElementById('selection').value == "OTHER")
                document.getElementById('OTHER').style.visibility = "visible";
            else
                document.getElementById('OTHER').style.visibility = "hidden";
        }

        function checkInput() {

            if (document.getElementById('name').value == "") {
                alert("Please enter a service name");
                return false;
            } else if (document.getElementById('selection').value == "OTHER" && document.getElementById('otherType').value == "") {
                alert("Please specify the other message type");
                return false;
            }
            document.getElementById('success').style.display = "block";
            document.getElementById('fail').style.display = "none";
            return true;
        }
    </script>
</head>
<body>
<form method="POST" action="${pageContext.request.contextPath}/admin/ViewKeygenCreateKey">
    <table align="center" class="MainTable">
        <tr class="MainTableTopRow">
            <td class="MainTableTopRowLeftColumn" width="175">Key Pair
                Creation
            </td>
            <td class="MainTableTopRowRightColumn">
                <table class="TopStatusBar">
                    <tr>
                        <td>
                            <div id="success" style="display: none;">Key pair created
                                successfully
                            </div>
                            <div id="fail" style="display:${empty message ? 'none' : 'block'};">
                                <c:choose>
                                    <c:when test="${failed}">
                                        <span style="color: red;"><carlos:encode value='${message}'/></span>
                                    </c:when>
                                    <c:otherwise><carlos:encode value='${message}'/></c:otherwise>
                                </c:choose>
                            </div>
                        </td>
                        <td>&nbsp;</td>
                        <td style="text-align: right"><a
                                href="${pageContext.request.contextPath}/encounter/ViewAbout" target="_blank" rel="noopener"><fmt:message key="global.about"/></a> | <a
                                href="${pageContext.request.contextPath}/encounter/ViewLicense" target="_blank" rel="noopener"><fmt:message key="global.license"/></a></td>
                    </tr>
                </table>
            </td>
        </tr>
        <tr>
            <td><input type="submit" value="Create Key Pair"
                       onclick="return checkInput()"></td>
            <td>
                <table>
                    <tr>
                        <td><label for="name">Your service name:</label></td>
                        <td><input type="text" id="name" name="name"></td>
                    </tr>
                    <tr>
                        <td><label for="selection">Lab type:</label></td>
                        <td><select name="type" id="selection" onClick="selectOther()">
                            <option value="ALPHA">ALPHA</option>
                            <option value="CML">CML</option>
                            <option value="EPSILON">EPSILON/MHL</option>

                            <option value="PATHL7"
                                    <oscar:oscarPropertiesCheck property="PATHNET_LABS" value="yes">
                                        selected
                                    </oscar:oscarPropertiesCheck>>EXCELLERIS
                            </option>

                            <option value="GDML">GDML</option>
                            <option value="HHSEMR">HHSEMR</option>
                            <option value="HRMXML">HRM XML</option>
                            <option value="IHA">IHA</option>
                            <option value="IHAPOI">IHAPOI</option>
                            <option value="MDS">MDS/Lifelabs</option>
                            <!-- <option value="HL7">HL7</option> -->
                            <option value="SIOUX">SIOUX</option>
                            <option value="Spire">Spire</option>
                            <option value="PDFDOC">PDFDOC</option>
                            <option value="BIOTEST">BioTest</option>
                            <option value="CLS">Calgary Lab Service (CLS)</option>
                            <option value="TRUENORTH">TRUENORTH</option>
                            <option value="OTHER">Other</option>
                        </select></td>
                    </tr>
                    <tr id="OTHER" style="visibility: hidden;">
                        <td><label for="otherType">Please specify the other message type:</label></td>
                        <td><input type="text" id="otherType" name="otherType"></td>
                    </tr>
                </table>
            </td>
        </tr>
    </table>
</form>
</body>
</html>
