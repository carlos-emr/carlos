/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
package io.github.carlos_emr.carlos.prescript.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.managers.RxFavoriteGroupService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import java.util.NoSuchElementException;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

/**
 * The page on which a prescriber sorts their own favourites into groups. It is opened for a patient, to whom its links
 * lead back. Every form of the page saves once ({@link FormSubmissionGuard}). The pages of CARLOS Rx have their own
 * addresses, below {@code /carlosrx/}.
 */
@Controller
@RequiresPrivilege(value = "_rx", level = SecurityInfoManager.UPDATE)
public class RxFavoriteGroupsController {

    private final RxFavoriteGroupService groups;

    public RxFavoriteGroupsController(RxFavoriteGroupService groups) {
        this.groups = groups;
    }

    @GetMapping(value = "/rx/favoriteGroups", params = "!command")
    @RequiresPrivilege("_rx")
    public String show(LoggedInInfo user, HttpServletRequest request, Model model) {
        addGroups(user, patient(request), request, "/rx", null, model);
        return "rx/FavoriteGroups";
    }

    @GetMapping(value = "/carlosrx/favoriteGroups", params = "!command")
    @RequiresPrivilege("_rx")
    public String showInCarlosRx(LoggedInInfo user, HttpServletRequest request, Model model) {
        addGroups(user, patient(request), request, "/carlosrx", null, model);
        return "carlosrx/FavoriteGroups";
    }

    @PostMapping("/rx/createFavoriteGroup")
    public String create(@RequestParam String name, LoggedInInfo user, HttpServletRequest request,
            HttpServletResponse response, Model model) {
        return storeInRx(() -> groups.create(user.getLoggedInProviderNo(), name),
                new Window(user, request, response, model));
    }

    @PostMapping("/carlosrx/createFavoriteGroup")
    public String createInCarlosRx(@RequestParam String name, LoggedInInfo user, HttpServletRequest request,
            HttpServletResponse response, Model model) {
        return storeInCarlosRx(() -> groups.create(user.getLoggedInProviderNo(), name),
                new Window(user, request, response, model));
    }

    @PostMapping("/rx/renameFavoriteGroup")
    public String rename(@RequestParam int groupId, @RequestParam String name, LoggedInInfo user,
            HttpServletRequest request, HttpServletResponse response, Model model) {
        return storeInRx(() -> groups.rename(user.getLoggedInProviderNo(), groupId, name),
                new Window(user, request, response, model));
    }

    @PostMapping("/carlosrx/renameFavoriteGroup")
    public String renameInCarlosRx(@RequestParam int groupId, @RequestParam String name, LoggedInInfo user,
            HttpServletRequest request, HttpServletResponse response, Model model) {
        return storeInCarlosRx(() -> groups.rename(user.getLoggedInProviderNo(), groupId, name),
                new Window(user, request, response, model));
    }

    @PostMapping("/rx/moveFavoriteGroupUp")
    public String moveUp(@RequestParam int groupId, LoggedInInfo user, HttpServletRequest request,
            HttpServletResponse response, Model model) {
        return storeInRx(() -> groups.move(user.getLoggedInProviderNo(), groupId, -1),
                new Window(user, request, response, model));
    }

    @PostMapping("/carlosrx/moveFavoriteGroupUp")
    public String moveUpInCarlosRx(@RequestParam int groupId, LoggedInInfo user, HttpServletRequest request,
            HttpServletResponse response, Model model) {
        return storeInCarlosRx(() -> groups.move(user.getLoggedInProviderNo(), groupId, -1),
                new Window(user, request, response, model));
    }

    @PostMapping("/rx/moveFavoriteGroupDown")
    public String moveDown(@RequestParam int groupId, LoggedInInfo user, HttpServletRequest request,
            HttpServletResponse response, Model model) {
        return storeInRx(() -> groups.move(user.getLoggedInProviderNo(), groupId, 1),
                new Window(user, request, response, model));
    }

    @PostMapping("/carlosrx/moveFavoriteGroupDown")
    public String moveDownInCarlosRx(@RequestParam int groupId, LoggedInInfo user, HttpServletRequest request,
            HttpServletResponse response, Model model) {
        return storeInCarlosRx(() -> groups.move(user.getLoggedInProviderNo(), groupId, 1),
                new Window(user, request, response, model));
    }

    /** The favourites of the group stay. */
    @PostMapping("/rx/deleteFavoriteGroup")
    public String delete(@RequestParam int groupId, LoggedInInfo user, HttpServletRequest request,
            HttpServletResponse response, Model model) {
        return storeInRx(() -> groups.delete(user.getLoggedInProviderNo(), groupId),
                new Window(user, request, response, model));
    }

    @PostMapping("/carlosrx/deleteFavoriteGroup")
    public String deleteInCarlosRx(@RequestParam int groupId, LoggedInInfo user, HttpServletRequest request,
            HttpServletResponse response, Model model) {
        return storeInCarlosRx(() -> groups.delete(user.getLoggedInProviderNo(), groupId),
                new Window(user, request, response, model));
    }

