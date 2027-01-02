package net.exmo.sixty_seconds.client.weather;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL;
import org.lwjgl.system.MemoryUtil;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.*;
import java.nio.file.*;
import java.util.*;
import static org.lwjgl.opengl.GL33C.*;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceProvider;
import net.minecraft.server.packs.PackResources;
import java.lang.reflect.Proxy;

/** Real GLSL compile/link and offscreen rendering. Requires an OpenGL 3.3 desktop session. */
public final class RegionalVolumeShaderCheck {
    private static final int W=800,H=500;
    private static int program,depth,vao;
    private static int marchSteps=56;
    private static float daylight=1;
    private static int cloudsEnabled=1,surfaceEnabled=1;
    private static Path resources,output;
    private static int assertions;
    private static void require(boolean value,String message) {assertions++;if(!value) throw new AssertionError(message);}
    public static void main(String[] args) throws Exception {
        resources=Path.of(args[0]);output=Path.of(args[1]);Files.createDirectories(output);
        GLFW.glfwSetErrorCallback((code,message)->System.err.println("GLFW error "+code+": "+MemoryUtil.memUTF8(message)));
        require(GLFW.glfwInit(),"GLFW unavailable");
        GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE,GLFW.GLFW_FALSE);
        GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MAJOR,3);GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MINOR,3);
        GLFW.glfwWindowHint(GLFW.GLFW_OPENGL_PROFILE,GLFW.GLFW_OPENGL_CORE_PROFILE);
        long window=GLFW.glfwCreateWindow(W,H,"Regional weather shader check",0,0);
        require(window!=0,"cannot create hidden OpenGL context");
        try {
            GLFW.glfwMakeContextCurrent(window);GL.createCapabilities();
            RenderSystem.initRenderThread();
            System.out.println("OpenGL: "+glGetString(GL_VERSION)+" / "+glGetString(GL_RENDERER));
            loadMinecraftShaders();
            program=link("regional_volume");int composite=link("regional_volume_composite");
            glDeleteProgram(composite);
            vao=glGenVertexArrays();glBindVertexArray(vao);
            int vbo=glGenBuffers();glBindBuffer(GL_ARRAY_BUFFER,vbo);
            glBufferData(GL_ARRAY_BUFFER,new float[]{-1,-1,0,1,-1,0,1,1,0,-1,-1,0,1,1,0,-1,1,0},GL_STATIC_DRAW);
            glVertexAttribPointer(0,3,GL_FLOAT,false,12,0);glEnableVertexAttribArray(0);
            int fbo=glGenFramebuffers();glBindFramebuffer(GL_FRAMEBUFFER,fbo);
            int color=glGenTextures();glBindTexture(GL_TEXTURE_2D,color);
            glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA8,W,H,0,GL_RGBA,GL_UNSIGNED_BYTE,(ByteBuffer)null);
            glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_NEAREST);glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_NEAREST);
            glFramebufferTexture2D(GL_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_TEXTURE_2D,color,0);
            require(glCheckFramebufferStatus(GL_FRAMEBUFFER)==GL_FRAMEBUFFER_COMPLETE,"incomplete framebuffer");
            depth=glGenTextures();setDepth(1);
            glActiveTexture(GL_TEXTURE1);int noise=glGenTextures();glBindTexture(GL_TEXTURE_2D,noise);
            BufferedImage image=ImageIO.read(resources.resolve("textures/environment/regional_volume_noise.png").toFile());
            ByteBuffer pixels=MemoryUtil.memAlloc(image.getWidth()*image.getHeight()*4);
            for(int y=0;y<image.getHeight();y++) for(int x=0;x<image.getWidth();x++) {
                int c=image.getRGB(x,y);pixels.put((byte)(c>>16)).put((byte)(c>>8)).put((byte)c).put((byte)255);
            }
            pixels.flip();glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA8,image.getWidth(),image.getHeight(),0,GL_RGBA,GL_UNSIGNED_BYTE,pixels);MemoryUtil.memFree(pixels);
            glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_LINEAR);glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_LINEAR);
            glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_S,GL_CLAMP_TO_EDGE);glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_T,GL_CLAMP_TO_EDGE);
            glViewport(0,0,W,H);glDisable(GL_DEPTH_TEST);glDisable(GL_BLEND);glUseProgram(program);
            glUniform1i(location("SceneDepth"),0);glUniform1i(location("NoiseAtlas"),1);
            byte[] funnel=render(2,64,new Vector3f(100,8,150),new Vector3f(0,65,0),8,1);
            require(coverage(funnel)>W*H*.035,"invisible waterspout");save(funnel,"waterspout");
            save(render(2,64,new Vector3f(24,6,64),new Vector3f(0,61,0),8,1),"waterspout-close");
            require(Arrays.equals(funnel,render(2,64,new Vector3f(100,8,150),new Vector3f(0,65,0),8,1)),"stationary render flickers");
            require(!Arrays.equals(funnel,render(2,64,new Vector3f(100,8,150),new Vector3f(0,65,0),18,1)),"funnel does not animate");
            setDepth(.01F);byte[] occluded=render(2,64,new Vector3f(100,8,150),new Vector3f(0,65,0),8,1);
            require(coverage(occluded)==0,"volume ignores foreground depth");setDepth(1);
            byte[] cyclone=render(1,192,new Vector3f(360,30,430),new Vector3f(0,80,0),8,1);
            require(coverage(cyclone)>W*H*.03,"invisible cyclone");save(cyclone,"cyclone");
            byte[] eye=render(1,192,new Vector3f(0,8,0),new Vector3f(0,130,-.01F),8,1);save(eye,"cyclone-eye");
            require((eye[((H/2)*W+W/2)*4+3]&255)==0,"volume fills calm cyclone eye");
            save(render(1,192,new Vector3f(180,300,230),new Vector3f(0,86,0),8,1),"cyclone-above");
            for(int steps:new int[]{28,40,80}) {
                marchSteps=steps;
                require(coverage(render(2,64,new Vector3f(100,8,150),new Vector3f(0,65,0),8,1))>W*H*.03,"funnel disappears at quality "+steps);
            }
            marchSteps=56;
            var signatures=new HashSet<Integer>();
            for(var type:net.exmo.sixty_seconds.weather.RegionalWeatherType.values()) {
                var region=new net.exmo.sixty_seconds.weather.RegionalWeatherRegion(1,type,0,81,0,96,400,4000,200,73,0,0,1,false);
                int shape=RegionalVolumeProfile.of(region).shape();float top=RegionalVolumeProfile.top(shape);
                var camera=new Vector3f(120,top<53?32:24,160);
                byte[] frame=render(shape,96,camera,new Vector3f(0,top*.40F,0),8,1);
                require(coverage(frame)>50,"invisible volume shape "+type);save(frame,type.key);
                require(signatures.add(Arrays.hashCode(frame)),"weather still has an identical appearance "+type);
                require(Arrays.equals(frame,render(shape,96,camera,new Vector3f(0,top*.40F,0),8,1)),"weather flickers while paused "+type);
                require(!Arrays.equals(frame,render(shape,96,camera,new Vector3f(0,top*.40F,0),18,1)),"weather does not animate "+type);
                setDepth(.01F);require(coverage(render(shape,96,camera,new Vector3f(0,top*.40F,0),8,1))==0,"weather ignores foreground depth "+type);setDepth(1);
            }
            float gapX=(float)Math.cos(.35)*84,gapZ=(float)Math.sin(.35)*84;
            byte[] gap=render(10,96,new Vector3f(gapX,24,gapZ),new Vector3f(gapX,0,gapZ-.001F),8,1);
            require((gap[((H/2)*W+W/2)*4+3]&255)==0,"reef spray fills navigation gap");
            byte[] steamCenter=render(5,96,new Vector3f(0,24,0),new Vector3f(0,0,-.001F),8,1);
            require((steamCenter[((H/2)*W+W/2)*4+3]&255)==0,"steam fills protected island interior");
            daylight=0;save(render(14,96,new Vector3f(100,42,140),new Vector3f(0,0,0),8,1),"bioluminescence-night");daylight=1;
            cloudsEnabled=0;surfaceEnabled=0;
            require(coverage(render(13,96,new Vector3f(100,42,140),new Vector3f(0,0,0),8,1))==0,"visual toggles ignored");
            surfaceEnabled=1;
            require(coverage(render(13,96,new Vector3f(100,42,140),new Vector3f(0,0,0),8,1))>50,"cloud toggle also hides surface details");
            surfaceEnabled=0;cloudsEnabled=1;
            require(coverage(render(0,96,new Vector3f(100,42,140),new Vector3f(0,80,0),8,1))>50,"surface toggle also hides clouds");
            surfaceEnabled=1;
            require(glGetError()==GL_NO_ERROR,"OpenGL error during volume draws");
            glDeleteTextures(new int[]{color,noise,depth});glDeleteFramebuffers(fbo);glDeleteBuffers(vbo);glDeleteVertexArrays(vao);glDeleteProgram(program);
            System.out.println("RegionalVolumeShaderCheck passed: "+assertions+" assertions; actual GLSL frames in "+output);
        } finally {GLFW.glfwDestroyWindow(window);GLFW.glfwTerminate();}
    }
    private static void loadMinecraftShaders() throws Exception {
        var pack=(PackResources)Proxy.newProxyInstance(PackResources.class.getClassLoader(),new Class<?>[]{PackResources.class},
                (proxy,method,arguments)->method.getName().equals("packId")?"regional-volume-check":null);
        ResourceProvider provider=id->{
            Path file=resources.resolve(id.getPath());
            return Files.exists(file)?Optional.of(new Resource(pack,()->Files.newInputStream(file))):Optional.empty();
        };
        for(String name:new String[]{"regional_volume","regional_volume_composite"}) {
            try(var shader=new ShaderInstance(provider,ResourceLocation.fromNamespaceAndPath("sixty_seconds",name),DefaultVertexFormat.POSITION)) {
                require(shader.getUniform("InverseProjection")!=null,"Minecraft shader descriptors failed");
            }
        }
    }
    private static int link(String name) throws Exception {
        int vs=compile(GL_VERTEX_SHADER,"regional_volume.vsh"),fs=compile(GL_FRAGMENT_SHADER,name+".fsh");
        int p=glCreateProgram();glAttachShader(p,vs);glAttachShader(p,fs);glBindAttribLocation(p,0,"Position");glLinkProgram(p);
        require(glGetProgrami(p,GL_LINK_STATUS)!=0,name+" link: "+glGetProgramInfoLog(p));glDeleteShader(vs);glDeleteShader(fs);return p;
    }
    private static int compile(int type,String name) throws Exception {
        int s=glCreateShader(type);glShaderSource(s,Files.readString(resources.resolve("shaders/core/"+name)));glCompileShader(s);
        require(glGetShaderi(s,GL_COMPILE_STATUS)!=0,name+": "+glGetShaderInfoLog(s));return s;
    }
    private static int location(String name) {int result=glGetUniformLocation(program,name);require(result>=0,"missing uniform "+name);return result;}
    private static void setDepth(float value) {
        glActiveTexture(GL_TEXTURE0);glBindTexture(GL_TEXTURE_2D,depth);
        float[] values=new float[W*H];Arrays.fill(values,value);
        glTexImage2D(GL_TEXTURE_2D,0,GL_DEPTH_COMPONENT32F,W,H,0,GL_DEPTH_COMPONENT,GL_FLOAT,values);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_NEAREST);glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_NEAREST);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_S,GL_CLAMP_TO_EDGE);glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_T,GL_CLAMP_TO_EDGE);
    }
    private static void matrix(String name,Matrix4f value) {float[] values=new float[16];value.get(values);glUniformMatrix4fv(location(name),false,values);}
    private static byte[] render(int shape,float radius,Vector3f camera,Vector3f look,float time,int rain) {
        glUseProgram(program);glClearColor(0,0,0,0);glClear(GL_COLOR_BUFFER_BIT);
        matrix("InverseProjection",new Matrix4f().perspective((float)Math.toRadians(65),(float)W/H,.05F,2048).invert());
        matrix("InverseView",new Matrix4f().lookAt(camera,look,new Vector3f(0,1,0)).invert());
        glUniform3f(location("CameraLocal"),camera.x,camera.y,camera.z);
        glUniform3f(location("Bounds"),radius+4,0,RegionalVolumeProfile.top(shape));
        glUniform3f(location("Tint"),.36F,.385F,.43F);glUniform1f(location("Radius"),radius);
        glUniform1f(location("Time"),time);glUniform1f(location("Seed"),1);glUniform1f(location("Rotation"),.35F);
        glUniform1f(location("Opacity"),1);glUniform1f(location("RainStrength"),1);glUniform1f(location("Daylight"),daylight);
        glUniform1i(location("Shape"),shape);glUniform1i(location("Steps"),marchSteps);glUniform1i(location("RainEnabled"),rain);
        glUniform1i(location("CloudsEnabled"),cloudsEnabled);glUniform1i(location("SurfaceEnabled"),surfaceEnabled);
        glDrawArrays(GL_TRIANGLES,0,6);
        ByteBuffer data=MemoryUtil.memAlloc(W*H*4);glReadPixels(0,0,W,H,GL_RGBA,GL_UNSIGNED_BYTE,data);
        byte[] result=new byte[data.remaining()];data.get(result);MemoryUtil.memFree(data);return result;
    }
    private static int coverage(byte[] frame) {int count=0;for(int i=3;i<frame.length;i+=4) if((frame[i]&255)>4) count++;return count;}
    private static void save(byte[] frame,String name) throws Exception {
        var image=new BufferedImage(W,H,BufferedImage.TYPE_INT_RGB);
        for(int y=0;y<H;y++) for(int x=0;x<W;x++) {
            int i=(y*W+x)*4;float a=(frame[i+3]&255)/255F;int rgb=0;
            for(int c=0;c<3;c++) {int sky=(int)((c==0?111:c==1?149:174)+(1-y/(float)H)*15);
                int value=Math.clamp((int)((frame[i+c]&255)+sky*(1-a)),0,255);rgb=(rgb<<8)|value;}
            image.setRGB(x,H-y-1,rgb);
        }
        ImageIO.write(image,"PNG",output.resolve(name+".png").toFile());
    }
}
