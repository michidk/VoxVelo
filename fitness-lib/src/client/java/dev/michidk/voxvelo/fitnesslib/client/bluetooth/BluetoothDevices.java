package dev.michidk.voxvelo.fitnesslib.client.bluetooth;

import com.google.gson.JsonObject;
import dev.michidk.voxvelo.fitnesslib.client.fitness.FitnessConfig;
import dev.michidk.voxvelo.fitnesslib.client.trainerlink.TrainerLink;
import java.util.*;

/** Stores picker preferences; TrainerLink owns connections for the selected roles. */
public final class BluetoothDevices {
	public enum Capability {
		TRAINER("trainer", "00001826-0000-1000-8000-00805f9b34fb", 0xFF80BFFF),
		POWER("power_meter", "00001818-0000-1000-8000-00805f9b34fb", 0xFFFFD878),
		HEART("heart_rate", "0000180d-0000-1000-8000-00805f9b34fb", 0xFFFF8C9C);
		public final String key;
		public final String service;
		public final int color;
		Capability(String key, String service, int color) { this.key = key; this.service = service; this.color = color; }
	}

	/** A saved picker entry; its status aggregates the native roles selected on it. */
	public final class Device extends DeviceClient {
		private final BluetoothDevice descriptor;
		private Device(BluetoothDevice descriptor) { super(BluetoothDevices.this.link, 0); this.descriptor = descriptor; }
		public BluetoothDevice descriptor() { return this.descriptor; }
		public List<Capability> capabilities() { return Arrays.stream(Capability.values()).filter(c -> this.descriptor.advertises(c.service)).toList(); }
		public void connect() {
			boolean selected = false;
			for (Capability c : capabilities()) {
				if (preferredId(c).isEmpty() || preferredId(c).equals(this.descriptor.id())) {
					choose(this, c); selected = true;
				}
			}
			if (!selected && !capabilities().isEmpty()) choose(this, capabilities().getFirst());
		}
		@Override public ConnectionState state() {
			ConnectionState state = ConnectionState.DISCONNECTED;
			for (Capability c : capabilities()) if (selected(this, c)) {
				ConnectionState current = client(c).state();
				if (current == ConnectionState.CONNECTED) return current;
				if (current == ConnectionState.CONNECTING) state = current;
			}
			return state;
		}
		@Override public String deviceName() { return this.descriptor.displayName(); }
		@Override public net.minecraft.network.chat.Component message() {
			for (Capability c : capabilities()) if (selected(this, c) && client(c).message() != null) return client(c).message();
			return null;
		}
	}

	private final TrainerLink link;
	private final FitnessConfig config;
	private final DeviceClient[] clients;
	private final Map<String, Device> saved = new LinkedHashMap<>();
	private final Set<String> hidden = new HashSet<>();
	private final String[] remembered = new String[3];
	public BluetoothDevices(TrainerLink link, FitnessConfig config, DeviceClient... clients) {
		this.link = link; this.config = config; this.clients = clients;
		for (BluetoothDevice device : config.bluetoothDevices) this.saved.put(device.id(), new Device(device));
		for (Capability c : Capability.values()) {
			String id = preferredId(c);
			if (!id.isEmpty()) {
				BluetoothDevice old = this.saved.containsKey(id) ? this.saved.get(id).descriptor : new BluetoothDevice(id, preferredName(c), 0, Set.of());
				Set<String> services = new HashSet<>(old.advertisedServices()); services.add(c.service);
				this.saved.put(id, new Device(new BluetoothDevice(id, old.name(), old.rssi(), Set.copyOf(services))));
			}
		}
	}
	public List<Device> saved() { return List.copyOf(this.saved.values()); }
	public Device attempt(String id) { return this.saved.get(id); }
	public DeviceClient client(Capability c) { return this.clients[c.ordinal()]; }
	public String selectedId(Capability c) { return preferredId(c); }
	public String preferredId(Capability c) { return switch(c) {
		case TRAINER -> this.config.preferredTrainerId; case POWER -> this.config.preferredPowerMeterId; case HEART -> this.config.preferredHeartRateId;
	}; }
	private String preferredName(Capability c) { return switch(c) {
		case TRAINER -> this.config.preferredTrainerName; case POWER -> this.config.preferredPowerMeterName; case HEART -> this.config.preferredHeartRateName;
	}; }
	private void store(Capability c, String id, String name) {
		switch(c) {
			case TRAINER -> { this.config.preferredTrainerId = id; this.config.preferredTrainerName = name; }
			case POWER -> { this.config.preferredPowerMeterId = id; this.config.preferredPowerMeterName = name; }
			case HEART -> { this.config.preferredHeartRateId = id; this.config.preferredHeartRateName = name; }
		}
	}
	public boolean selected(Device device, Capability c) { return device.descriptor.id().equals(preferredId(c)); }
	private void choose(Device device, Capability c) {
		store(c, device.descriptor.id(), device.descriptor.displayName());
		this.link.select(c.ordinal(), TrainerLink.bluetooth(device.descriptor.id(), device.descriptor.displayName()), true);
		this.remembered[c.ordinal()] = null;
		save();
	}
	public void select(Device device, Capability c) {
		if (selected(device, c) && client(c).isConnected()) {
			this.link.disconnect(c.ordinal()); this.link.select(c.ordinal(), null, false); store(c, "", ""); save();
		} else choose(device, c);
	}
	public void connect(BluetoothDevice descriptor) {
		this.hidden.remove(descriptor.id());
		this.saved.computeIfAbsent(descriptor.id(), ignored -> new Device(descriptor)).connect(); save();
	}
	public void disconnect(Device device) { for (Capability c : Capability.values()) if (selected(device, c)) this.link.disconnect(c.ordinal()); }
	public void forget(Device device) {
		disconnect(device);
		for (Capability c : Capability.values()) if (selected(device, c)) { store(c, "", ""); this.link.select(c.ordinal(), null, false); }
		this.saved.remove(device.descriptor.id()); this.hidden.add(device.descriptor.id()); save();
	}
	public List<BluetoothDevice> nearby() {
		List<BluetoothDevice> result = new ArrayList<>();
		for (JsonObject device : this.link.devices()) {
			if (!device.get("transport").getAsString().equals("bluetooth")) continue;
			Set<String> services = new HashSet<>();
			for (var role : device.getAsJsonArray("roles")) for (Capability c : Capability.values()) if (c.key.equals(role.getAsString())) services.add(c.service);
			String id = device.get("id").getAsString();
			if (!services.isEmpty() && !this.saved.containsKey(id) && !this.hidden.contains(id)) result.add(new BluetoothDevice(id, device.get("name").getAsString(), device.get("rssi").getAsInt(), Set.copyOf(services)));
		}
		return result;
	}
	public void scan() { this.hidden.clear(); this.link.scan(20_000); }
	public void tick() {
		for (Capability c : Capability.values()) {
			String id = this.config.autoConnectBluetooth ? preferredId(c) : "";
			if (!id.equals(this.remembered[c.ordinal()])) {
				this.link.select(c.ordinal(), id.isEmpty() ? null : TrainerLink.bluetooth(id, preferredName(c)), false);
				this.remembered[c.ordinal()] = id;
			}
		}
	}
	private void save() { this.config.bluetoothDevices = new ArrayList<>(saved().stream().map(Device::descriptor).toList()); this.config.save(); }
}
