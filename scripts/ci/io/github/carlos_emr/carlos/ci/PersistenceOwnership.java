// Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.carlos_emr.carlos.ci;

import com.sun.source.tree.*;
import com.sun.source.util.JavacTask;
import com.sun.source.util.TreeScanner;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Pattern;
import javax.tools.ToolProvider;

/**
 * Review changes to literal SQL/JPQL write sites independently of entity and Flyway changes.
 * Runs in JDK source-file mode before the application and its dependencies are built.
 *
 * @since 2026-12-28
 */
public class PersistenceOwnership {
    private static final Path SOURCES = Path.of("src/main/java");
    private static final Path INVENTORY = Path.of("docs/architecture/persistence-ownership.tsv");
    private static final Pattern CREATE = Pattern.compile(
            "(?im)^\\s*create\\s+table\\s+(?:if\\s+not\\s+exists\\s+)?[`\"]?(\\w+)");
    private static final Pattern WRITE = Pattern.compile(
            "(?i)^(insert(?: ignore)?(?: into)?|replace(?: into)?|update(?: ignore)?|delete(?: \\w+)? from|truncate(?: table)?) "
            + "(?:[\\w$]+\\.)*([\\w$]+|\\?|%(?:[0-9]+\\$)?s)(?= |$|\\(|;)");
    private static final Pattern READ = Pattern.compile("(?i)\\b(?:from|join) (?:[\\w$]+\\.)*([\\w$]+)");
    private final Map<String, String> aliases = new HashMap<>();
    private final Map<String, Table> tables = new TreeMap<>();
    private final List<Site> sites = new ArrayList<>();

    private static class Table {
        final Set<String> entities = new TreeSet<>();
        final Set<String> readers = new HashSet<>();
        final Set<String> locks = new TreeSet<>();
        final List<String> writers = new ArrayList<>();
    }
    private record Site(String method, String sql, boolean jpql) {}

    private Table table(String name) {
        return tables.computeIfAbsent(name.toLowerCase(Locale.ROOT), ignored -> new Table());
    }

    private static String annotationName(ClassTree type, String annotation, String fallback) {
        for (var a : type.getModifiers().getAnnotations()) {
            if (!a.getAnnotationType().toString().matches("(?:jakarta\\.persistence\\.)?" + annotation)) continue;
            for (var arg : a.getArguments()) {
                if (arg instanceof AssignmentTree pair && pair.getVariable().toString().equals("name")
                        && pair.getExpression() instanceof LiteralTree literal) return literal.getValue().toString();
            }
            return fallback;
        }
        return null;
    }

    private final class Scan extends TreeScanner<Void, String> {
        private final String path;
        private boolean jpql;
        private String model;
        Scan(String path) { this.path = path; }

        @Override public Void visitClass(ClassTree type, String method) {
            String name = type.getSimpleName().toString();
            String entity = annotationName(type, "Entity", name);
            if (entity != null) {
                String physical = Objects.requireNonNullElse(annotationName(type, "Table", name), name);
                table(physical).entities.add(entity);
                aliases.put(entity, physical);
            }
            String enclosing = model;
            model = type.getExtendsClause() instanceof ParameterizedTypeTree parent
                    && parent.getType().toString().endsWith("AbstractDaoImpl") && parent.getTypeArguments().size() == 1
                    ? parent.getTypeArguments().getFirst().toString() : null;
            super.visitClass(type, method);
            model = enclosing;
            return null;
        }

        @Override public Void visitMethod(MethodTree method, String ignored) {
            return super.visitMethod(method, path + "#" + method.getName());
        }

        @Override public Void visitMethodInvocation(MethodInvocationTree call, String method) {
            boolean previous = jpql;
            String target = call.getMethodSelect().toString();
            if (target.endsWith("createQuery") || target.endsWith("createMutationQuery")) jpql = true;
            super.visitMethodInvocation(call, method);
            jpql = previous;
            return null;
        }

