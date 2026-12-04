package dev.michidk.voxvelo.fitnesslib.client.ui;

import dev.michidk.voxvelo.fitnesslib.client.FitnessRuntime;
import dev.michidk.voxvelo.fitnesslib.client.fitness.FitnessConfig;
import dev.michidk.voxvelo.fitnesslib.client.fitness.FitnessStatus;
import dev.michidk.voxvelo.fitnesslib.client.ftms.TrainerControlMode;
import dev.michidk.voxvelo.fitnesslib.client.ftms.TrainerLimits;
import java.util.Arrays;
import java.util.Locale;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** How the game talks to the connected trainer: resistance from the terrain, virtual gears and the physical bike. */
public class TrainerSettingsScreen extends SettingsScreen {
	private static final int WIDTH = SettingsList.WIDTH;

	private Component gearError;
	private String ratioText;
	private String startingText;
	private final FitnessRuntime ctx = FitnessRuntime.get();

	public TrainerSettingsScreen(Screen parent) {
		super(parent, Component.translatable("voxvelo_fitness_lib.trainer_settings.title"));
		this.ratioText = this.ctx.config.virtualGearRatios.stream().map(String::valueOf).collect(java.util.stream.Collectors.joining(", "));
		this.startingText = String.valueOf(this.ctx.config.virtualStartingGear);
	}

	@Override
	protected void addOptions() {
		this.rows.addRow(CycleButton.onOffBuilder(this.ctx.config.trainerDebugHudEnabled)
			.withTooltip(value -> Tips.of("voxvelo_fitness_lib.trainer.debug"))
			.create(0, 0, WIDTH, 20, Component.translatable("voxvelo_fitness_lib.trainer.debug"),
				(button, value) -> this.ctx.config.trainerDebugHudEnabled = value));
		this.rows.addText(() -> FitnessStatus.trainerStatus(this.ctx), STATUS);
		this.rows.addText((graphics, font, left, top) -> {});
		this.rows.addText((graphics, font, left, top) ->
			graphics.text(font, Component.translatable("voxvelo_fitness_lib.trainer_settings.resistance"), left, top + 2, HINT));
		this.rows.addRow(CycleButton.onOffBuilder(this.ctx.config.trainerResistanceEnabled)
				.withTooltip(value -> Tips.of("voxvelo_fitness_lib.config.resistance"))
				.create(0, 0, WIDTH, 20, Component.translatable("voxvelo_fitness_lib.config.resistance"), (button, value) -> this.ctx.config.trainerResistanceEnabled = value));
		this.rows.addRow(CycleButton.builder(TrainerControlMode::label, this.ctx.config.trainerControlMode)
			.withValues(TrainerControlMode.values())
			.withTooltip(value -> Tips.of("voxvelo_fitness_lib.config.control_mode"))
			.create(0, 0, WIDTH, 20, Component.translatable("voxvelo_fitness_lib.config.control_mode"),
				(button, value) -> this.ctx.config.trainerControlMode = value));
		this.rows.addText(() -> FitnessStatus.trainerControlStatus(this.ctx), STATUS, 5);
		this.rows.addRow(new ValueSlider(0, 0, WIDTH, TrainerLimits.MIN_INTENSITY, TrainerLimits.MAX_INTENSITY, 0.1, this.ctx.config.trainerResistanceIntensity,
				v -> Component.translatable("voxvelo_fitness_lib.config.intensity", Math.round(v * 100)), v -> this.ctx.config.trainerResistanceIntensity = v).tip("voxvelo_fitness_lib.config.intensity"));
		this.rows.addRow(new ValueSlider(0, 0, WIDTH, TrainerLimits.MIN_GRADE_SMOOTHING_S, TrainerLimits.MAX_GRADE_SMOOTHING_S, 0.25, this.ctx.config.trainerGradeSmoothingSeconds,
				v -> Component.translatable("voxvelo_fitness_lib.config.grade_smoothing", String.format(Locale.ROOT, "%.2f", v)),
				v -> this.ctx.config.trainerGradeSmoothingSeconds = v).tip("voxvelo_fitness_lib.config.grade_smoothing"));
		this.rows.addText((graphics, font, left, top) ->
			graphics.text(font, Component.translatable("voxvelo_fitness_lib.trainer_settings.gearing"), left, top + 2, HINT));
		this.rows.addRow(CycleButton.onOffBuilder(this.ctx.config.virtualShiftingEnabled)
			.withTooltip(value -> Tips.of("voxvelo_fitness_lib.config.virtual_shifting"))
			.create(0, 0, SettingsList.WIDTH, 20, Component.translatable("voxvelo_fitness_lib.config.virtual_shifting"),
				(button, value) -> this.ctx.config.virtualShiftingEnabled = value));
		this.rows.addText(() -> Component.translatable("voxvelo_fitness_lib.config.gear_ratios"), HINT);
		EditBox ratios = new EditBox(this.font, 0, 0, WIDTH, 20, Component.translatable("voxvelo_fitness_lib.config.gear_ratios"));
		ratios.setMaxLength(2048);
		ratios.setValue(this.ratioText);
		ratios.setResponder(text -> this.ratioText = text);
		ratios.setTooltip(Tips.of("voxvelo_fitness_lib.config.gear_ratios"));
		this.rows.addRow(ratios);
		this.rows.addText(() -> Component.translatable("voxvelo_fitness_lib.config.starting_gear"), HINT);
		EditBox starting = new EditBox(this.font, 0, 0, 150, 20, Component.translatable("voxvelo_fitness_lib.config.starting_gear"));
		starting.setMaxLength(3);
		starting.setValue(this.startingText);
		starting.setResponder(text -> this.startingText = text);
		this.rows.addRow(starting, Button.builder(Component.translatable("voxvelo_fitness_lib.config.apply_gears"), button -> {
			try {
				var parsed = Arrays.stream(ratios.getValue().split(",", -1)).map(String::trim).map(Double::valueOf).toList();
				int first = Integer.parseInt(starting.getValue().trim());
				FitnessConfig.validateGears(parsed, first);
				this.ctx.config.virtualGearRatios = parsed;
				this.ctx.config.virtualStartingGear = first;
				this.ctx.config.save();
				this.gearError = Component.translatable("voxvelo_fitness_lib.config.gears_applied");
			} catch (IllegalArgumentException e) {
				this.gearError = Component.translatable("voxvelo_fitness_lib.config.gears_invalid");
			}
		}).bounds(160, 0, 150, 20).build());
		this.rows.addText(() -> this.gearError, STATUS, 4);
		this.rows.addRow(new ValueSlider(0, 0, WIDTH, TrainerLimits.MIN_WHEEL_CIRCUMFERENCE_M, TrainerLimits.MAX_WHEEL_CIRCUMFERENCE_M, 0.05, this.ctx.config.trainerWheelCircumferenceM,
				v -> Component.translatable("voxvelo_fitness_lib.config.wheel_circumference", String.format(Locale.ROOT, "%.2f", v)),
				v -> this.ctx.config.trainerWheelCircumferenceM = v).tip("voxvelo_fitness_lib.config.wheel_circumference"));
	}

	@Override
	protected void save() {
		this.ctx.config.save();
	}
}
