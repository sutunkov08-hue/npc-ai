package dev.sutunkov.npcai;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.message.v1.ServerMessageEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricEntityTypeBuilder;
import net.minecraft.entity.EntityDimensions;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroups;
import net.minecraft.item.SpawnEggItem;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.util.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class NpcAiMod implements ModInitializer {

	public static final String MOD_ID = "npcai";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	public static final EntityType<AISteveEntity> AI_STEVE = Registry.register(
			Registries.ENTITY_TYPE,
			new Identifier(MOD_ID, "ai_steve"),
			FabricEntityTypeBuilder.create(SpawnGroup.CREATURE, AISteveEntity::new)
					.dimensions(EntityDimensions.fixed(0.6F, 1.8F))
					.build()
	);

	public static final Item AI_STEVE_SPAWN_EGG = Registry.register(
			Registries.ITEM,
			new Identifier(MOD_ID, "ai_steve_spawn_egg"),
			new SpawnEggItem(AI_STEVE, 0xB78B60, 0x2F5D8C, new Item.Settings())
	);

	@Override
	public void onInitialize() {
		FabricDefaultAttributeRegistry.register(AI_STEVE, AISteveEntity.createAiSteveAttributes());

		ItemGroupEvents.modifyEntriesEvent(ItemGroups.SPAWN_EGGS)
				.register(entries -> entries.add(AI_STEVE_SPAWN_EGG));

		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
				NpcCommands.register(dispatcher));

		ServerMessageEvents.CHAT_MESSAGE.register((message, sender, params) ->
				AISteveEntity.onPlayerChat(sender, message.getContent().getString()));

		PlayerBlockBreakEvents.AFTER.register((world, player, pos, state, blockEntity) -> {
			if (!world.isClient && world instanceof ServerWorld serverWorld && player instanceof ServerPlayerEntity serverPlayer) {
				AISteveEntity.onPlayerMinedBlock(serverWorld, serverPlayer, state);
			}
		});

		BiomeModifications.addSpawn(BiomeSelectors.foundInOverworld(), SpawnGroup.CREATURE,
				AI_STEVE, 4, 1, 1);

		LOGGER.info("NPC AI initialized");
	}
}
