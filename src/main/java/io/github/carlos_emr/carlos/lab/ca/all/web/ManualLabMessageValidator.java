/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.lab.ca.all.web;

import ca.uhn.hl7v2.HL7Exception;
import io.github.carlos_emr.carlos.commn.model.Lab;
import io.github.carlos_emr.carlos.commn.model.LabTest;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.CMLHandler;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.GDMLHandler;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.MDSHandler;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.MessageHandler;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.apache.commons.lang3.StringUtils;

/**
 * Checks a manually entered lab before it is stored: the parser that will show the report must return
 * every entered result with its abnormal flag. A message it cannot read would otherwise be stored and
 * open as a normal-looking report without results.
 */
final class ManualLabMessageValidator {

    private record Result(String value, String flag) {
    }

    private ManualLabMessageValidator() {
    }

    /**
     * @param lab the lab as entered
     * @param hl7 the message generated from it
     * @return whether the parser of this lab type returns the value and flag of every entered test
     */
    static boolean isReadBack(Lab lab, String hl7) {
        List<Result> results = new ArrayList<>();
        try {
            MessageHandler parser = parserFor(lab.getLabName());
            parser.init(hl7);
            for (int order = 0; order < parser.getOBRCount(); order++) {
                for (int result = 0; result < parser.getOBXCount(order); result++) {
                    results.add(new Result(comparable(parser.getOBXResult(order, result)),
                            comparable(parser.getOBXAbnormalFlag(order, result))));
                }
            }
        } catch (HL7Exception | RuntimeException unreadable) {
            // The exception text can quote the message, so only its type and origin are logged.
            MiscUtils.getLogger().error("A manually entered lab could not be parsed: {}", LogSafe.exceptionTrace(unreadable));
            return false;
        }
        // A Dynacare report also returns the earlier deliveries of its accession, so look for the entered
        // results among all of them instead of comparing by position or count.
        return lab.getTests().stream().allMatch(test -> removeMatch(results, test));
    }

    private static boolean removeMatch(List<Result> results, LabTest test) {
        String value = comparable(test.getCodeValue());
        String flag = comparable(test.getFlag());
        for (Result result : results) {
            // A message may state a default flag when none was entered.
            if (result.value().equals(value) && (flag.isEmpty() || result.flag().equals(flag))) {
                return results.remove(result);
            }
        }
        return false;
    }

    /** Leaves out what the parsers do not keep: surrounding and repeated white space, and a final full stop. */
    private static String comparable(String text) {
        return StringUtils.stripEnd(StringUtils.normalizeSpace(StringUtils.trimToEmpty(text)), ". ");
    }

    /** The same choice of lab type as the generator, where CML stands in for an unknown one. */
    private static MessageHandler parserFor(String labName) {
        return switch (StringUtils.trimToEmpty(labName).toUpperCase(Locale.ROOT)) {
            case "MDS" -> new MDSHandler();
            case "GDML" -> new GDMLHandler();
            default -> new CMLHandler();
        };
    }
}
