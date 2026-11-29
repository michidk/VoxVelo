package dev.michidk.voxvelo.fitnesslib.client.ftms;
import dev.michidk.voxvelo.fitnesslib.client.FitnessRuntime;
import net.minecraft.client.Minecraft;
/** Passes game terrain to TrainerLink, which owns smoothing, shifting and resistance pacing. */
public final class TrainerFeedback {
	private final FitnessRuntime ctx;
	public TrainerFeedback(FitnessRuntime ctx) { this.ctx = ctx; }
	public void tick(Minecraft client) { this.ctx.trainerLink.settings(this.ctx.config); this.ctx.trainerLink.ride(this.ctx.telemetry()); }
	public void neutral() { this.ctx.trainerLink.ride(null); }
	public void shutdown() { this.neutral(); }
}
