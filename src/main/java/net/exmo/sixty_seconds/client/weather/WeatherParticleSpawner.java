package net.exmo.sixty_seconds.client.weather;

import net.exmo.sixty_seconds.logic.SixtySecondsEventSystem;
import net.exmo.sixty_seconds.weather.ClientWeatherState;
import net.exmo.sixty_seconds.weather.WeatherVisualConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.world.phys.Vec3;

/**
 * 每客户端 tick 调用一次：当存在激活的主题化天气时，在玩家周围环形分布生成对应粒子。
 * 密度来自主题配置并受全局倍率与单 tick 上限约束（性能优先）。
 */
public final class WeatherParticleSpawner {
    private static final double RANGE = 16.0;
    private static final long EXPOSURE_CACHE_TICKS = 10L;
    private static net.minecraft.client.multiplayer.ClientLevel exposureLevel;
    private static BlockPos exposureColumn;
    private static long exposureCheckedAt = Long.MIN_VALUE;
    private static boolean playerExposed;
    private static final java.util.ArrayDeque<net.minecraft.client.particle.Particle> LIVE=new java.util.ArrayDeque<>();
    private static WeatherTheme previousTheme;
    private static boolean previousShelter;
    private static int previousRegionalId=-1;
    private static final RegionalParticleBudget REGIONAL_BUDGET=new RegionalParticleBudget();
    private static final BlockPos.MutableBlockPos SPAWN_POS=new BlockPos.MutableBlockPos();
    private static void clearParticles() {for(var particle:LIVE) particle.remove();LIVE.clear();REGIONAL_BUDGET.reset();}

    private WeatherParticleSpawner() {
    }

    public static void tick(Minecraft client) {
        if (client.level == null || client.player == null || client.isPaused()) {
            if(client.level==null) {clearParticles();exposureLevel=null;previousTheme=null;}
            return;
        }
        Vec3 camera=client.gameRenderer.getMainCamera().getPosition();
        net.exmo.sixty_seconds.weather.OceanWeatherClient.tick(camera.x,camera.y,camera.z,client.level.dimension().location().toString());
        net.exmo.sixty_seconds.weather.RegionalWeatherClient.tick(camera.x,camera.y,camera.z,client.level.dimension().location().toString());
        RegionalWeatherAmbience.update(client);
        if(client.level!=exposureLevel) {clearParticles();exposureLevel=client.level;exposureColumn=null;previousRegionalId=-1;}
        LIVE.removeIf(particle->!particle.isAlive());
        if (!WeatherVisualConfig.ENABLED.get()) {
            clearParticles();
            return;
        }
        WeatherTheme theme = WeatherThemes.current();
        if(theme!=previousTheme) {clearParticles();previousTheme=theme;}
        if (theme == null) {
            return;
        }
        if(ClientWeatherState.usingRegional()) {tickRegional(client);return;}
        if(previousRegionalId!=-1) {clearParticles();previousRegionalId=-1;}
        var local=net.exmo.sixty_seconds.weather.OceanWeatherClient.current();
        boolean regional=ClientWeatherState.usingLocal();
        boolean shelter=regional && local.sheltered();
        if(shelter!=previousShelter) {clearParticles();previousShelter=shelter;}
        if(shelter) return;
        var profile=OceanWeatherVisuals.current();
        if(profile!=null && profile.key().equals("echo_rain") && !WeatherVisualConfig.ECHO_MOTION.get()) {clearParticles();return;}

        Vec3 cam = client.player.position();
        BlockPos playerColumn = BlockPos.containing(cam.x, cam.y + 1.0, cam.z);
        long gameTime = client.level.getGameTime();
        if (client.level != exposureLevel
                || exposureColumn == null
                || !exposureColumn.equals(playerColumn)
                || gameTime - exposureCheckedAt >= EXPOSURE_CACHE_TICKS) {
            exposureLevel = client.level;
            exposureColumn = playerColumn;
            exposureCheckedAt = gameTime;
            // One cached sky check per 10 ticks prevents weather spawning
            // while the camera is under a solid roof, without ray-tracing
            // every particle or every frame.
            playerExposed = client.level.canSeeSky(playerColumn);
        }
        if (!playerExposed) {
            return;
        }

        int count = Math.round(theme.density * (float) WeatherVisualConfig.DENSITY_MULTIPLIER.get().doubleValue());
        if(regional) count=Math.round(count*net.exmo.sixty_seconds.weather.OceanWeatherClient.strength());
        count = Math.max(0,Math.min(384-LIVE.size(),Math.min(count,Math.min(24,WeatherVisualConfig.MAX_PER_TICK.get()))));
        if(client.options.particles().get()==net.minecraft.client.ParticleStatus.MINIMAL) {clearParticles();return;}
        if(client.options.particles().get()==net.minecraft.client.ParticleStatus.DECREASED) count=(count+1)/2;

        for (int i = 0; i < count; i++) {
            double x = cam.x + (client.level.random.nextDouble() - 0.5) * RANGE * 2.0;
            double z = cam.z + (client.level.random.nextDouble() - 0.5) * RANGE * 2.0;
            double y = cam.y + client.level.random.nextDouble() * 12.0 + 2.0;
            if(profile!=null) y=local.y()+profile.minY()+client.level.random.nextDouble()*profile.height();
            if(regional && net.exmo.sixty_seconds.weather.OceanWeatherClient.regionStrength(x,y,z)<=0) continue;

            // Do not create a particle below a roof or inside a building.
            // This is one bounded sky-visibility lookup per attempted spawn;
            // the player exposure result above avoids all of them indoors.
            if (!client.level.canSeeSky(BlockPos.containing(x, y, z))) {
                continue;
            }

            double vx = theme.vx + (client.level.random.nextDouble() - 0.5) * theme.jitter;
            double vy = theme.vy + (client.level.random.nextDouble() - 0.5) * theme.jitter * 0.5;
            double vz = theme.vz + (client.level.random.nextDouble() - 0.5) * theme.jitter;

            SimpleParticleType pt = (SimpleParticleType) theme.particle;
            var particle=client.particleEngine.createParticle(pt,x,y,z,vx,vy,vz);
            if(particle!=null) LIVE.add(particle);
        }
    }

