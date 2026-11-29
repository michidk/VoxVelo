package dev.michidk.voxvelo.fitnesslib.client.trainerlink;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.function.BooleanSupplier;

/** Exercises Java FFM against the real native engine with simulated hardware. */
public final class TrainerLinkChecks {
	public static void main(String[] args) throws Throwable {
		checkConfiguration();
		try (TrainerLinkNative link = new TrainerLinkNative(true)) {
			link.app("verification");
			link.command("tl_scan", 20_000);
			await(() -> link.json("tl_devices").contains("trainer"), "simulated scan");
			link.device("tl_connect", 0, "{\"transport\":\"bluetooth\",\"id\":\"trainer\"}");
			link.device("tl_connect", 2, "{\"transport\":\"bluetooth\",\"id\":\"strap\"}");
			await(() -> snapshot(link).get(4) == 2 && snapshot(link).get(20) == 2, "trainer and strap connect");
			await(() -> snapshot(link).getDouble(48) == 90 && Double.isFinite(snapshot(link).getDouble(64)), "native measurement layout");
			require(snapshot(link).getDouble(40) > 0, "power crosses FFM");
			try (Arena arena = Arena.ofConfined()) {
				MemorySegment settings = arena.allocate(32, 8);
				settings.set(ValueLayout.JAVA_BYTE, 0, (byte) 1);
				settings.set(ValueLayout.JAVA_BYTE, 2, (byte) 1);
				settings.set(ValueLayout.JAVA_BYTE, 3, (byte) 0);
				settings.set(ValueLayout.JAVA_DOUBLE, 8, 1.0);
				settings.set(ValueLayout.JAVA_DOUBLE, 16, 0.0);
				settings.set(ValueLayout.JAVA_DOUBLE, 24, 2.1);
				link.command("tl_set_settings", settings);
				MemorySegment ride = arena.allocate(40, 8);
				double[] values = {.06, .004, 1, 85, .3};
				for (int i = 0; i < values.length; i++) ride.set(ValueLayout.JAVA_DOUBLE, i * 8L, values[i]);
				link.command("tl_set_ride", ride);
			}
			await(() -> Math.abs(snapshot(link).getDouble(120) - 6.0) < .01, "trainer acknowledges the six percent road grade");
			int before = snapshot(link).getInt(72);
			link.command("tl_shift", 1);
			await(() -> snapshot(link).getInt(72) == before + 1, "native virtual shift");
			boolean gearEvent = false;
			for (int i = 0; i < 256; i++) {
				String event = link.json("tl_next_event");
				if (event == null) break;
				gearEvent |= event.contains("\"type\":\"gear\"");
			}
			require(gearEvent, "gear event crosses FFM");
			link.command("tl_set_ride", MemorySegment.NULL);
			await(() -> snapshot(link).getDouble(120) == 0, "dismount returns trainer to flat road");
			link.gears("{\"ratios\":[0.8,1.3,2.0],\"starting_gear\":2}");
			await(() -> snapshot(link).getInt(72) == 2 && snapshot(link).getDouble(80) == 1.3, "custom gear configuration crosses FFM");
			try {
				link.gears("{\"ratios\":[2,1],\"starting_gear\":1}");
				throw new AssertionError("invalid gears must be rejected");
			} catch (IllegalArgumentException expected) {
				require(snapshot(link).getDouble(80) == 1.3, "rejected gears preserve the drivetrain");
			}
			try (Arena arena = Arena.ofConfined()) {
				MemorySegment settings = arena.allocate(32, 8);
				settings.set(ValueLayout.JAVA_BYTE, 0, (byte) 1);
				settings.set(ValueLayout.JAVA_BYTE, 1, (byte) 1);
				settings.set(ValueLayout.JAVA_BYTE, 3, (byte) 1);
				settings.set(ValueLayout.JAVA_DOUBLE, 8, 1.0);
				settings.set(ValueLayout.JAVA_DOUBLE, 24, 2.1);
				link.command("tl_set_settings", settings);
				MemorySegment ride = arena.allocate(40, 8);
				double[] values = {.03, .004, 1, 85, .3};
				for (int i = 0; i < values.length; i++) ride.set(ValueLayout.JAVA_DOUBLE, i * 8L, values[i]);
				link.command("tl_set_ride", ride);
			}
			await(() -> link.json("tl_diagnostics").contains("\"active_mode\":\"erg\""), "ERG requires native acknowledgement");
			link.command("tl_set_workout_power", 222.0);
			await(() -> link.json("tl_diagnostics").contains("\"acknowledged_power\":222"), "workout target crosses FFM");
			link.command("tl_set_workout_power", Double.NaN);
			await(() -> link.json("tl_diagnostics").contains("\"owner\":\"road\""), "clearing workout returns road ownership");
			link.command("tl_set_ride", MemorySegment.NULL);
			await(() -> link.json("tl_diagnostics").contains("\"acknowledged_power\":0"), "ERG dismount requests minimum load");
			link.command("tl_disconnect", (byte) 0);
			await(() -> snapshot(link).get(4) == 0 && Double.isNaN(snapshot(link).getDouble(40)), "disconnect clears stale power");
			Thread.sleep(300);
			require(snapshot(link).get(4) == 0, "deliberate disconnect stays disconnected");
		}
		System.out.println("TrainerLink Java/native integration checks passed.");
	}

	private static void checkConfiguration() {
		var defaults = dev.michidk.voxvelo.fitnesslib.client.fitness.FitnessConfig.fromJson("{}");
		require(defaults.trainerControlMode == dev.michidk.voxvelo.fitnesslib.client.ftms.TrainerControlMode.SIM, "SIM remains default");
		var legacy = dev.michidk.voxvelo.fitnesslib.client.fitness.FitnessConfig.fromJson("{\"virtualGearRange\":\"WIDE\"}");
		require(legacy.virtualGearRatios.size() == 12 && legacy.virtualGearRatios.getFirst() == .5, "legacy gear range migrates");
		String json = "{\"trainerControlMode\":\"ERG\",\"virtualGearRatios\":[0.8,1.3,2.0],\"virtualStartingGear\":2}";
		var config = dev.michidk.voxvelo.fitnesslib.client.fitness.FitnessConfig.fromJson(json);
		var copy = dev.michidk.voxvelo.fitnesslib.client.fitness.FitnessConfig.fromJson(new com.google.gson.Gson().toJson(config));
		require(copy.virtualStartingGear == 2 && copy.virtualGearRatios.equals(config.virtualGearRatios) && copy.trainerControlMode == config.trainerControlMode, "mode and gears survive persistence");
		try {
			dev.michidk.voxvelo.fitnesslib.client.fitness.FitnessConfig.fromJson("{\"virtualGearRatios\":[2,1],\"virtualStartingGear\":1}");
			throw new AssertionError("invalid persisted ratios must fail validation");
		} catch (IllegalArgumentException expected) { }
	}

	private static ByteBuffer snapshot(TrainerLinkNative link) { return ByteBuffer.wrap(link.snapshot()).order(ByteOrder.nativeOrder()); }
	private static void await(BooleanSupplier condition, String message) throws InterruptedException {
		long until = System.nanoTime() + 5_000_000_000L;
		while (!condition.getAsBoolean() && System.nanoTime() < until) Thread.sleep(20);
		require(condition.getAsBoolean(), message);
	}
	private static void require(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
}
