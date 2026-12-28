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
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_edoc" rights="w" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_edoc");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>

<!-- /** No SWF Object Multiple File Upload
* @version 1.1.1
* @compatibility Chrome 1, FireFox 3+, Internet Explorer 5+, Opera 8+, Safari 3+
* @author Andrea Giammarchi
* @blog webreflection.blogspot.com
* @license Mit Style License
*/
-->
<%@page import="io.github.carlos_emr.carlos.providers.data.*,java.util.*,io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData,io.github.carlos_emr.carlos.utility.SpringUtils,io.github.carlos_emr.carlos.commn.dao.QueueDao" %>
<%@ page import="io.github.carlos_emr.carlos.providers.data.ProviderData" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<!DOCTYPE HTML PUBLIC "-//W3C//DTD HTML 4.01 Transitional//EN"
"http://www.w3.org/TR/html4/loose.dtd">

<html>
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="inboxmanager.document.title"/></title>
    <!-- Prototype.js/Scriptaculous removed — using vanilla JS (Phase 1c migration) -->
    <link rel="stylesheet" type="text/css" href="<%= request.getContextPath() %>/share/css/OscarStandardLayout.css"/>
    <link rel="stylesheet" type="text/css" href="<%= request.getContextPath() %>/css/fontawesome-all.min.css"/>

    <%
        QueueDao queueDao = (QueueDao) SpringUtils.getBean(QueueDao.class);
        List<Hashtable> queues = queueDao.getQueues();
        List providers = ProviderData.getProviderList();
        String queueIdStr = (String) request.getSession().getAttribute("preferredQueue");
        int queueId = 1;
        if (queueIdStr != null) {
            queueIdStr = queueIdStr.trim();
            queueId = Integer.parseInt(queueIdStr);
        }
        String provider = CommonLabResultData.NOT_ASSIGNED_PROVIDER_NO;
        //String providers ="";//(String) session.getAttribute("user");
    %>

    <style type="text/css">
        * {
            font-family: Verdana, Tahoma, Arial, sans-serif;
            font-size: 10pt;
            font-weight: normal;
        }

        img {
            border: 0;
        }

        body {
            text-align: center;
        }

        h1 {
            font-size: 12pt;
        }

        h2 {
            margin-top: 32px;
            font-size: 8pt;
            font-weight: bold;
        }

        h3 {
            font-size: 8pt;
        }

        div.form {
            text-align: left;
            margin: auto;
            width: 246px !important;
            width: 242px;
            min-height: 180px; /* grows with the warnings, which the button below must not cover */
            position: relative;
            border: 1px solid #999;
        }

        input.submit {
            font-family: Verdana, Tahoma, Arial, sans-serif;
            font-size: 10pt;
            width: 248px !important;
            width: 242px;
            border: 1px solid #999;
            margin: -1px 0 0 -1px;
            position: absolute;
            top: 100%;
            left: 0;
            cursor: pointer;
        }
    </style>
    <script type="text/javascript" src="<%= request.getContextPath() %>/share/javascript/noswfupload.js"></script>

    <script type="text/javascript">

        // add dedicated css
        noswfupload.css("<%= request.getContextPath() %>/share/css/noswfupload.css", "<%= request.getContextPath() %>/share/css/noswfupload-icons.css");
        var upload_url;//global to attached providers no and queue no.

        onload = function () {
            var
                // the input type file to wrap
                input = document.getElementsByName("filedata")[0],

                // the submit button
                submit = document.getElementById("noswfuploadSubmit"),

                // the form
                form = document.getElementById("noswfupload_form"),

                // the form action to use with noswfupload
                //url     = form.getAttribute("action") || form.action,

                // noswfupload wrap Object
                wrap;

            upload_url = form.getAttribute("action") || form.action;
            // if we do not need the form ...
            // move inputs outside the form since we do not need it
            with (form.parentNode) {
                appendChild(input);
                appendChild(submit);
            }
            ;

            // remove the form
            form.parentNode.removeChild(form);

            // Client-side ceiling, kept equal to the server's. 50 MB is the single
            // number shared by nginx client_max_body_size, ModSecurity
            // SecRequestBodyLimit, Tomcat maxPostSize and struts.multipart.maxSize.
            // This used to read 10024 * 10024 (~100 MB, and the comment claimed
            // 1 MB), so a 60 MB scan was accepted here and only rejected after the
            // whole upload had been sent.
            wrap = noswfupload.wrap(input, 50 * 1024 * 1024);

            // form and input are useless now (remove references)
            form = input = null;

            // assign event to the submit button
            noswfupload.event.add(submit, "click", function (e) {
                wrap.url = upload_url;
                // only if there is at least a file to upload
                if (wrap.files.length) {
                    submit.setAttribute("disabled", "disabled");
                    wrap.upload(
                        // it is possible to declare events directly here
                        // via Object
                        // {onload:function(){ ... }, onerror:function(){ ... }, etc ...}
                        // these callbacks will be injected in the wrap object
                        // In this case events are implemented manually
                    );
                } else
                    noswfupload.text(wrap.dom.info, "No files selected");

                submit.blur();

                // block native events
                return noswfupload.event.stop(e);
            });

            // set wrap object properties and methods (events)

            // url to upload files
            wrap.url = upload_url;

            // accepted file types (filter)
            // wrap.fileType = "Images (*.jpg, *.jpeg, *.png, *.gif, *.bmp)";
            wrap.fileType = "PDF (*.pdf, *.PDF)";
            // fileType could contain whatever text but filter checks *.{extension} if present

            // handlers
            wrap.onerror = function (msg) {
                noswfupload.text(this.dom.info, "WARNING: Unable to upload " + this.file.fileName + "(" + msg + ")");
            };

            // instantly vefore files are sent
            wrap.onloadstart = function () {

                // we need to show progress bars and disable input file (no choice during upload)
                this.show(0);

                // write something in the span info
                noswfupload.text(this.dom.info, "Preparing for upload ... ");
            };

            // event called during progress. It could be the real one, if browser supports it, or a simulated one.
            wrap.onprogress = function (rpe, xhr) {

                // percent for each bar
                this.show((this.sent + rpe.loaded) * 100 / this.total, rpe.loaded * 100 / rpe.total);

                // info to show during upload
                noswfupload.text(this.dom.info, "Uploading: " + this.file.fileName);

                // fileSize is -1 only if browser does not support file info access
                // this if splits recent browsers from others
                if (this.file.fileSize !== -1) {

                    // simulation property indicates when the progress event is fake
                    if (rpe.simulation)
                        // in this case sent data is fake but we still have the total so we could show something
                        noswfupload.text(this.dom.info,
                            "Uploading: " + this.file.fileName,
                            "Total Sent: " + noswfupload.size(this.sent + rpe.loaded) + " of " + noswfupload.size(this.total)
                        );
                    else
                        // this is the best case scenario, every information is valid
                        noswfupload.text(this.dom.info,
                            "Uploading: " + this.file.fileName,
                            "Sent: " + noswfupload.size(rpe.loaded) + " of " + noswfupload.size(rpe.total),
                            "Total Sent: " + noswfupload.size(this.sent + rpe.loaded) + " of " + noswfupload.size(this.total)
                        );
                } else
                    // if fileSIze is -1 browser is using an iframe because it does not support
                    // files sent via Ajax (XMLHttpRequest)
                    // We can still show some information
                    noswfupload.text(this.dom.info,
                        "Uploading: " + this.file.fileName,
                        "Sent: " + (this.sent / 100) + " out of " + (this.total / 100)
                    );
            };

            function uploadWarning(file, msg) {
                return "WARNING: Unable to upload " + file.fileName + "(" + msg + ")";
            }

            // generated if there is something wrong during upload
            wrap.onerror = function (msg) {
                // just inform the user something was wrong; the files after this one are still sent
                noswfupload.text(this.dom.info, uploadWarning(this.file, msg));
            };

            // generated when every file has been tried (one or more, it does not matter)
            wrap.onload = function (rpe, xhr) {
                var self = this,
                    failedFiles = this.failed.map(function (failure) { return failure.file; }),
                    warnings = this.failed.map(function (failure) { return uploadWarning(failure.file, failure.message); });
                // just show everything is fine ...
                if (!warnings.length)
                    noswfupload.text(this.dom.info, "Upload complete");

                // ... and after a second reset the component
                setTimeout(function () {
                    // Only a file that failed stays in the list, to be sent again or removed: a stored one that
                    // stayed there would be stored twice.
                    self.files.filter(function (file) {
                        return failedFiles.indexOf(file) === -1;
                    }).forEach(function (file) {
                        file.remove();
                    });
                    self.hide();    // hide progress bars and enable input file

                    noswfupload.text.apply(null, [self.dom.info].concat(warnings.length ? warnings : ""));

                    // enable again the submit button/element
                    submit.removeAttribute("disabled");
                }, 1000);
            };

        };

        function changeProviderAndQueue() {
            // Option values come from stored queue ids and provider numbers: URI-encode them so a
            // value cannot add or replace query parameters (issue #3057).
            upload_url = "<%=request.getContextPath()%>/documentManager/addEditDocument?method=html5MultiUpload&queue="
                + encodeURIComponent(document.getElementById('queue').value)
                + "&providers=" + encodeURIComponent(document.getElementById('provider').value);
        }

        function addProviderToPost(ele) {
            document.getElementById('provider').value = ele.options[ele.selectedIndex].value;
            changeProviderAndQueue();
        }

        function addQueueToPost(ele) {
            document.getElementById('queue').value = ele.options[ele.selectedIndex].value;
            changeProviderAndQueue();
        }
    </script>
    <style type="text/css">
        div.maindiv {
            background-color: #f2f7ff;
            border: 1px solid #acb3f5;
            height: 390px;
        }

        .noswfupload {
            background-color: #f2f7ff;
        }

        div.maindivheading {
            font-family: Verdana, Tahoma, Arial, sans-serif;
            background-color: #acb3f5;
            font-size: 14px;
        }

        label.labels {
            float: left;
            clear: left;
            width: 160px;
        }

        .fields {
            font-family: Verdana, Tahoma, Arial, sans-serif;
            font-size: 10pt;
        }


    </style>
