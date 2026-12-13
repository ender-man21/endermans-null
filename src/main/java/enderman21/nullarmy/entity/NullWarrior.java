package enderman21.nullarmy.entity;

import enderman21.nullarmy.entity.goal.AbilityGoal;
import enderman21.nullarmy.entity.goal.DefendOwnerGoal;
import enderman21.nullarmy.entity.goal.FollowOwnerGoal;
import enderman21.nullarmy.entity.goal.GuardPointGoal;
import enderman21.nullarmy.entity.goal.NullMeleeGoal;
import enderman21.nullarmy.entity.goal.SeekTargetsGoal;
import java.util.UUID;
import enderman21.nullarmy.ArmyRegistry;
import enderman21.nullarmy.NullArmy;
import enderman21.nullarmy.NullConfig;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import enderman21.nullarmy.BaseManager;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.BlockPos;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** Воин Null: подчиняется владельцу, у которого есть Тотем Нулла. */
public class NullWarrior extends PathfinderMob {
	/** Границы личного радиуса, в котором воин бродит у склада в режиме Rest (блоки). */
	private static final int REST_RADIUS_MIN = 10;
	private static final int REST_RADIUS_MAX = 30;

	public enum Mode {
		/** GUARD: пост NPC (стражи Purgatory, восставшая армия); REST: игроки отправляют армию на склад; ATTACK больше не используется (оставлен ради номеров в старых сохранениях). */
		/** CHASE: преследуют цель владельца (пока не бьёт никого, идут как FOLLOW); SCATTER: рассредоточиваются по площади вокруг владельца. */
		FOLLOW, HOLD, GUARD, ATTACK, CURSOR, REST, CHASE, SCATTER;

		public Mode next() {
			// ATTACK ставится только приказом на цель, в цикл не входит
			return switch (this) {
				case FOLLOW -> HOLD;
				case HOLD -> GUARD;
				default -> FOLLOW;
			};
		}

		public String translationKey() {
			return "mode.endermans-null." + name().toLowerCase();
		}

		public static Mode byId(int id) {
			Mode[] values = values();
			return values[Math.floorMod(id, values.length)];
		}
	}

	/** Ранги из лора: Soldier (отделка netherite), General (redstone), Commander (quartz, один на тотем). */
	public enum Rank {
		SOLDIER, GENERAL, COMMANDER;

		public static Rank byId(int id) {
			Rank[] values = values();
			return id >= 0 && id < values.length ? values[id] : SOLDIER;
		}

		public String translationKey() {
			return "rank.endermans-null." + name().toLowerCase();
		}
	}

	/** Режимы командира: действует с армией (булава), разведка (невидим, подсвечивает врагов), охрана владельца. */
	public enum CommanderMode {
		LEAD, SURVEY, PROTECT;

		public static CommanderMode byId(int id) {
			CommanderMode[] values = values();
			return id >= 0 && id < values.length ? values[id] : LEAD;
		}

		public String translationKey() {
			return "commander.endermans-null." + name().toLowerCase();
		}
	}

	public enum Formation {
		CIRCLE, SQUARE, TRIANGLE, LINE, COLUMN;

		public String translationKey() {
			return "formation.endermans-null." + name().toLowerCase();
		}

		public static Formation byId(int id) {
			Formation[] values = values();
			return values[Math.floorMod(id, values.length)];
		}
	}

	public enum Behavior {
		PASSIVE, NEUTRAL, AGGRESSIVE, RAID, PACIFIST;

		public String translationKey() {
			return "behavior.endermans-null." + name().toLowerCase();
		}

		public static Behavior byId(int id) {
			Behavior[] values = values();
			return values[Math.floorMod(id, values.length)];
		}
	}

	/** Поведения, доступные командиру (индекс хранится в CommanderStore и в маске меню). */
	public static final Behavior[] COMMANDER_BEHAVIORS = {Behavior.PACIFIST, Behavior.PASSIVE, Behavior.AGGRESSIVE, Behavior.RAID};

	private static final EntityDataAccessor<Integer> DATA_MODE =
			SynchedEntityData.defineId(NullWarrior.class, EntityDataSerializers.INT);

	@Nullable
	private UUID ownerUuid;
	@Nullable
	private BlockPos guardPos;
	/** id армии (скрытая метка на Тотеме Нулла). */
	private String armyId = "";
	/** На каком расстоянии от владельца держаться (блоки). */
	private int followDistance = NullArmy.DEFAULT_DISTANCE;
	private float lastHealth = -1.0F;
	private Formation formation = Formation.CIRCLE;
	private Behavior behavior = Behavior.NEUTRAL;
	private Rank rank = Rank.SOLDIER;
	private int group;
	/** Режим командира (только для ранга COMMANDER): Lead, Survey, Protect. */
	private CommanderMode commanderMode = CommanderMode.LEAD;
	/** Версия выданной экипировки (см. NullGear.VERSION): старым воинам один раз обновляем чары. */
	private int gearVersion = 0;
	private int slotIndex = 0;
	private int slotCount = 1;
	/** Тиков с последнего полученного урона (для регенерации). */
	private int sinceHurt = 0;
	/** Бежит «в припрыжку» (прыгает на каждом шаге, как игрок с bunny hop), пока длится спринт. */
	private boolean hopping = false;
	/** Командир в Lead держит булаву (true) или меч (после удара по одиночной цели); не сохраняется. */
	private boolean maceDrawn = false;
	/** Тик, когда булава была достана (чтобы не убирать её посреди способности). */
	private int maceDrawnAt = 0;
	/** Босс сейчас в прыжке с булавой (оружие не трогаем). */
	public boolean bossCombo = false;
	/** Командир-носитель: id армии, чей тотем он несёт (пусто, если не несёт). */
	private String bearerArmy = "";

	public NullWarrior(EntityType<? extends NullWarrior> entityType, Level level) {
		super(entityType, level);
		if (!this.isGuard()) {
			this.setPersistenceRequired();
		}
	}

	public static AttributeSupplier.Builder createAttributes() {
		return PathfinderMob.createMobAttributes()
				.add(Attributes.MAX_HEALTH, 30.0)
				.add(Attributes.MOVEMENT_SPEED, 0.32)
				.add(Attributes.ATTACK_DAMAGE, 3.0)
				.add(Attributes.FOLLOW_RANGE, 40.0)
				.add(Attributes.KNOCKBACK_RESISTANCE, 0.1);
	}

	/** Страж Purgatory (тип null_guard): без владельца, нападает на игроков, исчезает вдали от них. */
	public static AttributeSupplier.Builder createGuardAttributes() {
		return createAttributes()
				.add(Attributes.MAX_HEALTH, 40.0)
				.add(Attributes.ATTACK_DAMAGE, 5.0);
	}

