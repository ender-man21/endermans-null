package enderman21.nullarmy;

import enderman21.nullarmy.network.NullNetworking;
import net.fabricmc.api.ModInitializer;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class EndermanSNull implements ModInitializer {
	public static final String MOD_ID = "endermans-null";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	@Override
	public void onInitialize() {
		WarriorIndex.register();
		ModBlocks.register();
		ModEntities.register();
		NullCommands.register();
		SummonWave.register();
		HuntManager.register();
		CommanderWhisper.register();
		EscortCatchUp.register();
		CommanderArrival.register();
		NullNetworking.register();
		CommandRod.register();
		WorkPosts.register();
		SchematicStore.register();
		BuildPosts.register();
		ArmyManager.register();
		ArmyRegistry.register();
		ArmyCall.register();
		BaseManager.register();
		GroupStore.register();
		WitherCannon.register();
		MinecartBombing.register();
		enderman21.nullarmy.api.NullApi.register();
		WorkStore.register();
		NullPoints.register();
		CommanderStore.register();
		CommanderSupport.register();
		enderman21.nullarmy.world.PurgatoryGen.register();
		enderman21.nullarmy.world.PurgatoryState.register();
		enderman21.nullarmy.world.GuardSpawner.register();
		enderman21.nullarmy.world.JamatoFight.register();
		enderman21.nullarmy.world.VanillaMobFilter.register();
		LOGGER.info("Enderman's Null loaded");
	}

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}
}
