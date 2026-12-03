package dev.michidk.voxvelo.fitnesslib.client.velocore;

import java.io.IOException;
import java.lang.foreign.*;
import java.lang.invoke.MethodHandle;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** Java FFM binding to VeloCore ABI 3. Calls copy their input before returning. */
@SuppressWarnings("restricted")
public final class VeloCoreNative implements AutoCloseable {
	private final Map<String, MethodHandle> calls = new HashMap<>();
	private MemorySegment engine;

	public VeloCoreNative(boolean simulated) throws Throwable {
		String override = System.getProperty("voxvelo.velocore.library", "");
		SymbolLookup library = SymbolLookup.libraryLookup(override.isEmpty() ? extract() : Path.of(override), Arena.global());
		Linker linker = Linker.nativeLinker();
		bind(linker, library, "vc_abi_version", ValueLayout.JAVA_INT);
		bind(linker, library, "vc_snapshot_size", ValueLayout.JAVA_LONG);
		if ((int) call("vc_abi_version") != 3 || (long) call("vc_snapshot_size") != 128)
			throw new IOException("Incompatible VeloCore ABI or snapshot layout");
		bind(linker, library, "vc_create", ValueLayout.ADDRESS, ValueLayout.JAVA_INT);
		bind(linker, library, "vc_destroy", null, ValueLayout.ADDRESS);
		bind(linker, library, "vc_snapshot", null, ValueLayout.ADDRESS, ValueLayout.ADDRESS);
		for (String name : new String[] {"vc_devices", "vc_next_event", "vc_diagnostics"})
			bind(linker, library, name, ValueLayout.JAVA_LONG, ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.JAVA_LONG);
		for (String name : new String[] {"vc_connect", "vc_remember"})
			bind(linker, library, name, ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.JAVA_BYTE, ValueLayout.ADDRESS);
		bind(linker, library, "vc_disconnect", null, ValueLayout.ADDRESS, ValueLayout.JAVA_BYTE);
		bind(linker, library, "vc_network_discovery", null, ValueLayout.ADDRESS, ValueLayout.JAVA_BYTE);
		bind(linker, library, "vc_scan", null, ValueLayout.ADDRESS, ValueLayout.JAVA_INT);
		bind(linker, library, "vc_stop_scan", null, ValueLayout.ADDRESS);
		for (String name : new String[] {"vc_set_settings", "vc_set_ride"})
			bind(linker, library, name, null, ValueLayout.ADDRESS, ValueLayout.ADDRESS);
		bind(linker, library, "vc_set_gears", ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS);
		bind(linker, library, "vc_set_workout_power", ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.JAVA_DOUBLE);
		bind(linker, library, "vc_set_external_ratio", null, ValueLayout.ADDRESS, ValueLayout.JAVA_DOUBLE);
		bind(linker, library, "vc_shift", null, ValueLayout.ADDRESS, ValueLayout.JAVA_INT);
		bind(linker, library, "vc_set_app", ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS);
		this.engine = (MemorySegment) call("vc_create", simulated ? 1 : 0);
		if (this.engine.equals(MemorySegment.NULL)) throw new IOException("VeloCore could not start");
	}

	private void bind(Linker linker, SymbolLookup library, String name, MemoryLayout result, MemoryLayout... args) {
		this.calls.put(name, linker.downcallHandle(library.findOrThrow(name), result == null
			? FunctionDescriptor.ofVoid(args) : FunctionDescriptor.of(result, args)));
	}

	private Object call(String name, Object... args) {
		try { return this.calls.get(name).invokeWithArguments(args); }
		catch (Throwable e) { throw new IllegalStateException("VeloCore call failed: " + name, e); }
	}

	public void command(String name, Object... args) {
		if (this.engine.equals(MemorySegment.NULL)) return;
		Object[] all = new Object[args.length + 1];
		all[0] = this.engine;
		System.arraycopy(args, 0, all, 1, args.length);
		call(name, all);
	}

	public void device(String command, int role, String json) {
		try (Arena arena = Arena.ofConfined()) {
			int result = (int) call(command, this.engine, (byte) role, json == null ? MemorySegment.NULL : arena.allocateFrom(json));
			if (result != 0) throw new IllegalArgumentException("Invalid VeloCore device or role");
		}
	}

	public void gears(String json) {
		try (Arena arena = Arena.ofConfined()) {
			if ((int) call("vc_set_gears", this.engine, arena.allocateFrom(json)) != 0)
				throw new IllegalArgumentException("VeloCore rejected gear configuration");
		}
	}

	public void app(String version) {
		try (Arena arena = Arena.ofConfined()) {
			call("vc_set_app", this.engine, arena.allocateFrom("VoxVelo"), arena.allocateFrom(version));
		}
	}

	/** Retries when a device list grows between calls; an event remains pending until its buffer fits. */
	public String json(String name) {
		try (Arena arena = Arena.ofConfined()) {
			long capacity = 4096;
			for (int attempt = 0; attempt < 8; attempt++) {
				MemorySegment buffer = arena.allocate(capacity);
				long needed = (long) call(name, this.engine, buffer, capacity);
				if (needed == 0) return null;
				if (needed <= capacity) return buffer.getString(0);
				if (needed > 4 * 1024 * 1024) throw new IllegalStateException("VeloCore JSON exceeds 4 MiB");
				capacity = needed;
			}
			throw new IllegalStateException("VeloCore device list kept growing");
		}
	}

	public byte[] snapshot() {
		try (Arena arena = Arena.ofConfined()) {
			MemorySegment out = arena.allocate(128, 8);
			command("vc_snapshot", out);
			return out.toArray(ValueLayout.JAVA_BYTE);
		}
	}

	@Override
	public void close() {
		if (!this.engine.equals(MemorySegment.NULL)) {
			call("vc_destroy", this.engine);
			this.engine = MemorySegment.NULL;
		}
	}

	private static Path extract() throws IOException {
		String os = System.getProperty("os.name").toLowerCase(Locale.ROOT);
		String arch = System.getProperty("os.arch").toLowerCase(Locale.ROOT);
		String cpu = switch (arch) {
			case "amd64", "x86_64" -> "x86_64";
			case "aarch64", "arm64" -> "aarch64";
			default -> throw new IOException("Unsupported VeloCore architecture: " + arch);
		};
		String platform = os.contains("mac") ? "macos" : os.contains("win") ? "windows" : os.contains("linux") ? "linux" : "unsupported";
		String file = platform.equals("windows") ? "velocore.dll" : platform.equals("macos") ? "libvelocore.dylib" : "libvelocore.so";
		try (var input = VeloCoreNative.class.getResourceAsStream("/natives/" + platform + "-" + cpu + "/" + file)) {
			if (input == null) throw new IOException("No VeloCore library for " + platform + "-" + cpu);
			Path path = Files.createTempDirectory("voxvelo-velocore-").resolve(file);
			Files.copy(input, path);
			path.getParent().toFile().deleteOnExit();
			path.toFile().deleteOnExit();
			return path;
		}
	}
}