</head>
<body>
<div class="maindiv">
    <div class="maindivheading">
        &nbsp;&nbsp;&nbsp; <fmt:message key="inboxmanager.document.addMultipleDocuments"/>
    </div>
    <div>
        <input type="hidden" id="queue" value="<%=queueId%>"/>
        <input type="hidden" id="provider" value="<carlos:encode value='<%= provider %>' context="htmlAttribute"/>"/>
        <%-- Issue #3057 (#2656): queue names and provider names are stored text; encode them as
             documentUploader.jsp does for the same selects. --%>
        <label for="queueDrop" class="fields">Send to Queue:</label>
        <select onchange="javascript:addQueueToPost(this);" id="queueDrop" name="queueDrop">

            <%
                for (Hashtable ht : queues) {
                    int id = (Integer) ht.get("id");
                    String qName = (String) ht.get("queue");
            %>
            <option value="<%=id%>" <%=((id == queueId) ? " selected" : "")%>><carlos:encode value='<%= qName %>' context="html"/>
            </option>
            <%}%>
        </select>
        <br/>
        <label for="providerDrop" class="fields">Send to Provider:</label>
        <select onchange="javascript:addProviderToPost(this);" id="providerDrop" name="providerDrop">
            <option value="<%= CommonLabResultData.NOT_ASSIGNED_PROVIDER_NO %>" selected>None</option>
            <%
                for (int i = 0; i < providers.size(); i++) {
                    Map h = (Map) providers.get(i);
                    String optionProviderNo = (String) h.get("providerNo");
            %>
            <option value="<carlos:encode value='<%= optionProviderNo %>' context="htmlAttribute"/>" <%= (provider.equals(optionProviderNo) ? " selected" : "")%>><carlos:encode value='<%= (String) h.get("lastName") %>' context="html"/> <carlos:encode value='<%= (String) h.get("firstName") %>' context="html"/>
            </option>
            <%}%>
        </select>
    </div>
    <div class="form">
        <form id="noswfupload_form" method="post"
              action="<%=request.getContextPath()%>/documentManager/addEditDocument?method=html5MultiUpload&queue=<%=queueId%>&providers=<carlos:encode value='<%= provider %>' context="uriComponent"/>"
              enctype="multipart/form-data">
            <div>
                <input type="file" name="filedata"/>
                <input id="noswfuploadSubmit" class="submit" type="submit" value="Upload File"/>
            </div>
        </form>
    </div>
</div>

</body>

</html>
