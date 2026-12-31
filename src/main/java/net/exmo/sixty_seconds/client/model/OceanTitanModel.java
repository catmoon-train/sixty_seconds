package net.exmo.sixty_seconds.client.model;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.exmo.sixty_seconds.entity.OceanTitanEntity;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.util.Mth;

/** 各变体独立展开 UV，修改几何后通过 CreatureMeshCheck 重新导出贴图。 */
public class OceanTitanModel extends EntityModel<OceanTitanEntity> {

    private final ModelPart root;
    private final ModelPart[] groups = new ModelPart[10];
    // 重建模新增的发光眼 / 细节部件（索引:[变体][0=eye_l,1=eye_r,2=detail]）
    private final ModelPart[][] extra = new ModelPart[10][2];

    // 动画用子部件
    private final ModelPart whaleTail, whaleFlukeL, whaleFlukeR, whaleJaw;
    private final ModelPart[] eelSegs = new ModelPart[5];
    private final ModelPart[] barnacles = new ModelPart[4];
    private final ModelPart anglerLure, anglerRod, anglerJaw;
    private final ModelPart crabClawL, crabClawR;
    private final ModelPart[] medusaTentacles = new ModelPart[6];
    private final ModelPart mawUpper, mawLower;
    private final ModelPart[] coralArms = new ModelPart[4];
    private final ModelPart wraithHood;
    private final ModelPart trident, tridentHead;

    public OceanTitanModel(ModelPart root) {
        this.root = root;
        String[] names = {"abyss_whale", "tempest_eel", "barnacle_titan", "angler_lord",
                "carapace_king", "ghost_medusa", "abyss_maw", "coral_colossus",
                "wreck_wraith", "trident_sovereign"};
        for (int i = 0; i < names.length; i++) {
            groups[i] = root.getChild(names[i]);
            var face = i == 0 ? groups[i].getChild("head") : groups[i];
            extra[i][0] = face.getChild("eye_l");
            extra[i][1] = face.getChild("eye_r");

        }

        ModelPart whale = groups[0];
        this.whaleTail = whale.getChild("tail");
        this.whaleFlukeL = whaleTail.getChild("fluke_l");
        this.whaleFlukeR = whaleTail.getChild("fluke_r");
        this.whaleJaw = whale.getChild("jaw");

        ModelPart eel = groups[1];
        for (int i = 0; i < 5; i++) eelSegs[i] = (i == 0 ? eel : eelSegs[i-1]).getChild("seg" + i);

        ModelPart barn = groups[2];
        for (int i = 0; i < 4; i++) barnacles[i] = barn.getChild("barnacle" + i);

        ModelPart angler = groups[3];
        this.anglerRod = angler.getChild("rod");
        this.anglerLure = angler.getChild("rod").getChild("lamp");
        this.anglerJaw = angler.getChild("jaw");

        ModelPart crab = groups[4];
        this.crabClawL = crab.getChild("claw_l");
        this.crabClawR = crab.getChild("claw_r");

        ModelPart medusa = groups[5];
        for (int i = 0; i < 6; i++) medusaTentacles[i] = medusa.getChild("tentacle" + i);

        ModelPart maw = groups[6];
        this.mawUpper = maw.getChild("upper");
        this.mawLower = maw.getChild("lower");

        ModelPart coral = groups[7];
        for (int i = 0; i < 4; i++) coralArms[i] = coral.getChild("arm" + i);

        ModelPart wraith = groups[8];
        this.wraithHood = wraith.getChild("hood");

        ModelPart sov = groups[9];
        this.trident = sov.getChild("trident");
        this.tridentHead = sov.getChild("trident_head");
    }

    public static LayerDefinition createLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();

        // ══════ 0. ABYSS_WHALE 深渊巨鲸：庞大流线体 + 尾鳍 + 巨口 ══════
        PartDefinition wh = root.addOrReplaceChild("abyss_whale", CubeListBuilder.create(), PartPose.ZERO);
        CreatureAtlas atlas = new CreatureAtlas();
        wh.addOrReplaceChild("body",
                atlas.box(-8.0F, -10.0F, -16.0F, 16.0F, 20.0F, 32.0F),
                PartPose.offset(0.0F, 12.0F, 0.0F));
        wh.addOrReplaceChild("head",
                atlas.box(-7.0F, -7.0F, -10.0F, 14.0F, 14.0F, 10.0F),
                PartPose.offset(0.0F, 12.0F, -16.0F));
        wh.addOrReplaceChild("jaw",
                atlas.box(-6.0F, 0.0F, -9.0F, 12.0F, 5.0F, 9.0F),
                PartPose.offset(0.0F, 17.0F, -16.0F));
        wh.addOrReplaceChild("tail",
                atlas.box(-4.0F, -4.0F, 0.0F, 8.0F, 8.0F, 14.0F),
                PartPose.offset(0.0F, 12.0F, 16.0F));
        wh.getChild("tail").addOrReplaceChild("fluke_l",
                atlas.box(-12.0F, -1.0F, -3.0F, 12.0F, 2.0F, 7.0F),
                PartPose.offsetAndRotation(-3.0F, 0.0F, 14.0F, 0.0F, 0.0F, 0.30F));
        wh.getChild("tail").addOrReplaceChild("fluke_r",
                atlas.box(0.0F, -1.0F, -3.0F, 12.0F, 2.0F, 7.0F),
                PartPose.offsetAndRotation(3.0F, 0.0F, 14.0F, 0.0F, 0.0F, -0.30F));
        wh.addOrReplaceChild("fin_l",
                atlas.box(-8.0F, -1.0F, -3.0F, 8.0F, 2.0F, 6.0F),
                PartPose.offsetAndRotation(-7.0F, 16.0F, -6.0F, 0.0F, 0.0F, 0.35F));
        wh.addOrReplaceChild("fin_r",
                atlas.box(0.0F, -1.0F, -3.0F, 8.0F, 2.0F, 6.0F),
                PartPose.offsetAndRotation(7.0F, 16.0F, -6.0F, 0.0F, 0.0F, -0.35F));
        // 重建模细节：发光眼 + 背脊冠
        wh.getChild("head").addOrReplaceChild("eye_l",
                atlas.box(-1, -1, -1, 2, 2, 2), PartPose.offset(-6.7F, 1F, -6F));
        wh.getChild("head").addOrReplaceChild("eye_r",
                atlas.box(-1, -1, -1, 2, 2, 2), PartPose.offset(6.7F, 1F, -6F));
        wh.addOrReplaceChild("detail",
                atlas.box(-3.0F, -6.0F, -3.0F, 6.0F, 6.0F, 6.0F),
                PartPose.offset(0.0F, 2.0F, -2.0F));
        whaleDetails(atlas, wh);

