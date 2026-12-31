/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executor;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;
import java.util.regex.Pattern;

import static java.util.Map.entry;

import io.github.carlos_emr.carlos.form.engine.catalog.InstalledForms;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.utility.CarlosDataSource;

import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import jakarta.persistence.StoredProcedureQuery;
import org.hibernate.SharedSessionContract;
import org.hibernate.StatelessSession;
import org.hibernate.query.MutationQuery;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.LineNumberNode;
import org.objectweb.asm.tree.LookupSwitchInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TableSwitchInsnNode;
import org.objectweb.asm.tree.TryCatchBlockNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.analysis.Analyzer;
import org.objectweb.asm.tree.analysis.AnalyzerException;
import org.objectweb.asm.tree.analysis.BasicInterpreter;
import org.objectweb.asm.tree.analysis.BasicValue;
import org.objectweb.asm.tree.analysis.Frame;
import org.springframework.jdbc.core.JdbcOperations;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcOperations;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.core.simple.SimpleJdbcCallOperations;
import org.springframework.jdbc.core.simple.SimpleJdbcInsertOperations;
import org.springframework.jdbc.object.SqlUpdate;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.interceptor.TransactionAttribute;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.transaction.support.TransactionSynchronization;

/**
 * Follows the compiled code of the application from a method to the places where it stores something in the database:
 * through its own methods, helpers, lambdas, the implementations of an interface and into the DAOs. The name of a method
 * says nothing here; a DAO method writes if it reaches {@code persist}, {@code executeUpdate} or the like.
 *
 * <p>It does not see an entity that a transaction loads and changes without a call that stores it, what a listener of an
 * application event does, nor what a {@code TimerTask} does later.
 *
 * @since 2026-12-31
 */
final class StoredWrites {

    /** What stores something in the database, by the type that offers it. */
    private static final Map<Class<?>, Set<String>> STORING = Map.ofEntries(
            entry(EntityManager.class, Set.of("persist", "merge", "remove")),
            entry(Query.class, Set.of("executeUpdate")),
            entry(StoredProcedureQuery.class, Set.of("execute")),
            entry(MutationQuery.class, Set.of("executeUpdate")),
            entry(SharedSessionContract.class, Set.of("persist", "merge", "remove", "replicate", "save", "update", "saveOrUpdate", "delete")),
            entry(StatelessSession.class, Set.of("insert", "insertMultiple", "update", "updateMultiple", "delete", "deleteMultiple",
                    "upsert", "upsertMultiple")),
            entry(JdbcOperations.class, Set.of("update", "batchUpdate", "execute")),
            entry(NamedParameterJdbcOperations.class, Set.of("update", "batchUpdate", "execute")),
            entry(JdbcClient.StatementSpec.class, Set.of("update")),
            entry(SimpleJdbcInsertOperations.class, Set.of("execute", "executeAndReturnKey", "executeAndReturnKeyHolder", "executeBatch")),
            entry(SimpleJdbcCallOperations.class, Set.of("execute", "executeFunction", "executeObject")),
            entry(SqlUpdate.class, Set.of("update", "updateByNamedParam")),
            entry(Statement.class, Set.of("execute", "executeUpdate", "executeLargeUpdate", "executeBatch", "executeLargeBatch")),
            entry(ResultSet.class, Set.of("insertRow", "updateRow", "deleteRow")));

    /**
     * Classes and methods that are not followed. The audit log also has to keep what was refused or rolled back.
     * Connections only send settings of their own. The first reader of the installed form packages registers them, in a
     * transaction of its own. And the form engine reads through the same interface that it writes through:
     * {@code OperationRunner.ask} and {@code HistoryMarkResolver.mark} run only operations that read,
     * {@code OperationRunner.write} the others.
     */
    private static final Set<String> APART = Set.of(CompiledClasses.name(LogAction.class), CompiledClasses.name(CarlosDataSource.class),
            CompiledClasses.name(InstalledForms.class), "io/github/carlos_emr/carlos/form/engine/lifecycle/OperationRunner.ask",
            "io/github/carlos_emr/carlos/form/engine/operation/HistoryMarkResolver.mark");

