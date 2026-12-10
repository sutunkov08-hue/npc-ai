package dev.sutunkov.npcai;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.EnumSet;
import java.util.function.Predicate;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.entity.attribute.EntityAttribute;
import net.minecraft.entity.attribute.EntityAttributeInstance;
import net.minecraft.entity.attribute.EntityAttributeModifier;
import net.minecraft.entity.ai.RangedAttackMob;
import net.minecraft.entity.projectile.ArrowEntity;
import net.minecraft.entity.projectile.PersistentProjectileEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.EntityPose;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.CreeperEntity;
import net.minecraft.entity.ai.goal.ActiveTargetGoal;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.ai.goal.LookAroundGoal;
import net.minecraft.entity.ai.goal.LookAtEntityGoal;
import net.minecraft.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.entity.ai.goal.SwimGoal;
import net.minecraft.entity.ai.goal.WanderAroundFarGoal;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.PathAwareEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.block.Blocks;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ArmorItem;
import net.minecraft.item.BlockItem;
import net.minecraft.util.math.Direction;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.item.FoodComponent;
import net.minecraft.item.RangedWeaponItem;
import net.minecraft.item.ShieldItem;
import net.minecraft.item.SwordItem;
import net.minecraft.item.ToolItem;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.inventory.Inventory;
import net.minecraft.screen.GenericContainerScreenHandler;
import net.minecraft.screen.ScreenHandlerType;
import net.minecraft.screen.SimpleNamedScreenHandlerFactory;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

public class AISteveEntity extends PathAwareEntity implements RangedAttackMob {

	private static final int MINE_TIME_TICKS = 45;

	private final SimpleInventory inventory = new SimpleInventory(27);

	private boolean followEnabled;
	private boolean miningEnabled;
	private String miningPreference = "any";
	private boolean miningPreferenceLocked;
	private boolean dropRequested;
	private boolean craftSetRequested;
	private boolean inventoryOpen;
	private int pauseTicks;
	private int ambientTimer = (240 + this.random.nextInt(240)) * 20;
	private final List<String> chatHistory = new ArrayList<>();
	private final Map<UUID, Integer> playerHits = new HashMap<>();
	private UUID revengePlayerId;
	private int revengeStrikesLeft;
	private int defendScanTimer;
	private int creeperAlertCooldown;
	private int pillarBaseY = Integer.MIN_VALUE;

	public AISteveEntity(EntityType<? extends PathAwareEntity> type, World world) {
		super(type, world);
	}

	public static DefaultAttributeContainer.Builder createAiSteveAttributes() {
		return MobEntity.createMobAttributes()
				.add(EntityAttributes.GENERIC_MAX_HEALTH, 20.0D)
				.add(EntityAttributes.GENERIC_MOVEMENT_SPEED, 0.3D)
				.add(EntityAttributes.GENERIC_ATTACK_DAMAGE, 3.0D)
				.add(EntityAttributes.GENERIC_FOLLOW_RANGE, 48.0D)
				.add(EntityAttributes.GENERIC_ATTACK_KNOCKBACK, 0.5D);
	}

	@Override
	protected void initGoals() {
		this.goalSelector.add(0, new SwimGoal(this));
		this.goalSelector.add(1, new ShootBowGoal(this));
		this.goalSelector.add(2, new EscapeGoal(this));
		this.goalSelector.add(3, new FleeGoal(this));
		this.goalSelector.add(3, new CraftSetGoal(this));
		this.goalSelector.add(4, new RetaliationGoal(this));
		this.goalSelector.add(5, new MeleeAttackGoal(this, 1.15D, true));
		this.goalSelector.add(6, new FollowPlayerGoal(this, 1.1D));
		this.goalSelector.add(7, new MineGoal(this));
		this.goalSelector.add(8, new PickupItemGoal(this, 1.1D));
		this.goalSelector.add(9, new EatToHealGoal(this));
		this.goalSelector.add(10, new ThrowItemGoal(this));
		this.goalSelector.add(11, new WanderAroundFarGoal(this, 1.0D));
		this.goalSelector.add(12, new LookAtEntityGoal(this, PlayerEntity.class, 8.0F));
		this.goalSelector.add(13, new LookAroundGoal(this));
	}

	@Override
	public void tick() {
		super.tick();
		if (this.getWorld().isClient) {
			boolean swim = this.isTouchingWater() && this.getVelocity().horizontalLength() > 0.08D;
			this.setSwimming(swim);
			if (swim) {
				if (this.getPose() != EntityPose.SWIMMING) {
					this.setPose(EntityPose.SWIMMING);
				}
			} else if (this.getPose() == EntityPose.SWIMMING) {
				this.setPose(EntityPose.STANDING);
			}
			return;
		}
		{
			if (this.pauseTicks > 0) {
				this.pauseTicks--;
				if (this.pauseTicks == 0) {
					applyAi();
				}
			}
			if (this.getNavigation().isIdle()) {
				this.setSprinting(false);
			}
			if (--this.defendScanTimer <= 0) {
				this.defendScanTimer = 10;
				scanForMobAttacks();
				scanForTargets();
				giveUpFarChase();
				checkCreeperBehind();
			}
			if (this.isBusy() && this.isOnGround()) {
				parkourTick();
			}
			if (--this.ambientTimer <= 0) {
				this.ambientTimer = (240 + this.random.nextInt(240)) * 20;
				if (this.random.nextFloat() < 0.35F && AIBrain.isRemoteAvailableNow()) {
					ambientChat();
				}
			}
		}
	}

	private void applyAi() {
		this.setAiDisabled(this.inventoryOpen || this.pauseTicks > 0);
	}

	private void scanForTargets() {
		if (this.getTarget() != null || this.getHealth() < 8.0F
				|| this.inventoryOpen || this.pauseTicks > 0) {
			return;
		}
		LivingEntity monster = findNearestMonster(16.0D);
		if (monster != null) {
			this.setTarget(monster);
		}
	}

	private void giveUpFarChase() {
		LivingEntity target = this.getTarget();
		if (target != null && this.squaredDistanceTo(target) > 400.0D) {
			this.setTarget(null);
		}
	}

	private void checkCreeperBehind() {
		if (this.creeperAlertCooldown > 0) {
			this.creeperAlertCooldown--;
			return;
		}
		PlayerEntity player = this.getWorld().getClosestPlayer(this, 16.0D);
		if (player == null) {
			return;
		}
		List<CreeperEntity> creepers = this.getWorld().getEntitiesByClass(CreeperEntity.class,
				player.getBoundingBox().expand(5.0D), LivingEntity::isAlive);
		for (CreeperEntity creeper : creepers) {
			Vec3d toCreeper = creeper.getPos().subtract(player.getPos());
			double len = Math.sqrt(toCreeper.x * toCreeper.x + toCreeper.z * toCreeper.z);
			if (len < 0.5D) {
				continue;
			}
			Vec3d look = player.getRotationVector();
			double dot = (look.x * toCreeper.x + look.z * toCreeper.z) / len;
			if (dot < -0.4D) {
				say("СЗАДИ!!!");
				this.creeperAlertCooldown = 200;
				this.setTarget(creeper);
				return;
			}
		}
	}

	private void scanForMobAttacks() {
		if (this.getTarget() != null || this.inventoryOpen || this.pauseTicks > 0) {
			return;
		}
		List<? extends PlayerEntity> players = this.getWorld().getPlayers();
		for (PlayerEntity player : players) {
			if (!player.isAlive() || player.isSpectator() || this.squaredDistanceTo(player) > 256.0D) {
				continue;
			}
			if (player.hurtTime > 5) {
				DamageSource recent = player.getRecentDamageSource();
				Entity attacker = recent != null ? recent.getAttacker() : null;
				if (attacker instanceof HostileEntity hostile && hostile.isAlive()
						&& this.squaredDistanceTo(hostile) < 400.0D) {
					this.setTarget(hostile);
					if (this.random.nextFloat() < 0.3F && AIBrain.isRemoteAvailableNow()) {
						AIBrain.ask("Игрока " + player.getName().getString()
								+ " атакует монстр " + hostile.getName().getString()
								+ ". Ты бросаешься его защищать. Скажи коротко.", this::say);
					}
					return;
				}
			}
		}
	}

	public void pauseForInventory() {
		this.inventoryOpen = true;
		applyAi();
		this.getNavigation().stop();
		this.setSprinting(false);
	}

	public void resumeFromInventory() {
		this.inventoryOpen = false;
		applyAi();
	}

	@Override
	public void tickMovement() {
		super.tickMovement();
		if (this.getWorld().isClient) {
			return;
		}
		boolean swimNow = this.isTouchingWater() && !this.getNavigation().isIdle();
		this.setSwimming(swimNow);
		if (swimNow) {
			if (this.getPose() != EntityPose.SWIMMING) {
				this.setPose(EntityPose.SWIMMING);
			}
			this.setSprinting(true);
			BlockPos navTarget = this.getNavigation().getTargetPos();
			if (navTarget != null) {
				Vec3d toTarget = new Vec3d(
						navTarget.getX() + 0.5D - this.getX(),
						navTarget.getY() + 0.5D - (this.getY() + 1.0D),
						navTarget.getZ() + 0.5D - this.getZ());
				Vec3d velocity = this.getVelocity();
				if (toTarget.length() > 0.5D && velocity.length() < 0.5D) {
					this.setVelocity(velocity.add(toTarget.normalize().multiply(0.05D)));
					this.velocityModified = true;
				}
			}
		}
	}

