/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
package io.github.carlos_emr.carlos.scratch;

import java.io.IOException;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.commn.dao.ScratchPadDao;
import io.github.carlos_emr.carlos.commn.dao.ScratchPadDao.ScratchPadHistoryPage;
import io.github.carlos_emr.carlos.commn.model.ScratchPad;
import io.github.carlos_emr.carlos.scratch.ScratchIndexViewModel.Version;
import io.github.carlos_emr.carlos.utility.DateUtils;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/** The scratch pad of the signed-in user and its older versions. Nobody sees or changes that of another user. */
@Controller
@RequiresSignIn("the user's own scratch pad")
public class ScratchController {

    private final ScratchPadDao scratchPadDao;
    private final ScratchPadService scratchPads;

    public ScratchController(ScratchPadDao scratchPadDao, ScratchPadService scratchPads) {
        this.scratchPadDao = scratchPadDao;
        this.scratchPads = scratchPads;
    }

    @GetMapping(value = "/Scratch", params = "!method")
    public String show(LoggedInInfo user, Locale language, Model model) {
        String provider = user.getLoggedInProviderNo();
        ScratchPadHistoryPage history = scratchPadDao.findDateSummaryPageByProviderNo(provider, 0,
                ScratchPadDao.DEFAULT_HISTORY_PAGE_SIZE);
        ScratchPad current = scratchPadDao.findByProviderNo(provider);
        List<Version> versionList = versions(history, language);
        model.addAttribute("scratchPad", current);
        model.addAttribute("versions", versionList);
        model.addAttribute("hasMoreVersions", history.hasMore());
        model.addAttribute("historyDay", history.historyDay());
        model.addAttribute("page", new ScratchIndexViewModel(
                current == null || current.getId() == null ? 0 : current.getId(),
                current == null ? "" : current.getText(),
                versionList,
                versionList.size(),
                history.hasMore(),
                history.historyDay(),
                ScratchPad.MAX_TEXT_UTF8_BYTES,
                ScratchPadDao.DEFAULT_HISTORY_PAGE_SIZE,
                String.valueOf(System.nanoTime()),
                firstNameOf(user),
                lastNameOf(user)));
        return "scratch/index";
    }

    /**
     * Stores the text as a new version, but only if {@code id} is still the current one. The page keeps a text that
     * is refused, and compares what was stored with what it sent.
     */
    @PostMapping(value = "/Scratch", params = "!method")
    public void save(@RequestParam int id, @RequestParam String scratchpad, LoggedInInfo user,
                     HttpServletResponse response) throws IOException {
        if (id < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        if (ScratchPad.exceedsMaxTextBytes(scratchpad)) {
            refuse(HttpServletResponse.SC_BAD_REQUEST, "Scratchpad text exceeds the maximum size of "
                    + ScratchPad.MAX_TEXT_UTF8_BYTES + " UTF-8 bytes.", response);
            return;
        }
        ScratchPadDao.SaveResult result;
        try {
            result = scratchPads.save(user.getLoggedInProviderNo(), id, scratchpad);
        } catch (RuntimeException failure) {
            MiscUtils.getLogger().error("Could not save a scratch pad: {}", LogSafe.exceptionTrace(failure));
            refuse(HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                    "Scratchpad could not be saved. Your unsaved text has been kept; please retry.", response);
            return;
        }
        if (result.conflict()) {
            refuse(HttpServletResponse.SC_CONFLICT, "Another window changed this scratchpad. Your unsaved text has been "
                    + "kept. Open the current version and reconcile your changes before saving.", response);
            return;
        }
        ScratchPad saved = result.version();
        JsonResponseWriter.write(response, new SavedText(true, saved.getId().toString(), saved.getText()));
    }

    private static void refuse(int status, String message, HttpServletResponse response) throws IOException {
        response.setStatus(status);
        JsonResponseWriter.write(response, new RefusedText(false, message));
    }

    @GetMapping("/ScratchShowVersion")
    public String showVersion(@RequestParam int id, LoggedInInfo user, Locale language, Model model) {
        ScratchPad version = ownVersion(id, user);
        String written = DateUtils.formatDateTime(version.getDateTime(), language);
        model.addAttribute("version", version);
        model.addAttribute("written", written);
        model.addAttribute("page", new ScratchVersionViewModel(
                version.getId(),
                version.getText(),
                written,
                firstNameOf(user),
                lastNameOf(user)));
        return "scratch/version";
    }

    private static String firstNameOf(LoggedInInfo user) {
        return user != null && user.getLoggedInProvider() != null ? user.getLoggedInProvider().getFirstName() : "";
    }

    private static String lastNameOf(LoggedInInfo user) {
        return user != null && user.getLoggedInProvider() != null ? user.getLoggedInProvider().getLastName() : "";
    }

    /**
     * The next versions for the list of the page.
     *
     * @param historyDay the day on which the page got its list. Of earlier days the list has the last version only, so
     *                   after midnight it is another list, which begins again
     */
    @GetMapping("/ScratchListVersions")
    public void listVersions(@RequestParam int offset, @RequestParam int limit, @RequestParam String historyDay,
                             LoggedInInfo user, Locale language, HttpServletResponse response) throws IOException {
        if (offset < 0 || limit < 1 || limit > ScratchPadDao.MAX_HISTORY_PAGE_SIZE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        ScratchPadHistoryPage history = scratchPadDao.findDateSummaryPageByProviderNo(user.getLoggedInProviderNo(),
                offset, limit, historyDay);
        List<Version> versions = versions(history, language);
        boolean reset = !historyDay.equals(history.historyDay());
        JsonResponseWriter.write(response, new OlderVersions(true, versions, history.hasMore(), history.historyDay(),
                reset, (reset ? 0 : offset) + versions.size()));
    }

    private static List<Version> versions(ScratchPadHistoryPage history, Locale language) {
        return history.versions().stream()
                .map(version -> new Version(version.id().toString(),
                        version.dateTime() == null ? "" : DateUtils.formatDateTime(version.dateTime(), language)))
                .toList();
    }

    @PostMapping("/ScratchDeleteVersion")
    public void deleteVersion(@RequestParam int id, LoggedInInfo user, HttpServletResponse response) throws IOException {
        ScratchPad version;
        try {
            version = scratchPads.hide(user.getLoggedInProviderNo(), id);
        } catch (RuntimeException failure) {
            MiscUtils.getLogger().error("Could not delete a scratch pad version: {}", LogSafe.exceptionTrace(failure));
            refuse(HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "Scratchpad version could not be deleted.", response);
            return;
        }
        if (version == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        Date written = version.getDateTime();
        JsonResponseWriter.write(response, new DeletedVersion(true, version.getId().toString(),
                written == null ? null : Instant.ofEpochMilli(written.getTime()).toString()));
    }

    private ScratchPad ownVersion(int id, LoggedInInfo user) {
        ScratchPad version = scratchPadDao.find(id);
        if (version == null || !user.getLoggedInProviderNo().equals(version.getProviderNo())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return version;
    }

    private record SavedText(boolean success, String id, String text) {
    }

    private record RefusedText(boolean success, String message) {
    }

    private record OlderVersions(boolean success, List<Version> versions, boolean hasMore, String historyDay,
                                 boolean historyReset, int nextOffset) {
    }

    private record DeletedVersion(boolean success, String id, String version) {
    }
}
