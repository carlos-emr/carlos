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

package io.github.carlos_emr.carlos.eform.web;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.service.FieldNoteDateRange;
import io.github.carlos_emr.carlos.commn.service.FieldNoteManager;
import io.github.carlos_emr.carlos.commn.service.FieldNoteService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.ContentDispositionHeader;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import org.apache.commons.lang3.StringUtils;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

/**
 * The report about the field notes of residents, and the choice of the eForms that count as field notes.
 *
 * @since 2001-01-01
 */
@Controller
public class FieldNoteController {

    private static final String DETAIL = "eform/fieldNoteReport/fieldnotereportdetail";

    private final FieldNoteService fieldNotes;
    private final SecurityInfoManager security;
    private final FieldNoteReportViewModelAssembler assembler;

    public FieldNoteController(
            FieldNoteService fieldNotes,
            SecurityInfoManager security,
            FieldNoteReportViewModelAssembler assembler) {
        this.fieldNotes = fieldNotes;
        this.security = security;
        this.assembler = assembler;
    }

    @GetMapping("/eform/fieldNoteReport/fieldnotereport")
    @RequiresPrivilege("_admin.fieldnote")
    public String report(
            @RequestParam(name = "date_start", required = false) String start,
            @RequestParam(name = "date_end", required = false) String end,
            LoggedInInfo user,
            Model model) {
        FieldNoteManager manager = fieldNotes.report();
        boolean canManage = security.hasPrivilege(user, "_admin.fieldnote", SecurityInfoManager.WRITE, null);
        model.addAttribute("fieldNotes", manager);
        model.addAttribute("canManageFieldNotes", canManage);
        model.addAttribute("page", assembler.assembleReport(manager, start, end, canManage));
        return "eform/fieldNoteReport/fieldnotereport";
    }

    /** The report about one resident. */
    @GetMapping(value = "/eform/fieldNoteReport/fieldnotereportdetail", params = "method!=download")
    @RequiresPrivilege("_admin.fieldnote")
    public String detail(
            @RequestParam String residentId,
            @RequestParam(defaultValue = "") String residentName,
            @RequestParam(name = "date_start") String start,
            @RequestParam(name = "date_end") String end,
            Model model) {
        FieldNoteManager manager = ofResident(residentId, start, end);
        model.addAttribute("fieldNotes", manager);
        model.addAttribute("page", assembler.assembleDetail(manager, residentId, residentName, start, end, false));
        return DETAIL;
    }

    /** The same as a file for a word processor. */
    @GetMapping("/eform/fieldNoteReport/DownloadFieldNoteReport")
    @RequiresPrivilege("_admin.fieldnote")
    public String download(
            @RequestParam String residentId,
            @RequestParam(defaultValue = "") String residentName,
            @RequestParam(name = "date_start") String start,
            @RequestParam(name = "date_end") String end,
            Model model,
            HttpServletResponse response) {
        FieldNoteManager manager = ofResident(residentId, start, end);
        model.addAttribute("fieldNotes", manager);
        model.addAttribute("download", true);
        model.addAttribute("page", assembler.assembleDetail(manager, residentId, residentName, start, end, true));
        String name = StringUtils.deleteWhitespace(residentName.replace(", ", ""));
        response.setContentType("application/msword");
        response.setHeader("Content-Disposition", ContentDispositionHeader.attachment(
                StringUtils.defaultIfEmpty(name, "report") + ".doc", "report.doc"));
        return DETAIL;
    }

    private FieldNoteManager ofResident(String residentId, String start, String end) {
        FieldNoteDateRange range;
        try {
            range = FieldNoteDateRange.parse(start, end);
        } catch (IllegalArgumentException _) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        FieldNoteManager report = fieldNotes.report();
        report.loadResidentReport(residentId, range.startDate(), range.endExclusiveDate());
        return report;
    }

    /** The eForms that count as field notes, and those that can be added. */
    @GetMapping("/eform/fieldNoteReport/fieldnoteselect")
    @RequiresPrivilege(value = "_admin.fieldnote", level = SecurityInfoManager.WRITE)
    public String forms(@RequestParam(name = "custom_name", required = false) String name, Model model) {
        model.addAttribute("selectedForms", fieldNotes.selected());
        model.addAttribute("offeredForms", fieldNotes.offered(name));
        return "eform/fieldNoteReport/fieldnoteselect";
    }

    /** Without a chosen form it only looks for the forms with the given name. */
    @PostMapping("/eform/fieldNoteReport/SelectFieldNoteEForms")
    @RequiresPrivilege(value = "_admin.fieldnote", level = SecurityInfoManager.WRITE)
    public String select(@RequestParam(name = "selected_eform", required = false) List<Integer> chosen,
            @RequestParam(name = "custom_name", required = false) String name) {
        if (chosen != null && !chosen.isEmpty()) {
            fieldNotes.select(chosen);
        }
        return "redirect:" + LocalAddress.of("/eform/fieldNoteReport/fieldnoteselect").withOptional("custom_name", name);
    }

    @PostMapping("/eform/fieldNoteReport/UnselectFieldNoteEForm")
    @RequiresPrivilege(value = "_admin.fieldnote", level = SecurityInfoManager.WRITE)
    public String unselect(@RequestParam(name = "unselect_eform") int fid) {
        fieldNotes.unselect(fid);
        return "redirect:/eform/fieldNoteReport/fieldnoteselect";
    }
}
