package dev.michidk.voxvelo.fitnesslib.client.ftms;

import java.util.Locale;
import net.minecraft.network.chat.Component;

/** How virtual road power reaches the trainer. Structured workouts own control separately. */
public enum TrainerControlMode {
	SIM, ERG;

	public Component label() {
		return Component.translatable("voxvelo_fitness_lib.control_mode." + this.name().toLowerCase(Locale.ROOT));
	}
}
