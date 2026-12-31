package net.exmo.sixty_seconds.client.model;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.exmo.sixty_seconds.entity.OceanFaunaEntity;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.util.Mth;

/** 各变体独立展开 UV，修改几何后通过 CreatureMeshCheck 重新导出贴图。 */
public class OceanFaunaModel extends EntityModel<OceanFaunaEntity> {

    /** 各变体的附肢数量（动画循环用；几何本身已展开为字面量书写）。 */
    private static final int JELLY_TENTACLES = 6;
    private static final int SQUID_ARMS = 8;
    private static final int PUFFER_SPIKES = 12;
    private static final int STAR_ARMS = 5;
    private static final int LION_SPINES = 8;
    private static final int CRAB_LEG_PAIRS = 3;
    private static final int NAUTILUS_TENTACLES = 6;

    private final ModelPart root;
    private final ModelPart mantaRay;
    private final ModelPart jellyfish;
    private final ModelPart giantSquid;
    private final ModelPart pufferfish;
    private final ModelPart starfish;
    private final ModelPart seahorse;
    private final ModelPart lionfish;
    private final ModelPart ironCrab;
    private final ModelPart nautilus;
    private final ModelPart barracuda;

    // 动画用子部件缓存
    private final ModelPart mantaWingL;
    private final ModelPart mantaWingR;
    private final ModelPart mantaTail;
    private final ModelPart[] jellyTentacles = new ModelPart[JELLY_TENTACLES];
    private final ModelPart jellyBell;
    private final ModelPart[] squidArms = new ModelPart[SQUID_ARMS];
    private final ModelPart squidMantle;
    private final ModelPart[] pufferSpikes = new ModelPart[PUFFER_SPIKES];
    private final ModelPart pufferBody;
    private final ModelPart[] starArms = new ModelPart[STAR_ARMS];
    private final ModelPart starDisc;
    private final ModelPart seaHorseHead;
    private final ModelPart seaHorseTail;
    private final ModelPart[] lionSpines = new ModelPart[LION_SPINES];
    private final ModelPart lionPecL;
    private final ModelPart lionPecR;
    private final ModelPart[] crabLegsL = new ModelPart[CRAB_LEG_PAIRS];
    private final ModelPart[] crabLegsR = new ModelPart[CRAB_LEG_PAIRS];
    private final ModelPart crabClawL;
    private final ModelPart crabClawR;
    private final ModelPart nautilusShell;
    private final ModelPart[] nautilusTentacles = new ModelPart[NAUTILUS_TENTACLES];
    private final ModelPart barracudaJaw;
    private final ModelPart barracudaTail;
    private final ModelPart barracudaDorsal;

    public OceanFaunaModel(ModelPart root) {
        this.root = root;
        this.mantaRay = root.getChild("manta_ray");
        this.jellyfish = root.getChild("jellyfish");
        this.giantSquid = root.getChild("giant_squid");
        this.pufferfish = root.getChild("pufferfish");
        this.starfish = root.getChild("starfish");
        this.seahorse = root.getChild("seahorse");
        this.lionfish = root.getChild("lionfish");
        this.ironCrab = root.getChild("iron_crab");
        this.nautilus = root.getChild("nautilus");
        this.barracuda = root.getChild("barracuda");

        this.mantaWingL = mantaRay.getChild("wing_l");
        this.mantaWingR = mantaRay.getChild("wing_r");
        this.mantaTail = mantaRay.getChild("tail");

        this.jellyBell = jellyfish.getChild("bell");
        for (int i = 0; i < JELLY_TENTACLES; i++) {
            jellyTentacles[i] = jellyfish.getChild("tentacle_" + i);
        }

        this.squidMantle = giantSquid.getChild("mantle");
        for (int i = 0; i < SQUID_ARMS; i++) {
            squidArms[i] = giantSquid.getChild("arm_" + i);
        }

        this.pufferBody = pufferfish.getChild("body");
        for (int i = 0; i < PUFFER_SPIKES; i++) {
            pufferSpikes[i] = pufferBody.getChild("spike_" + i);
        }

        this.starDisc = starfish.getChild("disc");
        for (int i = 0; i < STAR_ARMS; i++) {
            starArms[i] = starfish.getChild("arm_" + i);
        }

        this.seaHorseHead = seahorse.getChild("head");
        this.seaHorseTail = seahorse.getChild("tail0");
        // 卷曲尾：缩放沿父子链累乘 → 自然锥形
        ModelPart shTail1 = seaHorseTail.getChild("tail1");
        ModelPart shTail2 = shTail1.getChild("tail2");
        shTail1.xScale = shTail1.yScale = 0.9F;
        shTail2.xScale = shTail2.yScale = 0.85F;

        for (int i = 0; i < LION_SPINES; i++) {
            lionSpines[i] = lionfish.getChild("spine_" + i);
        }
        this.lionPecL = lionfish.getChild("pec_l");
        this.lionPecR = lionfish.getChild("pec_r");

        ModelPart crabBody = ironCrab.getChild("carapace");
        for (int i = 0; i < CRAB_LEG_PAIRS; i++) {
            crabLegsL[i] = crabBody.getChild("leg_l_" + i);
            crabLegsR[i] = crabBody.getChild("leg_r_" + i);
        }
        this.crabClawL = crabBody.getChild("claw_l");
        this.crabClawR = crabBody.getChild("claw_r");

        this.nautilusShell = nautilus.getChild("shell");
        // 螺旋壳：逐节缩小 → 螺旋收束感
        ModelPart nw1 = nautilusShell.getChild("whorl1");
        ModelPart nw2 = nw1.getChild("whorl2");
        nw1.xScale = nw1.yScale = 0.95F;
        nw2.xScale = nw2.yScale = 0.92F;
        for (int i = 0; i < NAUTILUS_TENTACLES; i++) {
            nautilusTentacles[i] = nautilus.getChild("tentacle_" + i);
        }

        this.barracudaJaw = barracuda.getChild("jaw");
        this.barracudaTail = barracuda.getChild("tail");
        this.barracudaDorsal = barracuda.getChild("dorsal");
    }

    public static LayerDefinition createLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();

