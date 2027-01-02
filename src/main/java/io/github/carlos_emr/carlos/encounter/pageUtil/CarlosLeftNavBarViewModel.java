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

import java.util.List;

/**
 * Immutable view model for {@code WEB-INF/jsp/encounter/LeftNavBarDisplay.jsp}.
 *
 * <p>Holds validated colours, structured popup/filter actions, allowlisted title markup nodes,
 * folder groups, and auto-complete payloads so the JSP renders purely with JSTL and OWASP encoders
 * without scriptlets or inline JavaScript.</p>
 *
 * @since 2027-01-01
 */
public record CarlosLeftNavBarViewModel(
        String navbarName,
        String listId,
        String numInputId,
        String reloadUrl,
        String leftHeading,
        boolean hasHeadingColour,
        String headingStyle,
        String spacerHeadingStyle,
        String rightHeadingId,
        boolean showAddButton,
        boolean rightEventIsHover,
        NavAction rightAction,
        String menuId,
        String menuTitleId,
        String menuStyle,
        String menuHeader,
        List<MenuItem> menuItems,
        String leftHeadingKind,
        NavAction leftAction,
        boolean filedInFolders,
        List<FolderGroup> folders,
        List<NavRow> rows,
        int numDisplayed,
        boolean hasAutoComplete,
        AutoCompletePayload autoCompletePayload) {

    /** Action kinds rendered as structured JSON data attributes instead of executable JavaScript. */
    public static final String ACTION_NOOP = "NOOP";
    public static final String ACTION_POPUP = "POPUP";
    public static final String ACTION_SHOW_MENU = "SHOW_MENU";
    public static final String ACTION_CLEAR_ISSUE_FILTER = "CLEAR_ISSUE_FILTER";
    public static final String ACTION_SET_ISSUE_FILTER = "SET_ISSUE_FILTER";
    public static final String ACTION_ALERT = "ALERT";
    public static final String ACTION_OPEN_ENCOUNTER_FORM = "OPEN_ENCOUNTER_FORM";
    public static final String ACTION_EXTERNAL = "EXTERNAL";

    /** Row expand/collapse control kinds. */
    public static final String CONTROL_NONE = "NONE";
    public static final String CONTROL_EXPAND = "EXPAND";
    public static final String CONTROL_COLLAPSE = "COLLAPSE";

    /** Left heading control kinds. */
    public static final String HEADING_POPUP = "POPUP";
    public static final String HEADING_CLEAR_ISSUE_FILTER = "CLEAR_ISSUE_FILTER";
    public static final String HEADING_ACTION = "ACTION";

    public CarlosLeftNavBarViewModel {
        menuItems = List.copyOf(menuItems);
        folders = List.copyOf(folders);
        rows = List.copyOf(rows);
    }

    /**
     * Structured, non-executable description of a navbar link or button action.
     *
     * @param kind           one of the {@code ACTION_*} constants
     * @param width          popup width in pixels when {@code screenWidth} is {@code false}
     * @param height         popup height in pixels when {@code screenHeight} is {@code false}
     * @param screenWidth    {@code true} when popup width uses {@code window.screen.width}
     * @param screenHeight   {@code true} when popup height uses {@code window.screen.height}
     * @param windowName     popup window name
     * @param url            validated same-origin/relative popup URL or encounter form URL
     * @param menuId         validated menu suffix for {@code showMenu}
     * @param formName       encounter form display name for {@code openEncounterForm}
     * @param issueId        numeric issue ID for {@code setIssueCheckbox}
     * @param message        plain-text alert message for {@code alert}
     * @param trackWindow    whether opening this popup registers a {@code reloadWindows} entry
     * @param trackDivId     module element ID to reload when the popup closes
     * @param trackReloadUrl validated relative URL to reload when the popup closes
     * @param menuCallback   allowlisted callback function name (e.g. {@code "measurementLoaded"})
     * @param externalUrl    validated external {@code http://}/{@code https://} or local URL
     */
    public record NavAction(
            String kind,
            int width,
            int height,
            boolean screenWidth,
            boolean screenHeight,
            String windowName,
            String url,
            String menuId,
            String formName,
            String issueId,
            String message,
            boolean trackWindow,
            String trackDivId,
            String trackReloadUrl,
            String menuCallback,
            String externalUrl) {

        public static NavAction noop() {
            return new NavAction(ACTION_NOOP, 0, 0, false, false, "", "", "", "", "", "",
                    false, "", "", "", "");
        }

        public static NavAction popup(int width, int height, boolean screenWidth, boolean screenHeight,
                                      String windowName, String url,
                                      boolean trackWindow, String trackDivId, String trackReloadUrl,
                                      String menuCallback) {
            return new NavAction(ACTION_POPUP, width, height, screenWidth, screenHeight,
                    windowName, url, "", "", "", "",
                    trackWindow, trackDivId, trackReloadUrl, menuCallback, "");
        }

        public static NavAction showMenu(String menuId) {
            return new NavAction(ACTION_SHOW_MENU, 0, 0, false, false, "", "", menuId, "", "", "",
                    false, "", "", "", "");
        }

        public static NavAction clearIssueFilter() {
            return new NavAction(ACTION_CLEAR_ISSUE_FILTER, 0, 0, false, false, "", "", "", "", "", "",
                    false, "", "", "", "");
        }

        public static NavAction setIssueFilter(String issueId) {
            return new NavAction(ACTION_SET_ISSUE_FILTER, 0, 0, false, false, "", "", "", "", issueId, "",
                    false, "", "", "", "");
        }

        public static NavAction alert(String message) {
            return new NavAction(ACTION_ALERT, 0, 0, false, false, "", "", "", "", "", message,
                    false, "", "", "", "");
        }

        public static NavAction openEncounterForm(String url, String windowName, String formName) {
            return new NavAction(ACTION_OPEN_ENCOUNTER_FORM, 0, 0, false, false, windowName, url, "",
                    formName, "", "", false, "", "", "", "");
        }

        public static NavAction external(String externalUrl) {
            return new NavAction(ACTION_EXTERNAL, 0, 0, false, false, "", "", "", "", "", "",
                    false, "", "", "", externalUrl);
        }
    }

    /**
     * One entry in the module heading's popup menu.
     *
     * @param cssClass          {@code menuItemleft} or {@code menuItemright}
     * @param text              plain-text label
     * @param action            structured click action
     * @param encounterFormItem {@code true} when {@code data-encounter-form-*} attributes apply
     * @param formUrl           validated encounter form URL
     * @param formWindow        encounter form window name
     * @param formName          encounter form display name
     * @param lineBreakAfter    whether a {@code <br>} follows this link
     */
    public record MenuItem(
            String cssClass,
            String text,
            NavAction action,
            boolean encounterFormItem,
            String formUrl,
            String formWindow,
            String formName,
            boolean lineBreakAfter) {
    }

    /**
     * Sanitized HTML node for an item title, preserving allowlisted inline formatting and icon
     * accessibility attributes while encoding every text value in the JSP.
     *
     * @param tag        {@code text}, {@code br}, or an allowlisted formatting/icon tag name
     * @param text       plain text content when {@code children} is empty
     * @param cssClass   validated space-separated CSS class tokens
     * @param cssStyle   validated CSS inline declarations
     * @param role       allowlisted ARIA role
     * @param ariaLabel  plain-text ARIA label
     * @param ariaHidden {@code "true"}, {@code "false"}, or empty
     * @param title      plain-text tooltip title
     * @param children   nested nodes (at most one level below top-level nodes)
     */
    public record TitleNode(
            String tag,
            String text,
            String cssClass,
            String cssStyle,
            String role,
            String ariaLabel,
            String ariaHidden,
            String title,
            List<TitleNode> children) {

        public TitleNode {
            children = List.copyOf(children);
        }

        public static TitleNode textNode(String text) {
            return new TitleNode("text", text, "", "", "", "", "", "", List.of());
        }

        public static TitleNode breakNode() {
            return new TitleNode("br", "", "", "", "", "", "", "", List.of());
        }
    }

    /**
     * One rendered row inside a module list or folder list.
     *
     * @param controlKind      one of {@code CONTROL_NONE}, {@code CONTROL_EXPAND}, {@code CONTROL_COLLAPSE}
     * @param controlImgId     image element ID (e.g. {@code imgdocs0})
     * @param controlTitle     tooltip text for expand links (e.g. {@code "3 more items"})
     * @param controlReloadUrl reload URL passed to {@code loadDiv} on expand
     * @param controlThreshold collapse threshold passed to {@code listDisplay}
     * @param rowStyle         validated inline CSS style for the {@code <li>}
     * @param controlStyle     validated inline CSS style for the expand/collapse link
     * @param dateSpanStyle    validated inline CSS style for the trailing date {@code <span>}
     * @param linkStyle        validated inline CSS style for the title {@code <a>}
     * @param dateLinkStyle    validated inline CSS style for the date {@code <a>}
     * @param linkTitle        plain-text tooltip for both row links
     * @param titleNodes       sanitized title markup nodes
     * @param action           structured click action
     * @param externalLink     {@code true} when rendered as a {@code target="_blank"} external link
     * @param hasDateDisplay   {@code true} when value/date span should be rendered
     * @param valueText        plain-text measurement value preview
     * @param dateDisplay      formatted date string or custom {@code dateText}
     */
    public record NavRow(
            String controlKind,
            String controlImgId,
            String controlTitle,
            String controlReloadUrl,
            int controlThreshold,
            String rowStyle,
            String controlStyle,
            String dateSpanStyle,
            String linkStyle,
            String dateLinkStyle,
            String linkTitle,
            List<TitleNode> titleNodes,
            NavAction action,
            boolean externalLink,
            boolean hasDateDisplay,
            String valueText,
            String dateDisplay) {

        public NavRow {
            titleNodes = List.copyOf(titleNodes);
        }
    }

    /**
     * A collapsible folder holding rows sorted by folder name in the viewer's locale.
     *
     * @param name      plain-text folder label
     * @param itemCount number of rows inside the folder
     * @param listId    unique HTML ID of the nested {@code <ul>}
     * @param rows      rows in controller-supplied order
     */
    public record FolderGroup(String name, int itemCount, String listId, List<NavRow> rows) {
        public FolderGroup {
            rows = List.copyOf(rows);
        }
    }

    /**
     * Auto-complete item serialized into {@code data-autocomplete}.
     *
     * @param key          display key
     * @param jsExpression action string consumed by {@code openChartMenuItem}
     * @param bgColour     background colour token
     */
    public record AutoCompleteEntry(String key, String jsExpression, String bgColour) {
    }

    /**
     * Auto-complete payload read by {@code carlosLeftNavBarDisplay.js}.
     *
     * @param navbarName module name
     * @param forms      {@code true} when {@code replaceEncounterFormCompletions} must be called
     * @param items      entries to register
     */
    public record AutoCompletePayload(String navbarName, boolean forms, List<AutoCompleteEntry> items) {
        public AutoCompletePayload {
            items = List.copyOf(items);
        }
    }
}