    /** What takes any SQL text with {@code execute}, also a setting of the connection or a lock. */
    private static final Set<Class<?>> STATEMENTS = Set.of(Statement.class, JdbcOperations.class, NamedParameterJdbcOperations.class);
    private static final Pattern SETTING = Pattern.compile("(?is)\\s*(set|lock|unlock)\\s.*");
    /** {@code SET STATEMENT … FOR} of MariaDB stands before a statement that can change rows. */
    private static final Pattern CHANGE = Pattern.compile(
            "(?is)\\s*(insert|update|delete|replace|merge|truncate|call|\\{\\s*call|create|alter|drop|set\\s+statement)\\s.*");

    private static final Set<Class<?>> OTHER_THREADS = Set.of(Thread.class, Executor.class, CompletionStage.class, TaskScheduler.class);

    /** Many is any number above one: a second row that a failure can leave out. */
    static final int MANY = 2;

    private final CompiledClasses classes;
    private final Predicate<String> isBean;
    private final AnnotationTransactionAttributeSource annotations = new AnnotationTransactionAttributeSource();
    private final Map<String, Node> nodes = new HashMap<>();
    private final Map<MethodNode, Receivers> receivers = new HashMap<>();
    private final Map<String, Optional<Class<?>>> loaded = new HashMap<>();

    /**
     * A method that runs on an object of one class.
     */
    static final class Node {
        final String self;
        final CompiledClasses.Code code;
        /** What the method declares about its transaction. Only the proxy of a bean reads it. */
        final Optional<TransactionAttribute> declared;
        final List<Call> calls = new ArrayList<>();
        final Set<Node> callers = new LinkedHashSet<>();
        /** Whether it stores anything at all. */
        boolean writes;
        /** How often it stores something on one way through the code, each time in a transaction of its own: 0, 1 or MANY. */
        int commits;

        private Node(String self, CompiledClasses.Code code, Optional<TransactionAttribute> declared) {
            this.self = self;
            this.code = code;
            this.declared = declared;
        }

        String name() {
            return code.method().name;
        }

        @Override
        public String toString() {
            return self + "." + name() + code.method().desc;
        }
    }

    /**
     * A place in the code that calls something.
     *
     * @param called what it names, for example {@code TicklerDao.persist}
     * @param stores whether this is a call of the database itself
     * @param repeated whether what it calls runs for each element of a list
     */
    record Call(AbstractInsnNode at, int line, String called, boolean stores, boolean repeated, List<Target> targets) {
    }

    /**
     * What a call can reach.
     *
     * @param plain whether the call goes to {@code this}, to an object made on the spot or to one fixed implementation, so
     *         that annotations of the method have no effect
     * @param wrapped whether this is handed to something that runs it in a transaction
     * @param elsewhere whether this is handed to another thread, which has no part in the transaction of the caller
     * @param lambda whether this is code written inside the calling method
     */
    record Target(Node node, boolean plain, boolean wrapped, boolean elsewhere, boolean lambda) {

        /** What the method declares about its transaction, if a proxy reads it. */
        Optional<TransactionAttribute> asked() {
            return plain ? Optional.empty() : node.declared;
        }

        /** Whether the call opens a transaction that covers all it does. */
        boolean inTransaction() {
            return wrapped || asked().filter(StoredWrites::isTransaction).isPresent();
        }
    }

    StoredWrites(CompiledClasses classes, Predicate<String> isBean) {
        this.classes = classes;
        this.isBean = isBean;
    }

    /** The methods that an object of a class has, inherited ones too, with all that they reach. Lambdas belong to the method that they stand in. */
    List<Node> methodsOf(String type) {
        return methodsOf(type, _ -> true);
    }

