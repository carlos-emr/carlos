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
 *
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.lab.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.util.Calendar;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.documentManager.TicklerAttachmentService;
import io.github.carlos_emr.carlos.documentManager.data.TicklerAttachmentParameters;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData.ReportChainUpdate;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Runs the macros that a provider keeps in the preferences for the reports of the Inbox. A macro acknowledges the
 * report, or files a tickler with the report attached, or does both.
 *
 * @since 2019-07-05
 */
@Service
public class LabMacroService {

    /**
     * The report on the screen, as its page names it.
     *
     * @param number its number, which is unique among the reports of its type
     * @param type HL7, MDS, CML or BCP for a laboratory report, DOC for a document
     * @param patient the number of the patient on the page; a macro files no tickler without it
     * @param versions the numbers of the versions that the page shows, or null
     */
    public record Report(String number, String type, String patient, String versions) {
        private boolean isDocument() {
            return LabResultData.DOCUMENT.equals(StringUtils.trimToEmpty(type));
        }
    }

    /**
     * What the macros of one name did.
     *
     * @param success whether at least one of them ran to its end
     * @param acknowledged whether the report was acknowledged. A macro that only files a tickler leaves it new.
     * @param clearedCount how many rows of the Inbox are not new any more: the report and the older versions with it.
     *                     Its counters count rows, so the page cannot know this itself.
     * @param affectedVersionIds the versions that were acknowledged or filed
     */
    public record Outcome(boolean success, boolean acknowledged, int clearedCount, List<Integer> affectedVersionIds) {

        private static final Outcome NOTHING_DONE = new Outcome(false, false, 0, List.of());

        private static Outcome done(ReportChainUpdate acknowledgement) {
            return acknowledgement == null ? new Outcome(true, false, 0, List.of())
                    : new Outcome(true, true, acknowledgement.clearedCount(), acknowledgement.affectedVersionIds());
        }

        /**
         * Both ran on the same report. The second one only stamps the rows again that the first one took out of the new
         * ones, so their numbers do not add up.
         */
        private Outcome and(Outcome other) {
            return new Outcome(success || other.success, acknowledged || other.acknowledged,
                    Math.max(clearedCount, other.clearedCount),
                    Stream.concat(affectedVersionIds.stream(), other.affectedVersionIds.stream()).distinct().toList());
        }
    }

    /** A tickler that has passed all checks and is not stored yet. */
    private record Reminder(Tickler tickler, Map<DocumentType, Set<String>> attachment) {
    }

    private static final Logger logger = MiscUtils.getLogger();
    private static final ObjectMapper JSON = new ObjectMapper();

    /** The units in which the preferences store the time until a tickler is due: days, weeks, months and years. */
    private static final Map<Integer, Integer> TIME_UNITS =
            Map.of(1, Calendar.DATE, 7, Calendar.WEEK_OF_YEAR, 30, Calendar.MONTH, 365, Calendar.YEAR);

    private final UserPropertyDAO preferences;
    private final TicklerAttachmentService ticklers;
    private final CommonLabResultWriteService reportWrites;

    public LabMacroService(UserPropertyDAO preferences, TicklerAttachmentService ticklers,
            CommonLabResultWriteService reportWrites) {
        this.preferences = preferences;
        this.ticklers = ticklers;
        this.reportWrites = reportWrites;
    }

    /**
     * Runs every macro of this name, because nothing stops a provider from giving a name twice.
     *
     * @return empty if the provider keeps no macros
     * @throws JsonProcessingException if the stored macros cannot be read
     */
    public Optional<Outcome> run(LoggedInInfo user, String name, Report report) throws JsonProcessingException {
        UserProperty macros = preferences.getProp(user.getLoggedInProviderNo(), UserProperty.LAB_MACRO_JSON);
        if (macros == null || StringUtils.isEmpty(macros.getValue())) {
            return Optional.empty();
        }
        Outcome outcome = Outcome.NOTHING_DONE;
        for (JsonNode macro : JSON.readTree(macros.getValue())) {
            if (macro.hasNonNull("name") && name.equals(macro.get("name").asText())) {
                outcome = outcome.and(runOne(user, macro, report));
            }
        }
        return Optional.of(outcome);
    }

    /** A tickler that would be refused is found out first: such a macro must not acknowledge the report either. */
    private Outcome runOne(LoggedInInfo user, JsonNode macro, Report report) {
        Reminder reminder;
        try {
            reminder = prepareReminder(user, macro.path("tickler"), report);
        } catch (SecurityException | IllegalArgumentException refused) {
            logger.warn("Lab macro not run: lab attachment refused ({})", refused.getClass().getSimpleName());
            return Outcome.NOTHING_DONE;
        }
        ReportChainUpdate acknowledgement = null;
        if (macro.has("acknowledge")) {
            Integer number = readNumber(report);
            if (number == null) {
                return Outcome.NOTHING_DONE;
            }
            acknowledgement = acknowledge(user, number, macro.path("acknowledge").path("comment").asText(""), report);
        }
        if (reminder != null) {
            store(user, reminder);
        }
        return Outcome.done(acknowledgement);
    }

