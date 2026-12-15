package dev.glchd.mannequin;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import java.util.List;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.suggestions.SuggestionContext;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

public final class MannequinCommands {
	private static final SuggestionProvider<CommandSourceStack> TARGETS = net.minecraft.commands.suggestions.SuggestLiteralString.suggestLiteral("all", "looking", "line");
	private static final SuggestionProvider<CommandSourceStack> ACTIONS = net.minecraft.commands.suggestions.SuggestLiteralString.suggestLiteral("walk", "run", "back", "turn", "face", "swing", "block", "jump", "sneak", "stop");
	private static final SuggestionProvider<CommandSourceStack> BEHAVIOR = net.minecraft.commands.suggestions.SuggestLiteralString.suggestLiteral("dummy", "combat");

	private MannequinCommands() {
	}

	public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(
			Commands.literal("mannequin")
				.requires(Commands.hasPermission(new net.minecraft.server.permissions.PermissionCheck.Require(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER)))
				.then(Commands.literal("summon")
					.then(Commands.argument("target", net.minecraft.commands.arguments.StringArgument.word())
						.executes(c -> summon(c, "dummy", false))
						.then(Commands.argument("behavior", net.minecraft.commands.arguments.StringArgument.word()).suggests(BEHAVIOR)
							.executes(c -> summon(c, net.minecraft.commands.arguments.StringArgument.getString(c, "behavior"), false))
							.then(Commands.literal("netherite")
								.executes(c -> summon(c, net.minecraft.commands.arguments.StringArgument.getString(c, "behavior"), true))))))
				.then(Commands.literal("head")
					.then(Commands.argument("target", net.minecraft.commands.arguments.StringArgument.word())
						.executes(c -> {
							ServerPlayer player = c.getSource().getPlayerOrException();
							MannequinActions.giveHead(player, net.minecraft.commands.arguments.StringArgument.getString(c, "target"));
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
					.then(Commands.argument("count", net.minecraft.commands.arguments.IntegerArgument.integer(1, MannequinActions.MAX_FORMATION))
						.executes(c -> line(c, playerName(c), "dummy", false))
						.then(Commands.argument("name", net.minecraft.commands.arguments.StringArgument.word())
							.executes(c -> line(c, net.minecraft.commands.arguments.StringArgument.getString(c, "name"), "dummy", false))
							.then(Commands.argument("behavior", net.minecraft.commands.arguments.StringArgument.word()).suggests(BEHAVIOR)
								.executes(c -> line(c, net.minecraft.commands.arguments.StringArgument.getString(c, "name"), net.minecraft.commands.arguments.StringArgument.getString(c, "behavior"), false))
								.then(Commands.literal("netherite")
									.executes(c -> line(c, net.minecraft.commands.arguments.StringArgument.getString(c, "name"), net.minecraft.commands.arguments.StringArgument.getString(c, "behavior"), true)))))))
				.then(Commands.literal("grid")
					.then(Commands.argument("rows", net.minecraft.commands.arguments.IntegerArgument.integer(1, MannequinActions.MAX_FORMATION))
						.then(Commands.argument("cols", net.minecraft.commands.arguments.IntegerArgument.integer(1, MannequinActions.MAX_FORMATION))
							.executes(c -> grid(c, playerName(c), false))
							.then(Commands.argument("preset", net.minecraft.commands.arguments.StringArgument.word())
								.executes(c -> gridPreset(c, net.minecraft.commands.arguments.StringArgument.getString(c, "preset"), false))
								.then(Commands.literal("netherite")
									.executes(c -> gridPreset(c, net.minecraft.commands.arguments.StringArgument.getString(c, "preset"), true)))))))
				.then(doCommand())
		);
	}

	private static LiteralArgumentBuilder<CommandSourceStack> doCommand() {
		LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("do");
		root.then(doTarget(Commands.literal("all"), "all"));
		root.then(doTarget(Commands.literal("looking"), "looking"));
		root.then(doTarget(Commands.literal("line"), "line"));
		root.then(doTarget(Commands.argument("name", net.minecraft.commands.arguments.StringArgument.word()).suggests(TARGETS), null));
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
					.then(Commands.argument("amount", net.minecraft.commands.arguments.DoubleArgument.doubleArg(-360, 500))
						.executes(c -> doAction(c, fixed, verb, net.minecraft.commands.arguments.DoubleArgument.getDouble(c, "amount"), false))
						.then(Commands.literal("loop")
							.executes(c -> doAction(c, fixed, verb, net.minecraft.commands.arguments.DoubleArgument.getDouble(c, "amount"), true))))
					.then(Commands.literal("loop")
						.executes(c -> doAction(c, fixed, verb, defaultAmount(verb), true)))
			);
		}
		return node;
	}

	private static int doAction(CommandContext<CommandSourceStack> c, String fixed, String verb, double amount, boolean loop) throws CommandSyntaxException {
		ServerPlayer player = c.getSource().getPlayerOrException();
		String target = fixed != null ? fixed : net.minecraft.commands.arguments.StringArgument.getString(c, "name");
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
		String target = net.minecraft.commands.arguments.StringArgument.getString(c, "target");
		Loadout loadout = new Loadout();
		if (netherite) {
			loadout.fillNetherite(player.level().registryAccess());
		}
		MannequinActions.summon(player, target, isCombat(behavior), true, false, true, loadout);
		return 1;
	}

	private static int line(CommandContext<CommandSourceStack> c, String name, String behavior, boolean netherite) throws CommandSyntaxException {
		ServerPlayer player = c.getSource().getPlayerOrException();
		int count = net.minecraft.commands.arguments.IntegerArgument.getInteger(c, "count");
		MannequinActions.commandLine(player, count, name, isCombat(behavior), netherite);
		return 1;
	}

	private static int grid(CommandContext<CommandSourceStack> c, String name, boolean netherite) throws CommandSyntaxException {
		ServerPlayer player = c.getSource().getPlayerOrException();
		MannequinActions.commandGrid(player, net.minecraft.commands.arguments.IntegerArgument.getInteger(c, "rows"), net.minecraft.commands.arguments.IntegerArgument.getInteger(c, "cols"), name, netherite);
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
