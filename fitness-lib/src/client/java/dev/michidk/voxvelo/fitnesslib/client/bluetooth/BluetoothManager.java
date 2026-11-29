package dev.michidk.voxvelo.fitnesslib.client.bluetooth;
import dev.michidk.voxvelo.fitnesslib.client.trainerlink.TrainerLink;
/** Device-picker scan controls delegated to TrainerLink. */
public final class BluetoothManager {
	private final TrainerLink link;
	public BluetoothManager(TrainerLink link) { this.link = link; }
	public boolean isAvailable() { return this.link.available(); }
	public String unavailableReason() { return this.link.reason(); }
	public boolean isScanning() { return this.link.scanning(); }
	public void scan(long millis) { this.link.scan(millis); }
	public void stopScan() { this.link.stopScan(); }
}
