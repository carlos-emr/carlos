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

import org.apache.commons.lang3.EnumUtils;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.AbstractCodeSystemDao;
import io.github.carlos_emr.carlos.dxresearch.bean.dxQuickListBeanHandler;
import io.github.carlos_emr.carlos.dxresearch.bean.dxQuickListItemsHandler;
import io.github.carlos_emr.carlos.dxresearch.service.DxQuickListService;
import io.github.carlos_emr.carlos.dxresearch.service.DxQuickListService.Item;
import io.github.carlos_emr.carlos.dxresearch.util.dxResearchCodingSystem;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/** The quick lists of the disease registry: diagnoses under a name, to be added to a patient with a click. */
@Controller
public class DxQuickListController {

    private static final String SHOW_ITEMS = "forward:/oscarResearch/oscarDxResearch/dxResearchLoadQuickListItems";

    private final DxQuickListService quickLists;

    public DxQuickListController(DxQuickListService quickLists) {
        this.quickLists = quickLists;
    }

    /** The window that offers the lists to change. */
    @GetMapping("/oscarResearch/oscarDxResearch/dxResearchLoadQuickList")
    @RequiresPrivilege("_dxresearch")
    public String choose(Model model) {
        model.addAttribute("allQuickLists", new dxQuickListBeanHandler());
        return "oscarResearch/oscarDxResearch/dxResearchSelectQuickList";
    }

    /** The codes of a list, to add and to remove some. A name that no list has makes a new one with its first code. */
    @GetOrPostMapping("/oscarResearch/oscarDxResearch/dxResearchLoadQuickListItems")
    @RequiresPrivilege("_dxresearch")
    public String showItems(@RequestParam String quickListName, Model model) {
        requireName(quickListName);
        model.addAttribute("quickListName", quickListName);
        model.addAttribute("codingSystem", new dxResearchCodingSystem());
        model.addAttribute("allQuickListItems", new dxQuickListItemsHandler(quickListName));
        return "oscarResearch/oscarDxResearch/dxResearchEditQuickList";
    }

    /** Adds the codes that were typed. One that does not exist gets a message, and the others are added all the same. */
    @PostMapping("/oscarResearch/oscarDxResearch/dxResearchAddQuickListItems")
    @RequiresPrivilege(value = "_dxresearch", level = SecurityInfoManager.WRITE)
    public String addItems(@ModelAttribute DxQuickListItemsForm form, LoggedInInfo user, PageMessages messages) {
        requireName(form.quickListName());
        if (!EnumUtils.isValidEnum(AbstractCodeSystemDao.codingSystem.class, form.selectedCodingSystem())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        quickLists.add(user, form.quickListName(), form.items())
                .forEach(unknown -> messages.addError("errors.codeNotFound", unknown.code(), unknown.codingSystem()));
        return SHOW_ITEMS;
    }

    /** @param quickListItems the marked lines, each a {@link CodedDiagnosis}; {@code null} if none is marked */
    @PostMapping("/oscarResearch/oscarDxResearch/dxResearchRemoveQuickListItems")
    @RequiresPrivilege(value = "_dxresearch", level = SecurityInfoManager.WRITE)
    public String removeItems(@RequestParam String quickListName,
            @RequestParam(required = false) List<String> quickListItems) {
        requireName(quickListName);
        if (quickListItems != null) {
            quickLists.remove(quickListName, CodedDiagnosis.checked(quickListItems).stream()
                    .map(marked -> new Item(marked.codingSystem(), marked.code())).toList());
        }
        return SHOW_ITEMS;
    }

    /** Asks for the names that the page of the items takes, so that nothing is changed for a list it cannot show. */
    private static void requireName(String quickListName) {
        if (quickListName == null || !quickListName.matches("[^\\p{Cntrl}]{1,100}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
    }
}
