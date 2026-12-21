/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
/**
 * The CARLOS XML tree: an ordered, mutable tree of elements, attributes, text, CDATA, comments
 * and processing instructions, with a hardened parser and one deterministic writer.
 *
 * <h2>What it is for</h2>
 * <p>Code that reads XML into a tree, changes it and writes it back, or builds XML from scratch:
 * report definitions, clinical import and export files, SOAP envelopes, configuration files. It
 * keeps document order, keeps CDATA sections apart from text, and keeps comments and processing
 * instructions where they were. Code that only needs to stream through XML should use the JDK's
 * StAX or SAX directly.
 *
 * <h2>Parsing</h2>
 * <p>{@link io.github.carlos_emr.carlos.utility.xml.tree.XmlTreeParser} (also returned by
 * {@code XmlUtils.createSecureXmlTreeParser()}) wraps the JDK's own SAX parser. It refuses every
 * {@code DOCTYPE}, never loads an external entity or DTD, leaves XInclude unexpanded and keeps the
 * JDK's secure-processing limits (attribute count, depth, entity references).
 *
 * <h2>Output contract</h2>
 * <p>{@code toXml(XmlFormat)} on an element or a document is the only way to turn a tree into text.
 * Its output is byte-for-byte what JDOM 2.0.6.1's {@code XMLOutputter} wrote for the same tree with
 * the matching format, so files, digests and signatures CARLOS produced before keep the same bytes:
 * the XML declaration and line breaks are {@code "\r\n"}, pretty output indents by two spaces,
 * empty elements are written as {@code <name />}, and characters outside the Basic Multilingual
 * Plane are written as character references unless
 * {@link io.github.carlos_emr.carlos.utility.xml.tree.XmlFormat#withLiteralSupplementaryCharacters()}
 * is used. Changing the output changes stored and transmitted documents: treat it as a format
 * change, not a refactoring.
 *
 * <h2>Validation</h2>
 * <p>Names are checked against the XML 1.0 (Fourth Edition) character classes in
 * {@link io.github.carlos_emr.carlos.utility.xml.tree.XmlCharacters}; text, attribute values,
 * comments, CDATA and processing instructions are checked for characters XML 1.0 cannot hold. A
 * refused value throws {@link java.lang.IllegalArgumentException}, a {@code null} where a value is
 * required throws {@link java.lang.NullPointerException}, and the tree is left as it was unless
 * the method says otherwise.
 *
 * <h2>Threading</h2>
 * <p>Nothing in a tree is thread-safe, and neither is a parser. Create them where they are used;
 * never keep an element, a document or a parser in a static field or a shared singleton.
 * {@link io.github.carlos_emr.carlos.utility.xml.tree.XmlNamespace}, the leaf records,
 * {@link io.github.carlos_emr.carlos.utility.xml.tree.XmlAttribute} and
 * {@link io.github.carlos_emr.carlos.utility.xml.tree.XmlFormat} are immutable and may be shared.
 *
 * <h2>Scope</h2>
 * <p>This package holds what CARLOS's callers use and nothing more. Do not add a feature no caller
 * needs (XPath, validation, DOCTYPE support, a second output style): each one is more surface for
 * hostile input to reach, and more output to keep byte-for-byte stable.
 *
 * @since 2026-12-21
 */
package io.github.carlos_emr.carlos.utility.xml.tree;
