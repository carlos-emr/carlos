/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;
import org.objectweb.asm.tree.analysis.Analyzer;
import org.objectweb.asm.tree.analysis.AnalyzerException;
import org.objectweb.asm.tree.analysis.Frame;
import org.objectweb.asm.tree.analysis.SourceInterpreter;
import org.objectweb.asm.tree.analysis.SourceValue;

/**
 * Finds the texts that a method can return, by following its compiled code: constants, local variables, every
 * branch, and the CARLOS methods and lambdas it calls with the texts it gives them.
 *
 * @since 2026-12-29
 */
final class ReturnedNames {

    private static final String CARLOS = "io/github/carlos_emr/";
    private static final Type TEXT = Type.getType(String.class);
    private static final Type ADDRESS = Type.getType(LocalAddress.class);
    private static final String TEXT_OF_OBJECT = "(Ljava/lang/Object;)Ljava/lang/String;";

    /**
     * What a method can return.
     *
     * @param names the texts written in the code; {@code none} also stands for {@code null}, and {@code *} for the
     *              parts of a text that are only known when it runs
     * @param computed where the other texts come from, for example {@code Map.get}
     */
    record Found(Set<String> names, Set<String> computed) {
    }

    /** What a value can be. A lambda is kept until something calls it. */
    private record Value(Set<String> names, Set<String> computed, Set<Handle> lambdas) {

        Value() {
            this(new TreeSet<>(), new TreeSet<>(), new HashSet<>());
        }

        void add(Value other) {
            names.addAll(other.names);
            computed.addAll(other.computed);
            lambdas.addAll(other.lambdas);
        }
    }

    /** A method with the values that reach each of its instructions. */
    private record Code(ClassNode owner, MethodNode method, Frame<SourceValue>[] frames) {

        /** The values that an instruction takes, the last one on top. */
        List<SourceValue> taken(AbstractInsnNode instruction, int count) {
            Frame<SourceValue> frame = frames[method.instructions.indexOf(instruction)];
            List<SourceValue> values = new ArrayList<>();
            for (int i = frame.getStackSize() - count; i < frame.getStackSize(); i++) {
                values.add(frame.getStack(i));
            }
            return values;
        }

        boolean reaches(AbstractInsnNode instruction) {
            return frames[method.instructions.indexOf(instruction)] != null;
        }
    }

    private final Map<String, ClassNode> classes = new HashMap<>();
    private final Map<MethodNode, Code> analysed = new IdentityHashMap<>();
    private final Set<String> open = new HashSet<>();

    /** What a method can return when it is called on an object of this type. */
    Found of(Class<?> type, Method method) {
        String self = Type.getInternalName(type);
        Value value = returned(self, self, method.getName(), Type.getMethodDescriptor(method), List.of());
        return new Found(value.names, value.computed);
    }

    private Value returned(String self, String start, String name, String descriptor, List<Value> arguments) {
        Value value = new Value();
        Code code = find(start, name, descriptor);
        String call = start + "." + name + descriptor + arguments;
        if (code == null && name.equals("name") && descriptor.equals("()" + TEXT)) {
            value.names.addAll(constants(read(start)));
        } else if (code == null) {
            value.computed.add(simple(start) + "." + name);
        } else if (open.add(call)) {
            for (AbstractInsnNode instruction : code.method.instructions) {
                if (instruction.getOpcode() == Opcodes.ARETURN && code.reaches(instruction)) {
                    value.add(value(self, code, code.taken(instruction, 1).getFirst(), arguments));
                }
            }
            open.remove(call);
        }
        return value;
    }

    private Value value(String self, Code code, SourceValue origins, List<Value> arguments) {
        Value value = new Value();
        for (AbstractInsnNode origin : origins.insns) {
            switch (origin) {
                case Parameter parameter -> value.add(parameter.of(code.method, arguments));
                case LdcInsnNode constant when constant.cst instanceof String text -> value.names.add(text);
                case InvokeDynamicInsnNode dynamic when makesLambda(dynamic) -> value.lambdas.add((Handle) dynamic.bsmArgs[1]);
                case InvokeDynamicInsnNode text when text.bsm.getOwner().equals("java/lang/invoke/StringConcatFactory") ->
                        value.names.addAll(joined(self, code, text, arguments));
                case MethodInsnNode call when call.owner.equals(ADDRESS.getInternalName()) ->
                        value.add(value(self, code, start(code, call), arguments));
                // Written by the compiler for an object that is joined with a text.
                case MethodInsnNode call when call.name.equals("valueOf") && call.desc.equals(TEXT_OF_OBJECT)
                        && !code.taken(call, 1).getFirst().insns.isEmpty() ->
                        value.add(value(self, code, code.taken(call, 1).getFirst(), arguments));
                case MethodInsnNode call -> value.add(call(self, code, call, arguments));
                case FieldInsnNode field -> value.computed.add(simple(field.owner) + "." + field.name);
                case AbstractInsnNode none when none.getOpcode() == Opcodes.ACONST_NULL -> value.names.add(PageRoute.HANDLED);
                default -> value.computed.add("instruction-" + origin.getOpcode());
            }
        }
        return value;
    }

