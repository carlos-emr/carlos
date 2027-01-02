/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
/**
 * CARLOS EMR — CodeQL customizations.
 *
 * Describes the containment-validating helpers in
 * `io.github.carlos_emr.carlos.utility.PathValidationUtils` as sanitizers for
 * `java/path-injection` (`TaintedPath.ql`): they return a safe,
 * canonical-containment-checked path / path component.
 *
 * The standard queries do NOT read this file. What counts for code scanning is the
 * model file `path-validation-sanitizers.yml` in
 * `.github/codeql/extensions/carlos-java-models/models`. See README.md.
 *
 * SCOPE — only methods that genuinely enforce containment or strip path
 * metacharacters are listed. `resolveTrustedPath`, `resolveConfiguredDirectory`,
 * and `resolveConfiguredFile` are deliberately EXCLUDED: their own Javadoc states
 * they only canonicalise a trusted value and are "not a security boundary", so
 * treating them as sanitizers could hide real issues.
 */

import java
import semmle.code.java.security.PathSanitizer

/** Holds for the containment / component-validating `PathValidationUtils` methods. */
private predicate isContainmentValidator(Method m) {
  m.getDeclaringType()
      .hasQualifiedName("io.github.carlos_emr.carlos.utility", "PathValidationUtils") and
  m.hasName([
      "validatePath", // (String, File) -> File : basename-strip + containment
      "validateExistingPath", // (File, File) -> File : containment
      "validateChildPath", // (File, File) -> File : containment
      "validateGeneratedChildPath", // (String, File) -> File : single component + containment
      "validatePathComponent", // (String, String) -> String : rejects / \ . ..
      "validateGeneratedFileName", // (String) -> String : normalised, no separators
      "validateZipEntryPath", // (ZipEntry, File) -> File : ZIP-slip containment
      "validateZipEntryName", // (File, File) -> String : validated relative entry name
      "validateUpload" // (File[, String, File]) -> File : within allowed upload dir
    ])
}

/**
 * The result of a `PathValidationUtils` containment-validating call is a sanitised
 * path for the `java/path-injection` query, so taint flow through that result is
 * blocked.
 *
 * NOTE: CodeQL CLI &lt; 2.16 names the call class `MethodAccess` rather than
 * `MethodCall`. If your CodeQL toolchain predates that rename, change `MethodCall`
 * below to `MethodAccess`.
 */
class PathValidationUtilsSanitizer extends PathInjectionSanitizer {
  PathValidationUtilsSanitizer() {
    exists(MethodCall mc |
      isContainmentValidator(mc.getMethod()) and
      this.asExpr() = mc
    )
  }
}
