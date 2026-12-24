package dev.michidk.voxvelo.fitnesslib.client.ftms;
import dev.michidk.voxvelo.fitnesslib.client.FitnessRuntime;
import net.minecraft.client.Minecraft;
/** Passes game terrain to VeloCore, which owns smoothing, shifting and resistance pacing. */
public final class TrainerFeedback {
	private final FitnessRuntime ctx;
	public TrainerFeedback(FitnessRuntime ctx) { this.ctx = ctx; }
	public void tick(Minecraft client) { this.ctx.veloCore.settings(this.ctx.config); this.ctx.veloCore.ride(this.ctx.telemetry()); }
	public void neutral() { this.ctx.veloCore.ride(null); }
	public void shutdown() { this.neutral(); }
}
