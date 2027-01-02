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

<%--
    Renders a configured chart navigation module and its patient-specific items.
    Features include permission-aware headings, expandable item lists, and issue
    headings that clear the note filter through the chart's guarded reset handler.
    Request attributes: DAO supplies the module heading, links and items; navbarName
    identifies the module and cmd selects its write permission. Optional reloadURL
    and numToDisplay parameters control refresh and the number of visible items.
    @since 2026-10-14 (issue-heading reset behavior)
--%>

<%@ page import="io.github.carlos_emr.carlos.utility.ScreenInput" %>
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_eChart" rights="r" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_eChart");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>


<%@page import="org.apache.commons.lang3.StringUtils" %>
<%@page
        import="io.github.carlos_emr.carlos.encounter.pageUtil.NavBarDisplayDAO, io.github.carlos_emr.carlos.util.*, java.util.ArrayList, java.util.Date, java.util.Calendar, java.io.IOException" %>



<%@ page import="java.util.List, java.util.regex.Pattern, java.util.regex.Matcher" %>
<%@ page import="org.owasp.encoder.Encode" %>
<%@ page import="io.github.carlos_emr.carlos.managers.SecurityInfoManager" %>
<%@ page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@ page import="io.github.carlos_emr.carlos.util.DateUtils" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>

<%@ taglib uri="carlos" prefix="carlos" %>
<c:set var="ctx" value="${pageContext.request.contextPath}"
       scope="request"/>

<%
    long startTime = System.currentTimeMillis();
    NavBarDisplayDAO dao = (NavBarDisplayDAO) request.getAttribute("DAO");
    if (dao == null) {
        ScreenInput.badRequest(response, out, "Open the navigation panel from the chart.");
        return;
    }
    int maxColumnHeight = 40;  //break into columns after maxColumnHeight items reached
    int menuWidth = 125;

    // Compute navbarName once for consistent use across the JSP body.
    // navbarName is a server-set attribute (e.g. "measurements", "allergies") — not user input.
    String navbarName = (String) request.getAttribute("navbarName");
    if (navbarName == null) navbarName = "";
    String htmlNavbarName = SafeEncode.forHtmlAttribute(navbarName);

    // Render auto-complete items with OWASP encoding (defense-in-depth, issue #1386)
    java.util.List<NavBarDisplayDAO.AutoCompleteItem> acItems = dao.getAutoCompleteItems();
    if (!acItems.isEmpty() || "forms".equals(navbarName)) {
%>
<script type="text/javascript">
<% if ("forms".equals(navbarName)) { %>
replaceEncounterFormCompletions([
<% for (NavBarDisplayDAO.AutoCompleteItem acItem : acItems) { %>
    ['<carlos:encode value='<%= acItem.key() %>' context="javaScriptBlock"/>',
     '<carlos:encode value='<%= acItem.jsExpression() %>' context="javaScriptBlock"/>',
     '<carlos:encode value='<%= acItem.bgColour() %>' context="javaScriptBlock"/>'],
<% } %>
]);
<% } else { %>
<% for (NavBarDisplayDAO.AutoCompleteItem acItem : acItems) { %>
itemColours['<carlos:encode value='<%= acItem.key() %>' context="javaScriptBlock"/>'] = '<carlos:encode value='<%= acItem.bgColour() %>' context="javaScriptBlock"/>';
if (autoCompList.indexOf('<carlos:encode value='<%= acItem.key() %>' context="javaScriptBlock"/>') === -1) {
    autoCompList.push('<carlos:encode value='<%= acItem.key() %>' context="javaScriptBlock"/>');
}
autoCompleted['<carlos:encode value='<%= acItem.key() %>' context="javaScriptBlock"/>'] = "<carlos:encode value='<%= acItem.jsExpression() %>' context="javaScriptBlock"/>";
<% } %>
<% } %>
</script>
<%
    }
