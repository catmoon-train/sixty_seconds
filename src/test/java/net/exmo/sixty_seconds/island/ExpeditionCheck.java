package net.exmo.sixty_seconds.island;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;

/** Current complexes and satellites on land and underwater in every rotation. */
public final class ExpeditionCheck {
    public static void main(String[] args) {
        SharedConstants.tryDetectVersion();Bootstrap.bootStrap();int checked=0;
        for(var theme:ExpeditionTheme.values()) for(boolean wet:new boolean[]{false,true}) for(var rotation:Rotation.values()) {
            var layout=ExpeditionLayout.build(theme,wet,73,false);
            var key=new RuinPlan.SiteKey(wet,-1,0,73,theme.land);
            var plan=layout.fit(key,wet?theme.sea:theme.land,73,rotation,-4096,16,(x,z)->wet?21:86,80);
            require(plan!=null,"complex cannot fit "+theme+" / "+wet+" / "+rotation);
            OceanRuinCheck.check(plan,wet);
            require(plan.boxes().size()>=12,"empty complex "+theme);
            require(plan.boxes().values().stream().anyMatch(RuinPlan.Supply::locked),"missing secured store "+theme);
            require(plan.blocks().values().stream().anyMatch(s->s.getBlock() instanceof net.minecraft.world.level.block.StandingSignBlock),"missing navigation chart "+theme);
            if(wet) require(plan.blocks().values().stream().noneMatch(BlockState::isAir),"underwater air pocket");
            var small=ExpeditionLayout.remnant(theme,73,wet).fit(key,140,73,rotation,-4096,16,(x,z)->wet?21:86,80);
            require(small!=null && small.boxes().size()>=2,"missing satellite "+theme);OceanRuinCheck.check(small,wet);
            checked+=2;
        }
        System.out.println("ExpeditionCheck passed: "+checked+" rotated land/underwater complexes and satellites");
    }
    private static void require(boolean value,String message) {if(!value) throw new AssertionError(message);}
}
