/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.temporal;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoField;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;

/**
 * One interpreted observation. Retain original evidence outside this object.
 * A calendar supplied by the sender and the clinic date of an instant are
 * distinct views. Only a resolved reading can participate in exact ordering.
 */
public sealed interface ClinicalMoment {
    /** How the original field was interpreted. */
    enum Status {
        /** The source field is absent. */
        MISSING,
        /** The field is present with no characters. */
        EMPTY,
        /** The sender supplied the HL7 null marker. */
        EXPLICIT_NULL,
        /** The token violates the supported syntax or calendar rules. */
        INVALID,
        /** The source stops before seconds and admits no exact ordering. */
        PARTIAL,
        /** The clock has neither a supplied offset nor a trusted sender zone. */
        ZONE_UNKNOWN,
        /** The local clock falls in a skipped interval in the sender zone. */
        GAP,
        /** Multiple offsets fit the clock and the sender did not select one. */
        AMBIGUOUS,
        /** The supplied offset disagrees with the sender zone over the entire stated interval. */
        CONFLICT,
        /** The instant falls outside the UTC storage contract. */
        UNREPRESENTABLE,
        /** A unique instant fits the UTC storage contract. */
        RESOLVED
    }

    /** Finest unit explicitly present in the source. */
    enum Precision {
        /** No usable source precision. */
        UNKNOWN,
        /** Calendar year only. */
        YEAR,
        /** Year and month. */
        MONTH,
        /** Complete calendar date. */
        DAY,
        /** Clock through the hour. */
        HOUR,
        /** Clock through the minute. */
        MINUTE,
        /** Clock through whole seconds. */
        SECOND,
        /** Clock with one fractional second digit. */
        FRACTION_1,
        /** Clock with two fractional second digits. */
        FRACTION_2,
        /** Clock with three fractional second digits. */
        FRACTION_3,
        /** Clock with four fractional second digits. */
        FRACTION_4
    }

    /** {@return the interpretation, including any reason that prevents exact ordering} */
    Status status();

    /** {@return the source precision, or {@link Precision#UNKNOWN} for unavailable values} */
    Precision precision();

    /** {@return the explicit offset even on conflict, or empty if none was retained} */
    default Optional<ZoneOffset> suppliedOffset() {
        return Optional.empty();
    }

    /** {@return the sender calendar at its original precision, or empty for an unavailable value} */
    default Optional<ClinicalDate> sourceDate() {
        return Optional.empty();
    }

    /** {@return the ordering instant only for {@link Status#RESOLVED}, otherwise empty} */
    default Optional<Instant> resolvedInstant() {
        return Optional.empty();
    }

    /**
     * View the same instant in a caller-selected zone.
     * @param zone zone for viewing the resolved instant
     * @return the local date and time in that zone, or empty when the instant is unresolved
     * @throws NullPointerException if the zone is null, even for an unresolved value
     */
    default Optional<ZonedDateTime> inZone(ZoneId zone) {
        Objects.requireNonNull(zone);
        return resolvedInstant().map(value -> value.atZone(zone));
    }

    /**
     * Derive the local day from the instant in the requested zone.
     * @param zone zone for viewing the resolved instant
     * @return the calendar day in that zone, or empty when the instant is unresolved
     * @throws NullPointerException if the zone is null, even for an unresolved value
     */
    default Optional<LocalDate> calendarDateIn(ZoneId zone) {
        return inZone(zone).map(ZonedDateTime::toLocalDate);
    }

    /** Source states with no usable calendar value. */
    enum Unavailable implements ClinicalMoment {
        /** Corresponds to {@link Status#MISSING}. */
        MISSING,
        /** Corresponds to {@link Status#EMPTY}. */
        EMPTY,
        /** Corresponds to {@link Status#EXPLICIT_NULL}. */
        EXPLICIT_NULL,
        /** Corresponds to {@link Status#INVALID}. */
        INVALID;

        @Override
        public Status status() {
            return switch (this) {
                case MISSING -> Status.MISSING;
                case EMPTY -> Status.EMPTY;
                case EXPLICIT_NULL -> Status.EXPLICIT_NULL;
                case INVALID -> Status.INVALID;
            };
        }

        @Override
        public Precision precision() {
            return Precision.UNKNOWN;
        }
    }