        // ════════════════════════════════════════════════════════════
        // 1. MANTA_RAY 蝠鲼：扁平菱形体 + 双大翼 + 长尾
        // ════════════════════════════════════════════════════════════
        PartDefinition mr = root.addOrReplaceChild("manta_ray", CubeListBuilder.create(), PartPose.ZERO);
        CreatureAtlas atlas = new CreatureAtlas();
        mr.addOrReplaceChild("body",
                atlas.box(-6.0F, -2.0F, -7.0F, 12.0F, 4.0F, 14.0F),
                PartPose.offset(0.0F, 14.0F, 0.0F));
        mr.addOrReplaceChild("wing_l",
                atlas.box(-10.0F, -1.0F, -5.5F, 10.0F, 2.0F, 11.0F),
                PartPose.offsetAndRotation(-5.0F, 14.0F, 0.0F, 0.0F, 0.0F, 0.22F));
        mr.addOrReplaceChild("wing_r",
                atlas.box(0.0F, -1.0F, -5.5F, 10.0F, 2.0F, 11.0F),
                PartPose.offsetAndRotation(5.0F, 14.0F, 0.0F, 0.0F, 0.0F, -0.22F));
        mr.addOrReplaceChild("tail",
                atlas.box(-0.5F, -0.5F, 0.0F, 1.0F, 1.0F, 14.0F),
                PartPose.offset(0.0F, 14.0F, 7.0F));
        mr.addOrReplaceChild("ceph_l",
                atlas.box(-1.0F, -1.0F, -2.0F, 1.0F, 2.0F, 4.0F),
                PartPose.offset(-3.5F, 13.5F, -7.0F));
        mr.addOrReplaceChild("ceph_r",
                atlas.box(0.0F, -1.0F, -2.0F, 1.0F, 2.0F, 4.0F),
                PartPose.offset(3.5F, 13.5F, -7.0F));
        mantaDetails(atlas, mr);

        // ════════════════════════════════════════════════════════════
        // 2. JELLYFISH 水母：半球伞盖 + 内伞 + 6 条触手
        // ════════════════════════════════════════════════════════════
        PartDefinition jf = root.addOrReplaceChild("jellyfish", CubeListBuilder.create(), PartPose.ZERO);
        atlas = new CreatureAtlas();
        jf.addOrReplaceChild("bell",
                atlas.box(-6.0F, -8.0F, -6.0F, 12.0F, 8.0F, 12.0F),
                PartPose.offset(0.0F, 16.0F, 0.0F));
        jf.addOrReplaceChild("inner",
                atlas.box(-4.0F, -2.5F, -4.0F, 8.0F, 5.0F, 8.0F),
                PartPose.offset(0.0F, 12.0F, 0.0F));
        jf.addOrReplaceChild("tentacle_0",
                atlas.box(-0.5F, 0.0F, -0.5F, 1.0F, 10.0F, 1.0F),
                PartPose.offset(3.6F, 12.0F, 0.0F));
        jf.addOrReplaceChild("tentacle_1",
                atlas.box(-0.5F, 0.0F, -0.5F, 1.0F, 10.0F, 1.0F),
                PartPose.offset(1.8F, 12.0F, 3.12F));
        jf.addOrReplaceChild("tentacle_2",
                atlas.box(-0.5F, 0.0F, -0.5F, 1.0F, 10.0F, 1.0F),
                PartPose.offset(-1.8F, 12.0F, 3.12F));
        jf.addOrReplaceChild("tentacle_3",
                atlas.box(-0.5F, 0.0F, -0.5F, 1.0F, 10.0F, 1.0F),
                PartPose.offset(-3.6F, 12.0F, 0.0F));
        jf.addOrReplaceChild("tentacle_4",
                atlas.box(-0.5F, 0.0F, -0.5F, 1.0F, 10.0F, 1.0F),
                PartPose.offset(-1.8F, 12.0F, -3.12F));
        jf.addOrReplaceChild("tentacle_5",
                atlas.box(-0.5F, 0.0F, -0.5F, 1.0F, 10.0F, 1.0F),
                PartPose.offset(1.8F, 12.0F, -3.12F));
        jellyDetails(atlas, jf);

        // ════════════════════════════════════════════════════════════
        // 3. GIANT_SQUID 巨型乌贼：锥形外套膜 + 头 + 8 腕 + 双鳍
        // ════════════════════════════════════════════════════════════
        PartDefinition gs = root.addOrReplaceChild("giant_squid", CubeListBuilder.create(), PartPose.ZERO);
        atlas = new CreatureAtlas();
        gs.addOrReplaceChild("mantle",
                atlas.box(-4.0F, -14.0F, -4.0F, 8.0F, 14.0F, 8.0F),
                PartPose.offset(0.0F, 8.0F, 0.0F));
        gs.addOrReplaceChild("head",
                atlas.box(-3.5F, -3.0F, -3.5F, 7.0F, 5.0F, 7.0F),
                PartPose.offset(0.0F, 9.0F, 0.0F));
        gs.addOrReplaceChild("arm_0",
                atlas.box(-0.5F, 0.0F, -0.5F, 1.0F, 10.0F, 1.0F),
                PartPose.offsetAndRotation(2.4F, 11.0F, 0.0F, 0.0F, 0.0F, 0.0F));
        gs.addOrReplaceChild("arm_1",
                atlas.box(-0.5F, 0.0F, -0.5F, 1.0F, 10.0F, 1.0F),
                PartPose.offsetAndRotation(1.70F, 11.0F, 1.70F, 0.0F, -0.7854F, 0.0F));
        gs.addOrReplaceChild("arm_2",
                atlas.box(-0.5F, 0.0F, -0.5F, 1.0F, 10.0F, 1.0F),
                PartPose.offsetAndRotation(0.0F, 11.0F, 2.4F, 0.0F, -1.5708F, 0.0F));
        gs.addOrReplaceChild("arm_3",
                atlas.box(-0.5F, 0.0F, -0.5F, 1.0F, 10.0F, 1.0F),
                PartPose.offsetAndRotation(-1.70F, 11.0F, 1.70F, 0.0F, -2.3562F, 0.0F));
        gs.addOrReplaceChild("arm_4",
                atlas.box(-0.5F, 0.0F, -0.5F, 1.0F, 10.0F, 1.0F),
                PartPose.offsetAndRotation(-2.4F, 11.0F, 0.0F, 0.0F, -3.1416F, 0.0F));
        gs.addOrReplaceChild("arm_5",
                atlas.box(-0.5F, 0.0F, -0.5F, 1.0F, 10.0F, 1.0F),
                PartPose.offsetAndRotation(-1.70F, 11.0F, -1.70F, 0.0F, -3.9270F, 0.0F));
        gs.addOrReplaceChild("arm_6",
                atlas.box(-0.5F, 0.0F, -0.5F, 1.0F, 10.0F, 1.0F),
                PartPose.offsetAndRotation(0.0F, 11.0F, -2.4F, 0.0F, -4.7124F, 0.0F));
        gs.addOrReplaceChild("arm_7",
                atlas.box(-0.5F, 0.0F, -0.5F, 1.0F, 10.0F, 1.0F),
                PartPose.offsetAndRotation(1.70F, 11.0F, -1.70F, 0.0F, -5.4978F, 0.0F));
        gs.addOrReplaceChild("fin_l",
                atlas.box(-5.0F, 0.0F, -2.0F, 5.0F, 1.0F, 4.0F),
                PartPose.offsetAndRotation(-3.5F, -2.0F, 0.0F, 0.0F, 0.0F, 0.35F));
        gs.addOrReplaceChild("fin_r",
                atlas.box(0.0F, 0.0F, -2.0F, 5.0F, 1.0F, 4.0F),
                PartPose.offsetAndRotation(3.5F, -2.0F, 0.0F, 0.0F, 0.0F, -0.35F));
        squidDetails(atlas, gs);