	private void parkourTick() {
		Vec3d velocity = this.getVelocity();
		double horizontal = Math.hypot(velocity.x, velocity.z);
		if (horizontal < 0.05D) {
			return;
		}
		Vec3d dir = new Vec3d(velocity.x / horizontal, 0.0D, velocity.z / horizontal);
		BlockPos front = BlockPos.ofFloored(
				this.getX() + dir.x * 0.6D, this.getY() + 0.05D, this.getZ() + dir.z * 0.6D);
		BlockState frontFeet = this.getWorld().getBlockState(front);
		BlockState frontHead = this.getWorld().getBlockState(front.up());
		if (!frontFeet.isAir() && frontHead.isAir()) {
			this.setSprinting(true);
			this.jump();
			return;
		}
		for (int d = 1; d <= 2; d++) {
			BlockPos gapPos = BlockPos.ofFloored(
					this.getX() + dir.x * d, this.getY() + 0.05D, this.getZ() + dir.z * d);
			boolean gap = this.getWorld().getBlockState(gapPos).isAir()
					&& this.getWorld().getBlockState(gapPos.up()).isAir()
					&& this.getWorld().getBlockState(gapPos.down()).isAir();
			if (!gap) {
				continue;
			}
			BlockPos landing = BlockPos.ofFloored(
					this.getX() + dir.x * (d + 1.6D), this.getY() + 0.05D, this.getZ() + dir.z * (d + 1.6D));
			boolean landingOk = !this.getWorld().getBlockState(landing).isAir()
					|| !this.getWorld().getBlockState(landing.down()).isAir();
			if (landingOk) {
				this.setSprinting(true);
				this.jump();
				this.setVelocity(velocity.add(dir.x * 0.25D, 0.0D, dir.z * 0.25D));
				this.velocityModified = true;
				return;
			}
		}
	}

	@Override
	public boolean damage(DamageSource source, float amount) {
		boolean hurt = super.damage(source, amount);
		if (hurt && !this.getWorld().isClient) {
			Entity attacker = source.getAttacker();
			if (attacker instanceof ServerPlayerEntity player) {
				int hits = this.playerHits.merge(player.getUuid(), 1, Integer::sum);
				this.revengePlayerId = player.getUuid();
				this.revengeStrikesLeft = hits;
			} else if (attacker instanceof HostileEntity hostile) {
				this.setTarget(hostile);
			}
			if (this.random.nextFloat() < 0.3F && AIBrain.isRemoteAvailableNow()) {
				String who = attacker != null ? attacker.getName().getString() : "кто-то";
				String context = "Меня ударил " + who + ", у меня осталось " + (int) this.getHealth()
						+ " HP. Реагируй коротко.";
				AIBrain.ask(context, this::say);
			}
		}
		return hurt;
	}

	@Override
	protected SoundEvent getAmbientSound() {
		return SoundEvents.ENTITY_PLAYER_BREATH;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return SoundEvents.ENTITY_PLAYER_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return SoundEvents.ENTITY_PLAYER_DEATH;
	}

	@Override
	public boolean canImmediatelyDespawn(double distanceSquared) {
		return false;
	}

	@Override
	protected ActionResult interactMob(PlayerEntity player, Hand hand) {
		ItemStack held = player.getStackInHand(hand);
		if (player.isSneaking()) {
			if (!this.getWorld().isClient) {
				pauseForInventory();
				player.openHandledScreen(new SimpleNamedScreenHandlerFactory(
						(syncId, playerInventory, p) -> new NadyaInventoryHandler(syncId, playerInventory, this),
						Text.literal("Инвентарь Нади")));
			}
			return ActionResult.success(this.getWorld().isClient);
		}
		if (!held.isEmpty()) {
			if (!this.getWorld().isClient) {
				giveItem(held);
			}
			return ActionResult.success(this.getWorld().isClient);
		}
		if (!this.getWorld().isClient) {
			this.followEnabled = !this.followEnabled;
			if (this.followEnabled) {
				this.miningEnabled = false;
			}
			say(this.followEnabled ? "Иду за тобой!" : "Стою здесь.");
		}
		return ActionResult.success(this.getWorld().isClient);
	}

	private void giveItem(ItemStack held) {
		String itemName = held.getName().getString();
		int offered = held.getCount();
		ItemStack leftover = this.inventory.addStack(held.copy());
		int taken = offered - (leftover.isEmpty() ? 0 : leftover.getCount());
		if (taken <= 0) {
			say("Инвентарь полон!");
			return;
		}
		held.decrement(taken);
		this.playSound(SoundEvents.ENTITY_ITEM_PICKUP, 0.6F, 1.0F);
		autoEquip();
		this.pauseTicks = 60;
		applyAi();
		this.getNavigation().stop();
		String context = "Игрок дал мне предмет: " + itemName + (taken > 1 ? " (штук: " + taken + ")" : "")
				+ ". Реагируй коротко, поблагодари.";
		AIBrain.ask(context, this::say);
	}

	public static class NadyaInventoryHandler extends GenericContainerScreenHandler {
		private final AISteveEntity steve;

		public NadyaInventoryHandler(int syncId, PlayerInventory playerInventory, AISteveEntity steve) {
			super(ScreenHandlerType.GENERIC_9X3, syncId, playerInventory, steve.inventory, 27);
			this.steve = steve;
		}

		@Override
		public void onClosed(PlayerEntity player) {
			super.onClosed(player);
			this.steve.resumeFromInventory();
		}
	}

	@Override
	public void onDeath(DamageSource source) {
		super.onDeath(source);
		if (!this.getWorld().isClient) {
			dropWholeInventory();
		}
	}

	public void say(String text) {
		if (text == null || text.isBlank() || !(this.getWorld() instanceof ServerWorld server)) {
			return;
		}
		String message = text.length() > 180 ? text.substring(0, 180) : text;
		server.getServer().execute(() ->
				server.getServer().getPlayerManager().broadcast(Text.literal("<Надя> " + message), false));
	}

	private int itemCount() {
		int count = 0;
		for (int i = 0; i < this.inventory.size(); i++) {
			count += this.inventory.getStack(i).getCount();
		}
		return count;
	}

	private void ambientChat() {
		String time = this.getWorld().isNight() ? "ночь" : "день";
		boolean rain = this.getWorld().isRaining();
		String biome = this.getWorld().getBiome(this.getBlockPos()).getKey()
				.map(k -> k.getValue().getPath()).orElse("неизвестный биом");
		String context = "Ты стоишь в Майнкрафте: " + time + (rain ? ", идёт дождь" : ", ясно")
				+ ", биом: " + biome + ", здоровье " + (int) this.getHealth() + "/20"
				+ ", в инвентаре: " + inventorySummary()
				+ ". Ты видишь: " + describeSurroundings()
				+ ". Скажи что-нибудь короткое от первого лица об этом.";
		AIBrain.ask(context, this::say);
	}

	private String describeSurroundings() {
		StringBuilder sb = new StringBuilder();
		int trees = 0;
		int ores = 0;
		boolean water = false;
		boolean lava = false;
		for (BlockPos pos : BlockPos.iterateOutwards(this.getBlockPos(), 5, 2, 5)) {
			BlockState state = this.getWorld().getBlockState(pos);
			if (state.isIn(BlockTags.LOGS)) {
				trees++;
			} else if (isValuable(state)) {
				ores++;
			}
			if (state.isOf(Blocks.WATER)) {
				water = true;
			} else if (state.isOf(Blocks.LAVA)) {
				lava = true;
			}
		}
		if (trees > 0) {
			sb.append("рядом деревья; ");
		}
		if (ores > 0) {
			sb.append("вижу руду; ");
		}
		if (water) {
			sb.append("рядом вода; ");
		}
		if (lava) {
			sb.append("вижу лаву!; ");
		}
		List<HostileEntity> hostiles = this.getWorld().getEntitiesByClass(HostileEntity.class,
				this.getBoundingBox().expand(12), LivingEntity::isAlive);
		if (!hostiles.isEmpty()) {
			sb.append("рядом монстр: ").append(hostiles.get(0).getName().getString()).append("; ");
		}
		PlayerEntity nearest = this.getWorld().getClosestPlayer(this, 12.0D);
		if (nearest != null) {
			sb.append("рядом игрок ").append(nearest.getName().getString()).append("; ");
		}
		if (sb.length() == 0) {
			return "вокруг ничего особенного";
		}
		return sb.substring(0, sb.length() - 2);
	}

	private String inventorySummary() {
		StringBuilder sb = new StringBuilder();
		ItemStack main = this.getMainHandStack();
		if (!main.isEmpty()) {
			sb.append("в руке ").append(main.getName().getString()).append(", ");
		}
		int listed = 0;
		for (int i = 0; i < this.inventory.size() && listed < 6; i++) {
			ItemStack stack = this.inventory.getStack(i);
			if (!stack.isEmpty()) {
				sb.append(stack.getName().getString()).append(" x").append(stack.getCount()).append(", ");
				listed++;
			}
		}
		if (sb.length() == 0) {
			return "пусто";
		}
		return sb.substring(0, sb.length() - 2);
	}

	public static void onPlayerChat(ServerPlayerEntity player, String message) {
		List<AISteveEntity> steves = player.getWorld().getEntitiesByClass(AISteveEntity.class,
				player.getBoundingBox().expand(48), AISteveEntity::isAlive);
		steves.stream()
				.min(Comparator.comparingDouble(s -> s.squaredDistanceTo(player)))
				.ifPresent(steve -> steve.handleChat(player, message));
	}

