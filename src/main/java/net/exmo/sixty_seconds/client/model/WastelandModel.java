package net.exmo.sixty_seconds.client.model;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.exmo.sixty_seconds.entity.SixtySecondsBossEntity;
import net.exmo.sixty_seconds.entity.SixtySecondsMonsterEntity;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.*;
import net.minecraft.util.Mth;

import java.util.Locale;

import static net.exmo.sixty_seconds.client.model.WastelandModel.Finish.*;

/** 末世生物共用骨架，Y=24 为触地基准。 */
abstract class WastelandModel<T extends SixtySecondsMonsterEntity> extends EntityModel<T> {
    private final ModelPart[] forms;
    private ModelPart active;
    private static final int[] SIDES = {-1, 1};
    private static final String[] LEGS = {"leg_l", "leg_r", "rear_l", "rear_r", "mid_l", "mid_r"};

    WastelandModel(ModelPart root, boolean boss) {
        String[] names = names(boss);
        forms = new ModelPart[names.length];
        for (int i = 0; i < names.length; i++) forms[i] = root.getChild(names[i]);
        active = forms[0];
    }

    private static String[] names(boolean boss) {
        var mobs = SixtySecondsMonsterEntity.Variant.values();
        var bosses = SixtySecondsBossEntity.BossVariant.values();
        String[] result = new String[boss ? bosses.length + 1 : mobs.length];
        if (boss) {
            for (var v : bosses) result[v.id] = v.name().toLowerCase(Locale.ROOT);
            result[bosses.length] = "apex";
        } else for (var v : mobs) result[v.id] = v.name().toLowerCase(Locale.ROOT);
        return result;
    }

    // 部件名中的材质标记交给 tools/creature_art.py。
    enum Finish { SKIN, COAT, TROUSERS, PLATE, HIDE, BONE, BOOT, WRAP,
        LENS, TAR, RUST, HAZARD, GROWTH, FILTER, GLASS, RIB }

    private static PartDefinition joint(PartDefinition parent, String key, float x, float y, float z) {
        return parent.addOrReplaceChild(key, CubeListBuilder.create(), PartPose.offset(x, y, z));
    }

    private static final class Sculpt {
        private final CreatureAtlas atlas = new CreatureAtlas();
        private final PartDefinition form;
        private final String kind;
        private final boolean boss;
        private PartDefinition head, chest;
        private int half, depth, height, skull;

        Sculpt(PartDefinition root, String kind, boolean boss) {
            this.kind = kind;
            this.boss = boss;
            form = joint(root, kind, 0, 0, 0);
        }

        void block(PartDefinition p, Finish f, float x, float y, float z, int w, int h, int d) {
            tilt(p,f,x,y,z,w,h,d,0,0,0);
        }

        void tilt(PartDefinition p, Finish f, float x, float y, float z, int w, int h, int d, float rx, float ry, float rz) {
            atlas.detail(p, f.name(), x,y,z,w,h,d,rx,ry,rz);
        }

