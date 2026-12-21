package dev.barsik.client;

import dev.barsik.BarsikMod;
import dev.barsik.entity.BarsikEntity;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.MobEntityRenderer;
import net.minecraft.client.render.entity.feature.HeldItemFeatureRenderer;
import net.minecraft.client.render.entity.model.EntityModelLayers;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.util.Identifier;

/** Барсик выглядит как игрок со скином кота (обычные, не тонкие руки). Размер задаёт атрибут scale. */
public class BarsikRenderer extends MobEntityRenderer<BarsikEntity, PlayerEntityModel<BarsikEntity>> {
    private static final Identifier TEXTURE = Identifier.of(BarsikMod.MOD_ID, "textures/entity/barsik.png");

    public BarsikRenderer(EntityRendererFactory.Context context) {
        super(context, new PlayerEntityModel<>(context.getPart(EntityModelLayers.PLAYER), false), 0.5f);
        this.addFeature(new HeldItemFeatureRenderer<>(this, context.getHeldItemRenderer()));
    }

    @Override
    public Identifier getTexture(BarsikEntity entity) {
        return TEXTURE;
    }
}