	public static void onPlayerMinedBlock(ServerWorld world, ServerPlayerEntity player, BlockState state) {
		List<AISteveEntity> steves = world.getEntitiesByClass(AISteveEntity.class,
				player.getBoundingBox().expand(24), AISteveEntity::isAlive);
		steves.stream()
				.min(Comparator.comparingDouble(s -> s.squaredDistanceTo(player)))
				.ifPresent(steve -> steve.noticePlayerMining(player, state));
	}

	private void noticePlayerMining(PlayerEntity player, BlockState state) {
		boolean wood = state.isIn(BlockTags.LOGS);
		boolean stone = isValuable(state) || state.isOf(Blocks.STONE) || state.isOf(Blocks.DEEPSLATE);
		if (!wood && !stone) {
			return;
		}
		String pref = wood ? "wood" : "stone";
		if (this.miningPreferenceLocked) {
			return;
		}
		if (this.miningEnabled && pref.equals(this.miningPreference)) {
			return;
		}
		this.miningEnabled = true;
		this.miningPreference = pref;
		this.miningPreferenceLocked = false;
		this.followEnabled = false;
		if (this.random.nextFloat() < 0.4F) {
			String kind = wood ? "деревья" : "камень";
			AIBrain.ask("Игрок рядом добывает " + kind
					+ ". Ты решила помочь ему. Скажи коротко и добавь в конец тег [добывай].", this::say);
		}
	}

	private void handleChat(ServerPlayerEntity player, String message) {
		String low = message.toLowerCase(Locale.ROOT).trim();
		String name = player.getName().getString();
		boolean addressed = low.contains("надя") || low.contains("nadya")
				|| low.contains("стив") || low.contains("steve");

		if (containsAny(low, "иди сюда", "ко мне", "сюда", "follow")) {
			orderFollow();
			say("Иду за тобой, " + name + "!");
			return;
		}
		if (containsAny(low, "стой", "жди", "стоп", "остановись", "stay")) {
			orderStay();
			say("Стою. Жду команд.");
			return;
		}
		if (containsAny(low, "добы", "добуд", "копай", "шахт", "намайни", "mine")) {
			String pref = miningPrefFromText(low);
			orderMine(pref);
			if ("stone".equals(pref)) {
				say("Ищу камень и руды. Если рядом нет — выкопаю вниз сам!");
			} else if ("wood".equals(pref)) {
				say("Понял, иду рубить дерево!");
			} else {
				say("Понял, пошёл добывать блоки!");
			}
			return;
		}
		if (containsAny(low, "выбрось", "выкинь", "drop")) {
			orderDrop();
			say("Секунду, выбрасываю лишнее.");
			return;
		}
		if (containsAny(low, "атакуй", "бей", "дерись", "attack")) {
			LivingEntity target = findNearestMonster(24.0D);
			if (target != null) {
				this.setTarget(target);
				say("Атакую " + target.getName().getString() + "!");
			} else {
				say("Рядом монстров не вижу.");
			}
			return;
		}
		if (containsAny(low, "дай", "скинь", "отдай", "подай", "give")) {
			orderGive(player, low);
			return;
		}
		if (containsAny(low, "скрафт", "крафти", "крафть") && containsAny(low, "сет", "инструмент", "все", "всё")) {
			this.craftSetRequested = true;
			say("О, крафтим! Сейчас соберу деревянный сет: доски, верстак и инструменты.");
			return;
		}

		{
			String mode = miningEnabled ? ", сейчас добываю блоки"
					: (followEnabled ? ", идёшь за игроком" : ", свободно гуляешь");
			StringBuilder contextBuilder = new StringBuilder();
			contextBuilder.append("Игрок ").append(name).append(" написал в чат: \"").append(message)
					.append("\". Он стоит рядом с тобой.");
			if (!this.chatHistory.isEmpty()) {
				contextBuilder.append(" Недавний диалог:\n");
				for (String line : this.chatHistory) {
					contextBuilder.append(line).append('\n');
				}
			}
			contextBuilder.append(" Твоё состояние: здоровье ").append((int) this.getHealth()).append("/20")
					.append(mode).append(", в инвентаре: ").append(inventorySummary())
					.append(". Ты видишь: ").append(describeSurroundings())
					.append(". Ответь ему коротко от первого лица.");
			String context = contextBuilder.toString();
			this.chatHistory.add("Игрок " + name + ": " + message);
			if (this.chatHistory.size() > 8) {
				this.chatHistory.remove(0);
			}
			AIBrain.ask(context, reply -> {
				if (reply.contains("[иду]")) {
					orderFollow();
				}
				if (reply.contains("[стой]")) {
					orderStay();
				}
				if (reply.contains("[добывай]")) {
					orderMine();
				}
				if (reply.contains("[атакуй]")) {
					orderAttack();
				}
				if (reply.contains("[выбрось]")) {
					orderDrop();
				}
				String cleaned = reply.replaceAll("\\[[^\\]]{1,20}\\]", "").trim();
				this.chatHistory.add("Надя: " + cleaned);
				if (this.chatHistory.size() > 8) {
					this.chatHistory.remove(0);
				}
				say(cleaned);
			});
		}
	}

	private void orderGive(ServerPlayerEntity player, String low) {
		Predicate<ItemStack> filter = itemFilter(low);
		List<Integer> matches = new ArrayList<>();
		for (int i = 0; i < this.inventory.size(); i++) {
			ItemStack st = this.inventory.getStack(i);
			if (!st.isEmpty() && (filter == null || filter.test(st))) {
				matches.add(i);
			}
		}
		if (matches.isEmpty()) {
			say(filter == null ? "У меня в инвентаре пусто, ничего не накопила."
					: "У меня нет такого, извини, " + player.getName().getString() + ".");
			return;
		}
		int limit = filter == null ? 2 : 4;
		int given = 0;
		for (int slot : matches) {
			if (given >= limit) {
				break;
			}
			ItemStack st = this.inventory.removeStack(slot);
			if (!st.isEmpty()) {
				throwToward(player, st);
				given++;
			}
		}
		say("Держи, " + player.getName().getString() + "! Лови!");
	}

	private static Predicate<ItemStack> itemFilter(String low) {
		if (containsAny(low, "булыжник", "камен")) {
			return st -> st.isOf(Items.COBBLESTONE) || st.isOf(Items.STONE) || st.isOf(Items.DEEPSLATE) || st.isOf(Items.COBBLED_DEEPSLATE);
		}
		if (containsAny(low, "земл", "гряз", "грунт")) {
			return st -> st.isOf(Items.DIRT) || st.isOf(Items.COARSE_DIRT);
		}
		if (containsAny(low, "дерев", "бревн", "древес")) {
			return st -> st.isIn(ItemTags.LOGS);
		}
		if (containsAny(low, "доск")) {
			return st -> st.isIn(ItemTags.PLANKS);
		}
		if (containsAny(low, "палк")) {
			return st -> st.isOf(Items.STICK);
		}
		if (containsAny(low, "песок", "песка", "песку")) {
			return st -> st.isOf(Items.SAND) || st.isOf(Items.RED_SAND);
		}
		if (containsAny(low, "гравий")) {
			return st -> st.isOf(Items.GRAVEL);
		}
		if (containsAny(low, "кремн")) {
			return st -> st.isOf(Items.FLINT);
		}
		if (containsAny(low, "угол")) {
			return st -> st.isOf(Items.COAL) || st.isOf(Items.CHARCOAL);
		}
		if (containsAny(low, "желез")) {
			return st -> st.isOf(Items.RAW_IRON) || st.isOf(Items.IRON_INGOT);
		}
		if (containsAny(low, "золот")) {
			return st -> st.isOf(Items.RAW_GOLD) || st.isOf(Items.GOLD_INGOT);
		}
		if (containsAny(low, "алмаз")) {
			return st -> st.isOf(Items.DIAMOND);
		}
		if (containsAny(low, "изумруд")) {
			return st -> st.isOf(Items.EMERALD);
		}
		if (containsAny(low, "еду", "еда", "поесть", "яблок")) {
			return ItemStack::isFood;
		}
		return null;
	}

	private void throwToward(ServerPlayerEntity player, ItemStack stack) {
		Vec3d from = this.getPos().add(0.0D, 1.2D, 0.0D);
		Vec3d to = player.getPos().add(0.0D, 0.6D, 0.0D);
		Vec3d dir = to.subtract(from);
		double dist = dir.length();
		double speed = Math.max(0.3D, Math.min(1.0D, 0.25D + dist * 0.12D));
		Vec3d vel = dist > 0.5D ? dir.normalize().multiply(speed) : Vec3d.ZERO;
		ItemEntity item = new ItemEntity(this.getWorld(), from.x, from.y, from.z, stack);
		item.setVelocity(vel.x, vel.y + 0.08D, vel.z);
		item.setPickupDelay(2);
		this.getWorld().spawnEntity(item);
	}

	class CraftSetGoal extends Goal {
		private final AISteveEntity steve;
		private int phase;
		private int wait;

		CraftSetGoal(AISteveEntity steve) {
			this.steve = steve;
		}

		@Override
		public boolean canStart() {
			return craftSetRequested;
		}

		@Override
		public boolean shouldContinue() {
			return craftSetRequested;
		}

		@Override
		public void start() {
			this.phase = 0;
			this.wait = 10;
			say("Погнали! Доски, верстак, инструменты \u2014 всё будет.");
		}

		@Override
		public void stop() {
			this.phase = 0;
			this.wait = 0;
		}