%>
<input type=hidden name="reloadUrl" value="<carlos:encode value='<%= dao.getReloadUrl() %>' context="htmlAttribute"/>"/>
<%-- The title is white, so the coloured bar holds it whether or not a '+' stands beside it. --%>
<div class="nav-menu-heading" style="<%=getBackgroundColor(dao)%>">
<%
    //Do we have a '+' command to display on the right of the module header?
    String rh = dao.getRightHeadingID();
    NavBarDisplayDAO.PopupConfig rightCfg = dao.getRightPopup();
    String navCmd = (String) request.getAttribute("cmd");
    String moduleOverride = navCmd != null ? "_" + navCmd.toLowerCase(java.util.Locale.ROOT) : "";

    if (!rh.isEmpty() && (rightCfg != null || !dao.getRightURL().isBlank())
            && OscarRoleObjectPrivilege.hasPrivilegeWithOptionalOverride(
            LoggedInInfo.getLoggedInInfoFromSession(request), roleName$,
            "_eChart", moduleOverride, SecurityInfoManager.WRITE, null)) {
%>
    <div class="nav-menu-add-button" id='menuTitle<%=rh%>'>
<%      String rightEvent = dao.numPopUpMenuItems() > 0 ? "onmouseover" : "onclick";
        if (rightCfg != null) { %>
        <h3><a href="javascript:void(0);" <%=rightEvent%>="<%=trackHeadingPopup(dao, rightCfg)%>popupPage(<%=rightCfg.width()%>,<%=rightCfg.height()%>,'<carlos:encode value='<%= rightCfg.windowName() %>' context="javaScriptAttribute"/>','<carlos:encode value='<%= rightCfg.url() %>' context="javaScriptAttribute"/>'); return false;">&#43;</a></h3>
<%      } else { %>
        <h3><a href="javascript:void(0);" <%=rightEvent%>="<carlos:encode value='<%= dao.getRightURL() %>' context="htmlAttribute"/>">&#43;</a></h3>
<%      } %>
    </div>
    <%
        int num;
        //if there is a pop up menu then grab all of the items and format according to number
        if ((num = dao.numPopUpMenuItems()) > 0) {
            boolean columns = false;
            String style;
            String width;
            if (num > maxColumnHeight) {
                columns = true;
                menuWidth *= 2;
            }
    %>
    <div id='menu<%=rh%>' class='menu' style='width: <%=menuWidth%>px;'
         onclick='event.cancelBubble = true;'>
        <h3 style='text-align: center'><carlos:encode value='<%= dao.getMenuHeader() %>' context="html"/>
        </h3>
        <%
            String menuCallback = dao.getMenuCallback();
            for (int idx = 0; idx < num; ++idx) {
                if (columns) {
                    style = idx % 2 == 0 ? "menuItemleft" : "menuItemright";
                } else {
                    style = "menuItemleft";
                }%>
        <a href="javascript:void(0)" class="<%=style%>"
<% if ("forms".equals(navbarName) && dao.getPopUpConfig(idx) != null) { %>
           data-encounter-form-url="<carlos:encode value='<%= dao.getPopUpConfig(idx).url() %>' context="htmlAttribute"/>"
           data-encounter-form-window="<carlos:encode value='<%= dao.getPopUpConfig(idx).windowName() %>' context="htmlAttribute"/>"
           data-encounter-form-name="<carlos:encode value='<%= dao.getPopUpText(idx) %>' context="htmlAttribute"/>"
<% } %>
           onmouseover='this.style.color="black"'
           onmouseout='this.style.color="white"'
<%         NavBarDisplayDAO.PopupConfig popCfg = dao.getPopUpConfig(idx);
           if (popCfg != null) {
               String popupOnclick = trackHeadingPopup(dao, popCfg)
                   + "popupPage(" + popCfg.width() + "," + popCfg.height()
                   + ",'" + SafeEncode.forJavaScriptAttribute(popCfg.windowName())
                   + "','" + SafeEncode.forJavaScriptAttribute(popCfg.url()) + "');";
               if (menuCallback != null) {
                   popupOnclick += SafeEncode.forJavaScriptAttribute(menuCallback)
                       + "('" + SafeEncode.forJavaScriptAttribute(popCfg.windowName()) + "');";
               }
               popupOnclick += " return false;";
%>
           onclick="<%=popupOnclick%>"><carlos:encode value='<%= dao.getPopUpText(idx) %>' context="html"/>
<%         } else { %>
           onclick="<carlos:encode value='<%= dao.getPopUpUrl(idx) + "; return false;" %>' context="javaScriptAttribute"/>"><carlos:encode value='<%= dao.getPopUpText(idx) %>' context="html"/>
<%         } %>
        </a>
        <%
            if (columns && idx % 2 == 1) {
        %> <br>
        <%
        } else if (!columns) {
        %> <br>
        <%
                }
            } //end for
        %>
    </div>
    <%
        } //end if menu items

    } //end if there is a right hand header
    else {
        if (!rh.equals("")) {
    %>
    <div id='menuTitle<%=rh%>' style="width:10%;">
        <h3 style="padding:0; <%=getBackgroundColor(dao)%>">&nbsp;</h3>
    </div>
    <%
            }
        }

        //left hand module header comes last as it's displayed as a block
    %>
    <div class="nav-menu-title">
