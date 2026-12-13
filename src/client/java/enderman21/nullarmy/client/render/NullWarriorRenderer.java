package enderman21.nullarmy.client.render;

import enderman21.nullarmy.EndermanSNull;
import enderman21.nullarmy.entity.NullWarrior;
import com.mojang.blaze3d.vertex.PoseStack;
import org.joml.Matrix4f;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.ArmorModelSet;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.resources.Identifier;

/**
 * Человекоподобный рендер: модель игрока + наш скин, броня и оружие рисуются ванильными слоями.
 * Это самый вероятный файл для правок под 26.3: если IDE ругается на конструктор слоя брони,
 * сверься с ZombieRenderer в исходниках игры.
 */
public class NullWarriorRenderer extends HumanoidMobRenderer<NullWarrior, HumanoidRenderState, HumanoidModel<HumanoidRenderState>> {
	private static final Identifier TEXTURE = EndermanSNull.id("textures/entity/null_warrior.png");

	public NullWarriorRenderer(EntityRendererProvider.Context context) {
		super(context, new NullWarriorModel(context.bakeLayer(ModelLayers.PLAYER)), 0.5F);
		this.addLayer(new HumanoidArmorLayer<>(
				this,
				ArmorModelSet.bake(ModelLayers.ZOMBIE_ARMOR, context.getModelSet(), NullWarriorModel::new),
				ArmorModelSet.bake(ModelLayers.ZOMBIE_BABY_ARMOR, context.getModelSet(), NullWarriorModel::new),
				context.getEquipmentRenderer()
		));
	}

	/**
	 * Наклон тела при планировании. Ваниль включает его только для игроков (рендерер игрока), у остальных мобов тело
	 * оставалось вертикальным ("игрок смотрит вверх"). Делаем так же, как рендерер игрока: после базовых поворотов
	 * кладём тело вдоль взгляда (-90 - xRot).
	 */
	@Override
	protected void setupRotations(HumanoidRenderState state, PoseStack poseStack, float bodyRot, float scale) {
		super.setupRotations(state, poseStack, bodyRot, scale);
		if (state.isFallFlying) {
			poseStack.mulPose(new Matrix4f().rotationX((float) Math.toRadians(-90.0F - state.xRot)));
		}
	}

	@Override
	public HumanoidRenderState createRenderState() {
		return new HumanoidRenderState();
	}

	@Override
	public Identifier getTextureLocation(HumanoidRenderState state) {
		return TEXTURE;
	}
}
