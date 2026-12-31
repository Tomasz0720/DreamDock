package com.dreamdock.core;

import android.opengl.GLES20;
import android.opengl.GLES30;

/** Draws panels as frosted glass and windows with live pictures. */
final class Glass {
    private static final String BOX = "float box(vec2 p,vec2 b,float r){ vec2 q=abs(p)-b+r; return length(max(q,0.0))+min(max(q.x,q.y),0.0)-r; }\n";
    private static final String VARY = Shader.VARY + "varying vec2 vAt;\n";
    /** Width of one screen pixel at one metre. */
    private static final String EDGE = "float px=length(vWorld)*0.0013;\n";

    private Shader glass, shade, grip, live, liveExternal;
    private Mesh strip;
    private final Scenery scenery;
    private final Look look;
    private final boolean external;
    float dim = 1;

    Glass(Scenery s, Look l, boolean external) { scenery = s; look = l; this.external = external; }

    void init() {
        strip = Mesh.strips(24);
        glass = new Shader(Shader.BEND, Shader.PREC + VARY + BOX + Shader.DITHER +
            "uniform vec2 uSize; uniform float uRadius; uniform samplerCube uBlur; uniform sampler2D uTex; uniform float uGlass; uniform float uSolid;\n" +
            "uniform vec4 uHot; uniform float uHotR; uniform float uHotA; uniform vec3 uPoint; uniform float uAlpha; uniform float uPress; uniform float uDim;\n" +
            "void main(){ " + EDGE +
            " float d=box(vAt,uSize*0.5,uRadius); float a=1.0-smoothstep(-px,px*0.3,d);\n" +
            " vec3 r=normalize(vWorld); float k=0.07;\n" +
            " vec3 b=textureCube(uBlur,r+vec3(k,k,0.0),9.0).rgb+textureCube(uBlur,r+vec3(-k,k,k),9.0).rgb+textureCube(uBlur,r+vec3(k,-k,-k),9.0).rgb+textureCube(uBlur,r+vec3(-k,-k,0.0),9.0).rgb;\n" +
            " b*=0.25*uDim; float g=dot(b,vec3(0.3,0.59,0.11)); b=max(mix(vec3(g),b,1.25),0.0);\n" +
            // Bright surroundings are held back so white text stays readable on any glass.
            " b=b/(1.0+0.75*g); vec3 c=b*mix(0.66,0.20,uGlass)+vec3(0.060,0.064,0.074)*mix(1.0,0.75,uGlass);\n" +
            " c+=0.030*smoothstep(-0.5,0.5,vAt.y/uSize.y);\n" +
            " float rim=smoothstep(-px*1.6-0.0016,-px*0.6,d); float n=0.5+0.5*dot(normalize(vAt/uSize+vec2(0.0001)),vec2(-0.50,0.86));\n" +
            " c+=rim*(0.05+0.34*n*n*n);\n" +
            " vec4 t=texture2D(uTex,vUv,-0.7);\n" +
            " vec3 o=mix(t.rgb,c*(1.0-t.a)+t.rgb,uSolid); float al=mix(t.a,1.0,uSolid);\n" +
            " float h=1.0-smoothstep(-px,px,box(vAt-uHot.xy,uHot.zw,uHotR)); vec2 v=vAt-uPoint.xy;\n" +
            " float s=h*uHotA*(0.075+0.13*exp(-dot(v,v)*90.0)+0.20*uPress); o+=s*(1.0-0.5*o)*mix(al,1.0,uSolid);\n" +
            " o+=uSolid*uPoint.z*0.030*exp(-dot(v,v)*14.0);\n" +
            " gl_FragColor=vec4(o+dither()*uSolid,al)*a*uAlpha; }");
        shade = new Shader(Shader.BEND, Shader.PREC + VARY + BOX +
            "uniform vec2 uBox; uniform float uRadius; uniform float uAlpha;\n" +
            "void main(){ float d=box(vAt-vec2(0.0,-0.012),uBox*0.5,uRadius); float a=1.0-smoothstep(-0.02,0.11,d); gl_FragColor=vec4(0.0,0.0,0.0,a*a*0.42*uAlpha); }");
        grip = new Shader(Shader.BEND, Shader.PREC + VARY + BOX +
            "uniform vec2 uBox; uniform float uRadius; uniform float uAlpha; uniform vec2 uGrip; uniform float uScale;\n" +
            "void main(){ float d=box(vAt,uBox*0.5,uRadius)/uScale; float a=smoothstep(0.012,0.015,d)*(1.0-smoothstep(0.022,0.025,d));\n" +
            " a*=1.0-smoothstep(0.10,0.15,length(vAt-uGrip*uBox*0.5)/uScale); gl_FragColor=vec4(a*0.95*uAlpha); }");
        live = picture(false);
        liveExternal = external ? picture(true) : live;
    }

