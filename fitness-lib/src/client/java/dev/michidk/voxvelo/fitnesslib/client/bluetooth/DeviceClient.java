package dev.michidk.voxvelo.fitnesslib.client.bluetooth;

import dev.michidk.voxvelo.fitnesslib.client.trainerlink.TrainerLink;
import net.minecraft.network.chat.Component;

/** A game-thread view of one role owned by TrainerLink. */
public class DeviceClient {
	protected final TrainerLink link;
	protected final int role;
	public DeviceClient(TrainerLink link, int role) { this.link = link; this.role = role; }
	public ConnectionState state() { return ConnectionState.values()[this.link.state(this.role)]; }
	public boolean isConnected() { return this.state() == ConnectionState.CONNECTED; }
	public String deviceName() {
		var device = this.link.selected(this.role);
		return device == null ? "" : device.get("name").getAsString();
	}
	public Component message() {
		if (this.link.pairing(this.role)) return Component.translatable("voxvelo_fitness_lib.connection.pairing");
		int error = this.link.error(this.role);
		if (error == 0) return null;
		String key = switch (error) {
			case 2 -> "not_found"; case 3 -> "no_answer"; case 4 -> "refused"; case 5 -> "unknown_host";
			case 6 -> "pairing_stale"; case 7 -> "pairing_timeout"; case 8 -> "pairing_rejected";
			case 9 -> "pairing_failed"; case 10 -> "discovery_failed"; case 11 -> "authentication";
			case 12 -> "missing_service"; case 13 -> "lost"; case 14 -> "closed"; case 15 -> "unavailable";
			default -> "failed";
		};
		return Component.translatable("voxvelo_fitness_lib.trainerlink.error." + key);
	}
	public void disconnect() { this.link.disconnect(this.role); }
}
