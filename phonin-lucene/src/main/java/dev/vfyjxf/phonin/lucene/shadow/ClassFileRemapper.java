package dev.vfyjxf.phonin.lucene.shadow;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Map;

/**
 * Pure-JDK, zero-dependency Java classfile constant-pool UTF-8 prefix remapper.
 *
 * <p>Rewrites internal package prefixes (such as {@code org/apache/lucene/} -> {@code
 * guideme/internal/shaded/lucene/}) directly inside {@code CONSTANT_Utf8} entries of a {@code
 * .class} file. Because bytecode instructions reference constant-pool <em>indices</em> rather than
 * byte offsets, rewriting {@code CONSTANT_Utf8} entries produces a 100% valid, native-speed JVM
 * classfile with zero ASM dependency and zero runtime reflection overhead.
 */
public final class ClassFileRemapper {

    private static final int MAGIC = 0xCAFEBABE;

    // Constant pool tags (JVMS §4.4)
    private static final int TAG_UTF8 = 1;
    private static final int TAG_INTEGER = 3;
    private static final int TAG_FLOAT = 4;
    private static final int TAG_LONG = 5;
    private static final int TAG_DOUBLE = 6;
    private static final int TAG_CLASS = 7;
    private static final int TAG_STRING = 8;
    private static final int TAG_FIELDREF = 9;
    private static final int TAG_METHODREF = 10;
    private static final int TAG_INTERFACE_METHODREF = 11;
    private static final int TAG_NAME_AND_TYPE = 12;
    private static final int TAG_METHOD_HANDLE = 15;
    private static final int TAG_METHOD_TYPE = 16;
    private static final int TAG_DYNAMIC = 17;
    private static final int TAG_INVOKE_DYNAMIC = 18;
    private static final int TAG_MODULE = 19;
    private static final int TAG_PACKAGE = 20;

    private ClassFileRemapper() {}

    /**
     * Remap all {@code CONSTANT_Utf8} occurrences of each {@code oldInternalPrefix ->
     * newInternalPrefix} pair in {@code classBytes}.
     */
    public static byte[] remap(byte[] classBytes, Map<String, String> prefixReplacements)
            throws IOException {
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(classBytes));
        ByteArrayOutputStream baos = new ByteArrayOutputStream(classBytes.length + 256);
        DataOutputStream out = new DataOutputStream(baos);

        int magic = in.readInt();
        if (magic != MAGIC) {
            throw new IOException("Invalid classfile magic: 0x" + Integer.toHexString(magic));
        }
        out.writeInt(magic);
        out.writeShort(in.readUnsignedShort()); // minor
        out.writeShort(in.readUnsignedShort()); // major

        int cpCount = in.readUnsignedShort();
        out.writeShort(cpCount);

        for (int i = 1; i < cpCount; i++) {
            int tag = in.readUnsignedByte();
            out.writeByte(tag);
            switch (tag) {
                case TAG_UTF8:
                    String original = in.readUTF();
                    String remapped = applyReplacements(original, prefixReplacements);
                    out.writeUTF(remapped);
                    break;
                case TAG_INTEGER:
                case TAG_FLOAT:
                case TAG_FIELDREF:
                case TAG_METHODREF:
                case TAG_INTERFACE_METHODREF:
                case TAG_NAME_AND_TYPE:
                case TAG_DYNAMIC:
                case TAG_INVOKE_DYNAMIC:
                    out.writeInt(in.readInt());
                    break;
                case TAG_LONG:
                case TAG_DOUBLE:
                    out.writeLong(in.readLong());
                    i++; // 8-byte constants occupy 2 constant-pool slots (JVMS §4.4.5)
                    break;
                case TAG_CLASS:
                case TAG_STRING:
                case TAG_METHOD_TYPE:
                case TAG_MODULE:
                case TAG_PACKAGE:
                    out.writeShort(in.readUnsignedShort());
                    break;
                case TAG_METHOD_HANDLE:
                    out.writeByte(in.readUnsignedByte());
                    out.writeShort(in.readUnsignedShort());
                    break;
                default:
                    throw new IOException("Unsupported constant-pool tag: " + tag);
            }
        }

        // Copy the remainder of the classfile verbatim (access flags, fields, methods, attributes).
        byte[] buf = new byte[4096];
        int read;
        while ((read = in.read(buf)) != -1) {
            out.write(buf, 0, read);
        }
        out.flush();
        return baos.toByteArray();
    }

    private static String applyReplacements(String utf, Map<String, String> replacements) {
        String cur = utf;
        for (Map.Entry<String, String> e : replacements.entrySet()) {
            String from = e.getKey();
            if (cur.contains(from)) {
                cur = cur.replace(from, e.getValue());
            }
        }
        return cur;
    }

    /**
     * Helper wrapper? No — DataOutputStream already has writeShort(int); keep clean helper.
     */
    private static void writeUnsignedShort(DataOutputStream out, int v) throws IOException {
        out.writeShort(v);
    }
}
