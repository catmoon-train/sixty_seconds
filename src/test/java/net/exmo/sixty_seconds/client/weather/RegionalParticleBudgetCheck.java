package net.exmo.sixty_seconds.client.weather;

import net.exmo.sixty_seconds.weather.RegionalWeatherType;
import java.util.ArrayDeque;

/** Sustained weather, fading density, user settings and live saturation without a game window. */
public final class RegionalParticleBudgetCheck {
    private static int checks;
    public static void main(String[] args) {
        for(var type:RegionalWeatherType.values()) {
            for(boolean decreased:new boolean[]{false,true}) {
                int normal=simulate(type,1,1,24,decreased);
                require(normal>0,"weather disappeared "+type);
                require(simulate(type,1,.1,24,decreased)<normal,"density control ignored "+type);
                require(simulate(type,.1F,1,24,decreased)<normal,"fade control ignored "+type);
                require(simulate(type,0,1,24,decreased)==0,"zero strength emitted "+type);
                require(simulate(type,1,0,24,decreased)==0,"zero density emitted "+type);
                require(simulate(type,1,4,0,decreased)==0,"disabled budget emitted "+type);
                require(simulate(type,1,4,24,decreased)<=600*RegionalParticleBudget.maxPerTick(type),"high density bypassed cap");
                simulate(type,1,4,1,decreased);
            }
            var budget=new RegionalParticleBudget();
            int full=RegionalParticleBudget.maxAlive(type);
            for(int i=0;i<120;i++) require(budget.count(type,24,1,4,24,full,false)==0,"full budget emitted");
            require(budget.count(type,24,1,4,24,0,false)<=RegionalParticleBudget.maxPerTick(type),"saturation stored burst");
            budget.reset();
            require(budget.count(type,24,1,4,24,full+1,false)==0,"negative remaining budget");
            require(RegionalParticleBudget.lifetime(type)<=64,"unbounded lifetime");
        }
        for(var type:new RegionalWeatherType[]{RegionalWeatherType.SEA_FOG,RegionalWeatherType.GEOTHERMAL_STEAM,RegionalWeatherType.REEF_BREAKERS}) {
            int total=simulate(type,1,1,24,false);
            int expected=switch(type) {case SEA_FOG->150;case GEOTHERMAL_STEAM->200;default->600;};
            require(total==expected,"fractional emission drift "+type+" "+total);
            require(simulate(type,1,1,24,true)==total/2,"decreased setting rounded up "+type);
            var theme=RegionalWeatherVisuals.get(type).theme();
            for(int age=0;age<128;age++) require(theme.size*RegionalParticleBudget.growth(type,age)<=1.5F,"oversized translucent quad");
        }
        require(RegionalParticleBudget.nearby(16,12,16),"local sample culled");
        require(!RegionalParticleBudget.nearby(33,0,0),"remote particle retained");
        require(!RegionalParticleBudget.nearby(0,33,0),"distant sea spray retained above sea");
        require(!RegionalParticleBudget.nearby(10000,0,10000),"teleport retained old particles");
        System.out.println("RegionalParticleBudgetCheck passed: "+checks+" checks; reef/steam/fog = 20/6.67/5 particles per second");
    }

    private static int simulate(RegionalWeatherType type,float strength,double density,int configured,boolean decreased) {
        var budget=new RegionalParticleBudget();var expiry=new ArrayDeque<Integer>();int total=0;
        int baseDensity=RegionalWeatherVisuals.get(type).theme().density;
        for(int tick=0;tick<600;tick++) {
            while(!expiry.isEmpty() && expiry.peekFirst()<=tick) expiry.removeFirst();
            int count=budget.count(type,baseDensity,strength,density,configured,expiry.size(),decreased);
            require(count>=0 && count<=Math.min(configured,RegionalParticleBudget.maxPerTick(type)),"per tick budget exceeded "+type);
            for(int n=0;n<count;n++) expiry.addLast(tick+RegionalParticleBudget.lifetime(type));
            require(expiry.size()<=RegionalParticleBudget.liveLimit(type,decreased),"live budget exceeded "+type);
            total+=count;
        }
        return total;
    }
    private static void require(boolean value,String message) {checks++;if(!value) throw new AssertionError(message);}
}
