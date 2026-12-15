package dev.glchd.mannequin;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import java.util.List;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

public final class MannequinCommands {
	private static final SuggestionProvider<CommandSourceStack> TARGETS = (ctx, b) ->
		SharedSuggestionProvider.suggest(List.of("all", "looking", "line"), b);
	private static final SuggestionProvider<CommandSourceStack> ACTIONS = (ctx, b) ->
		SharedSuggestionProvider.suggest(List.of("walk", "run", "back", "turn", "face", "swing", "block", "jump", "sneak", "stop"), b);
	private static final SuggestionProvider<CommandSourceStack> BEHAVIOR = (ctx, b) ->
		SharedSuggestionProvider.suggest(List.of("dummy", "combat"), b);

	private MannequinCommands() {
	}

	public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(
			Commands.literal("mannequin")
				.requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
				.then(Commands.literal("summon")
					.then(Commands.argument("target", StringArgumentType.word())
						.executes(c -> summon(c, "dummy", false))
						.then(Commands.argument("behavior", StringArgumentType.word()).suggests(BEHAVIOR)
							.executes(c -> summon(c, StringArgumentType.getString(c, "behavior"), false))
							.then(Commands.literal("netherite")
								.executes(c -> summon(c, StringArgumentType.getString(c, "behavior"), true))))))
				.then(Commands.literal("head")
					.then(Commands.argument("target", StringArgumentType.word())
						.executes(c -> {
							ServerPlayer player = c.getSource().getPlayerOrException();
							MannequinActions.giveHead(player, StringArgumentType.getString(c, "target"));
							return 1;
						})))
				.then(Commands.literal("clear")
					.executes(c -> {
						ServerPlayer player = c.getSource().getPlayerOrException();
						int n = MannequinActions.clearOwned(player);
						c.getSource().sendSuccess(() -> Component.literal("Removed " + n + " of your mannequins."), true);
						return n;
					}))
				.then(Commands.literal("line")
					.then(Commands.argument("count", IntegerArgumentType.integer(1, MannequinActions.MAX_FORMATION))
						.executes(c -> line(c, playerName(c), "dummy", false))
						.then(Commands.argument("name", StringArgumentType.word())
							.executes(c -> line(c, StringArgumentType.getString(c, "name"), "dummy", false))
							.then(Commands.argument("behavior", StringArgumentType.word()).suggests(BEHAVIOR)
								.executes(c -> line(c, StringArgumentType.getString(c, "name"), StringArgumentType.getString(c, "behavior"), false))
								.then(Commands.literal("netherite")
									.executes(c -> line(c, StringArgumentType.getString(c, "name"), StringArgumentType.getString(c, "behavior"), true)))))))
				.then(Commands.literal("grid")
					.then(Commands.argument("rows", IntegerArgumentType.integer(1, MannequinActions.MAX_FORMATION))
						.then(Commands.argument("cols", IntegerArgumentType.integer(1, MannequinActions.MAX_FORMATION))
							.executes(c -> grid(c, playerName(c), false))
							.then(Commands.argument("preset", StringArgumentType.word())
								.executes(c -> gridPreset(c, StringArgumentType.getString(c, "preset"), false))
								.then(Commands.literal("netherite")
									.executes(c -> gridPreset(c, StringArgumentType.getString(c, "preset"), true)))))))
				.then(doCommand())
		);
	}

	private static LiteralArgumentBuilder<CommandSourceStack> doCommand() {
		LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("do");
		root.then(doTarget(Commands.literal("all"), "all"));
		root.then(doTarget(Commands.literal("looking"), "looking"));
		root.then(doTarget(Commands.literal("line"), "line"));
		root.then(doTarget(Commands.argument("name", StringArgumentType.word()).suggests(TARGETS), null));
		return root;
	}

	private static com.mojang.brigadier.builder.ArgumentBuilder<CommandSourceStack, ?> doTarget(
		com.mojang.brigadier.builder.ArgumentBuilder<CommandSourceStack, ?> node,
		String fixed
	) {
		for (String verb : List.of("walk", "run", "back", "turn", "face", "swing", "block", "jump", "sneak", "stop")) {
			node.then(
				Commands.literal(verb)
					.executes(c -> doAction(c, fixed, verb, defaultAmount(verb), false))
					.then(Commands.argument("amount", DoubleArgumentType.doubleArg(-360, 500))
						.executes(c -> doAction(c, fixed, verb, DoubleArgumentType.getDouble(c, "amount"), false))
						.then(Commands.literal("loop")
							.executes(c -> doAction(c, fixed, verb, DoubleArgumentType.getDouble(c, "amount"), true))))
					.then(Commands.literal("loop")
						.executes(c -> doAction(c, fixed, verb, defaultAmount(verb), true)))
			);
		}
		return node;
	}

	private static int doAction(CommandContext<CommandSourceStack> c, String fixed, String verb, double amount, boolean loop) throws CommandSyntaxException {
		ServerPlayer player = c.getSource().getPlayerOrException();
		String target = fixed != null ? fixed : StringArgumentType.getString(c, "name");
		MannequinMotion.Step step = MannequinMotion.Step.parse(verb, amount);
		if (step == null) {
			c.getSource().sendFailure(Component.literal("Unknown action: " + verb));
			return 0;
		}
		MannequinMotion.play(player, target, loop, List.of(step));
		return 1;
	}

	private static double defaultAmount(String verb) {
		return switch (verb) {
			case "turn" -> 90;
			case "swing", "jump" -> 1;
			case "face", "stop", "block", "sneak" -> 0;
			default -> 10;
		};
	}

	private static int summon(CommandContext<CommandSourceStack> c, String behavior, boolean netherite) throws CommandSyntaxException {
		ServerPlayer player = c.getSource().getPlayerOrException();
		String target = StringArgumentType.getString(c, "target");
		Loadout loadout = new Loadout();
		if (netherite) {
			loadout.fillNetherite(player.level().registryAccess());
		}
		MannequinActions.summon(player, target, isCombat(behavior), true, false, true, loadout);
		return 1;
	}

	private static int line(CommandContext<CommandSourceStack> c, String name, String behavior, boolean netherite) throws CommandSyntaxException {
		ServerPlayer player = c.getSource().getPlayerOrException();
		int count = IntegerArgumentType.getInteger(c, "count");
		MannequinActions.commandLine(player, count, name, isCombat(behavior), netherite);
		return 1;
	}

	private static int grid(CommandContext<CommandSourceStack> c, String name, boolean netherite) throws CommandSyntaxException {
		ServerPlayer player = c.getSource().getPlayerOrException();
		MannequinActions.commandGrid(player, IntegerArgumentType.getInteger(c, "rows"), IntegerArgumentType.getInteger(c, "cols"), name, netherite);
		return 1;
	}

	private static int gridPreset(CommandContext<CommandSourceStack> c, String preset, boolean netherite) throws CommandSyntaxException {
		String name = "netherite".equalsIgnoreCase(preset) ? playerName(c) : preset;
		boolean neo = netherite || "netherite".equalsIgnoreCase(preset);
		return grid(c, name, neo);
	}

	private static String playerName(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
		return c.getSource().getPlayerOrException().getGameProfile().name();
	}

	private static boolean isCombat(String behavior) {
		return behavior != null && behavior.equalsIgnoreCase("combat");
	}
}
