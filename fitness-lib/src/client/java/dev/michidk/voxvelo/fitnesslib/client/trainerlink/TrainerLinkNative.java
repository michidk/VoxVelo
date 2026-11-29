package dev.michidk.voxvelo.fitnesslib.client.trainerlink;

import java.io.IOException;
import java.lang.foreign.*;
import java.lang.invoke.MethodHandle;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** Java FFM binding to TrainerLink ABI 2. Calls copy their input before returning. */
@SuppressWarnings("restricted")
public final class TrainerLinkNative implements AutoCloseable {
	private final Map<String, MethodHandle> calls = new HashMap<>();
	private MemorySegment engine;

	public TrainerLinkNative(boolean simulated) throws Throwable {
		String override = System.getProperty("voxvelo.trainerlink.library", "");
		SymbolLookup library = SymbolLookup.libraryLookup(override.isEmpty() ? extract() : Path.of(override), Arena.global());
		Linker linker = Linker.nativeLinker();
		bind(linker, library, "tl_abi_version", ValueLayout.JAVA_INT);
		bind(linker, library, "tl_snapshot_size", ValueLayout.JAVA_LONG);
		if ((int) call("tl_abi_version") != 2 || (long) call("tl_snapshot_size") != 128)
			throw new IOException("Incompatible TrainerLink ABI or snapshot layout");
		bind(linker, library, "tl_create", ValueLayout.ADDRESS, ValueLayout.JAVA_INT);
		bind(linker, library, "tl_destroy", null, ValueLayout.ADDRESS);
		bind(linker, library, "tl_snapshot", null, ValueLayout.ADDRESS, ValueLayout.ADDRESS);
		for (String name : new String[] {"tl_devices", "tl_next_event", "tl_diagnostics"})
			bind(linker, library, name, ValueLayout.JAVA_LONG, ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.JAVA_LONG);
		for (String name : new String[] {"tl_connect", "tl_remember"})
			bind(linker, library, name, ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.JAVA_BYTE, ValueLayout.ADDRESS);
		bind(linker, library, "tl_disconnect", null, ValueLayout.ADDRESS, ValueLayout.JAVA_BYTE);
		bind(linker, library, "tl_network_discovery", null, ValueLayout.ADDRESS, ValueLayout.JAVA_BYTE);
		bind(linker, library, "tl_scan", null, ValueLayout.ADDRESS, ValueLayout.JAVA_INT);
		bind(linker, library, "tl_stop_scan", null, ValueLayout.ADDRESS);
		for (String name : new String[] {"tl_set_settings", "tl_set_ride"})
			bind(linker, library, name, null, ValueLayout.ADDRESS, ValueLayout.ADDRESS);
		bind(linker, library, "tl_set_gears", ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS);
		bind(linker, library, "tl_set_workout_power", ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.JAVA_DOUBLE);
		bind(linker, library, "tl_set_external_ratio", null, ValueLayout.ADDRESS, ValueLayout.JAVA_DOUBLE);
		bind(linker, library, "tl_shift", null, ValueLayout.ADDRESS, ValueLayout.JAVA_INT);
		bind(linker, library, "tl_set_app", ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS);
		this.engine = (MemorySegment) call("tl_create", simulated ? 1 : 0);
		if (this.engine.equals(MemorySegment.NULL)) throw new IOException("TrainerLink could not start");
	}

	private void bind(Linker linker, SymbolLookup library, String name, MemoryLayout result, MemoryLayout... args) {
		this.calls.put(name, linker.downcallHandle(library.findOrThrow(name), result == null
			? FunctionDescriptor.ofVoid(args) : FunctionDescriptor.of(result, args)));
	}

	private Object call(String name, Object... args) {
		try { return this.calls.get(name).invokeWithArguments(args); }
		catch (Throwable e) { throw new IllegalStateException("TrainerLink call failed: " + name, e); }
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
			if (result != 0) throw new IllegalArgumentException("Invalid TrainerLink device or role");
		}
	}

	public void gears(String json) {
		try (Arena arena = Arena.ofConfined()) {
			if ((int) call("tl_set_gears", this.engine, arena.allocateFrom(json)) != 0)
				throw new IllegalArgumentException("TrainerLink rejected gear configuration");
		}
	}

	public void app(String version) {
		try (Arena arena = Arena.ofConfined()) {
			call("tl_set_app", this.engine, arena.allocateFrom("VoxVelo"), arena.allocateFrom(version));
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
				if (needed > 4 * 1024 * 1024) throw new IllegalStateException("TrainerLink JSON exceeds 4 MiB");
				capacity = needed;
			}
			throw new IllegalStateException("TrainerLink device list kept growing");
		}
	}

	public byte[] snapshot() {
		try (Arena arena = Arena.ofConfined()) {
			MemorySegment out = arena.allocate(128, 8);
			command("tl_snapshot", out);
			return out.toArray(ValueLayout.JAVA_BYTE);
		}
	}

	@Override
	public void close() {
		if (!this.engine.equals(MemorySegment.NULL)) {
			call("tl_destroy", this.engine);
			this.engine = MemorySegment.NULL;
		}
	}

	private static Path extract() throws IOException {
		String os = System.getProperty("os.name").toLowerCase(Locale.ROOT);
		String arch = System.getProperty("os.arch").toLowerCase(Locale.ROOT);
		String cpu = switch (arch) {
			case "amd64", "x86_64" -> "x86_64";
			case "aarch64", "arm64" -> "aarch64";
			default -> throw new IOException("Unsupported TrainerLink architecture: " + arch);
		};
		String platform = os.contains("mac") ? "macos" : os.contains("win") ? "windows" : os.contains("linux") ? "linux" : "unsupported";
		String file = platform.equals("windows") ? "trainerlink.dll" : platform.equals("macos") ? "libtrainerlink.dylib" : "libtrainerlink.so";
		try (var input = TrainerLinkNative.class.getResourceAsStream("/natives/" + platform + "-" + cpu + "/" + file)) {
			if (input == null) throw new IOException("No TrainerLink library for " + platform + "-" + cpu);
			Path path = Files.createTempDirectory("voxvelo-trainerlink-").resolve(file);
			Files.copy(input, path);
			path.getParent().toFile().deleteOnExit();
			path.toFile().deleteOnExit();
			return path;
		}
	}
}