    /** @param groupIds every group that the favourite is in from now on; none is sent for a favourite outside the groups */
    @PostMapping("/rx/assignFavoriteGroups")
    public String assign(@RequestParam int favoriteId, @RequestParam(required = false) List<Integer> groupIds,
            LoggedInInfo user, HttpServletRequest request, HttpServletResponse response, Model model) {
        return storeInRx(() -> groups.assign(user.getLoggedInProviderNo(), favoriteId, ticked(groupIds)),
                new Window(user, request, response, model));
    }

    @PostMapping("/carlosrx/assignFavoriteGroups")
    public String assignInCarlosRx(@RequestParam int favoriteId, @RequestParam(required = false) List<Integer> groupIds,
            LoggedInInfo user, HttpServletRequest request, HttpServletResponse response, Model model) {
        return storeInCarlosRx(() -> groups.assign(user.getLoggedInProviderNo(), favoriteId, ticked(groupIds)),
                new Window(user, request, response, model));
    }

    private static List<Integer> ticked(List<Integer> groupIds) {
        return groupIds == null ? List.of() : groupIds;
    }

    /** Where a change comes from. */
    private record Window(LoggedInInfo user, HttpServletRequest request, HttpServletResponse response, Model model) { }

    private String storeInRx(Runnable change, Window window) {
        return store(change, "/rx/favoriteGroups", "rx/FavoriteGroups", window);
    }

    private String storeInCarlosRx(Runnable change, Window window) {
        return store(change, "/carlosrx/favoriteGroups", "carlosrx/FavoriteGroups", window);
    }

    /** @return the way back to the page, or the page itself with the reason why nothing was stored */
    private String store(Runnable change, String address, String page, Window window) {
        HttpServletRequest request = window.request();
        int patient = patient(request);
        FormSubmissionGuard.Attempt attempt = FormSubmissionGuard.attempt(request.getSession(false),
                request.getParameter(FormSubmissionGuard.PARAMETER), FormSubmissionGuard.Scope.RX_FAVORITE_GROUP,
                binding(window.user(), patient), FormSubmissionGuard.DEFAULT_WAIT_MILLIS);
        String refusal;
        switch (attempt.verdict()) {
            case PROCEED, ABSENT -> refusal = storeOnce(change, attempt.claim(), window.response());
            case ALREADY_SAVED -> refusal = null;
            default -> {
                FormSubmissionGuard.refuse(request, window.response(), attempt.verdict());
                return "common/formSubmissionRefused";
            }
        }
        if (refusal != null) {
            window.model().addAttribute("favoriteGroupError", refusal);
            String basePath = address.startsWith("/carlosrx/") ? "/carlosrx" : "/rx";
            addGroups(window.user(), patient, request, basePath, refusal, window.model());
            return page;
        }
        return "redirect:" + LocalAddress.of(address).with("demographicNo", patient)
                .withOptional("chartContext", ChartProgramContext.token(request));
    }

    /** @return the key of the text that says why nothing was stored, {@code null} if it was */
    private String storeOnce(Runnable change, FormSubmissionGuard.Claim token, HttpServletResponse response) {
        try (FormSubmissionGuard.Claim claim = token) {
            groups.store(claim == null ? () -> { } : claim::storageStarted, change);
            if (claim != null) {
                claim.saved(null);
            }
            return null;
        } catch (ConcurrencyFailureException _) {
            return refused(response, HttpStatus.CONFLICT, "oscarRx.groups.retry");
        } catch (DuplicateKeyException _) {
            return refused(response, HttpStatus.CONFLICT, "oscarRx.groups.duplicate");
        } catch (RxFavoriteGroupService.GroupLimitException _) {
            return refused(response, HttpStatus.BAD_REQUEST, "oscarRx.groups.limit");
        } catch (IllegalArgumentException _) {
            return refused(response, HttpStatus.BAD_REQUEST, "oscarRx.groups.invalid");
        } catch (NoSuchElementException _) {
            // The answer does not tell whether a group or a favourite of somebody else exists.
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
    }

    private static String refused(HttpServletResponse response, HttpStatus status, String reason) {
        response.setStatus(status.value());
        return reason;
    }

    private void addGroups(LoggedInInfo user, int patient, HttpServletRequest request, String basePath,
            String errorKey, Model model) {
        String submission = FormSubmissionGuard.issue(request.getSession(false),
                FormSubmissionGuard.Scope.RX_FAVORITE_GROUP, binding(user, patient));
        RxFavoriteGroupService.View view = groups.view(user.getLoggedInProviderNo());
        String chartContext = ChartProgramContext.token(request);
        model.addAttribute("favoriteGroupSubmission", submission);
        model.addAttribute("favoriteGroupView", view);
        model.addAttribute("favoriteGroupPatient", patient);
        model.addAttribute("favoriteGroupChartContext", chartContext);
        model.addAttribute("page", RxFavoriteGroupsViewModelAssembler.assemble(
                request.getContextPath(), basePath, patient, chartContext, submission, errorKey, view));
    }

    private static String binding(LoggedInInfo user, int patient) {
        return user.getLoggedInProviderNo() + ":" + patient;
    }

    private static int patient(HttpServletRequest request) {
        RxSessionBean bean = RxRequestedPatientAccess.resolveAuthorised(request, "_rx", SecurityInfoManager.READ);
        if (bean == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return bean.getDemographicNo();
    }
}