    List<Node> methodsOf(String type, Predicate<MethodNode> wanted) {
        Map<String, CompiledClasses.Code> methods = new LinkedHashMap<>();
        for (String at = type; classes.has(at); at = classes.node(at).superName) {
            ClassNode owner = classes.node(at);
            owner.methods.stream().filter(method -> (method.access & (Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE | Opcodes.ACC_SYNTHETIC)) == 0)
                    .forEach(method -> methods.putIfAbsent(method.name + method.desc, new CompiledClasses.Code(owner, method)));
        }
        return methods.values().stream().filter(code -> wanted.test(code.method())).map(code -> node(type, code)).toList();
    }

    Collection<Node> all() {
        return nodes.values();
    }

    /** Works out {@link Node#writes} and {@link Node#commits} for everything that has been asked for. */
    void measure() {
        Deque<Node> open = new ArrayDeque<>();
        for (Node node : nodes.values()) {
            if (node.calls.stream().anyMatch(Call::stores)) {
                open.add(node);
            }
        }
        while (!open.isEmpty()) {
            Node node = open.poll();
            int commits = longest(node, StoredWrites::commits);
            if (!node.writes || commits > node.commits) {
                node.writes = true;
                node.commits = Math.max(commits, node.commits);
                open.addAll(node.callers);
            }
        }
    }

    /** How many transactions that store something a call begins, one after the other. */
    static int commits(Call call) {
        int commits = call.stores() ? 1 : 0;
        for (Target target : call.targets()) {
            commits = Math.max(commits, target.inTransaction() ? target.node().writes ? 1 : 0 : target.node().commits);
        }
        return call.repeated() && commits > 0 ? MANY : commits;
    }

    /** The most that the calls of a method add up to on one way through its code, up to MANY; a loop counts as many. */
    static int longest(Node node, ToIntFunction<Call> weigh) {
        InsnList code = node.code.method().instructions;
        int[] weights = new int[code.size()];
        int heaviest = 0;
        int sum = 0;
        for (Call call : node.calls) {
            int weight = weigh.applyAsInt(call);
            weights[code.indexOf(call.at())] = Math.min(MANY, weights[code.indexOf(call.at())] + weight);
            heaviest = Math.max(heaviest, weight);
            sum += weight;
        }
        boolean decided = sum == 0 || heaviest >= MANY;
        return decided ? Math.min(MANY, heaviest) : new Ways(node.code.method(), weights).heaviest();
    }

    private Node node(String self, CompiledClasses.Code code) {
        String key = self + " " + code.owner().name + "." + code.method().name + code.method().desc;
        Node known = nodes.get(key);
        if (known != null) {
            return known;
        }
        Deque<Node> open = new ArrayDeque<>();
        Node wanted = new Node(self, code, declared(self, code));
        nodes.put(key, wanted);
        open.add(wanted);
        while (!open.isEmpty()) {
            Node next = open.poll();
            for (Found found : found(next)) {
                List<Target> targets = new ArrayList<>();
                for (Reached reached : found.reached()) {
                    String name = reached.self() + " " + reached.code().owner().name + "." + reached.code().method().name + reached.code().method().desc;
                    Node target = nodes.get(name);
                    if (target == null) {
                        target = new Node(reached.self(), reached.code(), declared(reached.self(), reached.code()));
                        nodes.put(name, target);
                        open.add(target);
                    }
                    target.callers.add(next);
                    targets.add(new Target(target, reached.plain(), reached.wrapped(), reached.elsewhere(), reached.lambda()));
                }
                next.calls.add(new Call(found.at(), found.line(), found.called(), found.stores(), found.repeated(), targets));
            }
        }
        return wanted;
    }

    private record Reached(String self, CompiledClasses.Code code, boolean plain, boolean wrapped, boolean elsewhere, boolean lambda) {
    }

