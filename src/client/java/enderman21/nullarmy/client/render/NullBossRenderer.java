package enderman21.nullarmy.client.render;

import enderman21.nullarmy.EndermanSNull;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.resources.Identifier;

/** JamatoP: тот же человекоподобный рендер, но со своим скином (textures/entity/jamato.png). */
public class NullBossRenderer extends NullWarriorRenderer {
	private static final Identifier TEXTURE = EndermanSNull.id("textures/entity/jamato.png");

	public NullBossRenderer(EntityRendererProvider.Context context) {
		super(context);
	}

	@Override
	public Identifier getTextureLocation(HumanoidRenderState state) {
		return TEXTURE;
	}
}