        // Resolve the recurring DAO pattern "delete from " + modelClass.getSimpleName().
        @Override public Void visitBinary(BinaryTree expression, String method) {
            if (expression.getKind() == Tree.Kind.PLUS && expression.getLeftOperand() instanceof LiteralTree literal
                    && literal.getValue() instanceof String prefix
                    && expression.getRightOperand() instanceof MethodInvocationTree call
                    && call.getMethodSelect() instanceof MemberSelectTree select
                    && select.getIdentifier().contentEquals("getSimpleName")) {
                String receiver = select.getExpression().toString();
                String entity = receiver.equals("modelClass") ? model
                        : receiver.endsWith(".class") ? receiver.substring(0, receiver.length() - 6) : null;
                if (entity != null) {
                    sites.add(new Site(method, prefix + entity, true));
                    return null;
                }
            }
            return super.visitBinary(expression, method);
        }

        @Override public Void visitLiteral(LiteralTree literal, String method) {
            if (literal.getValue() instanceof String text) sites.add(new Site(method, text, jpql));
            return null;
        }
    }

    private void inspect(Site site) {
        String sql = site.sql.replaceAll("(?s:/\\*.*?\\*/)|(?m:^\\h*--.*$)", " ")
                .replace("`", "").replace("\"", "").replaceAll("\\s+", " ").stripLeading();
        var match = WRITE.matcher(sql);
        if (match.find()) {
            String target = match.group(2);
            String operation = match.group(1).split(" ")[0].toLowerCase(Locale.ROOT);
            if (target.equals("?") || target.startsWith("%")) target = "<dynamic>";
            String name = aliases.getOrDefault(target, target);
            if (!tables.containsKey(name.toLowerCase(Locale.ROOT)) && !target.equals("<dynamic>")) return;
            boolean bulk = site.jpql || aliases.containsKey(target) && !name.equalsIgnoreCase(target);
            table(name).writers.add((bulk ? "bulk" : "sql") + ":" + operation + ":" + site.method);
        } else if (sql.matches("(?is)^(?:update|insert into|delete from|replace into)\\s+")) {
            table("<dynamic>").writers.add("dynamic:" + site.method);
        } else if (sql.matches("(?is)^(?:select |from |with ).*")) {
            var read = READ.matcher(sql);
            boolean lock = sql.toLowerCase(Locale.ROOT).contains(" for update");
            while (read.find()) {
                String name = aliases.getOrDefault(read.group(1), read.group(1));
                Table data = tables.get(name.toLowerCase(Locale.ROOT));
                if (data != null) (lock ? data.locks : data.readers).add(site.method);
            }
        }
    }

    // No caller-supplied paths. The standalone JDK tool only accepts real checkout directories.
    private static void checkDirectory(Path directory) throws IOException {
        Path root = Path.of("").toRealPath();
        Path actual = directory.toRealPath();
        if (!actual.startsWith(root) || !actual.equals(root.resolve(directory))) {
            throw new IOException("Unexpected inventory directory: " + directory);
        }
    }

    private static List<Path> files(Path root, String suffix) throws IOException {
        checkDirectory(root);
        try (var files = Files.walk(root)) {
            List<Path> inputs = new ArrayList<>();
            for (Path input : files.sorted().toList()) {
                if (Files.isSymbolicLink(input)) throw new IOException("Unexpected source link: " + input);
                if (input.toString().endsWith(suffix)) {
                    if (!Files.isRegularFile(input, LinkOption.NOFOLLOW_LINKS)) {
                        throw new IOException("Expected regular source file: " + input);
                    }
                    inputs.add(input);
                }
            }
            return inputs;
        }
    }

    private void collect() throws IOException {
        for (Path ddl : files(Path.of("database/mysql/migration"), ".sql")) {
            var match = CREATE.matcher(Files.readString(ddl));
            while (match.find()) table(match.group(1));
        }
        for (Path sql : files(Path.of("src/main/resources"), ".sql")) {
            for (String statement : Files.readString(sql).split(";")) sites.add(new Site(sql.toString(), statement, false));
        }
        var compiler = ToolProvider.getSystemJavaCompiler();
        var diagnostics = new javax.tools.DiagnosticCollector<javax.tools.JavaFileObject>();
        try (var manager = compiler.getStandardFileManager(diagnostics, Locale.ROOT, null)) {
            var units = manager.getJavaFileObjectsFromPaths(files(SOURCES, ".java"));
            var task = (JavacTask) compiler.getTask(null, manager, diagnostics, List.of("-proc:none"), null, units);
            for (var unit : task.parse()) {
                String path = SOURCES.toAbsolutePath().relativize(Path.of(unit.getSourceFile().toUri())).toString()
                        .replaceFirst("^io/github/carlos_emr/carlos/", "").replaceFirst("\\.java$", "");
                new Scan(path).scan(unit, path + "#<class>");
            }
        }
        for (var d : diagnostics.getDiagnostics()) {
            if (d.getKind() == javax.tools.Diagnostic.Kind.ERROR) throw new IOException(d.toString());
        }
        sites.forEach(this::inspect);
    }

