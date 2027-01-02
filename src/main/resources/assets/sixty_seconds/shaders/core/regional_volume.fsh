#version 150
// Original local storm density field. Coordinates are relative to the moving region.
uniform sampler2D SceneDepth;
uniform sampler2D NoiseAtlas;
uniform mat4 InverseProjection;
uniform mat4 InverseView;
uniform vec3 CameraLocal;
uniform vec3 Bounds;
uniform vec3 Tint;
uniform float Radius;
uniform float Time;
uniform float Seed;
uniform float Rotation;
uniform float Opacity;
uniform float RainStrength;
uniform float Daylight;
uniform int Shape;
uniform int Steps;
uniform int RainEnabled;
uniform int CloudsEnabled;
uniform int SurfaceEnabled;
in vec2 uv;
out vec4 fragColor;
const float TAU = 6.28318530718;

float noise3(vec3 p) {
    vec3 cell = floor(p), f = fract(p);
    f = f*f*(3.0-2.0*f);
    vec2 xy = mod(cell.xy,32.0)+f.xy;
    float z0 = mod(cell.z,32.0), z1 = mod(z0+1.0,32.0);
    vec2 tile0 = vec2(mod(z0,8.0),floor(z0/8.0));
    vec2 tile1 = vec2(mod(z1,8.0),floor(z1/8.0));
    vec2 size = vec2(272.0,136.0);
    float a = texture(NoiseAtlas,(tile0*34.0+xy+1.5)/size).r;
    float b = texture(NoiseAtlas,(tile1*34.0+xy+1.5)/size).r;
    return mix(a,b,f.z);
}
vec2 turn(vec2 p,float a) {float c=cos(a),s=sin(a);return vec2(c*p.x+s*p.y,-s*p.x+c*p.y);}
float envelope(float y,float bottom,float top,float feather) {
    return smoothstep(bottom,bottom+feather,y)*(1.0-smoothstep(top-feather,top,y));
}
float random2(vec2 p) {return fract(sin(dot(p,vec2(127.1,311.7))+Seed)*43758.5453);}
float reefMask(vec2 q) {
    float d=length(q);
    // Match the authoritative 24 block shore ring and .36 radian navigation gap.
    return smoothstep(Radius-24.0,Radius-20.0,d)*(1.0-smoothstep(Radius-4.0,Radius,d))
        *smoothstep(.36,.44,abs(atan(q.y,q.x)));
}
float shoreMask(float distance) {
    return smoothstep(Radius-24.0,Radius-21.0,distance)*(1.0-smoothstep(Radius-3.0,Radius,distance));
}
float breakingCrest(vec2 q) {
    float a=atan(q.y,q.x);
    float phase=length(q)*.72+Time*1.4+sin(a*9.0+Seed)*.8+sin(a*17.0-Time*.18)*.38;
    return pow(.5+.5*cos(phase),8.0);
}
float cloudFlash() {
    // Occasional diffuse sheet lightning. Physical strikes still come only from the server.
    float clock=Time+Seed*.73,cycle=floor(clock/11.0),phase=mod(clock,11.0);
    float enabled=step(.36,random2(vec2(cycle,12.0)));
    return enabled*(exp(-pow((phase-1.12)/.11,2.0))+.5*exp(-pow((phase-1.42)/.09,2.0)));
}
// x = cloud/spray density, y = precipitation density. Broad shapes precede expensive noise.
vec2 density(vec3 p) {
    if(CloudsEnabled==0) return vec2(0.0);
    vec2 q=turn(p.xz,Rotation);
    float d=length(q),r=d/Radius,y=p.y;
    if(r>1.02 || y<0.0 || y>Bounds.z) return vec2(0.0);
    float outer=1.0-smoothstep(.83,1.0,r);
    float shape=0.0,rain=0.0;
    float angle=atan(q.y,q.x);
    float eye=1.0;
    float shift=Seed+Time*.10;
    if(Shape==1) {
        // Same .14 eye and three .31..95 spiral bands as CycloneWeatherField.
        eye=smoothstep(.14,.22,r);
        if(eye==0.0) return vec2(0.0);
        float progress=(r-.31)/.64;
        float spiral=pow(.5+.5*cos(3.0*(angle-progress*3.8)),4.0);
        float wall=exp(-pow((r-.29)/.12,2.0));
        float cloudBase=78.0+sin(angle*3.0+r*13.0)*3.0;
        shape=(wall*.95+spiral*.76+.18)*envelope(y,cloudBase,131.0,15.0)*outer*eye;
        // A ragged, sloping lower eye wall joins cloud base and rain, without hard ribbons.
        float wallRadius=mix(.22,.29,smoothstep(42.0,94.0,y));
        shape+=exp(-pow((r-wallRadius)/.075,2.0))*envelope(y,44.0,108.0,20.0)*eye*.52;
        rain=(.22+wall*.78+spiral*.46)*eye*outer;
    } else if(Shape==2) {
        // Continuous curved condensation funnel, flaring smoothly into the parent cloud.
        float h=clamp(y/91.0,0.0,1.0);
        vec2 sway=vec2(sin(h*5.0+Time*.21),cos(h*4.0-Time*.17))*h*(1.0-h)*13.0;
        vec2 center=q-sway;
        float width=7.0+6.0*h+16.0*pow(h,3.0);
        float phase=atan(center.y,center.x)+y*.06-Time*.72;
        width*=1.0+.075*sin(phase*3.0);
        float funnel=1.0-smoothstep(width*.40,width,length(center));
        shape=funnel*envelope(y,.0,103.0,6.0)*1.65;
        // Parent storm, lowered rotating wall cloud, and a broad surface spray skirt.
        float baseNoise=noise3(vec3(q*.045,Seed))-.5;
        shape+=outer*envelope(y,76.0+baseNoise*16.0,130.0,14.0)*.95;
        shape+=exp(-pow(d/(Radius*.47),2.0))*envelope(y,66.0,98.0,12.0)*.55;
        shape+=(1.0-smoothstep(5.0,22.0,d))*envelope(y,0.0,13.0,4.0)*.75;
        rain=outer*.50;
    } else if(Shape==3) {
        // Narrow shelf cloud remains aligned with the actual squall hazard strip.
        float strip=1.0-smoothstep(4.0,10.0,abs(q.y));
        shape=strip*outer*envelope(y,76.0,126.0,13.0);rain=strip*outer;
    } else if(Shape==4) {
        // Low rolling advection banks, separated by thinner sight channels.
        float bank=noise3(vec3(q.x*.032-Time*.08,q.y*.043,Seed));
        float ceiling=7.0+15.0*bank;
        shape=outer*envelope(y,0.0,ceiling,3.0)*(.72+.38*bank);
        shape+=outer*exp(-pow((y-2.8-sin(q.x*.045+Time*.12))/2.0,2.0))*.24;
    } else if(Shape==5) {
        float ring=exp(-pow((d-max(4.0,Radius-12.0))/6.5,2.0))*shoreMask(d);
        float jets=.5+.5*cos(angle*max(6.0,floor(Radius*.14))+sin(y*.13)-Time*.18);
        float plume=pow(jets,3.0),pulse=.70+.30*sin(Time*.65+angle*4.0);
        shape=ring*envelope(y,0.0,52.0,9.0)*(.36+plume*.95)*pulse;
        shape+=ring*envelope(y,1.0,8.0,2.0)*.42;
    } else if(Shape==6) {
        // A deliberately clear calm patch: faint warm haze, with most identity at the surface.
        shape=outer*envelope(y,0.0,7.0,2.0)*.15;
    } else if(Shape==7) {
        float shear=q.x-y*.29+Time*.6;
        float billow=noise3(vec3(shear*.055,y*.04,q.y*.06));
        float low=48.0+billow*16.0;
        shape=outer*envelope(y,low,127.0,16.0)*(.75+billow*.65);
        shape+=outer*envelope(y,1.0,70.0,12.0)*.15;
    } else if(Shape==8) {
        float ribbons=pow(.5+.5*sin(q.y*.23+sin(q.x*.025-Time*.22)*2.0),3.0);
        float upper=envelope(y,82.0+ribbons*6.0,118.0,10.0);
        shape=outer*upper*(.23+ribbons*.78);
        float gust=pow(.5+.5*sin(q.y*.34+q.x*.035-Time*.85),6.0);
        shape+=outer*envelope(y,0.0,9.0,3.0)*gust*.43;
    } else if(Shape==9) {
        float spiral=pow(.5+.5*cos(angle*3.0-d*.24+Time*.9),8.0);
        shape=outer*(1.0-smoothstep(.16,.8,r))*envelope(y,.0,11.0,4.0)*(.15+spiral*.45);
    } else if(Shape==10) {
        float crest=breakingCrest(q);
        float swell=exp(-pow((y-(1.2+crest*4.2))/(1.1+crest),2.0));
        float spray=envelope(y,2.0,7.0+crest*8.0,2.0)*crest;
        shape=reefMask(q)*(swell*(.42+crest*.65)+spray*.65);
    } else if(Shape==11) {
        // Cold mammatus pockets and sharply separated hail shafts.
        vec2 cell=floor(q/12.0),local=fract(q/12.0)-.5;
        float lobe=(1.0-smoothstep(.12,.65,length(local)))*(8.0+random2(cell)*10.0);
        shape=outer*envelope(y,82.0-lobe,127.0,11.0)*1.12;
        rain=outer*pow(noise3(vec3(q*.065,Seed+3.0)),2.0)*1.65;
    } else if(Shape==12) {
        float tower=exp(-pow(d/(Radius*.60),2.0));
        float anvil=envelope(y,105.0,131.0,8.0);
        shape=outer*(anvil*.83+tower*envelope(y,66.0,127.0,16.0)*1.1);
        shape+=outer*envelope(y,75.0,91.0,7.0)*.55;rain=outer*.85;
    } else if(Shape==13) {
        float wisps=noise3(vec3(q*.065+vec2(Time*.045,0.0),Seed));
        shape=outer*envelope(y,0.0,6.0+wisps*11.0,3.0)*(.25+wisps*.25);
    } else if(Shape==14) {
        float wisps=pow(.5+.5*sin(q.x*.07+q.y*.04-Time*.19),4.0);
        shape=outer*envelope(y,0.0,8.5,2.0)*(.10+wisps*.12);
    } else {
        float cells=noise3(vec3(q*.04,Seed));
        shape=outer*envelope(y,72.0+cells*12.0,131.0,14.0);rain=outer*(.55+cells*.6);
        shape+=outer*envelope(y,0.0,7.0,2.0)*.25;
    }
    vec3 moving=vec3(q.x,y,q.y)+vec3(shift,-Time*.38,Seed*.7);
    float n=0.0;
    if(shape>.001) {
        n=noise3(moving*.065)*.72+noise3(moving*.17+11.3)*.28;
        // Density erosion breaks the silhouette itself, rather than texturing a solid surface.
        float erosion=(Shape==6 || Shape==13 || Shape==14)?.12:Shape==10?.22:Shape==5?.35:.64;
        shape=max(0.0,shape-(1.0-n)*erosion)*(.55+n*.75);
    }
    if(RainEnabled==0 || !(Shape<=3 || Shape==11 || Shape==12) || RainStrength<.001) rain=0.0;
    if(rain>.001) {
        float veil=noise3(vec3(q*.045,Seed+Time*.12));
        vec2 slant=q+vec2(y*.28-Time*2.7,y*.06);
        float filaments=pow(.5+.5*sin(slant.x*1.1+slant.y*.41),8.0);
        rain*=envelope(y,0.0,86.0,14.0)*(.24+.76*veil)*(.6+filaments*.5)*RainStrength;
    }
    return vec2(shape*.105,rain*.0034);
}
vec2 boxHit(vec3 ro,vec3 rd) {
    // Keep signs for almost-parallel rays and avoid division by zero at screen axes.
    vec3 inv=sign(rd+vec3(1e-10))/max(abs(rd),vec3(1e-6));
    vec3 a=(vec3(-Bounds.x,Bounds.y,-Bounds.x)-ro)*inv;
    vec3 b=(vec3(Bounds.x,Bounds.z,Bounds.x)-ro)*inv;
    vec3 lo=min(a,b),hi=max(a,b);
    return vec2(max(max(lo.x,lo.y),lo.z),min(min(hi.x,hi.y),hi.z));
}
vec3 iceCell(vec2 p) {
    vec2 tile=floor(p);float nearest=10.0,second=10.0,id=0.0;
    for(int x=-1;x<=1;x++) for(int y=-1;y<=1;y++) {
        vec2 cell=tile+vec2(x,y);
        vec2 center=cell+vec2(.2+.6*random2(cell),.2+.6*random2(cell+7.7));
        float distance=length(p-center);
        if(distance<nearest) {second=nearest;nearest=distance;id=random2(cell+19.0);}
        else second=min(second,distance);
    }
    return vec3(nearest,second-nearest,id);
}
// Analytic sea-surface detail shares the depth-clipped atmospheric pass: no square decal meshes.
vec4 seaSurface(vec3 ray,float finish,out float travel) {
    travel=1e10;if(SurfaceEnabled==0 || abs(ray.y)<.00001) return vec4(0.0);
    float height=Shape==13?.85:.23;
    float t=(height-CameraLocal.y)/ray.y;
    if(t<=0.0 || t>=finish) return vec4(0.0);
    vec2 p=(CameraLocal+ray*t).xz,q=turn(p,Rotation);
    if(Shape==10) {
        // Two bounded height refinements give the crest a raised rolling silhouette.
        for(int refinement=0;refinement<2;refinement++) {
            height=.23+breakingCrest(q)*reefMask(q)*3.2;
            t=(height-CameraLocal.y)/ray.y;p=(CameraLocal+ray*t).xz;q=turn(p,Rotation);
        }
        if(t<=0.0 || t>=finish) return vec4(0.0);
    }
    float d=length(q),r=d/Radius;
    if(r>=1.0) return vec4(0.0);
    float outer=1.0-smoothstep(.86,1.0,r),angle=atan(q.y,q.x);
    float n=noise3(vec3(q*.16,Seed+Time*.08));
    vec3 color=vec3(.25,.51,.57);float alpha=0.0,foam=0.0,emission=0.0;
    if(Shape==9 || Shape==2) {
        float size=Shape==2?min(Radius,27.0):Radius;float radial=d/size;
        float spirals=pow(.5+.5*sin(angle*4.0+d*.34-Time*1.2),11.0);
        float ridges=pow(.5+.5*sin(d*.72-Time*1.6+sin(angle*3.0)*.8),18.0);
        float mask=1.0-smoothstep(.76,1.0,radial);
        foam=(spirals*.8+ridges*.45)*smoothstep(.10,.32,radial)*mask;
        color=mix(vec3(.018,.075,.10),vec3(.08,.32,.38),smoothstep(.02,.45,radial));
        alpha=mask*(.34+foam*.57);
        color=mix(color,vec3(.75,.92,.91),clamp(foam,0.0,1.0));
    } else if(Shape==10) {
        float crest=breakingCrest(q);
        foam=crest*(.30+n*.95)*reefMask(q);
        alpha=reefMask(q)*(.20+foam*.70);
        color=mix(vec3(.055,.28,.33),vec3(.88,.98,.95),clamp(foam*1.3,0.0,1.0));
    } else if(Shape==13) {
        vec2 drift=q+vec2(sin(Time*.045)*.9,cos(Time*.035)*.7);
        vec3 cell=iceCell(drift/8.5);
        float floe=smoothstep(.022,.10,cell.y)*(1.0-smoothstep(.51,.72,cell.x));
        float bevel=smoothstep(.04,.17,cell.y);
        float cracks=pow(.5+.5*sin(drift.x*1.25+drift.y*.67+sin(drift.y*.4)),28.0);
        color=mix(vec3(.20,.43,.53),vec3(.81,.94,.97),bevel);
        color*=.76+cell.z*.24;color=mix(color,vec3(.31,.66,.76),cracks*.4);
        alpha=floe*.96;
    } else if(Shape==14) {
        float tide=sin(q.x*.095+sin(q.y*.055+Time*.17)*3.0-Time*.32);
        float filaments=pow(.5+.5*tide,14.0);
        vec2 cell=floor(q*1.1);
        float stars=step(.94,random2(cell))*exp(-dot(fract(q*1.1)-.5,fract(q*1.1)-.5)*42.0);
        float breath=.65+.35*sin(Time*.52+q.x*.045+q.y*.06);
        foam=(filaments*(.25+n*.75)+stars)*breath;
        alpha=.05+foam*.8;emission=1.0;
        color=mix(vec3(.015,.10,.18),vec3(.08,.92,.73),clamp(foam*1.45,0.0,1.0));
        color+=vec3(.24,.35,.40)*stars;
    } else if(Shape==6) {
        float ripples=pow(.5+.5*cos(d*.47-Time*.19),26.0);
        float sheen=pow(.5+.5*sin(q.x*.025+q.y*.012),6.0);
        alpha=.09+ripples*.12;
        color=mix(vec3(.19,.40,.44),vec3(.73,.82,.72),sheen*.6+ripples*.25);
    } else if(Shape==5) {
        float ring=exp(-pow((d-(Radius-12.0))/7.0,2.0))*shoreMask(d);
        float bubbles=pow(.5+.5*sin(q.x*1.7+q.y*.6+Time*2.5),14.0);
        alpha=ring*(.16+bubbles*.37);
        color=mix(vec3(.22,.47,.39),vec3(.96,.91,.69),bubbles);
    } else if(Shape==8 || Shape==3 || Shape==1) {
        vec2 wind=q;
        if(Shape==1) {wind=vec2(d,angle*Radius*.5);outer*=smoothstep(.14,.22,r);}
        float lines=pow(.5+.5*sin(wind.y*.63+sin(wind.x*.055-Time*.6)*1.4),19.0);
        float breaks=smoothstep(.32,.65,noise3(vec3(wind*.09-vec2(Time*.24,0),Seed)));
        foam=lines*breaks;
        if(Shape==3) outer*=1.0-smoothstep(4.0,8.0,abs(q.y));
        alpha=foam*.70;color=vec3(.79,.93,.93);
    } else if(Shape==0 || Shape==11 || Shape==12) {
        vec2 grid=q/(Shape==11?3.2:4.6),cell=floor(grid);
        vec2 center=vec2(.2+.6*random2(cell),.2+.6*random2(cell+4.1));
        float phase=fract(Time*(Shape==11?1.5:1.05)+random2(cell+9.0));
        float ring=exp(-pow((length(fract(grid)-center)-phase*.42)/.027,2.0))*(1.0-phase);
        float hail=Shape==11?step(.78,random2(cell))*exp(-dot(fract(grid)-center,fract(grid)-center)*210.0):0.0;
        foam=ring*.48+hail*.8;alpha=foam*.7;color=vec3(.67,.83,.92);
    } else if(Shape==7) {
        float sediment=smoothstep(.45,.67,n)*(.5+.5*sin(q.x*.13+Time*.04));
        alpha=sediment*.18;color=vec3(.27,.24,.21);
    } else if(Shape==4) {
        alpha=.045*pow(.5+.5*sin(q.y*.13+Time*.06),5.0);color=vec3(.59,.71,.73);
    }
    float lighting=mix(.30+Daylight*.70,1.0,emission);
    alpha=clamp(alpha*outer*Opacity,0.0,.97);
    travel=t;return vec4(color*lighting*alpha,alpha);
}
void main() {
    vec4 view=InverseProjection*vec4(uv*2.0-1.0,1.0,1.0);
    vec3 viewRay=normalize(view.xyz/view.w);
    vec3 ray=normalize(mat3(InverseView)*viewRay);
    vec2 hit=boxHit(CameraLocal,ray);
    float start=max(0.0,hit.x),finish=hit.y;
    float depth=texture(SceneDepth,uv).r;
    if(depth<.999999) {
        vec4 surface=InverseProjection*vec4(uv*2.0-1.0,depth*2.0-1.0,1.0);
        finish=min(finish,length(surface.xyz/surface.w)-.15);
    }
    if(finish<=start) discard;
    float surfaceTravel;vec4 surface=seaSurface(ray,finish,surfaceTravel);
    bool surfaceDrawn=surface.a<.0001;
    float stepSize=(finish-start)/float(Steps);
    // Static subpixel dither: no random frame flicker, and time stops remain visually frozen.
    float jitter=fract(52.9829189*fract(dot(gl_FragCoord.xy,vec2(.06711056,.00583715))));
    float travel=start+stepSize*(.2+.6*jitter);
    vec3 color=vec3(0.0);float transmittance=1.0;
    vec3 sunlight=normalize(vec3(-.4,.82,.28));
    for(int i=0;i<80;i++) {
        if(CloudsEnabled==0 || i>=Steps || travel>=finish || transmittance<.015) break;
        if(!surfaceDrawn && travel>=surfaceTravel) {
            color+=transmittance*surface.rgb;transmittance*=1.0-surface.a;surfaceDrawn=true;
        }
        vec3 p=CameraLocal+ray*travel;vec2 sampleDensity=density(p);
        float cloud=sampleDensity.x,amount=cloud+sampleDensity.y;
        if(amount>.0001) {
            float shadow=1.0;
            if(cloud>.001) shadow=exp(-density(p+sunlight*9.0).x*17.0);
            float heightLight=smoothstep(62.0,128.0,p.y);
            vec3 light=mix(Tint*.24,Tint*1.50+vec3(.06),clamp(.18+shadow*.44+heightLight*.20,0.0,1.0));
            light*=.32+Daylight*.68;
            if(Shape==11) light=mix(light,vec3(.55,.70,.78)*Daylight,.24);
            if(Shape==12) light+=vec3(.38,.43,.63)*cloudFlash();
            if(Shape==5) light=mix(light,vec3(.65,.64,.51)*(.4+Daylight*.6),.45);
            if(Shape==7) light*=vec3(1.04,.91,.77);
            if(Shape==13) light=mix(light,vec3(.52,.71,.79)*(.3+Daylight*.7),.38);
            if(Shape==10) light=mix(light,vec3(.78,.91,.91)*(.4+Daylight*.6),.72);
            if(Shape==14) light=vec3(.035,.40,.34);
            float cover=1.0-exp(-amount*stepSize*Opacity);
            color+=transmittance*cover*light;transmittance*=1.0-cover;
        }
        travel+=stepSize;
    }
    if(!surfaceDrawn && surfaceTravel<finish) {color+=transmittance*surface.rgb;transmittance*=1.0-surface.a;}
    fragColor=vec4(color,1.0-transmittance);
}
