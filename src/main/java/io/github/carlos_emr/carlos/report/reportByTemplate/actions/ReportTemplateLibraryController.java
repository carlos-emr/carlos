/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.report.reportByTemplate.actions;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadRefusedException;
import io.github.carlos_emr.carlos.managers.RBTGroupManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.reportByTemplate.ReportManager;
import io.github.carlos_emr.carlos.report.reportByTemplate.ReportTemplateAuthoring;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * The library of report templates and the editor for one of them, which takes the text of a template or a file.
 *
 * <p>Changing a template needs {@code _admin} or {@code _admin.reporting} write. The SQL that a template carries is
 * checked by {@link ReportManager} before it is stored (see {@code ReportTemplateSqlValidator}): the packaged firewall
 * does not look at {@code xmltext} on the two addresses that take it.</p>
 *
 * @since 2007-03-02
 */
@Controller
public class ReportTemplateLibraryController {

    private static final String LIBRARY = "oscarReport/reportByTemplate/homePage";
    private static final String LIST = "oscarReport/reportByTemplate/listTemplates";
    private static final String VIEW = "oscarReport/reportByTemplate/viewTemplate";
    private static final String EDITOR = "oscarReport/reportByTemplate/addEditTemplate";
    private static final String CONFIGURATION = "oscarReport/reportByTemplate/reportConfiguration";
    private static final String READER_OR_AUTHOR = "needs _report read, _admin write or _admin.reporting write";

    private final ReportManager templates;
    private final RBTGroupManager groups;
    private final SecurityInfoManager securityInfoManager;

    public ReportTemplateLibraryController(
            ReportManager templates,
            RBTGroupManager groups,
            SecurityInfoManager securityInfoManager) {
        this.templates = templates;
        this.groups = groups;
        this.securityInfoManager = securityInfoManager;
    }

    /** The pages for one template go on here when a request names none, also one that was posted. */
    @GetOrPostMapping("/oscarReport/reportByTemplate/ViewHomePage")
    @RequiresSignIn(READER_OR_AUTHOR)
    public String library(LoggedInInfo user, Model model) {
        requireReaderOrAuthor(user);
        ReportTemplateAccess access = ReportTemplateAccess.resolve(securityInfoManager, user);
        access.applyTo(model);
        if (access.canAuthor()) {
            model.addAttribute("refusedReportTemplates", templates.findRefusedTemplates());
        }
        model.addAttribute("templateLibrary", ReportTemplateLibraryViewModel.forLibrary(
                templates.getReportTemplatesNoParam(), groups, access.canViewGroups(), user));
        return LIBRARY;
    }

    @GetMapping("/oscarReport/reportByTemplate/ViewListTemplates")
    @RequiresPrivilege("_report")
    public String list(@RequestParam(required = false) String templateviewid, LoggedInInfo user, Model model) {
        ReportTemplateAccess.resolve(securityInfoManager, user).applyTo(model);
        model.addAttribute("templateLibrary",
                ReportTemplateLibraryViewModel.forList(templates.getReportTemplatesNoParam(), templateviewid));
        return LIST;
    }

    @GetMapping("/oscarReport/reportByTemplate/ViewViewTemplate")
    @RequiresPrivilege("_report")
    public String show(@RequestParam(required = false) String templateid, LoggedInInfo user, Model model) {
        if (templateid == null || templateid.isBlank()) {
            return library(user, model);
        }
        ReportTemplateAccess.resolve(securityInfoManager, user).applyTo(model);
        model.addAttribute("templateDetail", ReportTemplateDetailViewModel.from(
                templateid, templates.getReportTemplateNoParam(templateid), templates.getTemplateXml(templateid)));
        return VIEW;
    }

    /** The page that asks for the parameters of a template and runs it. */
    @GetMapping("/oscarReport/reportByTemplate/ViewReportConfiguration")
    @RequiresPrivilege("_report")
    public String configure(@RequestParam(required = false) String templateid, LoggedInInfo user, Model model) {
        if (templateid == null || templateid.isBlank()) {
            return library(user, model);
        }
        populateConfiguration(templateid, user, model);
        return CONFIGURATION;
    }

    /** Templates went to an outside service from here. No page leads here; whoever still has the address is told. */
    @GetMapping("/oscarReport/reportByTemplate/exportTemplateAction")
    @RequiresPrivilege({"_admin", "_report"})
    public String exportToService(@RequestParam(required = false) String templateid, LoggedInInfo user, Model model) {
        model.addAttribute("errormsg", "The K2A export service has been discontinued and is no longer available");
        if (templateid == null || templateid.isBlank()) {
            return library(user, model);
        }
        populateConfiguration(templateid, user, model);
        return CONFIGURATION;
    }

    /** @param opentext {@code 1} for the text of the template, otherwise the page asks for a file */
    @GetMapping("/oscarReport/reportByTemplate/ViewAddEditTemplate")
    @RequiresSignIn(READER_OR_AUTHOR)
    public String edit(@RequestParam(required = false) String templateid,
            @RequestParam(required = false) String opentext, LoggedInInfo user, Model model) {
        requireReaderOrAuthor(user);
        return editor(templateid, opentext, user, model);
    }

    @PostMapping("/oscarReport/reportByTemplate/addTemplate")
    @RequiresPrivilege(value = {"_admin", "_admin.reporting"}, level = SecurityInfoManager.WRITE)
    public String add(@ModelAttribute ReportTemplateForm form, LoggedInInfo user, Model model) {
        String outcome = templates.addTemplate(form.uuid(), form.xmltext(), user);
        return editorAfter(outcome, form.xmltext(), form.templateid(), form.opentext(), user, model);
    }

