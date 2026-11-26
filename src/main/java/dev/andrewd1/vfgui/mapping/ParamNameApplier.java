package dev.andrewd1.vfgui.mapping;

import net.fabricmc.mappingio.tree.MappingTree;
import org.objectweb.asm.AnnotationVisitor;
import org.objectweb.asm.Attribute;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.TypePath;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Applies parameter and local-variable names from mappings. Runs on the original (un-remapped) class.
 * <ul>
 *   <li>Renames matching LocalVariableTable entries.</li>
 *   <li>Renames (or adds) the MethodParameters attribute, which Vineflower uses when there is no
 *       debug info. Obfuscated code rarely has either, so this is what makes names show up.</li>
 * </ul>
 */
final class ParamNameApplier extends ClassVisitor {
    private final ArchiveRemapper remapper;
    private final int toId;
    private String owner;

    ParamNameApplier(ClassVisitor next, ArchiveRemapper remapper, int toId) {
        super(Opcodes.ASM9, next);
        this.remapper = remapper;
        this.toId = toId;
    }

    @Override
    public void visit(int version, int access, String name, String signature, String superName, String[] interfaces) {
        this.owner = name;
        super.visit(version, access, name, signature, superName, interfaces);
    }

    @Override
    public MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions) {
        MethodVisitor mv = super.visitMethod(access, name, descriptor, signature, exceptions);
        // Overrides inherit parameter names from the mapped declaration up the hierarchy.
        MappingTree.MethodMapping m = name.equals("<clinit>") ? null
                : name.equals("<init>") ? remapper.findMethodDirect(owner, name, descriptor) // constructors don't inherit
                : remapper.findMethod(owner, name, descriptor);
        if (m == null || (m.getArgs().isEmpty() && m.getVars().isEmpty())) return mv;

        Type[] args = Type.getArgumentTypes(descriptor);
        boolean isStatic = (access & Opcodes.ACC_STATIC) != 0;
        int[] slots = new int[args.length];
        int slot = isStatic ? 0 : 1;
        for (int i = 0; i < args.length; i++) {
            slots[i] = slot;
            slot += args[i].getSize();
        }
        Map<Integer, String> byLv = new HashMap<>();
        for (MappingTree.MethodArgMapping a : m.getArgs()) {
            String n = Mappings.blankToNull(a.getDstName(toId));
            if (n == null) continue;
            int lv = a.getLvIndex();
            if (lv < 0 && a.getArgPosition() >= 0 && a.getArgPosition() < args.length) lv = slots[a.getArgPosition()];
            if (lv >= 0) byLv.put(lv, n);
        }
        Map<Integer, String> varsByRow = new HashMap<>();
        Map<Integer, String> varsByLv = new HashMap<>();
        for (MappingTree.MethodVarMapping v : m.getVars()) {
            String n = Mappings.blankToNull(v.getDstName(toId));
            if (n == null) continue;
            if (v.getLvtRowIndex() >= 0) varsByRow.put(v.getLvtRowIndex(), n);
            else if (v.getLvIndex() >= 0 && v.getStartOpIdx() < 0) varsByLv.put(v.getLvIndex(), n);
        }
        if (byLv.isEmpty() && varsByRow.isEmpty() && varsByLv.isEmpty()) return mv;
        return new Names(mv, slots, slot, byLv, varsByRow, varsByLv);
    }

    private static final class Names extends MethodVisitor {
        private final int[] slots;
        private final int paramEnd;
        private final Map<Integer, String> byLv;
        private final Map<Integer, String> varsByRow;
        private final Map<Integer, String> varsByLv;
        private final List<Object[]> original = new ArrayList<>();
        private boolean flushed;
        private int lvtRow;

        Names(MethodVisitor mv, int[] slots, int paramEnd, Map<Integer, String> byLv,
              Map<Integer, String> varsByRow, Map<Integer, String> varsByLv) {
            super(Opcodes.ASM9, mv);
            this.slots = slots;
            this.paramEnd = paramEnd;
            this.byLv = byLv;
            this.varsByRow = varsByRow;
            this.varsByLv = varsByLv;
        }

        @Override
        public void visitParameter(String name, int access) {
            original.add(new Object[]{name, access});
        }

        private void flush() {
            if (flushed) return;
            flushed = true;
            if (!original.isEmpty()) {
                for (int i = 0; i < original.size(); i++) {
                    String mapped = i < slots.length ? byLv.get(slots[i]) : null;
                    super.visitParameter(mapped != null ? mapped : (String) original.get(i)[0], (Integer) original.get(i)[1]);
                }
            } else if (slots.length > 0 && hasAnyParam()) {
                for (int s : slots) {
                    String mapped = byLv.get(s);
                    super.visitParameter(mapped != null ? mapped : "var" + s, 0);
                }
            }
        }

        private boolean hasAnyParam() {
            for (int s : slots) if (byLv.containsKey(s)) return true;
            return false;
        }

        @Override
        public void visitLocalVariable(String name, String descriptor, String signature, Label start, Label end, int index) {
            String n = varsByRow.get(lvtRow++);
            if (n == null && index < paramEnd) n = byLv.get(index);
            if (n == null && index >= paramEnd) n = varsByLv.get(index);
            super.visitLocalVariable(n != null ? n : name, descriptor, signature, start, end, index);
        }

        // Everything that may follow visitParameter: emit the (renamed) parameters first.
        @Override
        public AnnotationVisitor visitAnnotationDefault() {
            flush();
            return super.visitAnnotationDefault();
        }

        @Override
        public AnnotationVisitor visitAnnotation(String descriptor, boolean visible) {
            flush();
            return super.visitAnnotation(descriptor, visible);
        }

        @Override
        public AnnotationVisitor visitTypeAnnotation(int typeRef, TypePath typePath, String descriptor, boolean visible) {
            flush();
            return super.visitTypeAnnotation(typeRef, typePath, descriptor, visible);
        }

        @Override
        public void visitAnnotableParameterCount(int parameterCount, boolean visible) {
            flush();
            super.visitAnnotableParameterCount(parameterCount, visible);
        }

        @Override
        public AnnotationVisitor visitParameterAnnotation(int parameter, String descriptor, boolean visible) {
            flush();
            return super.visitParameterAnnotation(parameter, descriptor, visible);
        }

        @Override
        public void visitAttribute(Attribute attribute) {
            flush();
            super.visitAttribute(attribute);
        }

        @Override
        public void visitCode() {
            flush();
            super.visitCode();
        }

        @Override
        public void visitEnd() {
            flush();
            super.visitEnd();
        }
    }
}