    private static Shader picture(boolean ext) {
        return new Shader(Shader.BEND, (ext ? "#extension GL_OES_EGL_image_external : require\n" : "") + Shader.PREC + VARY + BOX +
            "uniform vec2 uSize; uniform float uRadius; uniform float uAlpha; uniform vec4 uRect; uniform mat4 uTexM; uniform float uRim; uniform float uLight; uniform " + (ext ? "samplerExternalOES" : "sampler2D") + " uTex;\n" +
            "vec3 at(vec2 p){ return texture2D(uTex,(uTexM*vec4(p.x,1.0-p.y,0.0,1.0)).xy).rgb; }\n" +
            "void main(){ " + EDGE +
            " float d=box(vAt,uSize*0.5,uRadius); float a=1.0-smoothstep(-px,px*0.3,d);\n" +
            // SurfaceTexture matrices expect v = 0 at the bottom of the picture
            " vec2 p=uRect.xy+vUv*uRect.zw;\n" +
            // Four samples per screen pixel: small text would otherwise lose parts of its letters.
            " vec2 o=vec2(px)/uSize*uRect.zw; vec4 a1=vec4(0.125,0.375,-0.375,0.125)*o.xyxy;\n" +
            " vec3 c=0.25*(at(p+a1.xy)+at(p-a1.xy)+at(p+a1.zw)+at(p-a1.zw));\n" +
            " c*=uLight; float n=0.5+0.5*dot(normalize(vAt/uSize+vec2(0.0001)),vec2(-0.50,0.86)); c+=uRim*smoothstep(-px*1.6-0.0012,-px*0.6,d)*(0.05+0.25*n*n*n);\n" +
            " gl_FragColor=vec4(c,1.0)*a*uAlpha; }");
    }

    void begin() {
        GLES20.glDisable(GLES20.GL_DEPTH_TEST);
        GLES20.glDepthMask(false);
        GLES20.glEnable(GLES20.GL_BLEND);
        GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE1);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_CUBE_MAP, scenery.blurTexture);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
    }

    private void common(Shader s, Node n, float[] vp, float grow) {
        s.use();
        GLES20.glUniformMatrix4fv(s.at("uMvp"), 1, false, M.mul(vp, n.model), 0);
        GLES20.glUniformMatrix4fv(s.at("uModel"), 1, false, n.model, 0);
        s.set("uSize", n.width + grow, n.height + grow);
        s.set("uBend", n.bend);
        s.set("uRadius", Math.min(n.radius, Math.min(n.width, n.height)/2));
        s.set("uAlpha", n.shown*n.fade);
    }

    void shadow(Node n, float[] vp) {
        common(shade, n, vp, .26f);
        shade.set("uBox", n.width, n.height);
        strip.draw();
    }

    /** Bright bracket outside the edge or corner that can be dragged. gx and gy are -1, 0 or 1; gy is 1 at the top. */
    void grip(Node n, float gx, float gy, float[] vp) {
        common(grip, n, vp, .14f*n.dist/2);
        grip.set("uBox", n.width, n.height);
        grip.set("uGrip", gx, gy);
        grip.set("uScale", n.dist/2);
        strip.draw();
    }

    /** pointed is true while the pointer is somewhere on this panel. */
    void panel(Panel p, float[] vp, boolean pointed) {
        if (p.texture == 0) return;
        if (p.glass) shadow(p, vp);
        common(glass, p, vp, 0);
        Shader s = glass;
        GLES20.glUniform1i(s.at("uBlur"), 1);
        GLES20.glUniform1i(s.at("uTex"), 0);
        s.set("uGlass", look.glass);
        s.set("uSolid", p.glass ? 1 : 0);
        s.set("uDim", dim);
        Panel.Spot t = p.lit;
        float k = p.width/p.w;
        if (t != null) s.set4("uHot", (t.x + t.w/2 - p.w/2f)*k, (p.h/2f - t.y - t.h/2)*k, t.w/2*k, t.h/2*k); else s.set4("uHot", 0, 0, 0, 0);
        s.set("uHotR", t == null ? 0 : Math.min(t.r, Math.min(t.w, t.h)/2)*k);
        s.set("uHotA", t == null ? 0 : p.glow);
        s.set("uPress", p.press);
        s.set3("uPoint", new float[]{(p.hitU - .5f)*p.width, (.5f - p.hitV)*p.height, pointed ? 1 : 0});
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, p.texture);
        strip.draw();
    }

    void picture(Node n, Content c, float[] rect, float[] vp, boolean rim, float light) {
        Shader s = c.external() ? liveExternal : live;
        common(s, n, vp, 0);
        GLES20.glUniform1i(s.at("uTex"), 0);
        GLES20.glUniform4fv(s.at("uRect"), 1, rect, 0);
        GLES20.glUniformMatrix4fv(s.at("uTexM"), 1, false, c.matrix(), 0);
        s.set("uRim", rim ? 1 : 0);
        s.set("uLight", light);
        int target = c.external() ? 0x8D65 : GLES20.GL_TEXTURE_2D;
        GLES20.glBindTexture(target, c.texture());
        strip.draw();
        GLES20.glBindTexture(target, 0);
    }

    static void limitBlur() {
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_CUBE_MAP, GLES30.GL_TEXTURE_MAX_LEVEL, 3);
    }
}
