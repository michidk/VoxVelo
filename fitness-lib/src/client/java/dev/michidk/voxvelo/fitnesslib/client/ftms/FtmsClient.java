package dev.michidk.voxvelo.fitnesslib.client.ftms;
import dev.michidk.voxvelo.fitnesslib.client.bluetooth.DeviceClient;
import dev.michidk.voxvelo.fitnesslib.client.trainerlink.TrainerLink;
/** Compatibility view of the native engine's selected measurements for HUD and ride recording. */
public final class FtmsClient extends DeviceClient {
	public FtmsClient(TrainerLink link) { super(link, 0); }
	public TrainerTelemetry freshTelemetry() {
		double power = this.link.value(40), cadence = this.link.value(48), speed = this.link.value(56), heart = this.link.value(64);
		if (!Double.isFinite(power) && !Double.isFinite(cadence) && !Double.isFinite(heart)) return null;
		return new TrainerTelemetry(System.currentTimeMillis(), Double.isFinite(power) ? (int) power : 0,
			Double.isFinite(cadence) ? cadence : null, Double.isFinite(speed) ? speed : null, null,
			Double.isFinite(heart) ? (int) heart : null);
	}
}