        void build() {
            boolean heavy = switch (kind) {
                case "brute", "huskbrute", "juggernaut", "colossus", "inferno", "apex" -> true;
                default -> false;
            };
            boolean swollen = kind.equals("bloater") || kind.equals("plaguebearer");
            boolean small = kind.equals("cinderling") || kind.equals("stalker");
            boolean slim = switch (kind) {
                case "runner", "ravenor", "stalker", "shadowmute", "specter", "stormherald" -> true;
                default -> false;
            };
            boolean robed = switch (kind) {
                case "wailer", "shadowmute", "necromancer", "specter", "voidweaver", "frostbite", "plaguebearer" -> true;
                default -> false;
            };
            if (kind.equals("gorehound") || kind.equals("swarmkeeper")) {
                beast(kind.equals("swarmkeeper"));
                return;
            }
            int legs = small ? 8 : swollen ? 7 : heavy ? 11 : slim ? 13 : 12;
            half = heavy ? (boss ? 8 : 6) : swollen ? 6 : slim ? 3 : boss ? 5 : 4;
            depth = heavy || swollen ? 4 : boss ? 3 : 2;
            height = small ? 7 : boss ? 13 : swollen ? 10 : heavy ? 12 : 10;
            skull = heavy && !boss || small || slim ? 3 : 4;
            int shoulder = 24 - legs - height;
            chest = joint(form,"chest",0,shoulder,0);
            head = joint(chest,"head",0,0,heavy || swollen || small ? -3 : -1);
            block(chest,swollen ? SKIN : COAT,0,height*.5f,0,half*2,height,depth*2);
            block(chest,HIDE,0,height-1,0,half*2+1,2,depth*2+1);
            block(chest,PLATE,-1,height-1,-depth-.75f,3,2,1);
            block(chest,WRAP,half-1,height-.3f,-depth-1,2,3,2);
            tilt(chest,HIDE,-.7f,height*.39f,-depth-.43f,2,height,1,0,0,-.56f);
            if (robed) {
                block(form,COAT,0,24-legs*.5f-1,0,half*2+1,legs-2,depth*2+1);
                for (int k = -2; k <= 2; k++) {
                    int length = legs - (k*k % 3) - 1;
                    tilt(form,k==1 ? HIDE : COAT,k*half*.43f,24-legs+length*.5f,-depth-1,
                            2,length,1,-.09f,0,-k*.04f);
                }
            }
            for (int s : SIDES) {
                String side = s == 1 ? "_l" : "_r";
                int width = heavy ? 5 : slim ? 2 : 3;
                var leg = joint(form,"leg"+side, s*(heavy ? 3.1f : slim ? 1.65f : 2),24-legs,0);
                block(leg,TROUSERS,0,(legs-2)*.5f,0,width,legs-2,width+1);
                block(leg,BOOT,0,legs-1.5f,-.5f,width+1,3,width+2);
                if (s < 0 || heavy) block(leg,heavy ? PLATE : WRAP,0,legs*.52f,-width*.5f-.7f,width,3,1);
                int armSize = heavy ? 5 : 3;
                int reach = small ? 11 : slim ? 13 : heavy ? 15 : 11;
                var arm = joint(chest,"arm"+side,s*(half+armSize*.5f),1,0);
                block(arm,COAT,0,2,0,armSize,6,armSize+1);
                block(arm,SKIN,0,4+(reach-4)*.5f,-.5f,armSize,reach-4,armSize);
                block(arm,heavy ? PLATE : HIDE,0,reach-3,-.5f,armSize+1,3,armSize+1);
                block(arm,heavy ? RUST : BOOT,0,reach-1,-1,armSize+1,3,armSize+1);
                if (s < 0 || heavy || boss) {
                    tilt(arm,heavy ? RUST : PLATE,s*.35f,-.3f,0,armSize+2,3,armSize+3,0,0,s*.14f);
                    block(arm,s < 0 ? HAZARD : PLATE,s*.5f,.7f,-armSize*.5f-1.5f,armSize+1,2,1);
                }
                if (slim || heavy) for (int n : SIDES)
                    tilt(arm,heavy ? RUST : BONE,n,reach+.7f,-2,1,4,1,-.3f,0,.12f*n);
                armament(arm,s);
            }
            face();
            signature();
        }

        void face() {
            int r = skull;
            block(head,SKIN,0,-r,0,2*r,2*r,2*r);
            block(head,TAR,0,-r,-r-.1f,2*r-1,2,1);
            boolean masked = switch (kind) {
                case "shambler", "juggernaut", "plaguebearer", "ravager", "colossus", "apex", "inferno" -> true;
                default -> false;
            };
            for (int s : SIDES) {
                tilt(head,LENS,s*(r-1.8f),-r,-r-.67f,s<0 && !boss ? 1 : 2,1,1,0,0,-s*.18f);
                tilt(head,masked ? PLATE : HIDE,s*r*.5f,-r-1.3f,-r-.45f,r,1,1,0,0,-s*.23f);
            }
            if (masked) {
                block(head,PLATE,0,-2*r+.25f,0,2*r+1,2,2*r+1);
                block(head,RUST,0,-2*r+1,-r-1,2*r+2,1,2);
                block(head,BOOT,0,-1,-r-.9f,4,3,2);
                block(head,FILTER,0,-1,-r-2,3,2,1);
                for (int s : SIDES) tilt(head,s>0 ? HAZARD : PLATE,s*2.3f,-1,-r-1.3f,2,2,3,0,-s*.45f,0);
            } else {
                var jaw = joint(head,"jaw",0,-1,-r);
                block(jaw,TAR,0,0,-.3f,2*r-2,2,1);
                block(jaw,HIDE,0,1,-.5f,2*r-1,1,2);
                for (int s : SIDES) block(jaw,BONE,s*(r-2),.4f,-1,1,2,1);
            }
        }

