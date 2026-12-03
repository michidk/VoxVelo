package dev.michidk.voxvelo.fitnesslib.client.velocore;

import static dev.velocore.ffi.VeloCoreNative.*;

import dev.velocore.ffi.VcEngineOptions;
import dev.velocore.ffi.VcRide;
import dev.velocore.ffi.VcSettings;
import dev.velocore.ffi.VcSnapshot;
import java.io.IOException;
import java.lang.foreign.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/** Java FFM binding to VeloCore ABI 4. Calls copy their input before returning. */
@SuppressWarnings("restricted")
public final class VeloCoreNative implements AutoCloseable {
	private static Path loadedLibrary;
	private MemorySegment engine = MemorySegment.NULL;

	public VeloCoreNative(boolean simulated) throws IOException {
		loadLibrary();
		if (vc_abi_version() != VC_ABI_VERSION() || vc_snapshot_size() != VcSnapshot.sizeof())
			throw new IOException("Incompatible VeloCore ABI or snapshot layout");
		try (Arena arena = Arena.ofConfined()) {
			MemorySegment options = VcEngineOptions.allocate(arena);
			check(vc_options_init(options, (int) VcEngineOptions.sizeof()));
			VcEngineOptions.flags(options, simulated ? VC_SIMULATED() : 0);
			MemorySegment owner = arena.allocate(ValueLayout.ADDRESS);
			check(vc_create(options, owner));
			this.engine = owner.get(ValueLayout.ADDRESS, 0);
		}
	}

	private static synchronized void loadLibrary() throws IOException {
		String override = System.getProperty("voxvelo.velocore.library", "");
		Path requested = override.isEmpty() ? null : Path.of(override).toRealPath();
		if (loadedLibrary != null) {
			if (requested != null && !loadedLibrary.equals(requested))
				throw new IOException("VeloCore is already loaded from " + loadedLibrary);
			return;
		}
		Path library = requested == null ? extract().toRealPath() : requested;
		System.load(library.toString());
		loadedLibrary = library;
	}

	private void check(int status) {
		if (status == VC_OK()) return;
		String message = "VeloCore: " + vc_status_message(status).getString(0) + " (" + status + ")";
		if (status == VC_INVALID_ARGUMENT()) throw new IllegalArgumentException(message);
		throw new IllegalStateException(message);
	}

	/** Allocate versioned ABI structures using generated layouts and the library's defaults. */
	public MemorySegment settings(Arena arena) {
		MemorySegment data = VcSettings.allocate(arena);
		check(vc_settings_init(data, (int) VcSettings.sizeof()));
		return data;
	}

	public MemorySegment ride(Arena arena) {
		MemorySegment data = VcRide.allocate(arena);
		check(vc_ride_init(data, (int) VcRide.sizeof()));
		return data;
	}

	private void requireOpen() {
		if (this.engine.equals(MemorySegment.NULL)) throw new IllegalStateException("VeloCore is closed");
	}

	/** Dispatches the mod's small command set through generated, typed native calls. */
	public synchronized void command(String name, Object... args) {
		requireOpen();
		int status = switch (name) {
			case "vc_scan" -> vc_scan(this.engine, (int) args[0]);
			case "vc_stop_scan" -> vc_stop_scan(this.engine);
			case "vc_disconnect" -> vc_disconnect(this.engine, (byte) args[0]);
			case "vc_network_discovery" -> vc_network_discovery(this.engine, (byte) args[0]);
			case "vc_set_settings" -> vc_set_settings(this.engine, (MemorySegment) args[0]);
			case "vc_set_ride" -> vc_set_ride(this.engine, (MemorySegment) args[0]);
			case "vc_set_workout_power" -> vc_set_workout_power(this.engine, (double) args[0]);
			case "vc_set_external_ratio" -> vc_set_external_ratio(this.engine, (double) args[0]);
			case "vc_shift" -> vc_shift(this.engine, (int) args[0]);
			case "vc_set_gear" -> vc_set_gear(this.engine, (int) args[0]);
			default -> throw new IllegalArgumentException("Unknown VeloCore command: " + name);
		};
		check(status);
	}

	public synchronized void device(String command, int role, String json) {
		requireOpen();
		try (Arena arena = Arena.ofConfined()) {
			MemorySegment device = json == null ? MemorySegment.NULL : arena.allocateFrom(json);
			int status = switch (command) {
				case "vc_connect" -> vc_connect(this.engine, (byte) role, device);
				case "vc_remember" -> vc_remember(this.engine, (byte) role, device);
				default -> throw new IllegalArgumentException("Unknown VeloCore device command: " + command);
			};
			check(status);
		}
	}

	public synchronized void gears(String json) {
		requireOpen();
		try (Arena arena = Arena.ofConfined()) {
			check(vc_set_gears_json(this.engine, arena.allocateFrom(json)));
		}
	}

	public synchronized void app(String version) {
		requireOpen();
		try (Arena arena = Arena.ofConfined()) {
			check(vc_set_app(this.engine, arena.allocateFrom("VoxVelo"), arena.allocateFrom(version)));
		}
	}

	/** Retries growing device lists. An event remains pending until its buffer fits. */
	public synchronized String json(String name) {
		requireOpen();
		try (Arena arena = Arena.ofConfined()) {
			long capacity = 4096;
			MemorySegment required = arena.allocate(ValueLayout.JAVA_LONG);
			for (int attempt = 0; attempt < 8; attempt++) {
				MemorySegment buffer = arena.allocate(capacity);
				int status = switch (name) {
					case "vc_devices" -> vc_devices(this.engine, buffer, capacity, required);
					case "vc_diagnostics" -> vc_diagnostics(this.engine, buffer, capacity, required);
					case "vc_next_event" -> vc_next_event(this.engine, buffer, capacity, required);
					default -> throw new IllegalArgumentException("Unknown VeloCore JSON query: " + name);
				};
				long needed = required.get(ValueLayout.JAVA_LONG, 0);
				if (status == VC_NO_EVENT()) return null;
				if (status == VC_OK()) return buffer.getString(0);
				if (status != VC_BUFFER_TOO_SMALL()) check(status);
				if (needed < 1 || needed > 4 * 1024 * 1024) throw new IllegalStateException("Invalid VeloCore JSON size: " + needed);
				capacity = needed;
			}
			throw new IllegalStateException("VeloCore device list kept growing");
		}
	}

	public synchronized byte[] snapshot() {
		requireOpen();
		try (Arena arena = Arena.ofConfined()) {
			MemorySegment out = VcSnapshot.allocate(arena);
			check(vc_snapshot_init(out, (int) VcSnapshot.sizeof()));
			check(vc_snapshot(this.engine, out));
			// Preserve the mod's telemetry view while keeping the ABI header in this binding.
			long payload = VcSnapshot.bluetooth$offset();
			return out.asSlice(payload, VcSnapshot.sizeof() - payload).toArray(ValueLayout.JAVA_BYTE);
		}
	}

	@Override
	public synchronized void close() {
		if (!this.engine.equals(MemorySegment.NULL)) {
			try (Arena arena = Arena.ofConfined()) {
				MemorySegment owner = arena.allocate(ValueLayout.ADDRESS);
				owner.set(ValueLayout.ADDRESS, 0, this.engine);
				int status = vc_destroy(owner);
				this.engine = owner.get(ValueLayout.ADDRESS, 0);
				check(status);
			}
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
