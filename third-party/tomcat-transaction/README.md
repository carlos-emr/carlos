<!-- SPDX-FileCopyrightText: 2026 CARLOS Contributors -->
<!-- SPDX-License-Identifier: AGPL-3.0-or-later -->

# Apache Tomcat transaction sources

CARLOS maintains these 15 unmodified files from
[Apache Tomcat 11.0.29](https://github.com/apache/tomcat/tree/11.0.29/java/jakarta/transaction)
under the [Apache License 2.0](LICENSE). See [NOTICE](NOTICE) for the applicable ASF attribution.
[component.json](component.json) records the source release URL and archive SHA-512.
[SHA256SUMS](SHA256SUMS) pins the individual files.

Tomcat uses these types for compilation and does not supply them to web applications.
Maven compiles the local sources into `WEB-INF/classes/jakarta/transaction`. The WAR, Debian
web application and CDS tools must use this single copy. The JDK supplies `javax.transaction.xa`.
Hibernate uses `Synchronization` even with Spring's local `JpaTransactionManager`. CARLOS
does not implement distributed transactions or claim Jakarta Transactions conformance.

Use Spring's `@Transactional`. The subset omits Jakarta's `Transactional`, its `TxType`,
`TransactionScoped` and `TransactionalException`. Spring conditionally detects the Jakarta
annotation. Review CDI, generated code and any extensions for those types before deployment.
`SystemException` has a different serialization ID from Jakarta Transactions 2.0.1.
CARLOS has no direct production use of that exception. Check any deployment-specific
serialized sessions, persisted errors or integrations for exchanged instances.

## Refresh and verify

1. On a Tomcat, Hibernate or Spring update, review all changed references and rerun
   `TransactionApiPackagingUnitTest`. Recheck the public API, constants, callbacks,
   optional annotation handling and class loader before accepting a new source version.
2. Download the source archive and its published digest from the ASF. For this import run
   the following in a separate working directory.

   ```sh
   archive=apache-tomcat-11.0.29-src.tar.gz
   url=https://archive.apache.org/dist/tomcat/tomcat-11/v11.0.29/src
   curl -fsSLO "$url/$archive"
   curl -fsSLO "$url/$archive.sha512"
   sha512sum -c "$archive.sha512"
   tar -xzf "$archive" apache-tomcat-11.0.29-src/java/jakarta/transaction \
       apache-tomcat-11.0.29-src/LICENSE apache-tomcat-11.0.29-src/NOTICE
   ```

3. Compare the archive digest with the distribution hash in `component.json`. Review the
   source and licence diff. Copy only the listed Java files byte for byte from `java/`
   to `src/main/java/` here. Preserve upstream headers and prominently mark any future
   modifications. Update the manifest from the verified upstream files, the Apache
   licence and relevant NOTICE lines, REUSE, project and Debian notices, CycloneDX
   component and its release workflow test together. Builds never fetch these sources.
4. Run `(cd src/main/java && sha256sum -c ../../../SHA256SUMS)` here. From the repository
   root run the [trusted checksum procedure](../../docs/maven-trusted-checksums.md),
   `mvn clean package war:exploded`, then `python3 scripts/check-war-container-apis.py`
   with the WAR, exploded directory and installed webapp as arguments. The release
   runs `python3 scripts/ci/transaction_sbom.py INPUT.json OUTPUT.json` on the Maven
   CycloneDX 1.6 output before hashing it. Use the resulting SBOM for inventory.
5. Run the [MariaDB lanes](../../docs/test/hibernate-mariadb-regressions.md), including
   `TeleplanRemittanceLocksDaoIntegrationTest`, plus installed CDS import/export and
   Tomcat restart checks. If linkage or transaction behaviour changes, stop deployment
   and revert sources, dependencies, pins, packaging and SBOM changes together.
   Never add a second transaction API to the server or application class path.