    /**
     * Preserves omitted clock components without inventing zeroes.
     * @param date source calendar at its supplied precision
     * @param hour optional local hour from 0 through 23
     * @param minute optional minute from 0 through 59
     * @param suppliedOffset offset explicitly supplied with the reading
     * @param senderZone trusted named sender zone, if known
     */
    record Partial(ClinicalDate date, OptionalInt hour, OptionalInt minute,
                   Optional<ZoneOffset> suppliedOffset, Optional<ZoneId> senderZone) implements ClinicalMoment {
        /**
         * Construct a reading without a trusted sender zone.
         * @param date source calendar at its supplied precision
         * @param hour optional local hour from 0 through 23
         * @param minute optional minute from 0 through 59
         * @param suppliedOffset offset explicitly supplied with the reading
         * @throws NullPointerException if any argument is null
         * @throws IllegalArgumentException if the hour lacks a day or the minute lacks an hour
         * @throws java.time.DateTimeException if a clock component is out of range
         */
        public Partial(ClinicalDate date, OptionalInt hour, OptionalInt minute, Optional<ZoneOffset> suppliedOffset) {
            this(date, hour, minute, suppliedOffset, Optional.empty());
        }

        /**
         * Validate the source precision, clock components and optional zone name.
         * @param date source calendar at its supplied precision
         * @param hour optional local hour from 0 through 23
         * @param minute optional minute from 0 through 59
         * @param suppliedOffset offset explicitly supplied with the reading
         * @param senderZone trusted named sender zone, if known
         * @throws NullPointerException if any argument is null
         * @throws IllegalArgumentException for an unnamed zone, an hour without a day or a minute without an hour
         * @throws java.time.DateTimeException if a clock component is out of range
         */
        public Partial {
            senderZone.ifPresent(ClinicZone::requireNamed);
            Objects.requireNonNull(date);
            Objects.requireNonNull(suppliedOffset);
            if (hour.isPresent()) {
                if (date.exactDate().isEmpty()) {
                    throw new IllegalArgumentException("A clock requires a complete source day");
                }
                ChronoField.HOUR_OF_DAY.checkValidValue(hour.getAsInt());
            }
            if (minute.isPresent()) {
                if (hour.isEmpty()) {
                    throw new IllegalArgumentException("A minute requires an hour");
                }
                ChronoField.MINUTE_OF_HOUR.checkValidValue(minute.getAsInt());
            }
        }

        @Override
        public Status status() {
            if (suppliedOffset.isEmpty() || senderZone.isEmpty()) return Status.PARTIAL;
            return allowsOffset(senderZone.get(), suppliedOffset.get()) ? Status.PARTIAL : Status.CONFLICT;
        }

        // Check the whole precision interval at the stated offset. A transition can
        // split even an hour (e.g. Lord Howe). These bounds never become observations.
        private boolean allowsOffset(ZoneId zone, ZoneOffset offset) {
            var days = date.possibleDays();
            var first = days.earliest().atTime(hour.orElse(0), minute.orElse(0));
            var end = switch (precision()) {
                case MINUTE -> first.plusMinutes(1);
                case HOUR -> first.plusHours(1);
                default -> days.latest().plusDays(1).atStartOfDay();
            };
            var rules = zone.getRules();
            if (rules.isValidOffset(first, offset)) return true;
            var limit = end.toInstant(offset);
            var transition = rules.nextTransition(first.toInstant(offset));
            while (transition != null && transition.getInstant().isBefore(limit)) {
                if (transition.getOffsetAfter().equals(offset)) return true;
                transition = rules.nextTransition(transition.getInstant());
            }
            return false;
        }

        @Override
        public Precision precision() {
            if (minute.isPresent()) return Precision.MINUTE;
            if (hour.isPresent()) return Precision.HOUR;
            return switch (date.precision()) {
                case YEAR -> Precision.YEAR;
                case MONTH -> Precision.MONTH;
                case DAY -> Precision.DAY;
            };
        }

        @Override
        public Optional<ClinicalDate> sourceDate() {
            return Optional.of(date);
        }

        @Override
        public String toString() {
            return "ClinicalMoment[" + precision() + "]";
        }
    }

    /** A source clock supplied to at least the second, including unresolved clocks. */
    final class Timed implements ClinicalMoment {
        private final LocalDateTime local;
        private final Precision precision;
        private final Optional<ZoneOffset> suppliedOffset;
        private final Optional<ZoneId> senderZone;
        private final Status status;
        private final Instant instant;

        Timed(LocalDateTime local, int digits, Optional<ZoneOffset> suppliedOffset, Optional<ZoneId> senderZone) {
            this.local = local;
            this.suppliedOffset = Objects.requireNonNull(suppliedOffset);
            this.senderZone = Objects.requireNonNull(senderZone);
            this.precision = switch (digits) {
                case 0 -> Precision.SECOND;
                case 1 -> Precision.FRACTION_1;
                case 2 -> Precision.FRACTION_2;
                case 3 -> Precision.FRACTION_3;
                case 4 -> Precision.FRACTION_4;
                default -> throw new IllegalArgumentException("Invalid EPSILON fraction precision");
            };
            if (local.getYear() < 1 || local.getYear() > 9999) {
                throw new IllegalArgumentException("Year outside clinical calendar");
            }
            int unit = 1_000_000_000;
            for (int i = 0; i < digits; i++) unit /= 10;
            if (local.getNano() % unit != 0) {
                throw new IllegalArgumentException("Fraction exceeds its declared precision");
            }

            var valid = senderZone.map(zone -> zone.getRules().getValidOffsets(local))
                    .orElseGet(() -> suppliedOffset.stream().toList());
            if (suppliedOffset.isPresent() && !valid.contains(suppliedOffset.get())) {
                status = Status.CONFLICT;
            } else if (valid.isEmpty()) {
                status = senderZone.isPresent() ? Status.GAP : Status.ZONE_UNKNOWN;
            } else if (valid.size() > 1 && suppliedOffset.isEmpty()) {
                status = Status.AMBIGUOUS;
            } else {
                ZoneOffset offset = suppliedOffset.orElseGet(valid::getFirst);
                Instant candidate = local.toInstant(offset);
                if (UtcDateTime.canStore(candidate)) {
                    status = Status.RESOLVED;
                    instant = candidate;
                    return;
                }
                status = Status.UNREPRESENTABLE;
            }
            instant = null;
        }

        /** {@return the original wall time, including when the instant remains unresolved} */
        public LocalDateTime local() {
            return local;
        }

        /** {@return the trusted sender zone, or empty if no zone was supplied} */
        public Optional<ZoneId> senderZone() {
            return senderZone;
        }

        @Override
        public Status status() {
            return status;
        }

        @Override
        public Precision precision() {
            return precision;
        }

        @Override
        public Optional<ZoneOffset> suppliedOffset() {
            return suppliedOffset;
        }

        @Override
        public Optional<ClinicalDate> sourceDate() {
            return Optional.of(ClinicalDate.of(local.toLocalDate()));
        }

        @Override
        public Optional<Instant> resolvedInstant() {
            return Optional.ofNullable(instant);
        }

        @Override
        public String toString() {
            return "ClinicalMoment[" + status + ", " + precision + "]";
        }
    }
}
