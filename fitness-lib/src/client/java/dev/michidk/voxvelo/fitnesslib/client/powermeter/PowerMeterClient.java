package dev.michidk.voxvelo.fitnesslib.client.powermeter;
import dev.michidk.voxvelo.fitnesslib.client.bluetooth.DeviceClient;
import dev.michidk.voxvelo.fitnesslib.client.trainerlink.TrainerLink;
/** UI view of a role whose protocol and freshness are owned by TrainerLink. */
public final class PowerMeterClient extends DeviceClient {
	public PowerMeterClient(TrainerLink link) { super(link, 1); }
}
