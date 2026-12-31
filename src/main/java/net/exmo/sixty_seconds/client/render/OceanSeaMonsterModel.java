package net.exmo.sixty_seconds.client.render;

import net.exmo.sixty_seconds.client.model.CreatureAtlas;
import net.exmo.sixty_seconds.entity.OceanSeaMonsterEntity;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.util.Mth;

/** 各变体独立展开 UV，修改几何后通过 CreatureMeshCheck 重新导出贴图。 */
public class OceanSeaMonsterModel extends EntityModel<OceanSeaMonsterEntity> {


    private static final int CLASSIC_TENTACLES = 8;
    private static final int ABYSS_TENTACLES = 6;
    private static final int ABYSS_SEGMENTS = 4;
    private static final int SERPENT_SEGMENTS = 8;
    /** 克拉肯腕足数量（独立建模）。 */
    private static final int KRAKEN_ARMS = 8;
    /** 海蛇躯干节数（独立建模）。 */
    private static final int SS_SEGMENTS = 7;

    private final ModelPart root;

    // ── classic（利维坦）────────────
    private final ModelPart classic;
    private final ModelPart body;
    private final ModelPart leftEye;
    private final ModelPart rightEye;
    private final ModelPart[] tentacles = new ModelPart[CLASSIC_TENTACLES];

    // ── abyss_kraken ────────────────────────────────────────────────
    private final ModelPart abyss;
    private final ModelPart abyssMantle;
    private final ModelPart abyssEyeL;
    private final ModelPart abyssEyeR;
    private final ModelPart[] abyssTentacles = new ModelPart[ABYSS_TENTACLES];
    private final ModelPart[][] abyssSegs = new ModelPart[ABYSS_TENTACLES][ABYSS_SEGMENTS];

    // ── trench_serpent ──────────────────────────────────────────────
    private final ModelPart serpent;
    private final ModelPart serpentHead;
    private final ModelPart serpentJaw;
    private final ModelPart[] serpentSegs = new ModelPart[SERPENT_SEGMENTS];
    private final ModelPart serpentTailFin;
    private final ModelPart serpentPectL;
    private final ModelPart serpentPectR;

    // ── kraken（克拉肯，独立建模，不再复用 classic 章鱼几何）──────────
    private final ModelPart kraken;
    private final ModelPart krakenHead;
    private final ModelPart krakenMantle;
    private final ModelPart[] krakenArms = new ModelPart[KRAKEN_ARMS];

    // ── sea_serpent（海蛇，独立建模，不再复用 classic 章鱼几何）────────
    private final ModelPart seaSerpent;
    private final ModelPart ssHead;
    private final ModelPart ssJaw;
    private final ModelPart[] ssSegs = new ModelPart[SS_SEGMENTS];
    private final ModelPart ssFin;
    private final ModelPart ssPectL;
    private final ModelPart ssPectR;

    // ── sunken_leviathan ────────────────────────────────────────────
    private final ModelPart leviathan;
    private final ModelPart leviHead;
    private final ModelPart leviMaw;
    private final ModelPart leviTorso;
    private final ModelPart leviTail;
    private final ModelPart leviFluke;
    private final ModelPart leviFlipperL;
    private final ModelPart leviFlipperR;

    public OceanSeaMonsterModel(ModelPart root) {
        this.root = root;

        this.classic = root.getChild("classic");
        this.body = classic.getChild("body");
        this.leftEye = body.getChild("left_eye");
        this.rightEye = body.getChild("right_eye");
        for (int i = 0; i < CLASSIC_TENTACLES; i++) {
            tentacles[i] = classic.getChild("tentacle_" + i);
        }

        this.abyss = root.getChild("abyss_kraken");
        this.abyssMantle = abyss.getChild("mantle");
        this.abyssEyeL = abyssMantle.getChild("eye_l");
        this.abyssEyeR = abyssMantle.getChild("eye_r");
        for (int i = 0; i < ABYSS_TENTACLES; i++) {
            abyssTentacles[i] = abyss.getChild("arm_" + i);
            ModelPart seg = abyssTentacles[i];
            for (int k = 0; k < ABYSS_SEGMENTS; k++) {
                seg = seg.getChild("seg_" + k);
                abyssSegs[i][k] = seg;
                // 逐节缩窄（ModelPart 的 scale 会向子节点传递，天然形成锥形）
                seg.xScale = seg.zScale = 0.9F;
            }
        }

        this.serpent = root.getChild("trench_serpent");
        this.serpentHead = serpent.getChild("head");
        this.serpentJaw = serpentHead.getChild("jaw");
        ModelPart sSeg = serpent;
        for (int k = 0; k < SERPENT_SEGMENTS; k++) {
            sSeg = sSeg.getChild("seg_" + k);
            serpentSegs[k] = sSeg;
            if (k > 0) {
                sSeg.xScale = sSeg.yScale = sSeg.zScale = 0.93F;
            }
        }
        this.serpentTailFin = serpentSegs[SERPENT_SEGMENTS - 1].getChild("tail_tip").getChild("tail_fin");
        this.serpentPectL = serpent.getChild("pect_l");
        this.serpentPectR = serpent.getChild("pect_r");

        // ── kraken（克拉肯，独立几何）──
        this.kraken = root.getChild("kraken");
        this.krakenHead = kraken.getChild("head");
        this.krakenMantle = kraken.getChild("mantle");
        for (int i = 0; i < KRAKEN_ARMS; i++) {
            krakenArms[i] = kraken.getChild("arm_" + i);
        }

        // ── sea_serpent（海蛇，独立几何）──
        this.seaSerpent = root.getChild("sea_serpent");
        this.ssHead = seaSerpent.getChild("head");
        this.ssJaw = ssHead.getChild("jaw");
        ModelPart ssSeg = seaSerpent;
        for (int k = 0; k < SS_SEGMENTS; k++) {
            ssSeg = ssSeg.getChild("seg_" + k);
            ssSegs[k] = ssSeg;
            if (k > 0) {
                ssSeg.xScale = ssSeg.yScale = ssSeg.zScale = 0.94F;
            }
        }
        this.ssFin = ssSegs[SS_SEGMENTS - 1].getChild("fin");
        this.ssPectL = seaSerpent.getChild("pect_l");
        this.ssPectR = seaSerpent.getChild("pect_r");

        this.leviathan = root.getChild("sunken_leviathan");
        this.leviHead = leviathan.getChild("head");
        this.leviMaw = leviHead.getChild("maw");
        this.leviTorso = leviathan.getChild("torso");
        this.leviTail = leviTorso.getChild("tail");
        this.leviFluke = leviTail.getChild("fluke");
        this.leviFlipperL = leviathan.getChild("flipper_l");
        this.leviFlipperR = leviathan.getChild("flipper_r");
    }

