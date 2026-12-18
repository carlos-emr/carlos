/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 */


package io.github.carlos_emr.carlos.encounter.oscarMeasurements.util;

import java.util.List;
import java.util.Set;
import java.util.StringJoiner;

/**
 * A method call on the rule fact followed by an optional numeric or boolean comparison.
 */
public final class DSCondition {
    private static final Set<String> OPERATORS = Set.of(">=", ">", "<=", "<", "==", "!=");

    private final String methodCall;
    private final String comparison;
    private final String value;

    public DSCondition(String type, String param, String comparison, String value) {
        this(param == null || param.isBlank() ? List.of() : List.of(param), type, comparison, value);
    }

    public static DSCondition withArguments(String type, List<?> arguments, String comparison, String value) {
        return new DSCondition(arguments, type, comparison, value);
    }

    private DSCondition(List<?> arguments, String type, String comparison, String value) {
        StringJoiner call = new StringJoiner(",", DrlLiteral.identifier(type) + "(", ")");
        for (Object argument : arguments) {
            if (argument instanceof String text) {
                call.add(DrlLiteral.string(text));
            } else if (argument instanceof Integer number) {
                call.add(number.toString());
            } else {
                throw new InvalidRuleDefinitionException("Invalid rule method argument");
            }
        }
        methodCall = call.toString();

        if ("".equals(comparison) && "".equals(value)) {
            this.comparison = "";
            this.value = "";
        } else if (comparison != null && OPERATORS.contains(comparison) && value != null) {
            this.comparison = comparison;
            this.value = "true".equals(value) || "false".equals(value) ? value : DrlLiteral.number(value);
        } else {
            throw new InvalidRuleDefinitionException("Invalid rule comparison");
        }
    }

    public String getType() {
        return methodCall;
    }

    public String getComparision() {
        return comparison;
    }

    public String getValue() {
        return value;
    }
}