        // ════════════════════════════════════════════════════════════
        // 4. PUFFERFISH 河豚：球形身体 + 12 根棘刺 + 尾鳍/胸鳍
        // ════════════════════════════════════════════════════════════
        PartDefinition pf = root.addOrReplaceChild("pufferfish", CubeListBuilder.create(), PartPose.ZERO);
        atlas = new CreatureAtlas();
        PartDefinition pfBody = pf.addOrReplaceChild("body",
                atlas.box(-5.0F, -5.0F, -5.0F, 10.0F, 10.0F, 10.0F),
                PartPose.offset(0.0F, 14.0F, 0.0F));
        // 12 根棘刺：上/下/左/右/前/后各 2 根
        float[][] spikePos = {
                {-2.0F, -5.0F, -2.0F}, { 2.0F, -5.0F,  2.0F},
                {-2.0F,  5.0F,  2.0F}, { 2.0F,  5.0F, -2.0F},
                {-5.0F, -2.0F,  2.0F}, {-5.0F,  2.0F, -2.0F},
                { 5.0F, -2.0F, -2.0F}, { 5.0F,  2.0F,  2.0F},
                {-2.0F, -2.0F, -5.0F}, { 2.0F,  2.0F, -5.0F},
                {-2.0F,  2.0F,  5.0F}, { 2.0F, -2.0F,  5.0F},
        };
        pfBody.addOrReplaceChild("spike_0",
                atlas.box(-1.0F, -1.0F, -1.0F, 2.0F, 2.0F, 2.0F),
                PartPose.offset(-2.0F, -5.0F, -2.0F));
        pfBody.addOrReplaceChild("spike_1",
                atlas.box(-1.0F, -1.0F, -1.0F, 2.0F, 2.0F, 2.0F),
                PartPose.offset(2.0F, -5.0F, 2.0F));
        pfBody.addOrReplaceChild("spike_2",
                atlas.box(-1.0F, -1.0F, -1.0F, 2.0F, 2.0F, 2.0F),
                PartPose.offset(-2.0F, 5.0F, 2.0F));
        pfBody.addOrReplaceChild("spike_3",
                atlas.box(-1.0F, -1.0F, -1.0F, 2.0F, 2.0F, 2.0F),
                PartPose.offset(2.0F, 5.0F, -2.0F));
        pfBody.addOrReplaceChild("spike_4",
                atlas.box(-1.0F, -1.0F, -1.0F, 2.0F, 2.0F, 2.0F),
                PartPose.offset(-5.0F, -2.0F, 2.0F));
        pfBody.addOrReplaceChild("spike_5",
                atlas.box(-1.0F, -1.0F, -1.0F, 2.0F, 2.0F, 2.0F),
                PartPose.offset(-5.0F, 2.0F, -2.0F));
        pfBody.addOrReplaceChild("spike_6",
                atlas.box(-1.0F, -1.0F, -1.0F, 2.0F, 2.0F, 2.0F),
                PartPose.offset(5.0F, -2.0F, -2.0F));
        pfBody.addOrReplaceChild("spike_7",
                atlas.box(-1.0F, -1.0F, -1.0F, 2.0F, 2.0F, 2.0F),
                PartPose.offset(5.0F, 2.0F, 2.0F));
        pfBody.addOrReplaceChild("spike_8",
                atlas.box(-1.0F, -1.0F, -1.0F, 2.0F, 2.0F, 2.0F),
                PartPose.offset(-2.0F, -2.0F, -5.0F));
        pfBody.addOrReplaceChild("spike_9",
                atlas.box(-1.0F, -1.0F, -1.0F, 2.0F, 2.0F, 2.0F),
                PartPose.offset(2.0F, 2.0F, -5.0F));
        pfBody.addOrReplaceChild("spike_10",
                atlas.box(-1.0F, -1.0F, -1.0F, 2.0F, 2.0F, 2.0F),
                PartPose.offset(-2.0F, 2.0F, 5.0F));
        pfBody.addOrReplaceChild("spike_11",
                atlas.box(-1.0F, -1.0F, -1.0F, 2.0F, 2.0F, 2.0F),
                PartPose.offset(2.0F, -2.0F, 5.0F));
        pf.addOrReplaceChild("tail_fin",
                atlas.box(0.0F, -3.0F, 0.0F, 1.0F, 6.0F, 6.0F),
                PartPose.offset(0.0F, 14.0F, 5.0F));
        pf.addOrReplaceChild("pec_l",
                atlas.box(-4.0F, -1.0F, -1.5F, 4.0F, 2.0F, 3.0F),
                PartPose.offsetAndRotation(-4.5F, 14.0F, 0.0F, 0.0F, 0.0F, 0.5F));
        pf.addOrReplaceChild("pec_r",
                atlas.box(0.0F, -1.0F, -1.5F, 4.0F, 2.0F, 3.0F),
                PartPose.offsetAndRotation(4.5F, 14.0F, 0.0F, 0.0F, 0.0F, -0.5F));
        pufferDetails(atlas, pf);