	public static AttributeSupplier.Builder createBossAttributes() {
		return createAttributes()
				.add(Attributes.MAX_HEALTH, 400.0)
				.add(Attributes.ATTACK_DAMAGE, 9.0)
				.add(Attributes.KNOCKBACK_RESISTANCE, 0.8);
	}

	public boolean isGuard() {
		return this.getType() == enderman21.nullarmy.ModEntities.NULL_GUARD;
	}

	/** Неуязвимость босса в кабинете и во время всплеска тотема (свой флаг, сохраняется). */
	private boolean shielded = false;

	public boolean isShielded() {
		return this.shielded;
	}

	public void setShielded(boolean shielded) {
		this.shielded = shielded;
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		if (this.shielded) {
			return false;
		}
		boolean hurt = super.hurtServer(level, source, amount);
		if (hurt && source.getEntity() instanceof LivingEntity attacker) {
			this.answerHit(attacker);
		}
		return hurt;
	}

	private int lastSwitchTick = -1000;

	/** Участвует ли воин в общем агро армии (подтяжка на помощь, смена цели): служащий воин без особого приказа. */
	public boolean takesPartInGroupAggro() {
		if (this.armyId.isEmpty() || this.isCommander() || this.isBoss() || this.isGuard() || this.isSurveying()
				|| this.huntTarget != null || (this.wraith && !this.summonedWraith)) {
			return false;
		}
		if (this.behavior == Behavior.PASSIVE || this.behavior == Behavior.PACIFIST || this.getMode() == Mode.HOLD) {
			return false;
		}
		return true;
	}

	public boolean sameArmy(NullWarrior other) {
		return !this.armyId.isEmpty() && this.armyId.equals(other.armyId);
	}

	/**
	 * Воин отвечает на удар: без цели берёт обидчика, а если занят далёким врагом, переключается на того, кто бьёт его сейчас
	 * (не чаще раза в 2 секунды). Пацифист не отвечает никогда, остальные защищаются даже в режиме Passive.
	 */
	private void answerHit(LivingEntity attacker) {
		if (this.level().isClientSide() || attacker == this || !this.isAlive() || this.behavior == Behavior.PACIFIST
				|| this.isCommander() || this.isBoss() || this.isGuard() || this.isSurveying()
				|| this.huntTarget != null || (this.wraith && !this.summonedWraith)
				|| !this.canAttack(attacker) || !enderman21.nullarmy.entity.goal.NullMeleeGoal.canEngage(this, attacker)) {
			return;
		}
		LivingEntity current = this.getTarget();
		if (current == null || !current.isAlive()) {
			this.setTarget(attacker);
			this.lastSwitchTick = this.tickCount;
		} else if (current != attacker && this.tickCount - this.lastSwitchTick >= 40
				&& this.distanceTo(current) > this.distanceTo(attacker) + 3.0F) {
			this.setTarget(attacker);
			this.lastSwitchTick = this.tickCount;
		}
	}

	/**
	 * Поворачивает курс (тело и голову) к направлению dir не быстрее maxTurn градусов за тик. Ванильное планирование
	 * тянет скорость по курсу сущности (yRot), а взгляд моба (LookControl) его не меняет: без этого он летел прямо
	 * по курсу, с которым взлетел. Ограниченная скорость поворота даёт и естественный вираж.
	 */
	public void steerYaw(Vec3 dir, float maxTurn) {
		if (dir.x * dir.x + dir.z * dir.z < 1.0e-6) {
			return;
		}
		float target = (float) (Math.atan2(dir.z, dir.x) * 180.0 / Math.PI) - 90.0F;
		float yaw = net.minecraft.util.Mth.approachDegrees(this.getYRot(), target, maxTurn);
		this.setYRot(yaw);
		this.yBodyRot = yaw;
		this.yHeadRot = yaw;
	}

	/** Включает планирование на элитрах (у LivingEntity нет публичного старта, это общий флаг 7; выключает stopFallFlying). */
	public void startGliding() {
		this.setSharedFlag(7, true);
	}

	/** JamatoP (тип null_boss). */
	public boolean isBoss() {
		return this.getType() == enderman21.nullarmy.ModEntities.NULL_BOSS;
	}

	/** Нападает на игроков сам: стражи Purgatory и босс. */
	public boolean hostileToPlayers() {
		return this.isGuard() || this.isBoss();
	}

	private boolean deathAnnounced;

	/** Сообщение о смерти с именем и причиной (как у игроков) и звук Wither Spawn для всех в измерении. */
	private void announceDeath() {
		if (this.deathAnnounced || !(this.level() instanceof ServerLevel serverLevel)) {
			return;
		}
		this.deathAnnounced = true;
		if (NullConfig.deathMessages && serverLevel.getServer() != null) {
			serverLevel.getServer().getPlayerList().broadcastSystemMessage(this.getCombatTracker().getDeathMessage(), false);
		}
		if (NullConfig.deathSound) {
			serverLevel.globalLevelEvent(1023, this.blockPosition(), 0);
		}
	}

	private boolean stasis;
	private boolean stasisPending;

	public boolean hasStasis() {
		return this.stasis;
	}

	/** Включает или снимает тотем-стазис: тотем в левой руке вместо щита (и обратно). */
	public void setStasis(boolean on) {
		this.stasis = on;
		if (on) {
			this.stopUsingItem();
			this.setItemSlot(EquipmentSlot.OFFHAND, NullGear.stasisTotem());
		} else {
			NullGear.giveShield(this);
		}
	}

