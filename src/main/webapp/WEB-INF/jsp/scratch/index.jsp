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
<!DOCTYPE HTML>
<%@ page import="io.github.carlos_emr.carlos.scratch.ScratchData" %>
<%@ page import="java.util.Map" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.ScratchPadDao" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.ScratchPad" %>
<%@ page import="java.util.List" %>
<%@ page import="java.util.Date" %>
<%@ page import="io.github.carlos_emr.carlos.utility.DateUtils" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>



<%@ taglib uri="carlos" prefix="carlos" %>
<c:url var="scratchUrl" value="/Scratch"/>

<%
  String user_no = (String) request.getSession().getAttribute("user");
  String userfirstname = (String) request.getSession().getAttribute("userfirstname");
  String userlastname = (String) request.getSession().getAttribute("userlastname");

  ScratchData scratchData = new ScratchData();
  Map<String, String> hashtable = scratchData.getLatest(user_no);

  String text = "";
  String id = "0";
  
  if (hashtable != null){
      text = hashtable.get("text");
      id   = hashtable.get("id");
  }

  int pageSize = ScratchPadDao.DEFAULT_HISTORY_PAGE_SIZE;
  ScratchPadDao.ScratchPadHistoryPage initialVersionsPage = scratchData.getDateSummaryPage(user_no, 0, pageSize);
  boolean hasMoreVersions = initialVersionsPage.hasMore();
  List<ScratchPadDao.ScratchPadVersionSummary> dateIdList = initialVersionsPage.versions();
%>

<html lang="${pageContext.request.locale.language}">