        // ════════════════════════════════════════════════════════════
        // 5. STARFISH 海星：中央盘 + 5 条放射腕
        // ════════════════════════════════════════════════════════════
        PartDefinition sf = root.addOrReplaceChild("starfish", CubeListBuilder.create(), PartPose.ZERO);
        atlas = new CreatureAtlas();
        sf.addOrReplaceChild("disc",
                atlas.box(-3.0F, -1.5F, -3.0F, 6.0F, 3.0F, 6.0F),
                PartPose.offset(0.0F, 22.0F, 0.0F));
        sf.addOrReplaceChild("arm_0",
                atlas.box(-1.5F, -1.0F, 0.0F, 3.0F, 2.0F, 9.0F),
                PartPose.offsetAndRotation(0.0F, 22.0F, 0.0F, 0.0F, 0.0F, 0.0F));
        sf.addOrReplaceChild("arm_1",
                atlas.box(-1.5F, -1.0F, 0.0F, 3.0F, 2.0F, 9.0F),
                PartPose.offsetAndRotation(0.0F, 22.0F, 0.0F, 0.0F, -1.2566F, 0.0F));
        sf.addOrReplaceChild("arm_2",
                atlas.box(-1.5F, -1.0F, 0.0F, 3.0F, 2.0F, 9.0F),
                PartPose.offsetAndRotation(0.0F, 22.0F, 0.0F, 0.0F, -2.5133F, 0.0F));
        sf.addOrReplaceChild("arm_3",
                atlas.box(-1.5F, -1.0F, 0.0F, 3.0F, 2.0F, 9.0F),
                PartPose.offsetAndRotation(0.0F, 22.0F, 0.0F, 0.0F, -3.7699F, 0.0F));
        sf.addOrReplaceChild("arm_4",
                atlas.box(-1.5F, -1.0F, 0.0F, 3.0F, 2.0F, 9.0F),
                PartPose.offsetAndRotation(0.0F, 22.0F, 0.0F, 0.0F, -5.0265F, 0.0F));
        starDetails(atlas, sf);

        // ════════════════════════════════════════════════════════════
        // 6. SEAHORSE 海马：马首 + 长吻 + 直立躯干 + 卷曲尾 + 背鳍
        // ════════════════════════════════════════════════════════════
        PartDefinition sh = root.addOrReplaceChild("seahorse", CubeListBuilder.create(), PartPose.ZERO);
        atlas = new CreatureAtlas();
        sh.addOrReplaceChild("body",
                atlas.box(-2.0F, 0.0F, -2.0F, 4.0F, 9.0F, 4.0F),
                PartPose.offset(0.0F, 13.0F, 0.0F));
        PartDefinition shHead = sh.addOrReplaceChild("head",
                atlas.box(-1.5F, -3.0F, -2.5F, 3.0F, 4.0F, 5.0F),
                PartPose.offset(0.0F, 13.0F, 0.0F));
        shHead.addOrReplaceChild("snout",
                atlas.box(-1.0F, -1.0F, -4.0F, 2.0F, 2.0F, 4.0F),
                PartPose.offset(0.0F, -0.5F, -2.0F));
        sh.addOrReplaceChild("crown",
                atlas.box(-1.5F, -1.0F, -1.0F, 3.0F, 1.0F, 2.0F),
                PartPose.offset(0.0F, 9.5F, -0.5F));
        // 卷曲尾：三节逐节缩小并旋转
        PartDefinition t0 = sh.addOrReplaceChild("tail0",
                atlas.box(-1.5F, 0.0F, -1.5F, 3.0F, 4.0F, 3.0F),
                PartPose.offsetAndRotation(0.0F, 22.0F, 0.0F, 0.5F, 0.0F, 0.0F));
        PartDefinition t1 = t0.addOrReplaceChild("tail1",
                atlas.box(-1.0F, 0.0F, -1.0F, 2.0F, 3.0F, 2.0F),
                PartPose.offsetAndRotation(0.0F, 4.0F, 0.0F, 0.8F, 0.0F, 0.0F));
        t1.addOrReplaceChild("tail2",
                atlas.box(-0.5F, 0.0F, -0.5F, 1.0F, 2.0F, 1.0F),
                PartPose.offsetAndRotation(0.0F, 3.0F, 0.0F, 1.0F, 0.0F, 0.0F));
        sh.addOrReplaceChild("dorsal",
                atlas.box(0.0F, -3.0F, 0.0F, 1.0F, 3.0F, 3.0F),
                PartPose.offset(0.0F, 18.0F, 2.0F));
        seahorseDetails(atlas, sh);

