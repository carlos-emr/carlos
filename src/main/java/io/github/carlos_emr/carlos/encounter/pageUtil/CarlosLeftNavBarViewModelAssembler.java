/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.encounter.pageUtil;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.encounter.pageUtil.CarlosLeftNavBarViewModel.AutoCompleteEntry;
import io.github.carlos_emr.carlos.encounter.pageUtil.CarlosLeftNavBarViewModel.AutoCompletePayload;
import io.github.carlos_emr.carlos.encounter.pageUtil.CarlosLeftNavBarViewModel.FolderGroup;
import io.github.carlos_emr.carlos.encounter.pageUtil.CarlosLeftNavBarViewModel.MenuItem;
import io.github.carlos_emr.carlos.encounter.pageUtil.CarlosLeftNavBarViewModel.NavAction;
import io.github.carlos_emr.carlos.encounter.pageUtil.CarlosLeftNavBarViewModel.NavRow;
import io.github.carlos_emr.carlos.encounter.pageUtil.CarlosLeftNavBarViewModel.TitleNode;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.DateUtils;
import io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;

import java.net.URI;
import java.text.Collator;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Assembles a {@link CarlosLeftNavBarViewModel} from a populated {@link NavBarDisplayDAO}.
 *
 * <p>All legacy JavaScript action strings, HTML item titles, CSS colours, reload URLs,
 * permissions, folder sorting, and pagination controls are parsed and validated here so the JSP
 * renders zero scriptlets and zero unencoded values.</p>
 *
 * @since 2027-01-01
 */
public final class CarlosLeftNavBarViewModelAssembler {

    private static final int MAX_COLUMN_HEIGHT = 40;
    private static final int DEFAULT_MENU_WIDTH = 125;
    private static final int DISPLAY_THRESHOLD = 6;
    private static final String DATE_FORMAT = "dd-MMM-yyyy";
    private static final String ROW_BASE_STYLE =
            "overflow: hidden; clear:both; position:relative; display:flex; white-space:nowrap;";
    private static final String CONTROL_BASE_STYLE =
            "text-decoration:none; width:7px; order:3; flex-shrink:0; z-index: 100; ";
    private static final String CONTROL_TAIL_STYLE =
            " position:relative; margin: 0px; padding-bottom: 0px; vertical-align: bottom; display: inline; float: right; clear:both;";
    private static final String DATE_SPAN_BASE_STYLE = "z-index: 100; order:2; flex-shrink:0; ";
    private static final String DATE_SPAN_TAIL_STYLE =
            " overflow:hidden; position:relative; height:1.2em; white-space:nowrap; float:right; text-align:right;";
    private static final String LINK_LAYOUT_STYLE = "display:block;overflow:hidden;text-overflow:ellipsis;";
    private static final String OPEN_FORM_PREFIX = "openEncounterForm.apply(null,";
    private static final String CLEAR_ISSUE_FILTER_STATEMENT =
            "$('check_issue').value='';document.caseManagementViewForm.submit();";

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final TypeReference<List<String>> STRING_LIST = new TypeReference<>() {
    };

    private static final Pattern HEX_COLOUR = Pattern.compile("#?([0-9a-fA-F]{3}|[0-9a-fA-F]{6})");
    private static final Pattern NAMED_COLOUR = Pattern.compile("[a-zA-Z]{3,20}");
    private static final Pattern CSS_CLASS_TOKEN = Pattern.compile("[A-Za-z0-9_-]+");
    private static final Pattern FONT_WEIGHT_VALUE = Pattern.compile("normal|bold|bolder|lighter|[1-9]00");
    private static final Pattern FONT_STYLE_VALUE = Pattern.compile("normal|italic|oblique");
    private static final Pattern TEXT_DECORATION_VALUE = Pattern.compile("none|underline|line-through|overline");
    private static final Pattern MENU_ID = Pattern.compile("[A-Za-z0-9_-]{1,32}");
    private static final Pattern NUMERIC_ID = Pattern.compile("\\d+");
    private static final Pattern SHOW_MENU_CALL = Pattern.compile(
            "^(?:return\\s+!\\s*)?showMenu\\(\\s*'([A-Za-z0-9_-]{1,32})'\\s*,\\s*event\\s*\\)\\s*;?(?:\\s*return\\s+false\\s*;?)?$");
    private static final Pattern SET_ISSUE_CALL = Pattern.compile(
            "^setIssueCheckbox\\(\\s*'(\\d+)'\\s*\\)\\s*;\\s*return\\s+filter\\(\\s*false\\s*\\)\\s*;?$");
    private static final Pattern ALERT_CALL = Pattern.compile(
            "^alert\\(\\s*'((?:[^'\\\\]|\\\\.)*)'\\s*\\)\\s*;?(?:\\s*return\\s+false\\s*;?)?$");
    private static final Pattern POPUP_CALL = Pattern.compile(
            "^popupPage\\(\\s*(\\d+|window\\.screen\\.width)\\s*,\\s*(\\d+|window\\.screen\\.height)\\s*,\\s*'((?:[^'\\\\]|\\\\.)*)'\\s*,\\s*'((?:[^'\\\\]|\\\\.)*)'(?:\\s*,\\s*'(?:[^'\\\\]|\\\\.)*')?\\s*\\)\\s*;?(?:\\s*return\\s+false\\s*;?)?$",
            Pattern.DOTALL);
    private static final Pattern RETURN_FALSE_ONLY = Pattern.compile("^return\\s+false\\s*;?$");
    private static final Pattern SCHEME_PREFIX = Pattern.compile("^[a-zA-Z][a-zA-Z0-9+.-]*:");
    private static final Pattern CONTROL_CHARS = Pattern.compile("[\\x00-\\x1F\\x7F]");
    private static final Pattern JS_ESCAPE = Pattern.compile("\\\\(x([0-9a-fA-F]{2})|u([0-9a-fA-F]{4})|(.))");

