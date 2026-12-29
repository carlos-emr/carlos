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

package io.github.carlos_emr.carlos.dxresearch.pageUtil;

import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.AbstractCodeSystemDao;
import io.github.carlos_emr.carlos.commn.dao.CodeSystemDaoResolver;
import io.github.carlos_emr.carlos.commn.dao.QuickListDao;
import io.github.carlos_emr.carlos.commn.model.AbstractCodeSystemModel;
import io.github.carlos_emr.carlos.commn.model.QuickList;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Struts2 action for adding or removing diagnosis research codes from a provider's quick list.
 * Routes to the appropriate add/remove logic based on the {@code forward} parameter, then
 * reloads the quick list items view.
 *
 * @since 2004-06-03
 */
@PageController
public class DxResearchUpdateQuickListController extends PageSupport {
    private final SecurityInfoManager securityInfoManager;
    private final QuickListDao quickListDao;
    private final CodeSystemDaoResolver codeSystemDaoResolver;

    public DxResearchUpdateQuickListController(SecurityInfoManager securityInfoManager, QuickListDao quickListDao,
            CodeSystemDaoResolver codeSystemDaoResolver) {
        this.securityInfoManager = securityInfoManager;
        this.quickListDao = quickListDao;
        this.codeSystemDaoResolver = codeSystemDaoResolver;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @RequestMapping(path = "/oscarResearch/oscarDxResearch/dxResearchUpdateQuickList",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(forward = "/oscarResearch/oscarDxResearch/dxResearchLoadQuickListItems")
    @Outcome(name = "failure", view = "/WEB-INF/jsp/oscarResearch/oscarDxResearch/dxResearchEditQuickList.jsp")
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String execute(HttpServletRequest request, HttpServletResponse response, @ModelAttribute DxResearchUpdateQuickListForm form,
            Model model,
            PageMessages messages) throws IOException {
        if (!"POST".equalsIgnoreCase(request.getMethod())) {
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_dxresearch", "w", null)) {
            throw new SecurityException("missing required sec object (_dxresearch w)");
        }

        String codingSystem = form.getSelectedCodingSystem();
        String curUser = (String) request.getSession().getAttribute("user");
        boolean valid = true;

        if (form.getForward() == null || form.getQuickListName() == null || form.getQuickListName().isEmpty()) {
            model.addAttribute("quickListName", form.getQuickListName());
            return "failure";
        }

        if (form.getForward().equals("add")) {
            valid = doAdd(form, messages, form.getQuickListName(), codingSystem, curUser);
        } else if (form.getForward().equals("remove")) {
            doRemove(form, form.getQuickListName());
        }

        if (!valid) {
            model.addAttribute("quickListName", form.getQuickListName());
            return "failure";
        }

        return SUCCESS;
    }

    private void doRemove(DxResearchUpdateQuickListForm form, String quickListName) {
        String[] removedItems = form.getQuickListItems();
        String[] itemValues;
        if (removedItems != null) {
            for (int i = 0; i < removedItems.length; i++) {
                itemValues = removedItems[i].split(",");

                List<QuickList> quickLists = quickListDao.findByNameResearchCodeAndCodingSystem(quickListName, itemValues[1], itemValues[0]);
                for (QuickList q : quickLists) {
                    quickListDao.remove(q.getId());
                }
            }
        }
    }

    private boolean doAdd(DxResearchUpdateQuickListForm form,
            PageMessages messages, String quickListName, String codingSystem, String curUser) {
        boolean valid = true;
        String[] xml_research = form.getXmlResearch();
        AbstractCodeSystemDao<AbstractCodeSystemModel<?>> dao = codeSystemDaoResolver.resolve(codingSystem);

        for (int i = 0; i < xml_research.length; i++) {
            if (xml_research[i] == null || xml_research[i].equals("")) {
                continue;
            }

            //need to validate the dxresearch code before write to the database
            AbstractCodeSystemModel<?> codingSystemEntity = dao.findByCodingSystem(xml_research[i]);
            boolean isCodingSystemEntitySet = codingSystemEntity != null;
            if (!isCodingSystemEntitySet) {
                valid = false;
                messages.addError("errors.codeNotFound", xml_research[i], codingSystem);

            } else {
                List<QuickList> quickLists = quickListDao.findByNameResearchCodeAndCodingSystem(quickListName, xml_research[i], codingSystem);
                if (!quickLists.isEmpty()) {
                    continue;
                }

                QuickList ql = new QuickList();
                ql.setQuickListName(quickListName);
                ql.setDxResearchCode(xml_research[i]);
                ql.setCreatedByProvider(curUser);
                ql.setCodingSystem(codingSystem);

                quickListDao.persist(ql);

            }

        }
        return valid;
    }
}
