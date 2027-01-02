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
// x = cloud/spray density, y = precipitation density. Broad shapes precede expensive noise.
vec2 density(vec3 p) {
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
    } else if(Shape==4 || Shape==5 || Shape==6 || Shape==9 || Shape==10) {
        float height=Shape==4?19.0:Shape==5?46.0:Shape==6?8.0:10.0;
        float field=outer;
        if(Shape==5) field=exp(-pow((d-max(4.0,Radius-12.0))/7.0,2.0));
        if(Shape==10) field=exp(-pow((d-(Radius-10.0))/8.0,2.0))*smoothstep(.36,.48,abs(angle));
        shape=field*envelope(y,0.0,height,min(height*.3,8.0));
        shape*=Shape==6?.16:Shape==9 || Shape==10?.30:.50;
    } else {
        float base=Shape==7?56.0:Shape==8?84.0:78.0;
        shape=outer*envelope(y,base,Bounds.z-1.0,16.0);
        if(Shape==8) shape*=.6+.4*sin(q.x*.045+q.y*.016+Time*.18);
        rain=outer;
    }
    vec3 moving=vec3(q.x,y,q.y)+vec3(shift,-Time*.38,Seed*.7);
    float n=0.0;
    if(shape>.001) {
        n=noise3(moving*.065)*.72+noise3(moving*.17+11.3)*.28;
        // Density erosion breaks the silhouette itself, rather than texturing a solid surface.
        shape=max(0.0,shape-(1.0-n)*.64)*(.55+n*.75);
    }
    if(RainEnabled==0 || !(Shape<=3) || RainStrength<.001) rain=0.0;
    if(rain>.001) {
        float veil=noise3(vec3(q*.045,Seed+Time*.12));
        rain*=envelope(y,0.0,86.0,14.0)*(.24+.76*veil)*RainStrength;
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
    float stepSize=(finish-start)/float(Steps);
    // Static subpixel dither: no random frame flicker, and time stops remain visually frozen.
    float jitter=fract(52.9829189*fract(dot(gl_FragCoord.xy,vec2(.06711056,.00583715))));
    float travel=start+stepSize*(.2+.6*jitter);
    vec3 color=vec3(0.0);float transmittance=1.0;
    vec3 sunlight=normalize(vec3(-.4,.82,.28));
    for(int i=0;i<80;i++) {
        if(i>=Steps || travel>=finish || transmittance<.015) break;
        vec3 p=CameraLocal+ray*travel;vec2 sampleDensity=density(p);
        float cloud=sampleDensity.x,amount=cloud+sampleDensity.y;
        if(amount>.0001) {
            float shadow=1.0;
            if(cloud>.001) shadow=exp(-density(p+sunlight*9.0).x*17.0);
            float heightLight=smoothstep(62.0,128.0,p.y);
            vec3 light=mix(Tint*.24,Tint*1.50+vec3(.06),clamp(.18+shadow*.44+heightLight*.20,0.0,1.0));
            light*=.32+Daylight*.68;
            float cover=1.0-exp(-amount*stepSize*Opacity);
            color+=transmittance*cover*light;transmittance*=1.0-cover;
        }
        travel+=stepSize;
    }
    fragColor=vec4(color,1.0-transmittance);
}
