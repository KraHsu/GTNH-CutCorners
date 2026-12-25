package cn.elytra.gtnh.cutcorners.mixinloader;

import com.github.wohaopa.GTNHModify.GTNHModifyMod;
import net.minecraft.launchwrapper.Launch;
import net.minecraft.util.IChatComponent;
import org.junit.jupiter.api.Test;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class MixinLoaderHardeningTest {

    @Test void devEnvironmentTesterHandlesNullAndNonBooleanBlackboard() {
        Map<String, Object> previous = Launch.blackboard;
        try {
            Launch.blackboard = null;
            assertFalse(DevelopmentEnvironmentTester.isDevEnvironment());

            Launch.blackboard = new HashMap<>();
            assertFalse(DevelopmentEnvironmentTester.isDevEnvironment());

            Launch.blackboard.put("fml.deobfuscatedEnvironment", Boolean.FALSE);
            assertFalse(DevelopmentEnvironmentTester.isDevEnvironment());

            Launch.blackboard.put("fml.deobfuscatedEnvironment", "true");
            assertFalse(DevelopmentEnvironmentTester.isDevEnvironment());

            Launch.blackboard.put("fml.deobfuscatedEnvironment", Boolean.TRUE);
            assertTrue(DevelopmentEnvironmentTester.isDevEnvironment());
        } finally {
            Launch.blackboard = previous;
        }
    }

    @Test void mixinRecorderAllowsRecordingAfterBuildWithoutNpe() {
        int before = CutCornersMixinRecorder.build().size();
        CutCornersMixinRecorder.notApplied("cn.elytra.gtnh.cutcorners.mixins.TestFirst", "first");
        List<IChatComponent> afterFirst = CutCornersMixinRecorder.build();
        assertEquals(before + 1, afterFirst.size());

        assertDoesNotThrow(() ->
            CutCornersMixinRecorder.notApplied("cn.elytra.gtnh.cutcorners.mixins.TestSecond", "second"));
        List<IChatComponent> afterSecond = CutCornersMixinRecorder.build();
        assertEquals(before + 2, afterSecond.size());
    }

    @Test void runtimeConfigMetadataAndVolatileFieldsStayIntactWithoutTriggeringIo() throws Exception {
        ClassLoader cl = MixinLoaderHardeningTest.class.getClassLoader();
        Class<?> cfg = Class.forName("cn.elytra.gtnh.cutcorners.config.RuntimeConfig", false, cl);

        Map<String, String> configAnnotation = readClassAnnotationStrings(
            cl,
            "cn/elytra/gtnh/cutcorners/config/RuntimeConfig.class",
            "Lcom/gtnewhorizon/gtnhlib/config/Config;");
        assertNotNull(configAnnotation, "@Config annotation must be present on RuntimeConfig");
        assertEquals(GTNHModifyMod.MOD_ID, configAnnotation.get("modid"));
        assertEquals("CutCornersRuntime", configAnnotation.get("filename"));

        String[] expectedFields = {
            "enabled", "multiplier", "gregTech", "furnaces",
            "railcraft", "mining", "pumping", "otherMachines", "recipeMapBlacklist"
        };
        for (String name : expectedFields) {
            Field field = cfg.getDeclaredField(name);
            assertTrue(Modifier.isStatic(field.getModifiers()), name + " should be static");
            assertTrue(Modifier.isVolatile(field.getModifiers()), name + " should be volatile");
        }
    }

    private static Map<String, String> readClassAnnotationStrings(
        ClassLoader cl, String resourcePath, String targetDescriptor) throws IOException {
        try (InputStream raw = cl.getResourceAsStream(resourcePath)) {
            assertNotNull(raw, "Missing compiled class resource: " + resourcePath);
            DataInputStream in = new DataInputStream(new BufferedInputStream(raw));
            assertEquals(0xCAFEBABE, in.readInt());
            skipFully(in, 4); // minor + major version

            int cpCount = in.readUnsignedShort();
            String[] utf8 = new String[cpCount];
            for (int i = 1; i < cpCount; i++) {
                int tag = in.readUnsignedByte();
                switch (tag) {
                    case 1 -> utf8[i] = in.readUTF();
                    case 3, 4, 9, 10, 11, 12, 17, 18 -> skipFully(in, 4);
                    case 5, 6 -> { skipFully(in, 8); i++; }
                    case 7, 8, 16, 19, 20 -> skipFully(in, 2);
                    case 15 -> skipFully(in, 3);
                    default -> throw new IOException("Unsupported constant pool tag: " + tag);
                }
            }

            skipFully(in, 6); // access_flags, this_class, super_class
            int interfacesCount = in.readUnsignedShort();
            skipFully(in, interfacesCount * 2);

            skipMembers(in); // fields
            skipMembers(in); // methods

            int attrsCount = in.readUnsignedShort();
            for (int i = 0; i < attrsCount; i++) {
                String attrName = utf8[in.readUnsignedShort()];
                int attrLen = in.readInt();
                if ("RuntimeVisibleAnnotations".equals(attrName)) {
                    int numAnnotations = in.readUnsignedShort();
                    for (int a = 0; a < numAnnotations; a++) {
                        String desc = utf8[in.readUnsignedShort()];
                        int numPairs = in.readUnsignedShort();
                        Map<String, String> values = targetDescriptor.equals(desc) ? new HashMap<>() : null;
                        for (int p = 0; p < numPairs; p++) {
                            String elemName = utf8[in.readUnsignedShort()];
                            int tag = in.readUnsignedByte();
                            if (values != null && tag == 's') {
                                values.put(elemName, utf8[in.readUnsignedShort()]);
                            } else {
                                skipElementValueBody(in, tag);
                            }
                        }
                        if (values != null) return values;
                    }
                    return null;
                } else {
                    skipFully(in, attrLen);
                }
            }
            return null;
        }
    }

    private static void skipMembers(DataInputStream in) throws IOException {
        int count = in.readUnsignedShort();
        for (int i = 0; i < count; i++) {
            skipFully(in, 6); // access, name, descriptor
            int attrs = in.readUnsignedShort();
            for (int a = 0; a < attrs; a++) {
                skipFully(in, 2); // attr name
                int len = in.readInt();
                skipFully(in, len);
            }
        }
    }

    private static void skipElementValueBody(DataInputStream in, int tag) throws IOException {
        switch (tag) {
            case 'B', 'C', 'D', 'F', 'I', 'J', 'S', 'Z', 's', 'c' -> skipFully(in, 2);
            case 'e' -> skipFully(in, 4);
            case '@' -> {
                skipFully(in, 2);
                int pairs = in.readUnsignedShort();
                for (int i = 0; i < pairs; i++) {
                    skipFully(in, 2);
                    skipElementValueBody(in, in.readUnsignedByte());
                }
            }
            case '[' -> {
                int len = in.readUnsignedShort();
                for (int i = 0; i < len; i++) {
                    skipElementValueBody(in, in.readUnsignedByte());
                }
            }
            default -> throw new IOException("Unsupported annotation value tag: " + (char) tag);
        }
    }

    private static void skipFully(DataInputStream in, int bytes) throws IOException {
        int remaining = bytes;
        while (remaining > 0) {
            int skipped = in.skipBytes(remaining);
            if (skipped <= 0) {
                in.readByte();
                remaining--;
            } else {
                remaining -= skipped;
            }
        }
    }
}