        void armament(PartDefinition arm,int s) {
            switch (kind) {
                case "colossus", "juggernaut" -> {
                    if (s < 0) {
                        block(arm,PLATE,-1,8,-5,8,15,2);
                        block(arm,HAZARD,-1,13,-6,8,3,1);
                        block(arm,FILTER,-1,4,-6,6,3,1);
                    } else block(arm,RUST,1,12,-2,8,7,8);
                }
                case "ravager", "apex", "necromancer", "frostbite" -> {
                    if (s > 0) return;
                    block(arm,HIDE,0,5,-3.3f,1,21,1);
                    if (kind.equals("necromancer") || kind.equals("frostbite")) {
                        block(arm,BONE,0,-5,-4,5,5,4);
                        block(arm,LENS,0,-5,-6,3,1,1);
                        for (int n : SIDES) tilt(arm,BONE,n*2,-8,-4,1,5,1,0,0,n*.34f);
                    } else {
                        block(arm,RUST,0,-4,-5,3,5,6);
                        block(arm,HAZARD,0,-4,-9,2,7,2);
                        block(arm,PLATE,0,-4,-10,1,8,1);
                    }
                }
                case "inferno", "cinderling" -> {
                    block(arm,GROWTH,0,8,-1,5,4,5);
                    tilt(arm,RUST,s*2,6,0,2,7,4,-.25f,0,s*.25f);
                }
                case "specter", "stalker", "shadowmute" -> tilt(arm,GLASS,s*1.8f,10.5f,-5,1,3,11,.32f,0,0);
                default -> { }
            }
        }
        void signature() {
            switch (kind) {
                case "shambler" -> {
                    block(chest,HAZARD,0,6,-2.8f,8,2,1);
                    block(chest,WRAP,-2,3,-2.7f,3,3,1);
                    tilt(chest,COAT,2,11,2,4,6,1,.2f,0,.18f);
                }
                case "runner" -> {
                    block(head,WRAP,0,-5,0,7,2,7);
                    block(chest,HAZARD,0,.3f,0,8,2,6);
                    for (int n : SIDES) tilt(chest,WRAP,n,1,5,2,1,8,-n*.24f,n*.22f,0);
                }
                case "brute", "huskbrute", "ravager" -> {
                    block(chest,RUST,0,4,-depth-.6f,half*2-1,7,2);
                    block(chest,HAZARD,-1,6,-depth-1.8f,half*2-3,2,1);
                    block(chest,FILTER,1,3,-depth-1.8f,4,3,1);
                    if (kind.equals("huskbrute")) for (int k=-2;k<=2;k++)
                        tilt(chest,BONE,k*2,-1,4,2,7-k,2,-.45f,0,.22f*k);
                    else tilt(chest,RUST,-half,0,depth,2,kind.equals("brute") ? 9 : 14,2,-.23f,0,-.32f);
                }
                case "spitter", "bloater", "plaguebearer", "burster" -> {
                    boolean gas = kind.equals("plaguebearer");
                    boolean burst = kind.equals("burster");
                    var lung = joint(chest,"lung",0,4,0);
                    if (kind.equals("bloater")) block(lung,SKIN,0,2,-depth,10,7,5);
                    for (int s : SIDES) {
                        block(chest,gas ? HAZARD : HIDE,s*2,3,depth+2,4,9,4);
                        block(chest,PLATE,s*2,-2,depth+2,3,2,3);
                        tilt(lung,GROWTH,s*half,-1,depth,4,5+s,4,-.4f,0,s*.4f);
                        if (gas) tilt(head,FILTER,s*2,0,1,2,2,7,.3f,s*.2f,0);
                    }
                    if (kind.equals("spitter")) {
                        tilt(head,GROWTH,0,-1,-5,4,3,5,.2f,0,0);
                        block(head,TAR,0,-1,-8,3,2,1);
                    } else for (int k = -1;k<=1;k++)
                        block(lung,burst && k==0 ? HAZARD : GROWTH,k*3,k*k,-depth-(half==6 && !gas ? 3 : 1),3,burst ? 7 : 3,3);
                }
                case "howler", "wailer" -> {
                    int radius = kind.equals("howler") ? 4 : 3;
                    block(head,RUST,0,-.3f,-5,radius+1,4,3);
                    block(head,FILTER,0,0,-7,radius+2,5,2);
                    block(head,TAR,0,0,-8,radius,3,1);
                    for (int s : SIDES) {
                        tilt(head,PLATE,s*4,-4,0,2,4,4,0,0,.12f*s);
                        tilt(chest,kind.equals("wailer") ? WRAP : RUST,s*4,-1,3,1,10+s,1,-.1f,0,.24f*s);
                    }
                }
                case "juggernaut", "colossus", "inferno", "apex" -> {
                    block(chest,PLATE,0,4,-depth,half*2,9,3);
                    for (int n=0;n<3;n++) block(chest,n==2 ? HAZARD : RUST,0,2+n*3,-depth-1.6f,half*2-n,2,1);
                    var reactor = joint(chest,"lung",0,4,-depth-2);
                    block(reactor,BOOT,0,0,0,6,6,2);
                    block(reactor,GROWTH,0,0,-1,4,4,1);
                    for (int s : SIDES) {
                        tilt(chest,RUST,s*(half-1),-2,depth,3,12+s*2,3,-.22f,0,s*.15f);
                        block(chest,HAZARD,s*(half-1),-5,depth+1,4,2,4);
                    }
                    if (kind.equals("apex") || kind.equals("inferno")) crown();
                }
                case "cinderling", "frostling", "frostbite", "spinewalker", "bonelord" -> {
                    boolean bone = kind.equals("bonelord") || kind.equals("spinewalker");
                    for (int k=-2;k<=2;k++) tilt(chest,bone ? BONE : GLASS,k*1.7f,0,depth+1,2,
                            (boss ? 13 : 8)-Math.abs(k),2,-.56f,0,k*.29f);
                    for (int s : SIDES) for (int k=0;k<3;k++)
                        tilt(chest,bone ? RIB : GROWTH,s*(half*.5f),2+k*2,-depth-.7f,half,1,1,0,0,-s*.22f);
                    if (boss || kind.equals("bonelord")) crown();
                }
                case "ravenor", "stormherald" -> {
                    for (int s : SIDES) {
                        var wing = joint(chest,"wing"+(s>0 ? "_l" : "_r"),s*half,1,depth);
                        tilt(wing,RUST,s*5,-2,1,12,2,2,0,0,-.44f*s);
                        for (int k=0;k<5;k++) tilt(wing,boss ? (k%2==0 ? GLASS : PLATE) : COAT,
                                s*(k*2+2),4-k*2,3,2,12-k,1,.27f,0,-.35f*s);
                    }
                    if (!boss) tilt(head,BONE,0,-1,-4,3,2,4,.35f,0,0);
                    else crown();
                }
                case "stalker", "shadowmute", "specter", "necromancer", "voidweaver" -> {
                    block(head,COAT,0,-2*skull,0,2*skull+2,2,2*skull+3);
                    for (int s : SIDES) {
                        block(head,COAT,s*(skull+.4f),-skull,0,1,2*skull,2*skull+1);
                        tilt(chest,COAT,s*half,4,depth,3,14+s,2,.32f,0,s*.15f);
                        if (kind.equals("voidweaver")) {
                            var cable = joint(chest,s>0 ? "wing_l" : "wing_r",s*half,3,depth);
                            for (int k=0;k<4;k++) tilt(cable,k==3 ? LENS : GLASS,s*(k+1)*1.6f,k*3,1,2,5,2,0,0,-s*.5f);
                        }
                    }
                    if (kind.equals("shadowmute")) block(head,WRAP,0,-1,-skull-.6f,7,3,2);
                    if (boss) block(chest,GLASS,0,3,-depth-1,3,4,2);
                    if (kind.equals("necromancer")) crown();
                }
            }
        }

