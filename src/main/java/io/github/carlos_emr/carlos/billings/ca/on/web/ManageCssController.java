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

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.billings.ca.on.service.CssStyleDeletionService;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.commn.dao.CSSStylesDAO;
import io.github.carlos_emr.carlos.commn.model.CssStyle;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;

import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ModelAttribute;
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
    private final transient CSSStylesDAO cssStylesDao;
    private final transient SecurityInfoManager securityInfoManager;
    private final CssStyleDeletionService cssStyleDeletionService;

    public ManageCssController(CSSStylesDAO cssStylesDao, SecurityInfoManager securityInfoManager,
            CssStyleDeletionService cssStyleDeletionService) {
        this.cssStylesDao = cssStylesDao;
        this.securityInfoManager = securityInfoManager;
        this.cssStyleDeletionService = cssStyleDeletionService;
    }

    /** Dispatch the legacy style-management screen to render, save, or delete flows. */
    @RequestMapping(path = "/admin/manageCSSStyles", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "init", view = "/WEB-INF/jsp/admin/manageCSSStyles.jsp")
    public String execute(HttpServletRequest request, HttpServletResponse response, @ModelAttribute ManageCssForm form,
            Model model,
            PageMessages messages) throws Exception {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null) {
            throw new SecurityException("missing session");
        }

        String method = request.getParameter("method");
        if ("save".equals(method)) {
            return save(request, response, form, model, messages);
        } else if ("delete".equals(method)) {
            return delete(request, response, form, model, messages);
        }
        // Default render path: gate on _admin/r before any DAO read. The
        // per-method save()/delete() paths still gate independently on
        // _admin/w because mutation writes need the stronger privilege.
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin", "r", null)) {
            throw new SecurityException("missing required sec object (_admin)");
        }
        return showEditor(form, model, cssStylesDao.findAll());
    }

    /** Persist a new or edited CSS style after privilege and POST checks succeed. */
    public String save(HttpServletRequest request, HttpServletResponse response, ManageCssForm form,
            Model model, PageMessages messages) {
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

        if (form.getStyleName() == null || form.getStyleName().isBlank() || form.getStyleName().length() > 255) {
            messages.addError("admin.manageCodeStyles.invalidName");
        }
        if (!BillingCodeStyleValidator.isSupported(form.getStyleText())) {
            messages.addError("admin.manageCodeStyles.invalidDeclarations");
        }
        if (!messages.errors().isEmpty()) {
            return showEditor(form, model, styles);
        }

        if ("-1".equals(form.getSelectedStyle())) {
            cssStyle = new CssStyle();
            cssStyle.setStatus(CssStyle.ACTIVE);
            newStyle = true;
        } else {
            cssStyle = findSelectedStyle(form, styles);
            // No-match guard: surface a clean validation message instead
            // of letting the next field-set NPE without an operator signal.
            if (cssStyle == null) {
                warnMissingStyle(form, "save");
                messages.addErrorText("CSS style not found.");
                return showEditor(form, model, styles);
            }
        }

        cssStyle.setName(form.getStyleName());
        cssStyle.setStyle(form.getStyleText());

        if (newStyle) {
            cssStylesDao.persist(cssStyle);
            styles.add(cssStyle);
        } else {
            cssStylesDao.merge(cssStyle);
        }

        request.setAttribute("success", "true");
        // Keep submitted fields only on validation errors; a successful save starts a fresh editor.
        form.setStyleText("");
        form.setStyleName("");
        form.setEditStyle("-1");
        form.setSelectedStyle("-1");

        return showEditor(form, model, styles);
    }

    /** The page with these styles and the values of its editor. */
    private String showEditor(ManageCssForm form, Model model, List<CssStyle> styles) {
        model.addAttribute("styles", styles);
        model.addAttribute("styleText", form.getStyleText());
        model.addAttribute("selectedStyle", form.getSelectedStyle());
        model.addAttribute("styleName", form.getStyleName());
        return "init";
    }

    /** Soft-delete a CSS style and clear any billing-service rows still pointing at it. */
    public String delete(HttpServletRequest request, HttpServletResponse response, ManageCssForm form,
            Model model, PageMessages messages) {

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
        boolean deleted = cssStyleDeletionService.deleteByStyleId(form.getSelectedStyle());
        if (!deleted) {
            warnMissingStyle(form, "delete");
            messages.addErrorText("CSS style not found.");
            return showEditor(form, model, cssStylesDao.findAll());
        }

        request.setAttribute("success", "true");
        return showEditor(form, model, cssStylesDao.findAll());
    }

    /** Find only the database identity selected by the editor, including duplicate CSS values. */
    private CssStyle findSelectedStyle(ManageCssForm form, List<CssStyle> candidates) {
        for (CssStyle candidate : candidates) {
            if (String.valueOf(candidate.getId()).equals(form.getSelectedStyle())) return candidate;
        }
        return null;
    }

    /** Sanitize an unknown selection only when the warning will be emitted. */
    private void warnMissingStyle(ManageCssForm form, String operation) {
        var logger = MiscUtils.getLogger();
        if (logger.isWarnEnabled()) {
            logger.warn("ManageCssController.{}: CSS style not found for selectedStyle={}", operation,
                    io.github.carlos_emr.carlos.utility.LogSafe.sanitize(form.getSelectedStyle()));
        }
    }
}