    private record Found(AbstractInsnNode at, int line, String called, boolean stores, boolean repeated, List<Reached> reached) {
    }

    /** The calls of a method that can lead to a write. */
    private List<Found> found(Node node) {
        List<Found> found = new ArrayList<>();
        MethodNode method = node.code.method();
        Receivers known = receivers.computeIfAbsent(method, _ -> new Receivers(node.code));
        int line = 0;
        for (AbstractInsnNode at : method.instructions) {
            switch (at) {
                case LineNumberNode number -> line = number.line;
                case MethodInsnNode call when !isApart(call.owner, call.name) -> {
                    boolean stores = !classes.has(call.owner) && stores(call.owner, call.name) && !onlySets(call, method);
                    List<Reached> reached = classes.has(call.owner) ? reached(node, call, known) : List.of();
                    if (stores || !reached.isEmpty()) {
                        found.add(new Found(at, line, simple(call.owner) + "." + call.name, stores, false, reached));
                    }
                }
                case InvokeDynamicInsnNode dynamic when makesLambda(dynamic) -> lambda(node, dynamic, line).ifPresent(found::add);
                case TypeInsnNode made when made.getOpcode() == Opcodes.NEW && classes.has(made.desc) -> {
                    List<Reached> reached = calledByLibraries(made.desc);
                    if (!reached.isEmpty()) {
                        found.add(new Found(at, line, simple(made.desc), false, false, reached));
                    }
                }
                default -> {
                }
            }
        }
        return found;
    }

    private List<Reached> reached(Node caller, MethodInsnNode call, Receivers known) {
        List<Reached> reached = new ArrayList<>();
        boolean fixed = call.getOpcode() == Opcodes.INVOKESTATIC || call.getOpcode() == Opcodes.INVOKESPECIAL;
        boolean own = classes.is(caller.self, call.owner);
        Set<String> objects = own ? Set.of(caller.self) : fixed ? Set.of(call.owner) : classes.objectsOf(call.owner);
        for (String object : objects) {
            CompiledClasses.Code code = classes.code(fixed ? call.owner : object, call.name, call.desc);
            if (code == null && !fixed && stores(object, call.name)) {
                throw new IllegalStateException(object + " inherits " + call.name + " from a library");
            }
            if (code != null) {
                reached.add(new Reached(object, code, fixed || !canBeProxied(code) || known.isPlain(call, own), false, false, false));
            }
        }
        return reached;
    }

    /** A lambda counts where it is written. Whether it runs once, for each element or in a transaction, its user decides. */
    private Optional<Found> lambda(Node caller, InvokeDynamicInsnNode dynamic, int line) {
        Handle body = (Handle) dynamic.bsmArgs[1];
        if (isApart(body.getOwner(), body.getName())) {
            return Optional.empty();
        }
        String called = body.getName().startsWith("lambda$") ? "lambda" : simple(body.getOwner()) + "." + body.getName();
        MethodInsnNode user = userOf(dynamic);
        AbstractInsnNode at = user == null ? dynamic : user;
        boolean wrapped = user != null && (is(user.owner, TransactionOperations.class) || runsInTransaction(caller, user));
        boolean elsewhere = user != null && OTHER_THREADS.stream().anyMatch(type -> is(user.owner, type));
        boolean repeated = user != null && (is(user.owner, Iterable.class) || is(user.owner, Map.class) || user.owner.startsWith("java/util/stream/"));
        if (!classes.has(body.getOwner())) {
            boolean stores = stores(body.getOwner(), body.getName());
            return stores ? Optional.of(new Found(at, line, called, true, repeated && !wrapped, List.of())) : Optional.empty();
        }
        List<Reached> reached = new ArrayList<>();
        boolean fixed = body.getTag() == Opcodes.H_INVOKESTATIC || body.getTag() == Opcodes.H_INVOKESPECIAL || body.getTag() == Opcodes.H_NEWINVOKESPECIAL;
        boolean own = classes.is(caller.self, body.getOwner());
        for (String object : own ? Set.of(caller.self) : fixed ? Set.of(body.getOwner()) : classes.objectsOf(body.getOwner())) {
            CompiledClasses.Code code = classes.code(fixed ? body.getOwner() : object, body.getName(), body.getDesc());
            if (code != null) {
                reached.add(new Reached(object, code, fixed || own || !canBeProxied(code), wrapped, elsewhere, body.getName().startsWith("lambda$")));
            }
        }
        return Optional.of(new Found(at, line, called, false, repeated && !wrapped, reached));
    }

