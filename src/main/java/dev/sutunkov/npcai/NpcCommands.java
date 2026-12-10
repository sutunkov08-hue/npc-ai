package dev.sutunkov.npcai;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;

import java.util.List;
import java.util.function.Consumer;

public final class NpcCommands {

	private NpcCommands() {
	}

	public static void register(CommandDispatcher<ServerCommandSource> dispatcher) {
		dispatcher.register(CommandManager.literal("aisteve")
				.then(CommandManager.literal("spawn").executes(ctx -> {
					ServerPlayerEntity player = ctx.getSource().getPlayerOrThrow();
					AISteveEntity steve = NpcAiMod.AI_STEVE.create(player.getWorld());
					if (steve == null) {
						return 0;
					}
					steve.refreshPositionAndAngles(player.getX(), player.getY(), player.getZ(), player.getYaw(), 0.0F);
					steve.setPersistent();
					if (!player.getWorld().spawnEntity(steve)) {
						return 0;
					}
					steve.orderFollow();
					player.sendMessage(Text.literal(
							"Надя появилась! Она пойдёт за тобой. Напиши в чат 'надя, привет' или /aisteve stay, чтобы оставить на месте"), false);
					return 1;
				}))
				.then(order("follow", "Надя идёт за тобой.", steve -> steve.orderFollow()))
				.then(order("stay", "Надя остановилась.", steve -> steve.orderStay()))
				.then(order("mine", "Надя пошла добывать блоки.", steve -> steve.orderMine()))
				.then(order("drop", "Надя выбрасывает предметы.", steve -> steve.orderDrop()))
				.then(order("attack", "Надя ищет монстра поблизости.", AISteveEntity::orderAttack))
				.then(order("remove", "Надя ушла.", AISteveEntity::discard))
				.then(CommandManager.literal("aitest").executes(ctx -> {
					ServerPlayerEntity player = ctx.getSource().getPlayerOrThrow();
					player.sendMessage(Text.literal("Проверяю связь с ИИ..."), false);
					AIBrain.selfTest((ok, text) -> player.getServer().execute(() -> {
						if (ok) {
							player.sendMessage(Text.literal("ИИ работает! Ответ: " + text), false);
						} else {
							player.sendMessage(Text.literal(
									"ИИ недоступен: " + text + ". Пока отвечает встроенный офлайн-мозг."), false);
						}
					}));
					return 1;
				}))
				.then(CommandManager.literal("say")
						.then(CommandManager.argument("message", StringArgumentType.greedyString())
								.executes(ctx -> {
									ServerPlayerEntity player = ctx.getSource().getPlayerOrThrow();
									AISteveEntity steve = findSteve(player);
									if (steve == null) {
										player.sendMessage(Text.literal(
												"Надя рядом не найдена. Используй /aisteve spawn"), false);
										return 0;
									}
									String message = StringArgumentType.getString(ctx, "message");
									steve.say(message);
									return 1;
								})))
		);
	}

	private static com.mojang.brigadier.builder.LiteralArgumentBuilder<ServerCommandSource> order(
			String name, String feedback, Consumer<AISteveEntity> action) {
		return CommandManager.literal(name).executes(ctx -> {
			ServerPlayerEntity player = ctx.getSource().getPlayerOrThrow();
			AISteveEntity steve = findSteve(player);
			if (steve == null) {
				player.sendMessage(Text.literal("Надя рядом не найдена. Используй /aisteve spawn"), false);
				return 0;
			}
			action.accept(steve);
			player.sendMessage(Text.literal(feedback), false);
			return 1;
		});
	}

	private static AISteveEntity findSteve(ServerPlayerEntity player) {
		List<AISteveEntity> steves = player.getWorld().getEntitiesByClass(AISteveEntity.class,
				player.getBoundingBox().expand(64), AISteveEntity::isAlive);
		AISteveEntity best = null;
		double bestDist = Double.MAX_VALUE;
		for (AISteveEntity steve : steves) {
			double dist = steve.squaredDistanceTo(player);
			if (dist < bestDist) {
				bestDist = dist;
				best = steve;
			}
		}
		return best;
	}
}