    @PostMapping("/oscarReport/reportByTemplate/updateTemplate")
    @RequiresPrivilege(value = {"_admin", "_admin.reporting"}, level = SecurityInfoManager.WRITE)
    public String update(@ModelAttribute ReportTemplateForm form, LoggedInInfo user, Model model) {
        String outcome = templates.updateTemplate(form.uuid(), form.templateid(), form.xmltext(), user);
        if (form.done() != null && !isRefusal(outcome) && readsReports(user)) {
            if (form.templateid() == null || form.templateid().isBlank()) {
                return library(user, model);
            }
            populateConfiguration(form.templateid(), user, model);
            model.addAttribute("templateid", form.templateid());
            return CONFIGURATION;
        }
        return editorAfter(outcome, form.xmltext(), form.templateid(), form.opentext(), user, model);
    }

    @PostMapping("/oscarReport/reportByTemplate/deleteTemplate")
    @RequiresPrivilege(value = {"_admin", "_admin.reporting"}, level = SecurityInfoManager.WRITE)
    public String delete(@RequestParam String templateid, LoggedInInfo user, Model model) {
        String refusal = templates.deleteTemplate(templateid, user);
        if (!refusal.isEmpty()) {
            return editorAfter(refusal, null, templateid, null, user, model);
        }
        return readsReports(user)
                ? library(user, model)
                : editorAfter("Deleted Successfully", null, null, null, user, model);
    }

    @PostMapping("/oscarReport/reportByTemplate/uploadNewTemplate")
    @RequiresPrivilege(value = {"_admin", "_admin.reporting"}, level = SecurityInfoManager.WRITE)
    public String uploadNew(@RequestParam(required = false) MultipartFile templateFile, LoggedInInfo user, Model model)
            throws IOException {
        return upload(templateFile, null, user, model);
    }

    @PostMapping("/oscarReport/reportByTemplate/uploadChangedTemplate")
    @RequiresPrivilege(value = {"_admin", "_admin.reporting"}, level = SecurityInfoManager.WRITE)
    public String uploadChanged(@RequestParam(required = false) MultipartFile templateFile,
            @RequestParam String templateid, LoggedInInfo user, Model model) throws IOException {
        return upload(templateFile, templateid, user, model);
    }

    @ExceptionHandler
    public String uploadRefused(UploadRefusedException refused, @RequestParam(required = false) String templateid,
            PageMessages messages, HttpServletRequest request, Model model) {
        messages.addErrors(refused);
        return editor(templateid, null, currentUser(request), model);
    }

    /** @param templateid the template that the file replaces, or {@code null} to add what it holds */
    private String upload(MultipartFile file, String templateid, LoggedInInfo user, Model model) throws IOException {
        String xml = file == null ? "" : new String(file.getBytes(), StandardCharsets.UTF_8);
        String outcome;
        if (file == null) {
            outcome = "Error: No file uploaded";
        } else if (xml.isBlank()) {
            outcome = "Error: The uploaded template file is empty";
        } else {
            outcome = templates.saveUploadedTemplate(templateid, xml, user);
        }
        return editorAfter(outcome, xml, templateid, null, user, model);
    }

    private void populateConfiguration(String templateid, LoggedInInfo user, Model model) {
        ReportTemplateAccess.resolve(securityInfoManager, user).applyTo(model);
        model.addAttribute("reportConfig", ReportTemplateConfigViewModel.from(templates.getReportTemplate(templateid)));
    }

    private String editorAfter(String outcome, String submitted, String templateid, String opentext,
            LoggedInInfo user, Model model) {
        model.addAttribute("message", outcome);
        String page = editor(templateid, opentext, user, model);
        if (isRefusal(outcome) && submitted != null && !submitted.isBlank()) {
            // What the author typed or uploaded, not the stored text: it can be put right without starting over.
            model.addAttribute("templatexml", submitted);
            model.addAttribute("opentext", "1");
        }
        return page;
    }

    private String editor(String templateid, String opentext, LoggedInInfo user, Model model) {
        ReportTemplateAccess access = ReportTemplateAccess.resolve(securityInfoManager, user);
        access.applyTo(model);
        boolean stored = templateid != null && !templateid.isEmpty();
        model.addAttribute("action", stored ? "edit" : "add");
        model.addAttribute("templateid", templateid);
        model.addAttribute("opentext", opentext);
        if (stored && user != null && (access.canAuthor() || access.canRun() || readsReports(user))) {
            model.addAttribute("curreport", templates.getReportTemplateNoParam(templateid));
            model.addAttribute("templatexml", templates.getTemplateXml(templateid));
        }
        return EDITOR;
    }

    private static LoggedInInfo currentUser(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session == null) {
            return null;
        }
        try {
            return LoggedInInfo.getLoggedInInfoFromSession(session);
        } catch (IllegalStateException ended) {
            return null;
        }
    }

    /** {@link ReportManager} answers with a sentence; those that say why nothing was stored begin with this word. */
    private static boolean isRefusal(String outcome) {
        return outcome.startsWith("Error");
    }

    /** Running reports and writing templates are two rights; either one opens the template pages. */
    private void requireReaderOrAuthor(LoggedInInfo user) {
        if (!readsReports(user) && !ReportTemplateAuthoring.isAllowed(securityInfoManager, user)) {
            throw new SecurityException("missing required sec object (_report)");
        }
    }

    private boolean readsReports(LoggedInInfo user) {
        return securityInfoManager.hasPrivilege(user, "_report", SecurityInfoManager.READ, null);
    }
}