    /** The next call that takes an object of the type that the lambda has. */
    private static MethodInsnNode userOf(InvokeDynamicInsnNode dynamic) {
        Type made = Type.getReturnType(dynamic.desc);
        for (AbstractInsnNode next = dynamic.getNext(); next != null; next = next.getNext()) {
            if (next instanceof MethodInsnNode call && List.of(Type.getArgumentTypes(call.desc)).contains(made)) {
                return call;
            }
        }
        return null;
    }

    /** Whether a method of the application runs the lambda that it is given in a transaction. */
    private boolean runsInTransaction(Node caller, MethodInsnNode user) {
        if (!classes.has(user.owner)) {
            return false;
        }
        String object = classes.is(caller.self, user.owner) ? caller.self : user.owner;
        Set<String> objects = user.getOpcode() == Opcodes.INVOKESTATIC || object.equals(caller.self) ? Set.of(object) : classes.objectsOf(object);
        return !objects.isEmpty() && objects.stream().allMatch(one -> {
            CompiledClasses.Code code = classes.code(one, user.name, user.desc);
            return code != null && (!one.equals(caller.self) && declared(one, code).filter(StoredWrites::isTransaction).isPresent()
                    || usesTemplate(code.method(), new HashSet<>()));
        });
    }

    /** Whether a method uses a TransactionTemplate itself or hands its work to another method that does. */
    private boolean usesTemplate(MethodNode method, Set<MethodNode> seen) {
        if (!seen.add(method)) {
            return false;
        }
        for (AbstractInsnNode at : method.instructions) {
            if (at instanceof MethodInsnNode call) {
                if (is(call.owner, TransactionOperations.class)) {
                    return true;
                }
                CompiledClasses.Code next = classes.has(call.owner) && takesWork(call) ? classes.code(call.owner, call.name, call.desc) : null;
                if (next != null && usesTemplate(next.method(), seen)) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean takesWork(MethodInsnNode call) {
        return Arrays.stream(Type.getArgumentTypes(call.desc)).filter(type -> type.getSort() == Type.OBJECT)
                .anyMatch(type -> load(type.getInternalName()).filter(StoredWrites::isFunctional).isPresent());
    }

    /** The methods that a library calls on an object that it is given, such as {@code run} or {@code doInTransaction}. */
    private List<Reached> calledByLibraries(String type) {
        List<Reached> reached = new ArrayList<>();
        for (Class<?> library : librariesAbove(type)) {
            if (library == Thread.class || library == TransactionSynchronization.class || isFunctional(library)) {
                boolean wrapped = TransactionCallback.class.isAssignableFrom(library);
                for (Method offered : library.getMethods()) {
                    CompiledClasses.Code code = classes.code(type, offered.getName(), Type.getMethodDescriptor(offered));
                    if (code != null) {
                        reached.add(new Reached(type, code, true, wrapped, false, true));
                    }
                }
            }
        }
        return reached;
    }

    /** The types of libraries that a class is made from. */
    List<Class<?>> librariesAbove(String type) {
        return classes.supertypes(type).stream().filter(above -> !classes.has(above)).<Class<?>>flatMap(above -> load(above).stream()).toList();
    }

    private static boolean isFunctional(Class<?> type) {
        return type.isInterface() && Arrays.stream(type.getMethods()).filter(method -> Modifier.isAbstract(method.getModifiers())).count() == 1;
    }

    private static boolean canBeProxied(CompiledClasses.Code code) {
        return (code.method().access & (Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC | Opcodes.ACC_FINAL)) == 0;
    }

    private Optional<TransactionAttribute> declared(String object, CompiledClasses.Code code) {
        return isBean.test(object) && canBeProxied(code) ? attribute(object, code) : Optional.empty();
    }

    /** The transaction that a method asks for, if it asks for one. */
    Optional<TransactionAttribute> transaction(Node node) {
        return attribute(node.self, node.code).filter(StoredWrites::isTransaction);
    }

    /** One that is only for reading does not count: Hibernate sends no change to the database there. */
    private static boolean isTransaction(TransactionAttribute attribute) {
        int behaviour = attribute.getPropagationBehavior();
        return !attribute.isReadOnly() && behaviour != Propagation.SUPPORTS.value() && behaviour != Propagation.NOT_SUPPORTED.value() && behaviour != Propagation.NEVER.value();
    }

    /** The transaction that Spring reads from the annotations of a method and of its class. */
    private Optional<TransactionAttribute> attribute(String object, CompiledClasses.Code code) {
        Class<?> type = load(object).orElseThrow();
        return load(code.owner().name).flatMap(owner -> Arrays.stream(owner.getDeclaredMethods())
                        .filter(method -> method.getName().equals(code.method().name) && Type.getMethodDescriptor(method).equals(code.method().desc)).findFirst())
                .map(method -> annotations.getTransactionAttribute(method, type));
    }

    private static boolean isApart(String type, String method) {
        return APART.contains(type) || APART.contains(type + "." + method);
    }

    /** Whether a call only changes a setting or a lock. The texts of its method say so. */
    private boolean onlySets(MethodInsnNode call, MethodNode method) {
        if (!call.name.equals("execute") || STATEMENTS.stream().noneMatch(type -> is(call.owner, type))) {
            return false;
        }
        List<String> texts = new ArrayList<>();
        for (AbstractInsnNode at : method.instructions) {
            if (at instanceof LdcInsnNode constant && constant.cst instanceof String text) {
                texts.add(text);
            }
        }
        return texts.stream().anyMatch(text -> SETTING.matcher(text).matches()) && texts.stream().noneMatch(text -> CHANGE.matcher(text).matches());
    }

    private boolean stores(String type, String method) {
        return STORING.entrySet().stream().anyMatch(known -> known.getValue().contains(method) && is(type, known.getKey()));
    }

    private boolean is(String type, Class<?> wanted) {
        return load(type).filter(wanted::isAssignableFrom).isPresent();
    }

    private Optional<Class<?>> load(String type) {
        return loaded.computeIfAbsent(type, name -> {
            if (name.startsWith("[")) {
                return Optional.empty();
            }
            try {
                return Optional.of(Class.forName(name.replace('/', '.'), false, StoredWrites.class.getClassLoader()));
            } catch (ClassNotFoundException | LinkageError unreadable) {
                throw new IllegalStateException("Nobody can say what " + name + " stores", unreadable);
            }
        });
    }

    private static boolean makesLambda(InvokeDynamicInsnNode dynamic) {
        return dynamic.bsm.getOwner().equals("java/lang/invoke/LambdaMetafactory");
    }

    private static String simple(String type) {
        return type.substring(type.lastIndexOf('/') + 1);
    }

    /** Knows for a call whether its object is {@code this} or was made on the spot; Spring puts no proxy around either. */
    private static final class Receivers {

        private final CompiledClasses.Code code;
        private Set<AbstractInsnNode> plain;

        Receivers(CompiledClasses.Code code) {
            this.code = code;
        }

        boolean isPlain(MethodInsnNode call, boolean own) {
            return (own || makes(call.owner)) && plain().contains(call);
        }

        private boolean makes(String type) {
            for (AbstractInsnNode at : code.method().instructions) {
                if (at.getOpcode() == Opcodes.NEW && ((TypeInsnNode) at).desc.equals(type)) {
                    return true;
                }
            }
            return false;
        }

        private Set<AbstractInsnNode> plain() {
            if (plain == null) {
                plain = new HashSet<>();
                try {
                    Frame<BasicValue>[] frames = new Analyzer<>(new Origins()).analyze(code.owner().name, code.method());
                    for (int i = 0; i < frames.length; i++) {
                        if (frames[i] != null && code.method().instructions.get(i) instanceof MethodInsnNode call && call.getOpcode() != Opcodes.INVOKESTATIC
                                && frames[i].getStack(frames[i].getStackSize() - Type.getArgumentTypes(call.desc).length - 1) == Origins.PLAIN) {
                            plain.add(call);
                        }
                    }
                } catch (AnalyzerException failure) {
                    throw new IllegalStateException(code.owner().name + "." + code.method().name, failure);
                }
            }
            return plain;
        }
    }

    /** Tells {@code this} and what was made on the spot from all other objects while they go through variables and casts. */
    private static final class Origins extends BasicInterpreter {

        private static final BasicValue PLAIN = new BasicValue(Type.getObjectType("this or new"));

        Origins() {
            super(Opcodes.ASM9);
        }

        @Override
        public BasicValue newParameterValue(boolean instance, int local, Type type) {
            return instance && local == 0 ? PLAIN : super.newParameterValue(instance, local, type);
        }

        @Override
        public BasicValue newOperation(AbstractInsnNode instruction) throws AnalyzerException {
            return instruction.getOpcode() == Opcodes.NEW ? PLAIN : super.newOperation(instruction);
        }

        @Override
        public BasicValue unaryOperation(AbstractInsnNode instruction, BasicValue value) throws AnalyzerException {
            return instruction.getOpcode() == Opcodes.CHECKCAST ? value : super.unaryOperation(instruction, value);
        }

        @Override
        public BasicValue merge(BasicValue one, BasicValue other) {
            return one == PLAIN || other == PLAIN ? PLAIN : super.merge(one, other);
        }
    }

    /** The ways through the code of a method, also those that begin with an exception. */
    private static final class Ways {

        private final InsnList code;
        private final int[] weights;
        private final List<List<Integer>> next = new ArrayList<>();
        private final List<List<Integer>> caught = new ArrayList<>();

        Ways(MethodNode method, int[] weights) {
            this.code = method.instructions;
            this.weights = weights;
            for (int i = 0; i < code.size(); i++) {
                next.add(after(i));
                caught.add(new ArrayList<>());
            }
            for (TryCatchBlockNode block : method.tryCatchBlocks) {
                for (int i = code.indexOf(block.start); i < code.indexOf(block.end); i++) {
                    // Only calls and "throw": a cast of the result after a write would otherwise count as a failure of the write.
                    if (code.get(i) instanceof MethodInsnNode || code.get(i).getOpcode() == Opcodes.ATHROW) {
                        caught.get(i).add(code.indexOf(block.handler));
                    }
                }
            }
        }

        private List<Integer> after(int index) {
            AbstractInsnNode at = code.get(index);
            List<LabelNode> jumps = switch (at) {
                case JumpInsnNode jump -> List.of(jump.label);
                case TableSwitchInsnNode table -> with(table.labels, table.dflt);
                case LookupSwitchInsnNode lookup -> with(lookup.labels, lookup.dflt);
                default -> List.of();
            };
            List<Integer> after = new ArrayList<>(jumps.stream().map(code::indexOf).toList());
            int opcode = at.getOpcode();
            boolean ends = opcode >= Opcodes.IRETURN && opcode <= Opcodes.RETURN || opcode == Opcodes.ATHROW || opcode == Opcodes.GOTO
                    || opcode == Opcodes.TABLESWITCH || opcode == Opcodes.LOOKUPSWITCH;
            if (!ends && index + 1 < code.size()) {
                after.add(index + 1);
            }
            return after;
        }

        private static List<LabelNode> with(List<LabelNode> labels, LabelNode other) {
            List<LabelNode> all = new ArrayList<>(labels);
            all.add(other);
            return all;
        }

        /**
         * The heaviest way. Each instruction is two points, before it and after it: what throws has not stored anything,
         * so the way to a {@code catch} begins before the instruction.
         */
        int heaviest() {
            int points = code.size() * 2;
            int[] group = new Groups(points, this::from).of();
            for (int i = 0; i < code.size(); i++) {
                if (weights[i] > 0 && group[2 * i] == group[2 * i + 1]) {
                    return MANY;
                }
            }
            // Groups are numbered from the end of the code to its beginning, so that what follows is known first.
            int groups = Arrays.stream(group).max().orElse(0) + 1;
            List<List<Integer>> members = new ArrayList<>();
            for (int i = 0; i < groups; i++) {
                members.add(new ArrayList<>());
            }
            for (int point = 0; point < points; point++) {
                if (group[point] >= 0) {
                    members.get(group[point]).add(point);
                }
            }
            int[] best = new int[groups];
            for (int i = 0; i < groups; i++) {
                for (int point : members.get(i)) {
                    for (int to : from(point)) {
                        int weight = point % 2 == 0 && to == point + 1 ? weights[point / 2] : 0;
                        if (group[to] != i) {
                            best[i] = Math.max(best[i], best[group[to]] + weight);
                        }
                    }
                }
            }
            return Math.min(MANY, group[0] < 0 ? 0 : best[group[0]]);
        }

        private List<Integer> from(int point) {
            int index = point / 2;
            if (point % 2 == 1) {
                return next.get(index).stream().map(to -> 2 * to).toList();
            }
            List<Integer> to = new ArrayList<>(caught.get(index).stream().map(handler -> 2 * handler).toList());
            to.add(point + 1);
            return to;
        }
    }

    /** Points that can be reached from each other, after Tarjan; a point that the beginning does not reach has no group. */
    private static final class Groups {

        private final int[] group;
        private final int[] seen;
        private final int[] low;
        private final java.util.function.IntFunction<List<Integer>> from;
        private int count;
        private int groups;

        Groups(int points, java.util.function.IntFunction<List<Integer>> from) {
            this.from = from;
            group = new int[points];
            seen = new int[points];
            low = new int[points];
            Arrays.fill(group, -1);
        }

        int[] of() {
            Deque<Integer> kept = new ArrayDeque<>();
            Deque<Map.Entry<Integer, Iterator<Integer>>> open = new ArrayDeque<>();
            enter(0, kept, open);
            while (!open.isEmpty()) {
                int point = open.peek().getKey();
                Iterator<Integer> rest = open.peek().getValue();
                if (rest.hasNext()) {
                    int to = rest.next();
                    if (seen[to] == 0) {
                        enter(to, kept, open);
                    } else if (group[to] < 0) {
                        low[point] = Math.min(low[point], seen[to]);
                    }
                } else {
                    open.pop();
                    if (!open.isEmpty()) {
                        int before = open.peek().getKey();
                        low[before] = Math.min(low[before], low[point]);
                    }
                    if (low[point] == seen[point]) {
                        int member;
                        do {
                            member = kept.pop();
                            group[member] = groups;
                        } while (member != point);
                        groups++;
                    }
                }
            }
            return group;
        }

        private void enter(int point, Deque<Integer> kept, Deque<Map.Entry<Integer, Iterator<Integer>>> open) {
            seen[point] = low[point] = ++count;
            kept.push(point);
            open.push(Map.entry(point, from.apply(point).iterator()));
        }
    }
}