        // ══════ 1. TEMPEST_EEL 雷暴电鳗：分段蛇形躯体 + 电弧鳍 ══════
        PartDefinition ee = root.addOrReplaceChild("tempest_eel", CubeListBuilder.create(), PartPose.ZERO);
        atlas = new CreatureAtlas();
        ee.addOrReplaceChild("seg0",
                atlas.box(-5.0F, -5.0F, 0.0F, 10.0F, 10.0F, 10.0F),
                PartPose.offset(0.0F, 12.0F, -8.0F));
        ee.getChild("seg0").addOrReplaceChild("seg1",
                atlas.box(-4.5F, -4.5F, 0.0F, 9.0F, 9.0F, 10.0F),
                PartPose.offset(0.0F, 0.0F, 9.5F));
        ee.getChild("seg0").getChild("seg1").addOrReplaceChild("seg2",
                atlas.box(-4.0F, -4.0F, 0.0F, 8.0F, 8.0F, 10.0F),
                PartPose.offset(0.0F, 0.0F, 9.5F));
        ee.getChild("seg0").getChild("seg1").getChild("seg2").addOrReplaceChild("seg3",
                atlas.box(-3.0F, -3.0F, 0.0F, 6.0F, 6.0F, 10.0F),
                PartPose.offset(0.0F, 0.0F, 9.5F));
        ee.getChild("seg0").getChild("seg1").getChild("seg2").getChild("seg3").addOrReplaceChild("seg4",
                atlas.box(-2.0F, -2.0F, 0.0F, 4.0F, 4.0F, 10.0F),
                PartPose.offset(0.0F, 0.0F, 9.5F));
        ee.getChild("seg0").addOrReplaceChild("crest",
                atlas.box(-0.5F, -8.0F, 0.0F, 1.0F, 8.0F, 9.0F),
                PartPose.offset(0.0F, -4.0F, 1.0F));
        // 重建模细节：发光眼 + 电弧鳍片
        ee.addOrReplaceChild("eye_l",
                atlas.box(-2.0F, -2.0F, -2.0F, 4.0F, 4.0F, 4.0F),
                PartPose.offset(-3.0F, 15.0F, -9.0F));
        ee.addOrReplaceChild("eye_r",
                atlas.box(-2.0F, -2.0F, -2.0F, 4.0F, 4.0F, 4.0F),
                PartPose.offset(3.0F, 15.0F, -9.0F));
        ee.addOrReplaceChild("detail",
                atlas.box(-1.0F, -3.0F, -1.0F, 2.0F, 6.0F, 2.0F),
                PartPose.offset(0.0F, 4.0F, -2.0F));
        tempestDetails(atlas, ee);

        // ══════ 2. BARNACLE_TITAN 藤壶巨怪：岩质躯干 + 4 组藤壶 + 巨臂 ══════
        PartDefinition bt = root.addOrReplaceChild("barnacle_titan", CubeListBuilder.create(), PartPose.ZERO);
        atlas = new CreatureAtlas();
        bt.addOrReplaceChild("torso",
                atlas.box(-9.0F, -12.0F, -7.0F, 18.0F, 24.0F, 14.0F),
                PartPose.offset(0.0F, 8.0F, 0.0F));
        bt.addOrReplaceChild("barnacle0",
                atlas.box(-3.0F, -4.0F, -3.0F, 6.0F, 8.0F, 6.0F),
                PartPose.offset(-8.0F, 2.0F, -4.0F));
        bt.addOrReplaceChild("barnacle1",
                atlas.box(-3.0F, -4.0F, -3.0F, 6.0F, 8.0F, 6.0F),
                PartPose.offset(8.0F, 0.0F, -4.0F));
        bt.addOrReplaceChild("barnacle2",
                atlas.box(-2.5F, -3.5F, -2.5F, 5.0F, 7.0F, 5.0F),
                PartPose.offset(0.0F, -10.0F, 6.0F));
        bt.addOrReplaceChild("barnacle3",
                atlas.box(-2.0F, -3.0F, -2.0F, 4.0F, 6.0F, 4.0F),
                PartPose.offset(0.0F, 6.0F, 7.0F));
        bt.addOrReplaceChild("arm_l",
                atlas.box(-6.0F, -3.0F, -3.0F, 6.0F, 14.0F, 6.0F),
                PartPose.offsetAndRotation(-9.0F, -6.0F, 0.0F, 0.0F, 0.0F, 0.30F));
        bt.addOrReplaceChild("arm_r",
                atlas.box(0.0F, -3.0F, -3.0F, 6.0F, 14.0F, 6.0F),
                PartPose.offsetAndRotation(9.0F, -6.0F, 0.0F, 0.0F, 0.0F, -0.30F));
        // 重建模细节：发光眼 + 岩刺
        bt.addOrReplaceChild("eye_l",
                atlas.box(-2.0F, -2.0F, -2.0F, 4.0F, 4.0F, 4.0F),
                PartPose.offset(-5.0F, 14.0F, -7.0F));
        bt.addOrReplaceChild("eye_r",
                atlas.box(-2.0F, -2.0F, -2.0F, 4.0F, 4.0F, 4.0F),
                PartPose.offset(5.0F, 14.0F, -7.0F));
        bt.addOrReplaceChild("detail",
                atlas.box(-3.0F, -6.0F, -3.0F, 6.0F, 6.0F, 6.0F),
                PartPose.offset(0.0F, -4.0F, 0.0F));
        barnacleDetails(atlas, bt);