<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
<title><fmt:message key="ScratchPad.title"/></title>

    <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>

    <script type="text/javascript">
        let dirty = false;
        let isSaving = false;
        let isLoadingVersions = false;
        let conflictBlocked = false;
        let saveUnconfirmed = false;
        let oversizedText = null;
        let lastSavedText = "";
        let nextVersionsOffset = null;
        const scratchSaveUrl = "${carlos:forJavaScript(scratchUrl)}";
        const utf8Encoder = typeof TextEncoder !== 'undefined' ? new TextEncoder() : null;

        function scratchDatasetValue(key, fallback) {
            const form = document.getElementById('scratch');
            const raw = form && form.dataset ? Number(form.dataset[key]) : NaN;
            return Number.isFinite(raw) && raw >= 0 ? raw : fallback;
        }

        function currentVersionsOffset() {
            if (nextVersionsOffset === null) {
                nextVersionsOffset = scratchDatasetValue('versionsOffset', 0);
            }
            return nextVersionsOffset;
        }

        function measureUtf8Bytes(value) {
            if (!value) return 0;
            const wireValue = value.replace(/\r?\n/g, '\r\n');
            return utf8Encoder ? utf8Encoder.encode(wireValue).length : wireValue.length;
        }

        function setDirty() {
            const currentValue = document.getElementById('thetext').value;
            const byteLen = measureUtf8Bytes(currentValue);
            const byteCounter = typeof document.querySelector === 'function'
                ? document.querySelector('#byteCounter') : null;
            if (byteCounter) {
                const maxScratchUtf8Bytes = scratchDatasetValue('maxBytes', 16777215);
                byteCounter.textContent = byteLen.toLocaleString() + ' / ' + maxScratchUtf8Bytes.toLocaleString() + ' bytes';
                byteCounter.style.color = byteLen > maxScratchUtf8Bytes ? '#b02a37' : '#666';
            }
            dirty = saveUnconfirmed || currentValue !== lastSavedText;
            document.getElementById('dirty').value = String(dirty);
            document.getElementById('savebutton').disabled = !dirty || isSaving || isLoadingVersions || conflictBlocked;
            const historyButton = document.getElementById('loadMoreVersions');
            if (historyButton) historyButton.disabled = isSaving || isLoadingVersions;
            if (dirty) document.getElementById('lastSavedTimestamp').textContent = 'Unsaved changes';
        }

        function fixHeightOfTheText() {
            const editor = document.getElementById('thetext');
            if (editor) editor.style.height = Math.max(200, window.innerHeight - editor.offsetTop - 80) + 'px';
        }
        window.addEventListener('resize', fixHeightOfTheText);
        window.addEventListener('beforeunload', function(event) {
            if (dirty || isSaving) {
                event.preventDefault();
                event.returnValue = '';
            }
        });
        window.setInterval(autoSave, 30000);

        function autoSave() {
            // Text that was too large to send is not tried again every 30 seconds;
            // an edit, Save or Retry tries again.
            if (dirty && !isSaving && !conflictBlocked
                    && document.getElementById('thetext').value !== oversizedText) checkScratch();
        }

        // The packaged web application firewall refuses a form post whose encoded
        // body is larger than its SecRequestBodyNoFilesLimit (data-max-request-bytes),
        // with an HTML 400 this page could only report as a failed save, and
        // autosave would then resend it every 30 seconds. Percent-encoding makes the
        // body up to several times the size of the text (line breaks, punctuation,
        // non-Latin letters), so the request limit is met long before the column's
        // (data-max-bytes). The body measured is the one sent, so only text the
        // firewall would refuse is refused here.
        function refuseOversizedSave(text) {
            oversizedText = text;
            showErrorMessage('This scratchpad is too large to save. Your unsaved text has been kept; shorten it, or move part of it into a document, then save again.');
        }

        function checkScratch() {
            if (isSaving || isLoadingVersions || conflictBlocked) return;
            const form = document.getElementById('scratch');
            const submittedText = document.getElementById('thetext').value;
            const submittedId = Number(document.getElementById('curr_id').value);
            // The body as it goes on the wire: jQuery.ajax sends each %20 of a form
            // post as "+", so that is done here and its own rewrite finds none left.
            // Every character is then ASCII: the length is the size in bytes.
            const body = $(form).serialize().replace(/%20/g, '+');
            if (body.length > scratchDatasetValue('maxRequestBytes', 16777216)) {
                refuseOversizedSave(submittedText);
                return;
            }
            oversizedText = null;
            isSaving = true;
            setDirty();
            document.getElementById('saveError').hidden = true;
            $.ajax({
                url: scratchSaveUrl,
                type: 'POST',
                data: body,
                timeout: 30000,
                dataType: 'json',
                success: function(result) {
                    isSaving = false;
                    // HTML form serialization uses CRLF, while textarea.value uses LF.
                    // Normalize only line endings; plus signs, percent escapes, entities
                    // and leading/trailing whitespace remain literal user text.
                    const savedText = result && typeof result.text === 'string'
                        ? result.text.replace(/\r\n?/g, '\n') : null;
                    if (!result || result.success !== true || !/^[1-9]\d*$/.test(String(result.id))
                            || Number(result.id) < submittedId || savedText !== submittedText) {
                        showErrorMessage('The server did not confirm this save. Your unsaved text has been kept; please retry.');
                        return;
                    }
                    document.getElementById('curr_id').value = result.id;
                    lastSavedText = savedText;
                    saveUnconfirmed = false;
                    setDirty();
                    if (!dirty) {
                        document.getElementById('lastSavedTimestamp').textContent = 'Last saved: ' + new Date().toLocaleString();
                    }
                    const versions = document.getElementById('scratchVersions');
                    if (!Array.from(versions.options).some(option => option.value === String(result.id))) {
                        versions.add(new Option(new Date().toLocaleString(), result.id), 1);
                        nextVersionsOffset = currentVersionsOffset() + 1;
                    }
                    try {
                        if (window.opener && !window.opener.closed
                                && typeof window.opener.callRefreshTabAlerts === 'function') {
                            window.opener.callRefreshTabAlerts('oscar_scratch');
                        }
                    } catch (error) {
                        // The schedule may have closed or navigated; the save itself succeeded.
                        console.warn('Could not refresh the schedule scratchpad indicator');
                    }
                },
                error: function(xhr, status) {
                    isSaving = false;
                    conflictBlocked = xhr.status === 409;
                    if (conflictBlocked) {
                        showErrorMessage('Another window changed this scratchpad. Your unsaved text is still below. Open the current scratchpad, compare both notes, and copy over the changes you want to keep. This window will not overwrite the newer version.');
                    } else if (xhr.status === 413) {
                        // nginx's client_max_body_size, if an operator lowered it.
                        refuseOversizedSave(submittedText);
                    } else if (xhr.status === 400 && xhr.responseJSON && xhr.responseJSON.message) {
                        showErrorMessage(xhr.responseJSON.message + ' Your unsaved text has been kept.');
                    } else {
                        showErrorMessage(status === 'timeout'
                            ? 'Save timed out. Your unsaved text has been kept; please retry.'
                            : 'Save failed. Your unsaved text has been kept; please retry.');
                    }
                }
            });
        }

        function showErrorMessage(message) {
            // A timeout may arrive after the database committed. Even if the user
            // undid their typing meanwhile, that current text is not confirmed saved.
            saveUnconfirmed = true;
            setDirty();
            document.getElementById('saveErrorText').textContent = message;
            document.getElementById('saveError').hidden = false;
            document.getElementById('openCurrentScratch').hidden = !conflictBlocked;
            document.getElementById('retryScratch').hidden = conflictBlocked;
            document.getElementById('lastSavedTimestamp').textContent = 'Not saved';
            document.getElementById('savebutton').disabled = conflictBlocked;
        }

        function openCurrentScratch() {
            window.open(scratchSaveUrl, '_blank', 'width=900,height=700,scrollbars=yes');
        }

        function scratchpadVersionChanged() {
            // History windows must never reload an editor containing unsaved text.
            if (!dirty && !isSaving) window.location.reload();
        }

        function showVersion(id) {
            if (!/^[1-9]\d*$/.test(id)) return;
            const win = window.open(scratchSaveUrl + '?method=showVersion&id=' + encodeURIComponent(id),
                'scratchPadVersion', 'width=' + window.innerWidth + ',height=' + window.innerHeight + ',toolbar=no,scrollbars=yes');
            if (win) win.focus();
        }

        function loadOlderVersions() {
            const btn = typeof document.querySelector === 'function'
                ? document.querySelector('#loadMoreVersions') : null;
            if (!btn || btn.disabled || isSaving || isLoadingVersions) return;
            isLoadingVersions = true;
            setDirty();
            const form = document.getElementById('scratch');
            const offset = currentVersionsOffset();
            const versionsPageSize = scratchDatasetValue('versionsPageSize', 50);
            $.ajax({
                url: scratchSaveUrl,
                type: 'GET',
                data: { method: 'listVersions', offset: offset, limit: versionsPageSize, historyDay: form.dataset.historyDay },
                dataType: 'json',
                timeout: 30000,
                success: function(result) {
                    if (result && result.success === true && Array.isArray(result.versions)) {
                        const versions = document.getElementById('scratchVersions');
                        if (result.historyReset) versions.options.length = 1;
                        if (typeof result.historyDay === 'string') form.dataset.historyDay = result.historyDay;
                        const existing = new Set(Array.from(versions.options).map(o => o.value));
                        result.versions.forEach(function(item) {
                            if (item && item.id && !existing.has(String(item.id))) {
                                versions.add(new Option(item.label || item.id, String(item.id)));
                                existing.add(String(item.id));
                            }
                        });
                        nextVersionsOffset = typeof result.nextOffset === 'number'
                            ? result.nextOffset
                            : offset + result.versions.length;
                        btn.hidden = !result.hasMore;
                    }
                    isLoadingVersions = false;
                    setDirty();
                },
                error: function() {
                    isLoadingVersions = false;
                    setDirty();
                }
            });
        }
    </script>
    <style>
        :root * {
            font-family: Arial, "Helvetica Neue", Helvetica, sans-serif !important;
        }

        html {
            overscroll-behavior: none;
        }

        :root * :not(h2):not(h4) {
            font-size: 12px;
            line-height: 1 !important;
            -webkit-font-smoothing: antialiased;
            -moz-osx-font-smoothing: grayscale;
        }
        .heading {
            display: flex;
            justify-content: flex-start;
            align-items: first baseline;
            width: 100%;
        }
        .heading .page-title {
            width: 100%;
        }

        .heading .user-name {
            width: 100%;
            justify-content: center;
        }

        table {
            border-collapse: collapse;
            width: 100%;
            display:flex;
            justify-content: center;
            align-content: flex-start;
            align-items: stretch;
            flex-direction: column;
        }
        table tr {
            display:flex;
            flex-direction: row;
        }
        table tr td {
            padding: 10px;
            vertical-align: top;
        }
        table tr td.MainTableRightColumn {
            width: 100%;
            display: flex;
            flex-direction: column;
            flex:1;
        }

        .MainTableRightColumn > textarea {
            flex: 1;
        }

        textarea {
            width: 100%;
            box-sizing: border-box;
            min-height: 346px;
            background-color: #ffffff;
            box-shadow: 0 2px 4px 0 rgba(38,40,42,0.3);
            border-radius: 4px;
            border: lightgray thin solid;
            padding: 10px;
        }

    </style>
