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
    enum Status {
        MISSING, EMPTY, EXPLICIT_NULL, INVALID, PARTIAL,
        ZONE_UNKNOWN, GAP, AMBIGUOUS, CONFLICT, UNREPRESENTABLE, RESOLVED
    }

    enum Precision {
        UNKNOWN, YEAR, MONTH, DAY, HOUR, MINUTE, SECOND, FRACTION_1, FRACTION_2, FRACTION_3, FRACTION_4
    }

    Status status();
    Precision precision();

    /** The explicit offset, even for a partial or conflicting observation. */
    default Optional<ZoneOffset> suppliedOffset() {
        return Optional.empty();
    }

    default Optional<ClinicalDate> sourceDate() {
        return Optional.empty();
    }

    default Optional<Instant> resolvedInstant() {
        return Optional.empty();
    }

    default Optional<ZonedDateTime> inZone(ZoneId zone) {
        Objects.requireNonNull(zone);
        return resolvedInstant().map(value -> value.atZone(zone));
    }

    default Optional<LocalDate> calendarDateIn(ZoneId zone) {
        return inZone(zone).map(ZonedDateTime::toLocalDate);
    }

    enum Unavailable implements ClinicalMoment {
        MISSING, EMPTY, EXPLICIT_NULL, INVALID;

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

    /** Neither an absent minute nor an absent hour becomes a zero. */
    record Partial(ClinicalDate date, OptionalInt hour, OptionalInt minute,
                   Optional<ZoneOffset> suppliedOffset, Optional<ZoneId> senderZone) implements ClinicalMoment {
        public Partial(ClinicalDate date, OptionalInt hour, OptionalInt minute, Optional<ZoneOffset> suppliedOffset) {
            this(date, hour, minute, suppliedOffset, Optional.empty());
        }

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

        public LocalDateTime local() {
            return local;
        }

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