        // ══════ 3. ANGLER_LORD 深海鮟鱇：巨口 + 灯笼诱饵 ══════
        PartDefinition al = root.addOrReplaceChild("angler_lord", CubeListBuilder.create(), PartPose.ZERO);
        atlas = new CreatureAtlas();
        al.addOrReplaceChild("head",
                atlas.box(-9.0F, -8.0F, -8.0F, 18.0F, 16.0F, 16.0F),
                PartPose.offset(0.0F, 10.0F, 0.0F));
        al.addOrReplaceChild("jaw",
                atlas.box(-8.0F, 0.0F, -7.0F, 16.0F, 6.0F, 14.0F),
                PartPose.offset(0.0F, 18.0F, -1.0F));
        al.addOrReplaceChild("rod",
                atlas.box(-0.5F, -12.0F, -0.5F, 1.0F, 12.0F, 1.0F),
                PartPose.offsetAndRotation(0.0F, 2.0F, -6.0F, 0.6F, 0.0F, 0.0F));
        al.getChild("rod").addOrReplaceChild("lamp",
                atlas.box(-2.0F, -2.0F, -2.0F, 4.0F, 4.0F, 4.0F),
                PartPose.offset(0.0F, -12.0F, 0.0F));
        al.addOrReplaceChild("tail",
                atlas.box(-4.0F, -4.0F, 0.0F, 8.0F, 8.0F, 10.0F),
                PartPose.offset(0.0F, 10.0F, 8.0F));
        al.addOrReplaceChild("fin_l",
                atlas.box(-6.0F, -1.0F, -2.0F, 6.0F, 2.0F, 5.0F),
                PartPose.offsetAndRotation(-8.0F, 14.0F, 2.0F, 0.0F, 0.0F, 0.40F));
        al.addOrReplaceChild("fin_r",
                atlas.box(0.0F, -1.0F, -2.0F, 6.0F, 2.0F, 5.0F),
                PartPose.offsetAndRotation(8.0F, 14.0F, 2.0F, 0.0F, 0.0F, -0.40F));
        // 重建模细节：发光眼 + 下颌獠牙簇
        al.addOrReplaceChild("eye_l",
                atlas.box(-2.0F, -2.0F, -2.0F, 4.0F, 4.0F, 4.0F),
                PartPose.offset(-6.0F, 12.0F, -8.0F));
        al.addOrReplaceChild("eye_r",
                atlas.box(-2.0F, -2.0F, -2.0F, 4.0F, 4.0F, 4.0F),
                PartPose.offset(6.0F, 12.0F, -8.0F));
        al.addOrReplaceChild("detail",
                atlas.box(-3.0F, -3.0F, -3.0F, 6.0F, 6.0F, 6.0F),
                PartPose.offset(0.0F, 18.0F, -2.0F));
        anglerDetails(atlas, al);

        // ══════ 4. CARAPACE_KING 碎壳巨蟹：宽甲壳 + 双巨螯 + 6 足 ══════
        PartDefinition ck = root.addOrReplaceChild("carapace_king", CubeListBuilder.create(), PartPose.ZERO);
        atlas = new CreatureAtlas();
        ck.addOrReplaceChild("shell",
                atlas.box(-11.0F, -5.0F, -9.0F, 22.0F, 10.0F, 18.0F),
                PartPose.offset(0.0F, 14.0F, 0.0F));
        ck.addOrReplaceChild("crown",
                atlas.box(-8.0F, -2.0F, -6.0F, 16.0F, 3.0F, 12.0F),
                PartPose.offset(0.0F, 8.0F, 0.0F));
        ck.addOrReplaceChild("claw_l",
                atlas.box(-7.0F, -3.0F, -5.0F, 7.0F, 6.0F, 10.0F),
                PartPose.offsetAndRotation(-11.0F, 14.0F, -6.0F, 0.0F, 0.35F, 0.0F));
        ck.addOrReplaceChild("claw_r",
                atlas.box(0.0F, -3.0F, -5.0F, 7.0F, 6.0F, 10.0F),
                PartPose.offsetAndRotation(11.0F, 14.0F, -6.0F, 0.0F, -0.35F, 0.0F));
        ck.addOrReplaceChild("leg_l0",
                atlas.box(-9.0F, -1.0F, -1.0F, 9.0F, 2.0F, 2.0F),
                PartPose.offsetAndRotation(-9.0F, 18.0F, -4.0F, 0.0F, 0.0F, -0.35F));
        ck.addOrReplaceChild("leg_l1",
                atlas.box(-9.0F, -1.0F, -1.0F, 9.0F, 2.0F, 2.0F),
                PartPose.offsetAndRotation(-9.0F, 18.0F, 0.0F, 0.0F, 0.0F, -0.35F));
        ck.addOrReplaceChild("leg_l2",
                atlas.box(-9.0F, -1.0F, -1.0F, 9.0F, 2.0F, 2.0F),
                PartPose.offsetAndRotation(-9.0F, 18.0F, 4.0F, 0.0F, 0.0F, -0.35F));
        ck.addOrReplaceChild("leg_r0",
                atlas.box(0.0F, -1.0F, -1.0F, 9.0F, 2.0F, 2.0F),
                PartPose.offsetAndRotation(9.0F, 18.0F, -4.0F, 0.0F, 0.0F, 0.35F));
        ck.addOrReplaceChild("leg_r1",
                atlas.box(0.0F, -1.0F, -1.0F, 9.0F, 2.0F, 2.0F),
                PartPose.offsetAndRotation(9.0F, 18.0F, 0.0F, 0.0F, 0.0F, 0.35F));
        ck.addOrReplaceChild("leg_r2",
                atlas.box(0.0F, -1.0F, -1.0F, 9.0F, 2.0F, 2.0F),
                PartPose.offsetAndRotation(9.0F, 18.0F, 4.0F, 0.0F, 0.0F, 0.35F));
        // 重建模细节：发光眼 + 壳刺
        ck.addOrReplaceChild("eye_l",
                atlas.box(-2.0F, -2.0F, -2.0F, 4.0F, 4.0F, 4.0F),
                PartPose.offset(-7.0F, 16.0F, -9.0F));
        ck.addOrReplaceChild("eye_r",
                atlas.box(-2.0F, -2.0F, -2.0F, 4.0F, 4.0F, 4.0F),
                PartPose.offset(7.0F, 16.0F, -9.0F));
        ck.addOrReplaceChild("detail",
                atlas.box(-2.0F, -4.0F, -2.0F, 4.0F, 8.0F, 4.0F),
                PartPose.offset(0.0F, 9.0F, 0.0F));
        kingDetails(atlas, ck);

