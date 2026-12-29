/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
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


package io.github.carlos_emr.carlos.billings.ca.on.web;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageAttribute;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.commn.dao.CSSStylesDAO;
import io.github.carlos_emr.carlos.commn.model.CssStyle;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Struts action for viewing, creating, editing, and deleting Ontario billing CSS style
 * snippets used by the legacy billing UI.
 *
 * <p>The action still routes by {@code method=} to stay compatible with the
 * existing JSP, but read and write paths are split by privilege and POST
 * guards so the operational contract remains explicit.</p>
 */
@PageController
public class ManageCssController extends PageSupport {
    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();

    private final transient CSSStylesDAO cssStylesDao;
    private final transient SecurityInfoManager securityInfoManager;

    /**
     * Creates the action with Spring-managed collaborators for Struts instantiation.
     */
    public ManageCssController() {
        this(SpringUtils.getBean(CSSStylesDAO.class),
                SpringUtils.getBean(SecurityInfoManager.class));
    }

    /**
     * Creates the action with explicit collaborators for dependency injection and testing.
     *
     * @param cssStylesDao CSSStylesDAO the injected collaborator
     * @param securityInfoManager SecurityInfoManager the injected collaborator
     */
    public ManageCssController(CSSStylesDAO cssStylesDao, SecurityInfoManager securityInfoManager) {
        this.cssStylesDao = cssStylesDao;
        this.securityInfoManager = securityInfoManager;
    }

    /** Dispatch the legacy style-management screen to render, save, or delete flows. */
    @RequestMapping(path = "/admin/manageCSSStyles", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "init", view = "/WEB-INF/jsp/admin/manageCSSStyles.jsp")
    public String execute() throws Exception {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null) {
            throw new SecurityException("missing session");
        }

        String method = request.getParameter("method");
        if ("save".equals(method)) {
            return save();
        } else if ("delete".equals(method)) {
            return delete();
        }
        // Default render path: gate on _admin/r before any DAO read. The
        // per-method save()/delete() paths still gate independently on
        // _admin/w because mutation writes need the stronger privilege.
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin", "r", null)) {
            throw new SecurityException("missing required sec object (_admin)");
        }
        styles = cssStylesDao.findAll();
        return "init";
    }

    /** Persist a new or edited CSS style after privilege and POST checks succeed. */
    public String save() {
        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_admin", "w", null)) {
            throw new SecurityException("missing required sec object (_admin)");
        }
        // Mutation: persist or merge cssStyle. CSRFGuard's body-token check
        // only fires on non-GET; without an explicit POST gate a forged GET
        // URL would bypass it. Mirrors the pattern used by sibling 2Actions.
        if (!BillingRequestGuards.requirePost(request, response)) {
            return NONE;
        }

        CssStyle cssStyle = null;
        boolean newStyle = false;
        List<CssStyle> styles = cssStylesDao.findAll();

        if (styleName == null || styleName.isBlank() || styleName.length() > 255) {
            addActionError(getText("admin.manageCodeStyles.invalidName"));
        }
        if (!BillingCodeStyleValidator.isSupported(styleText)) {
            addActionError(getText("admin.manageCodeStyles.invalidDeclarations"));
        }
        if (hasActionErrors()) {
            this.setStyles(styles);
            return "init";
        }

        if ("-1".equals(selectedStyle)) {
            cssStyle = new CssStyle();
            cssStyle.setStatus(CssStyle.ACTIVE);
            newStyle = true;
        } else {
            cssStyle = findSelectedStyle(styles);
            // No-match guard: surface a clean validation message instead
            // of letting the next field-set NPE without an operator signal.
            if (cssStyle == null) {
                warnMissingStyle("save");
                addActionError("CSS style not found.");
                this.setStyles(styles);
                return "init";
            }
        }

        cssStyle.setName(this.getStyleName());
        cssStyle.setStyle(this.getStyleText());

        if (newStyle) {
            cssStylesDao.persist(cssStyle);
            styles.add(cssStyle);
        } else {
            cssStylesDao.merge(cssStyle);
        }

        this.setStyles(styles);
        request.setAttribute("success", "true");
        // Keep submitted fields only on validation errors; a successful save starts a fresh editor.
        styleText = "";
        styleName = "";
        editStyle = "-1";
        selectedStyle = "-1";

        return "init";
    }


    /** Soft-delete a CSS style and clear any billing-service rows still pointing at it. */
    public String delete() {

        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_admin", "w", null)) {
            throw new SecurityException("missing required sec object (_admin)");
        }
        // Mutation: cascades a null update to billing_service.display_style for
        // every code referencing this style. POST-only — see save() above.
        if (!BillingRequestGuards.requirePost(request, response)) {
            return NONE;
        }

        // The cascade (css_styles soft-delete + billing_service.display_style
        // null on every referencing code) is bundled under @Transactional
        // inside CssStyleDeletionService — a mid-cascade DAO failure rolls
        // back, leaving both tables consistent.
        boolean deleted = SpringUtils.getBean(io.github.carlos_emr.carlos.billings.ca.on.service.CssStyleDeletionService.class)
                .deleteByStyleId(selectedStyle);
        if (!deleted) {
            warnMissingStyle("delete");
            addActionError("CSS style not found.");
            this.setStyles(cssStylesDao.findAll());
            return "init";
        }

        this.setStyles(cssStylesDao.findAll());
        request.setAttribute("success", "true");

        return "init";
    }

    /** Find only the database identity selected by the editor, including duplicate CSS values. */
    private CssStyle findSelectedStyle(List<CssStyle> candidates) {
        for (CssStyle candidate : candidates) {
            if (String.valueOf(candidate.getId()).equals(selectedStyle)) return candidate;
        }
        return null;
    }

    /** Sanitize an unknown selection only when the warning will be emitted. */
    private void warnMissingStyle(String operation) {
        var logger = MiscUtils.getLogger();
        if (logger.isWarnEnabled()) {
            logger.warn("ManageCssController.{}: CSS style not found for selectedStyle={}", operation,
                    io.github.carlos_emr.carlos.utility.LogSafe.sanitize(selectedStyle));
        }
    }

    private List<CssStyle> styles;
    @FormField
    private String styleText = "";
    @FormField
    private String selectedStyle = "-1";
    @FormField
    private String editStyle = "-1";
    @FormField
    private String styleName = "";

    @PageAttribute
    public List<CssStyle> getStyles() {
        return styles;
    }

    public void setStyles(List<CssStyle> styles) {
        this.styles = styles;
    }

    @PageAttribute
    public String getStyleText() {
        return styleText;
    }

    public void setStyleText(String styleText) {
        this.styleText = styleText;
    }

    @PageAttribute
    public String getSelectedStyle() {
        return selectedStyle;
    }

    public void setSelectedStyle(String selectedStyle) {
        this.selectedStyle = selectedStyle;
    }

    /** Legacy request field; row selection uses selectedStyle (the database ID) exclusively. */
    public String getEditStyle() {
        return editStyle;
    }

    public void setEditStyle(String editStyle) {
        this.editStyle = editStyle;
    }

    @PageAttribute
    public String getStyleName() {
        return styleName;
    }

    public void setStyleName(String styleName) {
        this.styleName = styleName;
    }
}