    /**
     * @return null if the macro files no tickler, if its definition names nobody or no message, or if the page is not
     *         that of a patient
     * @throws SecurityException if the user may not attach the report to a tickler of this patient
     * @throws IllegalArgumentException if the number of the patient or of the report cannot be used
     */
    private Reminder prepareReminder(LoggedInInfo user, JsonNode definition, Report report) {
        if (definition.isMissingNode() || StringUtils.isEmpty(report.patient())) {
            return null;
        }
        if (!definition.hasNonNull("taskAssignedTo") || !definition.hasNonNull("message")) {
            logger.info("A lab macro files no tickler, because its definition names no assignee or no message");
            return null;
        }
        var tickler = new Tickler();
        tickler.setDemographicNo(Integer.parseInt(report.patient()));
        tickler.setTaskAssignedTo(definition.get("taskAssignedTo").asText());
        tickler.setMessage(definition.get("message").asText());
        tickler.setCreator(user.getLoggedInProviderNo());
        setDueDate(tickler, definition);
        Map<DocumentType, Set<String>> attachment = attachment(report);
        ticklers.requireAttachable(user, tickler.getDemographicNo(), attachment);
        return new Reminder(tickler, attachment);
    }

    /** A document cannot be attached as a laboratory report: the two have numbers of their own. */
    private static Map<DocumentType, Set<String>> attachment(Report report) {
        if (!report.isDocument()) {
            return Map.of(DocumentType.LAB, Set.of(TicklerAttachmentParameters.labValue(report.type(), report.number())));
        }
        if (StringUtils.isBlank(report.number())) {
            // Taken for "attach nothing", it would leave a tickler that does not say what it is about.
            throw new IllegalArgumentException("A document without a number");
        }
        return Map.of(DocumentType.DOC, Set.of(report.number().trim()));
    }

    /** Without a time that can be used, the tickler is due today. */
    private static void setDueDate(Tickler tickler, JsonNode definition) {
        if (!definition.hasNonNull("quantity") || !definition.hasNonNull("timeUnits")) {
            return;
        }
        try {
            int quantity = Integer.parseInt(definition.get("quantity").asText());
            Integer unit = TIME_UNITS.get(Integer.parseInt(definition.get("timeUnits").asText()));
            if (quantity <= 0 || unit == null) {
                logger.warn("A lab macro has no usable time for its tickler");
                return;
            }
            Calendar date = Calendar.getInstance();
            date.add(unit, quantity);
            tickler.setServiceDate(date.getTime());
        } catch (NumberFormatException unusable) {
            logger.warn("Invalid numeric value for quantity or timeUnits in tickler macro ({})",
                    unusable.getClass().getSimpleName());
        }
    }

    private static Integer readNumber(Report report) {
        try {
            return Integer.valueOf(report.number());
        } catch (NumberFormatException unusable) {
            logger.warn("Cannot acknowledge lab: invalid segment identifier ({})", unusable.getClass().getSimpleName());
            return null;
        }
    }

    /**
     * Acknowledges the report and files its older versions, as the button does it. The Inbox shows one row for all
     * versions, and with an older one still new the row would stay.
     */
    private ReportChainUpdate acknowledge(LoggedInInfo user, int number, String comment, Report report) {
        ReportChainUpdate stored = reportWrites.updateReviewedReportStatus(number, user, 'A', comment,
                report.type(), skipsComments(user), report.versions());
        // It is committed. A failure of the audit must not make the provider run the macro again.
        try {
            // The patient is the one whose chart has the report, not the one whom the request names.
            LogAction.addLogSynchronous(user, LogConst.ACK,
                    report.isDocument() ? LogConst.CON_DOCUMENT : LogConst.CON_MDS_LAB,
                    Integer.toString(number), stored.patient(), "labType=" + report.type());
        } catch (RuntimeException failure) {
            logger.error("Lab macro acknowledgement completed but audit logging failed: {}",
                    LogSafe.exceptionTrace(failure));
        }
        return stored;
    }

    private void store(LoggedInInfo user, Reminder reminder) {
        Tickler tickler = reminder.tickler();
        ticklers.createWithAttachments(user, tickler, reminder.attachment());
        // It is stored as well.
        try {
            LogAction.addLogSynchronous(user, LogConst.ADD, LogConst.CON_TICKLER, String.valueOf(tickler.getId()),
                    String.valueOf(tickler.getDemographicNo()), null);
        } catch (RuntimeException failure) {
            logger.error("Lab macro tickler created but audit logging failed: {}", LogSafe.exceptionTrace(failure));
        }
    }

    // FindSecBugs IMPROPER_UNICODE: compares a preference of the user; no right depends on it.
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "compares a preference of the user; no right depends on it")
    private boolean skipsComments(LoggedInInfo user) {
        UserProperty preference = preferences.getProp(user.getLoggedInProviderNo(), UserProperty.LAB_ACK_COMMENT);
        return preference != null && "yes".equalsIgnoreCase(preference.getValue());
    }
}