        // ══════ 5. GHOST_MEDUSA 幽灵水母后：巨伞盖 + 6 长触手 ══════
        PartDefinition gm = root.addOrReplaceChild("ghost_medusa", CubeListBuilder.create(), PartPose.ZERO);
        atlas = new CreatureAtlas();
        gm.addOrReplaceChild("bell",
                atlas.box(-11.0F, -12.0F, -11.0F, 22.0F, 14.0F, 22.0F),
                PartPose.offset(0.0F, 14.0F, 0.0F));
        gm.addOrReplaceChild("inner",
                atlas.box(-7.0F, -4.0F, -7.0F, 14.0F, 8.0F, 14.0F),
                PartPose.offset(0.0F, 12.0F, 0.0F));
        gm.addOrReplaceChild("tentacle0",
                atlas.box(-1.0F, 0.0F, -1.0F, 2.0F, 18.0F, 2.0F),
                PartPose.offset(7.0F, 16.0F, 0.0F));
        gm.addOrReplaceChild("tentacle1",
                atlas.box(-1.0F, 0.0F, -1.0F, 2.0F, 18.0F, 2.0F),
                PartPose.offset(3.5F, 16.0F, 6.06F));
        gm.addOrReplaceChild("tentacle2",
                atlas.box(-1.0F, 0.0F, -1.0F, 2.0F, 18.0F, 2.0F),
                PartPose.offset(-3.5F, 16.0F, 6.06F));
        gm.addOrReplaceChild("tentacle3",
                atlas.box(-1.0F, 0.0F, -1.0F, 2.0F, 18.0F, 2.0F),
                PartPose.offset(-7.0F, 16.0F, 0.0F));
        gm.addOrReplaceChild("tentacle4",
                atlas.box(-1.0F, 0.0F, -1.0F, 2.0F, 18.0F, 2.0F),
                PartPose.offset(-3.5F, 16.0F, -6.06F));
        gm.addOrReplaceChild("tentacle5",
                atlas.box(-1.0F, 0.0F, -1.0F, 2.0F, 18.0F, 2.0F),
                PartPose.offset(3.5F, 16.0F, -6.06F));
        // 重建模细节：发光眼 + 核心光球
        gm.addOrReplaceChild("eye_l",
                atlas.box(-2.0F, -2.0F, -2.0F, 4.0F, 4.0F, 4.0F),
                PartPose.offset(-6.0F, 12.0F, -11.0F));
        gm.addOrReplaceChild("eye_r",
                atlas.box(-2.0F, -2.0F, -2.0F, 4.0F, 4.0F, 4.0F),
                PartPose.offset(6.0F, 12.0F, -11.0F));
        gm.addOrReplaceChild("detail",
                atlas.box(-3.0F, -3.0F, -3.0F, 6.0F, 6.0F, 6.0F),
                PartPose.offset(0.0F, 10.0F, 0.0F));
        medusaDetails(atlas, gm);

        // ══════ 6. ABYSS_MAW 深渊之喉：环形巨口（上下颚）+ 触须 ══════
        PartDefinition am = root.addOrReplaceChild("abyss_maw", CubeListBuilder.create(), PartPose.ZERO);
        atlas = new CreatureAtlas();
        am.addOrReplaceChild("upper",
                atlas.box(-10.0F, -12.0F, 0.0F, 20.0F, 8.0F, 20.0F),
                PartPose.offset(0.0F, 12.0F, 0.0F));
        am.addOrReplaceChild("lower",
                atlas.box(-10.0F, 0.0F, -10.0F, 20.0F, 8.0F, 20.0F),
                PartPose.offset(0.0F, 12.0F, 0.0F));
        am.addOrReplaceChild("throat",
                atlas.box(-5.0F, -5.0F, -5.0F, 10.0F, 10.0F, 10.0F),
                PartPose.offset(0.0F, 12.0F, 6.0F));
        am.addOrReplaceChild("fringe0",
                atlas.box(-1.0F, 0.0F, -1.0F, 2.0F, 12.0F, 2.0F),
                PartPose.offset(8.0F, 16.0F, -6.0F));
        am.addOrReplaceChild("fringe1",
                atlas.box(-1.0F, 0.0F, -1.0F, 2.0F, 12.0F, 2.0F),
                PartPose.offset(-8.0F, 16.0F, -6.0F));
        am.addOrReplaceChild("fringe2",
                atlas.box(-1.0F, 0.0F, -1.0F, 2.0F, 12.0F, 2.0F),
                PartPose.offset(0.0F, 16.0F, -9.0F));
        // 重建模细节：发光眼 + 上颚獠牙
        am.addOrReplaceChild("eye_l",
                atlas.box(-2.0F, -2.0F, -2.0F, 4.0F, 4.0F, 4.0F),
                PartPose.offset(-7.0F, 14.0F, -10.0F));
        am.addOrReplaceChild("eye_r",
                atlas.box(-2.0F, -2.0F, -2.0F, 4.0F, 4.0F, 4.0F),
                PartPose.offset(7.0F, 14.0F, -10.0F));
        am.addOrReplaceChild("detail",
                atlas.box(-3.0F, -4.0F, -3.0F, 6.0F, 8.0F, 6.0F),
                PartPose.offset(0.0F, 17.0F, -8.0F));
        mawDetails(atlas, am);

