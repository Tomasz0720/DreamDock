package com.dreamdock.core;

import android.opengl.GLES20;
import java.util.HashMap;

final class Shader {
    static final String VERT =
        "attribute vec3 aPos; attribute vec4 aCol; attribute vec2 aUv;\n" +
        "uniform mat4 uMvp; uniform mat4 uModel;\n" +
        "varying vec4 vCol; varying vec2 vUv; varying vec3 vWorld;\n" +
        "void main(){ vCol=aCol; vUv=aUv; vWorld=(uModel*vec4(aPos,1.0)).xyz; gl_Position=uMvp*vec4(aPos,1.0); }\n";

    /** Bends a unit square of uSize metres around the viewer. uBend is one over the radius. */
    static final String BEND =
        "attribute vec3 aPos; attribute vec4 aCol; attribute vec2 aUv;\n" +
        "uniform mat4 uMvp; uniform mat4 uModel; uniform vec2 uSize; uniform float uBend;\n" +
        "varying vec4 vCol; varying vec2 vUv; varying vec3 vWorld; varying vec2 vAt;\n" +
        "void main(){ vCol=aCol; vUv=aUv; vAt=aPos.xy*uSize; vec3 p=vec3(vAt,0.0);\n" +
        " if(uBend>0.001){ float a=vAt.x*uBend; p.x=sin(a)/uBend; p.z=(1.0-cos(a))/uBend; }\n" +
        " vWorld=(uModel*vec4(p,1.0)).xyz; gl_Position=uMvp*vec4(p,1.0); }\n";

    static final String PREC = "#ifdef GL_FRAGMENT_PRECISION_HIGH\nprecision highp float;\n#else\nprecision mediump float;\n#endif\n";

    static final String VARY = "varying vec4 vCol; varying vec2 vUv; varying vec3 vWorld;\n";

    static final String DITHER = "float dither(){ return (fract(52.9829*fract(dot(gl_FragCoord.xy,vec2(0.06711056,0.00583715))))-0.5)/160.0; }\n";

    static final String NOISE =
        "float hash(vec2 p){ p=fract(p*vec2(0.1031,0.1030)); p+=dot(p,p.yx+33.33); return fract((p.x+p.y)*p.x*7.13); }\n" +
        "float noise(vec2 p){ vec2 i=floor(p),f=fract(p); f=f*f*(3.0-2.0*f);\n" +
        " return mix(mix(hash(i),hash(i+vec2(1.0,0.0)),f.x),mix(hash(i+vec2(0.0,1.0)),hash(i+vec2(1.0,1.0)),f.x),f.y); }\n";

