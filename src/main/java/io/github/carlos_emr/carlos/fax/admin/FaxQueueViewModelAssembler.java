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
 *
 * Split off from faxStatusResults.jspf and ManageFaxesController.java.
 */
package io.github.carlos_emr.carlos.fax.admin;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.time.DateFormatUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.FaxClientLogDao;
import io.github.carlos_emr.carlos.commn.dao.FaxConfigDao;
import io.github.carlos_emr.carlos.commn.dao.FaxJobDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.FaxClientLog;
import io.github.carlos_emr.carlos.commn.model.FaxConfig;
import io.github.carlos_emr.carlos.commn.model.FaxJob;
import io.github.carlos_emr.carlos.commn.model.ProviderData;
import io.github.carlos_emr.carlos.fax.provider.FaxDestination;
import io.github.carlos_emr.carlos.fax.provider.FaxRouting;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Searches the faxes for the page "Manage Faxes" and says what can be done with each of them.
 *
 * @since 2026-12-31
 */
@Service
public class FaxQueueViewModelAssembler {

    private static final Logger LOGGER = MiscUtils.getLogger();
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("uuuu-M-d")
            .withResolverStyle(ResolverStyle.LENIENT);
    private static final String ALL = "-1";
    private static final String NOBODY = "N/A";

    private final SecurityInfoManager rights;
    private final FaxJobDao faxes;
    private final FaxClientLogDao logs;
    private final FaxConfigDao accounts;
    private final ProviderDataDao providers;
    private final DemographicDao patients;

    public FaxQueueViewModelAssembler(SecurityInfoManager rights, FaxJobDao faxes, FaxClientLogDao logs,
            FaxConfigDao accounts, ProviderDataDao providers, DemographicDao patients) {
        this.rights = rights;
        this.faxes = faxes;
        this.logs = logs;
        this.accounts = accounts;
        this.providers = providers;
        this.patients = patients;
    }

    public FaxQueueViewModel assemble(LoggedInInfo user, FaxQueueSearchForm form) {
        LocalDate first = day(form.dateBegin(), "start");
        LocalDate last = day(form.dateEnd(), "end");
        List<FaxJob> found = faxes.getFaxStatusByDateDemographicProviderStatusTeam(patient(form.demographic_no()),
                chosen(form.oscarUser()), chosen(form.status()), chosen(form.team()),
                first == null ? null : startOf(first), last == null ? null : endOf(last));
        return new FaxQueueViewModel(rows(found, rights.hasPrivilege(user, "_admin.fax,_admin", "w", null)));
    }

    private static String chosen(String value) {
        return ALL.equals(value) ? null : value;
    }

    private static String patient(String number) {
        return StringUtils.isEmpty(number) || "null".equals(number) ? null : number;
    }

    /** @return {@code null} if the search is not limited, or the day cannot be read */
    private static LocalDate day(String text, String which) {
        if (StringUtils.isEmpty(text)) {
            return null;
        }
        try {
            return LocalDate.parse(text, DAY);
        } catch (DateTimeParseException _) {
            LOGGER.error("Unparseable fax status {} date", which);
            return null;
        }
    }

    private static Date startOf(LocalDate day) {
        return Date.from(day.atStartOfDay(ZoneId.systemDefault()).toInstant());
    }

    private static Date endOf(LocalDate day) {
        return Date.from(day.plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().minusMillis(1));
    }

