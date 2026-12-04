package dev.michidk.voxvelo.fitnesslib.client.velocore;

import com.google.gson.*;
import dev.michidk.voxvelo.fitnesslib.api.VehicleTelemetry;
import dev.michidk.voxvelo.fitnesslib.client.FitnessRuntime;
import dev.michidk.voxvelo.fitnesslib.client.fitness.FitnessConfig;
import dev.velocore.ffi.VcRide;
import dev.velocore.ffi.VcSettings;
import java.lang.foreign.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;

/** Owns the native engine and samples its already filtered readings on the game thread. */
public final class VeloCore implements AutoCloseable {
	private VeloCoreNative nativeApi;
	private String reason = "";
	private ByteBuffer snapshot = ByteBuffer.allocate(128).order(ByteOrder.nativeOrder());
	private final JsonObject[] devices = new JsonObject[4];
	private final List<JsonObject> events = new ArrayList<>();
	private String settings = "";
	private String gears = "";

	public VeloCore() {
		for (int offset : new int[] {40, 48, 56, 64, 96, 112, 120}) this.snapshot.putDouble(offset, Double.NaN);
		try {
			this.nativeApi = new VeloCoreNative(Boolean.getBoolean("voxvelo.velocore.simulated"));
			this.nativeApi.app(FabricLoader.getInstance().getModContainer(FitnessRuntime.MOD_ID)
				.map(mod -> mod.getMetadata().getVersion().getFriendlyString()).orElse("0"));
		} catch (Throwable e) {
			if (this.nativeApi != null) this.nativeApi.close();
			this.nativeApi = null;
			this.reason = e.getMessage();
			FitnessRuntime.LOGGER.warn("VeloCore unavailable", e);
		}
	}

	public void tick() {
		this.events.clear();
		if (this.nativeApi == null) return;
		this.snapshot = ByteBuffer.wrap(this.nativeApi.snapshot()).order(ByteOrder.nativeOrder());
		for (int i = 0; i < 256; i++) {
			String json = this.nativeApi.json("vc_next_event");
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
	public void shift(int delta) { command("vc_shift", delta); }
	public Integer powerWatts() { double v = value(40); return Double.isFinite(v) ? (int) v : null; }
	public Integer heartRateBpm() { double v = value(64); return Double.isFinite(v) ? (int) v : null; }
	public void scan(long millis) { command("vc_scan", (int) millis); }
	public void stopScan() { command("vc_stop_scan"); }
	public void discovery(boolean enabled) { command("vc_network_discovery", (byte) (enabled ? 1 : 0)); }
	public void disconnect(int role) { command("vc_disconnect", (byte) role); }

	public void select(int role, JsonObject device, boolean connect) {
		this.devices[role] = device;
		if (this.nativeApi != null) this.nativeApi.device(connect ? "vc_connect" : "vc_remember", role, device == null ? null : device.toString());
	}

	public static JsonObject bluetooth(String id, String name) {
		JsonObject device = new JsonObject();
		device.addProperty("transport", "bluetooth"); device.addProperty("id", id); device.addProperty("name", name);
		return device;
	}

	public List<JsonObject> devices() {
		if (this.nativeApi == null) return List.of();
		List<JsonObject> result = new ArrayList<>();
		for (JsonElement device : JsonParser.parseString(this.nativeApi.json("vc_devices")).getAsJsonArray()) result.add(device.getAsJsonObject());
		return result;
	}

	public String diagnostics() { return this.nativeApi == null ? "null" : this.nativeApi.json("vc_diagnostics"); }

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
		if (this.nativeApi == null) return;
		try (Arena arena = Arena.ofConfined()) {
			MemorySegment data = this.nativeApi.settings(arena);
			VcSettings.resistance_enabled(data, (byte) (config.trainerResistanceEnabled ? 1 : 0));
			VcSettings.virtual_shifting(data, (byte) (config.virtualShiftingEnabled ? 1 : 0));
			VcSettings.auto_reconnect(data, (byte) (config.autoConnectBluetooth || config.obcAutoConnect ? 1 : 0));
			VcSettings.control_mode(data, (byte) config.trainerControlMode.ordinal());
			VcSettings.intensity(data, config.trainerResistanceIntensity);
			VcSettings.grade_smoothing_s(data, config.trainerGradeSmoothingSeconds);
			VcSettings.wheel_circumference_m(data, config.trainerWheelCircumferenceM);
			String key = java.util.Arrays.toString(data.toArray(ValueLayout.JAVA_BYTE));
			if (!key.equals(this.settings)) { command("vc_set_settings", data); this.settings = key; }
		}
	}

	public void ride(VehicleTelemetry vehicle) {
		if (vehicle == null) { command("vc_set_ride", MemorySegment.NULL); command("vc_set_external_ratio", 0.0); return; }
		if (this.nativeApi == null) return;
		try (Arena arena = Arena.ofConfined()) {
			MemorySegment data = this.nativeApi.ride(arena);
			VcRide.gradient(data, vehicle.gradient());
			VcRide.rolling_resistance(data, vehicle.rollingResistance());
			VcRide.slope_scale(data, vehicle.slopeScale());
			VcRide.mass_kg(data, vehicle.massKg());
			VcRide.drag_area_m2(data, vehicle.dragAreaM2());
			command("vc_set_external_ratio", vehicle.virtualGearRatio());
			command("vc_set_ride", data);
		}
	}

	private void command(String name, Object... args) { if (this.nativeApi != null) this.nativeApi.command(name, args); }
	@Override public void close() { if (this.nativeApi != null) { this.nativeApi.close(); this.nativeApi = null; } }
}
