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
				settings.set(ValueLayout.JAVA_BYTE, 3, (byte) 1);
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
			link.command("tl_disconnect", (byte) 0);
			await(() -> snapshot(link).get(4) == 0 && Double.isNaN(snapshot(link).getDouble(40)), "disconnect clears stale power");
			Thread.sleep(300);
			require(snapshot(link).get(4) == 0, "deliberate disconnect stays disconnected");
		}
		System.out.println("TrainerLink Java/native integration checks passed.");
	}

	private static ByteBuffer snapshot(TrainerLinkNative link) { return ByteBuffer.wrap(link.snapshot()).order(ByteOrder.nativeOrder()); }
	private static void await(BooleanSupplier condition, String message) throws InterruptedException {
		long until = System.nanoTime() + 5_000_000_000L;
		while (!condition.getAsBoolean() && System.nanoTime() < until) Thread.sleep(20);
		require(condition.getAsBoolean(), message);
	}
	private static void require(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
}
