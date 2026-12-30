<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
    This software is published under the GPL GNU General Public License.

    What documentManager/documentUpload answers when the upload itself is refused
    and nothing was stored. The script of documentUploader.jsp reads the answer as
    the JSON array that a successful upload returns and shows item.error, so a
    refusal has to come in the same form: of an HTML error page the user would see
    only its status.

    An empty file is not the only reason: too many files or fields, more than
    16 MiB of text, a request over 50 MiB and one that cannot be read are refused
    as well (app/mvc/upload). actionErrors holds the reason, so show that. The text
    about an empty file is only for the case that there is none.

    The message is minimally JSON-escaped so a bundle edit -- a quote, a
    backslash, a line break -- cannot break the client's JSON.parse.
--%><%@ page contentType="application/json;charset=UTF-8" session="false"
%><%@ page import="java.util.Collection" %><%@ page import="io.github.carlos_emr.carlos.utility.LocaleUtils" %><%
    Collection<String> uploadErrors = (Collection<String>) request.getAttribute("actionErrors");
    String message = (uploadErrors == null || uploadErrors.isEmpty())
            ? LocaleUtils.getBundle().getString("dms.addDocument.errorZeroSize")
            : String.join(" ", uploadErrors);
    StringBuilder escaped = new StringBuilder(message.length() + 8);
    for (int i = 0; i < message.length(); i++) {
        char c = message.charAt(i);
        if (c == '"' || c == '\\') {
            escaped.append('\\').append(c);
        } else if (c < 0x20) {
            escaped.append(String.format("\\u%04x", (int) c));
        } else {
            escaped.append(c);
        }
    }
%>[{"error":"<%= escaped.toString() %>"}]