    private static final Set<String> ALLOWED_MENU_CALLBACKS = Set.of("measurementLoaded");
    private static final Set<String> ALLOWED_ROLES = Set.of("img", "status", "alert", "presentation");
    private static final Set<String> ALLOWED_TITLE_TAGS = Set.of(
            "b", "strong", "i", "em", "u", "span", "font", "small", "sub", "sup", "s", "del", "abbr");
    private static final Set<String> DROPPED_TITLE_TAGS = Set.of(
            "script", "style", "iframe", "object", "embed", "applet", "svg", "math", "template",
            "noscript", "noembed", "textarea", "title", "form", "input", "button", "select",
            "option", "img", "video", "audio", "source", "track", "link", "meta", "base");

    private final SecurityInfoManager securityInfoManager;

    public CarlosLeftNavBarViewModelAssembler(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    /**
     * Builds the view model for one chart navbar module.
     *
     * @param dao              populated module DAO
     * @param navbarName       module identifier attribute
     * @param cmd              module permission command attribute
     * @param reloadUrlParam   optional incoming {@code reloadURL} request parameter
     * @param numToDisplayParam optional incoming {@code numToDisplay} request parameter
     * @param login            authenticated login used for write permission checks
     * @param locale           viewer locale for dates and folder sorting
     * @return assembled {@link CarlosLeftNavBarViewModel}
     */
    public CarlosLeftNavBarViewModel assemble(NavBarDisplayDAO dao,
                                              String navbarName,
                                              String cmd,
                                              String reloadUrlParam,
                                              String numToDisplayParam,
                                              LoggedInInfo login,
                                              Locale locale) {
        String safeNavbarName = navbarName == null ? "" : navbarName;
        String safeCmd = cmd == null ? "" : cmd;
        Locale effectiveLocale = locale == null ? Locale.getDefault() : locale;

        List<NavBarDisplayDAO.AutoCompleteItem> acItems = dao.getAutoCompleteItems();
        boolean isForms = "forms".equals(safeNavbarName);
        boolean hasAutoComplete = !acItems.isEmpty() || isForms;
        List<AutoCompleteEntry> acEntries = new ArrayList<>(acItems.size());
        if (hasAutoComplete) {
            for (NavBarDisplayDAO.AutoCompleteItem item : acItems) {
                acEntries.add(new AutoCompleteEntry(
                        nullToEmpty(item.key()),
                        nullToEmpty(item.jsExpression()),
                        nullToEmpty(item.bgColour())));
            }
        }
        AutoCompletePayload autoCompletePayload = new AutoCompletePayload(safeNavbarName, isForms, acEntries);

        String leftHeading = dao.getLeftHeading();
        boolean hasHeadingColour = !leftHeading.isEmpty() && NavBarDisplayDAO.validHeadingColour(dao.getHeadingColour());
        String headingStyle = hasHeadingColour ? "background-color: #" + dao.getHeadingColour() + ";" : "";
        String spacerHeadingStyle = hasHeadingColour ? "padding:0; " + headingStyle : "padding:0;";

        String rh = dao.getRightHeadingID();
        NavBarDisplayDAO.PopupConfig rightCfg = dao.getRightPopup();
        boolean hasRightAction = !rh.isEmpty() && (rightCfg != null || !dao.getRightURL().isBlank());
        String moduleOverride = safeCmd.isEmpty() ? "" : "_" + safeCmd.toLowerCase(Locale.ROOT);
        boolean showAddButton = hasRightAction && OscarRoleObjectPrivilege.hasPrivilegeWithOptionalOverride(
                securityInfoManager, login, "_eChart", moduleOverride, SecurityInfoManager.WRITE, null);

        int numMenuItems = showAddButton ? dao.numPopUpMenuItems() : 0;
        boolean columns = numMenuItems > MAX_COLUMN_HEIGHT;
        int menuWidth = columns ? DEFAULT_MENU_WIDTH * 2 : DEFAULT_MENU_WIDTH;
        String menuStyle = "width: " + menuWidth + "px;";
        String menuCallback = sanitizeMenuCallback(dao.getMenuCallback());

        NavAction rightAction = NavAction.noop();
        if (showAddButton) {
            rightAction = rightCfg != null
                    ? popupAction(rightCfg, dao.isTrackHeadingPopups(), dao.getReloadUrl(), dao.getDivId(), "")
                    : parseAction(dao.getRightURL(), true);
        }

        List<MenuItem> menuItems = new ArrayList<>(numMenuItems);
        if (showAddButton && numMenuItems > 0) {
            for (int idx = 0; idx < numMenuItems; idx++) {
                String cssClass = columns ? (idx % 2 == 0 ? "menuItemleft" : "menuItemright") : "menuItemleft";
                NavBarDisplayDAO.PopupConfig popCfg = dao.getPopUpConfig(idx);
                String text = nullToEmpty(dao.getPopUpText(idx));
                boolean isEncounterFormItem = isForms && popCfg != null;
                String formUrl = "";
                String formWindow = "";
                String formName = "";
                NavAction action;
                if (popCfg != null) {
                    String safePopupUrl = sanitizeLocalUrl(popCfg.url());
                    if (isEncounterFormItem) {
                        formUrl = safePopupUrl;
                        formWindow = nullToEmpty(popCfg.windowName());
                        formName = text;
                    }
                    action = safePopupUrl.isEmpty()
                            ? NavAction.noop()
                            : NavAction.popup(popCfg.width(), popCfg.height(), false, false,
                                    nullToEmpty(popCfg.windowName()), safePopupUrl,
                                    dao.isTrackHeadingPopups(), nullToEmpty(dao.getDivId()),
                                    sanitizeLocalUrl(dao.getReloadUrl()), menuCallback);
                } else {
                    action = parseAction(dao.getPopUpUrl(idx), true);
                }
                boolean lineBreakAfter = (columns && idx % 2 == 1) || !columns;
                menuItems.add(new MenuItem(cssClass, text, action, isEncounterFormItem,
                        formUrl, formWindow, formName, lineBreakAfter));
            }
        }

        NavBarDisplayDAO.PopupConfig leftCfg = dao.getLeftPopup();
        String leftHeadingKind;
        NavAction leftAction;
        if (leftCfg != null) {
            leftHeadingKind = CarlosLeftNavBarViewModel.HEADING_POPUP;
            leftAction = popupAction(leftCfg, dao.isTrackHeadingPopups(), dao.getReloadUrl(), dao.getDivId(), "");
        } else if ("unresolvedIssues".equals(safeNavbarName) || "resolvedIssues".equals(safeNavbarName)) {
            leftHeadingKind = CarlosLeftNavBarViewModel.HEADING_CLEAR_ISSUE_FILTER;
            leftAction = NavAction.clearIssueFilter();
        } else {
            leftHeadingKind = CarlosLeftNavBarViewModel.HEADING_ACTION;
            leftAction = parseAction(dao.getLeftURL(), true);
        }

        String rawReloadUrl = resolveRawReloadUrl(reloadUrlParam, dao.getReloadUrl());
        String div = safeNavbarName.trim();
        String reloadQuery = rawReloadUrl.isEmpty()
                ? ""
                : (rawReloadUrl.contains("?") ? "&" : "?") + "reloadURL=" + SafeEncode.forUriComponent(rawReloadUrl);
        String baseReloadUrl = rawReloadUrl + reloadQuery;

        int numItems = dao.numItems();
        String manageItems = "";
        int numToDisplay;
        boolean xpanded = false;
        Integer parsedLimit = parseNonNegativeInt(numToDisplayParam);
        if (parsedLimit != null) {
            numToDisplay = parsedLimit;
            if (numItems > numToDisplay && !baseReloadUrl.isEmpty()) {
                manageItems = baseReloadUrl + "&cmd=" + SafeEncode.forUriComponent(div);
            }
        } else {
            numToDisplay = numItems;
            if (numToDisplay > DISPLAY_THRESHOLD) {
                xpanded = true;
            }
        }
        String safeDivId = nullToEmpty(dao.getDivId());

        List<FolderGroup> folders = new ArrayList<>();
        List<NavRow> rows = new ArrayList<>();
        int numDisplayed;

        if (dao.isFiledInFolders()) {
            numDisplayed = buildFolders(dao, safeNavbarName, baseReloadUrl, safeDivId, effectiveLocale, folders);
        } else if ("docs".equals(safeNavbarName) || "eConsult".equals(safeNavbarName)) {
            List<NavBarDisplayDAO.Item> ordered = new ArrayList<>(numItems);
            for (int idx = 0; idx < numItems; idx++) {
                ordered.add(dao.getItem(idx));
            }
            numDisplayed = buildRows(ordered, numToDisplay, 0, manageItems, xpanded, numItems,
                    baseReloadUrl, safeDivId, safeNavbarName, effectiveLocale, rows);
        } else {
            List<NavBarDisplayDAO.Item> current = new ArrayList<>();
            List<NavBarDisplayDAO.Item> pastDates = new ArrayList<>();
            List<NavBarDisplayDAO.Item> noDates = new ArrayList<>();
            Calendar threshold = Calendar.getInstance();
            threshold.add(Calendar.MONTH, -3);
            Date threeMonthsAgo = threshold.getTime();
            for (int idx = 0; idx < numItems; idx++) {
                NavBarDisplayDAO.Item item = dao.getItem(idx);
                Date date = item.getDate();
                if (date == null) {
                    noDates.add(item);
                } else if (date.compareTo(threeMonthsAgo) < 0) {
                    pastDates.add(item);
                } else {
                    current.add(item);
                }
            }
            numDisplayed = buildRows(noDates, numToDisplay, 0, manageItems, xpanded, numItems,
                    baseReloadUrl, safeDivId, safeNavbarName, effectiveLocale, rows);
            if (numDisplayed < numToDisplay) {
                numDisplayed += buildRows(current, numToDisplay, numDisplayed, manageItems, xpanded, numItems,
                        baseReloadUrl, safeDivId, safeNavbarName, effectiveLocale, rows);
            }
            if (numDisplayed < numToDisplay) {
                numDisplayed += buildRows(pastDates, numToDisplay, numDisplayed, manageItems, xpanded, numItems,
                        baseReloadUrl, safeDivId, safeNavbarName, effectiveLocale, rows);
            }
        }

        return new CarlosLeftNavBarViewModel(
                safeNavbarName,
                safeNavbarName + "list",
                safeNavbarName + "num",
                nullToEmpty(dao.getReloadUrl()),
                leftHeading,
                hasHeadingColour,
                headingStyle,
                spacerHeadingStyle,
                rh,
                showAddButton,
                numMenuItems > 0,
                rightAction,
                "menu" + rh,
                "menuTitle" + rh,
                menuStyle,
                dao.getMenuHeader(),
                menuItems,
                leftHeadingKind,
                leftAction,
                dao.isFiledInFolders(),
                folders,
                rows,
                numDisplayed,
                hasAutoComplete,
                autoCompletePayload);
    }

    private int buildFolders(NavBarDisplayDAO dao,
                             String navbarName,
                             String baseReloadUrl,
                             String cmd,
                             Locale locale,
                             List<FolderGroup> out) {
        Map<String, List<NavBarDisplayDAO.Item>> grouped = new LinkedHashMap<>();
        for (int idx = 0; idx < dao.numItems(); idx++) {
            NavBarDisplayDAO.Item item = dao.getItem(idx);
            grouped.computeIfAbsent(nullToEmpty(item.getFolder()), ignored -> new ArrayList<>()).add(item);
        }
        List<String> names = new ArrayList<>(grouped.keySet());
        Collator collator = Collator.getInstance(locale);
        collator.setStrength(Collator.PRIMARY);
        names.sort(collator);

        int rowOffset = 0;
        int folderIndex = 0;
        for (String name : names) {
            List<NavBarDisplayDAO.Item> items = grouped.get(name);
            List<NavRow> folderRows = new ArrayList<>(items.size());
            buildRows(items, rowOffset + items.size(), rowOffset, "", false, rowOffset + items.size(),
                    baseReloadUrl, cmd, navbarName, locale, folderRows);
            out.add(new FolderGroup(name, items.size(), navbarName + "folder" + folderIndex, folderRows));
            rowOffset += items.size();
            folderIndex++;
        }
        return folderIndex;
    }

    private int buildRows(List<NavBarDisplayDAO.Item> items,
                          int numToDisplay,
                          int numDisplayed,
                          String expandReloadUrl,
                          boolean xpanded,
                          int numItems,
                          String baseReloadUrl,
                          String cmd,
                          String navbarName,
                          Locale locale,
                          List<NavRow> out) {
        int remaining = numToDisplay - numDisplayed;
        int total = Math.min(items.size(), Math.max(0, remaining));
        int curNum = numDisplayed;
        int j;
        for (j = 0; j < total; j++) {
            NavBarDisplayDAO.Item item = items.get(j);
            String colourValue = sanitizeColour(item.getColour());
            String bgValue = sanitizeColour(item.getBgColour());
            String colourDecl = colourValue.isEmpty() ? "" : "color: " + colourValue + ";";
            String bgDecl = bgValue.isEmpty() ? "background-color: #f3f3f3;" : "background-color: " + bgValue + ";";
            String dateColour = "background-color: white;";
            String rowStyle;
            if ((j % 2) == 0) {
                rowStyle = ROW_BASE_STYLE + " " + bgDecl;
                dateColour = bgDecl;
            } else {
                rowStyle = ROW_BASE_STYLE;
            }

            String controlKind;
            String controlTitle = "";
            String controlReloadUrl = "";
            if (curNum == 0 && xpanded) {
                controlKind = CarlosLeftNavBarViewModel.CONTROL_COLLAPSE;
            } else if (j == (remaining - 1) && xpanded) {
                controlKind = CarlosLeftNavBarViewModel.CONTROL_COLLAPSE;
            } else if (j == (remaining - 1) && numItems > (curNum + 1)) {
                controlKind = CarlosLeftNavBarViewModel.CONTROL_EXPAND;
                controlTitle = (numItems - j - 1) + " more items";
                controlReloadUrl = expandReloadUrl;
            } else {
                controlKind = CarlosLeftNavBarViewModel.CONTROL_NONE;
            }
            String controlImgId = "img" + navbarName + curNum;
            curNum++;

            String controlStyle = CONTROL_BASE_STYLE + dateColour + CONTROL_TAIL_STYLE;
            String dateSpanStyle = DATE_SPAN_BASE_STYLE + dateColour + DATE_SPAN_TAIL_STYLE;
            String linkStyle = colourDecl + LINK_LAYOUT_STYLE;

            NavAction action;
            boolean externalLink = false;
            if (item.isURLJavaScript()) {
                action = parseItemPopupAction(item.getURL(), baseReloadUrl, cmd);
            } else {
                String safeExternal = sanitizeExternalUrl(item.getURL());
                if (safeExternal.isEmpty()) {
                    action = NavAction.noop();
                } else {
                    action = NavAction.external(safeExternal);
                    externalLink = true;
                }
            }

            boolean hasDateDisplay = item.getDate() != null || item.getDateText() != null;
            String valueText = item.getValue() == null ? "" : item.getValue().trim();
            String dateDisplay = "";
            if (hasDateDisplay) {
                dateDisplay = item.getDateText() == null
                        ? DateUtils.getDate(item.getDate(), DATE_FORMAT, locale)
                        : item.getDateText();
            }

            out.add(new NavRow(
                    controlKind,
                    controlImgId,
                    controlTitle,
                    controlReloadUrl,
                    DISPLAY_THRESHOLD,
                    rowStyle,
                    controlStyle,
                    dateSpanStyle,
                    linkStyle,
                    colourDecl,
                    nullToEmpty(item.getLinkTitle()),
                    parseTitleNodes(item.getTitle()),
                    action,
                    externalLink,
                    hasDateDisplay,
                    valueText,
                    nullToEmpty(dateDisplay)));
        }
        return j;
    }

    private NavAction popupAction(NavBarDisplayDAO.PopupConfig cfg,
                                  boolean trackHeadingPopups,
                                  String reloadUrl,
                                  String divId,
                                  String menuCallback) {
        String safeUrl = sanitizeLocalUrl(cfg.url());
        if (safeUrl.isEmpty()) {
            return NavAction.noop();
        }
        return NavAction.popup(cfg.width(), cfg.height(), false, false,
                nullToEmpty(cfg.windowName()), safeUrl,
                trackHeadingPopups, nullToEmpty(divId), sanitizeLocalUrl(reloadUrl), menuCallback);
    }

    private NavAction parseItemPopupAction(String rawAction, String baseReloadUrl, String cmd) {
        NavAction parsed = parseAction(rawAction, true);
        if (!CarlosLeftNavBarViewModel.ACTION_POPUP.equals(parsed.kind())) {
            return parsed;
        }
        String trackedReload = baseReloadUrl.isEmpty() ? ""
                : baseReloadUrl + "&numToDisplay=" + DISPLAY_THRESHOLD
                        + "&cmd=" + SafeEncode.forUriComponent(nullToEmpty(cmd));
        return NavAction.popup(
                parsed.width(), parsed.height(), parsed.screenWidth(), parsed.screenHeight(),
                parsed.windowName(), parsed.url(),
                !trackedReload.isEmpty(), nullToEmpty(cmd), trackedReload, "");
    }

    /**
     * Parses a legacy JavaScript action expression into a structured, non-executable {@link NavAction}.
     * Unrecognized or unsafe expressions fail closed to {@link NavAction#noop()}.
     */
    static NavAction parseAction(String raw, boolean allowFilterAndAlert) {
        if (raw == null) {
            return NavAction.noop();
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty() || RETURN_FALSE_ONLY.matcher(trimmed).matches()) {
            return NavAction.noop();
        }
        if (CLEAR_ISSUE_FILTER_STATEMENT.equals(trimmed)) {
            return allowFilterAndAlert ? NavAction.clearIssueFilter() : NavAction.noop();
        }
        Matcher showMenuMatcher = SHOW_MENU_CALL.matcher(trimmed);
        if (showMenuMatcher.matches()) {
            String menuId = showMenuMatcher.group(1);
            return MENU_ID.matcher(menuId).matches() ? NavAction.showMenu(menuId) : NavAction.noop();
        }
        if (allowFilterAndAlert) {
            Matcher setIssueMatcher = SET_ISSUE_CALL.matcher(trimmed);
            if (setIssueMatcher.matches()) {
                String issueId = setIssueMatcher.group(1);
                return NUMERIC_ID.matcher(issueId).matches() ? NavAction.setIssueFilter(issueId) : NavAction.noop();
            }
            Matcher alertMatcher = ALERT_CALL.matcher(trimmed);
            if (alertMatcher.matches()) {
                return NavAction.alert(unescapeJsString(alertMatcher.group(1)));
            }
        }
        if (trimmed.startsWith(OPEN_FORM_PREFIX) && trimmed.endsWith(");")) {
            return parseOpenEncounterForm(trimmed.substring(OPEN_FORM_PREFIX.length(), trimmed.length() - 2));
        }
        Matcher popupMatcher = POPUP_CALL.matcher(trimmed);
        if (popupMatcher.matches()) {
            String widthToken = popupMatcher.group(1);
            String heightToken = popupMatcher.group(2);
            boolean screenWidth = "window.screen.width".equals(widthToken);
            boolean screenHeight = "window.screen.height".equals(heightToken);
            int width = screenWidth ? 0 : parsePositiveIntOrZero(widthToken);
            int height = screenHeight ? 0 : parsePositiveIntOrZero(heightToken);
            String windowName = unescapeJsString(popupMatcher.group(3));
            String url = sanitizeLocalUrl(unescapeJsString(popupMatcher.group(4)));
            if (url.isEmpty()) {
                return NavAction.noop();
            }
            return NavAction.popup(width, height, screenWidth, screenHeight, windowName, url,
                    false, "", "", "");
        }
        return NavAction.noop();
    }

    private static NavAction parseOpenEncounterForm(String jsonArray) {
        try {
            List<String> args = JSON.readValue(jsonArray, STRING_LIST);
            if (args == null || args.size() != 3 || args.stream().anyMatch(Objects::isNull)) {
                return NavAction.noop();
            }
            String url = sanitizeLocalUrl(args.get(0));
            if (url.isEmpty()) {
                return NavAction.noop();
            }
            return NavAction.openEncounterForm(url, args.get(1), args.get(2));
        } catch (Exception ignored) {
            return NavAction.noop();
        }
    }

    /**
     * Parses HTML item titles into allowlisted {@link TitleNode} elements using jsoup.
     * Drops scripts, event handlers, links, images, styles, and unknown container wrappers while
     * preserving safe formatting, icon classes, ARIA attributes, and all literal text.
     */
    static List<TitleNode> parseTitleNodes(String rawHtml) {
        if (rawHtml == null || rawHtml.isEmpty()) {
            return List.of();
        }
        Document doc = Jsoup.parseBodyFragment(rawHtml);
        List<TitleNode> result = new ArrayList<>();
        for (Node child : doc.body().childNodes()) {
            appendTitleNode(child, result, 0, "");
        }
        return result;
    }

    private static void appendTitleNode(Node node, List<TitleNode> out, int depth, String inheritedStyle) {
        if (node instanceof TextNode textNode) {
            String text = textNode.getWholeText();
            if (!text.isEmpty()) {
                if (inheritedStyle.isEmpty()) {
                    out.add(TitleNode.textNode(text));
                } else {
                    out.add(new TitleNode("span", text, "", inheritedStyle, "", "", "", "", List.of()));
                }
            }
            return;
        }
        if (!(node instanceof Element element)) {
            return;
        }
        String rawTag = element.tagName().toLowerCase(Locale.ROOT);
        if (DROPPED_TITLE_TAGS.contains(rawTag)) {
            return;
        }
        if ("br".equals(rawTag)) {
            out.add(TitleNode.breakNode());
            return;
        }
        String tag = switch (rawTag) {
            case "b", "i", "span" -> rawTag;
            case "font", "strong", "em", "u", "s", "del", "small", "sub", "sup", "abbr" -> "span";
            default -> rawTag;
        };
        if (!ALLOWED_TITLE_TAGS.contains(rawTag)) {
            // Unwrap unknown non-dangerous containers so stored plain text is never lost.
            for (Node child : element.childNodes()) {
                appendTitleNode(child, out, depth, inheritedStyle);
            }
            return;
        }

        String cssClass = sanitizeCssClasses(element.attr("class"));
        String style = sanitizeInlineStyle(element.attr("style"), "font".equals(rawTag) ? element.attr("color") : "");
        String rawTagStyle = rawTag.equals(tag) ? "" : styleForTag(rawTag);
        String combinedStyle = mergeStyles(inheritedStyle, mergeStyles(style, rawTagStyle));
        String role = sanitizeRole(element.attr("role"));
        String ariaLabel = element.attr("aria-label");
        String ariaHidden = sanitizeAriaHidden(element.attr("aria-hidden"));
        String title = element.attr("title");

        if (depth >= 1) {
            // Collapse depth >= 2 by folding tag semantics into validated CSS style on leaf spans.
            String tagStyle = rawTag.equals(tag) ? mergeStyles(combinedStyle, styleForTag(rawTag)) : combinedStyle;
            if (element.childNodeSize() == 0) {
                if (!cssClass.isEmpty() || !role.isEmpty() || !ariaLabel.isEmpty() || !ariaHidden.isEmpty() || !title.isEmpty()) {
                    out.add(new TitleNode(tag, "", cssClass, combinedStyle, role, ariaLabel, ariaHidden, title, List.of()));
                }
                return;
            }
            if (element.childrenSize() == 0) {
                String text = textOfChildren(element);
                String leafTag = styleForTag(rawTag).isEmpty() ? tag : "span";
                out.add(new TitleNode(leafTag, text, cssClass, tagStyle, role, ariaLabel, ariaHidden, title, List.of()));
                return;
            }
            for (Node child : element.childNodes()) {
                appendTitleNode(child, out, depth + 1, tagStyle);
            }
            return;
        }

        if (element.childNodeSize() == 0) {
            out.add(new TitleNode(tag, "", cssClass, combinedStyle, role, ariaLabel, ariaHidden, title, List.of()));
            return;
        }
        if (element.childrenSize() == 0) {
            out.add(new TitleNode(tag, textOfChildren(element), cssClass, combinedStyle, role, ariaLabel, ariaHidden, title, List.of()));
            return;
        }
        List<TitleNode> children = new ArrayList<>();
        for (Node child : element.childNodes()) {
            appendTitleNode(child, children, depth + 1, "");
        }
        out.add(new TitleNode(tag, "", cssClass, combinedStyle, role, ariaLabel, ariaHidden, title, children));
    }

    private static String textOfChildren(Element element) {
        StringBuilder sb = new StringBuilder();
        for (Node child : element.childNodes()) {
            if (child instanceof TextNode textNode) {
                sb.append(textNode.getWholeText());
            }
        }
        return sb.toString();
    }

    private static String styleForTag(String tag) {
        return switch (tag) {
            case "b", "strong" -> "font-weight: bold;";
            case "i", "em" -> "font-style: italic;";
            case "u" -> "text-decoration: underline;";
            case "s", "del" -> "text-decoration: line-through;";
            case "small" -> "font-size: smaller;";
            case "sub" -> "vertical-align: sub; font-size: smaller;";
            case "sup" -> "vertical-align: super; font-size: smaller;";
            default -> "";
        };
    }

    private static String mergeStyles(String first, String second) {
        if (first.isEmpty()) {
            return second;
        }
        if (second.isEmpty()) {
            return first;
        }
        return first + " " + second;
    }

    private static String sanitizeCssClasses(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        List<String> valid = new ArrayList<>();
        for (String token : raw.trim().split("\\s+")) {
            if (CSS_CLASS_TOKEN.matcher(token).matches()) {
                valid.add(token);
            }
        }
        return String.join(" ", valid);
    }

    private static String sanitizeRole(String raw) {
        if (raw == null) {
            return "";
        }
        String trimmed = raw.trim().toLowerCase(Locale.ROOT);
        return ALLOWED_ROLES.contains(trimmed) ? trimmed : "";
    }

    private static String sanitizeAriaHidden(String raw) {
        if (raw == null) {
            return "";
        }
        String trimmed = raw.trim().toLowerCase(Locale.ROOT);
        return ("true".equals(trimmed) || "false".equals(trimmed)) ? trimmed : "";
    }

    private static String sanitizeInlineStyle(String rawStyle, String fontColor) {
        StringBuilder sb = new StringBuilder();
        if (rawStyle != null && !rawStyle.isBlank()) {
            for (String declaration : rawStyle.split(";")) {
                int colon = declaration.indexOf(':');
                if (colon <= 0) {
                    continue;
                }
                String prop = declaration.substring(0, colon).trim().toLowerCase(Locale.ROOT);
                String value = declaration.substring(colon + 1).trim();
                String normalized = switch (prop) {
                    case "color", "background-color" -> sanitizeColour(value);
                    case "font-weight" -> FONT_WEIGHT_VALUE.matcher(value.toLowerCase(Locale.ROOT)).matches()
                            ? value.toLowerCase(Locale.ROOT) : "";
                    case "font-style" -> FONT_STYLE_VALUE.matcher(value.toLowerCase(Locale.ROOT)).matches()
                            ? value.toLowerCase(Locale.ROOT) : "";
                    case "text-decoration" -> TEXT_DECORATION_VALUE.matcher(value.toLowerCase(Locale.ROOT)).matches()
                            ? value.toLowerCase(Locale.ROOT) : "";
                    default -> "";
                };
                if (!normalized.isEmpty()) {
                    if (!sb.isEmpty()) {
                        sb.append(' ');
                    }
                    sb.append(prop).append(": ").append(normalized).append(';');
                }
            }
        }
        if (fontColor != null && !fontColor.isBlank()) {
            String safeColor = sanitizeColour(fontColor);
            if (!safeColor.isEmpty()) {
                if (!sb.isEmpty()) {
                    sb.append(' ');
                }
                sb.append("color: ").append(safeColor).append(';');
            }
        }
        return sb.toString();
    }

    /** Validates a CSS hex or named colour, stripping trailing semicolons and normalizing bare hex. */
    static String sanitizeColour(String raw) {
        if (raw == null) {
            return "";
        }
        String trimmed = raw.trim();
        while (trimmed.endsWith(";")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1).trim();
        }
        if (trimmed.isEmpty()) {
            return "";
        }
        Matcher hex = HEX_COLOUR.matcher(trimmed);
        if (hex.matches()) {
            return "#" + hex.group(1);
        }
        if (NAMED_COLOUR.matcher(trimmed).matches()) {
            return trimmed;
        }
        return "";
    }

