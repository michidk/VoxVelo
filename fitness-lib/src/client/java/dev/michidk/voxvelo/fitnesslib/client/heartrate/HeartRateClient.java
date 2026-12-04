package dev.michidk.voxvelo.fitnesslib.client.heartrate;
import dev.michidk.voxvelo.fitnesslib.client.bluetooth.DeviceClient;
import dev.michidk.voxvelo.fitnesslib.client.velocore.VeloCore;
/** UI view of a role whose protocol and freshness are owned by VeloCore. */
public final class HeartRateClient extends DeviceClient {
	public HeartRateClient(VeloCore link) { super(link, 2); }
}
