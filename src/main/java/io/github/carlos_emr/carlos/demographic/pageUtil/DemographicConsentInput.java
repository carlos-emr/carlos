/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.demographic.pageUtil;

import io.github.carlos_emr.carlos.commn.model.ConsentType;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * One explicit choice from the patient consent module. Omission leaves the record alone.
 *
 * @param typeId active consent type identifier
 * @param choice operation selected by the user
 * @since 2026-12-12
 */
record DemographicConsentInput(Integer typeId, Choice choice) {
    enum Choice { OPT_IN, OPT_OUT, CLEAR }

    /** Carries no submitted values. Both controllers translate this into a validation response. */
    static final class InvalidChoiceException extends RuntimeException {
        private static final long serialVersionUID = 1L;
    }

    /** Validate every active type before applying any choice. Only Edit offers Clear. */
    static List<DemographicConsentInput> parse(List<ConsentType> active,
                                               Function<String, String[]> values, boolean allowClear) {
        List<DemographicConsentInput> choices = new ArrayList<>();
        for (ConsentType type : active) {
            String selection = flag(values.apply(type.getType()));
            String clear = allowClear ? flag(values.apply("deleteConsent_" + type.getType())) : null;
            // Selecting a radio after Clear leaves the hidden flag set. The selection wins.
            if (selection != null) {
                choices.add(new DemographicConsentInput(type.getId(),
                        "1".equals(selection) ? Choice.OPT_OUT : Choice.OPT_IN));
            } else if ("1".equals(clear)) {
                choices.add(new DemographicConsentInput(type.getId(), Choice.CLEAR));
            }
        }
        return List.copyOf(choices);
    }

    private static String flag(String[] values) {
        if (values == null) {
            return null;
        }
        if (values.length != 1 || (!"0".equals(values[0]) && !"1".equals(values[0]))) {
            throw new InvalidChoiceException();
        }
        return values[0];
    }
}
