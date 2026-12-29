/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.utility.xml;

/**
 * Inclusive maxima for one document. Character limits count UTF-16 code units.
 *
 * @since 2026-12-28
 */
record XmlLimits(int depth, int children, int elements, int attributes, int attributeSize, int text, int characters) {
    static final XmlLimits DEFAULT = new XmlLimits(100, 10_000, 50_000, 500, 65_536, 67_108_864, 67_108_864);
}
