package io.github.christianlinzatti.rundisabled.agent;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Turns {@code @Retention(RUNTIME)} of an annotation class file into {@code @Retention(CLASS)}.
 * <p>
 * Used for the copy of {@code org.junit.jupiter.api.Disabled} that Quarkus' {@code FacadeClassLoader}
 * loads into its private "peeking" class loader to decide whether a test class is disabled. With
 * {@code CLASS} retention that copy is invisible to reflection, so Quarkus never sees
 * {@code @Disabled} and loads the test class with the {@code QuarkusClassLoader}. The real
 * {@code @Disabled} used by JUnit is not changed.
 * <p>
 * Only the constant pool is touched: the UTF-8 constant {@code RUNTIME} is replaced by
 * {@code CLASS}. Class files contain no absolute offsets, so entries may change their length.
 */
public final class AnnotationRetentionRewriter {

	private static final String RETENTION_DESCRIPTOR = "Ljava/lang/annotation/Retention;";

	private AnnotationRetentionRewriter() {
	}

	/**
	 * @return the changed class file, or {@code null} if it does not have to / cannot be changed
	 */
	public static byte[] runtimeToClassRetention(byte[] classFile) {
		try {
			DataInputStream in = new DataInputStream(new java.io.ByteArrayInputStream(classFile));
			ByteArrayOutputStream buffer = new ByteArrayOutputStream(classFile.length);
			DataOutputStream out = new DataOutputStream(buffer);

			int magic = in.readInt();
			if (magic != 0xCAFEBABE) {
				return null;
			}
			out.writeInt(magic);
			out.writeShort(in.readUnsignedShort()); // minor
			out.writeShort(in.readUnsignedShort()); // major
			int count = in.readUnsignedShort();
			out.writeShort(count);

			boolean hasRetention = false;
			boolean replaced = false;
			for (int i = 1; i < count; i++) {
				int tag = in.readUnsignedByte();
				out.writeByte(tag);
				switch (tag) {
				case 1: { // Utf8
					int length = in.readUnsignedShort();
					byte[] bytes = new byte[length];
					in.readFully(bytes);
					String value = new String(bytes, StandardCharsets.UTF_8);
					if (RETENTION_DESCRIPTOR.equals(value)) {
						hasRetention = true;
					}
					if ("RUNTIME".equals(value)) {
						bytes = "CLASS".getBytes(StandardCharsets.UTF_8);
						replaced = true;
					}
					out.writeShort(bytes.length);
					out.write(bytes);
					break;
				}
				case 7: case 8: case 16: case 19: case 20: // Class, String, MethodType, Module, Package
					out.writeShort(in.readUnsignedShort());
					break;
				case 15: // MethodHandle
					out.writeByte(in.readUnsignedByte());
					out.writeShort(in.readUnsignedShort());
					break;
				case 3: case 4: case 9: case 10: case 11: case 12: case 17: case 18: // 4 bytes
					out.writeInt(in.readInt());
					break;
				case 5: case 6: // Long, Double: 8 bytes, two slots
					out.writeLong(in.readLong());
					i++;
					break;
				default:
					return null; // unknown constant - leave the class alone
				}
			}
			if (!hasRetention || !replaced) {
				return null;
			}
			// rest of the class file unchanged
			byte[] rest = in.readAllBytes();
			out.write(rest);
			out.flush();
			return buffer.toByteArray();
		} catch (IOException | RuntimeException e) {
			return null;
		}
	}
}