    /** A text put together from parts: a part that is only known when the code runs becomes a star. */
    private Set<String> joined(String self, Code code, InvokeDynamicInsnNode text, List<Value> arguments) {
        List<SourceValue> parts = code.taken(text, Type.getArgumentTypes(text.desc).length);
        Set<String> joined = Set.of("");
        int part = 0;
        for (char sign : ((String) text.bsmArgs[0]).toCharArray()) {
            Set<String> ends = sign == '\1' ? known(value(self, code, parts.get(part++), arguments))
                    : Set.of(String.valueOf(sign));
            joined = joined.stream().flatMap(start -> ends.stream().map(start::concat)).collect(Collectors.toSet());
        }
        return joined;
    }

    private static Set<String> known(Value part) {
        Set<String> texts = new TreeSet<>(part.names);
        if (texts.remove(PageRoute.HANDLED) || texts.isEmpty() || !part.computed.isEmpty()) {
            texts.add("*");
        }
        return texts;
    }

    /** What a {@link LocalAddress} begins with; the parameters that it is given are left out. */
    private static SourceValue start(Code code, MethodInsnNode call) {
        int object = call.getOpcode() == Opcodes.INVOKESTATIC ? 0 : 1;
        return code.taken(call, Type.getArgumentTypes(call.desc).length + object).getFirst();
    }

    private Value call(String self, Code code, MethodInsnNode call, List<Value> arguments) {
        Type[] types = Type.getArgumentTypes(call.desc);
        List<SourceValue> taken = code.taken(call, types.length);
        List<Value> given = new ArrayList<>();
        for (int i = 0; i < types.length; i++) {
            given.add(isText(types[i]) ? value(self, code, taken.get(i), arguments) : lambdas(self, code, taken.get(i), arguments));
        }
        boolean own = call.getOpcode() == Opcodes.INVOKEVIRTUAL && inherits(self, call.owner);
        String start = own ? self : call.owner;
        if (find(start, call.name, call.desc) != null || constants(read(call.owner)).size() > 0) {
            return returned(start, start, call.name, call.desc, given);
        }
        // The method belongs to a library or to an interface: the text comes from a lambda, if one is involved.
        Set<Handle> called = new HashSet<>();
        given.forEach(argument -> called.addAll(argument.lambdas));
        if (call.getOpcode() != Opcodes.INVOKESTATIC) {
            called.addAll(lambdas(self, code, code.taken(call, types.length + 1).getFirst(), arguments).lambdas);
        }
        if (called.isEmpty()) {
            called.addAll(made(code.owner, call.owner));
        }
        Value value = new Value();
        for (Handle lambda : called) {
            value.add(returned(self, lambda.getOwner(), lambda.getName(), lambda.getDesc(), List.of()));
        }
        if (called.isEmpty()) {
            value.computed.add(simple(call.owner) + "." + call.name);
        }
        return value;
    }

    /** The lambdas that an object can be; no method is followed to find out. */
    private Value lambdas(String self, Code code, SourceValue origins, List<Value> arguments) {
        Value value = new Value();
        for (AbstractInsnNode origin : origins.insns) {
            if (origin instanceof InvokeDynamicInsnNode || origin instanceof Parameter) {
                value.lambdas.addAll(value(self, code, new SourceValue(1, origin), arguments).lambdas);
            }
        }
        return value;
    }

    /** Every lambda of this type that a class makes, for one that is taken out of a table. */
    private static Set<Handle> made(ClassNode by, String type) {
        Set<Handle> lambdas = new HashSet<>();
        for (MethodNode method : by.methods) {
            for (AbstractInsnNode instruction : method.instructions) {
                if (instruction instanceof InvokeDynamicInsnNode dynamic && makesLambda(dynamic)
                        && Type.getReturnType(dynamic.desc).getInternalName().equals(type)) {
                    lambdas.add((Handle) dynamic.bsmArgs[1]);
                }
            }
        }
        return lambdas;
    }

    private static boolean makesLambda(InvokeDynamicInsnNode dynamic) {
        return dynamic.bsm.getOwner().equals("java/lang/invoke/LambdaMetafactory");
    }

    /** The constants of an enum; none for another type. */
    private static List<String> constants(ClassNode type) {
        return type == null ? List.of() : type.fields.stream().filter(field -> (field.access & Opcodes.ACC_ENUM) != 0)
                .map(field -> field.name).toList();
    }

    /** The method that a call reaches, looked for as the JVM does, or null when CARLOS has no code for it. */
    private Code find(String start, String name, String descriptor) {
        ClassNode type = read(start);
        for (ClassNode at = type; at != null; at = read(at.superName)) {
            for (MethodNode method : at.methods) {
                if (method.name.equals(name) && method.desc.equals(descriptor)) {
                    return (method.access & Opcodes.ACC_ABSTRACT) == 0 ? analyse(at, method) : null;
                }
            }
        }
        for (ClassNode at = type; at != null; at = read(at.superName)) {
            for (String inherited : at.interfaces) {
                Code code = find(inherited, name, descriptor);
                if (code != null) {
                    return code;
                }
            }
        }
        return null;
    }

