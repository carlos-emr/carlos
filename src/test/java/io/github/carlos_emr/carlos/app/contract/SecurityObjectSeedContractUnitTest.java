/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */

package io.github.carlos_emr.carlos.app.contract;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pins the invariant that every security object CARLOS gates on is actually
 * reachable in a freshly migrated database.
 *
 * <p><b>Why this exists.</b> {@code _admin.edocdelete} was created only by the
 * frozen legacy script {@code database/mysql/updates/update-2008-10-20.sql}, which
 * inserts the name into {@code secObjectName} and grants it to no role at all, and
 * it appeared nowhere in the Flyway migration set. Because
 * {@code hasPrivilege} resolves through {@code SecObjPrivilegeDao} and never reads
 * {@code secObjectName}, the missing <em>grant</em> is what shut the gate — so it
 * returned false on fresh installs and on legacy databases without a customized
 * grant, including those that only ran the 2008 patch. In {@code DocumentUndelete2Action} that
 * silently demoted administrators to the creator-only undelete branch, and it
 * would have made outbound email archives permanently unretirable.</p>
 *
 * <p><b>Why the existing tests could not catch it.</b> Unit tests stub
 * {@code SecurityInfoManager.hasPrivilege} directly, so they assert what the code
 * does <em>given</em> a privilege and are blind to whether that privilege can ever
 * be held; {@code DocumentUndelete2ActionTest} has a
 * {@code shouldAllowAdmin_toUndeleteAny} case that passed throughout. Integration
 * tests are no better: H2 builds its schema from the entities via
 * {@code hbm2ddl.auto=create}, so the seed tables come up empty. Only the
 * migration SQL knows the truth, so this test reads the migration SQL.</p>
 *
 * <p><b>Two distinct failure modes,</b> both of which leave a gate permanently
 * shut: the object name is never inserted into {@code secObjectName}, or it is
 * inserted but no {@code secObjPrivilege} row ever grants it to a role. Checking
 * grants alone covers both, since an ungranted name is unreachable either way. It
 * does not cover a third mode — granted, but at too low a privilege — which is
 * described under the known limits below.</p>
 *
 * <p><b>When this test fails on code you just wrote:</b> seed the object name into
 * {@code secObjectName} and grant it to the appropriate role in the migration that
 * introduces your feature. Do NOT add it to the allowlist below — that list is for
 * pre-existing debt only.</p>
 *
 * <p><b>Known limits — this is a net, not a proof.</b> The scan only sees object
 * names written as string literals near a {@code hasPrivilege(} call. It does not
 * resolve constants (for example {@code FORM_SECURITY_OBJECT}), literals more than
 * 400 characters into a call, comma-separated object lists such as
 * {@code "_admin,_admin.consult"}, names built at run time from a literal stem such as
 * {@code "_queue." + queueId} (the stem is skipped), or gates expressed in JSP
 * {@code <security:oscarSec>} tags. A green run therefore means "no literal-named gate is unreachable", not
 * "every gate is reachable". Widening the scan is welcome; until then, do not read
 * a pass as clearance for a gate you added indirectly.</p>
 *
 * <p><b>The scan compares object names, never privilege levels.</b> It records that
 * some {@code secObjPrivilege} row mentions the object, not what that row grants or
 * to whom. A grant of {@code 'r'} against a gate asking for {@code 'w'}, or a grant
 * scoped to a single {@code provider_no}, still reads as "granted" here while
 * {@code hasPrivilege} keeps returning false. So this contract would not catch a
 * change that lowers an existing grant's privilege — only one that removes the grant
 * outright. ({@code _admin.edocdelete} is granted {@code 'x'}, which
 * {@code SecurityInfoManagerImpl} accepts wherever {@code 'w'} is asked for.)</p>
 *
 * @since 2026-08-17
 */
@DisplayName("Security object seed contract")
@Tag("unit")
@Tag("security")
class SecurityObjectSeedContractUnitTest {

    /** Bounded so a run outside the repository fails fast instead of walking to /. */
    private static final int MAX_PARENT_SEARCH_DEPTH = 4;

    private static final Path MIGRATIONS = resolveProjectDirectory(Path.of("database/mysql/migration"));
    private static final Path MAIN_JAVA = resolveProjectDirectory(Path.of("src/main/java"));

    /** Sec object literal appearing shortly after a hasPrivilege( call. */
    private static final Pattern PRIVILEGE_CALL =
            Pattern.compile("hasPrivilege\\s*\\([^;{}]{0,400}?\"(_[A-Za-z0-9._]+)\"", Pattern.DOTALL);

    /** Any single-quoted sec-object-shaped literal inside a seed statement. */
    private static final Pattern SEED_OBJECT = Pattern.compile("'(_[A-Za-z0-9._]+)'");

    /**
     * Pre-existing gaps, captured when this contract was introduced. Every entry is
     * a security object that production code gates on but that a fresh database can
     * never grant, so the guarded feature is unreachable out of the box.
     *
     * <p>These are NOT approved: this list is debt the contract refuses to let grow.
     * Do not extend it to silence a new failure — fix the migration instead.
     * Shrinking it is always welcome; each removal is one feature that starts
     * working on a fresh install.</p>
     */
    private static final Set<String> KNOWN_UNREACHABLE = Set.of(
            // Absent from secObjectName entirely.
            "_admin.lab",
            "_admin.torontoRfq",
            "_appointment.UpdatedAfterDate",
            "_newCasemgmt.eforms",
            "_pmm_management",
            // Present in secObjectName but granted to no role.
            // _admin.consult: the consultation-configuration actions have long gated on it only
            // inside "_admin,_admin.consult" lists, which this scan cannot read. Release/2026.08's
            // institution list (EctConShowAllInstitutions2Action) names it on its own beside
            // _admin, so _admin still reaches every such page. Surfaced, not introduced, by the
            // 2026.08.0-beta11 forward-merge.
            "_admin.backup",
            "_admin.consult",
            "_admin.encounter",
            "_admin.messenger",
            "_admin.resource",
            "_admin.userAdmin",
            "_dashboardChgUser",
            "_dashboardDisplay",
            "_dashboardDrilldown",
            "_dashboardManager",
            "_team_access_privacy",
            "_team_billing_only",
            // Never seeded. Gated only through a <security:oscarSec> JSP tag (invisible to this
            // scan) until release/2026.08 #3985 moved the merge search's check into Java; reached
            // only in CAISI mode with outside-domain search disabled. Surfaced, not introduced, by
            // the 2026.08.0-alpha19 forward-merge.
            "_search.outofdomain");

    @ParameterizedTest(name = "{0} province schema")
    @ValueSource(strings = {"on", "bc"})
    @DisplayName("should grant every security object the code gates on")
    void shouldGrantEverySecurityObject_forProvinceSchema(String province) {
        Set<String> referenced = securityObjectsReferencedInCode();
        // Sanity-check the scanner itself: a silently broken regex would make this
        // test vacuously green, the one outcome worse than a red build.
        assertThat(referenced)
                .as("hasPrivilege scanner found too few security objects - the scan is broken, not the code")
                .hasSizeGreaterThan(50);

        Set<String> granted = grantedObjects(province);
        assertThat(granted)
                .as("no secObjPrivilege grants parsed from the %s migration set", province)
                .isNotEmpty();
        // Name the two objects this contract was written for. A size floor alone would still
        // pass if the parser stopped matching exactly these -- which is the regression that
        // would let the _admin.edocdelete gap recur unnoticed.
        assertThat(granted)
                .as("grant scanner no longer sees the objects this contract exists to protect")
                .contains("_admin.edocdelete", "_edoc");

        Set<String> unreachable = new TreeSet<>(referenced);
        unreachable.removeAll(granted);
        unreachable.removeAll(KNOWN_UNREACHABLE);

        assertThat(unreachable)
                .as("Security objects gated on in code but never granted to any role in the %s "
                        + "migration set. hasPrivilege() returns false for every user, so the "
                        + "guarded feature is unreachable on a fresh install. Seed the object into "
                        + "secObjectName and grant it in the migration that introduces the feature.",
                        province)
                .isEmpty();
    }

    @ParameterizedTest(name = "{0} province schema")
    @ValueSource(strings = {"on", "bc"})
    @DisplayName("should keep the known-unreachable allowlist honest")
    void shouldKeepAllowlistHonest_forProvinceSchema(String province) {
        Set<String> granted = grantedObjects(province);
        Set<String> stale = new TreeSet<>(KNOWN_UNREACHABLE);
        stale.retainAll(granted);

        assertThat(stale)
                .as("Listed as known-unreachable, but the %s migration set now grants them. "
                        + "Delete them from KNOWN_UNREACHABLE so the list keeps shrinking.", province)
                .isEmpty();
    }

    /**
     * Removes {@code --} line comments so only executable SQL is scanned for object names.
     * Deliberately naive: CARLOS migrations do not put {@code --} inside string literals, and
     * over-stripping would only ever cause a false red, which is the safe direction here.
     */
    private String stripLineComments(String sql) {
        StringBuilder stripped = new StringBuilder(sql.length());
        for (String line : sql.split("\n", -1)) {
            int comment = line.indexOf("--");
            stripped.append(comment >= 0 ? line.substring(0, comment) : line).append('\n');
        }
        return stripped.toString();
    }

    /** Objects granted to at least one role by the common + province migration set. */
    private Set<String> grantedObjects(String province) {
        Set<String> granted = new LinkedHashSet<>();
        for (Path file : migrationFiles(province)) {
            // Strip line comments before anything else: object names are routinely discussed in
            // the prose above a grant, and that prose sits inside the same statement chunk. Left
            // in, a migration that merely *mentions* an object would register it as granted --
            // a false green in the one test whose entire value is soundness.
            //
            // Then split on statement terminators so a secObjPrivilege insert cannot absorb
            // object names belonging to a neighbouring statement.
            for (String statement : stripLineComments(read(file)).split(";")) {
                if (!statement.contains("secObjPrivilege") || !statement.contains("INSERT")) {
                    continue;
                }
                Matcher matcher = SEED_OBJECT.matcher(statement);
                while (matcher.find()) {
                    granted.add(matcher.group(1));
                }
            }
        }
        return granted;
    }

    private List<Path> migrationFiles(String province) {
        try (Stream<Path> common = Files.walk(MIGRATIONS.resolve("common"));
             Stream<Path> provincial = Files.walk(MIGRATIONS.resolve(province))) {
            return Stream.concat(common, provincial)
                    .filter(path -> path.getFileName().toString().endsWith(".sql"))
                    .sorted()
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException("cannot read the migration set", e);
        }
    }

    private Set<String> securityObjectsReferencedInCode() {
        Set<String> referenced = new LinkedHashSet<>();
        try (Stream<Path> files = Files.walk(MAIN_JAVA)) {
            files.filter(path -> path.getFileName().toString().endsWith(".java"))
                    .forEach(path -> {
                        String content = read(path);
                        if (!content.contains("hasPrivilege")) {
                            return;
                        }
                        Matcher matcher = PRIVILEGE_CALL.matcher(content);
                        while (matcher.find()) {
                            String object = matcher.group(1);
                            // A literal ending in '.' is the stem of a name built at run time
                            // ("_queue." + queueId), not an object of its own.
                            if (!object.endsWith(".")) {
                                referenced.add(object);
                            }
                        }
                    });
        } catch (IOException e) {
            throw new UncheckedIOException("cannot scan the main source tree", e);
        }
        return referenced;
    }

    /**
     * Resolves a repository-relative directory against the working directory, walking a
     * bounded number of parents.
     *
     * <p>Surefire runs with {@code basedir} as the working directory, but IDE and forked
     * runs do not always. Failing loudly here matters more than usual: this contract's
     * whole value is the scan finding things, so a fixture root that silently resolved to
     * nothing would be the one failure mode worse than a red build.</p>
     */
    private static Path resolveProjectDirectory(Path relativePath) {
        Path current = Path.of(System.getProperty("basedir", System.getProperty("user.dir")))
                .toAbsolutePath()
                .normalize();
        for (int depth = 0; depth <= MAX_PARENT_SEARCH_DEPTH && current != null; depth++) {
            Path candidate = current.resolve(relativePath);
            if (Files.isDirectory(candidate)) {
                return candidate;
            }
            current = current.getParent();
        }
        throw new IllegalStateException("Unable to locate project directory: " + relativePath);
    }

    /**
     * Reads a file as UTF-8. A handful of legacy sources and SQL dumps carry non-UTF-8
     * bytes; those are skipped rather than failing the contract, since a decoding quirk
     * in an unrelated file is not a security-seed defect.
     *
     * <p>Only the decoding failure is swallowed. Any other I/O error means the scan did
     * not actually see the file, and a scan that quietly covers less than it claims is
     * how this contract would go green while missing an unreachable gate.</p>
     */
    private String read(Path path) {
        try {
            return Files.readString(path, StandardCharsets.UTF_8);
        } catch (CharacterCodingException e) {
            return "";
        } catch (IOException e) {
            throw new UncheckedIOException("cannot read " + path, e);
        }
    }
}
