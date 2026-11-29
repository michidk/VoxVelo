package dev.michidk.voxvelo.fitnesslib.client.heartrate;
import dev.michidk.voxvelo.fitnesslib.client.bluetooth.DeviceClient;
import dev.michidk.voxvelo.fitnesslib.client.trainerlink.TrainerLink;
/** UI view of a role whose protocol and freshness are owned by TrainerLink. */
public final class HeartRateClient extends DeviceClient {
	public HeartRateClient(TrainerLink link) { super(link, 2); }
}