<%      NavBarDisplayDAO.PopupConfig leftCfg = dao.getLeftPopup();
        if (leftCfg != null) { %>
        <h3><a href="javascript:void(0)" onclick="<%=trackHeadingPopup(dao, leftCfg)%>popupPage(<%=leftCfg.width()%>,<%=leftCfg.height()%>,'<carlos:encode value='<%= leftCfg.windowName() %>' context="javaScriptAttribute"/>','<carlos:encode value='<%= leftCfg.url() %>' context="javaScriptAttribute"/>'); return false;"><carlos:encode value='<%= dao.getLeftHeading() %>' context="html"/>
        </a></h3>
<%      } else if ("unresolvedIssues".equals(navbarName) || "resolvedIssues".equals(navbarName)) { %>
        <%-- These two modules clear the notes filter. Keep the handler fixed rather
             than treating the legacy DAO leftURL statement as executable input. --%>
        <h3><button type="button" onclick="return clearIssueFilter();"
                    style="display: block; width: 100%; text-align: left; white-space: nowrap; margin: 0; padding: 1px 10px; border: 0; background: inherit; color: inherit; font: inherit; cursor: pointer;"><carlos:encode value='<%= dao.getLeftHeading() %>' context="html"/>
        </button></h3>
<%      } else { %>
        <h3><a href="javascript:void(0)" onclick="<carlos:encode value='<%= dao.getLeftURL() + "; return false;" %>' context="javaScriptAttribute"/>"><carlos:encode value='<%= dao.getLeftHeading() %>' context="html"/>
        </a></h3>
<%      } %>
    </div>
