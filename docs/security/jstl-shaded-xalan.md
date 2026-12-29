# Removing JSTL's embedded Xalan (CVE-2022-34169)

On `release/2026.08`, [#7607](https://github.com/carlos-emr/carlos/issues/7607)
replaces the full GlassFish JSTL implementation and Jakarta Tags API with the
[CARLOS JSTL subset](../../third-party/jstl/README.md). The allowlist omits
the XSLTC compiler, BCEL, XML and SQL tags, and the legacy EL parser. TomEE's
binary archive supplies three XML descriptors only. The separate removal of
`xalan:serializer` in [#7635](https://github.com/carlos-emr/carlos/issues/7635)
leaves the JDK responsible for XML serialization.

## Earlier deployments

`org.glassfish.web:jakarta.servlet.jsp.jstl:3.0.1` embeds Xalan Java 2.7.2.
Its [POM](https://repo.maven.apache.org/maven2/org/glassfish/web/jakarta.servlet.jsp.jstl/3.0.1/jakarta.servlet.jsp.jstl-3.0.1.pom)
relocates classes under `org.eclipse.tags.shaded.org.apache`. Changing a
Maven version or removing a standalone serializer cannot remove those bytes.
[CVE-2022-34169](https://github.com/advisories/GHSA-9339-86wc-4qgf) affects
compilation of malicious stylesheets by that XSLTC version. The original
assessment at `b4c0dfc94e67` found low observed exposure in CARLOS. No
checked-in JSP used the XML tags and no relocated transformer was registered
as a JAXP service. Older installations and deployment-specific extensions
still require review. Keep scanner findings open on any affected artifact.

## Verify the deployed artifact

```sh
mvn clean package -Pjspc
python3 scripts/check-war-container-apis.py target/carlos-*.war
python3 scripts/check-war-container-apis.py /usr/share/carlos-emr/webapp/carlos
```

Run the checker from the matching checkout. It inspects nested JARs too,
rejects standalone and relocated serializer, Xalan and BCEL classes and
checks the packaged JSTL library against the pinned copy. Check Tomcat's
shared classpath separately. Confirm that a page of CARLOS opens and run the
[deployed EL/JSTL checks](../../scripts/el-jstl-pages-playwright-checks.js).
See the [deployment notes](../../third-party/jstl/README.md#deployment-and-rollback)
before upgrading a site with custom JSPs or rolling back a release.
