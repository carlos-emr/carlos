# JDOM2 removal

JDOM2 (`org.jdom:jdom2:2.0.6.1`) was removed from CARLOS in 2026.08 by the pull
request for [#5482](https://github.com/carlos-emr/carlos/issues/5482). This page
replaces the maintenance decision of 2026-10-31 that kept it.

- **Why it went.** The last release is from December 2021, the library was used
  in about 30 production files, and one of them, `db.ResultSetBuilder`, carried
  the JDOM licence text ([#7426](https://github.com/carlos-emr/carlos/issues/7426)).
  No advisory was open against 2.0.6.1; this was maintenance, not an emergency.
- **Why an ordered tree and not the JDK DOM.** The JDK DOM returns attributes
  sorted by name, so stored XML would change on its next save, and
  `MeasurementTemplateFlowSheetConfig` would stop finding the namespace text it
  strips from a user-created flowsheet. CARLOS now owns a small ordered tree on
  top of the JDK's SAX parser, with one writer that reproduces JDOM's bytes.
- **What it replaced it with.** `io.github.carlos_emr.carlos.utility.xml.tree`,
  parsed through `XmlUtils.createSecureXmlTreeParser()`. See [the XML tree](xml-tree.md)
  for the parser's protections, the output contract, the threading rule and how
  equivalence was proven.
- **Staying removed.** `org.jdom:jdom2` is banned by the `ban-obsolete-jdom`
  enforcer execution, and `JdomRemovalPolicyUnitTest` fails on any reference.
