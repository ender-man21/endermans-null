package enderman21.nullarmy.entity.ability;

/** Основа для пассивных способностей: нечего запускать, всё делает passiveTick(). */
public abstract class PassiveAbility implements Ability {
	@Override
	public boolean passive() {
		return true;
	}

	@Override
	public abstract void passiveTick();

	@Override
	public float utility() {
		return 0.0F;
	}

	@Override
	public int cooldownAfter() {
		return 0;
	}

	@Override
	public void start() {
	}

	@Override
	public boolean tick() {
		return true;
	}

	@Override
	public void stop() {
	}
}
