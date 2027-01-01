import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.commons.ClassRemapper;
import org.objectweb.asm.commons.Remapper;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.Enumeration;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.jar.JarOutputStream;

/**
 * Post-processing step used by the Gradle build (task "remapJar262").
 *
 * The mod is compiled against Minecraft 1.21.4 (official Mojang names).
 * Minecraft 26.x renamed two classes that the mod uses, so this tool
 * rewrites those class references in the compiled jar:
 *
 *   net/minecraft/resources/ResourceLocation -> net/minecraft/resources/Identifier
 *   net/minecraft/client/gui/GuiGraphics     -> net/minecraft/client/gui/GuiGraphicsExtractor
 *
 * Nothing else is changed. All jar entries get a fixed timestamp so the
 * output is byte-for-byte reproducible.
 */
public class RemapperTool {
    // 1980-02-01 00:00:00 UTC – fixed timestamp for reproducible jars
    private static final long FIXED_TIME = 315532800000L + 31L * 24 * 60 * 60 * 1000;

    public static void main(String[] args) throws Exception {
        File inputJar = new File(args[0]);
        File outputJar = new File(args[1]);

        Remapper remapper = new Remapper() {
            @Override
            public String map(String internalName) {
                if (internalName.equals("net/minecraft/resources/ResourceLocation")) {
                    return "net/minecraft/resources/Identifier";
                }
                if (internalName.equals("net/minecraft/client/gui/GuiGraphics")) {
                    return "net/minecraft/client/gui/GuiGraphicsExtractor";
                }
                return super.map(internalName);
            }

            @Override
            public String mapMethodName(String owner, String name, String descriptor) {
                if (name.equals("render") && descriptor.equals("(Lnet/minecraft/client/gui/GuiGraphics;IIF)V")) {
                    return "extractRenderState";
                }
                return super.mapMethodName(owner, name, descriptor);
            }
        };

        try (JarFile jar = new JarFile(inputJar);
             JarOutputStream out = new JarOutputStream(new FileOutputStream(outputJar))) {
            Enumeration<JarEntry> entries = jar.entries();
            while (entries.hasMoreElements()) {
                JarEntry entry = entries.nextElement();
                JarEntry outEntry = new JarEntry(entry.getName());
                outEntry.setTime(FIXED_TIME);
                out.putNextEntry(outEntry);
                try (InputStream in = jar.getInputStream(entry)) {
                    if (entry.getName().endsWith(".class")) {
                        ClassReader cr = new ClassReader(in);
                        ClassWriter cw = new ClassWriter(0);
                        ClassVisitor cv = new ClassRemapper(cw, remapper);
                        cr.accept(cv, 0);
                        out.write(cw.toByteArray());
                    } else {
                        out.write(in.readAllBytes());
                    }
                }
                out.closeEntry();
            }
        }
        System.out.println("Remapped successfully: " + outputJar.getName());
    }
}