    private static void tickRegional(Minecraft client) {
        var r=net.exmo.sixty_seconds.weather.RegionalWeatherClient.current();
        if(r==null || !WeatherVisualConfig.REGIONAL_ENABLED.get() || r.sheltered() || client.options.particles().get()==net.minecraft.client.ParticleStatus.MINIMAL) {clearParticles();return;}
        if(previousRegionalId!=r.id()) {clearParticles();previousRegionalId=r.id();}
        if(net.exmo.sixty_seconds.weather.RegionalWeatherClient.animationPartial(1)==0) return;
        var pos=client.player.blockPosition().above();long now=client.level.getGameTime();
        if(client.level!=exposureLevel || exposureColumn==null || !exposureColumn.equals(pos) || now-exposureCheckedAt>=10) {
            exposureLevel=client.level;exposureColumn=pos;exposureCheckedAt=now;playerExposed=client.level.canSeeSky(pos);
        }
        if(!playerExposed) {clearParticles();return;}
        var cam=client.gameRenderer.getMainCamera().getPosition();var random=client.level.random;
        // Remove abandoned particles before allocating new ones, including after a teleport.
        LIVE.removeIf(particle->{
            var box=particle.getBoundingBox();
            if(RegionalParticleBudget.nearby((box.minX+box.maxX)*.5-cam.x,box.minY-cam.y,(box.minZ+box.maxZ)*.5-cam.z)) return false;
            particle.remove();return true;
        });
        boolean decreased=client.options.particles().get()==net.minecraft.client.ParticleStatus.DECREASED;
        while(LIVE.size()>RegionalParticleBudget.liveLimit(r.type(),decreased)) LIVE.removeFirst().remove();
        int count=REGIONAL_BUDGET.count(r.type(),RegionalWeatherVisuals.get(r.type()).theme().density,
                net.exmo.sixty_seconds.weather.RegionalWeatherClient.strength(),WeatherVisualConfig.DENSITY_MULTIPLIER.get(),
                Math.min(WeatherVisualConfig.MAX_PER_TICK.get(),WeatherVisualConfig.REGIONAL_PARTICLES.get()),LIVE.size(),decreased);
        if(count==0) return;
        var wind=r.windAt(cam.x,cam.z);
        int spawned=0;
        for(int n=0;n<count*2 && spawned<count;n++) {
            boolean spray=switch(r.type()) {case RAINSTORM,GALE,SQUALL_LINE,WATERSPOUT,REEF_BREAKERS,WHIRLPOOL,CYCLONE->random.nextInt(3)==0;default->false;};
            var sample=RegionalWeatherSpawnSampler.sample(r,cam,random,spray,wind);
            double x=sample.x(),y=sample.y(),z=sample.z();
            if(!RegionalParticleBudget.nearby(x-cam.x,y-cam.y,z-cam.z) || r.visualAt(x,y,z)<=0) continue;
            SPAWN_POS.set(x,y,z);
            if(!client.level.hasChunkAt(SPAWN_POS) || !client.level.canSeeSky(SPAWN_POS)) continue;
            var particle=client.particleEngine.createParticle(spray?net.exmo.sixty_seconds.registry.ModParticles.REGIONAL_SPRAY:
                    net.exmo.sixty_seconds.registry.ModParticles.REGIONAL_WEATHER.get(r.type().key),x,y,z,sample.vx(),sample.vy(),sample.vz());
            if(particle!=null) {LIVE.add(particle);spawned++;}
        }
    }
}