</div>
<ul id="<%=htmlNavbarName%>list" data-filed-in-folders="<%= dao.isFiledInFolders() %>">
    <%
        //now we display the actual items of the module
        String manageItems = "";
        String div = navbarName.trim();
        int numItems = dao.numItems();
        String rawReloadURL = request.getParameter("reloadURL");
        // Heading and reloadNav refreshes can omit reloadURL. Rebuild it from the
        // display action so subsequent row popups never post to an empty path.
        if (rawReloadURL == null || rawReloadURL.isBlank()) rawReloadURL = dao.getReloadUrl();
        String reloadQuery = (rawReloadURL.contains("?") ? "&" : "?")
                + "reloadURL=" + SafeEncode.forUriComponent(rawReloadURL);
        StringBuilder reloadURL = new StringBuilder(rawReloadURL + reloadQuery);
        String strToDisplay = request.getParameter("numToDisplay");
        int numToDisplay;
        boolean xpanded = false;
        int displayThreshold = 6;

        if (strToDisplay != null) {
            numToDisplay = Integer.parseInt(strToDisplay);
            reloadURL.append("&numToDisplay=" + strToDisplay);
            if (numItems > numToDisplay) {
                String xpandUrl = rawReloadURL + reloadQuery + "&cmd=" + div;
                manageItems = xpandUrl;
            }
        } else {
            numToDisplay = numItems;
            if (numToDisplay > displayThreshold) {
                xpanded = true;
            }
        }
        reloadURL.append("&cmd=" + div);
        int numDisplayed = 0;

        ArrayList<NavBarDisplayDAO.Item> current = new ArrayList<NavBarDisplayDAO.Item>();
        ArrayList<NavBarDisplayDAO.Item> pastDates = new ArrayList<NavBarDisplayDAO.Item>();
        ArrayList<NavBarDisplayDAO.Item> noDates = new ArrayList<NavBarDisplayDAO.Item>();
        Calendar threshold = Calendar.getInstance();
        threshold.add(Calendar.MONTH, -3);
        Date threeMths = threshold.getTime();
        int j;

        for (j = 0; j < numItems; j++) {
            NavBarDisplayDAO.Item item = dao.getItem(j);
            Date d = item.getDate();
            if (d == null)
                noDates.add(item);
            else if (d.compareTo(threeMths) < 0)
                pastDates.add(item);
            else
                current.add(item);
        }

        StringBuilder jscode = new StringBuilder();

        if (dao.isFiledInFolders()) {
            numDisplayed = displayFolders(dao, jscode, displayThreshold, reloadURL.toString(), request, out);
        } else if ("docs".equals(navbarName) || "eConsult".equals(navbarName)) {
            // Preserve the action's single newest-first list, including undated documents last.
            ArrayList<NavBarDisplayDAO.Item> documents = new ArrayList<>();
            for (int idx = 0; idx < numItems; idx++) documents.add(dao.getItem(idx));
            numDisplayed = display(documents, numToDisplay, 0, manageItems, xpanded, numItems, jscode,
                    displayThreshold, reloadURL.toString(), dao.getDivId(), request, out);
        } else {
            numDisplayed = display(noDates, numToDisplay, numDisplayed, manageItems, xpanded, numItems, jscode, displayThreshold, reloadURL.toString(), dao.getDivId(), request, out);

            if (numDisplayed < numToDisplay) {
                numDisplayed += display(current, numToDisplay, numDisplayed, manageItems, xpanded, numItems, jscode, displayThreshold, reloadURL.toString(), dao.getDivId(), request, out);
            }

            if (numDisplayed < numToDisplay) {
                numDisplayed += display(pastDates, numToDisplay, numDisplayed, manageItems, xpanded, numItems, jscode, displayThreshold, reloadURL.toString(), dao.getDivId(), request, out);
            }
        }

        if (numDisplayed == 0) {
            out.println("<li>&nbsp;</li>");
        }
    %>
</ul>
<input type="hidden" id="<%=htmlNavbarName%>num"
       value="<%=numDisplayed%>"/>
<%
    out.println("<script type=\"text/javascript\">" + jscode.toString() + "</script>");
%>

