package dev.glchd.fullchunkrender.mixin.sodium;

import dev.glchd.fullchunkrender.FcrConfig;
import dev.glchd.fullchunkrender.Stats;
import dev.glchd.fullchunkrender.sodium.SodiumBackend;
import dev.glchd.fullchunkrender.sodium.SodiumManagerAccess;
import net.caffeinemc.mods.sodium.client.render.chunk.RenderSection;
import net.caffeinemc.mods.sodium.client.render.chunk.RenderSectionManager;
import net.caffeinemc.mods.sodium.client.render.chunk.compile.estimation.UploadResourceBudget;
import net.caffeinemc.mods.sodium.client.render.chunk.compile.executor.ChunkJobCollector;
import net.caffeinemc.mods.sodium.client.render.chunk.storage.SectionStorage;
import net.caffeinemc.mods.sodium.client.render.viewport.Viewport;
import net.minecraft.client.multiplayer.ClientLevel;
import org.joml.Vector3dc;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = RenderSectionManager.class, remap = false)
public abstract class RenderSectionManagerMixin implements SodiumManagerAccess {
	@Shadow
	@Final
	private SectionStorage renderSections;
	@Shadow
	private Vector3dc cameraPosition;
	@Shadow
	@Final
	private ClientLevel level;

	@Shadow
	private void submitSectionTask(ChunkJobCollector collector, RenderSection section, UploadResourceBudget uploadBudget) {
	}

	@Override
	public SectionStorage fcr$sections() {
		return this.renderSections;
	}

	/** After Sodium submitted the work its culler found, submit pending builds of hidden sections in render distance. */
	@Inject(method = "submitSectionTasks", at = @At("TAIL"))
	private void fcr$buildHidden(ChunkJobCollector important, ChunkJobCollector semiImportant, ChunkJobCollector deferred, UploadResourceBudget budget,
			Viewport viewport, CallbackInfo ci) {
		if (!SodiumBackend.active() || deferred == important) {
			return; // "update immediately" frames block on every task: never add hidden work there
		}
		if (!SodiumBackend.prepare(this.renderSections, this.cameraPosition, this.level)) {
			return;
		}
		int max = FcrConfig.get().buildsPerFrame;
		int started = 0;
		while (started < max && deferred.hasBudgetRemaining() && budget.isAvailable()) {
			long node = SodiumBackend.nextCandidate();
			if (node == Long.MIN_VALUE) {
				break;
			}
			RenderSection s = this.renderSections.getConsistent(node);
			if (s == null || s.isDisposed() || (s.getPendingUpdate() & (SodiumBackend.REBUILD | SodiumBackend.INITIAL_BUILD)) == 0) {
				continue;
			}
			this.submitSectionTask(deferred, s, budget);
			started++;
		}
		Stats.extraBuilds += started;
	}
}