        void crown() {
            for (int k=-2; k<=2; k++) tilt(head,k%2==0 ? GLASS : BONE,k*2,-skull*2-1,-1,1,
                    6-Math.abs(k),2,-.24f,0,k*.23f);
        }

        void beast(boolean hive) {
            chest = joint(form,"chest",0,13,0);
            block(chest,SKIN,0,0,0,hive ? 10 : 7,7,13);
            block(chest,PLATE,0,-2,-3,9,6,7);
            block(chest,HAZARD,0,-2,-6,10,5,2);
            head = joint(chest,"head",0,2,-8);
            skull = 3;
            face();
            if (!hive) block(head,BOOT,0,-1,-4,4,3,4);
            var tail = joint(chest,"tail",0,-1,6);
            if (hive) {
                block(tail,GROWTH,0,-1,5,11,10,11);
                for (int i=0;i<3;i++) block(tail,PLATE,0,-1,1+i*4,12,11,2);
                tilt(tail,BONE,0,-4,12,2,2,7,.6f,0,0);
            } else tilt(tail,HIDE,0,-2,4,2,2,10,.42f,0,0);
            for (int s : SIDES) {
                tilt(head,hive ? LENS : HIDE,s*2,-7,1,2,4,2,-.45f,0,s*.24f);
                for (int n=0;n<3;n++) tilt(chest,BONE,s*3,-4,n*3-3,1,5-n,1,-.44f,0,s*.3f);
                if (hive) {
                    var claw = joint(chest,s>0 ? "arm_l" : "arm_r",s*4,1,-4);
                    tilt(claw,PLATE,s*3,0,-4,3,3,11,0,-s*.6f,0);
                    tilt(claw,BONE,s*5,0,-11,2,3,7,0,s*.3f,0);
                }
            }
            for (int i=0;i<(hive ? 6 : 4);i++) {
                int s = i%2==0 ? 1 : -1;
                var leg = joint(form,LEGS[i],s*(hive ? 4 : 3),14,i<2 ? -4 : i<4 ? 4 : 0);
                if (hive) tilt(leg,PLATE,s*3,1,0,8,2,2,0,0,-s*.18f);
                int x = hive ? s*6 : 0;
                tilt(leg,HIDE,x,3,0,3,6,3,-.3f,0,0);
                tilt(leg,BONE,x,7,0,2,5,2,.25f,0,0);
                block(leg,BOOT,x,9,-1,3,2,4);
            }
        }
    }

