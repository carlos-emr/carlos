/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Pattern;

import org.springframework.stereotype.Service;

import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.LoadingCache;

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
 * <p>Both are clinic configuration, never patient data. They are held for a minute so that a
 * schedule polled by every front-desk screen does not read them on each poll; an edit in the
 * template code screen calls {@link #invalidate()}, and other edits show within the minute. A failed
 * load is not cached: the next request reads again.</p>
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
    private static final Duration TIME_TO_LIVE = Duration.ofMinutes(1);
    private static final String KEY = "clinic";

    private final LoadingCache<String, Map<Character, TemplateCode>> templateCodes;
    private final LoadingCache<String, Map<Integer, String>> reasonLabels;

    public ScheduleReferenceLoader(ScheduleTemplateCodeDao scheduleTemplateCodeDao, LookupListDao lookupListDao) {
        this.templateCodes = Caffeine.newBuilder().maximumSize(1).expireAfterWrite(TIME_TO_LIVE)
                .build(key -> loadTemplateCodes(scheduleTemplateCodeDao));
        this.reasonLabels = Caffeine.newBuilder().maximumSize(1).expireAfterWrite(TIME_TO_LIVE)
                .build(key -> loadReasonLabels(lookupListDao));
    }

    /** @return the template codes by code letter, never {@code null} */
    public Map<Character, TemplateCode> templateCodes() {
        return templateCodes.get(KEY);
    }

    /** @return the reason code labels by lookup item id, never {@code null} */
    public Map<Integer, String> reasonLabels() {
        return reasonLabels.get(KEY);
    }

    /** Drops the held reference data, so the next read loads it again. */
    public void invalidate() {
        templateCodes.invalidateAll();
        reasonLabels.invalidateAll();
    }

    private static Map<Character, TemplateCode> loadTemplateCodes(ScheduleTemplateCodeDao dao) {
        Map<Character, TemplateCode> codes = new HashMap<>();
        for (ScheduleTemplateCode code : dao.findAll()) {
            if (code == null || code.getCode() == null) {
                continue;
            }
            String colour = code.getColor() == null || code.getColor().isBlank()
                    ? DEFAULT_TEMPLATE_COLOUR : code.getColor().trim();
            if (BARE_HEX.matcher(colour).matches()) {
                colour = "#" + colour;
            }
            codes.put(code.getCode(), new TemplateCode(code.getCode(), text(code.getDescription()),
                    duration(code.getDuration()), colour, text(code.getConfirm())));
        }
        return Map.copyOf(codes);
    }

    private static Map<Integer, String> loadReasonLabels(LookupListDao dao) {
        LookupList list = dao.findByName(REASON_CODE_LIST);
        Map<Integer, String> labels = new HashMap<>();
        if (list != null && list.getItems() != null) {
            for (LookupListItem item : list.getItems()) {
                if (item != null && item.getId() != null && item.getLabel() != null) {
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
