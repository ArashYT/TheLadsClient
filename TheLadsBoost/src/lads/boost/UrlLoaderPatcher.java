package lads.boost;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

/**
 * Knot's inner URL class loader (KnotClassLoader$DynamicURLClassLoader): reports each added URL and adds
 * <pre>
 * public URL findResource(String name) {
 *     URL u = ResIndex.find(this, name);
 *     if (u == null) return super.findResource(name);
 *     return u == ResIndex.NONE ? null : u;
 * }
 * </pre>
 * No COMPUTE_FRAMES: the frames are written by hand. Throws when the class is not what it expects.
 */
public final class UrlLoaderPatcher implements Opcodes {
    static final String IDX = "lads/boost/ResIndex";
    static final String SUPER = "java/net/URLClassLoader";
    static final String URL_T = "java/net/URL";
    static final String FIND_D = "(Ljava/lang/String;)Ljava/net/URL;";

    public static byte[] patch(byte[] in) {
        ClassReader cr = new ClassReader(in);
        if (!SUPER.equals(cr.getSuperName())) throw new IllegalStateException("DynamicURLClassLoader layout differs, not patched");
        boolean[] found = new boolean[2]; // addURL, own findResource
        ClassWriter cw = new ClassWriter(cr, ClassWriter.COMPUTE_MAXS);
        cr.accept(new ClassVisitor(ASM9, cw) {
            @Override public MethodVisitor visitMethod(int a, String n, String d, String s, String[] e) {
                MethodVisitor mv = super.visitMethod(a, n, d, s, e);
                if (n.equals("findResource") && d.equals(FIND_D)) found[1] = true;
                if (n.equals("addURL") && d.equals("(Ljava/net/URL;)V") && (a & ACC_STATIC) == 0) {
                    found[0] = true;
                    return new MethodVisitor(ASM9, mv) {
                        @Override public void visitCode() {
                            super.visitCode();
                            visitVarInsn(ALOAD, 0); visitVarInsn(ALOAD, 1);
                            visitMethodInsn(INVOKESTATIC, IDX, "added", "(Ljava/lang/Object;Ljava/net/URL;)V", false);
                        }
                    };
                }
                return mv;
            }
            @Override public void visitEnd() {
                if (found[0] && !found[1]) emit(cv);
                super.visitEnd();
            }
        }, 0);
        if (!found[0] || found[1]) throw new IllegalStateException("DynamicURLClassLoader layout differs, not patched");
        return cw.toByteArray();
    }

    private static void emit(ClassVisitor cv) {
        MethodVisitor m = cv.visitMethod(ACC_PUBLIC, "findResource", FIND_D, null, null);
        m.visitCode();
        m.visitVarInsn(ALOAD, 0); m.visitVarInsn(ALOAD, 1);
        m.visitMethodInsn(INVOKESTATIC, IDX, "find", "(Ljava/lang/Object;Ljava/lang/String;)Ljava/net/URL;", false);
        m.visitVarInsn(ASTORE, 2);
        m.visitVarInsn(ALOAD, 2);
        Label own = new Label(), give = new Label();
        m.visitJumpInsn(IFNONNULL, own);
        m.visitVarInsn(ALOAD, 0); m.visitVarInsn(ALOAD, 1);
        m.visitMethodInsn(INVOKESPECIAL, SUPER, "findResource", FIND_D, false);
        m.visitInsn(ARETURN);
        m.visitLabel(own);
        m.visitFrame(F_APPEND, 1, new Object[] {URL_T}, 0, null);
        m.visitVarInsn(ALOAD, 2);
        m.visitFieldInsn(GETSTATIC, IDX, "NONE", "Ljava/net/URL;");
        m.visitJumpInsn(IF_ACMPNE, give);
        m.visitInsn(ACONST_NULL); m.visitInsn(ARETURN);
        m.visitLabel(give);
        m.visitFrame(F_SAME, 0, null, 0, null);
        m.visitVarInsn(ALOAD, 2); m.visitInsn(ARETURN);
        m.visitMaxs(0, 0);
        m.visitEnd();
    }
}