        // ════════════════════════════════════════════════════════════
        // 7. LIONFISH 狮子鱼：侧扁体 + 8 根长毒棘 + 大胸鳍 + 尾鳍
        // ════════════════════════════════════════════════════════════
        PartDefinition lf = root.addOrReplaceChild("lionfish", CubeListBuilder.create(), PartPose.ZERO);
        atlas = new CreatureAtlas();
        lf.addOrReplaceChild("body",
                atlas.box(-2.5F, -4.0F, -4.5F, 5.0F, 8.0F, 9.0F),
                PartPose.offset(0.0F, 15.0F, 0.0F));
        // 8 根长毒棘：沿背部两列排布
        lf.addOrReplaceChild("spine_0",
                atlas.box(-0.5F, -7.0F, -0.5F, 1.0F, 7.0F, 1.0F),
                PartPose.offsetAndRotation(-1.8F, 11.5F, -3.5F, 0.0F, 0.0F, 0.35F));
        lf.addOrReplaceChild("spine_1",
                atlas.box(-0.5F, -7.0F, -0.5F, 1.0F, 7.0F, 1.0F),
                PartPose.offsetAndRotation(1.8F, 11.5F, -3.5F, 0.0F, 0.0F, -0.35F));
        lf.addOrReplaceChild("spine_2",
                atlas.box(-0.5F, -7.0F, -0.5F, 1.0F, 7.0F, 1.0F),
                PartPose.offsetAndRotation(-1.8F, 11.5F, -1.2F, 0.0F, 0.0F, 0.35F));
        lf.addOrReplaceChild("spine_3",
                atlas.box(-0.5F, -7.0F, -0.5F, 1.0F, 7.0F, 1.0F),
                PartPose.offsetAndRotation(1.8F, 11.5F, -1.2F, 0.0F, 0.0F, -0.35F));
        lf.addOrReplaceChild("spine_4",
                atlas.box(-0.5F, -7.0F, -0.5F, 1.0F, 7.0F, 1.0F),
                PartPose.offsetAndRotation(-1.8F, 11.5F, 1.1F, 0.0F, 0.0F, 0.35F));
        lf.addOrReplaceChild("spine_5",
                atlas.box(-0.5F, -7.0F, -0.5F, 1.0F, 7.0F, 1.0F),
                PartPose.offsetAndRotation(1.8F, 11.5F, 1.1F, 0.0F, 0.0F, -0.35F));
        lf.addOrReplaceChild("spine_6",
                atlas.box(-0.5F, -7.0F, -0.5F, 1.0F, 7.0F, 1.0F),
                PartPose.offsetAndRotation(-1.8F, 11.5F, 3.4F, 0.0F, 0.0F, 0.35F));
        lf.addOrReplaceChild("spine_7",
                atlas.box(-0.5F, -7.0F, -0.5F, 1.0F, 7.0F, 1.0F),
                PartPose.offsetAndRotation(1.8F, 11.5F, 3.4F, 0.0F, 0.0F, -0.35F));
        lf.addOrReplaceChild("pec_l",
                atlas.box(-7.0F, -3.0F, -2.0F, 7.0F, 6.0F, 1.0F),
                PartPose.offsetAndRotation(-2.0F, 15.0F, -1.0F, 0.0F, 0.5F, 0.0F));
        lf.addOrReplaceChild("pec_r",
                atlas.box(0.0F, -3.0F, -2.0F, 7.0F, 6.0F, 1.0F),
                PartPose.offsetAndRotation(2.0F, 15.0F, -1.0F, 0.0F, -0.5F, 0.0F));
        lf.addOrReplaceChild("tail_fin",
                atlas.box(-4.0F, -4.0F, 0.0F, 8.0F, 8.0F, 1.0F),
                PartPose.offset(0.0F, 15.0F, 4.5F));
        lionDetails(atlas, lf);

        // ════════════════════════════════════════════════════════════
        // 8. IRON_CRAB 铁甲蟹：宽甲壳 + 双螯 + 6 足 + 装甲板
        // ════════════════════════════════════════════════════════════
        PartDefinition ic = root.addOrReplaceChild("iron_crab", CubeListBuilder.create(), PartPose.ZERO);
        atlas = new CreatureAtlas();
        PartDefinition icBody = ic.addOrReplaceChild("carapace",
                atlas.box(-7.0F, -3.0F, -6.0F, 14.0F, 6.0F, 12.0F),
                PartPose.offset(0.0F, 18.0F, 0.0F));
        icBody.addOrReplaceChild("plate",
                atlas.box(-5.0F, -1.5F, -4.5F, 10.0F, 2.0F, 9.0F),
                PartPose.offset(0.0F, -3.0F, 0.0F));
        icBody.addOrReplaceChild("claw_l",
                atlas.box(-4.0F, -1.5F, -3.0F, 4.0F, 3.0F, 6.0F),
                PartPose.offsetAndRotation(-7.0F, 0.0F, -4.0F, 0.0F, 0.35F, 0.0F));
        icBody.addOrReplaceChild("claw_r",
                atlas.box(0.0F, -1.5F, -3.0F, 4.0F, 3.0F, 6.0F),
                PartPose.offsetAndRotation(7.0F, 0.0F, -4.0F, 0.0F, -0.35F, 0.0F));
        icBody.addOrReplaceChild("leg_l_0",
                atlas.box(-5.0F, -0.5F, -0.5F, 5.0F, 1.0F, 1.0F),
                PartPose.offsetAndRotation(-6.5F, 2.0F, -3.5F, 0.0F, 0.0F, -0.35F));
        icBody.addOrReplaceChild("leg_l_1",
                atlas.box(-5.0F, -0.5F, -0.5F, 5.0F, 1.0F, 1.0F),
                PartPose.offsetAndRotation(-6.5F, 2.0F, 0.0F, 0.0F, 0.0F, -0.35F));
        icBody.addOrReplaceChild("leg_l_2",
                atlas.box(-5.0F, -0.5F, -0.5F, 5.0F, 1.0F, 1.0F),
                PartPose.offsetAndRotation(-6.5F, 2.0F, 3.5F, 0.0F, 0.0F, -0.35F));
        icBody.addOrReplaceChild("leg_r_0",
                atlas.box(0.0F, -0.5F, -0.5F, 5.0F, 1.0F, 1.0F),
                PartPose.offsetAndRotation(6.5F, 2.0F, -3.5F, 0.0F, 0.0F, 0.35F));
        icBody.addOrReplaceChild("leg_r_1",
                atlas.box(0.0F, -0.5F, -0.5F, 5.0F, 1.0F, 1.0F),
                PartPose.offsetAndRotation(6.5F, 2.0F, 0.0F, 0.0F, 0.0F, 0.35F));
        icBody.addOrReplaceChild("leg_r_2",
                atlas.box(0.0F, -0.5F, -0.5F, 5.0F, 1.0F, 1.0F),
                PartPose.offsetAndRotation(6.5F, 2.0F, 3.5F, 0.0F, 0.0F, 0.35F));
        ironCrabDetails(atlas, ic);

