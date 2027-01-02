<!-- SPDX-License-Identifier: CC-BY-4.0 -->
<!-- Copyright (c) 2026 CARLOS Contributors -->

# CodeQL library pack for `PathValidationUtils`

**The standard queries do not read this pack** (checked with CodeQL 2.27.7). It has no effect on code scanning.

What tells code scanning that `io.github.carlos_emr.carlos.utility.PathValidationUtils` returns contained paths is a model
file: [`.github/codeql/extensions/carlos-java-models/models/path-validation-sanitizers.yml`](../../.github/codeql/extensions/carlos-java-models/models/path-validation-sanitizers.yml).
Default setup reads the model files of that directory without anything being published. Add new methods there.

## What the model file does

`PathValidationUtils` is in the analysed source, so CodeQL would follow a file name through the bodies of its methods and
report `java/path-injection` where the returned path is used (for example alert **#26023** in the upload of a document). The
model file has `summaryModel` rows for methods that check containment. A row that names the method itself and has the
provenance `manual` takes the place of the body (`viableCallable` in `DataFlowDispatch.qll` of `codeql/java-all`). It says
what flows to the result, for most of them the allowed directory and not the name from the user.

The class in this directory lists five methods that the model file has no row for: `validateChildPath`,
`validateGeneratedChildPath`, `validateGeneratedFileName`, `validateZipEntryPath` and `validateZipEntryName`.

`resolveTrustedPath`, `resolveConfiguredDirectory` and `resolveConfiguredFile` belong in neither. Their Javadoc says that they
only canonicalise a trusted value and are *"not a security boundary"*, so naming them could hide real findings.

A model file can name sources, sinks, summaries and barriers. It cannot express a rule such as "every accessor of a form
record".

## Files in this directory

| File | Role |
|------|------|
| `Customizations.qll` | `PathValidationUtilsSanitizer extends PathInjectionSanitizer`: the same knowledge as a class in QL. |
| `qlpack.yml` | Declares the library pack `carlos-emr/carlos-codeql-customizations` (depends on `codeql/java-all`). |

## Why the pack has no effect

The standard queries import `Customizations` from the pack `codeql/java-all` itself. The library path of a query is its own
pack with the dependencies of that pack, and this one is not among them. Publishing it, or naming it under `packs` in
`.github/codeql/codeql-config.yml`, does not put it there. Two checks that need no scan:

- `codeql resolve library-path --query=<java-queries>/Security/CWE/CWE-022/TaintedPath.ql --additional-packs=codeql/customizations`
  does not list this directory.
- With a syntax error in `Customizations.qll`, a query still compiles.

A class in QL counts only in a query that imports it. That would take a query pack of CARLOS with its own copy of the query.
Repeat the two checks before you rely on this pack with a newer CodeQL.
