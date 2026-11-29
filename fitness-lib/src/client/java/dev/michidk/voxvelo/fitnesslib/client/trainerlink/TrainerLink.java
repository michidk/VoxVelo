package dev.michidk.voxvelo.fitnesslib.client.trainerlink;

import com.google.gson.*;
import dev.michidk.voxvelo.fitnesslib.api.VehicleTelemetry;
import dev.michidk.voxvelo.fitnesslib.client.FitnessRuntime;
import dev.michidk.voxvelo.fitnesslib.client.fitness.FitnessConfig;
import java.lang.foreign.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;

/** Owns the native engine and samples its already filtered readings on the game thread. */
public final class TrainerLink implements AutoCloseable {
	private TrainerLinkNative nativeApi;
	private String reason = "";
	private ByteBuffer snapshot = ByteBuffer.allocate(128).order(ByteOrder.nativeOrder());
	private final JsonObject[] devices = new JsonObject[4];
	private final List<JsonObject> events = new ArrayList<>();
	private String settings = "";
	private String gears = "";

	public TrainerLink() {
		for (int offset : new int[] {40, 48, 56, 64, 96, 112, 120}) this.snapshot.putDouble(offset, Double.NaN);
		try {
			this.nativeApi = new TrainerLinkNative(Boolean.getBoolean("voxvelo.trainerlink.simulated"));
			this.nativeApi.app(FabricLoader.getInstance().getModContainer(FitnessRuntime.MOD_ID)
				.map(mod -> mod.getMetadata().getVersion().getFriendlyString()).orElse("0"));
		} catch (Throwable e) {
			if (this.nativeApi != null) this.nativeApi.close();
			this.nativeApi = null;
			this.reason = e.getMessage();
			FitnessRuntime.LOGGER.warn("TrainerLink unavailable", e);
		}
	}

	public void tick() {
		this.events.clear();
		if (this.nativeApi == null) return;
		this.snapshot = ByteBuffer.wrap(this.nativeApi.snapshot()).order(ByteOrder.nativeOrder());
		for (int i = 0; i < 256; i++) {
			String json = this.nativeApi.json("tl_next_event");
			if (json == null) break;
			JsonObject event = JsonParser.parseString(json).getAsJsonObject();
			if (event.get("type").getAsString().equals("bluetooth") && event.has("reason")) this.reason = event.get("reason").getAsString();
			this.events.add(event);
		}
	}

	public List<JsonObject> events() { return List.copyOf(this.events); }
	public double value(int offset) { return this.snapshot.getDouble(offset); }
	public int state(int role) { return Byte.toUnsignedInt(this.snapshot.get(4 + role * 8)); }
	public int error(int role) { return this.snapshot.getInt(8 + role * 8); }
	public boolean pairing(int role) { return this.snapshot.get(5 + role * 8) != 0; }
	public boolean available() { return this.nativeApi != null && this.snapshot.get(0) == 1; }
	public boolean scanning() { return this.snapshot.get(1) != 0; }
	public boolean discovering() { return this.snapshot.get(2) != 0; }
	public String reason() { return this.reason; }
	public JsonObject selected(int role) { return this.devices[role]; }
	public int gear() { return this.snapshot.getInt(72); }
	public void shift(int delta) { command("tl_shift", delta); }
	public Integer powerWatts() { double v = value(40); return Double.isFinite(v) ? (int) v : null; }
	public Integer heartRateBpm() { double v = value(64); return Double.isFinite(v) ? (int) v : null; }
	public void scan(long millis) { command("tl_scan", (int) millis); }
	public void stopScan() { command("tl_stop_scan"); }
	public void discovery(boolean enabled) { command("tl_network_discovery", (byte) (enabled ? 1 : 0)); }
	public void disconnect(int role) { command("tl_disconnect", (byte) role); }

	public void select(int role, JsonObject device, boolean connect) {
		this.devices[role] = device;
		if (this.nativeApi != null) this.nativeApi.device(connect ? "tl_connect" : "tl_remember", role, device == null ? null : device.toString());
	}

	public static JsonObject bluetooth(String id, String name) {
		JsonObject device = new JsonObject();
		device.addProperty("transport", "bluetooth"); device.addProperty("id", id); device.addProperty("name", name);
		return device;
	}

	public List<JsonObject> devices() {
		if (this.nativeApi == null) return List.of();
		List<JsonObject> result = new ArrayList<>();
		for (JsonElement device : JsonParser.parseString(this.nativeApi.json("tl_devices")).getAsJsonArray()) result.add(device.getAsJsonObject());
		return result;
	}

	public String diagnostics() { return this.nativeApi == null ? "null" : this.nativeApi.json("tl_diagnostics"); }

	public void settings(FitnessConfig config) {
		FitnessConfig.validateGears(config.virtualGearRatios, config.virtualStartingGear);
		JsonObject gears = new JsonObject();
		gears.add("ratios", new Gson().toJsonTree(config.virtualGearRatios));
		gears.addProperty("starting_gear", config.virtualStartingGear);
		String gearJson = gears.toString();
		if (this.nativeApi != null && !gearJson.equals(this.gears)) {
			this.nativeApi.gears(gearJson);
			this.gears = gearJson;
		}
		try (Arena arena = Arena.ofConfined()) {
			MemorySegment data = arena.allocate(32, 8);
			data.set(ValueLayout.JAVA_BYTE, 0, (byte) (config.trainerResistanceEnabled ? 1 : 0));
			data.set(ValueLayout.JAVA_BYTE, 1, (byte) (config.virtualShiftingEnabled ? 1 : 0));
			data.set(ValueLayout.JAVA_BYTE, 2, (byte) (config.autoConnectBluetooth || config.obcAutoConnect ? 1 : 0));
			data.set(ValueLayout.JAVA_BYTE, 3, (byte) config.trainerControlMode.ordinal());
			data.set(ValueLayout.JAVA_DOUBLE, 8, config.trainerResistanceIntensity);
			data.set(ValueLayout.JAVA_DOUBLE, 16, config.trainerGradeSmoothingSeconds);
			data.set(ValueLayout.JAVA_DOUBLE, 24, config.trainerWheelCircumferenceM);
			String key = java.util.Arrays.toString(data.toArray(ValueLayout.JAVA_BYTE));
			if (!key.equals(this.settings)) { command("tl_set_settings", data); this.settings = key; }
		}
	}

	public void ride(VehicleTelemetry vehicle) {
		if (vehicle == null) { command("tl_set_ride", MemorySegment.NULL); command("tl_set_external_ratio", 0.0); return; }
		try (Arena arena = Arena.ofConfined()) {
			MemorySegment data = arena.allocate(40, 8);
			double[] fields = {vehicle.gradient(), vehicle.rollingResistance(), vehicle.slopeScale(), vehicle.massKg(), vehicle.dragAreaM2()};
			for (int i = 0; i < fields.length; i++) data.set(ValueLayout.JAVA_DOUBLE, i * 8L, fields[i]);
			command("tl_set_external_ratio", vehicle.virtualGearRatio());
			command("tl_set_ride", data);
		}
	}

	private void command(String name, Object... args) { if (this.nativeApi != null) this.nativeApi.command(name, args); }
	@Override public void close() { if (this.nativeApi != null) { this.nativeApi.close(); this.nativeApi = null; } }
}
