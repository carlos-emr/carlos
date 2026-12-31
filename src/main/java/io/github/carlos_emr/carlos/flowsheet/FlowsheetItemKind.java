/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.flowsheet;

import java.util.function.Function;

import io.github.carlos_emr.carlos.flowsheets.FlowsheetDocument.Flowsheet.Header.Item;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlElement;

/** What an item of a flowsheet shows. A measurement and a prevention can have the same name, as PSA has. */
public enum FlowsheetItemKind {

    MEASUREMENT("measurement_type", Item::getMeasurementType),
    PREVENTION("prevention_type", Item::getPreventionType);

    private final String attribute;
    private final Function<Item, String> type;

    FlowsheetItemKind(String attribute, Function<Item, String> type) {
        this.attribute = attribute;
        this.type = type;
    }

    static FlowsheetItemKind of(Item item) {
        return item.isSetMeasurementType() ? MEASUREMENT : PREVENTION;
    }

    /** @param name the code of a measurement or the name of a prevention */
    boolean isShownBy(Item item, String name) {
        return name != null && name.equals(type.apply(item));
    }

    boolean isShownBy(XmlElement item, String name) {
        return name != null && name.equals(item.getAttributeValue(attribute));
    }
}