    private List<String> inventory() {
        var result = new ArrayList<String>();
        result.add("table\tentity owners\tprojection sites\tlocking reads\twrite exceptions or SQL owners");
        tables.forEach((name, data) -> {
            Collections.sort(data.writers);
            result.add(String.join("\t", name, String.join(" ", data.entities), String.valueOf(data.readers.size()),
                    String.join(" ", data.locks), data.writers.isEmpty() ? "-" : String.join(" ", data.writers)));
        });
        return result;
    }

    // Projection counts and lock sites are review context. Adding a SELECT alone is permitted.
    private static Map<String, String> owners(List<String> inventory) {
        var owners = new TreeMap<String, String>();
        for (String row : inventory.subList(1, inventory.size())) {
            String[] columns = row.split("\\t", -1);
            if (columns.length != 5 || owners.put(columns[0], columns[1] + ":" + columns[4]) != null)
                throw new IllegalArgumentException("Invalid or duplicate ownership row");
        }
        return owners;
    }

    private static void test() {
        var audit = new PersistenceOwnership();
        Table data = audit.table("drugs");
        audit.aliases.put("Drug", "drugs");
        audit.inspect(new Site("builder", "INSERT INTO %s (id) VALUES (?)", false));
        if (!audit.table("<dynamic>").writers.equals(List.of("sql:insert:builder")))
            throw new AssertionError("formatted insert missed");
        var initial = owners(audit.inventory());
        audit.inspect(new Site("projection", "SELECT drugid FROM drugs", false));
        audit.inspect(new Site("lock", "select drugid from drugs for update", false));
        if (!data.writers.isEmpty() || !data.locks.contains("lock")) throw new AssertionError("read classification");
        if (!initial.equals(owners(audit.inventory()))) throw new AssertionError("projection flagged");
        audit.inspect(new Site("validator", "-- multi-line input\n  -- second line\nUPDATE drugs SET row_version=?", false));
        var approved = owners(audit.inventory());
        audit.inspect(new Site("unexpected", "/* job */ delete from Drug d where d.id=:id", true));
        if (approved.equals(owners(audit.inventory()))) throw new AssertionError("unapproved update passed");
        if (!data.writers.equals(List.of("bulk:delete:unexpected", "sql:update:validator")))
            throw new AssertionError("mixed writer missed");
    }

    /**
     * Checks writer ownership against the committed inventory or regenerates it for review.
     *
     * @param args String[] empty for verification, or a single {@code --generate} argument
     * @throws IOException if source parsing, path validation or inventory I/O fails
     * @throws IllegalArgumentException if arguments or inventory rows are invalid
     * @throws IllegalStateException if verification finds an ownership change
     */
    public static void main(String[] args) throws IOException {
        boolean generate = Arrays.equals(args, new String[]{"--generate"});
        if (!generate && args.length != 0) throw new IllegalArgumentException("Expected only --generate or no arguments");
        test();
        checkDirectory(INVENTORY.getParent());
        if (Files.isSymbolicLink(INVENTORY)) throw new IOException("Expected a regular inventory file");
        var audit = new PersistenceOwnership();
        audit.collect();
        var rows = audit.inventory();
        if (generate) {
            Files.write(INVENTORY, rows);
        } else if (!owners(Files.readAllLines(INVENTORY)).equals(owners(rows))) {
            throw new IllegalStateException("Persistence ownership changed. Review java scripts/ci/io/github/carlos_emr/carlos/ci/PersistenceOwnership.java --generate and document new writers.");
        }
    }
}