</head>

<body>
<div class="container">
    <div class="heading">
        <div class="page-title">

            <h2 style="font-size: 30px;margin-top: 20px;margin-bottom: 10px;font-weight:bold;line-height: 1.1">

                <svg xmlns="http://www.w3.org/2000/svg" width="16" height="16" fill="currentColor" class="bi bi-card-list" viewBox="0 0 16 16">
                    <path d="M14.5 3a.5.5 0 0 1 .5.5v9a.5.5 0 0 1-.5.5h-13a.5.5 0 0 1-.5-.5v-9a.5.5 0 0 1 .5-.5zm-13-1A1.5 1.5 0 0 0 0 3.5v9A1.5 1.5 0 0 0 1.5 14h13a1.5 1.5 0 0 0 1.5-1.5v-9A1.5 1.5 0 0 0 14.5 2z"></path>
                    <path d="M5 8a.5.5 0 0 1 .5-.5h7a.5.5 0 0 1 0 1h-7A.5.5 0 0 1 5 8m0-2.5a.5.5 0 0 1 .5-.5h7a.5.5 0 0 1 0 1h-7a.5.5 0 0 1-.5-.5m0 5a.5.5 0 0 1 .5-.5h7a.5.5 0 0 1 0 1h-7a.5.5 0 0 1-.5-.5m-1-5a.5.5 0 1 1-1 0 .5.5 0 0 1 1 0M4 8a.5.5 0 1 1-1 0 .5.5 0 0 1 1 0m0 2.5a.5.5 0 1 1-1 0 .5.5 0 0 1 1 0"></path>
                </svg>

              <fmt:message key="ScratchPad.title"/>
            </h2>
        </div>
          <div class="user-name" >
              <h4><carlos:encode value='<%= userfirstname %>' context="html"/> <carlos:encode value='<%= userlastname %>' context="html"/></h4>
          </div>
    </div>

    <table class="MainTable table-sm table-borderless" id="scrollNumber1">

	<tr>
		<td class="MainTableLeftColumn" id="tablelle" >
            <button type="button" style="margin-bottom: 8px;" class="btn btn-primary" onclick="checkScratch('Save button...')" id="savebutton">Save</button>

            <label for="scratchVersions">Select Version to Display</label>
			<select id="scratchVersions" class="form-select" onChange="showVersion(this.options[this.selectedIndex].value)">
				<option value="showVersion">Select Version to Display</option>
				<% 
				for( ScratchPadDao.ScratchPadVersionSummary summary : dateIdList ) {
				    String strId = summary.id() + "";
				    Date date = summary.dateTime();
				    
				%>
					<option value="<carlos:encode value='<%= strId %>' context="htmlAttribute"/>"><%=DateUtils.formatDateTime(date, request.getLocale())%></option>
				<%
				}
				%>
			</select>
            <button type="button" id="loadMoreVersions" class="btn btn-outline-secondary btn-sm" style="margin-top: 6px;" onclick="loadOlderVersions()"<% if (!hasMoreVersions) { %> hidden<% } %>>Load older versions</button>

            <div id="lastSavedTimestamp" style="color: #666; margin-top: 8px; min-height: 20px;"></div>
            <div id="byteCounter" style="color: #666; margin-top: 4px;"></div>
	    </td>

		<td class="MainTableRightColumn" id="mainRight">
		<div id="saveError" role="alert" hidden>
            <p id="saveErrorText"></p>
            <button type="button" id="retryScratch" onclick="checkScratch()">Retry save</button>
            <button type="button" id="openCurrentScratch" onclick="openCurrentScratch()" hidden>Open current scratchpad</button>
        </div>
        <%-- data-max-request-bytes is SecRequestBodyNoFilesLimit in
             debian/assets/modsecurity/main.conf: the largest encoded form post the
             packaged firewall accepts. scripts/scratchpad-save.test.js keeps the two equal. --%>
        <form id="scratch" action="${carlos:forHtmlAttribute(scratchUrl)}" method="post"
              data-max-request-bytes="16777216"
              data-max-bytes="<carlos:encode value='<%= Integer.toString(ScratchPad.MAX_TEXT_UTF8_BYTES) %>' context="htmlAttribute"/>"
              data-versions-offset="<carlos:encode value='<%= Integer.toString(dateIdList.size()) %>' context="htmlAttribute"/>"
              data-history-day="<carlos:encode value='<%= initialVersionsPage.historyDay() %>' context="htmlAttribute"/>"
              data-versions-page-size="<carlos:encode value='<%= Integer.toString(pageSize) %>' context="htmlAttribute"/>">
            <input type="hidden" name="id" id="curr_id" value="<carlos:encode value='<%= id %>' context="htmlAttribute"/>" />
            <input type="hidden" name="windowId" id="windowId" value="<%=String.valueOf(System.nanoTime())%>" />
            <input type="hidden" name="dirty" value=false id="dirty" />
            <label for="thetext"><fmt:message key="ScratchPad.title"/></label>
            <textarea name="scratchpad" id="thetext" rows="50"
			cols="50" oninput="setDirty();" onpaste="setDirty();" ><carlos:encode value='<%= text %>' context="html"/></textarea>

        </form>
		</td>
	</tr>
</table>

<script type="text/javascript">
fixHeightOfTheText(); // fix it first time in.
lastSavedText = document.getElementById('thetext').value;
setDirty();
</script>
</div>
</body>
</html>
