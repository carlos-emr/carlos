/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The legacy schedule's keyboard shortcuts for the Schedule Workspace (#7452): which key opens what.
 *
 * <p>The key codes come from the message keys the legacy day and month sheets compare against
 * ({@code global.adminShortcut} and the rest; a code is the upper-case letter, A is 65), so a
 * translation that moves a shortcut moves it in both schedules. The addresses and window sizes are
 * the ones {@code appointmentprovideradminday.jsp} opens, plus Billing from
 * {@code appointmentprovideradminmonth.jsp}, which only the month view answers. Calendar, Month,
 * Today, View all and the Ctrl shortcut that signs out are carried out by the page itself and have
 * no address.</p>
 *
 * <p>A key that does not parse is left out rather than bound to a wrong key, and Resources and Help
 * are left out when the clinic has no resource address.</p>
 *
 * @since 2026-12-21
 */
final class ScheduleShortcutComposer {

    private static final Pattern KEY_CODE = Pattern.compile("^\\+?(\\d{1,3})$");
    private static final Pattern BILL_REGION = Pattern.compile("[A-Z]{2}");
    private static final int LARGE_HEIGHT = 800;
    private static final int LARGE_WIDTH = 1200;

    private ScheduleShortcutComposer() {
    }

    /**
     * One shortcut.
     *
     * @param kind      what it opens: an address for most kinds, a page action for {@code calendar},
     *                  {@code month}, {@code today}, {@code viewall} and {@code logout}
     * @param keyCode   the key, as the legacy pages compare it
     * @param url       the address to open, {@code null} for a page action
     * @param height    the popup's height, {@code null} for a page action or a named window
     * @param width     the popup's width, {@code null} for a page action or a named window
     * @param monthOnly only the month view answers it
     */
    record Shortcut(String kind, int keyCode, String url, Integer height, Integer width, boolean monthOnly) {
    }

    /**
     * Who the shortcuts are for, and the values their addresses carry.
     *
     * @param contextPath     the application's context path
     * @param providerNo      the logged-in provider
     * @param userName        the provider's first and last name, as the legacy pages pass it to
     *                        Messenger and Consultations
     * @param settings        the provider's schedule settings (hours, slot, group, bill region)
     * @param resourceBaseUrl the clinic's resource and help address, blank for none
     */
    record Context(String contextPath, String providerNo, String userName, ScheduleWorkspaceSettings settings,
                   String resourceBaseUrl) {
    }

    /**
     * @param messages the request locale's messages
     * @param context  the provider and the values the addresses carry
     * @return the shortcuts, in the legacy handler's order
     */
    static List<Shortcut> compose(ScheduleMessages messages, Context context) {
        String ctx = context.contextPath() == null ? "" : context.contextPath();
        String self = context.providerNo() == null ? "" : context.providerNo();
        String userName = context.userName() == null ? "" : context.userName();
        ScheduleWorkspaceSettings settings = context.settings();
        List<Shortcut> shortcuts = new ArrayList<>();

        add(shortcuts, messages, "global.adminShortcut", "admin", ctx + "/administration", null, null, false);
        add(shortcuts, messages, "global.calendarShortcut", "calendar", null, null, null, false);
        add(shortcuts, messages, "global.edocShortcut", "edoc",
                new ScheduleUrl(ctx, "/documentManager/ViewDocumentReport").param("function", "providers")
                        .param("functionid", self).toString(), LARGE_HEIGHT, LARGE_WIDTH, false);
        String resources = context.resourceBaseUrl() == null ? "" : context.resourceBaseUrl().trim();
        if (!resources.isEmpty()) {
            add(shortcuts, messages, "global.resourcesShortcut", "resources", resources, 550, 687, false);
            add(shortcuts, messages, "global.helpShortcut", "help", resources, 600, 750, false);
        }
        add(shortcuts, messages, "global.ticklerShortcut", "tickler", ctx + "/tickler/ViewTicklerMain",
                LARGE_HEIGHT, LARGE_WIDTH, false);
        add(shortcuts, messages, "global.labShortcut", "lab",
                new ScheduleUrl(ctx, "/web/inboxhub/Inboxhub").param("method", "displayInboxForm").toString(),
                LARGE_HEIGHT, LARGE_WIDTH, false);
        add(shortcuts, messages, "global.msgShortcut", "msg",
                new ScheduleUrl(ctx, "/messenger/DisplayMessages").param("providerNo", self)
                        .param("userName", userName).toString(), LARGE_HEIGHT, LARGE_WIDTH, false);
        add(shortcuts, messages, "global.monthShortcut", "month", null, null, null, false);
        add(shortcuts, messages, "global.conShortcut", "con",
                new ScheduleUrl(ctx, "/encounter/IncomingConsultation").param("providerNo", self)
                        .param("userName", userName).toString(), LARGE_HEIGHT, LARGE_WIDTH, false);
        add(shortcuts, messages, "global.reportShortcut", "report", ctx + "/report/ViewReportindex",
                LARGE_HEIGHT, LARGE_WIDTH, false);
        if (settings != null) {
            // Without the group the legacy page passes: a group changed on the workspace does not load
            // the page again, and Preferences would show, and save, the group from before the change.
            add(shortcuts, messages, "global.prefShortcut", "pref",
                    new ScheduleUrl(ctx, "/provider/ViewProviderPreference").param("provider_no", self)
                            .param("start_hour", String.valueOf(settings.startHour()))
                            .param("end_hour", String.valueOf(settings.endHour()))
                            .param("every_min", String.valueOf(settings.everyMin())).toString(), 715, 680, false);
        }
        add(shortcuts, messages, "global.searchShortcut", "search", ctx + "/demographic/ViewSearch", 550, 687, false);
        add(shortcuts, messages, "global.dayShortcut", "today", null, null, null, false);
        add(shortcuts, messages, "global.viewShortcut", "viewall", null, null, null, false);
        add(shortcuts, messages, "global.workflowShortcut", "workflow", ctx + "/oscarWorkflow/WorkFlowList",
                LARGE_HEIGHT, LARGE_WIDTH, false);
        String region = settings == null || settings.billRegion() == null ? ""
                : settings.billRegion().trim().toUpperCase(Locale.ROOT);
        if (BILL_REGION.matcher(region).matches()) {
            add(shortcuts, messages, "global.billingShortcut", "billing",
                    new ScheduleUrl(ctx, "/billing/CA/" + region + "/ViewBillingReportCenter")
                            .param("displaymode", "billreport").param("providerview", self).toString(),
                    600, 1024, true);
        }
        add(shortcuts, messages, "global.btnLogoutShortcut", "logout", null, null, null, false);
        return List.copyOf(shortcuts);
    }

    private static void add(List<Shortcut> shortcuts, ScheduleMessages messages, String key, String kind,
                            String url, Integer height, Integer width, boolean monthOnly) {
        int code = keyCode(messages.get(key, ""));
        if (code > 0) {
            shortcuts.add(new Shortcut(kind, code, url, height, width, monthOnly));
        }
    }

    /**
     * @param value a shortcut message, such as {@code 65} or {@code +84}
     * @return the key code it names, or {@code 0} when it names none
     */
    static int keyCode(String value) {
        if (value == null) {
            return 0;
        }
        Matcher matcher = KEY_CODE.matcher(value.trim());
        if (!matcher.matches()) {
            return 0;
        }
        int code = Integer.parseInt(matcher.group(1));
        return code >= 1 && code <= 255 ? code : 0;
    }
}
