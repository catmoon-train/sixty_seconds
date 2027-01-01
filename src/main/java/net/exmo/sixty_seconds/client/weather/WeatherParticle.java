package net.exmo.sixty_seconds.client.weather;

import net.exmo.sixty_seconds.registry.ModParticles;
import net.exmo.sixty_seconds.weather.ClientWeatherState;
import net.exmo.sixty_seconds.weather.WeatherVisualConfig;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.Mth;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.NotNull;

/**
 * 通用天气粒子：渲染为受光照/透明度的广告牌贴图，颜色/大小/速度由当前激活天气主题决定。
 * 由 spawner 根据主题选择 {@code weather_streak}(竖直条) 或 {@code weather_dust}(柔团) 两种类型。
 * 贴图由引擎从对应 particles.json 构建的 SpriteSet 提供（图集就绪后传入），避免手动查图集导致的 NPE。
 */
public class WeatherParticle extends TextureSheetParticle {
    private final float baseAlpha;
    private final SpriteSet frames;
    private final OceanWeatherVisuals.Profile localProfile;
    private final net.exmo.sixty_seconds.network.OceanWeatherS2CPacket source;
    private final double windX,windZ;
    private final float phase;

    protected WeatherParticle(ClientLevel level, double x, double y, double z,
                              double vx, double vy, double vz, SpriteSet sprites) {
        super(level, x, y, z);
        this.frames=sprites;
        this.localProfile=OceanWeatherVisuals.current();
        this.source=ClientWeatherState.usingLocal()?net.exmo.sixty_seconds.weather.OceanWeatherClient.current():null;
        this.windX=vx;this.windZ=vz;this.phase=level.random.nextFloat()*(float)(Math.PI*2);
        this.setSprite(sprites.get(level.random));

        WeatherTheme theme = WeatherThemes.current();
        if (theme == null) {
            theme = WeatherThemes.FALLBACK;
        }

        this.lifetime = Math.min(96,theme.lifeMin + level.random.nextInt(theme.lifeMax - theme.lifeMin + 1));
        this.gravity = theme.gravity;
        this.hasPhysics = false;

        float size = theme.size * (float) WeatherVisualConfig.SIZE_MULTIPLIER.get().doubleValue();
        this.quadSize = size;
        this.setSize(size, size);

        this.xd = vx;
        this.yd = vy;
        this.zd = vz;

        this.rCol = theme.r;
        this.gCol = theme.g;
        this.bCol = theme.b;
        this.baseAlpha = theme.alpha;
        this.alpha = 0.0F; // 淡入
        if(localProfile!=null && switch(localProfile.motion()) {case VAPOR,STEAM,DARK,FOAM,METAL,RIME->true;default->false;}) this.roll=phase;
    }

    @Override
    public void tick() {
        super.tick();
        if(source!=null) {
            var current=net.exmo.sixty_seconds.weather.OceanWeatherClient.current();
            if(!ClientWeatherState.usingLocal() || current==null || !source.profile().equals(current.profile())
                    || source.x()!=current.x() || source.z()!=current.z()
                    || net.exmo.sixty_seconds.weather.OceanWeatherProfiles.strength(x,y,z,source.x(),source.y(),source.z(),source.radius())<=0) {remove();return;}
        }
        if(localProfile!=null) {
            setSpriteFromAge(frames);oRoll=roll;
            float drift=(float)Math.sin(phase+age*.12F);
            switch(localProfile.motion()) {
                case METAL -> {roll+=.13F;xd=windX+drift*.05;zd=windZ+Math.cos(phase+age*.12F)*.05;}
                case RIME -> {roll+=.018F;xd=windX+drift*.025;}
                case FOAM -> {roll+=.008F;xd=windX+drift*.02;}
                case GLOW -> {xd=windX+drift*.008;zd=windZ+Math.cos(phase+age*.07F)*.008;}
                case VAPOR,STEAM,DARK -> {roll+=.003F;xd=windX+drift*.009;}
                default -> {}
            }
        }
        BlockPos particlePos = BlockPos.containing(this.x, this.y, this.z);
        if (this.level.getFluidState(particlePos).is(net.minecraft.tags.FluidTags.WATER) || !this.level.getBlockState(particlePos)
                .getCollisionShape(this.level, particlePos).isEmpty()
                || (this.age & 3) == 0 && !this.level.canSeeSky(particlePos)) {
            this.remove();
            return;
        }
        if (this.age < 6) {
            this.alpha = this.baseAlpha * (this.age / 6.0F);
        } else if (this.age > this.lifetime - 8) {
            this.alpha = this.baseAlpha * Mth.clamp((this.lifetime - this.age) / 8.0F, 0.0F, 1.0F);
        } else {
            this.alpha = this.baseAlpha;
        }
        if(localProfile!=null) {
            alpha*=Math.min(1,net.exmo.sixty_seconds.weather.OceanWeatherClient.strength()*2);
            if(localProfile.motion()==OceanWeatherVisuals.Motion.GLOW || localProfile.motion()==OceanWeatherVisuals.Motion.STATIC)
                alpha*=.82F+.18F*(float)Math.sin(phase+age*.12F);
        }
    }

    @NotNull
    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    @Override
    public int getLightColor(float partialTick) {
        return localProfile==null || localProfile.emissive() ? (15 << 20) | 15:super.getLightColor(partialTick);
    }

    public static class Provider implements ParticleProvider<SimpleParticleType> {
        private final SpriteSet spriteSet;

        public Provider(SpriteSet spriteSet) {
            this.spriteSet = spriteSet;
        }

        @Override
        public Particle createParticle(@NotNull SimpleParticleType type, @NotNull ClientLevel level,
                                       double x, double y, double z, double xs, double ys, double zs) {
            return new WeatherParticle(level, x, y, z, xs, ys, zs, spriteSet);
        }
    }
}