	/** Тотем сработал: воин не умирает, получает эффекты тотема и на следующем тике переносится на склад. */
	private void triggerStasis() {
		this.setHealth(1.0F);
		this.removeAllEffects();
		this.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.REGENERATION, 900, 1));
		this.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.ABSORPTION, 100, 1));
		this.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.FIRE_RESISTANCE, 800, 0));
		this.level().broadcastEntityEvent(this, (byte) 35);
		this.setStasis(false);
		this.stasisPending = true;
	}

	/** Переносит воина на склад армии (в том числе в другое измерение), заранее загружая чанк склада. */
	private void stasisTeleport() {
		if (!(this.level() instanceof ServerLevel here) || here.getServer() == null) {
			return;
		}
		BlockPos c = BaseManager.center(this.armyId);
		String dim = BaseManager.dimOf(this.armyId);
		if (c == null) {
			return;
		}
		ServerLevel dest = null;
		for (ServerLevel l : here.getServer().getAllLevels()) {
			if (ArmyRegistry.dimKey(l).equals(dim)) {
				dest = l;
			}
		}
		if (dest == null) {
			return;
		}
		dest.getChunk(c);
		Vec3 landing = Vec3.atBottomCenterOf(c.above());
		here.sendParticles(net.minecraft.core.particles.ParticleTypes.PORTAL, this.getX(), this.getY() + 1.0, this.getZ(), 30, 0.4, 0.8, 0.4, 0.3);
		here.playSound(null, this.getX(), this.getY(), this.getZ(), net.minecraft.sounds.SoundEvents.ENDERMAN_TELEPORT,
				net.minecraft.sounds.SoundSource.HOSTILE, 1.0F, 1.0F);
		Entity result = this;
		if (dest == here) {
			this.setPos(landing.x, landing.y, landing.z);
		} else {
			Entity moved = this.teleport(new net.minecraft.world.level.portal.TeleportTransition(dest, landing, Vec3.ZERO,
					this.getYRot(), this.getXRot(), net.minecraft.world.level.portal.TeleportTransition.DO_NOTHING));
			if (moved != null) {
				result = moved;
			}
		}
		result.fallDistance = 0.0;
		if (result instanceof NullWarrior w) {
			w.getNavigation().stop();
			ArmyRegistry.update(w);
		}
		dest.sendParticles(net.minecraft.core.particles.ParticleTypes.PORTAL, landing.x, landing.y + 1.0, landing.z, 30, 0.4, 0.8, 0.4, 0.3);
		dest.playSound(null, landing.x, landing.y, landing.z, net.minecraft.sounds.SoundEvents.ENDERMAN_TELEPORT,
				net.minecraft.sounds.SoundSource.HOSTILE, 1.0F, 1.0F);
	}

	@Override
	public void die(DamageSource source) {
		// JamatoP не умирает: на нуле здоровья срабатывает второй обычный тотем, он исчезает (для сервера удаляется),
		// а Тотем Нулла остаётся лежать на земле
		if (this.isBoss() && this.level() instanceof ServerLevel bossLevel) {
			bossLevel.broadcastEntityEvent(this, (byte) 35);
			bossLevel.sendParticles(net.minecraft.core.particles.ParticleTypes.PORTAL, this.getX(), this.getY() + 1.0, this.getZ(), 60, 0.5, 1.0, 0.5, 0.4);
			bossLevel.playSound(null, this.getX(), this.getY(), this.getZ(), net.minecraft.sounds.SoundEvents.ENDERMAN_TELEPORT,
					net.minecraft.sounds.SoundSource.HOSTILE, 1.5F, 0.7F);
			enderman21.nullarmy.world.JamatoFight.onBossDeath(bossLevel, this);
			this.discard();
			return;
		}
		if (this.wraith && this.spareTotem && !this.level().isClientSide() && !source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			this.spareTotem = false;
			this.setHealth(1.0F);
			this.removeAllEffects();
			this.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.REGENERATION, 900, 1));
			this.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.ABSORPTION, 100, 1));
			this.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.INVISIBILITY,
					net.minecraft.world.effect.MobEffectInstance.INFINITE_DURATION, 0, false, true));
			this.level().broadcastEntityEvent(this, (byte) 35);
			return;
		}
		if (this.stasis && !this.level().isClientSide() && !source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			this.triggerStasis();
			return;
		}
		if (!this.level().isClientSide() && !this.armyId.isEmpty()) {
			enderman21.nullarmy.api.NullApiEvents.WARRIOR_DIED.invoker().onDied(this.armyId, this.getUUID());
		}
		announceDeath();
		super.die(source);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(DATA_MODE, Mode.FOLLOW.ordinal());
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(0, new FloatGoal(this));
		// Двери открывают как игроки
		if (this.getNavigation() instanceof net.minecraft.world.entity.ai.navigation.GroundPathNavigation ground) {
			ground.setCanOpenDoors(true);
		}
		this.goalSelector.addGoal(1, new net.minecraft.world.entity.ai.goal.OpenDoorGoal(this, true));
		this.goalSelector.addGoal(1, new enderman21.nullarmy.entity.goal.WorkGoal(this));
		this.goalSelector.addGoal(1, new enderman21.nullarmy.entity.goal.BuildGoal(this));
		this.goalSelector.addGoal(2, new enderman21.nullarmy.entity.goal.HaulLootGoal(this));
		this.goalSelector.addGoal(0, new enderman21.nullarmy.entity.goal.FetchTotemGoal(this));
		this.goalSelector.addGoal(0, new enderman21.nullarmy.entity.goal.HuntStalkGoal(this));
		// Все способности (блинк-удар командира, комбо Jamato и т.д.) запускает одна цель по реестру AbilityRegistry
		this.goalSelector.addGoal(0, new AbilityGoal(this));
		this.goalSelector.addGoal(0, new enderman21.nullarmy.entity.goal.PassiveAbilityGoal(this));
		this.goalSelector.addGoal(0, new enderman21.nullarmy.entity.goal.BossArmsGoal(this));
		this.goalSelector.addGoal(0, new enderman21.nullarmy.entity.goal.SurveyFlightGoal(this));
		this.goalSelector.addGoal(0, new enderman21.nullarmy.entity.goal.SurveyFlightGoal(this, true));
		this.goalSelector.addGoal(1, new enderman21.nullarmy.entity.goal.SurveyRoamGoal(this));
		this.goalSelector.addGoal(1, new NullMeleeGoal(this, 1.2D));
		this.goalSelector.addGoal(2, new FollowOwnerGoal(this, 1.15D));
		this.goalSelector.addGoal(3, new GuardPointGoal(this, 1.0D));
		this.goalSelector.addGoal(4, new LookAtPlayerGoal(this, Player.class, 8.0F));
		this.goalSelector.addGoal(5, new RandomLookAroundGoal(this));

		this.targetSelector.addGoal(0, new enderman21.nullarmy.entity.goal.ChaseOwnerTargetGoal(this));
		this.targetSelector.addGoal(1, new DefendOwnerGoal(this, true));
		this.targetSelector.addGoal(2, new DefendOwnerGoal(this, false));
		this.targetSelector.addGoal(3, new HurtByTargetGoal(this, NullWarrior.class));
		this.targetSelector.addGoal(4, new enderman21.nullarmy.entity.goal.AssistAllyGoal(this));
		this.targetSelector.addGoal(5, new SeekTargetsGoal(this));
		if (this.hostileToPlayers()) {
			this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
		}
	}

	@Override
	public void tick() {
		super.tick();
		if (!this.level().isClientSide()) {
			this.serverTickExtras();
			// Юниты не подбирают предметы сами (тотем забирает только мятежный командир через capture, лут носит HaulLootGoal)
			if (this.canPickUpLoot()) {
				this.setCanPickUpLoot(false);
			}
		}
		if (!this.level().isClientSide()) {
			if (this.gearVersion < NullGear.VERSION) {
				NullGear.refresh(this);
			}
			this.regenerate();
			this.playerLikeMovement();
		}
		if (!this.level().isClientSide() && this.getMode() == Mode.REST) {
			this.restTick();
		}
	}

	/**
	 * Движение как у игрока: вместо ускорения скорости цели воин включает настоящий спринт
	 * (как у игрока, +30% к скорости и частицы) только на длинных отрезках пути или в погоне
	 * за целью, а на бегу иногда прыгает: то одиночным прыжком, то серией прыжков (bunny hop).
	 */
	private void playerLikeMovement() {
		boolean moving = !this.getNavigation().isDone();
		LivingEntity target = this.getTarget();
		boolean want;
		if (target != null && target.isAlive()) {
			want = this.distanceToSqr(target) > 9.0;
		} else if (moving && this.getNavigation().getTargetPos() != null) {
			double dist = Math.sqrt(this.getNavigation().getTargetPos().distToCenterSqr(this.position()));
			// гистерезис: начинает спринт на дальнем пути, прекращает только вблизи цели
			want = dist > (this.isSprinting() ? 3.0 : 8.0);
		} else {
			want = false;
		}
		if (this.isInWater() || this.isPassenger()) {
			want = false;
		}
		if (want != this.isSprinting()) {
			this.setSprinting(want);
			if (want) {
				this.hopping = this.getRandom().nextFloat() < 0.35F;
			}
		}
		if (this.isSprinting() && this.onGround() && this.runningStraight(target)
				&& (this.hopping || this.getRandom().nextInt(70) == 0)) {
			this.getJumpControl().jump();
		}
	}

	/**
	 * Прыгать на бегу можно только на прямой: цель далеко (больше 10 блоков) и воин бежит почти точно
	 * на неё. В воздухе мобом не повернуть, поэтому прыжок в поворотах и рядом с целью даёт занос и зигзаги.
	 */
	private boolean runningStraight(@Nullable LivingEntity target) {
		Vec3 goal;
		if (target != null && target.isAlive()) {
			goal = target.position();
		} else if (this.getNavigation().getTargetPos() != null) {
			goal = Vec3.atCenterOf(this.getNavigation().getTargetPos());
		} else {
			return false;
		}
		double dx = goal.x - this.getX();
		double dz = goal.z - this.getZ();
		double dist = Math.sqrt(dx * dx + dz * dz);
		Vec3 v = this.getDeltaMovement();
		double speed = Math.sqrt(v.x * v.x + v.z * v.z);
		if (dist < 10.0 || speed < 0.05) {
			return false;
		}
		return (dx * v.x + dz * v.z) / (dist * speed) > 0.97;
	}

	/**
	 * Регенерация: 8 секунд без урона, затем 1 HP каждые 3 секунды,
	 * рядом с владельцем (до 8 блоков) вдвое быстрее.
	 */
	private void regenerate() {
		float health = this.getHealth();
		if (this.lastHealth >= 0 && health < this.lastHealth - 0.001F) {
			this.sinceHurt = 0;
		} else {
			this.sinceHurt++;
		}
		this.lastHealth = health;
		if (this.sinceHurt < 160 || health >= this.getMaxHealth()) {
			return;
		}
		Player owner = this.getOwner();
		int interval = (owner != null && this.distanceToSqr(owner) < 64.0) ? 30 : 60;
		if (this.tickCount % interval == 0) {
			this.heal(1.0F);
			this.lastHealth = this.getHealth();
		}
	}

	/** Булава только для воздуха (падение, элитры, Wind Burst); на земле в обычном бою воин бьёт мечом. */
	private void autoSwapMace() {
		boolean maceUser = this.usesMace() || (this.wraith && this.wraithLoadout != WRAITH_TNT_BOW
				&& this.wraithLoadout != WRAITH_TRIDENT_SWORD);
		if (!maceUser || this.isSurveying() || this.isBoss()) {
			return;
		}
		boolean airborne = !this.onGround() && !this.isInWater() && (this.isFallFlying() || this.fallDistance > 1.5F);
		if (!this.maceDrawn && airborne && this.getTarget() != null) {
			this.setMaceDrawn(true);
		} else if (this.maceDrawn && this.onGround() && !airborne && this.tickCount - this.maceDrawnAt > 40) {
			this.setMaceDrawn(false);
		}
	}

	// ---- скрытность армии: 1 красться, 2 засада (невидимость, броня на месте), 3 полная (невидимость, брони и оружия нет) ----

	private int stealth;
	private int revealTicks;
	private float stealthHealth;

	public int getStealth() {
		return this.stealth;
	}

	/** Полная скрытность: броня и оружие сняты, NullGear ничего не выдаёт, пока воин не раскроется. */
	public boolean isArmorStripped() {
		return this.stealth == 3 && !this.wraith;
	}

	/** Невидимость скрытности с частицами, как у ванильного зелья (и в засаде, и в полной). */
	private net.minecraft.world.effect.MobEffectInstance stealthEffect() {
		return new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.INVISIBILITY,
				net.minecraft.world.effect.MobEffectInstance.INFINITE_DURATION, 0, false, true);
	}

	/** Задержка перед переходом через портал Незера и Края как у игрока в выживании (4 секунды), а не мгновенно. */
	public int getPortalWaitTime() {
		return 80;
	}

	/** Режим скрытности (0 раскрыться с питьём молока, 1..3 включить). */
	public void setStealth(int level) {
		if (this.level().isClientSide() || this.wraith || this.isBoss() || this.isCommander() || this.isSurveying()) {
			return;
		}
		if (level <= 0) {
			this.startReveal();
			return;
		}
		if (this.revealTicks > 0) {
			this.stopUsingItem();
			this.revealTicks = 0;
		}
		this.stealth = Math.min(3, level);
		this.stealthHealth = this.getHealth();
		this.setCustomNameVisible(false);
		if (this.stealth >= 2) {
			this.removeEffect(net.minecraft.world.effect.MobEffects.INVISIBILITY);
			this.addEffect(this.stealthEffect());
		} else {
			this.removeEffect(net.minecraft.world.effect.MobEffects.INVISIBILITY);
		}
		NullGear.refresh(this);
	}

	/** Раскрытие: из засады воин пьёт молоко (кончается невидимость), потом надевает броню; из режима «красться» встаёт сразу. */
	private void startReveal() {
		if (this.stealth == 0) {
			return;
		}
		if (this.stealth == 1) {
			this.finishReveal();
			return;
		}
		if (this.revealTicks == 0) {
			this.revealTicks = 16 + this.getRandom().nextInt(10);
			this.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(net.minecraft.world.item.Items.MILK_BUCKET));
			this.startUsingItem(net.minecraft.world.InteractionHand.MAIN_HAND);
		}
	}

	private void finishReveal() {
		this.stopUsingItem();
		this.revealTicks = 0;
		this.stealth = 0;
		this.removeEffect(net.minecraft.world.effect.MobEffects.INVISIBILITY);
		this.setPose(net.minecraft.world.entity.Pose.STANDING);
		this.setCustomNameVisible(!this.wraith);
		NullGear.refresh(this);
		this.level().playSound(null, this.getX(), this.getY(), this.getZ(), net.minecraft.sounds.SoundEvents.ARMOR_EQUIP_NETHERITE.value(),
				net.minecraft.sounds.SoundSource.HOSTILE, 0.8F, 1.0F);
	}

	private void stealthTick() {
		if (this.stealth == 0) {
			return;
		}
		if (this.revealTicks > 0) {
			if (--this.revealTicks == 0) {
				this.finishReveal();
			}
			return;
		}
		if (this.stealth == 1 && this.getPose() != net.minecraft.world.entity.Pose.CROUCHING) {
			this.setPose(net.minecraft.world.entity.Pose.CROUCHING);
		}
		if (this.stealth >= 2 && !this.hasEffect(net.minecraft.world.effect.MobEffects.INVISIBILITY)) {
			this.addEffect(this.stealthEffect());
		}
		if (this.stealth == 3) {
			// Без брони и оружия воин раскрывается сам, когда его ранят или цель уже рядом
			LivingEntity foe = this.getTarget();
			if (this.getHealth() < this.stealthHealth - 0.01F || (foe != null && this.distanceToSqr(foe) < 25.0)) {
				this.finishReveal();
				return;
			}
		}
		this.stealthHealth = this.getHealth();
	}

	/** Периодически записывает положение воина в реестр армии. */
	private void serverTickExtras() {
		this.stealthTick();
		// Воины не вытаптывают грядки: падение над пашней не считается (иначе прыжки у фермы превращают её в землю)
		if (this.fallDistance > 0.0F && !this.onGround()) {
			net.minecraft.core.BlockPos feet = this.blockPosition();
			if (this.level().getBlockState(feet.below()).is(net.minecraft.world.level.block.Blocks.FARMLAND)
					|| this.level().getBlockState(feet).is(net.minecraft.world.level.block.Blocks.FARMLAND)) {
				this.fallDistance = 0.0F;
			}
		}
		if (this.tickCount % 4 == 0) {
			this.autoSwapMace();
		}
		// После загрузки чанка в воздушной разведке флаг не сохраняется: возвращаем разведчику невидимость и снимаем экипировку
		if (this.tickCount % 40 == 7 && this.isSurveying() && !this.airSurvey && !this.isInvisible()) {
			this.airSurvey = true;
			this.setAirSurvey(false);
		}
		if (this.stasisPending) {
			this.stasisPending = false;
			this.stasisTeleport();
		}
		// Охота: после перезагрузки мира охоты нет в памяти. Wraith исчезает, Hunter возвращается к обычной службе
		if (this.tickCount % 20 == 9 && ((this.wraith && !this.summonedWraith) || this.huntTarget != null)
				&& !enderman21.nullarmy.HuntManager.isMember(this.getUUID())) {
			if (this.wraith && this.level() instanceof ServerLevel sl) {
				NullArmy.vanish(this, sl);
				return;
			}
			this.setHuntTarget(null);
		}
		if (this.huntTarget != null && this.huntAttack && this.tickCount % 10 == 3) {
			Player hunted = this.level().getPlayerByUUID(this.huntTarget);
			if (hunted != null && hunted.isAlive() && !hunted.isSpectator() && this.getTarget() != hunted) {
				this.setTarget(hunted);
			}
		}
		if (this.tickCount % 40 == 1 && !this.armyId.isEmpty()) {
			ArmyRegistry.update(this);
		}
		// Здоровье командира запоминается: при отзыве и новом призыве оно не восстанавливается
		if (this.tickCount % 20 == 3 && this.rank == Rank.COMMANDER && !this.isBoss() && !this.armyId.isEmpty()) {
			enderman21.nullarmy.CommanderStore.rememberHealth(this.armyId, this.getHealth());
		}
		// Командиры старых версий: имя из восьми подчёркиваний заменяется на девять
		if (this.tickCount % 100 == 11 && this.rank == Rank.COMMANDER && !this.isBoss()
				&& this.getCustomName() != null && NullGear.OLD_COMMANDER_NAME.equals(this.getCustomName().getString())) {
			this.setCustomName(net.minecraft.network.chat.Component.literal(NullGear.COMMANDER_NAME));
		}
		// Отозванный командир, который был в незагруженном чанке: исчезает при загрузке
		if (this.tickCount % 20 == 5 && this.rank == Rank.COMMANDER && !this.armyId.isEmpty()
				&& !enderman21.nullarmy.CommanderStore.allowed(this.armyId, this.getUUID())) {
			this.discard();
		}
	}

	@Override
	public void remove(Entity.RemovalReason reason) {
		if (reason.shouldDestroy() && !this.level().isClientSide() && !this.armyId.isEmpty()) {
			ArmyRegistry.remove(this.armyId, this.getUUID());
			if (reason == Entity.RemovalReason.KILLED && this.rank == Rank.COMMANDER) {
				enderman21.nullarmy.CommanderStore.onDeath(this.armyId, this.getUUID());
				if (this.isBearer()) {
					// Носитель погиб: тотем падает на землю, его может подобрать любой игрок
					net.minecraft.world.entity.item.ItemEntity drop = new net.minecraft.world.entity.item.ItemEntity(
							this.level(), this.getX(), this.getY() + 0.5, this.getZ(),
							enderman21.nullarmy.NullArmy.createTotemFor(this.level().registryAccess(), this.bearerArmy));
					this.level().addFreshEntity(drop);
					this.bearerArmy = "";
				}
			}
		}
		super.remove(reason);
	}

	/** Пацифист получает урон как обычно, но не отвечает: никакая цель ИИ и никакой приказ не задают ему цель. */
	@Override
	public void setTarget(@Nullable LivingEntity target) {
		if (target != null && this.behavior == Behavior.PACIFIST) {
			return;
		}
		// На скрытном сближении никого не берём в цель
		if (target != null && this.huntTarget != null && !this.huntAttack) {
			return;
		}
		// На охоте не отвлекаемся на других, пока жертва рядом
		if (target != null && this.huntTarget != null && !target.getUUID().equals(this.huntTarget)
				&& this.level() instanceof ServerLevel sl && sl.getEntity(this.huntTarget) instanceof LivingEntity hunted
				&& hunted.isAlive() && this.distanceToSqr(hunted) < 64.0 * 64.0) {
			target = hunted;
		}
		super.setTarget(target);
	}

	@Override
	public boolean removeWhenFarAway(double distanceToClosestPlayer) {
		return this.isGuard();
	}

	/** Воины одного владельца и сам владелец не друг для друга цели. */
	@Override
	public boolean canAttack(LivingEntity target) {
		// Пацифист и разведчик никого не атакуют
		if (this.behavior == Behavior.PACIFIST || this.isSurveying()) {
			return false;
		}
		// Стражи и босс Purgatory не бьют друг друга
		if (this.hostileToPlayers() && target instanceof NullWarrior other && other.hostileToPlayers()) {
			return false;
		}
		// Wraith-охотник трогает из игроков только свою жертву (нанятый Wraith в армии подчиняется общим правилам)
		if (this.wraith && !this.summonedWraith && !this.isRebel() && target instanceof Player && !target.getUUID().equals(this.huntTarget)) {
			return false;
		}
		// Воины одной армии не бьют друг друга (нужно и восставшим, у которых нет владельца)
		if (target instanceof NullWarrior mate && !this.armyId.isEmpty() && this.armyId.equals(mate.armyId)) {
			return false;
		}
		if (this.ownerUuid != null) {
			if (this.ownerUuid.equals(target.getUUID())) {
				return false;
			}
			if (target instanceof NullWarrior other && this.ownerUuid.equals(other.ownerUuid)) {
				return false;
			}
		}
		return super.canAttack(target);
	}

	// ---- владелец и приказы ----

	@Nullable
	public UUID getOwnerUuid() {
		return this.ownerUuid;
	}

	@Nullable
	public Player getOwner() {
		return this.ownerUuid == null ? null : this.level().getPlayerByUUID(this.ownerUuid);
	}

	public void setOwnerUuid(@Nullable UUID uuid) {
		this.ownerUuid = uuid;
	}

	public void setOwner(Player owner) {
		this.ownerUuid = owner.getUUID();
	}

	public Formation getFormation() {
		return this.formation;
	}

	public void setFormation(Formation formation) {
		this.formation = formation;
	}

	public Behavior getBehavior() {
		return this.behavior;
	}

	public void setBehavior(Behavior behavior) {
		this.behavior = behavior;
		if (behavior == Behavior.PACIFIST) {
			this.setTarget(null);
		}
	}

	public int getSlotIndex() {
		return this.slotIndex;
	}

	public int getSlotCount() {
		return this.slotCount;
	}

	public void setSlot(int index, int count) {
		this.slotIndex = index;
		this.slotCount = Math.max(1, count);
	}

	public Rank getRank() {
		return this.rank;
	}

	public boolean isCommander() {
		return this.rank == Rank.COMMANDER;
	}

	/** Командир бьётся булавой и мечом: в режимах «охрана точки» и «охрана владельца». */
	public boolean usesMace() {
		return this.isCommander() && (this.commanderMode == CommanderMode.LEAD || this.commanderMode == CommanderMode.PROTECT);
	}

	public CommanderMode getCommanderMode() {
		return this.commanderMode;
	}

	/** Слушается ли воин приказов армии: командир вне режима Lead действует сам по себе. */
	public boolean obeysArmy() {
		// Командир отдельный юнит: приказы армии (режим, формация, поведение, группы) его не касаются
		return !this.isCommander();
	}

	public boolean isBearer() {
		return !this.bearerArmy.isEmpty();
	}

	public void setBearerArmy(String armyId) {
		this.bearerArmy = armyId;
	}

	/** Армия восстала (командир забрал тотем): воины никому не подчиняются. */
	public boolean isRebel() {
		return !this.armyId.isEmpty() && enderman21.nullarmy.CommanderStore.isRebel(this.armyId);
	}

	public boolean isMaceDrawn() {
		return this.maceDrawn;
	}

	/** Меняет булаву на меч и обратно (только экипировка, без побочных эффектов). */
	public void setMaceDrawn(boolean drawn) {
		if (this.maceDrawn != drawn) {
			this.maceDrawn = drawn;
			this.maceDrawnAt = this.tickCount;
			if (!this.level().isClientSide() && !this.isSurveying()) {
				NullGear.giveWeapon(this);
			}
		}
	}

	private boolean airSurvey;

	// ---- охота (Hunters и Wraiths) ----

	/** Wraith: наёмный охотник, не входит в армию; невидим, в незеритовой броне с отделкой diamond rib. */
	private boolean wraith;
	/** Комплект Wraith по номеру: 0 булава+элитры, 1 трезубец+булава, 2 трезубец+меч, 3 лук+TNT-вагонетки (цикл по четверо). */
	public static final int WRAITH_MACE_ELYTRA = 0;
	public static final int WRAITH_TRIDENT_MACE = 1;
	public static final int WRAITH_TRIDENT_SWORD = 2;
	public static final int WRAITH_TNT_BOW = 3;
	private int wraithLoadout = WRAITH_TRIDENT_SWORD;
	/** Запасной тотем (шанс при появлении): один раз спасает от смерти. */
	private boolean spareTotem;

	/** Тик последнего удара: по нему воин прыгает перед следующим, чтобы ударить в падении (крит). */
	private int lastMeleeTick = -100;

	public int ticksSinceMelee() {
		return this.tickCount - this.lastMeleeTick;
	}

	/** Крит как у игрока: удар в падении (не на земле, не в воде, не на лестнице, без слепоты), +50% урона; булава не критует. */
	@Override
	public boolean doHurtTarget(net.minecraft.server.level.ServerLevel level, net.minecraft.world.entity.Entity target) {
		boolean crit = enderman21.nullarmy.NullConfig.critHits && target instanceof net.minecraft.world.entity.LivingEntity
				&& !this.onGround() && this.fallDistance > 0.0F && !this.onClimbable() && !this.isInWater()
				&& !this.hasEffect(net.minecraft.world.effect.MobEffects.BLINDNESS) && !this.isPassenger()
				&& !this.getMainHandItem().is(net.minecraft.world.item.Items.MACE);
		net.minecraft.world.entity.ai.attributes.AttributeInstance dmg =
				this.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE);
		net.minecraft.resources.Identifier critId = enderman21.nullarmy.EndermanSNull.id("crit");
		if (crit && dmg != null) {
			dmg.addTransientModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(critId, 0.5,
					net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		}
		boolean hit;
		try {
			hit = super.doHurtTarget(level, target);
		} finally {
			if (crit && dmg != null) {
				dmg.removeModifier(critId);
			}
		}
		this.lastMeleeTick = this.tickCount;
		if (hit && crit) {
			level.sendParticles(net.minecraft.core.particles.ParticleTypes.CRIT, target.getX(), target.getY() + target.getBbHeight() * 0.5,
					target.getZ(), 12, 0.3, 0.3, 0.3, 0.2);
			level.playSound(null, target.getX(), target.getY(), target.getZ(),
					net.minecraft.sounds.SoundEvents.PLAYER_ATTACK_CRIT, net.minecraft.sounds.SoundSource.HOSTILE, 1.0F, 1.0F);
		}
		return hit;
	}

	public int getWraithLoadout() {
		return this.wraithLoadout;
	}
	@Nullable
	private UUID huntTarget;
	/** false: скрытное сближение (цель не берём), true: атака. */
	private boolean huntAttack;
	@Nullable
	private Vec3 stalkPos;

	public boolean isHuntAttack() {
		return this.huntAttack;
	}

	public void setHuntAttack(boolean attack) {
		this.huntAttack = attack;
		if (attack) {
			this.stalkPos = null;
		}
	}

	@Nullable
	public Vec3 getStalkPos() {
		return this.stalkPos;
	}

	public void setStalkPos(@Nullable Vec3 pos) {
		this.stalkPos = pos;
	}

	public boolean isWraith() {
		return this.wraith;
	}

	@Nullable
	public UUID getHuntTarget() {
		return this.huntTarget;
	}

	public void setHuntTarget(@Nullable UUID target) {
		this.huntTarget = target;
		this.huntAttack = false;
		this.stalkPos = null;
		if (target == null) {
			this.setTarget(null);
		}
	}

	/** Wraith, призванный /null summon: служит в армии владельца, отделка брони изумрудная (зелёная). */
	private boolean summonedWraith;

	public boolean isSummonedWraith() {
		return this.summonedWraith;
	}

	/** Призванный Wraith: как охотничий, но остаётся в армии и не привязан к охоте. */
	public void makeSummonedWraith(int index) {
		this.summonedWraith = true;
		this.makeWraith(index);
		this.behavior = Behavior.byId(1);
	}

	/** Делает воина Wraith'ом: случайный ник игрока (видно только при смерти), вечная невидимость с частицами, своя броня. */
	public void makeWraith(int index) {
		this.wraith = true;
		// Цикл по четверо: 1 трезубец+меч, 2 лук+TNT, 3 булава+элитры, 4 трезубец+булава
		this.wraithLoadout = switch (Math.floorMod(index, 4)) {
			case 3 -> WRAITH_MACE_ELYTRA;
			case 0 -> WRAITH_TRIDENT_MACE;
			case 1 -> WRAITH_TRIDENT_SWORD;
			default -> WRAITH_TNT_BOW;
		};
		this.spareTotem = this.getRandom().nextFloat() < 0.35F;
		this.behavior = Behavior.NEUTRAL;
		NullGear.equip(this, Rank.SOLDIER);
		this.setCustomName(net.minecraft.network.chat.Component.literal(NullGear.wraithName()));
		this.setCustomNameVisible(false);
		this.addEffect(new net.minecraft.world.effect.MobEffectInstance(
				net.minecraft.world.effect.MobEffects.INVISIBILITY,
				net.minecraft.world.effect.MobEffectInstance.INFINITE_DURATION, 0, false, true));
	}

	/** Воздушная разведка: Survey, но командир виден, в броне и на элитрах (летает над владельцем). */
	public boolean isAirSurvey() {
		return this.airSurvey;
	}

	public void setAirSurvey(boolean air) {
		if (this.level().isClientSide() || this.airSurvey == air) {
			return;
		}
		this.airSurvey = air;
		if (air) {
			this.setInvisible(false);
			this.removeEffect(net.minecraft.world.effect.MobEffects.INVISIBILITY);
			this.setCustomNameVisible(true);
			NullGear.refresh(this);
			this.setItemSlot(EquipmentSlot.CHEST, new ItemStack(net.minecraft.world.item.Items.ELYTRA));
		} else if (this.isSurveying()) {
			this.setInvisible(true);
			this.addEffect(new net.minecraft.world.effect.MobEffectInstance(
					net.minecraft.world.effect.MobEffects.INVISIBILITY,
					net.minecraft.world.effect.MobEffectInstance.INFINITE_DURATION, 0, false, true));
			this.setCustomNameVisible(false);
			NullGear.refresh(this);
		}
	}

	public boolean isSurveying() {
		return this.isCommander() && this.commanderMode == CommanderMode.SURVEY;
	}

	/** Меняет режим командира: оружие (булава только в Lead), оружие, невидимость (с эффектом и частицами) в Survey. */
	public void setCommanderMode(CommanderMode mode) {
		this.commanderMode = mode;
		if (!this.isCommander()) {
			return;
		}
		// Режим сменили в полёте (сопровождение или воздушная разведка): полёт не обрываем, а цель полёта сама посадит
		// командира; невидимость Survey включится после посадки
		boolean flying = this.airSurvey;
		boolean survey = mode == CommanderMode.SURVEY;
		this.setInvisible(survey && !flying);
		this.setCustomNameVisible(!survey || flying);
		if (!this.level().isClientSide()) {
			// Ванильная невидимость с частицами: разведчика выдают только они
			if (survey && flying) {
				this.removeEffect(net.minecraft.world.effect.MobEffects.INVISIBILITY);
			} else if (survey) {
				this.addEffect(new net.minecraft.world.effect.MobEffectInstance(
						net.minecraft.world.effect.MobEffects.INVISIBILITY,
						net.minecraft.world.effect.MobEffectInstance.INFINITE_DURATION, 0, false, true));
			} else {
				this.removeEffect(net.minecraft.world.effect.MobEffects.INVISIBILITY);
			}
		}
		if (mode != CommanderMode.LEAD) {
			this.setTarget(null);
			this.setMode(Mode.FOLLOW);
			this.behavior = Behavior.NEUTRAL;
		} else if (!this.level().isClientSide()) {
			// LEAD теперь «охрана точки»: стоит на точке и действует по своему поведению (pacifist, passive, aggressive, raid)
			this.setTarget(null);
			if (this.guardPos == null) {
				this.guardPos = this.blockPosition();
			}
			this.setMode(Mode.GUARD);
			if (!this.armyId.isEmpty()) {
				this.behavior = COMMANDER_BEHAVIORS[enderman21.nullarmy.CommanderStore.behaviorIndex(this.armyId)];
			}
		}
		this.maceDrawn = false;
		NullGear.refresh(this);
		if (!this.level().isClientSide()) {
			ArmyRegistry.update(this);
		}
	}

	@Override
	public boolean isPushable() {
		return !this.isSurveying() && super.isPushable();
	}

	public void setRank(Rank rank) {
		this.rank = rank;
	}

	public void setGearVersion(int gearVersion) {
		this.gearVersion = gearVersion;
	}

	public String getArmyId() {
		return this.armyId;
	}

	public void setArmyId(String armyId) {
		this.armyId = armyId;
	}

	/** Подгруппа игрока: 0 нет, 1..NullArmy.GROUPS. */
	public int getGroup() {
		return this.group;
	}

	public void setGroup(int group) {
		this.group = Math.max(0, Math.min(NullArmy.GROUPS, group));
	}

	public int getFollowDistance() {
		return this.followDistance;
	}

	public void setFollowDistance(int distance) {
		this.followDistance = distance;
	}

	public Mode getMode() {
		return Mode.byId(this.entityData.get(DATA_MODE));
	}

	public void setMode(Mode mode) {
		this.entityData.set(DATA_MODE, mode.ordinal());
	}

	@Nullable
	public BlockPos getGuardPos() {
		return this.guardPos;
	}

	public void guardHere(BlockPos pos) {
		this.guardPos = pos;
		this.setMode(Mode.GUARD);
	}

	/** Отправляет воина на склад: он отдыхает у базы, бродит поблизости и пополняет снаряжение. */
	public void restHere(BlockPos base) {
		this.guardPos = base;
		this.setMode(Mode.REST);
	}

	/** Личный радиус, в котором воин бродит у склада: от 10 до 30 блоков, разный у разных воинов. */
	public int restRadius() {
		return REST_RADIUS_MIN + Math.floorMod(this.getUUID().hashCode(), REST_RADIUS_MAX - REST_RADIUS_MIN + 1);
	}

	/** Раз в 2 секунды проверяет, что склад ещё есть, раз в 5 секунд пополняет снаряжение. */
	private void restTick() {
		if (this.tickCount % 40 != 0) {
			return;
		}
		if (!BaseManager.hasBase(this.armyId) || this.guardPos == null) {
			this.setMode(Mode.FOLLOW);
			this.guardPos = null;
			return;
		}
		if (this.tickCount % 100 == 0 && !this.isSurveying()
				&& this.guardPos.distToCenterSqr(this.position()) <= (this.restRadius() + 6.0) * (this.restRadius() + 6.0)) {
			boolean worn = false;
			for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
					EquipmentSlot.FEET, EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND}) {
				ItemStack piece = this.getItemBySlot(slot);
				worn |= piece.isEmpty() || piece.isDamaged();
			}
			if (worn) {
				NullGear.refresh(this);
			}
		}
	}

	// ---- сохранение ----

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putInt("Mode", this.getMode().ordinal());
		output.putBoolean("Shielded", this.shielded);
		output.putString("ArmyId", this.armyId);
		output.putInt("Rank", this.rank.ordinal());
		output.putInt("Group", this.group);
		output.putBoolean("Stasis", this.stasis);
		output.putBoolean("Wraith", this.wraith);
		output.putInt("Stealth", this.stealth);
		output.putBoolean("SummonedWraith", this.summonedWraith);
		output.putInt("WraithLoadout", this.wraithLoadout);
		output.putBoolean("SpareTotem", this.spareTotem);
		if (this.huntTarget != null) {
			output.putString("HuntTarget", this.huntTarget.toString());
		}
		output.putString("BearerArmy", this.bearerArmy);
		output.putInt("CommanderMode", this.commanderMode.ordinal());
		output.putInt("GearVersion", this.gearVersion);
		output.putInt("Formation", this.formation.ordinal());
		output.putInt("Behavior", this.behavior.ordinal());
		output.putInt("FollowDistance", this.followDistance);
		if (this.ownerUuid != null) {
			output.putString("Owner", this.ownerUuid.toString());
		}
		if (this.guardPos != null) {
			output.putBoolean("HasGuard", true);
			output.putInt("GuardX", this.guardPos.getX());
			output.putInt("GuardY", this.guardPos.getY());
			output.putInt("GuardZ", this.guardPos.getZ());
		}
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		Mode loadedMode = Mode.byId(input.getIntOr("Mode", 0));
		this.setMode(loadedMode == Mode.ATTACK ? Mode.FOLLOW : loadedMode);
		this.shielded = input.getBooleanOr("Shielded", false);
		this.armyId = input.getStringOr("ArmyId", "");
		this.rank = Rank.byId(input.getIntOr("Rank", 0));
		this.group = Math.max(0, Math.min(NullArmy.GROUPS, input.getIntOr("Group", 0)));
		this.stasis = input.getBooleanOr("Stasis", false);
		this.wraith = input.getBooleanOr("Wraith", false);
		this.stealth = input.getIntOr("Stealth", 0);
		this.summonedWraith = input.getBooleanOr("SummonedWraith", false);
		this.wraithLoadout = input.getIntOr("WraithLoadout", WRAITH_TRIDENT_SWORD);
		this.spareTotem = input.getBooleanOr("SpareTotem", false);
		String hunt = input.getStringOr("HuntTarget", "");
		if (!hunt.isEmpty()) {
			try {
				this.huntTarget = UUID.fromString(hunt);
			} catch (IllegalArgumentException ignored) {
				this.huntTarget = null;
			}
		}
		this.bearerArmy = input.getStringOr("BearerArmy", "");
		this.commanderMode = CommanderMode.byId(input.getIntOr("CommanderMode", 0));
		this.gearVersion = input.getIntOr("GearVersion", 0);
		this.formation = Formation.byId(input.getIntOr("Formation", 0));
		this.behavior = Behavior.byId(input.getIntOr("Behavior", 1));
		this.followDistance = input.getIntOr("FollowDistance", NullArmy.DEFAULT_DISTANCE);
		String owner = input.getStringOr("Owner", "");
		if (!owner.isEmpty()) {
			try {
				this.ownerUuid = UUID.fromString(owner);
			} catch (IllegalArgumentException ignored) {
				this.ownerUuid = null;
			}
		}
		if (input.getBooleanOr("HasGuard", false)) {
			this.guardPos = new BlockPos(
					input.getIntOr("GuardX", 0),
					input.getIntOr("GuardY", 0),
					input.getIntOr("GuardZ", 0));
		}
	}
}
