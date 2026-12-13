package enderman21.nullarmy.client.render;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;

/**
 * Модель воина с поправкой позы головы при полёте на элитрах.
 * Ваниль в полёте ставит голову на -45° относительно тела (лицо смотрит на 45° ниже оси полёта):
 * игроку это не мешает, потому что он смотрит через камеру, а у NPC выглядит странно.
 * Здесь лицо направляется строго по оси полёта, то есть туда же, куда смотрит моб (-90° относительно тела).
 * Подстрой FLIGHT_HEAD_PITCH, если выглядит не так: -45° = ваниль, -90° = лицо вдоль оси полёта.
 * Эта же модель используется для слоёв брони, чтобы шлем двигался вместе с головой.
 */
public class NullWarriorModel extends HumanoidModel<HumanoidRenderState> {
	private static final float FLIGHT_HEAD_PITCH = (float) Math.toRadians(-90.0);

	public NullWarriorModel(ModelPart root) {
		super(root);
	}

	@Override
	public void setupAnim(HumanoidRenderState state) {
		super.setupAnim(state);
		if (state.isFallFlying) {
			this.head.xRot = FLIGHT_HEAD_PITCH;
		}
	}
}
