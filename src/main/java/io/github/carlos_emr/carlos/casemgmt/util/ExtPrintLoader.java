/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.casemgmt.util;

import java.util.Map;
import org.springframework.stereotype.Component;

/** The sections of the printed chart that are configured as beans, by the names of the beans. */
@Component
public class ExtPrintLoader {

    private final Map<String, ExtPrint> sections;

    public ExtPrintLoader(Map<String, ExtPrint> sections) {
        this.sections = Map.copyOf(sections);
    }

    /** Whether a bean of this name prints a section. */
    public boolean knows(String bean) {
        return sections.containsKey(bean);
    }

    /** All registered print-section beans, keyed by bean name. */
    public Map<String, ExtPrint> sections() {
        return sections;
    }
}