        // ════════════════════════════════════════════════════════════
        // 9. NAUTILUS 鹦鹉螺：螺旋壳（逐节缩小）+ 兜帽 + 6 触手
        // ════════════════════════════════════════════════════════════
        PartDefinition na = root.addOrReplaceChild("nautilus", CubeListBuilder.create(), PartPose.ZERO);
        atlas = new CreatureAtlas();
        PartDefinition shell = na.addOrReplaceChild("shell",
                atlas.box(-5.0F, -5.0F, 0.0F, 10.0F, 10.0F, 4.0F),
                PartPose.offset(0.0F, 14.0F, 0.0F));
        // 螺旋：逐节缩小 + 旋转
        PartDefinition w1 = shell.addOrReplaceChild("whorl1",
                atlas.box(-4.0F, -4.0F, 0.0F, 8.0F, 8.0F, 3.0F),
                PartPose.offsetAndRotation(0.0F, 0.0F, 4.0F, 0.0F, 0.0F, 0.4F));
        PartDefinition w2 = w1.addOrReplaceChild("whorl2",
                atlas.box(-3.0F, -3.0F, 0.0F, 6.0F, 6.0F, 3.0F),
                PartPose.offsetAndRotation(0.0F, 0.0F, 3.0F, 0.0F, 0.0F, 0.5F));
        w2.addOrReplaceChild("whorl3",
                atlas.box(-2.0F, -2.0F, 0.0F, 4.0F, 4.0F, 2.0F),
                PartPose.offsetAndRotation(0.0F, 0.0F, 3.0F, 0.0F, 0.0F, 0.6F));
        na.addOrReplaceChild("hood",
                atlas.box(-4.0F, -1.0F, -3.0F, 8.0F, 5.0F, 3.0F),
                PartPose.offset(0.0F, 11.0F, -0.5F));
        na.addOrReplaceChild("tentacle_0",
                atlas.box(-0.5F, 0.0F, -0.5F, 1.0F, 5.0F, 1.0F),
                PartPose.offset(2.6F, 11.5F, -2.5F));
        na.addOrReplaceChild("tentacle_1",
                atlas.box(-0.5F, 0.0F, -0.5F, 1.0F, 5.0F, 1.0F),
                PartPose.offset(1.3F, 13.23F, -2.5F));
        na.addOrReplaceChild("tentacle_2",
                atlas.box(-0.5F, 0.0F, -0.5F, 1.0F, 5.0F, 1.0F),
                PartPose.offset(-1.3F, 13.23F, -2.5F));
        na.addOrReplaceChild("tentacle_3",
                atlas.box(-0.5F, 0.0F, -0.5F, 1.0F, 5.0F, 1.0F),
                PartPose.offset(-2.6F, 11.5F, -2.5F));
        na.addOrReplaceChild("tentacle_4",
                atlas.box(-0.5F, 0.0F, -0.5F, 1.0F, 5.0F, 1.0F),
                PartPose.offset(-1.3F, 9.77F, -2.5F));
        na.addOrReplaceChild("tentacle_5",
                atlas.box(-0.5F, 0.0F, -0.5F, 1.0F, 5.0F, 1.0F),
                PartPose.offset(1.3F, 9.77F, -2.5F));
        nautilusDetails(atlas, na);

        // ════════════════════════════════════════════════════════════
        // 10. BARRACUDA 梭鱼：流线长体 + 尖吻利颌 + 背鳍/尾鳍
        // ════════════════════════════════════════════════════════════
        PartDefinition ba = root.addOrReplaceChild("barracuda", CubeListBuilder.create(), PartPose.ZERO);
        atlas = new CreatureAtlas();
        ba.addOrReplaceChild("body",
                atlas.box(-2.5F, -3.5F, -8.0F, 5.0F, 7.0F, 16.0F),
                PartPose.offset(0.0F, 15.0F, 0.0F));
        ba.addOrReplaceChild("snout",
                atlas.box(-1.5F, -1.5F, -4.0F, 3.0F, 3.0F, 4.0F),
                PartPose.offset(0.0F, 14.0F, -8.0F));
        ba.addOrReplaceChild("jaw",
                atlas.box(-1.5F, 0.0F, -3.5F, 3.0F, 1.5F, 4.0F),
                PartPose.offset(0.0F, 15.5F, -7.5F));
        ba.addOrReplaceChild("dorsal",
                atlas.box(0.0F, -3.0F, -1.5F, 1.0F, 3.0F, 5.0F),
                PartPose.offset(0.0F, 11.0F, 0.0F));
        ba.addOrReplaceChild("tail",
                atlas.box(0.0F, -5.0F, 0.0F, 1.0F, 10.0F, 6.0F),
                PartPose.offset(0.0F, 15.0F, 8.0F));
        ba.addOrReplaceChild("pec_l",
                atlas.box(-4.0F, -1.0F, -1.0F, 4.0F, 2.0F, 3.0F),
                PartPose.offsetAndRotation(-2.0F, 15.0F, -3.0F, 0.0F, 0.0F, 0.4F));
        ba.addOrReplaceChild("pec_r",
                atlas.box(0.0F, -1.0F, -1.0F, 4.0F, 2.0F, 3.0F),
                PartPose.offsetAndRotation(2.0F, 15.0F, -3.0F, 0.0F, 0.0F, -0.4F));
        barracudaDetails(atlas, ba);