        // ══════ 7. CORAL_COLOSSUS 珊瑚巨偶：岩石躯干 + 4 条珊瑚臂 ══════
        PartDefinition cc = root.addOrReplaceChild("coral_colossus", CubeListBuilder.create(), PartPose.ZERO);
        atlas = new CreatureAtlas();
        cc.addOrReplaceChild("core",
                atlas.box(-8.0F, -12.0F, -8.0F, 16.0F, 24.0F, 16.0F),
                PartPose.offset(0.0F, 8.0F, 0.0F));
        cc.addOrReplaceChild("arm0",
                atlas.box(-2.0F, 0.0F, -2.0F, 4.0F, 12.0F, 4.0F),
                PartPose.offsetAndRotation(6.0F, 14.0F, 0.0F, 0.0F, 0.0F, -0.5F));
        cc.addOrReplaceChild("arm1",
                atlas.box(-2.0F, 0.0F, -2.0F, 4.0F, 12.0F, 4.0F),
                PartPose.offsetAndRotation(-6.0F, 14.0F, 0.0F, 0.0F, 0.0F, 0.5F));
        cc.addOrReplaceChild("arm2",
                atlas.box(-2.0F, 0.0F, -2.0F, 4.0F, 12.0F, 4.0F),
                PartPose.offsetAndRotation(0.0F, 14.0F, 6.0F, 0.5F, 0.0F, 0.0F));
        cc.addOrReplaceChild("arm3",
                atlas.box(-2.0F, 0.0F, -2.0F, 4.0F, 12.0F, 4.0F),
                PartPose.offsetAndRotation(0.0F, 14.0F, -6.0F, -0.5F, 0.0F, 0.0F));
        cc.addOrReplaceChild("base",
                atlas.box(-10.0F, -3.0F, -10.0F, 20.0F, 3.0F, 20.0F),
                PartPose.offset(0.0F, 20.0F, 0.0F));
        // 重建模细节：发光眼 + 珊瑚虫光瘤
        cc.addOrReplaceChild("eye_l",
                atlas.box(-2.0F, -2.0F, -2.0F, 4.0F, 4.0F, 4.0F),
                PartPose.offset(-5.0F, 12.0F, -8.0F));
        cc.addOrReplaceChild("eye_r",
                atlas.box(-2.0F, -2.0F, -2.0F, 4.0F, 4.0F, 4.0F),
                PartPose.offset(5.0F, 12.0F, -8.0F));
        cc.addOrReplaceChild("detail",
                atlas.box(-3.0F, -3.0F, -3.0F, 6.0F, 6.0F, 6.0F),
                PartPose.offset(0.0F, 16.0F, 6.0F));
        coralDetails(atlas, cc);

        // ══════ 8. WRECK_WRAITH 沉船怨灵：破帆残骸 + 兜帽 + 飘带 ══════
        PartDefinition ww = root.addOrReplaceChild("wreck_wraith", CubeListBuilder.create(), PartPose.ZERO);
        atlas = new CreatureAtlas();
        ww.addOrReplaceChild("body",
                atlas.box(-6.0F, -12.0F, -4.0F, 12.0F, 24.0F, 8.0F),
                PartPose.offset(0.0F, 8.0F, 0.0F));
        ww.addOrReplaceChild("hood",
                atlas.box(-5.0F, -6.0F, -5.0F, 10.0F, 8.0F, 10.0F),
                PartPose.offset(0.0F, -2.0F, 0.0F));
        ww.addOrReplaceChild("sail",
                atlas.box(-9.0F, -10.0F, -0.5F, 18.0F, 20.0F, 1.0F),
                PartPose.offsetAndRotation(0.0F, 0.0F, 4.0F, 0.0F, 0.0F, 0.10F));
        ww.addOrReplaceChild("mast",
                atlas.box(-0.5F, -20.0F, -0.5F, 1.0F, 24.0F, 1.0F),
                PartPose.offset(0.0F, 4.0F, 4.0F));
        ww.addOrReplaceChild("wisp_l",
                atlas.box(-4.0F, 0.0F, -0.5F, 4.0F, 14.0F, 1.0F),
                PartPose.offsetAndRotation(-5.0F, 6.0F, 0.0F, 0.0F, 0.0F, 0.20F));
        ww.addOrReplaceChild("wisp_r",
                atlas.box(0.0F, 0.0F, -0.5F, 4.0F, 14.0F, 1.0F),
                PartPose.offsetAndRotation(5.0F, 6.0F, 0.0F, 0.0F, 0.0F, -0.20F));
        // 重建模细节：兜帽中发光眼 + 破帆残片
        ww.addOrReplaceChild("eye_l",
                atlas.box(-2.0F, -2.0F, -2.0F, 4.0F, 4.0F, 4.0F),
                PartPose.offset(-3.0F, 0.0F, -4.0F));
        ww.addOrReplaceChild("eye_r",
                atlas.box(-2.0F, -2.0F, -2.0F, 4.0F, 4.0F, 4.0F),
                PartPose.offset(3.0F, 0.0F, -4.0F));
        ww.addOrReplaceChild("detail",
                atlas.box(-2.0F, -7.0F, -0.5F, 4.0F, 14.0F, 1.0F),
                PartPose.offsetAndRotation(-7.0F, 6.0F, 0.0F, 0.0F, 0.0F, 0.25F));
        wreckDetails(atlas, ww);