		@Override
		public void tick() {
			if (this.wait > 0) {
				this.wait--;
				return;
			}
			switch (this.phase) {
				case 0 -> {
					if (countInInventory(st -> st.isIn(ItemTags.LOGS)) >= 5) {
						this.phase = 1;
						this.wait = 20;
					} else {
						if (!miningEnabled || !"wood".equals(miningPreference)) {
							miningEnabled = true;
							miningPreference = "wood";
							miningPreferenceLocked = true;
							followEnabled = false;
							say("Сначала нарублю дерева, секунду!");
						}
						this.wait = 40;
					}
				}
				case 1 -> {
					int logs = consumeAllMatching(st -> st.isIn(ItemTags.LOGS));
					if (logs > 0) {
						giveItems(new ItemStack(Items.OAK_PLANKS, 4 * logs));
						say("Доски готовы!");
					}
					this.phase = 2;
					this.wait = 20;
				}
				case 2 -> {
					while (countInInventory(st -> st.isIn(ItemTags.PLANKS)) >= 2
							&& countInInventory(st -> st.isOf(Items.STICK)) < 8) {
						consumeItems(st -> st.isIn(ItemTags.PLANKS), 2);
						giveItems(new ItemStack(Items.STICK, 4));
					}
					say("Палки накрутила.");
					this.phase = 3;
					this.wait = 20;
				}
				case 3 -> {
					if (consumeItems(st -> st.isIn(ItemTags.PLANKS), 4)) {
						giveItems(new ItemStack(Items.CRAFTING_TABLE, 1));
						say("Верстак собрала, ставлю!");
					} else {
						say("На верстак досок не хватило, крафну без него.");
					}
					this.phase = 4;
					this.wait = 20;
				}
				case 4 -> {
					BlockPos spot = findTableSpot();
					if (spot != null && consumeItems(st -> st.isOf(Items.CRAFTING_TABLE), 1)) {
						BlockState tableState = Blocks.CRAFTING_TABLE.getDefaultState();
						steve.getWorld().setBlockState(spot, tableState);
						steve.swingHand(Hand.MAIN_HAND);
						steve.playSound(tableState.getSoundGroup().getPlaceSound(), 0.8F, 1.0F);
						say("Верстак стоит!");
					} else {
						say("Места под верстак нет, крафчу по памяти.");
					}
					this.phase = 5;
					this.wait = 30;
				}
				case 5 -> {
					StringBuilder made = new StringBuilder();
					craftTool(Items.WOODEN_SWORD, 2, 1, made, "меч");
					craftTool(Items.WOODEN_PICKAXE, 3, 2, made, "кирку");
					craftTool(Items.WOODEN_AXE, 3, 2, made, "топор");
					craftTool(Items.WOODEN_SHOVEL, 1, 2, made, "лопату");
					autoEquip();
					craftSetRequested = false;
					miningPreference = "any";
					miningPreferenceLocked = true;
					if (made.length() == 0) {
						say("У меня уже был полный деревянный сет!");
					} else {
						say("Готово! Скрафтила: " + made + ". Деревянный сет в сборе, приимусь за дело!");
					}
					this.phase = 6;
				}
				default -> {
				}
			}
		}

		private void craftTool(Item tool, int planks, int sticks, StringBuilder made, String name) {
			if (hasItemAnywhere(tool)) {
				return;
			}
			if (consumeItems(st -> st.isIn(ItemTags.PLANKS), planks)
					&& consumeItems(st -> st.isOf(Items.STICK), sticks)) {
				giveItems(new ItemStack(tool, 1));
				if (made.length() > 0) {
					made.append(", ");
				}
				made.append(name);
			}
		}

		private BlockPos findTableSpot() {
			BlockPos base = steve.getBlockPos();
			BlockPos[] spots = new BlockPos[]{base.north(), base.south(), base.east(), base.west(),
					base.down().north(), base.down().south(), base.down().east(), base.down().west()};
			for (BlockPos pos : spots) {
				BlockState state = steve.getWorld().getBlockState(pos);
				if ((state.isAir() || state.isReplaceable())
						&& steve.getWorld().getBlockState(pos.down()).isSolidBlock(steve.getWorld(), pos.down())) {
					return pos.toImmutable();
				}
			}
			return null;
		}
	}

	private int countInInventory(Predicate<ItemStack> pred) {
		int count = 0;
		for (int i = 0; i < this.inventory.size(); i++) {
			ItemStack st = this.inventory.getStack(i);
			if (!st.isEmpty() && pred.test(st)) {
				count += st.getCount();
			}
		}
		return count;
	}

	private int consumeAllMatching(Predicate<ItemStack> pred) {
		int removed = 0;
		for (int i = 0; i < this.inventory.size(); i++) {
			ItemStack st = this.inventory.getStack(i);
			if (!st.isEmpty() && pred.test(st)) {
				removed += st.getCount();
				this.inventory.removeStack(i);
			}
		}
		return removed;
	}

	private boolean consumeItems(Predicate<ItemStack> pred, int amount) {
		if (countInInventory(pred) < amount) {
			return false;
		}
		for (int i = 0; i < this.inventory.size() && amount > 0; i++) {
			ItemStack st = this.inventory.getStack(i);
			if (!st.isEmpty() && pred.test(st)) {
				int take = Math.min(amount, st.getCount());
				st.decrement(take);
				if (st.isEmpty()) {
					this.inventory.removeStack(i);
				}
				amount -= take;
			}
		}
		return true;
	}

	private void giveItems(ItemStack stack) {
		ItemStack leftover = this.inventory.addStack(stack);
		if (!leftover.isEmpty()) {
			dropStack(leftover);
		}
	}

	private boolean hasItemAnywhere(Item item) {
		if (this.getMainHandStack().isOf(item) || this.getOffHandStack().isOf(item)) {
			return true;
		}
		for (int i = 0; i < this.inventory.size(); i++) {
			if (this.inventory.getStack(i).isOf(item)) {
				return true;
			}
		}
		return false;
	}

	private static boolean containsAny(String text, String... words) {
		for (String word : words) {
			if (text.contains(word)) {
				return true;
			}
		}
		return false;
	}

	private LivingEntity findNearestMonster(double range) {
		Box box = this.getBoundingBox().expand(range);
		return this.getWorld().getEntitiesByClass(HostileEntity.class, box, e -> e.isAlive())
				.stream()
				.min(Comparator.comparingDouble(this::squaredDistanceTo))
				.map(e -> (LivingEntity) e)
				.orElse(null);
	}

	public void orderFollow() {
		this.followEnabled = true;
		this.miningEnabled = false;
	}

	public void orderStay() {
		this.followEnabled = false;
		this.miningEnabled = false;
		this.getNavigation().stop();
	}

	public void orderMine() {
		orderMine("any");
	}

	public void orderMine(String pref) {
		this.miningEnabled = true;
		this.miningPreference = pref == null ? "any" : pref;
		this.miningPreferenceLocked = true;
		this.followEnabled = false;
	}

	private static String miningPrefFromText(String low) {
		if (containsAny(low, "булыжник", "камен", "руд", "желез", "золот", "алмаз", "изумруд", "угол", "шахт", "глубин")) {
			return "stone";
		}
		if (containsAny(low, "дерев", "бревн", "доск")) {
			return "wood";
		}
		return "any";
	}

	public void orderDrop() {
		this.dropRequested = true;
	}

	public void orderAttack() {
		LivingEntity target = findNearestMonster(24.0D);
		if (target != null) {
			this.setTarget(target);
		}
	}

	@Override
	public void equipStack(EquipmentSlot slot, ItemStack stack) {
		super.equipStack(slot, stack);
		if (slot == EquipmentSlot.MAINHAND) {
			updateAttackDamage();
		}
	}

	private void updateAttackDamage() {
		if (this.getWorld().isClient) {
			return;
		}
		EntityAttributeInstance attribute = this.getAttributeInstance(EntityAttributes.GENERIC_ATTACK_DAMAGE);
		if (attribute == null) {
			return;
		}
		double bonus = 0.0D;
		for (Map.Entry<EntityAttribute, EntityAttributeModifier> entry
				: this.getMainHandStack().getAttributeModifiers(EquipmentSlot.MAINHAND).entries()) {
			if (entry.getKey() == EntityAttributes.GENERIC_ATTACK_DAMAGE) {
				bonus += entry.getValue().getValue();
			}
		}
		attribute.setBaseValue(3.0D + bonus);
	}

	private double damageBonus(ItemStack stack) {
		double bonus = 0.0D;
		for (Map.Entry<EntityAttribute, EntityAttributeModifier> entry
				: stack.getAttributeModifiers(EquipmentSlot.MAINHAND).entries()) {
			if (entry.getKey() == EntityAttributes.GENERIC_ATTACK_DAMAGE) {
				bonus += entry.getValue().getValue();
			}
		}
		return bonus;
	}

	private double armorValue(ItemStack stack, EquipmentSlot slot) {
		double value = 0.0D;
		for (Map.Entry<EntityAttribute, EntityAttributeModifier> entry
				: stack.getAttributeModifiers(slot).entries()) {
			if (entry.getKey() == EntityAttributes.GENERIC_ARMOR) {
				value += entry.getValue().getValue();
			}
		}
		return value;
	}

	private EquipmentSlot preferredSlot(ItemStack stack) {
		if (stack.getItem() instanceof ArmorItem armor) {
			return armor.getSlotType();
		}
		if (stack.getItem() instanceof ShieldItem) {
			return EquipmentSlot.OFFHAND;
		}
		return EquipmentSlot.MAINHAND;
	}