    private Code analyse(ClassNode owner, MethodNode method) {
        Code code = analysed.get(method);
        if (code == null) {
            try {
                code = new Code(owner, method, new Analyzer<>(new Origins()).analyze(owner.name, method));
            } catch (AnalyzerException failure) {
                throw new IllegalStateException(owner.name + "." + method.name, failure);
            }
            analysed.put(method, code);
        }
        return code;
    }

    private boolean inherits(String type, String from) {
        for (ClassNode at = read(type); at != null; at = read(at.superName)) {
            if (at.name.equals(from)) {
                return true;
            }
        }
        return false;
    }

    private ClassNode read(String name) {
        if (name == null || !name.startsWith(CARLOS)) {
            return null;
        }
        return classes.computeIfAbsent(name, _ -> {
            try (InputStream file = ReturnedNames.class.getClassLoader().getResourceAsStream(name + ".class")) {
                ClassNode type = new ClassNode();
                new ClassReader(file).accept(type, ClassReader.SKIP_DEBUG);
                return type;
            } catch (IOException failure) {
                throw new UncheckedIOException(failure);
            }
        });
    }

    /** An address stands for the text that it begins with. */
    private static boolean isText(Type type) {
        return type.equals(TEXT) || type.equals(ADDRESS);
    }

    private static String simple(String owner) {
        return owner.substring(Math.max(owner.lastIndexOf('/'), owner.lastIndexOf('$')) + 1);
    }

    /** Stands for a parameter where ASM names the instruction that a value comes from. */
    private static final class Parameter extends VarInsnNode {

        Parameter(int local) {
            super(Opcodes.ALOAD, local);
        }

        Value of(MethodNode method, List<Value> arguments) {
            int local = (method.access & Opcodes.ACC_STATIC) == 0 ? 1 : 0;
            Type[] types = Type.getArgumentTypes(method.desc);
            for (int i = 0; i < arguments.size(); i++) {
                if (local == var) {
                    return arguments.get(i);
                }
                local += types[i].getSize();
            }
            Value unknown = new Value();
            unknown.computed.add("parameter");
            return unknown;
        }
    }

    /** Follows a text or an object through variables and casts, back to the instruction that it comes from. */
    private static final class Origins extends SourceInterpreter {

        /** Everything that can never be a returned text; one object for all keeps large methods quick. */
        private static final SourceValue SHORT = new SourceValue(1);
        private static final SourceValue LONG = new SourceValue(2);

        Origins() {
            super(Opcodes.ASM9);
        }

        @Override
        public SourceValue newValue(Type type) {
            return type == Type.VOID_TYPE ? null : type != null && type.getSize() == 2 ? LONG : SHORT;
        }

        @Override
        public SourceValue newParameterValue(boolean instance, int local, Type type) {
            return new SourceValue(type.getSize(), new Parameter(local));
        }

        @Override
        public SourceValue newOperation(AbstractInsnNode instruction) {
            return switch (instruction) {
                case LdcInsnNode constant when constant.cst instanceof String -> new SourceValue(1, instruction);
                case FieldInsnNode field -> of(Type.getType(field.desc), instruction);
                case AbstractInsnNode none when none.getOpcode() == Opcodes.ACONST_NULL -> new SourceValue(1, instruction);
                default -> super.newOperation(instruction).size == 2 ? LONG : SHORT;
            };
        }

        @Override
        public SourceValue copyOperation(AbstractInsnNode instruction, SourceValue value) {
            return value;
        }

        @Override
        public SourceValue unaryOperation(AbstractInsnNode instruction, SourceValue value) {
            return switch (instruction) {
                case FieldInsnNode field -> of(Type.getType(field.desc), instruction);
                case AbstractInsnNode cast when cast.getOpcode() == Opcodes.CHECKCAST -> value;
                default -> super.unaryOperation(instruction, value).size == 2 ? LONG : SHORT;
            };
        }

        @Override
        public SourceValue binaryOperation(AbstractInsnNode instruction, SourceValue first, SourceValue second) {
            return instruction.getOpcode() == Opcodes.AALOAD ? new SourceValue(1, instruction)
                    : super.binaryOperation(instruction, first, second).size == 2 ? LONG : SHORT;
        }

        @Override
        public SourceValue naryOperation(AbstractInsnNode instruction, List<? extends SourceValue> values) {
            return switch (instruction) {
                case MethodInsnNode call -> of(Type.getReturnType(call.desc), instruction);
                case InvokeDynamicInsnNode _ -> new SourceValue(1, instruction);
                default -> SHORT;
            };
        }

        @Override
        public SourceValue merge(SourceValue first, SourceValue second) {
            return first == second ? first : super.merge(first, second);
        }

        private static SourceValue of(Type type, AbstractInsnNode instruction) {
            return isText(type) || type.getClassName().equals("java.lang.Object") ? new SourceValue(1, instruction)
                    : type.getSize() == 2 ? LONG : SHORT;
        }
    }
}
