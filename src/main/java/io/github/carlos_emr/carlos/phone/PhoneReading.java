/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone;

/**
 * What the reader made of a value.
 *
 * @param outcome empty, a number or refused
 * @param number the number in the stored form; {@link PhoneNumber#empty()} unless the outcome is a number
 * @param markedPreferred a patient's number carried one {@code *} at its start or end and read as a number
 * @param fix the typo fix used, or null
 * @param leftoverDropped a label with no digits, or a lone {@code ,} {@code ;} {@code :}, was dropped from the end
 * @param areaCodeAdded the operator's area code completed seven digits (take-out only)
 * @param plainAmbiguous {@code +} and ten digits that also read as a North American number, accepted because
 *     written as plain E.164 (listed under "Worth a look" by the conversion)
 * @param rangeRecognised the library knows the number's range; reported only, never a reason to refuse
 * @param zerosOrX the value was the placeholder made only of zeros or {@code x}
 * @param movedText the text take-out moved out of the field, or null
 * @param refusal why the value was refused, or null
 * @param digitCount the ASCII digits of the number part, without an extension or a leading {@code 1} group
 */
public record PhoneReading(Outcome outcome, PhoneNumber number, boolean markedPreferred,
                           PhoneFix fix, boolean leftoverDropped, boolean areaCodeAdded,
                           boolean plainAmbiguous, boolean rangeRecognised, boolean zerosOrX,
                           String movedText, PhoneRefusal refusal, int digitCount) {

    /** The three answers: everything CARLOS reads ends empty or as one stored number, or is refused. */
    public enum Outcome { EMPTY, NUMBER, REFUSED }
}