    /** Validates a same-origin/relative path URL for popups, encounter forms, and navbar reloads. */
    static String sanitizeLocalUrl(String raw) {
        if (raw == null) {
            return "";
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty() || CONTROL_CHARS.matcher(trimmed).find()) {
            return "";
        }
        if (trimmed.startsWith("//") || trimmed.contains("\\")) {
            return "";
        }
        String lower = trimmed.toLowerCase(Locale.ROOT);
        if (lower.startsWith("javascript:") || lower.startsWith("vbscript:") || lower.startsWith("data:")) {
            return "";
        }
        int schemeEnd = trimmed.indexOf(':');
        if (schemeEnd >= 0) {
            int pathStart = indexOfFirst(trimmed, '/', '?', '#');
            if (pathStart < 0 || schemeEnd < pathStart) {
                if (SCHEME_PREFIX.matcher(trimmed).find()) {
                    return "";
                }
            }
        }
        return trimmed;
    }

    /** Validates an external {@code http://}/{@code https://} URL or safe relative path. */
    static String sanitizeExternalUrl(String raw) {
        if (raw == null) {
            return "";
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty() || CONTROL_CHARS.matcher(trimmed).find()) {
            return "";
        }
        String lower = trimmed.toLowerCase(Locale.ROOT);
        if (lower.startsWith("http://") || lower.startsWith("https://")) {
            try {
                URI uri = URI.create(trimmed);
                if (uri.getHost() != null && !uri.getHost().isBlank()) {
                    return trimmed;
                }
            } catch (IllegalArgumentException ignored) {
                return "";
            }
            return "";
        }
        return sanitizeLocalUrl(trimmed);
    }

