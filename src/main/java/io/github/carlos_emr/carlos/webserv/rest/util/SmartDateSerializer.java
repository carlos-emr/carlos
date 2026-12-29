/**
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2025. Magenta Health. All Rights Reserved.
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
 * This software was written for
 * Magenta Health
 * Toronto, Ontario, Canada
 */
package io.github.carlos_emr.carlos.webserv.rest.util;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.AnnotationIntrospector;
import com.fasterxml.jackson.databind.BeanProperty;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.ser.ContextualSerializer;

import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;

/**
 * OAuth Date serializer with declared calendar/clock semantics and an explicit legacy profile.
 * The legacy profile and uncontracted standalone values preserve the original behavior:
 * - Dates on epoch date (1970-01-01) with time components are serialized as "HH:mm:ss" strings
 * - Dates with time component 00:00:00 are serialized as "yyyy-MM-dd" strings
 * - Dates with actual time components are serialized as epoch timestamps
 * - Respects @JsonFormat annotations (epoch format takes precedence)
 *
 * <p>It is registered (through {@link SmartDateModule}) only on the OAuth {@code /ws/services}
 * mapper, the surface third-party integrations such as Ocean call; the session {@code /ws/rs}
 * mapper writes every unannotated {@code Date} as epoch milliseconds.
 *
 * <p>RestDateSemantics declares calendar/clock properties in the REST response graph. The
 * compatibility profile retains value inference; that historical inference is stable only for a field that
 * always holds the same kind of value: a calendar date (a {@code DATE} column, always midnight)
 * or a clock time (a {@code TIME} column, always on 1970-01-01). A field that holds a full
 * timestamp would otherwise turn into a string whenever its value happened to fall on midnight,
 * and integrations that read epoch milliseconds break on it (issue #3877). Such a field must carry
 * {@code @JsonFormat(shape = JsonFormat.Shape.NUMBER)}, including on an entity a REST response
 * embeds. {@code RestTransferObjectDateShapeContractUnitTest} walks every {@code Date} a
 * {@code /ws/services} response can carry and fails the build for one that is neither epoch-shaped
 * nor listed there as a calendar date or clock time.
 */
public class SmartDateSerializer extends JsonSerializer<Date> implements ContextualSerializer {

    private static final ThreadLocal<SimpleDateFormat> DATE_FORMAT = ThreadLocal.withInitial(() -> new SimpleDateFormat("yyyy-MM-dd"));
    private static final ThreadLocal<SimpleDateFormat> TIME_FORMAT = ThreadLocal.withInitial(() -> new SimpleDateFormat("HH:mm:ss"));
    private final boolean forceEpoch;
    private final RestDateSemantics.Kind declared;

    public SmartDateSerializer() {
        this(false, null);
    }

    public SmartDateSerializer(boolean forceEpoch) {
        this(forceEpoch, null);
    }

    private SmartDateSerializer(boolean forceEpoch, RestDateSemantics.Kind declared) {
        this.forceEpoch = forceEpoch;
        this.declared = declared;
    }

    @Override
    public void serialize(Date date, JsonGenerator gen, SerializerProvider serializers) throws IOException {
        if (date == null) {
            gen.writeNull();
            return;
        }

        // If forceEpoch is true (from @JsonFormat annotation), always serialize as epoch
        if (forceEpoch) {
            gen.writeNumber(date.getTime());
            return;
        }

        if (declared != null && JsonDateProfile.current() != JsonDateProfile.LEGACY_VALUE_INFERENCE) {
            String pattern = declared == RestDateSemantics.Kind.DATE ? "yyyy-MM-dd" : "HH:mm:ss";
            gen.writeString(new SimpleDateFormat(pattern, java.util.Locale.ROOT).format(date));
            return;
        }

        // Preserve historical inference only for the explicit profile or uncontracted values.
        // Check if the date represents a time-only value (epoch date 1970-01-01)
        Calendar cal = Calendar.getInstance();
        cal.setTime(date);

        int year = cal.get(Calendar.YEAR);
        int month = cal.get(Calendar.MONTH); // 0-based
        int day = cal.get(Calendar.DAY_OF_MONTH);
        int hour = cal.get(Calendar.HOUR_OF_DAY);
        int minute = cal.get(Calendar.MINUTE);
        int second = cal.get(Calendar.SECOND);
        int millisecond = cal.get(Calendar.MILLISECOND);

        // If date is epoch date (1970-01-01), treat as time-only and serialize as HH:mm:ss
        if (year == 1970 && month == 0 && day == 1) {
            gen.writeString(TIME_FORMAT.get().format(date));
        }
        // If time is exactly midnight (00:00:00.000), treat as date-only and serialize as string
        else if (hour == 0 && minute == 0 && second == 0 && millisecond == 0) {
            gen.writeString(DATE_FORMAT.get().format(date));
        } else {
            // Otherwise, serialize as epoch timestamp
            gen.writeNumber(date.getTime());
        }
    }

    @Override
    public JsonSerializer<?> createContextual(SerializerProvider prov, BeanProperty property) {
        AnnotationIntrospector ai = prov.getAnnotationIntrospector();
        if (property != null && ai != null && property.getMember() != null) {
            JsonFormat.Value format = ai.findFormat(property.getMember());
            if (format != null && format.getShape() == JsonFormat.Shape.NUMBER) {
                return new SmartDateSerializer(true);
            }
            RestDateSemantics.Kind kind = RestDateSemantics.find(property.getMember().getDeclaringClass(), property.getName());
            if (kind != null) return new SmartDateSerializer(false, kind);
        }
        return this;
    }
}