        // ══════ 9. TRIDENT_SOVEREIGN 海皇三叉戟：人形轮廓 + 王冠 + 三叉戟 ══════
        PartDefinition ts = root.addOrReplaceChild("trident_sovereign", CubeListBuilder.create(), PartPose.ZERO);
        atlas = new CreatureAtlas();
        ts.addOrReplaceChild("torso",
                atlas.box(-6.0F, -12.0F, -4.0F, 12.0F, 20.0F, 8.0F),
                PartPose.offset(0.0F, 10.0F, 0.0F));
        ts.addOrReplaceChild("head",
                atlas.box(-4.0F, -8.0F, -4.0F, 8.0F, 8.0F, 8.0F),
                PartPose.offset(0.0F, -4.0F, 0.0F));
        ts.addOrReplaceChild("crown",
                atlas.box(-5.0F, -2.0F, -5.0F, 10.0F, 2.0F, 10.0F),
                PartPose.offset(0.0F, -11.0F, 0.0F));
        ts.addOrReplaceChild("leg_l",
                atlas.box(-3.0F, 0.0F, -3.0F, 6.0F, 14.0F, 6.0F),
                PartPose.offset(-3.0F, 18.0F, 0.0F));
        ts.addOrReplaceChild("leg_r",
                atlas.box(-3.0F, 0.0F, -3.0F, 6.0F, 14.0F, 6.0F),
                PartPose.offset(3.0F, 18.0F, 0.0F));
        ts.addOrReplaceChild("trident",
                atlas.box(-0.5F, -18.0F, -0.5F, 1.0F, 36.0F, 1.0F),
                PartPose.offset(7.0F, 4.0F, 0.0F));
        ts.addOrReplaceChild("trident_head",
                atlas.box(-3.0F, -4.0F, -0.5F, 6.0F, 4.0F, 1.0F),
                PartPose.offset(7.0F, -14.0F, 0.0F));
        // 重建模细节：发光眼 + 王冠宝石
        ts.addOrReplaceChild("eye_l", atlas.box(-1.5F, -.5F, -.5F, 3, 1, 1), PartPose.offset(-2, -7, -4.5F));
        ts.addOrReplaceChild("eye_r", atlas.box(-1.5F, -.5F, -.5F, 3, 1, 1), PartPose.offset(2, -7, -4.5F));
        ts.addOrReplaceChild("detail",
                atlas.box(-2.0F, -2.0F, -2.0F, 4.0F, 4.0F, 4.0F),
                PartPose.offset(0.0F, -12.0F, 0.0F));
        sovereignDetails(atlas, ts);

