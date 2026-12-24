/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.commn.dao.LookupListDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleTemplateCodeDao;
import io.github.carlos_emr.carlos.commn.model.LookupList;
import io.github.carlos_emr.carlos.commn.model.LookupListItem;
import io.github.carlos_emr.carlos.commn.model.ScheduleTemplateCode;

/**
 * The clinic's schedule reference data, shared by every provider's view (#7452): the template codes
 * (colour, description, duration and booking rule of each code letter) and the appointment reason
 * code labels.
 *
 * <p>Both are clinic configuration, never patient data. They are read through their DAOs on every
 * request: those DAOs already hold the rows in the application's caches
 * ({@code CacheConfig.SCHEDULE_TEMPLATE_CODES}, {@code CacheConfig.LOOKUP_LISTS}) and drop them on
 * every write, from any screen, so a schedule polled by every front-desk screen does not query the
 * database each time and still shows an edit at once. A second copy here could only go stale.
 * The one exception is {@link #templateCodeInForce}, for the rule a move decides on inside its
 * transaction, which reads past the cache.</p>
 *
 * @since 2026-12-21
 */
@Service
public class ScheduleReferenceLoader {

    /** The colour the legacy schedule paints a template code without one. */
    public static final String DEFAULT_TEMPLATE_COLOUR = "#486ebd";

    /**
     * A hex colour stored without its {@code #}. The legacy day sheet writes the column into a
     * {@code bgcolor} attribute, whose legacy parsing accepts bare hex, so such codes paint there;
     * CSS does not, so the workspace adds the {@code #}. No CSS colour name is made of hex digits
     * alone, so a name is never mistaken for one.
     */
    private static final Pattern BARE_HEX = Pattern.compile("[0-9A-Fa-f]{3}|[0-9A-Fa-f]{6}");

    private static final String REASON_CODE_LIST = "reasonCode";

    private final ScheduleTemplateCodeDao scheduleTemplateCodeDao;
    private final LookupListDao lookupListDao;

    /**
     * @param scheduleTemplateCodeDao the template codes and their colours
     * @param lookupListDao           the appointment reason codes
     */
    public ScheduleReferenceLoader(ScheduleTemplateCodeDao scheduleTemplateCodeDao, LookupListDao lookupListDao) {
        this.scheduleTemplateCodeDao = scheduleTemplateCodeDao;
        this.lookupListDao = lookupListDao;
    }

    /** @return the template codes by code letter, never {@code null} */
    public Map<Character, TemplateCode> templateCodes() {
        return loadTemplateCodes(scheduleTemplateCodeDao);
    }

    /**
     * One template code as the database holds it, for a rule decided inside a transaction: read past
     * the shared cache, so the transaction neither decides on a cached copy nor caches what it read
     * after a newer save has evicted it ({@link ScheduleTemplateCodeDao#findByCodeUncached}).
     *
     * @param letter the code letter
     * @return the code, or empty when no code has that letter
     */
    public Optional<TemplateCode> templateCodeInForce(char letter) {
        ScheduleTemplateCode code = scheduleTemplateCodeDao.findByCodeUncached(letter);
        return code == null || code.getCode() == null ? Optional.empty() : Optional.of(templateCode(code));
    }

    /** @return the reason code labels by lookup item id, never {@code null} */
    public Map<Integer, String> reasonLabels() {
        return loadReasonLabels(lookupListDao);
    }

    private static Map<Character, TemplateCode> loadTemplateCodes(ScheduleTemplateCodeDao dao) {
        // In id order, so a letter with two rows (the ON and BC data give C twice) means its last
        // one, as on the legacy day sheet, whatever order the database returned them in.
        List<ScheduleTemplateCode> rows = new ArrayList<>(dao.findAll());
        rows.removeIf(row -> row == null || row.getCode() == null);
        rows.sort(Comparator.comparing(ScheduleTemplateCode::getId, Comparator.nullsFirst(Comparator.naturalOrder())));
        Map<Character, TemplateCode> codes = new HashMap<>();
        for (ScheduleTemplateCode code : rows) {
            codes.put(code.getCode(), templateCode(code));
        }
        return Map.copyOf(codes);
    }

    private static TemplateCode templateCode(ScheduleTemplateCode code) {
        String colour = code.getColor() == null || code.getColor().isBlank()
                ? DEFAULT_TEMPLATE_COLOUR : code.getColor().trim();
        if (BARE_HEX.matcher(colour).matches()) {
            colour = "#" + colour;
        }
        return new TemplateCode(code.getCode(), text(code.getDescription()), duration(code.getDuration()), colour,
                text(code.getConfirm()));
    }

    private static Map<Integer, String> loadReasonLabels(LookupListDao dao) {
        LookupList list = dao.findByName(REASON_CODE_LIST);
        Map<Integer, String> labels = new HashMap<>();
        if (list != null && list.getItems() != null) {
            for (LookupListItem item : list.getItems()) {
                if (item != null && item.getId() != null) {
                    labels.put(item.getId(), item.getLabel().trim());
                }
            }
        }
        return Map.copyOf(labels);
    }

    private static String text(String value) {
        return value == null ? "" : value;
    }

    private static int duration(String value) {
        if (value == null) {
            return 0;
        }
        try {
            return Math.max(0, Integer.parseInt(value.trim()));
        } catch (NumberFormatException notANumber) {
            return 0;
        }
    }

    /**
     * One schedule template code.
     *
     * @param code        the code letter a template timecode uses
     * @param description its description, shown on hover
     * @param duration    the appointment length it books, in minutes ({@code 0} when not a number)
     * @param colour      its colour ({@link #DEFAULT_TEMPLATE_COLOUR} when none is set)
     * @param confirm     its booking rule: {@code Yes}, {@code Day}, {@code Wk}, {@code Onc} or
     *                    anything else for none
     */
    public record TemplateCode(char code, String description, int duration, String colour, String confirm) {
    }
}
