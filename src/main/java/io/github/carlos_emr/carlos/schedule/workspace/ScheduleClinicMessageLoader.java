/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import java.util.ArrayList;
import java.util.List;

import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Component;

import io.github.carlos_emr.carlos.commn.model.SystemMessage;
import io.github.carlos_emr.carlos.managers.ClinicMessageManager;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleRangeDto.ClinicMessageDto;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleRangeDto.ClinicMessagesDto;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Reads the clinic messages the Schedule Workspace shows above the calendar (#7452): once with the
 * page, and again with every range, so a page left open shows a message posted since, as the legacy
 * schedule does by reloading itself.
 *
 * @since 2026-12-22
 */
@Component
public class ScheduleClinicMessageLoader {

    private static final Logger LOGGER = MiscUtils.getLogger();

    private final ClinicMessageManager clinicMessageManager;

    /** @param clinicMessageManager reads the active messages */
    public ScheduleClinicMessageLoader(ClinicMessageManager clinicMessageManager) {
        this.clinicMessageManager = clinicMessageManager;
    }

    /**
     * @param loggedInInfo   the caller
     * @param site           the view's selected site, or {@code null} for all clinics
     * @param sessionCreated the session's creation time, part of the dismissal keys
     * @return the active messages in the legacy order; when they cannot be read, none and
     *         {@code failed}, so the page says they are missing instead of showing none
     */
    public ClinicMessagesDto load(LoggedInInfo loggedInInfo, String site, long sessionCreated) {
        try {
            List<SystemMessage> active = clinicMessageManager.getActiveMessagesForSchedule(loggedInInfo, site);
            List<ClinicMessageDto> messages = new ArrayList<>();
            for (SystemMessage message : active == null ? List.<SystemMessage>of() : active) {
                messages.add(new ClinicMessageDto(dismissKey(loggedInInfo.getLoggedInProviderNo(), sessionCreated,
                        message), message.getMessage() == null ? "" : message.getMessage()));
            }
            return new ClinicMessagesDto(List.copyOf(messages), false);
        } catch (RuntimeException failure) {
            LOGGER.warn("Schedule workspace could not load clinic messages ({})", failure.getClass().getSimpleName());
            return new ClinicMessagesDto(List.of(), true);
        }
    }

    /** The legacy schedule's dismissal key for a clinic message, character for character. */
    static String dismissKey(String providerNo, long sessionCreated, SystemMessage message) {
        long expiry = message.getExpiryDate() != null ? message.getExpiryDate().getTime() : 0L;
        int hash = message.getMessage() != null ? message.getMessage().hashCode() : 0;
        return "clinicMsgDismissed:" + (providerNo == null ? "" : providerNo) + ":" + sessionCreated + ":"
                + message.getId() + ":" + expiry + ":" + hash;
    }
}