        return CreatureAtlas.layer(mesh);
    }

    @Override
    public void setupAnim(OceanTitanEntity entity, float limbSwing, float limbSwingAmount,
                          float ageInTicks, float netHeadYaw, float headPitch) {
        setupPose(entity.getVariant(), limbSwing, limbSwingAmount, ageInTicks, netHeadYaw, headPitch, entity.hurtTime);
        var combat = entity.bossCombat();
        if (combat.move() != null) applyCombatPose(combat.move().kind, combat.windingUp(), combat.progress());
    }

    /** 动画姿态单独计算，供客户端和离线美术检查共用。 */
    public void setupPose(OceanTitanEntity.Variant v, float limbSwing, float limbSwingAmount,
                          float ageInTicks, float netHeadYaw, float headPitch, int hurtTicks) {
        root.xRot = root.zRot = 0;
        for (ModelPart g : groups) g.visible = false;

        float t = ageInTicks * 0.12F;

        // 发光眼脉动（重建模新增部件）
        int vi = v.ordinal();
        float pulse = 1.0F + Mth.sin(t * 3.0F) * 0.12F;
        extra[vi][0].xScale = extra[vi][0].yScale = extra[vi][0].zScale = pulse;
        extra[vi][1].xScale = extra[vi][1].yScale = extra[vi][1].zScale = pulse;

        switch (v) {
            case ABYSS_WHALE -> {
                groups[0].visible = true;
                whaleTail.yRot = Mth.sin(t * 0.9F) * 0.30F;
                whaleFlukeL.zRot = 0.30F + Mth.sin(t * 0.9F) * 0.18F;
                whaleFlukeR.zRot = -0.30F - Mth.sin(t * 0.9F) * 0.18F;
                whaleJaw.xRot = 0.10F + Mth.sin(t * 0.6F) * 0.08F;
            }
            case TEMPEST_EEL -> {
                groups[1].visible = true;
                for (int i = 0; i < 5; i++) {
                    eelSegs[i].yRot = i == 0 ? 0 : Mth.sin(t * 1.6F - i * 0.9F) * 0.23F;
                }
            }
            case BARNACLE_TITAN -> {
                groups[2].visible = true;
                for (int i = 0; i < 4; i++) {
                    barnacles[i].yScale = 1.0F + Mth.sin(t * 1.1F + i) * 0.12F;
                }
            }
            case ANGLER_LORD -> {
                groups[3].visible = true;
                anglerRod.xRot = 0.6F + Mth.sin(t * 0.8F) * 0.15F;
                anglerLure.xScale = anglerLure.yScale = anglerLure.zScale =
                        1.0F + Mth.sin(t * 2.0F) * 0.15F;   // 灯笼脉动发光感
                anglerJaw.xRot = 0.12F + Mth.sin(t * 0.7F) * 0.10F;
            }
            case CARAPACE_KING -> {
                groups[4].visible = true;
                crabClawL.yRot = 0.35F + Mth.sin(t * 1.3F) * 0.14F;
                crabClawR.yRot = -0.35F - Mth.sin(t * 1.3F) * 0.14F;
            }
            case GHOST_MEDUSA -> {
                groups[5].visible = true;
                for (int i = 0; i < 6; i++) {
                    medusaTentacles[i].xRot = Mth.sin(t * 1.0F + i) * 0.24F;
                    medusaTentacles[i].zRot = Mth.cos(t * 0.9F + i) * 0.18F;
                }
            }
            case ABYSS_MAW -> {
                groups[6].visible = true;
                float bite = 0.18F + Mth.sin(t * 0.8F) * 0.16F;
                mawUpper.xRot = -bite;
                mawLower.xRot = bite;
            }
            case CORAL_COLOSSUS -> {
                groups[7].visible = true;
                for (int i = 0; i < 4; i++) {
                    coralArms[i].zRot = Mth.sin(t * 0.8F + i * 0.8F) * 0.10F;
                }
            }
            case WRECK_WRAITH -> {
                groups[8].visible = true;
                groups[8].y = Mth.sin(t * 0.7F) * 0.8F;   // 整体漂浮起伏
                wraithHood.yRot = Mth.sin(t * 0.5F) * 0.12F;
            }
            case TRIDENT_SOVEREIGN -> {
                groups[9].visible = true;
                trident.yRot = Mth.sin(t * 0.6F) * 0.10F;
                tridentHead.yRot = Mth.sin(t * 0.6F) * 0.10F;
            }
        }
    }

    public void applyCombatPose(net.exmo.sixty_seconds.entity.BossMove.Kind kind, boolean windingUp, float progress) {
        BossPoses.aquatic(root, kind, windingUp, progress);
    }

    @Override
    public void renderToBuffer(PoseStack poseStack, VertexConsumer buffer, int packedLight,
                               int packedOverlay, int color) {
        root.render(poseStack, buffer, packedLight, packedOverlay, color);
    }

    private static void whaleDetails(CreatureAtlas a, PartDefinition root) {
        a.detail(root.getChild("jaw"), "mouth", 0, 0, -10, 13, 2, 1, 0, 0, 0);
        a.detail(root, "ridge", 0, 5, -17, 12, 4, 14, 0, 0, 0);
        a.detail(root, "plate", 0, 5, 12, 14, 6, 17, -.23f, 0, 0);
        a.detail(root.getChild("tail"), "ridge", 0, 0, 2, 11, 12, 8, .12f, 0, 0);
        for (int s : new int[]{-1, 1}) {
            a.detail(root, "fin", s*8, 16, 6, 2, 2, 14, -.2f, 0, 0);
            for (int i = 0; i < 3; i++) {
                a.detail(root.getChild("jaw"), "rib", s*(1+i*2), 3, -9, 1, 4, 1, 0, 0, 0);
                a.detail(root, "gill", s*8, 12, -13+i*3, 1, 10, 1, .26f, 0, 0);
            }
        }
    }

    private static void tempestDetails(CreatureAtlas a, PartDefinition root) {
        var seg = root.getChild("seg0");
        a.detail(seg, "mouth", 0, 1, -2, 7, 3, 5, 0, 0, 0);
        for (int s : new int[]{-1, 1}) {
            a.detail(seg, "fang", s*2, 1, -4, 1, 3, 1, 0, 0, 0);
            a.detail(seg, "fin", s*5, -1, 4, 5, 1, 6, 0, -.32f*s, .32f*s);
        }
        for (int i = 0; i < 5; i++) {
            if (i>0) {
                seg = seg.getChild("seg"+i);
                a.detail(seg, "fin", 0, -7+i, 4, 1, 8-i, 9, -.18f, 0, 0);
            }
            a.detail(seg, "glow", 0, -11+i*2, 4, 1, 3, 6, -.24f, 0, 0);
        }
        a.detail(seg, "fin", 0, 0, 12, 1, 8, 6, -.25f, 0, 0);
    }

    private static void barnacleDetails(CreatureAtlas a, PartDefinition root) {
        a.detail(root, "plate", 0, -3, 0, 15, 5, 12, 0, 0, 0);
        a.detail(root, "mouth", 0, 18, -7, 9, 2, 2, 0, 0, 0);
        for (int s : new int[]{-1, 1}) {
            a.detail(root, "plate", s*10, 1, 0, 9, 6, 13, 0, 0, .3f*s);
            a.detail(root, "coral", s*9, -4, 0, 2, 10, 2, 0, 0, s*.45f);
            for (int i = 0; i < 4; i++) {
                a.detail(root, "barnacle", s*(2+i), 1+i*3, -7, 3, 3, 3, 0, 0, .33f*i);
                a.detail(root, "glow", s*(2+i), 1+i*3, -8.5f, 1, 1, 1, 0, 0, 0);
            }
        }
    }

    private static void anglerDetails(CreatureAtlas a, PartDefinition root) {
        a.detail(root, "mouth", 0, 17, -8, 15, 4, 2, 0, 0, 0);
        for (int i = 0; i < 8; i++) {
            a.detail(root, "fang", i*2-7, 17, -9, 1, 3+i%2, 1, -.18f, 0, 0);
            a.detail(root.getChild("jaw"), "fang", i*2-7, 0, -8, 1, 4-i%2, 1, .23f, 0, 0);
        }
        for (int s : new int[]{-1, 1}) {
            a.detail(root, "ridge", s*6, 9, -8, 7, 2, 3, 0, 0, -.37f*s);
            a.detail(root, "gill", s*9, 10, 2, 1, 11, 4, -.22f, 0, 0);
            a.detail(root.getChild("tail"), "fin", 0, s*4, 11, 2, 9, 6, s*.48f, 0, 0);
        }
    }

    private static void kingDetails(CreatureAtlas a, PartDefinition root) {
        for (int s : new int[]{-1, 1}) {
            var claw = root.getChild(s<0 ? "claw_l" : "claw_r");
            a.detail(claw, "fang", s*6, 0, -7, 3, 5, 8, 0, .23f*s, 0);
            a.detail(claw, "fang", s*1, 0, -7, 2, 3, 6, 0, -.26f*s, 0);
            a.detail(root, "plate", s*10, 11, 0, 6, 4, 15, 0, 0, .47f*s);
            for (int i = 0; i < 3; i++) {
                a.detail(root, "crown", s*(2+i*2), 5, -4, 1, 5-i, 2, 0, 0, s*.33f);
                a.detail(root, "rib", s*(2+i), 18, -9, 1, 4, 2, 0, 0, s*.28f);
            }
        }
    }

    private static void medusaDetails(CreatureAtlas a, PartDefinition root) {
        a.detail(root.getChild("bell"), "dome", 0, -15, 0, 16, 5, 16, 0, 0, 0);
        a.detail(root.getChild("bell"), "glow", 0, -18, 0, 8, 2, 8, 0, 0, 0);
        for (int i = 0; i < 16; i++) {
            float angle = i*Mth.PI/8;
            a.detail(root.getChild("bell"), "fringe", 11*Mth.sin(angle), -1, 11*Mth.cos(angle), 5, 5, 3, 0, angle, .21f);
        }
        for (int i = 0; i < 6; i++) {
            var arm = root.getChild("tentacle"+i);
            a.detail(arm, "fin", 0, 7, 1, 4, 11, 1, .18f, 0, .16f);
            a.detail(arm, "glow", 0, 13, 0, 3, 2, 3, 0, 0, 0);
        }
    }

    private static void mawDetails(CreatureAtlas a, PartDefinition root) {
        a.detail(root.getChild("upper"), "mouth", 0, -1, -10, 17, 3, 2, 0, 0, 0);
        a.detail(root.getChild("lower"), "mouth", 0, 1, -10, 17, 3, 2, 0, 0, 0);
        for (int i = 0; i < 9; i++) {
            a.detail(root.getChild("upper"), "fang", i*2-8, 0, -11, 1, 4+i%3, 2, -.29f, 0, 0);
            a.detail(root.getChild("lower"), "fang", i*2-8, 0, -11, 1, 5-i%3, 2, .26f, 0, 0);
        }
        for (int s : new int[]{-1, 1}) {
            a.detail(root.getChild("upper"), "plate", s*8, -6, 0, 7, 6, 15, 0, 0, s*.55f);
            a.detail(root.getChild("lower"), "fin", s*10, 5, 3, 6, 1, 11, 0, -.46f*s, .33f*s);
        }
    }

    private static void coralDetails(CreatureAtlas a, PartDefinition root) {
        for (int s : new int[]{-1, 1}) {
            for (int i = 0; i < 3; i++) {
                float x = s*(3+i*4);
                a.detail(root, "coral", x, -5+i, 0, 3, 13, 3, 0, 0, s*.32f);
                a.detail(root, "coral", x+s*2, -7+i, 0, 6, 2, 2, 0, 0, -s*.37f);
                a.detail(root, "glow", x+s*4, -9+i, 0, 2, 4, 2, 0, 0, 0);
                a.detail(root, "plate", x, 4+i*3, -5, 6, 6, 8, 0, .23f*s, .24f*s);
            }
        }
        a.detail(root, "mouth", 0, 16, -8, 6, 2, 1, 0, 0, 0);
    }

    private static void wreckDetails(CreatureAtlas a, PartDefinition root) {
        a.detail(root, "ridge", 0, -8, 0, 13, 3, 11, 0, 0, 0);
        a.detail(root, "plate", 0, -9, 0, 8, 3, 7, 0, 0, 0);
        a.detail(root, "mouth", 0, 3, -4, 6, 2, 1, 0, 0, 0);
        for (int s : new int[]{-1, 1}) {
            a.detail(root, "fin", s*7, 4, 0, 6, 4, 9, 0, 0, s*.25f);
            for (int i = 0; i < 4; i++) {
                a.detail(root.getChild("body"), "rib", s*3, -2+i*2, -4, 6, 1, 2, 0, 0, -.25f*s);
                a.detail(root.getChild("body"), "rag", s*(1+i*2), 11, 1, 2, 8+i*2, 1, .25f, 0, -.14f*s);
            }
        }
    }

    private static void sovereignDetails(CreatureAtlas a, PartDefinition root) {
        a.detail(root, "plate", 0, -3, 0, 11, 4, 9, 0, 0, 0);
        a.detail(root, "plate", 0, 6, -4, 10, 10, 2, 0, 0, 0);
        a.detail(root, "glow", 0, 5, -5, 4, 4, 2, 0, 0, .78f);
        for (int i = 0; i < 3; i++) {
            a.detail(root.getChild("trident_head"), "crown", (i-1)*2, -5, 0, 1, 5+i%2*3, 1, 0, 0, 0);
        }
        for (int s : new int[]{-1, 1}) {
            a.detail(root, "plate", s*7, 0, 0, 6, 5, 9, 0, 0, s*.35f);
            a.detail(root, "arm", s*7, 6, -1, 4, 12, 5, -.22f, 0, 0);
            a.detail(root, "crown", s*3, -14, -3, 2, 6, 2, -.35f, 0, s*.26f);
            a.detail(root, "fin", s*4, 16, 3, 5, 14, 2, .3f, 0, -.23f*s);
        }
    }
}
