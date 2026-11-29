package dev.michidk.voxvelo.fitnesslib.client.obc;

import com.google.gson.JsonObject;
import dev.michidk.voxvelo.fitnesslib.client.bluetooth.DeviceClient;
import dev.michidk.voxvelo.fitnesslib.client.fitness.FitnessConfig;
import dev.michidk.voxvelo.fitnesslib.client.trainerlink.TrainerLink;
import java.util.ArrayList;
import java.util.List;

/** Maps TrainerLink controller events into game controls and keeps the player's device preference. */
public final class ObcClient extends DeviceClient {
	private final ObcControls controls = new ObcControls();
	private boolean picker;
	private String remembered = "";
	public ObcClient(TrainerLink link) { super(link, 3); }
	public ObcControls controls() { return this.controls; }
	public boolean discoveryFailed() { return this.link.error(3) == 10; }
	public List<ObcDevice> discovered(FitnessConfig config) {
		List<ObcDevice> result = new ArrayList<>();
		for (JsonObject device : this.link.devices()) {
			if (!device.getAsJsonArray("roles").asList().stream().anyMatch(role -> role.getAsString().equals("controller"))) continue;
			String name = device.get("name").getAsString();
			if (device.get("transport").getAsString().equals("bluetooth")) {
				if (config.obcMode.bluetooth()) result.add(ObcDevice.bluetooth(device.get("id").getAsString(), name));
			} else if (config.obcMode.network()) result.add(new ObcDevice(device.get("key").getAsString(), name, ObcDevice.Transport.NETWORK, device.get("host").getAsString(), device.get("port").getAsInt()));
		}
		return result;
	}
	public void startDiscovery(FitnessConfig config) { this.picker = true; this.link.discovery(config.obcMode.network()); if (config.obcMode.bluetooth()) this.link.scan(20_000); }
	public void stopDiscovery() { this.picker = false; this.link.discovery(false); this.link.stopScan(); }
	public void rescan(FitnessConfig config) { stopDiscovery(); startDiscovery(config); }
	public boolean searching(FitnessConfig config) { return config.obcMode.network() && this.link.discovering() || config.obcMode.bluetooth() && this.link.scanning(); }
	public void connect(ObcDevice device) { this.controls.releaseAll(); this.link.select(3, json(device), true); this.remembered = null; }
	private static JsonObject json(ObcDevice device) {
		if (device.transport() == ObcDevice.Transport.BLUETOOTH) return TrainerLink.bluetooth(device.bluetoothAddress(), device.name());
		JsonObject json = new JsonObject(); json.addProperty("transport", "network"); json.addProperty("key", device.key()); json.addProperty("name", device.name()); json.addProperty("host", device.host()); json.addProperty("port", device.port()); return json;
	}
	public void tick(FitnessConfig config) {
		String key = config.obcPreferredKey;
		boolean allowed = key.startsWith("ble:") ? config.obcMode.bluetooth() : config.obcMode.network();
		String wanted = allowed && config.obcAutoConnect ? key : "";
		if (!wanted.equals(this.remembered)) {
			JsonObject device = null;
			if (wanted.startsWith("ble:")) device = TrainerLink.bluetooth(wanted.substring(4), config.obcPreferredName);
			else if (!wanted.isEmpty()) {
				int split = wanted.lastIndexOf(':');
				if (wanted.startsWith("tcp:")) {
					try { device = json(ObcDevice.manual(wanted.substring(4, split), Integer.parseInt(wanted.substring(split + 1)))); } catch (RuntimeException ignored) { }
				} else device = json(new ObcDevice(wanted, config.obcPreferredName, ObcDevice.Transport.NETWORK, "", 0));
			}
			this.link.select(3, device, false); this.remembered = wanted;
		}
		if (!allowed && this.link.state(3) != 0) this.disconnect();
		this.link.discovery(config.obcMode.network() && (this.picker || config.obcAutoConnect && key.startsWith("net:") && !isConnected()));
		if (!isConnected()) this.controls.releaseAll();
		double angle = this.link.value(96);
		this.controls.sample(this.link.value(88), Double.isFinite(angle) ? angle : null, this.link.value(104));
		for (JsonObject event : this.link.events()) {
			switch (event.get("type").getAsString()) {
				case "press" -> { if (isConnected()) this.controls.press(event.get("button").getAsInt()); }
				case "gear" -> { if (event.get("delta").getAsInt() != 0) this.controls.gear(event.get("gear").getAsInt(), 0); }
				default -> { }
			}
		}
	}
	@Override public void disconnect() { super.disconnect(); this.controls.releaseAll(); }
}
