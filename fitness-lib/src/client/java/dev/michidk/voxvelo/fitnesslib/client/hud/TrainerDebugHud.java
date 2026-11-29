package dev.michidk.voxvelo.fitnesslib.client.hud;

import dev.michidk.voxvelo.fitnesslib.client.FitnessRuntime;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/** Shows requested road load, actual writes and confirmed FTMS replies separately. */
public final class TrainerDebugHud implements HudElement {
	private final FitnessRuntime ctx;

	public TrainerDebugHud(FitnessRuntime ctx) { this.ctx = ctx; }

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker) {
		Minecraft mc = Minecraft.getInstance();
		if (!this.ctx.config.trainerDebugHudEnabled || mc.player == null || mc.level == null) return;
		List<String> lines = new ArrayList<>();
		lines.add("Trainer debug | FTMS SIM (0x11)");
		lines.add(this.ctx.ftms.deviceName() + " | " + this.ctx.ftms.state());
		var vehicle = this.ctx.telemetry();
		lines.add("Resistance: " + (this.ctx.config.trainerResistanceEnabled ? "ON" : "OFF")
			+ " | riding: " + (vehicle != null ? "yes" : "no"));
		if (vehicle != null) {
			lines.add(format("Road: %+.2f%% | intensity %.2fx", vehicle.gradient() * 100, this.ctx.config.trainerResistanceIntensity));
			lines.add(format("Virtual gear: %.2f | range %s %.2f-%.2f | %s", vehicle.virtualGearRatio(), this.ctx.config.virtualGearRange,
				this.ctx.config.virtualGearRange.lowest, this.ctx.config.virtualGearRange.highest,
				this.ctx.config.virtualShiftingEnabled ? "ON" : "OFF"));
		}
		lines.add("TrainerLink: " + this.ctx.trainerLink.diagnostics());
		List<FormattedCharSequence> wrapped = new ArrayList<>();
		int width = Math.max(80, Math.min(330, graphics.guiWidth() - 20));
		for (String line : lines) wrapped.addAll(mc.font.split(Component.literal(line), width));
		int count = Math.min(wrapped.size(), Math.max(1, (graphics.guiHeight() - 20) / 10));
		graphics.fill(4, 4, width + 12, 12 + count * 10, 0xC0000000);
		for (int i = 0; i < count; i++) graphics.text(mc.font, wrapped.get(i), 8, 8 + i * 10, i == 0 ? 0xFFFFD060 : 0xFFFFFFFF);
	}

	private static String format(String pattern, Object... args) { return String.format(Locale.ROOT, pattern, args); }
}
