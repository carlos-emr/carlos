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

<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>

<fmt:setBundle basename="oscarResources"/>
<%@ taglib uri="/WEB-INF/oscar-tag.tld" prefix="oscar" %>
<%@ page import="java.io.*, jakarta.servlet.http.HttpServletResponse, io.github.carlos_emr.carlos.lab.ca.all.util.KeyPairGen" %>
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%
    String roleName$ = (String) session.getAttribute("userrole") + ","
            + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_admin" rights="w" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_admin");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
    String name = request.getParameter("name");
    if (name != null && !"POST".equals(request.getMethod())) {
        response.setHeader("Allow", "POST");
        response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        return;
    }
    String type = request.getParameter("type");
    if (type != null && type.equals("OTHER"))
        type = request.getParameter("otherType");

    String message = null;
    String failDisplay = "none";

    String error = "false";

    if (name != null && !name.matches("^[a-zA-Z0-9._-]+$")) {
        error = "true";
        message = "Failed: Service name contains invalid characters. Only letters, numbers, periods, hyphens and underscores are allowed.";
        name = null;
    }

    if (name != null) {
        if (name.equals("oscar")) {
            if (KeyPairGen.checkName(name)) {
                message = "Failed: The oscar key pair has already been created";
                error = "true";
            } else if ("success".equals(KeyPairGen.createKeys(name, null))) {
                // Null-safe: createKeys answers null when it cannot generate or store the pair.
                message = "CARLOS key pair created successfully";
            } else {
                message = "Failed: Could not create the oscar key pair";
                error = "true";
            }
        } else {
            if (KeyPairGen.checkName(name)) {
                message = "Failed: Key pair has already been created for the service '" + name + "'";
                error = "true";
            } else {
                // createClientKeys stores nothing unless the CARLOS key exists. A stored client key
                // takes its service name, so a failed attempt could not be retried (#6009).
                KeyPairGen.ClientKeys keys = KeyPairGen.createClientKeys(name, type);

                if (keys.status() == KeyPairGen.ClientKeyStatus.CARLOS_KEY_MISSING) {
                    message = "Failed: The CARLOS key pair has not been created yet. Create it first with the"
                            + " service name 'oscar', then create the key pair for '" + name + "' again";
                    error = "true";
                } else if (keys.status() != KeyPairGen.ClientKeyStatus.CREATED) {
                    // An unreadable or blank CARLOS key, or a failed save: the log says which.
                    message = "Failed: Could not create key pair. The server log records the cause";
                    error = "true";
                } else {
                    String clientKey = keys.clientPrivateKey();
                    String oscarKey = keys.carlosPublicKey();

                    // The section titles are the key file format lab upload clients read: keep them.
                    String keyPairOut = "-------- Service Name --------\n" + name + "\n------------------------------\n" +
                            "----- Client Private Key -----\n" + clientKey + "\n------------------------------\n" +
                            "------ Oscar Public Key ------\n" + oscarKey + "\n------------------------------";
                    response.setContentType("text/plain");
                    response.setHeader("X-Content-Type-Options", "nosniff");
                    response.setContentLength(keyPairOut.length());
                    response.setHeader("Content-Disposition", "attachment; filename=keyPair.key");
                    ServletOutputStream output = null;

                    try {
                        output = response.getOutputStream();
                        output.print(keyPairOut);
                        output.flush();
                    } catch (IOException e) {
                        message = "Failed: Could not save key pair";
                        error = "true";
                    } finally {
                        if (output != null) {
                            try {
                                output.close();
                            } catch (IOException e) {
                                message = "Failed: Could not close output stream";
                                error = "true";
                            }
                        }
                    }
                    if (!"true".equals(error)) {
                        return;
                    }
                }
            }
        }
    }

    if (message != null) {
        failDisplay = "block";
    }
%>
<!DOCTYPE HTML PUBLIC "-//W3C//DTD HTML 4.01 Transitional//EN" "http://www.w3.org/TR/html4/loose.dtd">
<html>
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
    <title>CARLOS - Key Pair Creation</title>
    <link rel="stylesheet" type="text/css" href="<%=request.getContextPath()%>/share/css/OscarStandardLayout.css">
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
<form method='POST' action=''>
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
                            <div id="fail" style="display:<%= failDisplay %>;">
                                <%
                                    if (message != null) {
                                        if (error.equals("false")) {
                                %>
                                        <carlos:encode value='<%= message %>' context="forHtml"/>
                                <%
                                        } else {
                                %>
                                    <span style="color: red;"><carlos:encode value='<%= message %>' context="html"/></span>
                                <%
                                        }
                                    }
                                    // reset the message after it has been used
                                    message = null;
                                %>
                            </div>
                        </td>
                        <td>&nbsp;</td>
                        <td style="text-align: right"><a
                                href="<%=request.getContextPath()%>/encounter/ViewAbout" target="_blank" rel="noopener"><fmt:message key="global.about"/></a> | <a
                                href="<%=request.getContextPath()%>/encounter/ViewLicense" target="_blank" rel="noopener"><fmt:message key="global.license"/></a></td>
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
