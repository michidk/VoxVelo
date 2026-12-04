package dev.michidk.voxvelo.fitnesslib.client.powermeter;
import dev.michidk.voxvelo.fitnesslib.client.bluetooth.DeviceClient;
import dev.michidk.voxvelo.fitnesslib.client.velocore.VeloCore;
/** UI view of a role whose protocol and freshness are owned by VeloCore. */
public final class PowerMeterClient extends DeviceClient {
	public PowerMeterClient(VeloCore link) { super(link, 1); }
}