	public void autoEquip() {
		if (this.getWorld().isClient) {
			return;
		}
		for (int i = 0; i < this.inventory.size(); i++) {
			ItemStack stack = this.inventory.getStack(i);
			if (stack.isEmpty()) {
				continue;
			}
			EquipmentSlot slot = preferredSlot(stack);
			if (slot == EquipmentSlot.OFFHAND) {
				if (this.getEquippedStack(slot).isEmpty()) {
					this.equipStack(slot, stack.split(1));
				}
				continue;
			}
			if (slot == EquipmentSlot.MAINHAND) {
				Item item = stack.getItem();
				if (item instanceof RangedWeaponItem) {
					ItemStack main = this.getEquippedStack(EquipmentSlot.MAINHAND);
					if (main.isEmpty() || main.getItem() instanceof RangedWeaponItem) {
						swapToMainHand(i);
					}
					continue;
				}
				if (damageBonus(stack) > damageBonus(this.getEquippedStack(EquipmentSlot.MAINHAND))) {
					swapToMainHand(i);
				}
				continue;
			}
			ItemStack current = this.getEquippedStack(slot);
			if (current.isEmpty() || armorValue(stack, slot) > armorValue(current, slot)) {
				ItemStack old = current.copy();
				this.equipStack(slot, stack.split(1));
				if (!old.isEmpty()) {
					storeOrDrop(old);
				}
			}
		}
	}

	private void swapToMainHand(int inventorySlot) {
		ItemStack old = this.getEquippedStack(EquipmentSlot.MAINHAND).copy();
		this.equipStack(EquipmentSlot.MAINHAND, this.inventory.getStack(inventorySlot).split(1));
		if (!old.isEmpty()) {
			storeOrDrop(old);
		}
	}

	private void storeOrDrop(ItemStack stack) {
		ItemStack leftover = this.inventory.addStack(stack);
		if (!leftover.isEmpty()) {
			dropStack(leftover);
		}
	}

	public void equipFor(BlockState state) {
		ItemStack main = this.getMainHandStack();
		if (!main.isEmpty() && main.isSuitableFor(state)) {
			return;
		}
		for (int i = 0; i < this.inventory.size(); i++) {
			ItemStack stack = this.inventory.getStack(i);
			if (!stack.isEmpty() && stack.isSuitableFor(state)) {
				swapToMainHand(i);
				return;
			}
		}
	}

	public boolean hasArrows() {
		for (int i = 0; i < this.inventory.size(); i++) {
			if (this.inventory.getStack(i).isOf(Items.ARROW)) {
				return true;
			}
		}
		return false;
	}

	private void consumeArrow() {
		for (int i = 0; i < this.inventory.size(); i++) {
			ItemStack stack = this.inventory.getStack(i);
			if (stack.isOf(Items.ARROW)) {
				stack.decrement(1);
				return;
			}
		}
	}

	@Override
	public void attack(LivingEntity target, float pullProgress) {
		if (!this.hasArrows() || !(this.getWorld() instanceof ServerWorld server)) {
			return;
		}
		ArrowEntity arrow = new ArrowEntity(this.getWorld(), this);
		double dx = target.getX() - this.getX();
		double dy = target.getBodyY(0.3333D) - arrow.getY();
		double dz = target.getZ() - this.getZ();
		double horizontal = Math.sqrt(dx * dx + dz * dz);
		arrow.setVelocity(dx, dy + horizontal * 0.2D, dz, 1.6F,
				(float) (14 - this.getWorld().getDifficulty().getId() * 4));
		arrow.pickupType = PersistentProjectileEntity.PickupPermission.ALLOWED;
		this.consumeArrow();
		this.playSound(SoundEvents.ENTITY_ARROW_SHOOT, 1.0F, 1.0F / (this.getRandom().nextFloat() * 0.4F + 0.8F));
		server.spawnEntity(arrow);
	}

