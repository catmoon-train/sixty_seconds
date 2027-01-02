#version 150
uniform sampler2D VolumeTexture;
uniform sampler2D SceneDepth;
uniform vec2 Texel;
uniform mat4 InverseProjection;
in vec2 uv;
out vec4 fragColor;
float viewDepth(vec2 p) {
    float d=texture(SceneDepth,p).r;
    if(d>=.999999) return 100000.0;
    vec4 v=InverseProjection*vec4(p*2.0-1.0,d*2.0-1.0,1.0);
    return -v.z/v.w;
}
void main() {
    float center=viewDepth(uv);
    vec2 grid=uv/Texel-.5,base=floor(grid),f=fract(grid);
    vec4 color=vec4(0.0);float weights=0.0;
    // Depth-aware bilinear upsample avoids cloud bleeding around islands, masts and cabin roofs.
    for(int x=0;x<2;x++) for(int y=0;y<2;y++) {
        vec2 p=(base+vec2(x,y)+.5)*Texel;
        float w=(x==0?1.0-f.x:f.x)*(y==0?1.0-f.y:f.y);
        w*=exp(-abs(viewDepth(p)-center)/max(1.0,center*.015));
        color+=texture(VolumeTexture,p)*w;weights+=w;
    }
    fragColor=weights>.00001?color/weights:vec4(0.0);
}