    public static LayerDefinition create() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition part = mesh.getRoot();

        buildClassic(part.addOrReplaceChild("classic", CubeListBuilder.create(), PartPose.ZERO));
        buildAbyssKraken(part.addOrReplaceChild("abyss_kraken", CubeListBuilder.create(), PartPose.ZERO));
        buildTrenchSerpent(part.addOrReplaceChild("trench_serpent", CubeListBuilder.create(), PartPose.ZERO));
        buildSunkenLeviathan(part.addOrReplaceChild("sunken_leviathan", CubeListBuilder.create(), PartPose.ZERO));
        // 独立建模：克拉肯 / 海蛇（不再复用 classic 章鱼几何）
        buildKraken(part.addOrReplaceChild("kraken", CubeListBuilder.create(), PartPose.offsetAndRotation(0,24,0,0,0,Mth.PI)));
        buildSeaSerpent(part.addOrReplaceChild("sea_serpent", CubeListBuilder.create(), PartPose.ZERO));

        return CreatureAtlas.layer(mesh);
    }

    // ════════════════════════════════════════════════════════════════
    // KRAKEN 克拉肯（独立建模·重制）：锥形外套膜 + 顶部脊 + 巨眼头 + 喙
    //   + 眼柄发光巨眼 + 大侧鳍 + 8 条三节渐细腕足（带吸盘）
    // 贴图：ocean_kraken.png
    // ════════════════════════════════════════════════════════════════
    private static void buildKraken(PartDefinition part) {
        CreatureAtlas atlas = new CreatureAtlas();
        // 锥形外套膜 + 顶部脊
        part.addOrReplaceChild("mantle",
                atlas.box(-7.0F, -16.0F, -7.0F, 14.0F, 16.0F, 14.0F),
                PartPose.offset(0.0F, 24.0F, 0.0F));
        part.addOrReplaceChild("mantle_ridge",
                atlas.box(-2.0F, -4.0F, -7.0F, 4.0F, 4.0F, 14.0F),
                PartPose.offset(0.0F, 24.0F, 0.0F));

        // 头部 + 喙
        part.addOrReplaceChild("head",
                atlas.box(-5.0F, -4.0F, -5.0F, 10.0F, 8.0F, 10.0F),
                PartPose.offset(0.0F, 12.0F, -2.0F));
        part.getChild("head").addOrReplaceChild("beak",
                atlas.box(-2.5F, 0.0F, -3.0F, 5.0F, 5.0F, 5.0F),
                PartPose.offset(0.0F, -2F, -2F));

        // 眼柄 + 巨眼 + 发光瞳
        part.getChild("head").addOrReplaceChild("eye_stalk_l",
                atlas.box(-0.5F, -3.0F, -0.5F, 1.0F, 4.0F, 1.0F),
                PartPose.offsetAndRotation(3.5F, 1F, -3F,  0.0F,  0.0F,  -0.25F));
        part.getChild("head").addOrReplaceChild("eye_l",
                atlas.box(-2.0F, -2.0F, -2.0F, 4.0F, 4.0F, 4.0F),
                PartPose.offset(4.5F, 3F, -3F));
        part.getChild("head").addOrReplaceChild("pupil_l",
                atlas.box(-1.0F, -1.0F, -0.5F, 2.0F, 2.0F, 1.0F),
                PartPose.offset(4.5F, 3F, -5F));
        part.getChild("head").addOrReplaceChild("eye_stalk_r",
                atlas.box(-0.5F, -3.0F, -0.5F, 1.0F, 4.0F, 1.0F),
                PartPose.offsetAndRotation(-3.5F, 1F, -3F,  0.0F,  0.0F,  0.25F));
        part.getChild("head").addOrReplaceChild("eye_r",
                atlas.box(-2.0F, -2.0F, -2.0F, 4.0F, 4.0F, 4.0F),
                PartPose.offset(-4.5F, 3F, -3F));
        part.getChild("head").addOrReplaceChild("pupil_r",
                atlas.box(-1.0F, -1.0F, -0.5F, 2.0F, 2.0F, 1.0F),
                PartPose.offset(-4.5F, 3F, -5F));

        // 大侧鳍
        part.addOrReplaceChild("fin_l",
                atlas.box(-7.0F, 0.0F, -3.0F, 7.0F, 1.0F, 6.0F),
                PartPose.offsetAndRotation(-6.0F, 6.0F, 0.0F, 0.0F, 0.0F, 0.40F));
        part.addOrReplaceChild("fin_r",
                atlas.box(0.0F, 0.0F, -3.0F, 7.0F, 1.0F, 6.0F),
                PartPose.offsetAndRotation(6.0F, 6.0F, 0.0F, 0.0F, 0.0F, -0.40F));

        // 8 条三节渐细腕足，逐条展开按 45° 分布
        float[][] armDefs = {
                { 3.5F, 8.0F,  3.5F, 0.0F, 0.0F,    0.0F},
                { 0.0F, 8.0F,  5.0F, 0.0F, 0.7854F, 0.0F},
                {-3.5F, 8.0F,  3.5F, 0.0F, 1.5708F, 0.0F},
                {-5.0F, 8.0F,  0.0F, 0.0F, 2.3562F, 0.0F},
                {-3.5F, 8.0F, -3.5F, 0.0F, 3.1416F, 0.0F},
                { 0.0F, 8.0F, -5.0F, 0.0F, 3.9270F, 0.0F},
                { 3.5F, 8.0F, -3.5F, 0.0F, 4.7124F, 0.0F},
                { 5.0F, 8.0F,  0.0F, 0.0F, 5.4978F, 0.0F},
        };
        for (int i = 0; i < 8; i++) {
            float[] a = armDefs[i];
            PartDefinition arm = part.addOrReplaceChild("arm_" + i,
                    CubeListBuilder.create(),
                    PartPose.offsetAndRotation(a[0], a[1], a[2], a[3], a[4], a[5]));
            arm.addOrReplaceChild("seg0",
                    atlas.box(-2.0F, -5.0F, -2.0F, 4.0F, 5.0F, 4.0F),
                    PartPose.ZERO);
            arm.addOrReplaceChild("suck0",
                    atlas.box(-1.2F, -4.0F, 1.6F, 2.4F, 1.0F, 1.0F),
                    PartPose.ZERO);
            PartDefinition k1 = arm.addOrReplaceChild("seg1",
                    atlas.box(-1.5F, -4.0F, -1.5F, 3.0F, 4.0F, 3.0F),
                    PartPose.offsetAndRotation(0.0F, -4.0F, 0.0F, -0.12F, 0.0F, 0.0F));
            k1.addOrReplaceChild("suck1",
                    atlas.box(-1.0F, -3.0F, 1.2F, 2.0F, 1.0F, 1.0F),
                    PartPose.ZERO);
            PartDefinition k2 = k1.addOrReplaceChild("seg2",
                    atlas.box(-1.0F, -4.0F, -1.0F, 2.0F, 4.0F, 2.0F),
                    PartPose.offsetAndRotation(0.0F, -4.0F, 0.0F, -0.18F, 0.0F, 0.0F));
            k2.addOrReplaceChild("suck2",
                    atlas.box(-0.6F, -3.0F, 0.8F, 1.2F, 1.0F, 1.0F),
                    PartPose.ZERO);
        }
        krakenDetails(atlas, part);
    }

    // ════════════════════════════════════════════════════════════════
    // SEA_SERPENT 海蛇（独立建模）：7 节渐细蛇躯 + 长头利颌 + 背鳍带 + 尾鳍
    // 贴图：ocean_serpent.png
    // ════════════════════════════════════════════════════════════════
    private static void buildSeaSerpent(PartDefinition part) {
        CreatureAtlas atlas = new CreatureAtlas();
        part.addOrReplaceChild("head",
                atlas.box(-3.5F, -3.5F, -8.0F, 7.0F, 7.0F, 8.0F),
                PartPose.offset(0.0F, 16.0F, 0.0F));
        part.getChild("head").addOrReplaceChild("jaw",
                atlas.box(-3.0F, 0.0F, -7.0F, 6.0F, 2.5F, 7.0F),
                PartPose.offset(0.0F, 3.5F, 0.0F));
        part.getChild("head").addOrReplaceChild("horn_l",
                atlas.box(0.0F, -4.0F, -1.0F, 1.5F, 4.0F, 1.5F),
                PartPose.offsetAndRotation(2.0F, -3.0F, -4.0F, 0.0F, 0.0F, -0.30F));
        part.getChild("head").addOrReplaceChild("horn_r",
                atlas.box(-1.5F, -4.0F, -1.0F, 1.5F, 4.0F, 1.5F),
                PartPose.offsetAndRotation(-2.0F, -3.0F, -4.0F, 0.0F, 0.0F, 0.30F));
        // 7 节躯干：父子链逐节嵌套（逐节缩小由构造器 scale 完成）
        PartDefinition s0 = part.addOrReplaceChild("seg_0",
                atlas.box(-5.0F, -2.5F, 0.0F, 10.0F, 5.0F, 8.0F),
                PartPose.offset(0.0F, 16.0F, 0.0F));
        PartDefinition s1 = s0.addOrReplaceChild("seg_1",
                atlas.box(-4.65F, -4.65F, -0.5F, 9.3F, 9.3F, 7.6F),
                PartPose.offset(0.0F, 0.0F, 7.4F));
        PartDefinition s2 = s1.addOrReplaceChild("seg_2",
                atlas.box(-4.3F, -4.3F, -0.5F, 8.6F, 8.6F, 7.2F),
                PartPose.offset(0.0F, 0.0F, 7.0F));
        PartDefinition s3 = s2.addOrReplaceChild("seg_3",
                atlas.box(-3.95F, -3.95F, -0.5F, 7.9F, 7.9F, 6.8F),
                PartPose.offset(0.0F, 0.0F, 6.6F));
        PartDefinition s4 = s3.addOrReplaceChild("seg_4",
                atlas.box(-3.6F, -3.6F, -0.5F, 7.2F, 7.2F, 6.4F),
                PartPose.offset(0.0F, 0.0F, 6.2F));
        PartDefinition s5 = s4.addOrReplaceChild("seg_5",
                atlas.box(-3.25F, -3.25F, -0.5F, 6.5F, 6.5F, 6.0F),
                PartPose.offset(0.0F, 0.0F, 5.8F));
        PartDefinition s6 = s5.addOrReplaceChild("seg_6",
                atlas.box(-2.9F, -2.9F, -0.5F, 5.8F, 5.8F, 5.6F),
                PartPose.offset(0.0F, 0.0F, 5.4F));
        s6.addOrReplaceChild("fin",
                atlas.box(-0.5F, -4.0F, 0.0F, 1.0F, 8.0F, 6.0F),
                PartPose.offset(0.0F, 0.0F, 5.0F));
        part.addOrReplaceChild("pect_l",
                atlas.box(-5.0F, -1.0F, -2.0F, 5.0F, 1.5F, 4.0F),
                PartPose.offsetAndRotation(-3.0F, 17.0F, -2.0F, 0.0F, 0.0F, 0.35F));
        part.addOrReplaceChild("pect_r",
                atlas.box(0.0F, -1.0F, -2.0F, 5.0F, 1.5F, 4.0F),
                PartPose.offsetAndRotation(3.0F, 17.0F, -2.0F, 0.0F, 0.0F, -0.35F));
        seaSerpentDetails(atlas, part);
    }

    // ════════════════════════════════════════════════════════════════
    // classic（利维坦）
    // 现在仅 LEVIATHAN 利维坦继续使用此章鱼几何
    // ════════════════════════════════════════════════════════════════
    private static void buildClassic(PartDefinition part) {
        CreatureAtlas atlas = new CreatureAtlas();
        PartDefinition bodyDef = part.addOrReplaceChild("body",
                atlas.box(-7.0F, -9.0F, -7.0F, 14.0F, 18.0F, 14.0F),
                PartPose.offset(0.0F, 24.0F, 0.0F));

        bodyDef.addOrReplaceChild("crest",
                atlas.box(-4.0F, -4.0F, -1.0F, 8.0F, 4.0F, 2.0F),
                PartPose.offset(0.0F, -9.0F, 0.0F));

        bodyDef.addOrReplaceChild("left_eye",
                atlas.box(-2.0F, -2.0F, -2.0F, 4.0F, 4.0F, 4.0F),
                PartPose.offset(5.0F, -3.0F, -7.0F));
        bodyDef.addOrReplaceChild("right_eye",
                atlas.box(-2.0F, -2.0F, -2.0F, 4.0F, 4.0F, 4.0F),
                PartPose.offset(-5.0F, -3.0F, -7.0F));

        bodyDef.addOrReplaceChild("beak",
                atlas.box(-3.0F, 0.0F, -2.0F, 6.0F, 3.0F, 3.0F),
                PartPose.offset(0.0F, 5.0F, -6.0F));

        for (int i = 0; i < CLASSIC_TENTACLES; i++) {
            double angle = (2 * Math.PI / CLASSIC_TENTACLES) * i;
            float x = (float) (Math.cos(angle) * 6.0);
            float z = (float) (Math.sin(angle) * 6.0);
            PartDefinition tentDef = part.addOrReplaceChild("tentacle_" + i,
                    CubeListBuilder.create(),
                    PartPose.offsetAndRotation(x, 24.0F + 7.0F, z, 0.3F, (float) angle, 0.0F));
            PartDefinition s1 = tentDef.addOrReplaceChild("seg1",
                    atlas.box(-2.0F, 0.0F, -2.0F, 4.0F, 8.0F, 4.0F),
                    PartPose.ZERO);
            PartDefinition s2 = s1.addOrReplaceChild("seg2",
                    atlas.box(-1.5F, 0.0F, -1.5F, 3.0F, 7.0F, 3.0F),
                    PartPose.offset(0.0F, 8.0F, 0.0F));
            s2.addOrReplaceChild("seg3",
                    atlas.box(-1.0F, 0.0F, -1.0F, 2.0F, 6.0F, 2.0F),
                    PartPose.offset(0.0F, 7.0F, 0.0F));
        }
        classicDetails(atlas, part);
    }

    // ════════════════════════════════════════════════════════════════
    // ABYSS_KRAKEN 深渊克拉肯：装甲化头足类，6 条四节长臂
    // ════════════════════════════════════════════════════════════════
    private static void buildAbyssKraken(PartDefinition part) {
        CreatureAtlas atlas = new CreatureAtlas();
        PartDefinition mantle = part.addOrReplaceChild("mantle",
                atlas.box(-8.0F, -11.0F, -8.0F, 16.0F, 22.0F, 16.0F),
                PartPose.offset(0.0F, 13.0F, 0.0F));

        mantle.addOrReplaceChild("ridge",
                atlas.box(-2.0F, -6.0F, -9.0F, 4.0F, 6.0F, 18.0F),
                PartPose.offset(0.0F, -10.0F, 1.0F));
        mantle.addOrReplaceChild("crown",
                atlas.box(-5.0F, -5.0F, -1.5F, 10.0F, 5.0F, 3.0F),
                PartPose.offsetAndRotation(0.0F, -10.0F, -6.0F, -0.4F, 0.0F, 0.0F));

        PartDefinition eyeL = mantle.addOrReplaceChild("eye_l",
                atlas.box(-2.5F, -2.5F, -2.5F, 5.0F, 5.0F, 5.0F),
                PartPose.offset(5.5F, -3.0F, -7.5F));
        eyeL.addOrReplaceChild("glow",
                atlas.box(-1.5F, -1.5F, -0.5F, 3.0F, 3.0F, 1.0F),
                PartPose.offset(0.0F, 0.0F, -3.0F));
        PartDefinition eyeR = mantle.addOrReplaceChild("eye_r",
                atlas.box(-2.5F, -2.5F, -2.5F, 5.0F, 5.0F, 5.0F, true),
                PartPose.offset(-5.5F, -3.0F, -7.5F));
        eyeR.addOrReplaceChild("glow",
                atlas.box(-1.5F, -1.5F, -0.5F, 3.0F, 3.0F, 1.0F),
                PartPose.offset(0.0F, 0.0F, -3.0F));

        mantle.addOrReplaceChild("beak",
                atlas.box(-4.0F, 0.0F, -2.0F, 8.0F, 4.0F, 4.0F),
                PartPose.offset(0.0F, 7.0F, -7.0F));

        // 6 条四节长臂
        for (int i = 0; i < ABYSS_TENTACLES; i++) {
            double angle = (2 * Math.PI / ABYSS_TENTACLES) * i;
            float x = (float) (Math.cos(angle) * 6.5);
            float z = (float) (Math.sin(angle) * 6.5);
            PartDefinition arm = part.addOrReplaceChild("arm_" + i,
                    CubeListBuilder.create(),
                    PartPose.offsetAndRotation(x, 22.0F, z, 0.25F, (float) angle, 0.0F));
            PartDefinition s0 = arm.addOrReplaceChild("seg_0",
                    atlas.box(-2.5F, 0.0F, -2.5F, 5.0F, 10.0F, 5.0F),
                    PartPose.ZERO);
            PartDefinition s1 = s0.addOrReplaceChild("seg_1",
                    atlas.box(-2.0F, 0.0F, -2.0F, 4.0F, 9.0F, 4.0F),
                    PartPose.offset(0.0F, 9.5F, 0.0F));
            PartDefinition s2 = s1.addOrReplaceChild("seg_2",
                    atlas.box(-1.5F, 0.0F, -1.5F, 3.0F, 8.0F, 3.0F),
                    PartPose.offset(0.0F, 8.5F, 0.0F));
            PartDefinition s3 = s2.addOrReplaceChild("seg_3",
                    atlas.box(-1.0F, 0.0F, -1.0F, 2.0F, 8.0F, 2.0F),
                    PartPose.offset(0.0F, 7.5F, 0.0F));
            // 末节倒钩
            s3.addOrReplaceChild("barb",
                    atlas.box(-1.0F, 0.0F, -1.0F, 2.0F, 4.0F, 2.0F),
                    PartPose.offsetAndRotation(0.0F, 7.5F, 0.0F, 0.5F, 0.0F, 0.0F));
        }
        abyssKrakenDetails(atlas, part);
    }

    // ════════════════════════════════════════════════════════════════
    // TRENCH_SERPENT 海沟巨蛇：长头 + 双角 + 8 节蛇躯 + 背鳍带
    // ════════════════════════════════════════════════════════════════
    private static void buildTrenchSerpent(PartDefinition part) {
        CreatureAtlas atlas = new CreatureAtlas();
        PartDefinition head = part.addOrReplaceChild("head",
                atlas.box(-6.0F, -5.5F, -16.0F, 12.0F, 11.0F, 16.0F),
                PartPose.offset(0.0F, 16.0F, -6.0F));

        PartDefinition jaw = head.addOrReplaceChild("jaw",
                atlas.box(-6.0F, 0.0F, -14.0F, 12.0F, 4.0F, 14.0F),
                PartPose.offsetAndRotation(0.0F, 5.5F, -1.0F, 0.15F, 0.0F, 0.0F));
        jaw.addOrReplaceChild("fang_l",
                atlas.box(-0.5F, -4.0F, -0.5F, 1.0F, 4.0F, 1.0F),
                PartPose.offset(4.0F, 0.0F, -12.0F));
        jaw.addOrReplaceChild("fang_r",
                atlas.box(-0.5F, -4.0F, -0.5F, 1.0F, 4.0F, 1.0F),
                PartPose.offset(-4.0F, 0.0F, -12.0F));

        head.addOrReplaceChild("horn_l",
                atlas.box(-1.0F, -9.0F, -1.0F, 2.0F, 9.0F, 2.0F),
                PartPose.offsetAndRotation(3.5F, -5.0F, -4.0F, -0.45F, 0.0F, 0.25F));
        head.addOrReplaceChild("horn_r",
                atlas.box(-1.0F, -9.0F, -1.0F, 2.0F, 9.0F, 2.0F, true),
                PartPose.offsetAndRotation(-3.5F, -5.0F, -4.0F, -0.45F, 0.0F, -0.25F));
        head.addOrReplaceChild("eye_l",
                atlas.box(-1.5F, -1.5F, -1.0F, 3.0F, 3.0F, 2.0F),
                PartPose.offsetAndRotation(5.2F, -2.0F, -11.0F, 0.0F, 1.5708F, 0.0F));
        head.addOrReplaceChild("eye_r",
                atlas.box(-1.5F, -1.5F, -1.0F, 3.0F, 3.0F, 2.0F),
                PartPose.offsetAndRotation(-5.2F, -2.0F, -11.0F, 0.0F, -1.5708F, 0.0F));

        // 8 节蛇躯逐节嵌套（父节缩放向子节传递，形成自然收窄）
        PartDefinition cur = part;
        for (int k = 0; k < SERPENT_SEGMENTS; k++) {
            PartPose pose = (k == 0)
                    ? PartPose.offset(0.0F, 16.0F, -6.0F)
                    : PartPose.offset(0.0F, 0.0F, 9.5F);
            cur = cur.addOrReplaceChild("seg_" + k,
                    atlas.box(-5.5F, -5.5F, 0.0F, 11.0F, 11.0F, 10.0F),
                    pose);
            if (k < 6) {
                cur.addOrReplaceChild("dorsal",
                        atlas.box(0.0F, -7.0F, 0.0F, 0.0F, 7.0F, 10.0F),
                        PartPose.offset(0.0F, -5.5F, 0.0F));
            }
        }
        PartDefinition tip = cur.addOrReplaceChild("tail_tip",
                atlas.box(-2.5F, -2.5F, 0.0F, 5.0F, 5.0F, 8.0F),
                PartPose.offset(0.0F, 0.0F, 9.5F));
        tip.addOrReplaceChild("tail_fin",
                atlas.box(0.0F, -7.0F, 0.0F, 0.0F, 14.0F, 10.0F),
                PartPose.offset(0.0F, 0.0F, 7.0F));

        part.addOrReplaceChild("pect_l",
                atlas.box(0.0F, -1.0F, -2.5F, 9.0F, 2.0F, 5.0F),
                PartPose.offsetAndRotation(5.0F, 18.0F, 2.0F, 0.0F, 0.0F, 0.35F));
        part.addOrReplaceChild("pect_r",
                atlas.box(-9.0F, -1.0F, -2.5F, 9.0F, 2.0F, 5.0F, true),
                PartPose.offsetAndRotation(-5.0F, 18.0F, 2.0F, 0.0F, 0.0F, -0.35F));
        trenchSerpentDetails(atlas, part);
    }

    // ════════════════════════════════════════════════════════════════
    // SUNKEN_LEVIATHAN 沉没利维坦：巨口鲸兽 + 骨脊 + 外露肋骨
    // ════════════════════════════════════════════════════════════════
    private static void buildSunkenLeviathan(PartDefinition part) {
        CreatureAtlas atlas = new CreatureAtlas();
        PartDefinition head = part.addOrReplaceChild("head",
                atlas.box(-7.0F, -6.0F, -14.0F, 14.0F, 12.0F, 14.0F),
                PartPose.offset(0.0F, 14.0F, -8.0F));

        PartDefinition maw = head.addOrReplaceChild("maw",
                atlas.box(-7.0F, 0.0F, -12.0F, 14.0F, 4.0F, 12.0F),
                PartPose.offsetAndRotation(0.0F, 6.0F, -1.0F, 0.25F, 0.0F, 0.0F));
        maw.addOrReplaceChild("teeth",
                atlas.box(-7.0F, -2.0F, 0.0F, 14.0F, 2.0F, 1.0F),
                PartPose.offset(0.0F, 0.0F, -12.0F));
        head.addOrReplaceChild("eye_l",
                atlas.box(-1.5F, -1.5F, -1.0F, 3.0F, 3.0F, 2.0F),
                PartPose.offsetAndRotation(7.2F, -2.0F, -9.0F, 0.0F, 1.5708F, 0.0F));
        head.addOrReplaceChild("eye_r",
                atlas.box(-1.5F, -1.5F, -1.0F, 3.0F, 3.0F, 2.0F),
                PartPose.offsetAndRotation(-7.2F, -2.0F, -9.0F, 0.0F, -1.5708F, 0.0F));
        head.addOrReplaceChild("barnacle_a",
                atlas.box(-1.5F, -1.0F, -1.5F, 3.0F, 2.0F, 3.0F),
                PartPose.offset(4.0F, -6.5F, -6.0F));
        head.addOrReplaceChild("barnacle_b",
                atlas.box(-1.5F, -1.0F, -1.5F, 3.0F, 2.0F, 3.0F),
                PartPose.offset(-3.0F, -6.5F, -10.0F));

        PartDefinition torso = part.addOrReplaceChild("torso",
                atlas.box(-8.0F, -7.0F, 0.0F, 16.0F, 14.0F, 20.0F),
                PartPose.offset(0.0F, 14.0F, -8.0F));

        torso.addOrReplaceChild("spine_plate",
                atlas.box(-2.0F, -5.0F, 0.0F, 4.0F, 5.0F, 14.0F),
                PartPose.offset(0.0F, -7.0F, 3.0F));
        for (int k = 0; k < 4; k++) {
            torso.addOrReplaceChild("spike_" + k,
                    atlas.box(-1.0F, -7.0F, -1.0F, 2.0F, 7.0F, 2.0F),
                    PartPose.offsetAndRotation(0.0F, -11.0F, 2.0F + k * 4.0F, -0.15F, 0.0F, 0.0F));
            torso.addOrReplaceChild("rib_l_" + k,
                    atlas.box(-1.0F, 0.0F, -1.0F, 2.0F, 8.0F, 2.0F),
                    PartPose.offsetAndRotation(8.0F, -2.0F, 3.0F + k * 4.0F, 0.0F, 0.0F, -0.45F));
            torso.addOrReplaceChild("rib_r_" + k,
                    atlas.box(-1.0F, 0.0F, -1.0F, 2.0F, 8.0F, 2.0F, true),
                    PartPose.offsetAndRotation(-8.0F, -2.0F, 3.0F + k * 4.0F, 0.0F, 0.0F, 0.45F));
        }

        PartDefinition tail = torso.addOrReplaceChild("tail",
                atlas.box(-4.0F, -4.0F, 0.0F, 8.0F, 8.0F, 12.0F),
                PartPose.offset(0.0F, 0.0F, 20.0F));
        tail.addOrReplaceChild("fluke",
                atlas.box(-7.0F, 0.0F, 0.0F, 14.0F, 1.0F, 8.0F),
                PartPose.offset(0.0F, 0.0F, 12.0F));

        part.addOrReplaceChild("flipper_l",
                atlas.box(0.0F, -1.0F, -3.0F, 10.0F, 2.0F, 6.0F),
                PartPose.offsetAndRotation(8.0F, 19.0F, 2.0F, 0.0F, 0.0F, 0.3F));
        part.addOrReplaceChild("flipper_r",
                atlas.box(-10.0F, -1.0F, -3.0F, 10.0F, 2.0F, 6.0F, true),
                PartPose.offsetAndRotation(-8.0F, 19.0F, 2.0F, 0.0F, 0.0F, -0.3F));
        sunkenLeviathanDetails(atlas, part);
    }

    @Override
    public void setupAnim(OceanSeaMonsterEntity entity, float limbSwing, float limbSwingAmount,
                          float ageInTicks, float netHeadYaw, float headPitch) {
        setupPose(entity.getVariant(), limbSwing, limbSwingAmount, ageInTicks, netHeadYaw, headPitch, entity.hurtTime);
        var combat = entity.bossCombat();
        if (combat.move() != null) applyCombatPose(combat.move().kind, combat.windingUp(), combat.progress());
    }

    public void applyCombatPose(net.exmo.sixty_seconds.entity.BossMove.Kind kind, boolean windingUp, float progress) {
        net.exmo.sixty_seconds.client.model.BossPoses.aquatic(root, kind, windingUp, progress);
    }

    /** 动画姿态单独计算，供客户端和离线美术检查共用。 */
    public void setupPose(OceanSeaMonsterEntity.Variant v, float limbSwing, float limbSwingAmount,
                          float ageInTicks, float netHeadYaw, float headPitch, int hurtTicks) {
        classic.visible = false;
        abyss.visible = false;
        serpent.visible = false;
        leviathan.visible = false;
        kraken.visible = false;
        seaSerpent.visible = false;

        switch (v) {
            case KRAKEN -> {
                kraken.visible = true;
                animKraken(ageInTicks, netHeadYaw, headPitch);
            }
            case SERPENT -> {
                seaSerpent.visible = true;
                animSeaSerpent(ageInTicks, limbSwingAmount, netHeadYaw, headPitch);
            }
            case ABYSS_KRAKEN -> {
                abyss.visible = true;
                animAbyss(ageInTicks, netHeadYaw, headPitch);
            }
            case TRENCH_SERPENT -> {
                serpent.visible = true;
                animSerpent(ageInTicks, limbSwingAmount, netHeadYaw, headPitch);
            }
            case SUNKEN_LEVIATHAN -> {
                leviathan.visible = true;
                animLeviathan(ageInTicks, limbSwingAmount, netHeadYaw, headPitch);
            }
            default -> {
                classic.visible = true;
                animClassic(ageInTicks);
            }
        }

        // 受伤全身抖动（各变体共用根节点抖动）
        if (hurtTicks > 0) {
            float shake = Mth.sin(hurtTicks * 0.9F) * 0.08F;
            root.xRot = shake;
            root.zRot = shake;
        } else {
            root.xRot = 0.0F;
            root.zRot = 0.0F;
        }
    }

    /** 克拉肯：外套膜呼吸 + 8 腕足波浪摆动 + 头部朝向。 */
    private void animKraken(float ageInTicks, float netHeadYaw, float headPitch) {
        float t = ageInTicks * 0.12F;
        krakenMantle.xScale = 1.0F + Mth.sin(t * 1.1F) * 0.06F;
        krakenMantle.zScale = 1.0F + Mth.sin(t * 1.1F) * 0.06F;
        for (int i = 0; i < KRAKEN_ARMS; i++) {
            krakenArms[i].xRot = Mth.sin(t * 1.3F + i * 0.8F) * 0.32F;
            krakenArms[i].zRot = Mth.cos(t * 1.1F + i * 0.6F) * 0.24F;
        }
        krakenHead.yRot = -Mth.clamp(netHeadYaw, -50, 50) * .008F;
        krakenHead.xRot = -Mth.clamp(headPitch, -35, 35) * .007F;
    }

    /** 海蛇：7 节正弦波动 + 张颌 + 胸鳍扇动。 */
    private void animSeaSerpent(float ageInTicks, float limbSwingAmount, float netHeadYaw, float headPitch) {
        float t = ageInTicks * 0.14F;
        for (int k = 0; k < SS_SEGMENTS; k++) {
            ssSegs[k].yRot = Mth.sin(t * 1.5F - k * 0.65F) * (0.22F + limbSwingAmount * 0.15F);
        }
        ssHead.yRot = netHeadYaw * Mth.DEG_TO_RAD;
        ssHead.xRot = headPitch * Mth.DEG_TO_RAD;
        ssJaw.xRot = 0.12F + Mth.sin(t * 0.8F) * 0.10F;
        ssPectL.zRot = 0.35F + Mth.sin(t * 1.6F) * 0.16F;
        ssPectR.zRot = -0.35F - Mth.sin(t * 1.6F) * 0.16F;
        if (ssFin != null) ssFin.yRot = Mth.sin(t * 1.5F) * 0.20F;
    }

    private void animClassic(float ageInTicks) {
        body.y = 24.0F + Mth.sin(ageInTicks * 0.08F) * 1.0F;

        float eyeGlow = Mth.sin(ageInTicks * 0.15F) * 0.05F;
        leftEye.zScale = leftEye.xScale = 1.0F + eyeGlow;
        rightEye.zScale = rightEye.xScale = 1.0F + eyeGlow;

        for (int i = 0; i < CLASSIC_TENTACLES; i++) {
            float phase = i * 0.785F;
            float swing = Mth.sin(ageInTicks * 0.12F + phase) * 0.3F;
            float swing2 = Mth.cos(ageInTicks * 0.1F + phase) * 0.25F;
            tentacles[i].xRot = 0.3F + swing;
            tentacles[i].zRot = swing2;
            ModelPart seg1 = tentacles[i].getChild("seg1");
            seg1.xRot = swing * 0.5F;
            ModelPart seg2 = seg1.getChild("seg2");
            seg2.xRot = swing * 0.3F;
            seg2.getChild("seg3").xRot = swing * 0.2F;
        }
    }

    private void animAbyss(float ageInTicks, float netHeadYaw, float headPitch) {
        abyssMantle.y = 13.0F + Mth.sin(ageInTicks * 0.06F) * 1.4F;
        abyssMantle.yRot = netHeadYaw * 0.004F;
        abyssMantle.xRot = headPitch * 0.004F;

        float pulse = 1.0F + Mth.sin(ageInTicks * 0.2F) * 0.08F;
        abyssEyeL.xScale = abyssEyeL.yScale = pulse;
        abyssEyeR.xScale = abyssEyeR.yScale = pulse;

        for (int i = 0; i < ABYSS_TENTACLES; i++) {
            float phase = i * 1.047F; // π/3
            float swing = Mth.sin(ageInTicks * 0.09F + phase) * 0.35F;
            abyssTentacles[i].xRot = 0.25F + swing;
            abyssTentacles[i].zRot = Mth.cos(ageInTicks * 0.07F + phase) * 0.28F;
            for (int k = 0; k < ABYSS_SEGMENTS; k++) {
                abyssSegs[i][k].xRot = Mth.sin(ageInTicks * 0.09F + phase - (k + 1) * 0.5F) * (0.16F + k * 0.05F);
            }
        }
    }

    private void animSerpent(float ageInTicks, float limbSwingAmount, float netHeadYaw, float headPitch) {
        float speed = 0.09F + limbSwingAmount * 0.06F;
        serpentHead.yRot = Mth.sin(ageInTicks * speed) * 0.18F + netHeadYaw * 0.005F;
        serpentHead.xRot = headPitch * 0.005F;
        serpentJaw.xRot = 0.15F + Mth.sin(ageInTicks * 0.12F) * 0.18F;

        for (int k = 0; k < SERPENT_SEGMENTS; k++) {
            float wave = Mth.sin(ageInTicks * speed - k * 0.55F);
            serpentSegs[k].yRot = wave * (0.16F + k * 0.015F);
            serpentSegs[k].xRot = Mth.cos(ageInTicks * speed * 0.6F - k * 0.4F) * 0.05F;
        }
        serpentTailFin.yRot = Mth.sin(ageInTicks * speed - SERPENT_SEGMENTS * 0.55F) * 0.3F;
        serpentPectL.zRot = 0.35F + Mth.sin(ageInTicks * 0.1F) * 0.18F;
        serpentPectR.zRot = -0.35F - Mth.sin(ageInTicks * 0.1F) * 0.18F;
    }

    private void animLeviathan(float ageInTicks, float limbSwingAmount, float netHeadYaw, float headPitch) {
        float sway = Mth.sin(ageInTicks * 0.05F);
        leviTorso.yRot = sway * 0.06F;
        leviTorso.y = 14.0F + sway * 1.2F;
        leviHead.y = 14.0F + sway * 1.2F;
        leviHead.yRot = netHeadYaw * 0.004F + sway * 0.05F;
        leviHead.xRot = headPitch * 0.004F;

        // 巨口周期性张合（吞噬预警）
        float open = Mth.sin(ageInTicks * 0.055F);
        leviMaw.xRot = 0.25F + Math.max(0.0F, open) * 0.55F;

        leviTail.yRot = Mth.sin(ageInTicks * (0.07F + limbSwingAmount * 0.05F) - 0.8F) * 0.22F;
        leviFluke.xRot = Mth.sin(ageInTicks * 0.09F - 1.2F) * 0.25F;
        leviFlipperL.zRot = 0.3F + Mth.sin(ageInTicks * 0.06F) * 0.22F;
        leviFlipperR.zRot = -0.3F - Mth.sin(ageInTicks * 0.06F) * 0.22F;
    }

    @Override
    public void renderToBuffer(com.mojang.blaze3d.vertex.PoseStack poseStack,
            com.mojang.blaze3d.vertex.VertexConsumer buffer, int packedLight,
            int packedOverlay, int color) {
        root.render(poseStack, buffer, packedLight, packedOverlay, color);
    }

    private static void krakenDetails(CreatureAtlas a, PartDefinition root) {
        a.detail(root.getChild("mantle"), "ridge", 0, -1, 0, 11, 6, 11, 0, 0, 0);
        a.detail(root.getChild("mantle"), "ridge", 0, 2, 0, 7, 3, 7, 0, 0, 0);
        for (int s : new int[]{-1, 1}) {
            a.detail(root, "plate", s*6, 18, -5, 5, 2, 5, 0, 0, .34f*s);
            for (int i = 0; i < 3; i++) {
                a.detail(root, "fin", s*7, 13+i*3, 1, 4, 2, 9, 0, .22f*s, -.35f*s);
            }
        }
        for (int i = 0; i < 8; i++) {
            var end = root.getChild("arm_"+i).getChild("seg1").getChild("seg2");
            a.detail(end, "barb", 0, -5, 1, 1, 5, 1, -.38f, 0, 0);
        }
    }

    private static void seaSerpentDetails(CreatureAtlas a, PartDefinition root) {
        var head = root.getChild("head");
        a.detail(head, "mouth", 0, 3, -8, 6, 2, 1, 0, 0, 0);
        for (int s : new int[]{-1, 1}) {
            a.detail(head, "eye", s*2.6f, -1, -7.5f, 2, 2, 2, 0, 0, 0);
            a.detail(head, "fang", s*2, 3, -8.5f, 1, 3, 1, 0, 0, 0);
            a.detail(head, "fin", s*4, 0, -2, 1, 5, 8, -.29f, s*.42f, 0);
        }
        var part = root.getChild("seg_0");
        for (int i = 0; i < 7; i++) {
            if (i>0) part = part.getChild("seg_"+i);
            a.detail(part, "fin", 0, -5+i*.33f, 3, 1, 6, 6, -.38f, 0, 0);
            a.detail(part, "glow", 0, -7+i*.33f, 5, 1, 2, 4, -.35f, 0, 0);
        }
    }

    private static void classicDetails(CreatureAtlas a, PartDefinition root) {
        var body = root.getChild("body");
        a.detail(body, "plate", 0, -9, 0, 12, 4, 12, 0, 0, 0);
        for (int s : new int[]{-1, 1}) {
            a.detail(body, "ridge", s*5, -6, -7, 6, 2, 3, 0, 0, -.24f*s);
            a.detail(body, "fin", s*9, -2, 0, 7, 2, 13, 0, -.22f*s, .35f*s);
            for (int i = 0; i < 3; i++) {
                a.detail(body, "gill", s*7, 3, -4+i*4, 1, 8, 2, -.33f, 0, 0);
            }
        }
        for (int i = 0; i < 8; i++) {
            var arm = root.getChild("tentacle_"+i).getChild("seg1");
            a.detail(arm, "suck", 0, 4, 2, 2, 6, 1, 0, 0, 0);
            a.detail(arm.getChild("seg2"), "glow", 0, 4, 1.5f, 1, 5, 1, 0, 0, 0);
        }
    }

    private static void abyssKrakenDetails(CreatureAtlas a, PartDefinition root) {
        var body = root.getChild("mantle");
        for (int s : new int[]{-1, 1}) {
            a.detail(body, "horn", s*6, -11, 0, 2, 11, 3, -.4f, 0, s*.32f);
            a.detail(body, "ridge", s*5, -6, -8, 7, 2, 3, 0, 0, -.32f*s);
            for (int i = 0; i < 3; i++) {
                a.detail(body, "plate", s*8, 2+i*3, 0, 3, 4, 13, 0, .22f*s, -.35f*s);
            }
        }
        for (int i = 0; i < 6; i++) {
            var arm = root.getChild("arm_"+i).getChild("seg_0");
            a.detail(arm, "suck", 0, 4, 2, 2, 5, 1, 0, 0, 0);
            a.detail(arm.getChild("seg_1"), "glow", 0, 3, 1.5f, 1, 5, 1, 0, 0, 0);
        }
    }

    private static void trenchSerpentDetails(CreatureAtlas a, PartDefinition root) {
        var head = root.getChild("head");
        a.detail(head, "mouth", 0, 4, -16, 11, 3, 1, 0, 0, 0);
        for (int s : new int[]{-1, 1}) {
            a.detail(head, "fin", s*7, 0, -4, 2, 7, 12, -.34f, .37f*s, 0);
            a.detail(head, "plate", s*4, -5, -11, 6, 3, 8, -.24f, 0, -.25f*s);
            for (int i = 0; i < 3; i++) {
                a.detail(head, "fang", s*(1+i*2), 5, -16, 1, 3+i%2, 1, 0, 0, 0);
            }
        }
        var seg = root.getChild("seg_0");
        for (int i = 0; i < 6; i++) {
            if (i > 0) seg = seg.getChild("seg_"+i);
            a.detail(seg, "plate", 0, -4, 2, 10-i, 3, 5, -.17f, 0, 0);
        }
    }

    private static void sunkenLeviathanDetails(CreatureAtlas a, PartDefinition root) {
        var head = root.getChild("head");
        a.detail(head, "mouth", 0, 5, -14, 12, 3, 2, 0, 0, 0);
        for (int s : new int[]{-1, 1}) {
            a.detail(head, "plate", s*5, -5, -9, 6, 4, 9, -.22f, 0, -.34f*s);
            a.detail(head, "horn", s*6, -7, -4, 2, 10, 2, -.61f, 0, s*.33f);
            a.detail(head, "fang", s*5, 6, -14, 2, 6, 2, .18f, 0, 0);
            for (int i = 0; i < 3; i++) {
                a.detail(root.getChild("torso"), "barnacle", s*5, -7, i*6+3, 3, 4, 3, -.2f, 0, .28f*s);
                a.detail(root.getChild("torso"), "glow", s*5, -9, i*6+3, 2, 1, 2, 0, 0, 0);
            }
        }
    }
}