    static LayerDefinition layer(boolean boss) {
        var mesh = new MeshDefinition();
        for (String kind : names(boss)) new Sculpt(mesh.getRoot(),kind,boss).build();
        return CreatureAtlas.layer(mesh);
    }

    void pose(int index, float stride, float amount, float age, float yaw, float pitch, boolean hover) {
        active = forms[index];
        float walk = Mth.clamp(amount,0,1), beat = age*.13f + index, step = stride*.6662f;
        float strike = Mth.sin(Mth.sqrt(attackTime) * Mth.PI);
        active.y = hover ? -1.25f + Mth.sin(beat)*.85f : 0;
        var chest = active.getChild("chest");
        chest.xRot = -.04f + .022f*Mth.sin(beat) - .16f*strike;
        chest.yRot = .09f*walk*Mth.cos(step) + .27f*strike;
        var head = chest.getChild("head");
        head.yRot = yaw*Mth.DEG_TO_RAD*.78f;
        head.xRot = pitch*Mth.DEG_TO_RAD*.7f - chest.xRot + .12f*strike;
        if (head.hasChild("jaw")) head.getChild("jaw").xRot = .08f + .09f*Mth.sin(beat) + strike*.55f;
        if (chest.hasChild("lung")) {
            var lung = chest.getChild("lung");
            lung.xScale = lung.zScale = 1 + .045f*Mth.sin(beat*1.7f);
        }
        if (chest.hasChild("tail")) chest.getChild("tail").yRot = .24f*Mth.sin(beat*2 + stride*.4f);
        for (int i=0;i<LEGS.length && active.hasChild(LEGS[i]);i++) {
            float phase = (i==0 || i==3 || i==4) ? 1 : -1;
            active.getChild(LEGS[i]).xRot = phase*Mth.cos(step)*walk*.76f;
        }
        for (int s : SIDES) {
            String arm = s>0 ? "arm_l" : "arm_r";
            if (chest.hasChild(arm)) {
                var a = chest.getChild(arm);
                a.xRot = -.13f - s*Mth.cos(step)*walk*.45f - strike*(s<0 ? 1.65f : .84f);
                a.zRot = -s*(.09f + .04f*Mth.cos(beat) + .21f*strike);
            }
            String wing = s>0 ? "wing_l" : "wing_r";
            if (chest.hasChild(wing)) chest.getChild(wing).zRot = s*Mth.sin(age*.32f)*(.21f+.2f*walk);
        }
    }

    public void applyCombatPose(net.exmo.sixty_seconds.entity.BossMove.Kind kind, boolean windingUp, float progress) {
        float tension = BossPoses.tension(windingUp, progress);
        var chest = active.getChild("chest");
        chest.xRot += tension * (kind == net.exmo.sixty_seconds.entity.BossMove.Kind.CHARGE ? .22F : -.18F);
        for (int side : SIDES) {
            String arm = side > 0 ? "arm_l" : "arm_r";
            if (chest.hasChild(arm)) chest.getChild(arm).xRot -= tension * .9F;
        }
        var head = chest.getChild("head");
        if (head.hasChild("jaw")) head.getChild("jaw").xRot += Math.abs(tension) * .18F;
    }

    @Override public void renderToBuffer(PoseStack pose, VertexConsumer buffer, int light, int overlay, int color) {
        active.render(pose, buffer, light, overlay, color);
    }
}
