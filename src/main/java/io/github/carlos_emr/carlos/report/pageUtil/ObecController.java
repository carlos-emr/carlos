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
package io.github.carlos_emr.carlos.report.pageUtil;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.file.LinkOption;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import org.apache.commons.lang3.StringUtils;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince;
import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince.Province;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.report.service.ObecFileService;
import io.github.carlos_emr.carlos.utility.BoundedSessionAttributes;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.StoredFileDownload;
import io.github.carlos_emr.carlos.utility.StoredFileDownload.OpenFile;

/**
 * The page that makes a file for the overnight check of health cards, and the download of that file.
 *
 * @since 2003-07-22
 */
@Controller
@OnlyInProvince(Province.ONTARIO)
public class ObecController {

    /** The longest period of one file, in days. */
    static final int MAX_NUM_DAYS = 90;

    private static final String INVALID_DATE = "Invalid date format. Please use YYYY-MM-DD format.";
    /** The files that a session has made, and may therefore download. */
    private static final String DOWNLOADS = "obecDownloads";
    private static final String DOWNLOAD = "obec.generatedDownload.";

    private final ObecFileService files;

    public ObecController(ObecFileService files) {
        this.files = files;
    }

    @GetMapping("/oscarReport/obec")
    @RequiresPrivilege("_report")
    public String show(HttpServletRequest request, Model model) {
        populateFormDefaults(null, request, model);
        return "oscarReport/obec";
    }

    @PostMapping("/oscarReport/obec")
    @RequiresPrivilege("_report")
    public String create(@ModelAttribute ObecForm form, BindingResult problems, PageMessages messages, Model model,
            HttpServletRequest request, HttpServletResponse response) {
        populateFormDefaults(form.xml_vdate(), request, model);
        if (StringUtils.isEmpty(form.xml_vdate())) {
            return "oscarReport/obec";
        }
        LocalDate first;
        try {
            first = LocalDate.parse(form.xml_vdate());
        } catch (DateTimeParseException unreadable) {
            messages.addErrorText(INVALID_DATE);
            return "oscarReport/obec";
        }
        // The number of days is the only field that can be unreadable.
        if (problems.hasErrors() || form.numDays() == null || form.numDays() < 1 || form.numDays() > MAX_NUM_DAYS) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            messages.addErrorText("Number of days must be between 1 and " + MAX_NUM_DAYS + ".");
            return "oscarReport/obec";
        }

        String name = files.create(first, first.plusDays(form.numDays()));
        HttpSession session = request.getSession(false);
        if (!name.isEmpty() && session != null) {
            BoundedSessionAttributes.put(session, DOWNLOADS, DOWNLOAD + name, Boolean.TRUE);
        }
        model.addAttribute("obectxt", name);
        return "oscarReport/obec";
    }

    /** Only the session that has made a file gets it. */
    @GetMapping("/oscarReport/ObecDownload")
    @RequiresPrivilege("_report")
    public void download(@RequestParam String filename, LoggedInInfo user, HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        HttpSession session = request.getSession(false);
        if (session == null
                || !BoundedSessionAttributes.containsKey(session, DOWNLOADS, DOWNLOAD + filename)
                || files.isBillingFile(filename)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        File directory = files.directory();
        try (OpenFile file = StoredFileDownload.open(directory, PathValidationUtils.validatePath(filename, directory).toPath(),
                LinkOption.NOFOLLOW_LINKS)) {
            LogAction.addLog(user.getLoggedInProviderNo(), LogConst.READ, LogConst.CON_DOCUMENT, filename, request.getRemoteAddr());
            StoredFileDownload.send(response, file);
        } catch (FileNotFoundException _) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
    }

    private static void populateFormDefaults(String requestedDate, HttpServletRequest request, Model model) {
        String tomorrow = LocalDate.now().plusDays(1).toString();
        String rawDate = requestedDate != null ? requestedDate : request.getParameter("xml_vdate");
        String rawDays = request.getParameter("numDays");
        model.addAttribute("xmlVdate", rawDate != null ? rawDate : tomorrow);
        model.addAttribute("numDays", rawDays != null ? rawDays : "4");
    }
}