        return CreatureAtlas.layer(mesh);
    }

    @Override
    public void setupAnim(OceanFaunaEntity entity, float limbSwing, float limbSwingAmount,
                          float ageInTicks, float netHeadYaw, float headPitch) {
        setupPose(entity.getVariant(), limbSwing, limbSwingAmount, ageInTicks, netHeadYaw, headPitch, entity.hurtTime);
    }

    /** 动画姿态单独计算，供客户端和离线美术检查共用。 */
    public void setupPose(OceanFaunaEntity.Variant v, float limbSwing, float limbSwingAmount,
                          float ageInTicks, float netHeadYaw, float headPitch, int hurtTicks) {
        // 默认隐藏所有变体组
        mantaRay.visible = false;
        jellyfish.visible = false;
        giantSquid.visible = false;
        pufferfish.visible = false;
        starfish.visible = false;
        seahorse.visible = false;
        lionfish.visible = false;
        ironCrab.visible = false;
        nautilus.visible = false;
        barracuda.visible = false;

        float t = ageInTicks * 0.12F;

        switch (v) {
            case MANTA_RAY -> {
                mantaRay.visible = true;
                // 双翼上下扇动（滑翔）
                float flap = Mth.sin(t * 1.1F) * 0.35F;
                mantaWingL.zRot = 0.22F + flap;
                mantaWingR.zRot = -0.22F - flap;
                mantaTail.yRot = Mth.sin(t * 0.8F) * 0.25F;
            }
            case JELLYFISH -> {
                jellyfish.visible = true;
                // 伞盖搏动（缩放）+ 触手飘动
                float pulse = 1.0F + Mth.sin(t * 1.3F) * 0.12F;
                jellyBell.xScale = pulse;
                jellyBell.zScale = pulse;
                for (int i = 0; i < JELLY_TENTACLES; i++) {
                    jellyTentacles[i].xRot = Mth.sin(t * 1.0F + i) * 0.22F;
                    jellyTentacles[i].zRot = Mth.cos(t * 0.9F + i) * 0.18F;
                }
            }
            case GIANT_SQUID -> {
                giantSquid.visible = true;
                squidMantle.xScale = 1.0F + Mth.sin(t * 1.2F) * 0.06F;
                for (int i = 0; i < SQUID_ARMS; i++) {
                    squidArms[i].xRot = Mth.sin(t * 1.4F + i * 0.7F) * 0.35F;
                    squidArms[i].zRot = Mth.cos(t * 1.1F + i * 0.5F) * 0.25F;
                }
            }
            case PUFFERFISH -> {
                pufferfish.visible = true;
                // 膨胀：整体缩放呼吸
                float puff = 1.0F + Mth.sin(t * 0.9F) * 0.10F;
                pufferBody.xScale = pufferBody.yScale = pufferBody.zScale = puff;
                for (int i = 0; i < PUFFER_SPIKES; i++) {
                    pufferSpikes[i].xScale = pufferSpikes[i].yScale = pufferSpikes[i].zScale =
                            1.0F + Mth.sin(t * 0.9F + i * 0.4F) * 0.15F;
                }
            }
            case STARFISH -> {
                starfish.visible = true;
                for (int i = 0; i < STAR_ARMS; i++) {
                    starArms[i].xRot = Mth.sin(t * 0.7F + i * 1.2F) * 0.14F;
                }
            }
            case SEAHORSE -> {
                seahorse.visible = true;
                seaHorseHead.xRot = Mth.sin(t * 0.8F) * 0.12F;
                seaHorseTail.xRot = 0.5F + Mth.sin(t * 0.9F) * 0.18F;
            }
            case LIONFISH -> {
                lionfish.visible = true;
                for (int i = 0; i < LION_SPINES; i++) {
                    lionSpines[i].zRot = ((i % 2 == 0) ? 0.35F : -0.35F)
                            + Mth.sin(t * 1.0F + i * 0.5F) * 0.10F;
                }
                lionPecL.yRot = 0.5F + Mth.sin(t * 1.6F) * 0.18F;
                lionPecR.yRot = -0.5F - Mth.sin(t * 1.6F) * 0.18F;
            }
            case IRON_CRAB -> {
                ironCrab.visible = true;
                for (int i = 0; i < CRAB_LEG_PAIRS; i++) {
                    float ph = t * 1.5F + i * 0.9F;
                    crabLegsL[i].zRot = -0.35F + Mth.sin(ph) * 0.18F;
                    crabLegsR[i].zRot = 0.35F - Mth.sin(ph) * 0.18F;
                }
                crabClawL.yRot = 0.35F + Mth.sin(t * 1.2F) * 0.12F;
                crabClawR.yRot = -0.35F - Mth.sin(t * 1.2F) * 0.12F;
            }
            case NAUTILUS -> {
                nautilus.visible = true;
                nautilusShell.zRot = Mth.sin(t * 0.5F) * 0.06F;
                for (int i = 0; i < NAUTILUS_TENTACLES; i++) {
                    nautilusTentacles[i].xRot = Mth.sin(t * 1.5F + i * 0.8F) * 0.30F;
                }
            }
            case BARRACUDA -> {
                barracuda.visible = true;
                // 身体摆尾游动
                barracudaTail.yRot = Mth.sin(t * 2.2F) * 0.45F;
                barracudaDorsal.zRot = Mth.sin(t * 2.2F) * 0.08F;
                barracudaJaw.xRot = 0.12F + Mth.sin(t * 0.7F) * 0.10F;
            }
        }
    }

    @Override
    public void renderToBuffer(PoseStack poseStack, VertexConsumer buffer, int packedLight,
                               int packedOverlay, int color) {
        root.render(poseStack, buffer, packedLight, packedOverlay, color);
    }

    private static void mantaDetails(CreatureAtlas a, PartDefinition root) {
        a.detail(root, "mouth", 0, 14, -7, 6, 1, 1, 0, 0, 0);
        for (int s : new int[]{-1, 1}) {
            a.detail(root, "eye", s*4.8f, 12.4f, -6, 2, 2, 2, 0, 0, 0);
            var wing = root.getChild(s < 0 ? "wing_l" : "wing_r");
            for (int i = 0; i < 3; i++) {
                a.detail(wing, "fin", s*(11+i*2), 0, 1+i, 3, 1, 8-i*3, 0, -.2f*s, 0);
            }
            a.detail(root, "ridge", s*3, 12, 1, 1, 1, 10, 0, .15f*s, 0);
        }
        a.detail(root.getChild("tail"), "barb", 0, 0, 15, 1, 1, 4, 0, 0, 0);
    }

    private static void jellyDetails(CreatureAtlas a, PartDefinition root) {
        var bell = root.getChild("bell");
        a.detail(bell, "dome", 0, -9, 0, 9, 3, 9, 0, 0, 0);
        a.detail(bell, "glow", 0, -10.5f, 0, 5, 1, 5, 0, 0, 0);
        for (int i = 0; i < 12; i++) {
            float angle = i*Mth.PI/6;
            a.detail(bell, "fringe", 6*Mth.sin(angle), 0, 6*Mth.cos(angle), 3, 2, 2, 0, angle, 0);
        }
        for (int i = 0; i < 6; i++) {
            a.detail(root.getChild("tentacle_"+i), "glow", 0, 10, 0, 1, 2, 1, 0, 0, 0);
        }
    }

    private static void squidDetails(CreatureAtlas a, PartDefinition root) {
        a.detail(root.getChild("mantle"), "ridge", 0, -15, 0, 6, 3, 6, 0, 0, 0);
        a.detail(root.getChild("mantle"), "ridge", 0, -17, 0, 3, 2, 3, 0, 0, 0);
        for (int s : new int[]{-1, 1}) {
            a.detail(root.getChild("head"), "eye", s*2.4f, 0, -3, 3, 3, 2, 0, 0, 0);
        }
        a.detail(root.getChild("head"), "beak", 0, 1, -3.4f, 2, 3, 2, .32f, 0, 0);
        for (int i = 0; i < 8; i++) {
            var arm = root.getChild("arm_" + i);
            a.detail(arm, "suck", 0, 3, -.5f, 1, 4, 1, 0, 0, 0);
            a.detail(arm, "tentacle", 0, 11, 1, 1, 5+i%3, 1, .48f, 0, 0);
        }
    }

    private static void pufferDetails(CreatureAtlas a, PartDefinition root) {
        var body = root.getChild("body");
        for (int s : new int[]{-1, 1}) {
            a.detail(body, "eye", s*3, -1, -5, 2, 3, 2, 0, 0, 0);
            a.detail(body, "fin", s*5, 1, 0, 1, 3, 6, .2f, 0, 0);
        }
        a.detail(body, "mouth", 0, 1, -5.3f, 3, 2, 2, 0, 0, 0);
        a.detail(body, "beak", 0, 1.5f, -6.3f, 2, 1, 1, 0, 0, 0);
        for (int i = 0; i < 4; i++) {
            a.detail(body, "spike", i*2-3, -5, 0, 1, 3, 1, -.4f, 0, (i-1.5f)*.3f);
        }
    }

    private static void starDetails(CreatureAtlas a, PartDefinition root) {
        a.detail(root, "ridge", 0, 20.5f, 0, 4, 1, 4, 0, 0, 0);
        for (int i = 0; i < 5; i++) {
            var arm = root.getChild("arm_"+i);
            a.detail(arm, "tip", 0, 0, 10, 2, 1, 4, -.13f, 0, 0);
            for (int j=0; j<3; j++) {
                a.detail(arm, "glow", 0, -1, 3+j*2, 1, 1, 1, 0, 0, 0);
            }
        }
    }

    private static void seahorseDetails(CreatureAtlas a, PartDefinition root) {
        for (int s : new int[]{-1, 1}) {
            a.detail(root.getChild("head"), "eye", s*1.3f, -1, -1, 1, 2, 2, 0, 0, 0);
            a.detail(root.getChild("head"), "crown", s, -3.4f, 1, 1, 3, 1, -.45f, 0, s*.32f);
            a.detail(root, "fin", s*2, 16, 1, 1, 3, 4, -.32f, s*.35f, 0);
        }
        a.detail(root.getChild("head"), "mouth", 0, -.5f, -6, 2, 1, 1, 0, 0, 0);
        for (int i = 0; i < 3; i++) {
            a.detail(root, "plate", 0, 15+i*2, -2, 3, 1, 1, 0, 0, 0);
        }
    }

    private static void lionDetails(CreatureAtlas a, PartDefinition root) {
        for (int s : new int[]{-1, 1}) {
            a.detail(root, "eye", s*1.7f, 14, -4.5f, 2, 2, 2, 0, 0, 0);
            a.detail(root, "barb", s*2, 12, -4, 1, 4, 1, .2f, 0, s*.3f);
            for (int i = 0; i < 5; i++) {
                a.detail(root, "fin", s*(4+i*.6f), 15+i*.6f, -2+i, 1, 1, 6+i, -.3f+i*.15f, s*.85f, 0);
            }
        }
        a.detail(root, "mouth", 0, 16, -5, 3, 1, 2, 0, 0, 0);
    }

    private static void ironCrabDetails(CreatureAtlas a, PartDefinition root) {
        var shell = root.getChild("carapace");
        for (int s : new int[]{-1, 1}) {
            a.detail(shell, "eye", s*4, -2.5f, -6, 2, 2, 2, 0, 0, 0);
            a.detail(shell, "plate", s*6, -2, 0, 3, 3, 8, 0, 0, s*.4f);
            var claw = shell.getChild(s < 0 ? "claw_l" : "claw_r");
            a.detail(claw, "fang", s*3, 0, -4, 2, 3, 4, 0, .2f*s, 0);
            a.detail(claw, "fang", s*.6f, .5f, -4, 1, 2, 3, 0, -.2f*s, 0);
            for (int i = 0; i < 3; i++) {
                var leg = shell.getChild((s < 0 ? "leg_l_" : "leg_r_") + i);
                a.detail(leg, "tip", s*5, 1, 0, 1, 3, 1, 0, 0, s*.27f);
            }
        }
    }

    private static void nautilusDetails(CreatureAtlas a, PartDefinition root) {
        for (int s : new int[]{-1, 1}) {
            a.detail(root.getChild("hood"), "eye", s*3, 2, -3, 2, 2, 2, 0, 0, 0);
            a.detail(root.getChild("shell"), "plate", s*4, 0, 3, 3, 6, 6, 0, 0, .25f*s);
        }
        for (int i = 0; i < 6; i++) {
            a.detail(root.getChild("tentacle_"+i), "tip", 0, 0, -4, 1, 1, 3, -.35f, 0, 0);
        }
    }

    private static void barracudaDetails(CreatureAtlas a, PartDefinition root) {
        for (int s : new int[]{-1, 1}) {
            a.detail(root, "eye", s*2, 14, -7, 2, 2, 2, 0, 0, 0);
            a.detail(root, "gill", s*2.5f, 15, -4, 1, 4, 1, .28f, 0, 0);
            a.detail(root.getChild("tail"), "fin", 0, s*4, 6, 1, 6, 2, s*.55f, 0, 0);
            a.detail(root.getChild("jaw"), "fang", s, 0, -3, 1, 2, 1, 0, 0, 0);
        }
        a.detail(root, "fin", 0, 11, 6, 1, 3, 3, -.35f, 0, 0);
    }
}