    private static String sanitizeMenuCallback(String raw) {
        if (raw == null) {
            return "";
        }
        String trimmed = raw.trim();
        return ALLOWED_MENU_CALLBACKS.contains(trimmed) ? trimmed : "";
    }

    private static String resolveRawReloadUrl(String reloadUrlParam, String daoReloadUrl) {
        String candidate = (reloadUrlParam == null || reloadUrlParam.isBlank()) ? daoReloadUrl : reloadUrlParam;
        String safe = sanitizeLocalUrl(candidate);
        if (!safe.isEmpty()) {
            return safe;
        }
        return sanitizeLocalUrl(daoReloadUrl);
    }

    private static String unescapeJsString(String escaped) {
        if (escaped == null || escaped.indexOf('\\') < 0) {
            return escaped == null ? "" : escaped;
        }
        Matcher matcher = JS_ESCAPE.matcher(escaped);
        StringBuilder sb = new StringBuilder(escaped.length());
        while (matcher.find()) {
            String replacement;
            if (matcher.group(2) != null) {
                replacement = String.valueOf((char) Integer.parseInt(matcher.group(2), 16));
            } else if (matcher.group(3) != null) {
                replacement = String.valueOf((char) Integer.parseInt(matcher.group(3), 16));
            } else {
                replacement = matcher.group(4);
            }
            matcher.appendReplacement(sb, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(sb);
        return sb.toString();
    }

    private static Integer parseNonNegativeInt(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String trimmed = raw.trim();
        if (!NUMERIC_ID.matcher(trimmed).matches()) {
            return null;
        }
        try {
            int value = Integer.parseInt(trimmed);
            return value >= 0 ? value : null;
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static int parsePositiveIntOrZero(String raw) {
        Integer value = parseNonNegativeInt(raw);
        return value == null ? 0 : value;
    }

    private static int indexOfFirst(String text, char c1, char c2, char c3) {
        int best = -1;
        for (char c : new char[]{c1, c2, c3}) {
            int idx = text.indexOf(c);
            if (idx >= 0 && (best < 0 || idx < best)) {
                best = idx;
            }
        }
        return best;
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