	private void damageHeldTool() {
		ItemStack tool = this.getMainHandStack();
		if (tool.isEmpty() || !(tool.getItem() instanceof ToolItem)) {
			return;
		}
		if (tool.damage(1, this.random, null)) {
			this.playSound(SoundEvents.ENTITY_ITEM_BREAK, 0.8F, 0.8F + this.random.nextFloat() * 0.4F);
			this.equipStack(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
		}
	}

	public boolean isBusy() {
		return this.followEnabled || this.miningEnabled || this.dropRequested;
	}

	private boolean inventoryEmpty() {
		for (int i = 0; i < this.inventory.size(); i++) {
			if (!this.inventory.getStack(i).isEmpty()) {
				return false;
			}
		}
		return true;
	}

	private void dropWholeInventory() {
		for (int i = 0; i < this.inventory.size(); i++) {
			ItemStack stack = this.inventory.getStack(i);
			if (!stack.isEmpty()) {
				dropStack(stack);
				this.inventory.setStack(i, ItemStack.EMPTY);
			}
		}
	}

	private static boolean isValuable(BlockState state) {
		Block block = state.getBlock();
		return block == Blocks.COAL_ORE || block == Blocks.DEEPSLATE_COAL_ORE
				|| block == Blocks.IRON_ORE || block == Blocks.DEEPSLATE_IRON_ORE
				|| block == Blocks.COPPER_ORE || block == Blocks.DEEPSLATE_COPPER_ORE
				|| block == Blocks.GOLD_ORE || block == Blocks.DEEPSLATE_GOLD_ORE
				|| block == Blocks.DIAMOND_ORE || block == Blocks.DEEPSLATE_DIAMOND_ORE
				|| block == Blocks.EMERALD_ORE || block == Blocks.DEEPSLATE_EMERALD_ORE
				|| block == Blocks.LAPIS_ORE || block == Blocks.DEEPSLATE_LAPIS_ORE
				|| block == Blocks.REDSTONE_ORE || block == Blocks.DEEPSLATE_REDSTONE_ORE
				|| state.isIn(BlockTags.LOGS);
	}

	private BlockPos findMineableBlock() {
		BlockPos center = this.getBlockPos();
		if ("wood".equals(this.miningPreference)) {
			BlockPos found = findMatchingBlock(center, st -> st.isIn(BlockTags.LOGS));
			if (found != null) {
				return found;
			}
			found = findMatchingBlockWide(center, st -> st.isIn(BlockTags.LOGS));
			if (found != null) {
				return found;
			}
			return null;
		}
		if ("stone".equals(this.miningPreference)) {
			Predicate<BlockState> stoneLike = st -> isValuable(st) || st.isOf(Blocks.STONE) || st.isOf(Blocks.DEEPSLATE);
			BlockPos found = findExposedMatching(center, 8, 4, 8, stoneLike);
			if (found != null) {
				return found;
			}
			found = findExposedMatching(center, 16, 5, 16, stoneLike);
			if (found != null) {
				return found;
			}
			BlockPos buried = findMatchingBlock(center, stoneLike);
			if (buried == null) {
				buried = findMatchingBlockWide(center, stoneLike);
			}
			if (buried != null) {
				BlockPos cover = findExposedCover(buried);
				if (cover != null) {
					return cover;
				}
			}
			BlockPos below = center.down();
			if (isSafeToDigDown(below)) {
				return below;
			}
			return null;
		}
		BlockPos valuable = findExposedMatching(center, 8, 4, 8, AISteveEntity::isValuable);
		if (valuable != null) {
			return valuable;
		}
		return findExposedMatching(center, 8, 4, 8,
				s -> s.isOf(Blocks.STONE) || s.isOf(Blocks.DEEPSLATE) || s.isOf(Blocks.DIRT)
						|| s.isOf(Blocks.GRASS_BLOCK) || s.isOf(Blocks.COARSE_DIRT) || s.isOf(Blocks.PODZOL)
						|| s.isOf(Blocks.SAND) || s.isOf(Blocks.RED_SAND) || s.isOf(Blocks.GRAVEL));
	}

	private boolean isExposed(BlockPos pos) {
		World world = this.getWorld();
		for (Direction dir : Direction.values()) {
			BlockState n = world.getBlockState(pos.offset(dir));
			if (n.isAir() || n.isOf(Blocks.WATER) || n.isIn(BlockTags.LEAVES)) {
				return true;
			}
		}
		return false;
	}

	private boolean matchesMiningPreference(BlockState state) {
		if ("wood".equals(this.miningPreference)) {
			return state.isIn(BlockTags.LOGS);
		}
		if ("stone".equals(this.miningPreference)) {
			return isValuable(state) || state.isOf(Blocks.STONE) || state.isOf(Blocks.DEEPSLATE)
					|| isCoverState(state);
		}
		return true;
	}

	private static boolean isCoverState(BlockState state) {
		return state.isOf(Blocks.DIRT) || state.isOf(Blocks.GRASS_BLOCK) || state.isOf(Blocks.COARSE_DIRT)
				|| state.isOf(Blocks.PODZOL) || state.isOf(Blocks.SAND) || state.isOf(Blocks.RED_SAND)
				|| state.isOf(Blocks.GRAVEL) || state.isOf(Blocks.DIRT_PATH) || state.isOf(Blocks.CLAY)
				|| state.isOf(Blocks.ROOTED_DIRT) || state.isOf(Blocks.MUD) || state.isOf(Blocks.MOSS_BLOCK)
				|| state.isOf(Blocks.SNOW_BLOCK);
	}

	private boolean isSafeToDigDown(BlockPos below) {
		World world = this.getWorld();
		BlockState state = world.getBlockState(below);
		if (state.isAir() || state.getHardness(world, below) < 0.0F) {
			return false;
		}
		BlockState under = world.getBlockState(below.down());
		if (under.isAir() || under.isOf(Blocks.LAVA)) {
			return false;
		}
		for (BlockPos pos : BlockPos.iterate(below.add(-2, -2, -2), below.add(2, 0, 2))) {
			if (world.getBlockState(pos).isOf(Blocks.LAVA)) {
				return false;
			}
		}
		return true;
	}

	private BlockPos findExposedMatching(BlockPos center, int rx, int ry, int rz, Predicate<BlockState> predicate) {
		BlockPos found = null;
		double best = Double.MAX_VALUE;
		for (BlockPos pos : BlockPos.iterateOutwards(center, rx, ry, rz)) {
			BlockState state = this.getWorld().getBlockState(pos);
			if (state.isAir() || pos.equals(center)) {
				continue;
			}
			if (!predicate.test(state) || !isExposed(pos)) {
				continue;
			}
			double dist = pos.getSquaredDistance(center);
			if (dist < best) {
				found = pos.toImmutable();
				best = dist;
			}
		}
		return found;
	}

	private BlockPos findExposedCover(BlockPos buried) {
		for (int r = 1; r <= 2; r++) {
			BlockPos best = null;
			double bestDist = Double.MAX_VALUE;
			for (BlockPos pos : BlockPos.iterate(buried.add(-r, -r, -r), buried.add(r, r, r))) {
				BlockState state = this.getWorld().getBlockState(pos);
				if (!isCoverState(state) || !isExposed(pos)) {
					continue;
				}
				double dist = this.squaredDistanceTo(pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D);
				if (dist < bestDist) {
					bestDist = dist;
					best = pos.toImmutable();
				}
			}
			if (best != null) {
				return best;
			}
		}
		return null;
	}

	private BlockPos findMatchingBlockWide(BlockPos center, Predicate<BlockState> predicate) {
		BlockPos found = null;
		double best = Double.MAX_VALUE;
		for (BlockPos pos : BlockPos.iterateOutwards(center, 16, 5, 16)) {
			BlockState state = this.getWorld().getBlockState(pos);
			if (state.isAir() || pos.equals(center)) {
				continue;
			}
			if (!predicate.test(state)) {
				continue;
			}
			double dist = pos.getSquaredDistance(center);
			if (dist < best) {
				found = pos.toImmutable();
				best = dist;
			}
		}
		return found;
	}

	private void pillarUpTick() {
		this.getNavigation().stop();
		if (this.isOnGround()) {
			this.pillarBaseY = this.getBlockPos().getY();
			this.setSprinting(true);
			this.jump();
			return;
		}
		if (this.getVelocity().y > 0.05D || this.getY() < this.pillarBaseY + 1.0D) {
			return;
		}
		ItemStack stack = null;
		for (int i = 0; i < this.inventory.size(); i++) {
			ItemStack st = this.inventory.getStack(i);
			if (!st.isEmpty() && st.getItem() instanceof BlockItem) {
				stack = st;
				break;
			}
		}
		if (stack == null) {
			return;
		}
		BlockPos pos = BlockPos.ofFloored(this.getX(), this.pillarBaseY, this.getZ());
		BlockState current = this.getWorld().getBlockState(pos);
		if (current.isReplaceable() && this.getY() >= pos.getY() + 1.0D) {
			BlockState placeState = ((BlockItem) stack.getItem()).getBlock().getDefaultState();
			this.getWorld().setBlockState(pos, placeState);
			stack.decrement(1);
			this.pillarBaseY = pos.getY() + 1;
			this.swingHand(Hand.MAIN_HAND);
			this.playSound(placeState.getSoundGroup().getPlaceSound(), 0.7F, 1.0F);
		}
	}

	private BlockPos findMatchingBlock(BlockPos center, Predicate<BlockState> predicate) {
		BlockPos found = null;
		double best = Double.MAX_VALUE;
		for (BlockPos pos : BlockPos.iterateOutwards(center, 8, 4, 8)) {
			BlockState state = this.getWorld().getBlockState(pos);
			if (state.isAir() || pos.equals(center)) {
				continue;
			}
			if (!predicate.test(state)) {
				continue;
			}
			double dist = pos.getSquaredDistance(center);
			if (dist < best) {
				found = pos.toImmutable();
				best = dist;
			}
		}
		return found;
	}

	private void breakBlockToInventory(BlockPos pos) {
		if (!(this.getWorld() instanceof ServerWorld server)) {
			return;
		}
		BlockState state = this.getWorld().getBlockState(pos);
		BlockEntity blockEntity = this.getWorld().getBlockEntity(pos);
		List<ItemStack> drops = Block.getDroppedStacks(state, server, pos, blockEntity, this, this.getMainHandStack());
		this.getWorld().breakBlock(pos, false, this);
		this.getWorld().syncWorldEvent(null, 2001, pos, Block.getRawIdFromState(state));
		for (ItemStack drop : drops) {
			ItemStack leftover = this.inventory.addStack(drop);
			if (!leftover.isEmpty()) {
				dropStack(leftover);
			}
		}
		damageHeldTool();
	}

	class FollowPlayerGoal extends Goal {
		private final AISteveEntity steve;
		private final double speed;
		private PlayerEntity target;
		private int recalc;

		FollowPlayerGoal(AISteveEntity steve, double speed) {
			this.steve = steve;
			this.speed = speed;
			this.setControls(EnumSet.of(Goal.Control.MOVE));
		}

		@Override
		public boolean canStart() {
			if (!followEnabled) {
				return false;
			}
			this.target = steve.getWorld().getClosestPlayer(steve, 32.0D);
			return this.target != null && steve.squaredDistanceTo(this.target) > 16.0D;
		}

		@Override
		public boolean shouldContinue() {
			return followEnabled && this.target != null && this.target.isAlive();
		}

		@Override
		public void start() {
			this.recalc = 0;
		}

		@Override
		public void stop() {
			this.target = null;
			steve.getNavigation().stop();
		}

		@Override
		public void tick() {
			if (this.target == null) {
				return;
			}
			double distSq = steve.squaredDistanceTo(this.target);
			if (distSq < 6.25D) {
				steve.getNavigation().stop();
				steve.setSprinting(false);
				return;
			}
			if (--this.recalc <= 0) {
				this.recalc = 10;
				steve.getNavigation().startMovingTo(this.target, this.speed);
				if (steve.getNavigation().isIdle()) {
					steve.getMoveControl().moveTo(this.target.getX(), this.target.getY(), this.target.getZ(), this.speed);
				}
			}
		}
	}

	class MineGoal extends Goal {
		private final AISteveEntity steve;
		private BlockPos primaryTarget;
		private BlockPos currentTarget;
		private int progress;
		private int cooldown;

		MineGoal(AISteveEntity steve) {
			this.steve = steve;
			this.setControls(EnumSet.of(Goal.Control.MOVE, Goal.Control.LOOK));
		}

		@Override
		public boolean canStart() {
			if (!miningEnabled) {
				return false;
			}
			if (this.cooldown > 0) {
				this.cooldown--;
				return false;
			}
			this.primaryTarget = findMineableBlock();
			this.currentTarget = this.primaryTarget;
			return this.primaryTarget != null;
		}

		@Override
		public boolean shouldContinue() {
			return miningEnabled && this.primaryTarget != null
					&& !steve.getWorld().getBlockState(this.primaryTarget).isAir()
					&& matchesMiningPreference(steve.getWorld().getBlockState(this.primaryTarget));
		}

		@Override
		public void start() {
			this.progress = 0;
			if (this.primaryTarget != null) {
				equipFor(steve.getWorld().getBlockState(this.primaryTarget));
			}
		}

		@Override
		public void stop() {
			this.progress = 0;
			this.cooldown = 10;
			this.primaryTarget = null;
			this.currentTarget = null;
		}


		@Override
		public void tick() {
			if (this.cooldown > 0) {
				this.cooldown--;
			}
			if (this.primaryTarget == null) {
				return;
			}
			if (this.currentTarget != null && steve.getWorld().getBlockState(this.currentTarget).isAir()) {
				if (this.currentTarget.equals(this.primaryTarget)) {
					return;
				}
				this.currentTarget = this.primaryTarget;
				this.progress = 0;
			}
			if (this.currentTarget == null) {
				return;
			}
			BlockPos pos = this.currentTarget;
			if (pos.equals(this.primaryTarget)) {
				BlockPos leaf = findBlockingLeaf(this.primaryTarget);
				if (leaf != null) {
					this.currentTarget = leaf;
					this.progress = 0;
					pos = leaf;
				}
			}
			double distSq = pos.getSquaredDistance(steve.getX(), steve.getY(), steve.getZ());
			steve.getLookControl().lookAt(pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D);
			double reach = steve.getEyePos().distanceTo(Vec3d.ofCenter(pos));
			if (reach > 4.5D) {
				approach(pos, distSq);
				if (steve.getNavigation().isIdle()
						&& Math.abs(pos.getX() + 0.5D - steve.getX()) < 1.2D
						&& Math.abs(pos.getZ() + 0.5D - steve.getZ()) < 1.2D
						&& pos.getY() > steve.getY()) {
					steve.pillarUpTick();
				}
				return;
			}
			steve.setSprinting(false);
			steve.getNavigation().stop();
			this.progress++;
			if (this.progress % 5 == 0) {
				steve.swingHand(Hand.MAIN_HAND);
			}
			if (steve.getWorld() instanceof ServerWorld server && this.progress % 4 == 0) {
				server.spawnParticles(ParticleTypes.CRIT, pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D,
						2, 0.2D, 0.2D, 0.2D, 0.02D);
			}
			BlockState targetState = steve.getWorld().getBlockState(pos);
			if (this.progress >= mineTime(targetState)) {
				boolean wasLog = targetState.isIn(BlockTags.LOGS);
				BlockPos above = pos.up();
				boolean logAbove = steve.getWorld().getBlockState(above).isIn(BlockTags.LOGS);
				breakBlockToInventory(pos);
				this.progress = 0;
				if (wasLog && logAbove) {
					this.primaryTarget = above;
					this.currentTarget = above;
				} else if (pos.equals(this.primaryTarget)) {
					this.primaryTarget = null;
				} else {
					this.currentTarget = this.primaryTarget;
				}
			}
		}

		private int mineTime(BlockState state) {
			if (state.isIn(BlockTags.LEAVES)) {
				return 6;
			}
			return steve.getMainHandStack().isSuitableFor(state) ? 12 : MINE_TIME_TICKS;
		}

		private BlockPos findBlockingLeaf(BlockPos target) {
			Vec3d from = steve.getEyePos();
			Vec3d to = Vec3d.ofCenter(target);
			int steps = (int) Math.ceil(from.distanceTo(to)) + 1;
			for (int i = 1; i < steps; i++) {
				Vec3d point = from.add(to.subtract(from).multiply((double) i / steps));
				BlockPos pos = BlockPos.ofFloored(point);
				if (pos.equals(target)) {
					continue;
				}
				BlockState state = steve.getWorld().getBlockState(pos);
				if (state.isIn(BlockTags.LEAVES)) {
					return pos.toImmutable();
				}
			}
			return null;
		}

		private void approach(BlockPos pos, double distSq) {
			double speed = distSq <= 6.76D ? 1.3D : 1.1D;
			steve.setSprinting(distSq <= 6.76D);
			steve.getNavigation().startMovingTo(pos.getX() + 0.5D, pos.getY(), pos.getZ() + 0.5D, speed);
			if (steve.getNavigation().isIdle()) {
				steve.getMoveControl().moveTo(pos.getX() + 0.5D, pos.getY(), pos.getZ() + 0.5D, speed);
			}
		}
	}

	class PickupItemGoal extends Goal {
		private final AISteveEntity steve;
		private final double speed;
		private ItemEntity targetItem;

		PickupItemGoal(AISteveEntity steve, double speed) {
			this.steve = steve;
			this.speed = speed;
			this.setControls(EnumSet.of(Goal.Control.MOVE));
		}

		@Override
		public boolean canStart() {
			this.targetItem = findItem();
			return this.targetItem != null;
		}

		@Override
		public boolean shouldContinue() {
			return this.targetItem != null && this.targetItem.isAlive();
		}

		@Override
		public void stop() {
			this.targetItem = null;
		}

		@Override
		public void tick() {
			if (this.targetItem == null) {
				return;
			}
			double distSq = steve.squaredDistanceTo(this.targetItem);
			if (distSq < 0.5D) {
				collect(this.targetItem);
				this.targetItem = null;
				return;
			}
			if (distSq < 6.25D) {
				Vec3d toSteve = steve.getPos().add(0.0D, 0.8D, 0.0D).subtract(this.targetItem.getPos());
				double pull = Math.min(0.35D, toSteve.length() * 0.18D);
				this.targetItem.setVelocity(toSteve.normalize().multiply(pull));
				this.targetItem.velocityModified = true;
				steve.getNavigation().stop();
				return;
			}
			steve.getNavigation().startMovingTo(this.targetItem, this.speed);
		}

		private ItemEntity findItem() {
			List<ItemEntity> items = steve.getWorld().getEntitiesByClass(ItemEntity.class,
					steve.getBoundingBox().expand(10.0D), e -> e.isAlive() && !e.cannotPickup());
			return items.stream()
					.min(Comparator.comparingDouble(steve::squaredDistanceTo))
					.orElse(null);
		}

		private void collect(ItemEntity item) {
			ItemStack stack = item.getStack().copy();
			ItemStack leftover = inventory.addStack(stack);
			if (leftover.isEmpty()) {
				item.discard();
			} else {
				item.setStack(leftover);
			}
			steve.getWorld().playSound(null, steve.getBlockPos(), SoundEvents.ENTITY_ITEM_PICKUP,
					SoundCategory.PLAYERS, 0.3F, 1.0F);
			steve.autoEquip();
		}
	}

	class EatToHealGoal extends Goal {
		private final AISteveEntity steve;
		private ItemStack food;
		private int foodSlot = -1;
		private int ticks;

		EatToHealGoal(AISteveEntity steve) {
			this.steve = steve;
			this.setControls(EnumSet.of(Goal.Control.MOVE, Goal.Control.LOOK));
		}

		@Override
		public boolean canStart() {
			if (steve.getHealth() >= steve.getMaxHealth() - 4.0F) {
				return false;
			}
			this.food = findFood();
			return this.food != null;
		}

		@Override
		public boolean shouldContinue() {
			return this.food != null && !this.food.isEmpty() && steve.getHealth() < steve.getMaxHealth();
		}

		@Override
		public void start() {
			this.ticks = 0;
		}

		@Override
		public void stop() {
			this.food = null;
			this.foodSlot = -1;
		}

		@Override
		public void tick() {
			steve.getNavigation().stop();
			this.ticks++;
			if (this.ticks % 5 == 0) {
				steve.swingHand(Hand.MAIN_HAND);
			}
			if (this.ticks >= 32) {
				FoodComponent component = this.food.getItem().getFoodComponent();
				if (component != null) {
					steve.heal(Math.max(2.0F, component.getHunger()));
				}
				steve.playSound(SoundEvents.ENTITY_GENERIC_EAT, 1.0F, 1.0F);
				if (this.foodSlot >= 0) {
					inventory.removeStack(this.foodSlot, 1);
				}
				this.food = null;
				this.foodSlot = -1;
			}
		}

		private ItemStack findFood() {
			for (int i = 0; i < inventory.size(); i++) {
				ItemStack stack = inventory.getStack(i);
				if (!stack.isEmpty() && stack.isFood()) {
					this.foodSlot = i;
					return stack;
				}
			}
			this.foodSlot = -1;
			return null;
		}
	}

	class RetaliationGoal extends Goal {
		private final AISteveEntity steve;
		private PlayerEntity target;
		private int attackCooldown;

		RetaliationGoal(AISteveEntity steve) {
			this.steve = steve;
			this.setControls(EnumSet.of(Goal.Control.MOVE, Goal.Control.LOOK));
		}

		@Override
		public boolean canStart() {
			if (revengeStrikesLeft <= 0 || revengePlayerId == null) {
				return false;
			}
			PlayerEntity player = steve.getWorld().getPlayerByUuid(revengePlayerId);
			if (player == null || !player.isAlive()) {
				revengeStrikesLeft = 0;
				return false;
			}
			this.target = player;
			return true;
		}

		@Override
		public boolean shouldContinue() {
			return revengeStrikesLeft > 0 && this.target != null && this.target.isAlive();
		}

		@Override
		public void stop() {
			this.target = null;
			this.attackCooldown = 0;
		}

		@Override
		public void tick() {
			if (this.target == null) {
				return;
			}
			steve.getLookControl().lookAt(this.target, 30.0F, 30.0F);
			if (steve.squaredDistanceTo(this.target) > 2.5D) {
				steve.getNavigation().startMovingTo(this.target, 1.2D);
				return;
			}
			steve.getNavigation().stop();
			if (--this.attackCooldown <= 0) {
				this.attackCooldown = 20;
				steve.swingHand(Hand.MAIN_HAND);
				if (steve.tryAttack(this.target)) {
					revengeStrikesLeft--;
				}
			}
		}
	}

	class FleeGoal extends Goal {
		private final AISteveEntity steve;
		private HostileEntity threat;
		private int recalc;

		FleeGoal(AISteveEntity steve) {
			this.steve = steve;
			this.setControls(EnumSet.of(Goal.Control.MOVE, Goal.Control.LOOK));
		}

		@Override
		public boolean canStart() {
			if (steve.getHealth() > 8.0F) {
				return false;
			}
			this.threat = (HostileEntity) steve.findNearestMonster(12.0D);
			return this.threat != null;
		}

		@Override
		public boolean shouldContinue() {
			return steve.getHealth() < 12.0F && this.threat != null && this.threat.isAlive()
					&& steve.squaredDistanceTo(this.threat) < 144.0D;
		}

		@Override
		public void start() {
			this.recalc = 0;
			steve.setTarget(null);
			if (steve.random.nextFloat() < 0.4F) {
				steve.say("Мне страшно, отступаю!");
			}
		}

		@Override
		public void stop() {
			this.threat = null;
		}

		@Override
		public void tick() {
			if (this.threat == null) {
				return;
			}
			steve.setTarget(null);
			if (--this.recalc <= 0) {
				this.recalc = 10;
				Vec3d away = steve.getPos().subtract(this.threat.getPos()).normalize().multiply(10.0D);
				Vec3d dest = steve.getPos().add(away);
				steve.setSprinting(true);
				steve.getNavigation().startMovingTo(dest.x, dest.y, dest.z, 1.35D);
				if (steve.getNavigation().isIdle()) {
					steve.getMoveControl().moveTo(dest.x, dest.y, dest.z, 1.35D);
				}
			}
		}
	}

	class ShootBowGoal extends Goal {
		private final AISteveEntity steve;
		private LivingEntity target;
		private int cooldown = 20;

		ShootBowGoal(AISteveEntity steve) {
			this.steve = steve;
			this.setControls(EnumSet.of(Goal.Control.MOVE, Goal.Control.LOOK));
		}

		@Override
		public boolean canStart() {
			if (!steve.getMainHandStack().isOf(Items.BOW) || !steve.hasArrows()) {
				return false;
			}
			this.target = steve.getTarget();
			return this.target != null && this.target.isAlive();
		}

		@Override
		public boolean shouldContinue() {
			return this.target != null && this.target.isAlive()
					&& steve.getMainHandStack().isOf(Items.BOW);
		}

		@Override
		public void stop() {
			this.target = null;
		}

		@Override
		public void tick() {
			LivingEntity t = steve.getTarget();
			if (t == null) {
				return;
			}
			steve.getLookControl().lookAt(t, 30.0F, 30.0F);
			if (steve.squaredDistanceTo(t) > 100.0D) {
				steve.getNavigation().startMovingTo(t, 1.1D);
				return;
			}
			steve.getNavigation().stop();
			if (--this.cooldown <= 0) {
				this.cooldown = 40;
				steve.swingHand(Hand.MAIN_HAND);
				steve.attack(t, 1.0F);
			}
		}
	}

	class EscapeGoal extends Goal {
		private final AISteveEntity steve;
		private BlockPos targetBlock;
		private int progress;
		private int scanCooldown = 40;
		private boolean pillarUp;
		private boolean pitMode;
		private int placed;
		private int neededHeight;
		private int brokenCount;
		private int pillarBaseY = Integer.MIN_VALUE;

		EscapeGoal(AISteveEntity steve) {
			this.steve = steve;
			this.setControls(EnumSet.of(Goal.Control.MOVE, Goal.Control.LOOK));
		}

		@Override
		public boolean canStart() {
			if (miningEnabled || inventoryOpen || pauseTicks > 0 || steve.getTarget() != null) {
				return false;
			}
			if (this.scanCooldown > 0) {
				this.scanCooldown--;
				return false;
			}
			this.scanCooldown = 100;
			if (steve.getNavigation().isFollowingPath()) {
				return false;
			}
			if (!isTrapped()) {
				return false;
			}
			int openAbove = countAirAboveHead();
			if (openAbove >= 3) {
				if (canPillarUp()) {
					this.pillarUp = true;
					this.placed = 0;
					this.pillarBaseY = steve.getBlockPos().getY();
					say("Яма! Построю столб и выберусь.");
					return true;
				}
				this.pitMode = true;
			} else {
				this.pitMode = false;
			}
			this.targetBlock = findEscapeBlock();
			if (this.targetBlock != null) {
				say(this.pitMode ? "Яма без блоков — проделаю ступеньку." : "Застряла! Сейчас выберусь.");
				return true;
			}
			return false;
		}

		@Override
		public boolean shouldContinue() {
			if (this.pillarUp) {
				return this.placed < this.neededHeight && this.brokenCount < 40 && isTrapped();
			}
			int maxBreaks = this.pitMode ? 1 : 2;
			return this.targetBlock != null && this.brokenCount < maxBreaks
					&& !steve.getWorld().getBlockState(this.targetBlock).isAir();
		}

		@Override
		public void stop() {
			this.progress = 0;
			this.pillarUp = false;
			this.pitMode = false;
			this.placed = 0;
			this.brokenCount = 0;
			this.targetBlock = null;
			this.scanCooldown = 200;
		}

		@Override
		public void tick() {
			if (this.pillarUp) {
				pillarTick();
				return;
			}
			digTick();
		}

		private boolean isTrapped() {
			BlockPos feet = steve.getBlockPos();
			BlockPos head = feet.up();
			for (Direction dir : Direction.Type.HORIZONTAL) {
				if (steve.getWorld().getBlockState(feet.offset(dir)).isAir()
						&& steve.getWorld().getBlockState(head.offset(dir)).isAir()) {
					return false;
				}
			}
			return true;
		}

		private boolean canPillarUp() {
			if (findPlaceableStack() == null) {
				return false;
			}
			int wallHeight = 6;
			for (Direction dir : Direction.Type.HORIZONTAL) {
				int h = 0;
				BlockPos side = steve.getBlockPos().offset(dir);
				while (h < 6 && !steve.getWorld().getBlockState(side).isAir()) {
					h++;
					side = side.up();
				}
				wallHeight = Math.min(wallHeight, h);
			}
			this.neededHeight = Math.max(1, wallHeight);
			return true;
		}

		private int countAirAboveHead() {
			int open = 0;
			BlockPos above = steve.getBlockPos().up(2);
			for (int i = 0; i < 6; i++) {
				if (!steve.getWorld().getBlockState(above).isAir()) {
					break;
				}
				open++;
				above = above.up();
			}
			return open;
		}

		private ItemStack findPlaceableStack() {
			for (int i = 0; i < inventory.size(); i++) {
				ItemStack stack = inventory.getStack(i);
				if (!stack.isEmpty() && stack.getItem() instanceof BlockItem) {
					return stack;
				}
			}
			return null;
		}

		private void pillarTick() {
			steve.getNavigation().stop();
			if (steve.isOnGround()) {
				this.pillarBaseY = steve.getBlockPos().getY();
				steve.setSprinting(true);
				steve.jump();
				return;
			}
			if (steve.getVelocity().y > 0.05D || steve.getY() < this.pillarBaseY + 1.0D) {
				return;
			}
			ItemStack stack = findPlaceableStack();
			if (stack == null) {
				this.placed = this.neededHeight;
				return;
			}
			BlockPos pos = BlockPos.ofFloored(steve.getX(), this.pillarBaseY, steve.getZ());
			BlockState current = steve.getWorld().getBlockState(pos);
			if (current.isReplaceable() && steve.getY() >= pos.getY() + 1.0D) {
				BlockState placeState = ((BlockItem) stack.getItem()).getBlock().getDefaultState();
				steve.getWorld().setBlockState(pos, placeState);
				stack.decrement(1);
				this.placed++;
				this.pillarBaseY = pos.getY() + 1;
				steve.swingHand(Hand.MAIN_HAND);
				steve.playSound(placeState.getSoundGroup().getPlaceSound(), 0.7F, 1.0F);
			}
		}

		private BlockPos findEscapeBlock() {
			BlockPos feet = steve.getBlockPos();
			BlockPos head = feet.up();
			BlockPos best = null;
			float bestHardness = Float.MAX_VALUE;
			for (Direction dir : Direction.Type.HORIZONTAL) {
				BlockPos[] candidates = this.pitMode
						? new BlockPos[]{feet.offset(dir)}
						: new BlockPos[]{head.offset(dir), feet.offset(dir)};
				for (BlockPos pos : candidates) {
					BlockState state = steve.getWorld().getBlockState(pos);
					if (state.isAir() || state.getHardness(steve.getWorld(), pos) < 0.0F) {
						continue;
					}
					float hardness = state.getHardness(steve.getWorld(), pos);
					if (hardness < bestHardness) {
						bestHardness = hardness;
						best = pos.toImmutable();
					}
				}
			}
			return best;
		}

		private void digTick() {
			if (this.targetBlock == null) {
				return;
			}
			BlockState state = steve.getWorld().getBlockState(this.targetBlock);
			if (state.isAir()) {
				this.targetBlock = findEscapeBlock();
				return;
			}
			equipFor(state);
			steve.getLookControl().lookAt(this.targetBlock.getX() + 0.5D,
					this.targetBlock.getY() + 0.5D, this.targetBlock.getZ() + 0.5D);
			steve.getNavigation().stop();
			this.progress++;
			if (this.progress % 5 == 0) {
				steve.swingHand(Hand.MAIN_HAND);
			}
			int breakTicks = steve.getMainHandStack().isSuitableFor(state) ? 20 : 50;
			if (this.progress >= breakTicks) {
				breakBlockToInventory(this.targetBlock);
				this.brokenCount++;
				this.progress = 0;
				this.targetBlock = findEscapeBlock();
			}
		}
	}

	class ThrowItemGoal extends Goal {
		private final AISteveEntity steve;
		private int ticks;

		ThrowItemGoal(AISteveEntity steve) {
			this.steve = steve;
			this.setControls(EnumSet.of(Goal.Control.MOVE));
		}

		@Override
		public boolean canStart() {
			return dropRequested && !inventoryEmpty();
		}

		@Override
		public boolean shouldContinue() {
			return dropRequested && !inventoryEmpty() && this.ticks < 80;
		}

		@Override
		public void start() {
			this.ticks = 0;
		}

		@Override
		public void stop() {
			if (inventoryEmpty()) {
				dropRequested = false;
			}
		}

		@Override
		public void tick() {
			steve.getNavigation().stop();
			this.ticks++;
			if (this.ticks % 8 != 0) {
				return;
			}
			for (int i = 0; i < inventory.size(); i++) {
				ItemStack stack = inventory.getStack(i);
				if (stack.isEmpty()) {
					continue;
				}
				ItemStack one = stack.split(1);
				ItemEntity dropped = steve.dropStack(one);
				if (dropped != null) {
					Vec3d dir = steve.getRotationVector();
					dropped.setVelocity(dir.x * 0.3D, 0.3D, dir.z * 0.3D);
					dropped.setPickupDelay(40);
				}
				steve.swingHand(Hand.MAIN_HAND);
				break;
			}
			if (inventoryEmpty()) {
				dropRequested = false;
				say("Всё выбросил.");
			}
		}
	}
}
