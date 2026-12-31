import org.objectweb.asm.AnnotationVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Writes a mod jar for the delta checks. args: out  targets (string, csv)  value (class, csv)  accessWidener classes (csv)  own class.
 *  The mixin sits in a nested jar, the way a jar-in-jar library ships. */
public class DeltaJar {
    public static void main(String[] a) throws Exception {
        ClassWriter w = new ClassWriter(0);
        w.visit(Opcodes.V17, Opcodes.ACC_PUBLIC | Opcodes.ACC_ABSTRACT, "lads/mix/M", null, "java/lang/Object", null);
        AnnotationVisitor m = w.visitAnnotation("Lorg/spongepowered/asm/mixin/Mixin;", false);
        AnnotationVisitor v = m.visitArray("value");
        for (String s : a[2].split(",")) if (!s.isEmpty() && !s.equals("-")) v.visit(null, Type.getObjectType(s.replace('.', '/')));
        v.visitEnd();
        AnnotationVisitor t = m.visitArray("targets");
        for (String s : a[1].split(",")) if (!s.isEmpty() && !s.equals("-")) t.visit(null, s);
        t.visitEnd();
        m.visitEnd();
        w.visitEnd();
        ByteArrayOutputStream inner = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(inner)) {
            z.putNextEntry(new ZipEntry("lads/mix/M.class")); z.write(w.toByteArray()); z.closeEntry();
        }
        StringBuilder aw = new StringBuilder("accessWidener v2 named\n# comment\n");
        for (String s : a[3].split(",")) if (!s.isEmpty() && !s.equals("-")) aw.append("accessible method ").append(s.replace('.', '/')).append(" foo ()V\n");
        try (ZipOutputStream z = new ZipOutputStream(Files.newOutputStream(Paths.get(a[0])))) {
            z.putNextEntry(new ZipEntry("META-INF/jars/inner.jar")); z.write(inner.toByteArray()); z.closeEntry();
            z.putNextEntry(new ZipEntry("lads.accesswidener")); z.write(aw.toString().getBytes(StandardCharsets.UTF_8)); z.closeEntry();
            z.putNextEntry(new ZipEntry(a[4].replace('.', '/') + ".class")); z.write(new byte[] {1, 2, 3}); z.closeEntry();
        }
    }
}
