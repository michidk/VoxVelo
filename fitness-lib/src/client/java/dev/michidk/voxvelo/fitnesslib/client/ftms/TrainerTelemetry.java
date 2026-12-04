package dev.michidk.voxvelo.fitnesslib.client.ftms;

import org.jspecify.annotations.Nullable;

/** Latest trainer values with the time they arrived. Immutable so it can be shared across threads. */
public record TrainerTelemetry(
	long receivedAtMillis,
	int powerWatts,
	@Nullable Double cadenceRpm,
	@Nullable Double speedKmh,
	@Nullable Integer resistanceLevel,
	@Nullable Integer heartRate
) {
	/** Trainers normally notify at 1 Hz or faster; silence for this long means the value is stale. */
	public static final long STALE_AFTER_MILLIS = 3_000;

	public boolean isFresh(long nowMillis) {
		return nowMillis - this.receivedAtMillis <= STALE_AFTER_MILLIS;
	}

}