<%!
    public String getBackgroundColor(NavBarDisplayDAO dao) {
        // A module that shows nothing to this reader has no title, and then no coloured bar either.
        if (!dao.getLeftHeading().isEmpty() && io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayAction.validHeadingColour(dao.getHeadingColour())) {
            return "background-color: #" + dao.getHeadingColour() + ";";
        }
        return "";
    }

    public int display(ArrayList<NavBarDisplayDAO.Item> items, int numToDisplay, int numDisplayed, String reloadUrl, boolean xpanded, int numItems, StringBuilder js, int displayThreshold, String divReloadUrl, String cmd, jakarta.servlet.http.HttpServletRequest request, jakarta.servlet.jsp.JspWriter out) throws IOException {
        String stripe, colour, bgColour;
        String imgName;
        String dateFormat = "dd-MMM-yyyy";
        Pattern pattern = Pattern.compile("'([^']*)'");

        // navbarName is a server-set attribute (e.g. "measurements", "allergies") — not user input.
        // Encode for defense-in-depth when used in JS string literals and HTML attributes.
        String navbarName = (String) request.getAttribute("navbarName");
        if (navbarName == null) navbarName = "";
        String jsNavbarName = SafeEncode.forJavaScript(navbarName);
        String safeReloadUrl = reloadUrl == null ? "" : reloadUrl;
        String jsReloadUrl = SafeEncode.forJavaScript(safeReloadUrl);

        String divReloadInfo;
        numToDisplay -= numDisplayed;

        int total = items.size() < numToDisplay ? items.size() : numToDisplay;
        int j;
        int curNum = numDisplayed;
        for (j = 0; j < total; ++j) {
            NavBarDisplayDAO.Item item = items.get(j);
            colour = item.getColour().equals("") ? "" : "color: " + item.getColour() + ";";
            bgColour = item.getBgColour().equals("") ? "background-color: #f3f3f3;" : "background-color: " + item.getBgColour() + ";";
            String dateColour = "background-color: white;";
            if ((j % 2) == 0) {
                stripe = "style=\"overflow: hidden; clear:both; position:relative; display:flex; white-space:nowrap; " + bgColour + "\"";
                dateColour = bgColour;
            } else {
                stripe = "style=\"overflow: hidden; clear:both; position:relative; display:flex; white-space:nowrap; \"";
            }
            out.println("<li " + stripe + ">");

            if (curNum == 0 && xpanded) {
                imgName = "img" + navbarName + curNum;
                out.println("<a href='#' onclick=\"return false;\" style='text-decoration:none; width:7px; order:3; flex-shrink:0; z-index: 100; " + dateColour + " position:relative; margin: 0px; padding-bottom: 0px;  vertical-align: bottom; display: inline; float: right; clear:both;'><img id='" + SafeEncode.forHtmlAttribute(imgName) + "' src='" + request.getContextPath() + "/messenger/img/collapse.gif'/>&nbsp;&nbsp;</a>");
                js.append("imgfunc['" + SafeEncode.forJavaScript(imgName) + "'] = clickListDisplay.bindAsEventListener(obj,'" + jsNavbarName + "', '" + displayThreshold + "');");
                js.append("Element.observe($('" + SafeEncode.forJavaScript(imgName) + "'), 'click', imgfunc['" + SafeEncode.forJavaScript(imgName) + "']);");
            } else if (j == (numToDisplay - 1) && xpanded) {
                imgName = "img" + navbarName + curNum;
                out.println("<a href='#' onclick=\"return false;\" style='text-decoration:none; width:7px; order:3; flex-shrink:0; z-index: 100; " + dateColour + " position:relative; margin: 0px; padding-bottom: 0px;  vertical-align: bottom; display: inline; float: right; clear:both;'><img id='" + SafeEncode.forHtmlAttribute(imgName) + "' src='" + request.getContextPath() + "/messenger/img/collapse.gif'/>&nbsp;&nbsp;</a>");
                js.append("imgfunc['" + SafeEncode.forJavaScript(imgName) + "'] = clickListDisplay.bindAsEventListener(obj,'" + jsNavbarName + "', '" + displayThreshold + "');");
                js.append("Element.observe($('" + SafeEncode.forJavaScript(imgName) + "'), 'click', imgfunc['" + SafeEncode.forJavaScript(imgName) + "']);");
            } else if (j == (numToDisplay - 1) && numItems > (curNum + 1)) {
                imgName = "img" + navbarName + curNum;
                out.println("<a href='#' onclick=\"return false;\" title='" + String.valueOf(numItems - j - 1) + " more items' style=' text-decoration:none; width:7px; order:3; flex-shrink:0; z-index: 100; " + dateColour + " position:relative; margin: 0px; padding-bottom: 0px;  vertical-align: bottom; display: inline; float: right; clear:both;'><img id='" + SafeEncode.forHtmlAttribute(imgName) + "' src='" + request.getContextPath() + "/encounter/graphics/expand.gif'/>&nbsp;&nbsp;</a>");
                js.append("imgfunc['" + SafeEncode.forJavaScript(imgName) + "'] = clickLoadDiv.bindAsEventListener(obj,'" + jsNavbarName + "','" + jsReloadUrl + "');");
                js.append("Element.observe($('" + SafeEncode.forJavaScript(imgName) + "'), 'click', imgfunc['" + SafeEncode.forJavaScript(imgName) + "']);");
            } else {
                out.println("<a border=0 style='text-decoration:none; width:7px; order:3; flex-shrink:0; z-index: 100; " + dateColour + " position:relative; margin: 0px; padding-bottom: 0px;  vertical-align: bottom; display: inline; float: right; clear:both;'><img  id='" + SafeEncode.forHtmlAttribute("img" + navbarName + curNum) + "' src='" + request.getContextPath() + "/images/clear.gif'/>&nbsp;&nbsp;</a>");
            }
            ++curNum;

            out.println("<span style=\" z-index: 1; position:relative; order:1; flex:1; min-width:0; overflow:hidden;  height:1.2em; white-space:nowrap; float:left; text-align:left; \">");
            String url = item.getURL();
            //This should be done in the display classes but I'll keep it here for future reference
            //url = StringUtils.replaceEach(url, new String[] {"'","\\\""}, new String[] {"\'","\\\""});
            if (item.isURLJavaScript()) {
                divReloadInfo = trackWindowString(url, divReloadUrl, cmd, pattern);
                out.println("<a class='links' style='" + colour + "display:block;overflow:hidden;text-overflow:ellipsis;' onmouseover=\"this.className='linkhover'\" onmouseout=\"this.className='links'\" href='#' onclick=\"" + divReloadInfo + url + "\" title='" + SafeEncode.forHtmlAttribute(item.getLinkTitle()) + "'>");
            } else {
                out.println("<a class='links' style='" + colour + "display:block;overflow:hidden;text-overflow:ellipsis;' onmouseover=\"this.className='linkhover'\" onmouseout=\"this.className='links'\" href=\"" + url + "\" title='" + SafeEncode.forHtmlAttribute(item.getLinkTitle()) + "' target=\"_blank\">");
            }
            // Titles are HTML by contract (Rx, Tickler and Measurements add markup): every producer encodes
            // the stored text it puts in one. EctDisplayStoredTitleEncodingUnitTest pins the producers (#7107).
            out.println(item.getTitle());
            out.println("</a>");
            out.println("</span>");

            if (item.getDate() != null || item.getDateText() != null) {
                out.println("<span style=\"z-index: 100; order:2; flex-shrink:0; " + dateColour + " overflow:hidden;   position:relative; height:1.2em; white-space:nowrap; float:right; text-align:right;\">");

                if (item.isURLJavaScript()) {
                    divReloadInfo = trackWindowString(url, divReloadUrl, cmd, pattern);
                    out.println("...<a class='links' style='" + colour + "' onmouseover=\"this.className='linkhover'\" onmouseout=\"this.className='links'\" href='#' onclick=\"" + divReloadInfo + url + "\" title='" + SafeEncode.forHtmlAttribute(item.getLinkTitle()) + "'>");
                } else {
                    out.println("...<a class='links' style='" + colour + "' onmouseover=\"this.className='linkhover'\" onmouseout=\"this.className='links'\" href=\"" + url + "\" title='" + SafeEncode.forHtmlAttribute(item.getLinkTitle()) + "' target=\"_blank\">");
                }

                if (item.getValue() != null && !item.getValue().trim().equals("")) {
                    // A measurement value is stored text; titles are HTML by contract, values are not (#7107).
                    out.println(SafeEncode.forHtmlContent(item.getValue()));
                }
                out.println(item.getDateText() == null
                        ? DateUtils.getDate(item.getDate(), dateFormat, request.getLocale())
                        : SafeEncode.forHtmlContent(item.getDateText()));
                out.println("</a>");
                out.println("</span>");
            }
            out.println("</li>");
        }

        return j;
    }

    /** Self-contained toggle for a folder button; static text, so no encoding is involved. */
    private static final String FOLDER_TOGGLE_ONCLICK =
            "var list=document.getElementById(this.getAttribute('aria-controls'));"
            + "var open=this.getAttribute('aria-expanded')!=='true';"
            + "this.setAttribute('aria-expanded',String(open));list.hidden=!open;return false;";

    /**
     * Renders the panel's rows filed into collapsed folders, one per distinct folder name, folders in
     * alphabetical order for the viewer's locale and rows in the action's order (newest first for
     * documents) inside each. Each folder is a button (name and row count) controlling a nested list.
     *
     * @return the number of folders, i.e. the rows visible before any folder is opened
     */
    public int displayFolders(NavBarDisplayDAO dao, StringBuilder js, int displayThreshold, String divReloadUrl,
                              jakarta.servlet.http.HttpServletRequest request, jakarta.servlet.jsp.JspWriter out) throws IOException {
        java.util.Map<String, ArrayList<NavBarDisplayDAO.Item>> folders = new java.util.LinkedHashMap<>();
        for (int idx = 0; idx < dao.numItems(); idx++) {
            NavBarDisplayDAO.Item item = dao.getItem(idx);
            folders.computeIfAbsent(item.getFolder(), key -> new ArrayList<>()).add(item);
        }
        List<String> names = new ArrayList<>(folders.keySet());
        java.text.Collator collator = java.text.Collator.getInstance(request.getLocale());
        collator.setStrength(java.text.Collator.PRIMARY);
        names.sort(collator);

        String navbarName = (String) request.getAttribute("navbarName");
        if (navbarName == null) navbarName = "";
        int rowOffset = 0;
        int folderIndex = 0;
        for (String name : names) {
            ArrayList<NavBarDisplayDAO.Item> items = folders.get(name);
            String listId = SafeEncode.forHtmlAttribute(navbarName + "folder" + folderIndex);
            out.println("<li class=\"nav-folder\">");
            out.println("<button type=\"button\" class=\"nav-folder-toggle\" aria-expanded=\"false\" aria-controls=\""
                    + listId + "\" onclick=\"" + FOLDER_TOGGLE_ONCLICK + "\">"
                    + SafeEncode.forHtmlContent(name) + " (" + items.size() + ")</button>");
            out.println("<ul id=\"" + listId + "\" class=\"nav-folder-items\" hidden>");
            // Offsets keep the per-row image ids unique across folders; with numToDisplay equal to
            // numItems no "more"/collapse control is drawn inside a folder.
            display(items, rowOffset + items.size(), rowOffset, "", false, rowOffset + items.size(), js,
                    displayThreshold, divReloadUrl, dao.getDivId(), request, out);
            out.println("</ul>");
            out.println("</li>");
            rowOffset += items.size();
            folderIndex++;
        }
        return folderIndex;
    }

    public String trackHeadingPopup(NavBarDisplayDAO dao, NavBarDisplayDAO.PopupConfig popup) {
        if (!dao.isTrackHeadingPopups()) return "";
        return "reloadWindows['" + SafeEncode.forJavaScriptAttribute(popup.windowName())
            + "'] = '" + SafeEncode.forJavaScriptAttribute(dao.getReloadUrl())
            + "';reloadWindows['" + SafeEncode.forJavaScriptAttribute(popup.windowName() + "div")
            + "'] = '" + SafeEncode.forJavaScriptAttribute(dao.getDivId()) + "';";
    }

    public String trackWindowString(String url, String reloadUrl, String cmd, Pattern pattern) {
        String windowName, divReloadInfo = "";
        if (url.startsWith("popupPage")) {
            Matcher matcher = pattern.matcher(url);
            if (matcher.find()) {
                windowName = SafeEncode.forJavaScriptAttribute(matcher.group(1));
                reloadUrl += "&numToDisplay=6&cmd=" + cmd;
                divReloadInfo = "reloadWindows['" + windowName + "'] = '" + SafeEncode.forJavaScriptAttribute(reloadUrl) + "';reloadWindows['" + windowName + "div'] = '" + SafeEncode.forJavaScriptAttribute(cmd) + "';";
            }

        }

        return divReloadInfo;
    }

%>
