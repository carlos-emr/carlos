/**
 * Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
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
 * Modifications by CARLOS Contributors, 2026: rewritten from WLEditWaitingListName2Action.java.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.waitinglist.pageUtil;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.WaitingListNameDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.waitinglist.pageUtil.WaitingListViewModel.ListName;
import io.github.carlos_emr.carlos.waitinglist.service.WaitingListNameService;
import io.github.carlos_emr.carlos.waitinglist.service.WaitingListNameService.Outcome;

/**
 * The names of the waiting lists that the user's schedule group has.
 *
 * <p>A change that is not possible shows the page again, with the reason and with what was typed.</p>
 *
 * @since 2026-12-31
 */
@Controller
public class WaitingListNameController {

    private static final String ADDRESS = "/waitinglist/WLEditWaitingListNameAction";
    private static final String VIEW = "waitinglist/EditWaitingListName";

    /** What was done, for the message after it. */
    public enum Done { CREATED, RENAMED, REMOVED }

    private final WaitingListNameService names;
    private final WaitingListNameDao lists;

    public WaitingListNameController(WaitingListNameService names, WaitingListNameDao lists) {
        this.names = names;
        this.lists = lists;
    }

    /** @param waitingListId the list that was open, chosen already to be renamed */
    @GetMapping(value = ADDRESS, params = "!actionChosen")
    @RequiresPrivilege("_demographic")
    public String show(@RequestParam(required = false) Integer waitingListId, @RequestParam(required = false) Done done,
            PageMessages texts, HttpServletRequest request, Model model) {
        model.addAttribute("page", page(request, waitingListId, done == null ? null : texts.text(textOf(done)), null, null));
        return VIEW;
    }

    @PostMapping("/waitinglist/WaitingListNameCreate")
    @RequiresPrivilege(value = "_demographic", level = SecurityInfoManager.WRITE)
    public String create(@RequestParam(defaultValue = "") String name, LoggedInInfo user, PageMessages texts,
            HttpServletRequest request, HttpServletResponse response, Model model) {
        Outcome outcome = names.create(ScheduleGroup.of(request), name, user.getLoggedInProviderNo());
        if (outcome == Outcome.DONE) {
            return "redirect:" + LocalAddress.of(ADDRESS).with("done", Done.CREATED);
        }
        response.setStatus(statusOf(outcome).value());
        model.addAttribute("page", page(request, null, textOf(outcome, texts), name, null));
        return VIEW;
    }

    @PostMapping("/waitinglist/WaitingListNameRename")
    @RequiresPrivilege(value = "_demographic", level = SecurityInfoManager.WRITE)
    public String rename(@RequestParam(required = false) Integer waitingListId, @RequestParam(defaultValue = "") String name,
            PageMessages texts, HttpServletRequest request, HttpServletResponse response, Model model) {
        Outcome outcome = names.rename(ScheduleGroup.of(request), numberOf(waitingListId), name);
        if (outcome == Outcome.DONE) {
            return "redirect:" + LocalAddress.of(ADDRESS).with("done", Done.RENAMED).with("waitingListId", waitingListId);
        }
        response.setStatus(statusOf(outcome).value());
        model.addAttribute("page", page(request, waitingListId, textOf(outcome, texts), null, name));
        return VIEW;
    }

    @PostMapping("/waitinglist/WaitingListNameRemove")
    @RequiresPrivilege(value = "_demographic", level = SecurityInfoManager.WRITE)
    public String remove(@RequestParam(required = false) Integer waitingListId, PageMessages texts,
            HttpServletRequest request, HttpServletResponse response, Model model) {
        Outcome outcome = names.remove(ScheduleGroup.of(request), numberOf(waitingListId));
        if (outcome == Outcome.DONE) {
            return "redirect:" + LocalAddress.of(ADDRESS).with("done", Done.REMOVED);
        }
        response.setStatus(statusOf(outcome).value());
        model.addAttribute("page", page(request, null, textOf(outcome, texts), null, null));
        return VIEW;
    }

    private WaitingListNamesViewModel page(HttpServletRequest request, Integer chosen, String message, String newName,
            String otherName) {
        return new WaitingListNamesViewModel(lists.findCurrentByGroup(ScheduleGroup.of(request)).stream()
                .map(list -> new ListName(list.getId(), list.getName())).toList(),
                numberOf(chosen), message, newName, otherName, WaitingListNameService.NAME_MAX_LENGTH);
    }

    private static int numberOf(Integer waitingListId) {
        return waitingListId == null ? 0 : waitingListId;
    }

    private static HttpStatus statusOf(Outcome refused) {
        return switch (refused) {
            case NO_LIST_CHOSEN, NO_NAME, NAME_TOO_LONG -> HttpStatus.BAD_REQUEST;
            default -> HttpStatus.CONFLICT;
        };
    }

    private static String textOf(Done done) {
        return switch (done) {
            case CREATED -> "oscar.waitinglistname.createSuccess";
            case RENAMED -> "oscar.waitinglistname.editSuccess";
            case REMOVED -> "oscar.waitinglistname.removeSuccess";
        };
    }

    private static String textOf(Outcome refused, PageMessages texts) {
        return switch (refused) {
            case NO_LIST_CHOSEN -> texts.text("oscar.waitinglistname.listRequired");
            case NO_NAME -> texts.text("oscar.waitinglistname.nameRequired");
            case NAME_TOO_LONG -> texts.text("admin.securityupdate.msgMaximumCharacters", WaitingListNameService.NAME_MAX_LENGTH);
            case NAME_EXISTS -> texts.text("oscar.waitinglistname.wlNameExists");
            case IN_USE -> texts.text("oscar.waitinglistname.wlNameUsed");
            case NO_SUCH_LIST -> texts.text("oscar.waitinglistname.noSuchWL");
            case NO_GROUP, DONE -> texts.text("oscar.waitinglistname.error");
        };
    }
}