    /** Sky colour by direction, from the palette of the current time of day. */
    static final String SKY = NOISE + DITHER +
        "uniform vec3 uLow; uniform vec3 uGlow; uniform vec3 uMid; uniform vec3 uTop; uniform vec3 uSunDir; uniform vec3 uSunCol;\n" +
        "uniform vec3 uMoonDir; uniform float uMoon; uniform float uAurora; uniform float uTime; uniform float uCloud;\n" +
        // colour of the air just above the horizon, without the sun's disc
        "vec3 haze(vec3 d){ vec2 f=normalize(vec2(d.x,d.z)+vec2(0.0001)); vec2 g=normalize(vec2(uSunDir.x,uSunDir.z)+vec2(0.0001));\n" +
        " float s=0.5+0.5*dot(f,g); return mix(uLow,uGlow,s*s*s)+uSunCol*0.12*s*s*s*s*s*s*s*s; }\n" +
        "vec3 sky(vec3 d){\n" +
        " float h=max(d.y,0.0);\n" +
        " vec2 f=normalize(vec2(d.x,d.z)+vec2(0.0001)); vec2 g=normalize(vec2(uSunDir.x,uSunDir.z)+vec2(0.0001));\n" +
        " float s=0.5+0.5*dot(f,g);\n" +
        " vec3 c=mix(uLow,uGlow,s*s*s);\n" +
        " c=mix(c,uMid,smoothstep(0.0,0.30,h)); c=mix(c,uTop,smoothstep(0.15,0.85,h));\n" +
        " float m=max(dot(d,uSunDir),0.0);\n" +
        " c+=uSunCol*(smoothstep(0.9992,0.9996,m)*1.5+0.35*exp(-min((1.0-m)*60.0,20.0))+0.10*exp(-min((1.0-m)*7.0,20.0)));\n" +
        " float n=max(dot(d,uMoonDir),0.0);\n" +
        " c+=uMoon*(vec3(0.95,0.94,0.90)*smoothstep(0.99955,0.99968,n)+vec3(0.10,0.11,0.16)*exp(-min((1.0-n)*90.0,20.0)));\n" +
        " if(uCloud>0.01 && d.y>0.01){ vec2 p=d.xz/(d.y+0.12);\n" +
        "  float k=noise(p*1.1+uTime*0.004)*0.55+noise(p*2.7+4.0-uTime*0.003)*0.28+noise(p*6.3)*0.17;\n" +
        "  k=smoothstep(0.50,0.82,k)*smoothstep(0.01,0.16,d.y)*uCloud; c=mix(c,mix(uGlow,vec3(1.0),0.35)*0.92+uSunCol*0.06,k*0.62); }\n" +
        " if(uAurora>0.01 && d.y>0.02){ float a=atan(d.x,-d.z);\n" +
        "  for(int i=0;i<3;i++){ float q=float(i); float w=0.20+0.13*q+0.09*sin(a*2.3+uTime*0.05+q*2.1)+0.05*sin(a*5.1-uTime*0.08+q);\n" +
        "   float e=d.y-w; float b=smoothstep(-0.018,0.012,e)*exp(-max(e,0.0)*(6.0-q));\n" +
        "   float r=0.45+0.55*noise(vec2(a*22.0+uTime*0.25+q*9.0,q)); float v=smoothstep(0.25,0.75,noise(vec2(a*2.1+q*5.0+uTime*0.03,1.7)));\n" +
        "   c+=uAurora*b*r*v*mix(vec3(0.12,0.85,0.48),vec3(0.42,0.22,0.80),clamp(e*3.2,0.0,1.0))*0.62; } }\n" +
        " return c; }\n";

    final int id;
    private final HashMap<String, Integer> locations = new HashMap<>();

    Shader(String vert, String frag) {
        id = GLES20.glCreateProgram();
        GLES20.glAttachShader(id, compile(GLES20.GL_VERTEX_SHADER, vert));
        GLES20.glAttachShader(id, compile(GLES20.GL_FRAGMENT_SHADER, frag));
        GLES20.glBindAttribLocation(id, 0, "aPos");
        GLES20.glBindAttribLocation(id, 1, "aCol");
        GLES20.glBindAttribLocation(id, 2, "aUv");
        GLES20.glLinkProgram(id);
        int[] ok = new int[1];
        GLES20.glGetProgramiv(id, GLES20.GL_LINK_STATUS, ok, 0);
        if (ok[0] == 0) throw new IllegalStateException("Link: " + GLES20.glGetProgramInfoLog(id));
    }

    private static int compile(int type, String src) {
        int s = GLES20.glCreateShader(type);
        GLES20.glShaderSource(s, src);
        GLES20.glCompileShader(s);
        int[] ok = new int[1];
        GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0);
        if (ok[0] == 0) throw new IllegalStateException("Shader: " + GLES20.glGetShaderInfoLog(s));
        return s;
    }

    void set(String n, float v) { GLES20.glUniform1f(at(n), v); }
    void set(String n, float a, float b) { GLES20.glUniform2f(at(n), a, b); }
    void set3(String n, float[] v) { GLES20.glUniform3fv(at(n), 1, v, 0); }
    void set4(String n, float... v) { GLES20.glUniform4fv(at(n), 1, v, 0); }

    int at(String name) {
        Integer l = locations.get(name);
        if (l == null) { l = GLES20.glGetUniformLocation(id, name); locations.put(name, l); }
        return l;
    }

    void use() { GLES20.glUseProgram(id); }
}
