/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.integration.hrm.web;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince;
import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince.Province;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.integration.hrm.crypto.HrmCredentialVaultException;
import io.github.carlos_emr.carlos.integration.hrm.crypto.HrmCredentialVaultService;
import io.github.carlos_emr.carlos.integration.hrm.model.HrmPollRun;
import io.github.carlos_emr.carlos.integration.hrm.model.HrmPollRun.RunStatus;
import io.github.carlos_emr.carlos.integration.hrm.service.HrmSftpPollingOrchestrator;
import io.github.carlos_emr.carlos.integration.hrm.web.HrmAdminConfigViewModel.Outcome;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.List;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * The connection to Ontario's Health Report Manager: its settings, the polls that an administrator starts by hand,
 * and the alerts that he has dealt with.
 *
 * @since 2026-12-29
 */
@Controller
@OnlyInProvince(Province.ONTARIO)
public class HrmConfigController {

    private final ObjectProvider<HrmCredentialVaultService> vault;
    private final ObjectProvider<HrmSftpPollingOrchestrator> poller;
    private final ObjectProvider<HrmAdminConfigViewModelAssembler> viewModels;

    public HrmConfigController(
            ObjectProvider<HrmCredentialVaultService> vault,
            ObjectProvider<HrmSftpPollingOrchestrator> poller,
            ObjectProvider<HrmAdminConfigViewModelAssembler> viewModels) {
        this.vault = vault;
        this.poller = poller;
        this.viewModels = viewModels;
    }

    /**
     * @param outcome    what the user has just done, if the page is the answer to that
     * @param pollStatus how the poll ended that he has just started
     */
    @GetMapping("/admin/ViewHrmConfig")
    @RequiresPrivilege({"_hrm.administrator", "_admin.hrm"})
    public String show(@RequestParam(required = false) Outcome outcome,
                       @RequestParam(required = false) RunStatus pollStatus,
                       @RequestParam(required = false) Long alertsPage, LoggedInInfo user, Model model) {
        return page(viewModels.getObject().assemble(user, outcome, pollStatus, List.of(), alertsPage), model);
    }

    @PostMapping("/admin/SaveHrmConfig")
    @RequiresPrivilege(value = {"_hrm.administrator", "_admin.hrm"}, level = SecurityInfoManager.WRITE)
    public String save(@ModelAttribute HrmConfigForm form, LoggedInInfo user, Model model) {
        try {
            vault.getObject().saveConfig(user, form.toUpdateRequest());
        } catch (HrmCredentialVaultException refused) {
            return page(viewModels.getObject().assemble(user, null, null, List.of(refused.getMessage()), null), model);
        }
        return "redirect:/admin/ViewHrmConfig?outcome=SAVED";
    }

    @PostMapping(value = "/admin/TriggerHrmPoll", params = "!retrySkipped")
    @RequiresPrivilege(value = {"_hrm.administrator", "_admin.hrm"}, level = SecurityInfoManager.WRITE)
    public String poll(LoggedInInfo user) {
        return polled(poller.getObject().triggerManualPoll(user));
    }

    /** A poll that also fetches the files again which CARLOS could not read and skips since. */
    @PostMapping("/admin/TriggerHrmPollRetrySkipped")
    @RequiresPrivilege(value = {"_hrm.administrator", "_admin.hrm"}, level = SecurityInfoManager.WRITE)
    public String retrySkippedFiles(LoggedInInfo user) {
        return polled(poller.getObject().retrySkippedFiles(user));
    }

    /** @param alertsPage the page of the list that he is working through */
    @PostMapping("/admin/AcknowledgeHrmAlert")
    @RequiresPrivilege(value = {"_hrm.administrator", "_admin.hrm"}, level = SecurityInfoManager.WRITE)
    public String acknowledgeAlert(@RequestParam Long alertId, @RequestParam(required = false) Long alertsPage,
                                   LoggedInInfo user) {
        boolean acknowledged = poller.getObject().acknowledgeAlert(user, alertId);
        return "redirect:" + LocalAddress.of("/admin/ViewHrmConfig")
                .with("outcome", acknowledged ? Outcome.ALERT_ACKED : Outcome.ALERT_NOT_FOUND)
                .withOptional("alertsPage", alertsPage);
    }

    private static String polled(HrmPollRun run) {
        return "redirect:" + LocalAddress.of("/admin/ViewHrmConfig")
                .with("outcome", Outcome.POLL_COMPLETED)
                .with("pollStatus", run.getStatus());
    }

    private static String page(HrmAdminConfigViewModel config, Model model) {
        model.addAttribute("hrmAdminConfig", config);
        return "hospitalReportManager/adminHrmConfig";
    }
}
