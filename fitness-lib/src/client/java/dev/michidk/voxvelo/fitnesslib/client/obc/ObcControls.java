package dev.michidk.voxvelo.fitnesslib.client.obc;
import java.util.ArrayList;
import java.util.List;
/** Queues native button presses for Minecraft menus and custom actions. Steering tuning belongs to the host. */
public final class ObcControls {
	private final List<Integer> menus = new ArrayList<>(), actions = new ArrayList<>();
	private double steering, brake;
	private Double angle;
	private int shifts, gear;
	public void sample(double steering, Double angle, double brake) { this.steering = steering; this.angle = angle; this.brake = brake; }
	public void press(int button) { var queue = button >= 0x10 && button <= 0x16 ? this.menus : this.actions; if (queue.size() < 64) queue.add(button); }
	public void gear(int gear, int delta) { if (delta == 0) this.gear = gear; else this.shifts += delta; }
	public void releaseAll() { this.menus.clear(); this.actions.clear(); this.steering = 0; this.brake = 0; this.angle = null; this.shifts = 0; this.gear = 0; }
	public List<Integer> consumeMenuPresses() { var result = List.copyOf(this.menus); this.menus.clear(); return result; }
	public List<Integer> consumeActionPresses() { var result = List.copyOf(this.actions); this.actions.clear(); return result; }
	public int consumeShifts() { int result = this.shifts; this.shifts = 0; return result; }
	public int consumeGearSet() { int result = this.gear; this.gear = 0; return result; }
	public double steering() { return this.steering; }
	public Double steeringAngleDegrees() { return this.angle; }
	public double brake() { return this.brake; }
	public static double smooth(double previous, double target, double factor) { return previous + (target - previous) * (Double.isFinite(factor) ? Math.clamp(factor, .05, 1) : 1); }
	public static double deadzone(double angle, double degrees) { return Double.isFinite(angle) && Math.abs(angle) >= (Double.isFinite(degrees) ? Math.clamp(degrees, 0, 30) : 5) ? angle : 0; }
	public static double scaledSteering(double value, double sensitivity, double limit) { return Double.isFinite(value) ? Math.clamp(value * (Double.isFinite(sensitivity) ? Math.clamp(sensitivity, .1, 3) : 1), -limit, limit) : 0; }
}