    private List<FaxQueueViewModel.Row> rows(List<FaxJob> found, boolean mayChange) {
        List<FaxConfig> all = accounts.findAll(0, null);
        Set<String> active = FaxRouting.activeLines(all);
        Set<String> blocked = FaxRouting.blockedLines(all);
        Map<Integer, String> types = loggedTypes(found);
        Map<String, String> providerNames = new HashMap<>();
        Map<Integer, String> patientNames = new HashMap<>();
        return found.stream().map(fax -> new FaxQueueViewModel.Row(fax.getId(), type(fax, types.get(fax.getId())),
                providerNames.computeIfAbsent(StringUtils.defaultString(fax.getOscarUser()), this::providerName),
                fax.getUser(),
                patientNames.computeIfAbsent(fax.getDemographicNo() == null ? 0 : fax.getDemographicNo(),
                        this::patientName),
                fax.getRecipient(), fax.getStatus() == null ? "" : fax.getStatus().name(), fax.getStatusString(),
                fax.getStamp() == null ? "" : DateFormatUtils.format(fax.getStamp(), "yyyy-MM-dd HH:mm:ss"),
                fax.getDestination(),
                mayChange ? buttons(fax, active, blocked) : FaxQueueViewModel.Buttons.NONE)).toList();
    }

    private Map<Integer, String> loggedTypes(List<FaxJob> found) {
        return logs.findClientLogbyFaxIds(found.stream().map(FaxJob::getId).toList()).stream()
                .filter(entry -> entry.getTransactionType() != null)
                .collect(Collectors.toMap(FaxClientLog::getFaxId, FaxClientLog::getTransactionType,
                        (first, _) -> first));
    }

    /**
     * What was sent. Rows from before the log know it only from the direction and the name of the file. The direction comes
     * first: the name of a received file says nothing.
     */
    private static String type(FaxJob fax, String logged) {
        if (logged != null) {
            return switch (logged) {
                case "EFORM", "DOCUMENT", "FORM" -> logged;
                case "RX" -> "PRESCRIPTION";
                case "CONSULTATION" -> "CONSULT";
                // A type this page does not know: say no more than that it is a fax.
                default -> "FAX";
            };
        }
        if (fax.getDirection() == FaxJob.Direction.IN) {
            return "RECEIVED FAX";
        }
        String file = StringUtils.defaultString(fax.getFile_name());
        if (file.contains("Consult")) {
            return "CONSULT";
        }
        if (file.contains("prescription")) {
            return "PRESCRIPTION";
        }
        return fax.getDirection() == null && file.contains("fax") ? "RECEIVED FAX" : "EFORM";
    }

    /** @return the number if the provider is not there any more, so that one old fax does not break the list */
    private String providerName(String number) {
        if (number.isEmpty()) {
            return NOBODY;
        }
        ProviderData provider = providers.find(number);
        return provider == null ? number : provider.getLastName() + ", " + provider.getFirstName();
    }

    /** @return the number if there is no such patient; 0 stands for a document that belongs to no patient */
    private String patientName(int number) {
        if (number <= 0) {
            return NOBODY;
        }
        Demographic patient = patients.getDemographic(String.valueOf(number));
        return patient == null ? String.valueOf(number) : patient.getDisplayName();
    }

    /**
     * A received fax is never sent again: its row has no line to send from, and the status RESENT would remove the mark by
     * which the import knows that it has the fax already.
     */
    private static FaxQueueViewModel.Buttons buttons(FaxJob fax, Set<String> active, Set<String> blocked) {
        boolean outgoing = fax.getDirection() != FaxJob.Direction.IN;
        boolean canSend = outgoing && active.contains(FaxDestination.accountNumber(fax.getFax_line()));
        boolean unsent = outgoing && fax.getJobId() == null;
        return switch (fax.getStatus()) {
            case ERROR -> new FaxQueueViewModel.Buttons(canSend, true, false, false, false);
            case COMPLETE -> new FaxQueueViewModel.Buttons(canSend, false, false, false, false);
            case UNKNOWN -> new FaxQueueViewModel.Buttons(false, false, unsent && fax.getFax_line() != null, false, false);
            case WAITING -> {
                boolean local = unsent && FaxRouting.isBlocked(blocked, fax.getFax_line());
                yield new FaxQueueViewModel.Buttons(false, false, false, canSend || local, local);
            }
            case SENT -> new FaxQueueViewModel.Buttons(false, false, false, canSend, false);
            case null, default -> FaxQueueViewModel.Buttons.NONE;
        };
    }
}
